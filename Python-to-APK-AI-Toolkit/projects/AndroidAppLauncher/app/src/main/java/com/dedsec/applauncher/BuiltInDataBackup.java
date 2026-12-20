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

    private static boolean noteFile(String name) {
        return name.startsWith("original_scripts/smartnotes/") &&
            (name.endsWith("/.private-notes-v1") || name.endsWith("/.smart_notes.json")
             || name.substring(name.lastIndexOf('/')+1).startsWith(".draft-"));
    }

    private static boolean sameContents(Path a, Path b) throws IOException {
        if(Files.size(a)!=Files.size(b))return false;
        try(InputStream first=Files.newInputStream(a); DataInputStream second=new DataInputStream(Files.newInputStream(b))){
            byte[] x=new byte[16384],y=new byte[x.length];
            for(int n;(n=first.read(x))!=-1;){
                second.readFully(y,0,n);
                for(int i=0;i<n;i++)if(x[i]!=y[i])return false;
            }
            return second.read()==-1;
        }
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
                    if(name.endsWith(".bak")&&noteFile(name.substring(0,name.length()-4)))
                        throw new IOException("Recover pending Smart Notes changes before backup");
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

    static final String COMMIT_KEY="built_in_restore_id_v1";
    private static final String JOURNAL=".built-in-restore.pending";
    private static Path active;
    String transaction(){return stage.getFileName().toString();}

    // One writer in the HOME process. Publish a complete plan before the first
    // rename. The launcher preference commit records the same transaction ID.
    private void prepareJournal() throws IOException {
        synchronized(BuiltInDataBackup.class){
            if(active!=null||Files.exists(files.resolve(JOURNAL),LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Previous restore still pending");
            Path plan=stage.resolve("plan");
            try(FileOutputStream file=new FileOutputStream(plan.toFile());
                DataOutputStream out=new DataOutputStream(new BufferedOutputStream(file))){
                out.writeUTF(transaction());
                out.writeInt(entries.size());
                for(String name:entries){
                    Path path=files.resolve(name);
                    checkPath(files,path);
                    out.writeUTF(name);
                    out.writeBoolean(Files.exists(path,LinkOption.NOFOLLOW_LINKS));
                }
                out.flush();
                file.getFD().sync();
            }
            Files.move(plan,files.resolve(JOURNAL),StandardCopyOption.ATOMIC_MOVE);
            active=stage;
        }
    }

    private static void checkPath(Path base,Path path)throws IOException{
        for(Path p=path;!p.equals(base);p=p.getParent())
            if(Files.isSymbolicLink(p))throw new IOException("Linked restore path");
    }

    static synchronized void recover(File directory,String lastCommit)throws IOException{
        if(active!=null)return;
        Path root=directory.toPath().toRealPath(), journal=root.resolve(JOURNAL);
        if(!Files.exists(journal,LinkOption.NOFOLLOW_LINKS))return;
        Path work;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(
                Files.newInputStream(journal,LinkOption.NOFOLLOW_LINKS)))){
            String id=in.readUTF();
            if(!id.matches("[.]module-restore-[a-zA-Z0-9_-]+"))throw new IOException("Invalid restore ID");
            work=root.resolve(id);
            if(!Files.isDirectory(work,LinkOption.NOFOLLOW_LINKS))throw new IOException("Restore data missing");
            int count=in.readInt();
            if(count<0||count>MAX_FILES)throw new IOException("Invalid recovery count");
            if(!id.equals(lastCommit)){
                for(int i=0;i<count;i++){
                    String name=in.readUTF();
                    boolean existed=in.readBoolean();
                    if(!allowed(name))throw new IOException("Invalid recovery entry");
                    Path dest=root.resolve(name), old=work.resolve("previous").resolve(name);
                    Path incoming=work.resolve("incoming").resolve(name);
                    checkPath(root,dest);checkPath(root,old);checkPath(root,incoming);
                    if(existed&&Files.isRegularFile(old,LinkOption.NOFOLLOW_LINKS))
                        Files.move(old,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                    else if(!existed&&!Files.exists(incoming,LinkOption.NOFOLLOW_LINKS)
                            &&Files.isRegularFile(dest,LinkOption.NOFOLLOW_LINKS))Files.delete(dest);
                }
            }
        }
        Files.delete(journal);
        clean(work);
    }

    void apply() throws IOException {
        prepareJournal();
        for (String name : entries) {
            Path destination = files.resolve(name);
            for (Path path = destination; !path.equals(files); path = path.getParent()) {
                if (Files.isSymbolicLink(path)) throw new IOException("Unexpected linked restore path");
            }
            if(noteFile(name)&&Files.exists(destination.resolveSibling(destination.getFileName()+".bak"),LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Recover pending Smart Notes changes before restore");
            Files.createDirectories(destination.getParent());
            Path previous = null;
            if (Files.exists(destination)) {
                if (!Files.isRegularFile(destination)) throw new IOException("Restore path is occupied");
                if(name.startsWith("original_scripts/smartnotes/")&&name.endsWith("/.private-notes-v1")){
                    Path incoming=stage.resolve("incoming").resolve(name);
                    if(!sameContents(destination,incoming))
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
        try{
        if (!committed) {
            for (int i = changes.size() - 1; i >= 0; i--) {
                Change change = changes.get(i);
                if (change.installed) Files.deleteIfExists(change.destination);
                if (change.previous != null) {
                    Files.move(change.previous, change.destination, StandardCopyOption.ATOMIC_MOVE);
                }
            }
        }
        synchronized(BuiltInDataBackup.class){
            if(stage.equals(active))Files.deleteIfExists(files.resolve(JOURNAL));
        }
        }finally{
            synchronized(BuiltInDataBackup.class){if(stage.equals(active))active=null;}
        }
        clean(stage);
    }

    private static void clean(Path stage)throws IOException{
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
