import com.android.apksig.ApkSigner;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.zip.*;

/** Offline entrypoint. All arguments are fixed file names under an owner-only work directory. */
final class OwnerSigner {
    static final String CERT="0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0";
    static void require(boolean ok) throws IOException {if(!ok) throw new IOException();}
    static String hash(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }
    static byte[] read(String archive,String suffix,int size,int limit) throws IOException {
        Path file=Path.of(archive);
        require(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) && Files.size(file)==size);
        try(ZipInputStream in=new ZipInputStream(Files.newInputStream(file))){
            ZipEntry e=in.getNextEntry();
            require(e!=null && !e.isDirectory() && e.getName().endsWith(suffix));
            byte[] bytes=in.readNBytes(limit+1);
            require(bytes.length>0 && bytes.length<=limit && in.getNextEntry()==null);
            return bytes;
        }
    }
    static void half(char[] password,int offset,String id) throws IOException {
        byte[] b=read(id+".zip",id+".txt",140,34);
        try{
            require(b.length==32);
            for(int i=0;i<32;i++){
                require(b[i]>=33 && b[i]<=126);
                password[offset+i]=(char)b[i];
            }
        }finally{Arrays.fill(b,(byte)0);}
    }
    static void run(boolean sign) throws Exception {
        char[] password=new char[64];
        byte[] data=read("store.zip",".p12",4428,16384);
        try{
            require(hash(data).equals(Files.readString(Path.of("expected-store.sha256")).trim()));
            half(password,0,"A");
            half(password,32,"B");
            KeyStore store=KeyStore.getInstance("PKCS12");
            store.load(new ByteArrayInputStream(data),password);
            String alias="nexvary-mc";
            require(store.isKeyEntry(alias));
            X509Certificate cert=(X509Certificate)store.getCertificate(alias);
            cert.checkValidity();
            require(hash(cert.getEncoded()).equals(CERT));
            PrivateKey key=(PrivateKey)store.getKey(alias,password);
            byte[] challenge=new byte[64];
            new SecureRandom().nextBytes(challenge);
            Signature s=Signature.getInstance("SHA256withRSA");
            s.initSign(key); s.update(challenge);
            byte[] proof=s.sign();
            s.initVerify(cert); s.update(challenge);
            require(s.verify(proof));
            if(sign){
                File input=new File("unsigned.apk");
                require(hash(Files.readAllBytes(input.toPath())).equals(Files.readAllLines(Path.of("approval")).get(1)));
                var signer=new ApkSigner.SignerConfig.Builder("MC",key,List.of(cert)).build();
                new ApkSigner.Builder(List.of(signer)).setInputApk(input).setOutputApk(new File("signed.apk"))
                    .setV1SigningEnabled(false).setV2SigningEnabled(true).setV3SigningEnabled(true)
                    .setV4SigningEnabled(false).build().sign();
            }
        }finally{Arrays.fill(password,'\0'); Arrays.fill(data,(byte)0);}
    }
    public static void main(String[] args){
        try {
            require(args.length==1 && List.of("check","sign").contains(args[0]));
            run(args[0].equals("sign"));
            System.out.println("Owner certificate and private-key challenge verified");
        }catch(Exception e){
            System.err.println("Owner verification failed. No output approved.");
            System.exit(1);
        }
    }
}
