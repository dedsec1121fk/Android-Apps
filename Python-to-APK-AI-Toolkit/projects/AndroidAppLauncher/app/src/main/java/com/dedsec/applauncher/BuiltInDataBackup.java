package com.dedsec.applauncher;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.zip.*;

/** Portable files owned by built-ins sharing the launcher's Android UID. */
final class BuiltInDataBackup implements AutoCloseable {
    static final String PREFIX = "built-in/";
    static final long MAX_BYTES = 2L * 1024 * 1024 * 1024;
    static final int MAX_FILES = 12000;
    private static final String[] ROOTS = {
        "original_scripts", "dedsec-os/workspace", "linux-vm-custom.img", "dedsec-os/loading-screen.json",
        ".offline_survival_project/user_state.json",
        ".offline_survival_project/user_state.previous.json"
    };
    private final Path files;
    private final Path stage;
    private final List<String> entries = new ArrayList<>();
    private final List<Change> changes = new ArrayList<>();
    private long size;
    private boolean committed;
    private static final class Change {
        final Path destination, previous;
        boolean installed;
        Change(Path destination, Path previous) {
            this.destination = destination;
            this.previous = previous;
        }
    }

    BuiltInDataBackup(File files) throws IOException {
        this.files = files.toPath().toRealPath();
        stage = Files.createTempDirectory(this.files, ".module-restore-");
    }

    static boolean allowed(String name) {
        if (name.isEmpty() || name.length() > 900 || name.indexOf('\\') >= 0
            || name.codePoints().anyMatch(Character::isISOControl)) return false;
        String[] parts = name.split("/", -1);
        for (String part : parts) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")
                || part.equals("__pycache__") || part.endsWith(".new") || part.endsWith(".bak")) return false;
        }
        if (name.startsWith("original_scripts/")) return parts.length >= 4
            && parts[1].matches("[a-z0-9_]+") && (parts[2].equals("en") || parts[2].equals("el"));
        if (name.startsWith("dedsec-os/workspace/")) return true;
        for (int i = 2; i < ROOTS.length; i++) if (ROOTS[i].equals(name)) return true;
        return false;
    }

    static int write(File directory, ZipOutputStream zip) throws IOException {
        Path base = directory.toPath().toRealPath();
        long[] bytes = {0};
        int[] count = {0};
        for (String root : ROOTS) {
            Path source = base.resolve(root);
            if (!Files.exists(source, LinkOption.NOFOLLOW_LINKS)) continue;
            if (!source.toRealPath().equals(source)) throw new IOException("Unexpected linked backup path");
            Files.walkFileTree(source, new SimpleFileVisitor<Path>() {
                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes info) throws IOException {
                    String name = base.relativize(file).toString();
                    if (!info.isRegularFile() || !allowed(name)) return FileVisitResult.CONTINUE;
                    if (++count[0] > MAX_FILES) throw new IOException("Too many built-in data files");
                    checkEntrySize(name, info.size());
                    zip.putNextEntry(new ZipEntry(PREFIX + name));
                    try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                        bytes[0] += copy(input, zip, MAX_BYTES - bytes[0]);
                    }
                    zip.closeEntry();
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        return count[0];
    }

    void stage(String name, InputStream input) throws IOException {
        if (!allowed(name) || entries.size() >= MAX_FILES) throw new IOException("Invalid built-in data entry");
        Path incoming = stage.resolve("incoming").resolve(name);
        Files.createDirectories(incoming.getParent());
        try (OutputStream output = Files.newOutputStream(incoming, StandardOpenOption.CREATE_NEW)) {
            size += copy(input, output, MAX_BYTES - size);
        }
        checkEntrySize(name, Files.size(incoming));
        entries.add(name);
    }

    private static void checkEntrySize(String name, long bytes) throws IOException {
        if (name.startsWith("original_scripts/smartnotes/")) {
            String leaf=name.substring(name.lastIndexOf('/')+1);
            if ((leaf.equals(".private-notes-v1") || leaf.startsWith(".draft-") || leaf.equals(".smart_notes.json"))
                    && bytes>8L*1024*1024) throw new IOException("Smart Notes entry too large");
            if (leaf.equals(".private-notes-v1") && bytes<44) throw new IOException("Truncated private notebook");
        }
        if (name.equals("linux-vm-custom.img") && bytes > 128L * 1024 * 1024)
            throw new IOException("Linux image exceeds 128 MiB");
        if (name.equals("dedsec-os/loading-screen.json") && bytes > 48000)
            throw new IOException("Loading screen configuration exceeds 48000 bytes");
    }

    int count() { return entries.size(); }

    void apply() throws IOException {
        for (String name : entries) {
            Path destination = files.resolve(name);
            for (Path path = destination; !path.equals(files); path = path.getParent()) {
                if (Files.isSymbolicLink(path)) throw new IOException("Unexpected linked restore path");
            }
            Files.createDirectories(destination.getParent());
            Path previous = null;
            if (Files.exists(destination)) {
                if (!Files.isRegularFile(destination)) throw new IOException("Restore path is occupied");
                if(name.startsWith("original_scripts/smartnotes/")&&name.endsWith("/.private-notes-v1")){
                    Path incoming=stage.resolve("incoming").resolve(name);
                    if(Files.size(destination)!=Files.size(incoming)||
                        !java.util.Arrays.equals(Files.readAllBytes(destination),Files.readAllBytes(incoming)))
                        throw new IOException("Restore would overwrite a different private notebook");
                    continue;
                }
                previous = stage.resolve("previous").resolve(name);
                Files.createDirectories(previous.getParent());
                Files.move(destination, previous, StandardCopyOption.ATOMIC_MOVE);
            }
            Change change = new Change(destination, previous);
            changes.add(change);
            Files.move(stage.resolve("incoming").resolve(name), destination, StandardCopyOption.ATOMIC_MOVE);
            change.installed = true;
        }
    }

    void commit() { committed = true; }

    @Override public void close() throws IOException {
        if (!committed) {
            for (int i = changes.size() - 1; i >= 0; i--) {
                Change change = changes.get(i);
                if (change.installed) Files.deleteIfExists(change.destination);
                if (change.previous != null) {
                    Files.move(change.previous, change.destination, StandardCopyOption.ATOMIC_MOVE);
                }
            }
        }
        Files.walkFileTree(stage, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes info) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path directory, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static long copy(InputStream input, OutputStream output, long limit) throws IOException {
        byte[] buffer = new byte[65536];
        long size = 0;
        for (int read; (read = input.read(buffer)) != -1;) {
            size += read;
            if (size > limit) throw new IOException("Built-in data exceeds backup size limit");
            output.write(buffer, 0, read);
        }
        return size;
    }
}
