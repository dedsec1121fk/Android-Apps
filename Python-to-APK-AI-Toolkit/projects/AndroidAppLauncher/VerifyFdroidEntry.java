import java.io.*;
import java.security.*;
import java.util.*;
import java.util.jar.*;
import java.nio.file.*;

class VerifyFdroidEntry {
    public static void main(String[] args) throws Exception {
        // Official F-Droid repository certificate (not the APK signing key).
        String expected="43238d512c1e5eb2d6569f4a3afbf5523418b82e0a3ed1552770abb9a9c9ccab";
        try(JarFile jar=new JarFile(args[0],true)){
            JarEntry entry=jar.getJarEntry("entry.json");
            if(entry==null||entry.getSize()<1||entry.getSize()>4*1024*1024)
                throw new SecurityException("Invalid signed repository entry");
            byte[] data;
            try(InputStream input=jar.getInputStream(entry)){data=input.readAllBytes();}
            CodeSigner[] signers=entry.getCodeSigners();
            if(signers==null||signers.length!=1)throw new SecurityException("Unsigned repository entry");
            byte[] certificate=signers[0].getSignerCertPath().getCertificates().get(0).getEncoded();
            String actual=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate));
            if(!expected.equals(actual))throw new SecurityException("Untrusted F-Droid repository signer");
            Files.write(Path.of(args[1]),data);
        }
    }
}
