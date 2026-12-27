package com.nexvary.mc;

import static org.junit.Assert.*;
import android.app.ActivityManager;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.*;
import org.junit.*;

/** A36: synthetic fixtures on disposable emulators. No paths or user data in evidence. */
public final class PerformanceTest {
    private final Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final Context harness=InstrumentationRegistry.getInstrumentation().getContext();
    private final ContentResolver cr=app.getContentResolver();
    private final List<Uri> temporary=new ArrayList<>();
    private final Runtime vm=Runtime.getRuntime();
    private PrintWriter log;
    private long ram;
    private String version;

    private interface Writer { void write(OutputStream out) throws IOException; }
    private Uri fixture(String extension,String mime,Writer writer) throws IOException {
        ContentValues values=new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME,"synthetic-"+UUID.randomUUID()+"."+extension);
        values.put(MediaStore.MediaColumns.MIME_TYPE,mime);
        Uri uri=Objects.requireNonNull(cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values));
        temporary.add(uri);
        try(OutputStream out=new BufferedOutputStream(Objects.requireNonNull(cr.openOutputStream(uri)))) {
            writer.write(out);
        }
        return uri;
    }

    private Uri asset(String name,String mime) throws IOException {
        return fixture(name.endsWith("b64")?"heic":name.substring(name.lastIndexOf('.')+1),mime,out->{
            try(InputStream in=harness.getAssets().open(name);
                InputStream stream=name.endsWith("b64")?Base64.getMimeDecoder().wrap(in):in) {
                byte[] buf=new byte[8192];
                for(int n;(n=stream.read(buf))!=-1;) out.write(buf,0,n);
            }
        });
    }

    static void chunk(DataOutputStream out,String tag,byte[] bytes) throws IOException {
        CRC32 crc=new CRC32();
        crc.update(tag.getBytes(StandardCharsets.US_ASCII));
        crc.update(bytes);
        out.writeInt(bytes.length); out.writeBytes(tag); out.write(bytes); out.writeInt((int)crc.getValue());
    }

    // Full, valid PNGs. Generate one grayscale+alpha row at a time to avoid allocating
    // the 432 MB ARGB surface that a 108 MP bitmap would otherwise require.
    private Uri png(int w,int h,boolean large) throws IOException {
        return fixture("png","image/png",stream->{
            DataOutputStream out=new DataOutputStream(stream);
            out.writeLong(0x89504e470d0a1a0aL);
            byte[] header={(byte)(w>>24),(byte)(w>>16),(byte)(w>>8),(byte)w,
                    (byte)(h>>24),(byte)(h>>16),(byte)(h>>8),(byte)h,8,4,0,0,0};
            chunk(out,"IHDR",header);
            chunk(out,"tEXt","Author\0Synthetic".getBytes(StandardCharsets.US_ASCII));
            if(large) {
                byte[] privateData=new byte[64*1024];
                for(int i=0;i<23*16;i++) chunk(out,"vpAg",privateData);
            }
            Deflater z=new Deflater(Deflater.BEST_SPEED);
            try {
                byte[] row=new byte[w*2+1],block=new byte[65536];
                for(int x=0;x<w;x++) {
                    row[2*x+1]=(byte)(x%128);
                    row[2*x+2]=(byte)(x%64*4);
                }
                for(int y=0;y<h;y++) {
                    row[1]=(byte)y;
                    z.setInput(row);
                    while(!z.needsInput()) {
                        int n=z.deflate(block);
                        if(n>0) chunk(out,"IDAT",Arrays.copyOf(block,n));
                    }
                }
                z.finish();
                while(!z.finished()) {
                    int n=z.deflate(block);
                    if(n>0) chunk(out,"IDAT",Arrays.copyOf(block,n));
                }
            } finally { z.end(); }
            chunk(out,"IEND",new byte[0]);
        });
    }

    private long scratchBytes() {
        long bytes=0;
        File[] files=app.getCacheDir().listFiles();
        if(files!=null) for(File f:files) {
            String n=f.getName();
            if(n.endsWith(".tmp") && (n.startsWith("input-") || n.startsWith("encoded-")))
                bytes+=f.length();
        }
        return bytes;
    }

    private final class Meter extends Thread {
        long start, cpu, initial, last, maxPss, maxJava, maxNative, maxScratch, count;
        long input,output,latency=-1;
        int verified,rejected;
        volatile boolean done;
        void sample() {
            last=Debug.getPss();
            maxPss=Math.max(last,maxPss);
            maxJava=Math.max(maxJava,vm.totalMemory()-vm.freeMemory());
            maxNative=Math.max(maxNative,Debug.getNativeHeapAllocatedSize());
            maxScratch=Math.max(maxScratch,scratchBytes());
            count++;
        }
        void begin() {
            sample(); initial=last;
            cpu=android.os.Process.getElapsedCpuTime(); start=SystemClock.elapsedRealtime();
            start();
        }
        @Override public void run() {
            while(!done) {
                sample();
                try { Thread.sleep(50); } catch(InterruptedException e) { return; }
            }
        }
        void finish(String name) throws Exception {
            long elapsed=SystemClock.elapsedRealtime()-start;
            long spent=android.os.Process.getElapsedCpuTime()-cpu;
            done=true;
            join(5000);
            assertFalse(isAlive());
            sample();
            log.println(name+","+Build.VERSION.SDK_INT+","+version+","+Build.SUPPORTED_ABIS[0]+","+
                    ram+","+vm.maxMemory()+","+verified+","+rejected+","+elapsed+","+spent+","+
                    count+","+initial+","+maxPss+","+last+","+maxJava+","+maxNative+","+
                    maxScratch+","+input+","+output+","+latency);
            assertFalse(log.checkError());
            assertEquals("leftover snapshots",0L,scratchBytes());
        }
    }

    private void runBatch(String name,int n,Uri... input) throws Exception {
        Meter meter=new Meter();
        meter.begin();
        try {
            for(int i=0;i<n;i++) {
                Uri u=input[i%input.length];
                MetadataCleaner.Report report=MetadataCleaner.preview(app,u);
                meter.input+=report.size;
                File verified=MetadataCleaner.clean(app,u,report);
                try {
                    assertTrue(verified.length()>0);
                    meter.output+=verified.length();
                    meter.verified++;
                } finally { Files.delete(verified.toPath()); }
            }
            assertEquals(n,meter.verified);
        } finally { meter.finish(name); }
    }

    private void reject(String name,Uri uri) throws Exception {
        Meter meter=new Meter();
        meter.begin();
        try {
            try { MetadataCleaner.preview(app,uri); fail("unexpected acceptance: "+name); }
            catch(MetadataCleaner.Unsupported expected) {
                assertEquals(name.startsWith("heif")?"HEIF":"LIMIT",expected.getMessage());
                meter.rejected++;
            }
        } finally { meter.finish(name); }
    }

    private void cancel(Uri big) throws Exception {
        MetadataCleaner.Report report=MetadataCleaner.preview(app,big);
        Meter meter=new Meter();
        AtomicReference<Throwable> result=new AtomicReference<>();
        Thread worker=new Thread(()->{
            try {
                File unexpected=MetadataCleaner.clean(app,big,report);
                Files.delete(unexpected.toPath());
                result.set(new AssertionError("published cancelled work"));
            } catch(Throwable outcome) { result.set(outcome); }
        });
        meter.begin();
        try {
            worker.start();
            long deadline=SystemClock.elapsedRealtime()+15000;
            while(worker.isAlive() && scratchBytes()==0 && SystemClock.elapsedRealtime()<deadline)
                SystemClock.sleep(1);
            long start=SystemClock.elapsedRealtime();
            worker.interrupt();
            worker.join(15000);
            meter.latency=SystemClock.elapsedRealtime()-start;
            assertFalse("cancel timeout",worker.isAlive());
            assertTrue("expected cooperative cancellation",result.get() instanceof InterruptedIOException);
        } finally { meter.finish("interrupt-large"); }
    }

    @Test public void boundedSerialStress() throws Exception {
        version=app.getPackageManager().getPackageInfo(app.getPackageName(),0).versionName;
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
        app.getSystemService(ActivityManager.class).getMemoryInfo(info);
        ram=info.totalMem;
        try(PrintWriter output=new PrintWriter(app.openFileOutput("performance.csv",0))) {
            log=output;
            log.println("scenario,api,version,abi,ram_bytes,heap_limit_bytes,verified,rejected,wall_ms,cpu_ms,"+
                    "samples,start_pss_kib,max_sampled_pss_kib,end_pss_kib,max_sampled_java_bytes,"+
                    "max_sampled_native_bytes,max_sampled_scratch_bytes,logical_input_bytes,verified_bytes,cancel_ms");
            Uri jpeg=asset("1.jpg","image/jpeg");
            for(int n:new int[]{1,10,50,100}) runBatch("jpeg-"+n,n,jpeg);
            runBatch("jpeg-repeat-1",100,jpeg);
            runBatch("jpeg-repeat-2",100,jpeg);
            Uri small=asset("other.png","image/png");
            Uri webp=asset("other.webp","image/webp");
            Uri pdf=asset("metadata.pdf","application/pdf");
            Uri heic=asset("heif.b64","image/heic");
            runBatch("mixed",20,jpeg,small,webp,pdf);
            Bitmap decoder;
            try(InputStream in=cr.openInputStream(heic)) { decoder=BitmapFactory.decodeStream(in); }
            if(decoder==null) reject("heif-no-codec",heic);
            else {
                decoder.recycle();
                runBatch("heif",1,heic);
                runBatch("mixed-with-heif",10,jpeg,small,webp,pdf,heic);
            }
            Uri big=png(256,256,true);
            if(Build.VERSION.SDK_INT==35){
                Uri[] group=new Uri[20];
                Arrays.fill(group,jpeg);
                group[0]=big;
                group[1]=small;
                group[2]=webp;
                group[3]=pdf;
                runBatch("mixed-1000-over-1GiB",1000,group);
            }
            cancel(big);
            runBatch("png-23MiB",1,big);
            for(int[] wh:new int[][]{{4096,4096},{6000,4000},{8000,6000},{8000,8000},{12000,9000},{16320,12240},{20000,10000}}) {
                Uri oversize=png(wh[0],wh[1],false);
                runBatch("png-"+wh[0]*wh[1]/1000000+"MP",1,oversize);
            }
            Uri alpha=png(4000,3000,false);
            if(vm.maxMemory()/10>=12000000L) {
                runBatch("png-alpha-12MP",1,alpha);
                Uri photo=fixture("jpg","image/jpeg",stream->{
                    Bitmap image=Bitmap.createBitmap(4000,3000,Bitmap.Config.ARGB_8888);
                    try {
                        Canvas canvas=new Canvas(image);
                        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                        paint.setShader(new LinearGradient(0,0,4000,3000,Color.CYAN,Color.BLUE,Shader.TileMode.CLAMP));
                        canvas.drawPaint(paint);
                        paint.setShader(null);
                        Random seeded=new Random(36);
                        for(int i=0;i<600;i++) {
                            paint.setColor(0xff000000|seeded.nextInt(0x1000000));
                            canvas.drawCircle(seeded.nextInt(4000),seeded.nextInt(3000),20+seeded.nextInt(120),paint);
                        }
                        assertTrue(image.compress(Bitmap.CompressFormat.JPEG,94,stream));
                    } finally { image.recycle(); }
                });
                runBatch("jpeg-12MP",1,photo);
            } else runBatch("png-12MP-low-heap",1,alpha);
            runBatch("jpeg-after-stress",100,jpeg);
            output.println("complete,"+Build.VERSION.SDK_INT);
            assertFalse(output.checkError());
        } finally {
            for(Uri uri:temporary) cr.delete(uri,null,null);
        }
    }
}
