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
    // Keep headroom without counting cache that Android might reclaim mid-review.
    static boolean hasStageSpace(File file,long additionalBytes){
        return new android.os.StatFs(file.getParent()).getAvailableBytes()>=additionalBytes+32L*1024*1024;
    }
    // Container offsets and chunk sizes are signed ints. The disk budget is checked first.
    static final int LIMIT=Integer.MAX_VALUE-64;
    static final class CorruptImage extends IOException {}
    static final class Unsupported extends IOException {
        boolean signatureHint;
        long bound;
        String unit="";
        Unsupported(String reason,long bound,String unit){
            super(reason);
            this.bound=bound;
            this.unit=unit;
        }
        Unsupported(){this("FORMAT");}
        Unsupported(String reason){super(reason);}
    }
    static final class Report {
        Diagnostic issue;
        int images,supported,tagged,skipped;
        boolean deep,stage;
        volatile File staged;
        java.util.function.BooleanSupplier cancelled=()->false;
        void discard() {
            File f=staged;
            if(f!=null) {
                try { Files.deleteIfExists(f.toPath()); staged=null; }
                catch(IOException|SecurityException ignored){/* Recovery also sweeps at next start. */}
            }
        }
        int previewEdge=96;
        Bitmap thumbnail,afterThumbnail;
        final Set<String> fields=new LinkedHashSet<>();
        final List<Integer> labels=new ArrayList<>();
        final Set<String> retained=new LinkedHashSet<>();
        String format;
        int width,height,pages,orientation,frames;
        long size=-1;
        boolean convert,nativeHeif,reencoded;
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
            if(name.matches("pending-[a-f0-9-]{36}\\.idx") && System.currentTimeMillis()-f.lastModified()>86400000L)
                Files.deleteIfExists(f.toPath());
            if((name.startsWith("input-") || name.startsWith("encoded-")) && name.endsWith(".tmp"))
                Files.deleteIfExists(f.toPath());
        }
        VerifiedFiles.expire(new File(c.getCacheDir(),"verified"),System::currentTimeMillis);
        swept=true;
    }

    static File snapshot(Context c,Uri uri) throws IOException {
        return snapshot(c,uri,new Diagnostic(),new Report());
    }
    static File snapshot(Context c,Uri uri,Diagnostic issue,Report report) throws IOException {
        issue.phase="RECEIVE";
        recover(c);
        if(uri==null || !"content".equals(uri.getScheme()) || "com.nexvary.mc.copies".equals(uri.getAuthority())) throw new Unsupported();
        issue.phase="OPEN";
        File f=null;
        try(InputStream src=c.getContentResolver().openInputStream(uri)){
            if(src==null) throw new IOException();
            BufferedInputStream in=new BufferedInputStream(src);
            issue.phase="WRITE";
            f=File.createTempFile("input-", ".tmp",c.getCacheDir());
            try(OutputStream out=new FileOutputStream(f)){
                byte[] block=new byte[32768];
                long total=0, nextCheck=0;
                while(true){
                    if(report.cancelled.getAsBoolean()) throw new InterruptedIOException();
                    issue.phase="READ";
                    int n=in.read(block);
                    if(n==-1) break;
                    if(n==0) throw new IOException();
                    total+=n;
                    if(total>LIMIT){
                        report.size=Math.max(total,report.size);
                        throw new Unsupported("FILE_SIZE_LIMIT",LIMIT,"B");
                    }
                    if(total>=nextCheck){
                        if(!hasStageSpace(f,n)) throw new Unsupported("SPACE");
                        nextCheck=total+1048576;
                    }
                    if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    issue.phase="WRITE";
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
        return preview(c,uri,new Report(),new Diagnostic());
    }
    static Report preview(Context c,Uri uri,Report r,Diagnostic issue) throws IOException {
        r.issue=issue;
        File f=snapshot(c,uri,issue,r);
        try{
            Report result=inspectSnapshot(f,r,issue);
            if(r.stage && r.pages==0) r.thumbnail=thumbnail(f,r);
            if(r.stage){
                if(!hasStageSpace(f,0)) throw new Unsupported("SPACE");
                r.staged=f;
            }
            return result;
        }finally{if(r.staged==null) Files.deleteIfExists(f.toPath());}
    }
    private static Bitmap thumbnail(File f,Report r){
        if("TIFF".equals(r.format) || r.width<=0 || r.height<=0 || (long)r.width*r.height>24000000L || f.length()>(32L<<20))
            return null;
        try{
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f),(decoder,info,source)->{
                int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                if((long)w*h>24000000L) throw new IllegalArgumentException();
                decoder.setTargetSampleSize(Math.max(1,(Math.max(w,h)+r.previewEdge-1)/r.previewEdge));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        }catch(IOException|RuntimeException|OutOfMemoryError ignored){return null;}
    }

    static Report inspectSnapshot(File f,Report r,Diagnostic issue) throws IOException {
        {
            issue.phase="DETECT";
            r.hash=digest(f);
            r.size=f.length();
            r.format=FormatDetector.detect(f);
            issue.phase="VALIDATE";
            issue.phase="ANALYZE";
            switch(r.format){
                case "TIFF": Tiff.inspect(f,r); return r;
                case "GIF": Gif.inspect(f,r); return r;
                case "PNG": case "WEBP": Raster.inspect(f,r); return r;
                case "AVIF": case "HEIF": Heif.inspect(f,r); return r;
                case "PDF": PdfProcessor.inspect(f,r); return r;
                case "JPEG": break;
                default: throw new Unsupported();
            }
            try{r.fields.addAll(inspect(f));}
            catch(Jpeg.Malformed bad){throw new CorruptImage();}
            catch(Jpeg.UnsupportedEncoding unsupported){throw new Unsupported("JPEG");}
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
            if(ids.contains(305)) r.fields.add("Software");
            if(ids.contains(33432)) r.fields.add("Copyright");
            if(ids.contains(42033)||ids.contains(42037)) r.fields.add("Serial");
            if(ids.contains(271)) r.fields.add("Make");
            if(ids.contains(272)) r.fields.add("Model");
            if(ids.contains(315)||ids.contains(42032)) r.fields.add("Author");
            if(ids.contains(306)) r.fields.add("DateTime");
            if(ids.contains(36867)) r.fields.add("DateTimeOriginal");
            if(ids.contains(36868)) r.fields.add("DateTimeDigitized");
            if(r.labels.contains(R.string.thumbnail)) r.fields.add("Thumbnail");
            ExifIFD0Directory dir=meta.getFirstDirectoryOfType(ExifIFD0Directory.class);
            Integer orientation=dir==null?null:dir.getInteger(274);
            if(ids.contains(274) && (orientation==null||orientation<1||orientation>8))
                throw new Unsupported("ORIENTATION");
            r.orientation=orientation==null?0:orientation;
            if(meta.hasErrors()) r.labels.add(R.string.partial);
            r.reencoded=meta.hasErrors() || (orientation!=null && orientation!=1)
                || r.fields.contains("ICC") || r.fields.contains("APP14");
            BitmapFactory.Options bounds=new BitmapFactory.Options();
            bounds.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(f.getPath(),bounds);
            if(bounds.outWidth<=0 || bounds.outHeight<=0) throw new IOException();
            boolean rotate=orientation!=null && orientation>=5;
            r.width=rotate?bounds.outHeight:bounds.outWidth;
            r.height=rotate?bounds.outWidth:bounds.outHeight;
            if((long)r.width*r.height>maxPixels()) throw new Unsupported("LIMIT",maxPixels(),"px");
            return r;
        }
    }

    private static long maxPixels(){
        return Runtime.getRuntime().maxMemory()/10;
    }

    private static Bitmap decode(File source) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(source),(decoder,info,s)->{
            long pixels=(long)info.getSize().getWidth()*info.getSize().getHeight();
            if(pixels>maxPixels() || !"image/jpeg".equals(info.getMimeType())) throw new IllegalArgumentException();
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
            decoder.setOnPartialImageListener(error->false);
        });
    }

    // Retain a digest, not a second full ARGB bitmap. Check every row in display sRGB.
    private static byte[] pixelDigest(Bitmap b) throws IOException {
        try{
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            int width=b.getWidth();
            int[] row=new int[width];
            java.nio.ByteBuffer bytes=java.nio.ByteBuffer.allocate(4*width);
            java.nio.IntBuffer values=bytes.asIntBuffer();
            for(int y=0;y<b.getHeight();y++){
                if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                b.getPixels(row,0,width,0,y,width,1);
                values.position(0);
                values.put(row);
                d.update(bytes.array());
            }
            return d.digest();
        }catch(NoSuchAlgorithmException e){throw new IOException(e);}
    }
    private static void jpeg(File src,File encoded,File copy,Report report) throws IOException {
        Bitmap input=decode(src);
        try{
            if(input.getWidth()!=report.width || input.getHeight()!=report.height) throw new IOException();
            boolean strippedReady=false;
            // A color marker does not by itself prove that the JPEG scan needs encoding.
            // Compare the complete decoded sRGB image before committing to either path.
            if(report.reencoded && report.orientation<=1 && !report.labels.contains(R.string.partial)
                    && (report.fields.contains("ICC") || report.fields.contains("APP14"))){
                try(InputStream srcBytes=new BufferedInputStream(new FileInputStream(src));
                    OutputStream stripped=new BufferedOutputStream(new FileOutputStream(copy))){
                    Jpeg.scan(srcBytes,stripped);
                }
                Bitmap candidate=decode(copy);
                try{
                    if(input.sameAs(candidate)){report.reencoded=false;strippedReady=true;}
                }finally{candidate.recycle();}
            }
            boolean large=(long)report.width*report.height>=4000000;
            byte[] pixels=null;
            if(large && !report.reencoded){
                pixels=pixelDigest(input);
                input.recycle();
            }
            if(report.reencoded){
                report.issue.phase="ENCODE";
                try(OutputStream out=new FileOutputStream(encoded)){
                    if(!input.compress(Bitmap.CompressFormat.JPEG,96,out)) throw new IOException();
                }
            }
            if(!strippedReady) try(InputStream in=new BufferedInputStream(new FileInputStream(report.reencoded?encoded:src));
                OutputStream out=new BufferedOutputStream(new FileOutputStream(copy))){
                Jpeg.scan(in,out);
            }
            report.issue.phase="VERIFY";
            if(!inspect(copy).isEmpty()) throw new IOException();
            Metadata check=read(copy);
            if(check.hasErrors()) throw new IOException();
            for(Directory d:check.getDirectories()){
                if(!(d instanceof com.drew.metadata.jpeg.JpegDirectory ||
                     d instanceof com.drew.metadata.jpeg.HuffmanTablesDirectory ||
                     d instanceof com.drew.metadata.file.FileTypeDirectory ||
                     d instanceof com.drew.metadata.file.FileSystemDirectory)) throw new IOException();
            }
            Bitmap decoded=decode(copy);
            try{
                if(decoded.getWidth()!=report.width || decoded.getHeight()!=report.height) throw new IOException();
                if(!report.reencoded){
                    if(pixels!=null?!Arrays.equals(pixels,pixelDigest(decoded)):!input.sameAs(decoded)) throw new IOException();
                }else{
                    // Sample a grid in oriented sRGB. This is a quality gate, not a losslessness claim.
                    long error=0,count=0;
                    for(int y=0;y<report.height;y+=Math.max(1,report.height/128))
                        for(int x=0;x<report.width;x+=Math.max(1,report.width/128)){
                            int a=input.getPixel(x,y),b=decoded.getPixel(x,y);
                            error+=Math.abs(Color.red(a)-Color.red(b))+Math.abs(Color.green(a)-Color.green(b))
                                +Math.abs(Color.blue(a)-Color.blue(b));
                            count+=3;
                        }
                    if(error>12*count) throw new IOException();
                }
            }finally{decoded.recycle();}
        }finally{input.recycle();}
    }

    static File clean(Context c,Uri uri,Report before) throws IOException {
        if(before.issue==null) before.issue=new Diagnostic();
        File src=before.staged;
        before.staged=null;
        if(src==null){
            if(before.stage) throw new FileNotFoundException();
            src=snapshot(c,uri,before.issue,before);
        }
        before.issue.phase="VALIDATE";
        File encoded=null,copy=null;

        try{
            if(!Arrays.equals(before.hash,digest(src)) || !FormatDetector.detect(src).equals(before.format))
                throw new IOException();
            File cache=c.getCacheDir();
            File dir=new File(cache,"verified");
            Files.createDirectories(dir.toPath());
            String suffix=switch(before.format){
                case "JPEG" -> ".jpg";
                case "AVIF" -> ".avif";
                case "HEIF" -> before.convert?".png":".heic";
                case "PNG" -> ".png";
                case "GIF" -> ".gif";
                case "TIFF" -> ".tiff";
                case "WEBP" -> ".webp";
                case "PDF" -> ".pdf";
                default -> throw new Unsupported();
            };
            // Stage outside the FileProvider root. Only a successful verifier can publish a copy.
            if(!hasStageSpace(src,src.length())) throw new Unsupported("SPACE");
            encoded=File.createTempFile("encoded-", ".tmp",cache);
            before.issue.phase="CLEAN";
            switch(before.format){
                case "JPEG":
                    File scratch=File.createTempFile("encoded-", ".tmp",cache);
                    try{jpeg(src,scratch,encoded,before);}
                    finally{Files.deleteIfExists(scratch.toPath());}
                    break;
                case "TIFF": Tiff.clean(src,encoded,before); break;
                case "GIF": Gif.clean(src,encoded,before); break;
                case "PNG": case "WEBP": Raster.clean(src,encoded,before); break;
                case "PDF": PdfProcessor.clean(src,encoded,before); break;
                case "AVIF": case "HEIF": Heif.clean(src,encoded,before); break;
                default: throw new Unsupported();
            }
            if(before.cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            before.issue.phase="VERIFY";
            String expected=before.convert && before.format.equals("HEIF")?"PNG":before.format;
            if(!expected.equals(FormatDetector.detect(encoded))) throw new IOException();
            if(before.stage && before.pages==0 && before.thumbnail!=null)
                before.afterThumbnail=thumbnail(encoded,before);
            if(before.cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            Files.delete(src.toPath());
            before.issue.phase="WRITE";
            copy=new File(dir,"MC-"+UUID.randomUUID()+suffix);
            Files.move(encoded.toPath(),copy.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE);

            return copy;
        }finally{
            // The destination is never created until the final atomic move.
            if(encoded!=null) Files.deleteIfExists(encoded.toPath());
            Files.deleteIfExists(src.toPath());
        }
    }
}
