package com.dedsec.terminal;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.util.Locale;
import java.nio.file.Files;

/** Copy a completed output only. Never mirror an app's working directory. */
public final class DownloadPublisher {
    private DownloadPublisher() {}

    public static boolean requestLegacy(Activity activity, int request) {
        if (Build.VERSION.SDK_INT >= 29 || activity.checkSelfPermission(
                Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return false;
        activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, request);
        return true;
    }

    public static String publish(Context context, File workspace, String tool, File input) throws IOException {
        File root = workspace.getCanonicalFile();
        File file = input.getCanonicalFile();
        if (!file.toPath().startsWith(root.toPath()) || !Files.isRegularFile(file.toPath()) ||
                Files.isSymbolicLink(input.toPath())) throw new IOException("Invalid output");
        String path = root.toPath().relativize(file.toPath()).toString();
        String folder;
        switch (tool) {
            case "qr":
                if (!path.matches("Downloads/QR Codes/[^/]+[.]png")) throw new IOException("QR");
                folder = "QR Codes";
                break;
            case "fileconverter":
                if (!path.matches("Downloads/File Converter/[A-Z0-9]+/.+")) throw new IOException("Converter");
                folder = path.substring("Downloads/".length(), path.lastIndexOf('/'));
                break;
            case "tree":
                folder = "Tree Explorer";
                break;
            case "python":
                if (!path.matches("Downloads/[^/]+[.]pdf")) throw new IOException("PDF");
                folder = "DedSec Terminal";
                break;
            case "shell":
                folder = "DedSec Terminal";
                break;
            default: throw new IOException("Private workspace");
        }
        String name = file.getName();
        for (String part : (folder + "/" + name).split("/")) {
            if (part.isEmpty() || part.equals(".") || part.equals("..") || part.indexOf('\\') >= 0 ||
                    part.equalsIgnoreCase(".nomedia") || part.matches(".*[\\p{Cntrl}].*"))
                throw new IOException("Invalid name");
        }
        String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        if (mime == null) mime = "application/octet-stream";
        String actual = Build.VERSION.SDK_INT >= 29
                ? modern(context.getContentResolver(), file, folder, mime)
                : legacy(context, file, folder, mime);
        return "Downloads/" + folder + "/" + actual;
    }

    @android.annotation.TargetApi(29)
    private static String modern(ContentResolver resolver, File file, String folder, String mime) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, file.getName());
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + folder + "/");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Downloads unavailable");
        boolean published = false;
        try {
            try (OutputStream out = resolver.openOutputStream(uri, "w")) {
                if (out == null) throw new IOException("Output unavailable");
                copy(file,out);
            }
            values.clear();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (resolver.update(uri, values, null, null) != 1) throw new IOException("Publish failed");
            published = true;
            // MediaStore chooses a unique name when another file already exists.
            try (Cursor row = resolver.query(uri, new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
                if (row != null && row.moveToFirst()) return row.getString(0);
            } catch (RuntimeException ignored) { /* already committed */ }
            return file.getName();
        } finally {
            if (!published) try { resolver.delete(uri, null, null); } catch (RuntimeException ignored) {}
        }
    }

    @SuppressWarnings("deprecation")
    private static String legacy(Context context, File file, String folder, String mime) throws IOException {
        File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getCanonicalFile();
        File dir = new File(downloads, folder);
        if (!dir.getCanonicalFile().equals(dir) || (!dir.mkdirs() && !dir.isDirectory()))
            throw new IOException("Downloads unavailable");
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        if (dot <= 0) dot = name.length();
        for (int n=0; n<1000; n++) {
            File dest = new File(dir, n == 0 ? name : name.substring(0,dot)+" ("+n+")"+name.substring(dot));
            if (!dest.createNewFile()) continue;
            try (FileOutputStream out = new FileOutputStream(dest)) {
                copy(file,out);
            } catch (IOException | RuntimeException error) {
                dest.delete();
                throw error;
            }
            MediaScannerConnection.scanFile(context,new String[]{dest.getPath()},new String[]{mime},null);
            return dest.getName();
        }
        throw new IOException("No free filename");
    }

    private static void copy(File file, OutputStream out) throws IOException {
        long expected = file.length(), written = 0;
        try (InputStream in = Files.newInputStream(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            byte[] data = new byte[65536];
            int count;
            while ((count = in.read(data)) != -1) {
                written += count;
                if (written > expected || Thread.currentThread().isInterrupted()) throw new IOException("Interrupted");
                out.write(data,0,count);
            }
        }
        if (written != expected) throw new IOException("Incomplete output");
    }
}
