package com.nexvary.mc;

import static org.junit.Assert.*;
import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.util.Base64;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.*;

public class HeifDeviceTest {
    @Test public void avifRequiresPlatformSupportAndAnExactPixelMatch() throws IOException {
        try(InputStream in=inst.getContext().getAssets().open("avif-still.avif")){
            Files.copy(in,source.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        byte[] original=Files.readAllBytes(source.toPath());
        assertEquals("AVIF",FormatDetector.detect(source));
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        Bitmap before=null;
        String result;
        try{
            try{before=display(source);}catch(IOException | IllegalArgumentException noCodec){
                // The same device must also refuse the cleaning operation.
            }
            if(before==null){
                try{Heif.inspect(source,r);fail("Accepted without decoder");}
                catch(MetadataCleaner.Unsupported expected){
                    assertTrue(Arrays.asList("DECODE","HEIF").contains(expected.getMessage()));
                }
                assertEquals(0,output.length());
                result="UNAVAILABLE_SAFE_REFUSAL";
            }else{
                Heif.inspect(source,r);
                Heif.clean(source,output,r);
                Bitmap after=display(output);
                try{assertTrue(before.sameAs(after));}finally{after.recycle();}
                assertTrue(r.retained.contains("AV1"));
                assertEquals("AVIF",FormatDetector.detect(output));
                assertFalse(new String(Files.readAllBytes(output.toPath()),StandardCharsets.ISO_8859_1)
                        .contains("Synthetic Name"));
                result="PASS";
            }
        }finally{if(before!=null) before.recycle();}
        assertArrayEquals(original,Files.readAllBytes(source.toPath()));
        try(OutputStream out=inst.getTargetContext().openFileOutput("avif.txt",0)){
            out.write((result+"\n").getBytes(StandardCharsets.US_ASCII));
        }
    }
    private final Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    private File source,output;

    @Before public void setup() throws IOException {
        File cache=inst.getTargetContext().getCacheDir();
        source=File.createTempFile("sample-", ".heic", cache);
        output=File.createTempFile("clean-", ".tmp", cache);
    }

    @After public void cleanup() throws IOException {
        if (source!=null) Files.deleteIfExists(source.toPath());
        if (output!=null) Files.deleteIfExists(output.toPath());
    }

    private byte[] load(String suffix) throws IOException {
        try (InputStream in=inst.getContext().getAssets().open("heif"+suffix+".b64")) {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] chunk=new byte[2048];
            for (int n;(n=in.read(chunk))!=-1;) out.write(chunk,0,n);
            byte[] fixture=Base64.decode(out.toByteArray(),Base64.DEFAULT);
            Files.write(source.toPath(),fixture);
            return fixture;
        }
    }

    private static Bitmap display(File f) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f),
                (d,i,s)->d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE));
    }

    private void checkOutput(boolean png, Bitmap original, byte[] fixture) throws IOException {
        byte[] data=Files.readAllBytes(output.toPath());
        String content=new String(data,StandardCharsets.ISO_8859_1);
        assertTrue(png ? content.startsWith("\u0089PNG") : content.startsWith("ftypheic",4));
        for (String marker:Arrays.asList("HEIF-42","HEIF-XMP-42","RC2","HEIF-PRIVATE-UUID","2012:03:04"))
            assertFalse(content.contains(marker));
        Bitmap decoded=display(output);
        try { assertTrue(decoded.sameAs(original)); }
        finally { decoded.recycle(); }
        assertArrayEquals(fixture,Files.readAllBytes(source.toPath()));
    }

    private void assertUnsupported() throws IOException {
        try {
            Heif.inspect(source,new MetadataCleaner.Report());
            fail("HEIF outside supported scope");
        } catch (MetadataCleaner.Unsupported expected) {
            assertEquals("HEIF",expected.getMessage());
        }
    }

    @Test public void platformDecodeRemuxAndExplicitConversion() throws Exception {
        byte[] fixture=load("");
        Bitmap original=BitmapFactory.decodeFile(source.getPath());
        if (original==null) {
            assertUnsupported();
            Assume.assumeTrue("HEIC decoder unavailable on this device",false);
        }
        try {
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            Heif.inspect(source,r);
            assertTrue(r.nativeHeif);
            assertFalse(r.convert);
            assertEquals(128,r.width);
            assertEquals(96,r.height);
            for (boolean png:new boolean[]{false,true}) {
                r.convert=png;
                Heif.clean(source,output,r);
                assertEquals(png,r.reencoded);
                checkOutput(png,original,fixture);
            }
        } finally { original.recycle(); }
    }

    private static boolean supports(String type,boolean encoder) {
        for (MediaCodecInfo info:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos())
            if (info.isEncoder()==encoder)
                for (String mime:info.getSupportedTypes()) if (type.equalsIgnoreCase(mime)) return true;
        return false;
    }

    @Test public void capabilitiesAndRotatedPictures() throws Exception {
        File file=new File(inst.getTargetContext().getFilesDir(),"heif-capabilities.txt");
        try (PrintWriter log=new PrintWriter(file,"UTF-8")) {
            log.println("api="+Build.VERSION.SDK_INT);
            log.println("hevc_decoder_advertised="+supports("video/hevc",false));
            log.println("heic_encoder_advertised="+supports("image/vnd.android.heic",true));
            for (String name:new String[]{"grid","pq"}) {
                byte[] fixture=load("-"+name);
                Bitmap platform=BitmapFactory.decodeFile(source.getPath());
                log.println(name+"_platform_bitmap="+(platform!=null));
                if (platform!=null) platform.recycle();
                assertUnsupported();
                assertArrayEquals(fixture,Files.readAllBytes(source.toPath()));
                log.println(name+"_export_rejected=true");
            }
            load("");
            Bitmap probe=BitmapFactory.decodeFile(source.getPath());
            log.println("heic_bitmap_decode="+(probe!=null));
            if (probe==null) {
                assertUnsupported();
                Assume.assumeTrue("HEIC decoder unavailable on this device",false);
            }
            probe.recycle();
            int[] orientation={1,6,3,8};
            for (int i=0;i<4;i++) {
                byte[] fixture=load("-rot"+i);
                MetadataCleaner.Report r=new MetadataCleaner.Report();
                Heif.inspect(source,r);
                assertEquals(orientation[i],r.orientation);
                assertTrue(r.fields.containsAll(Arrays.asList("GPS","EXIF","XMP","DateTimeOriginal","Author")));
                assertTrue(r.nativeHeif);
                assertEquals(160,r.width);
                assertEquals(96,r.height);
                Bitmap original=display(source);
                try {
                    // Independently decoded quadrant colors, after the HEIF display transform.
                    int[] reference={Color.RED,Color.GREEN,Color.BLUE,Color.YELLOW};
                    for (int j=0;j<4;j++) {
                        int rgb=original.getPixel(10+140*(j%2),10+70*(j/2));
                        int expected=reference[i%2==0?j:3-j];
                        assertEquals(Color.red(expected),Color.red(rgb),15);
                        assertEquals(Color.green(expected),Color.green(rgb),15);
                        assertEquals(Color.blue(expected),Color.blue(rgb),15);
                    }
                    for (boolean png:new boolean[]{false,true}) {
                        r.convert=png;
                        Heif.clean(source,output,r);
                        checkOutput(png,original,fixture);
                        log.println("rot"+i+"_"+(png?"png":"heic")+"_verified_bytes="+output.length());
                    }
                } finally { original.recycle(); }
            }
            byte[] prefix=load("-prefix");
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            Heif.inspect(source,r);
            assertFalse(r.nativeHeif);
            assertFalse(r.convert);
            Files.deleteIfExists(output.toPath());
            try {
                Heif.clean(source,output,r);
                fail("No implicit conversion");
            } catch (MetadataCleaner.Unsupported expected) { assertFalse(output.exists()); }
            r.convert=true;
            Bitmap original=display(source);
            try {
                Heif.clean(source,output,r);
                checkOutput(true,original,prefix);
            } finally { original.recycle(); }
            log.println("prefix_requires_consent=true");
            assertFalse(log.checkError());
        }
    }
}
