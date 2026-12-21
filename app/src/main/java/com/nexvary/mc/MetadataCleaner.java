package com.nexvary.mc;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import com.drew.imaging.*;
import com.drew.metadata.*;
import com.drew.metadata.exif.*;
import java.io.*;
import java.nio.file.Files;
import java.security.*;
import java.util.*;

final class MetadataCleaner {
    static final int LIMIT=24*1024*1024;
    static final class Unsupported extends IOException {}
    static final class Report {
        final Set<String> fields=new LinkedHashSet<>();
        final List<Integer> labels=new ArrayList<>();
        byte[] hash;
        File copy;
    }

    static byte[] digest(File file) throws IOException {
        try(InputStream in=new FileInputStream(file)){
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            byte[] block=new byte[32768];
            for(int n;(n=in.read(block))!=-1;) md.update(block,0,n);
            return md.digest();
        }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    // Serialize the first sweep with the first snapshot in each process.
    // Never remove a verified copy which a receiving app might still be reading.
    private static boolean swept;
    static synchronized void recover(Context c) throws IOException {
        if(swept) return;
        File[] cache=c.getCacheDir().listFiles();
        if(cache==null) throw new IOException();
        for(File f:cache){
            String name=f.getName();
            if((name.startsWith("input-") || name.startsWith("encoded-")) && name.endsWith(".tmp"))
                Files.deleteIfExists(f.toPath());
        }
        swept=true;
    }

    static File snapshot(Context c,Uri uri) throws IOException {
        recover(c);
        if(uri==null || !"content".equals(uri.getScheme()) || "com.nexvary.mc.copies".equals(uri.getAuthority())) throw new Unsupported();
        File f=null;
        try(InputStream src=c.getContentResolver().openInputStream(uri)){
            if(src==null) throw new IOException();
            BufferedInputStream in=new BufferedInputStream(src);
            in.mark(4);
            if(in.read()!=255 || in.read()!=216 || in.read()!=255) throw new Unsupported();
            in.reset();
            f=File.createTempFile("input-", ".tmp",c.getCacheDir());
            try(OutputStream out=new FileOutputStream(f)){
                byte[] block=new byte[32768];
                int total=0;
                for(int n;(n=in.read(block))!=-1;){
                    if((total+=n)>LIMIT) throw new Unsupported();
                    if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    out.write(block,0,n);
                }
            }
            return f;
        }catch(Throwable e){
            if(f!=null) Files.deleteIfExists(f.toPath());
            throw e;
        }
    }
    static Set<String> inspect(File file) throws IOException {
        try(InputStream in=new BufferedInputStream(new FileInputStream(file))){
            return Jpeg.scan(in,null);
        }
    }
    static Metadata read(File f) throws IOException {
        try{return ImageMetadataReader.readMetadata(f);}
        catch(ImageProcessingException e){throw new IOException(e);}
    }
    static Report preview(Context c,Uri uri) throws IOException {
        File f=snapshot(c,uri);
        try{
            Report r=new Report();
            r.hash=digest(f);
            r.fields.addAll(inspect(f));
            Metadata meta=read(f);
            if(meta.containsDirectoryOfType(GpsDirectory.class)) r.fields.add("GPS");
            if(meta.containsDirectoryOfType(ExifThumbnailDirectory.class)) r.labels.add(R.string.thumbnail);
            Set<Integer> ids=new HashSet<>();
            for(Directory d:meta.getDirectories()){
                if(d instanceof ExifDirectoryBase)
                    for(Tag t:d.getTags()) ids.add(t.getTagType());
            }
            if(ids.contains(271)||ids.contains(272)||ids.contains(42033)) r.labels.add(R.string.device);
            if(ids.contains(315)||ids.contains(33432)||ids.contains(42032)) r.labels.add(R.string.author);
            if(ids.contains(306)||ids.contains(36867)||ids.contains(36868)) r.labels.add(R.string.time);
            if(ids.contains(37510)) r.fields.add("UserComment");
            if(ids.contains(274)) r.fields.add("EXIF 0x0112");
            if(meta.hasErrors()) r.labels.add(R.string.partial);
            return r;
        }finally{Files.deleteIfExists(f.toPath());}
    }

    static void encode(File source,File encoded) throws IOException {
        Bitmap bmp=ImageDecoder.decodeBitmap(ImageDecoder.createSource(source),(decoder,info,s)->{
            long pixels=(long)info.getSize().getWidth()*info.getSize().getHeight();
            if(pixels>Math.min(16000000L,Runtime.getRuntime().maxMemory()/10) || !"image/jpeg".equals(info.getMimeType())) throw new IllegalArgumentException();
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
            decoder.setOnPartialImageListener(error->false);
        });
        try(OutputStream out=new FileOutputStream(encoded)){
            if(!bmp.compress(Bitmap.CompressFormat.JPEG,96,out)) throw new IOException();
        }finally{bmp.recycle();}
    }

    static File clean(Context c,Uri uri,Report before) throws IOException {
        File src=snapshot(c,uri);
        File encoded=null,copy=null;
        boolean done=false;
        try{
            if(!Arrays.equals(before.hash,digest(src))) throw new IOException();
            encoded=File.createTempFile("encoded-", ".tmp",c.getCacheDir());
            encode(src,encoded);
            File dir=new File(c.getCacheDir(),"verified");
            Files.createDirectories(dir.toPath());
            copy=Jpeg.reserve(dir);
            try(InputStream in=new BufferedInputStream(new FileInputStream(encoded));
                OutputStream out=new BufferedOutputStream(new FileOutputStream(copy))){
                Jpeg.scan(in,out);
            }
            if(!inspect(copy).isEmpty()) throw new IOException();
            Metadata check=read(copy);
            if(check.hasErrors()) throw new IOException();
            for(Directory d:check.getDirectories()){
                if(!(d instanceof com.drew.metadata.jpeg.JpegDirectory ||
                     d instanceof com.drew.metadata.jpeg.HuffmanTablesDirectory ||
                     d instanceof com.drew.metadata.file.FileTypeDirectory ||
                     d instanceof com.drew.metadata.file.FileSystemDirectory)) throw new IOException();
            }
            Bitmap decoded=BitmapFactory.decodeFile(copy.getPath());
            if(decoded==null) throw new IOException();
            decoded.recycle();
            if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            done=true;
            return copy;
        }finally{
            if(!done && copy!=null) Files.deleteIfExists(copy.toPath());
            if(encoded!=null) Files.deleteIfExists(encoded.toPath());
            Files.deleteIfExists(src.toPath());
        }
    }
}
