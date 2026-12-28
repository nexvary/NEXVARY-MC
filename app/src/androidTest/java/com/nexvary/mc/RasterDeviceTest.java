package com.nexvary.mc;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import org.junit.*;

public class RasterDeviceTest {
    @Test public void highDepthPngKeepsAllHdrSamplesAndColorSignalling() throws IOException {
        for(String name:new String[]{"hdr-pq.png","hdr-hlg.png"}){
            try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name)){
                Files.copy(in,src.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            byte[] before=Files.readAllBytes(src.toPath());
            MetadataCleaner.Report r=load(0,before);
            assertTrue(r.retained.contains("cICP") && r.fields.contains("Author"));
            Raster.clean(src,dst,r);
            byte[] after=Files.readAllBytes(dst.toPath());
            assertArrayEquals(Arrays.copyOf(before,49),Arrays.copyOf(after,49));
            assertArrayEquals(Arrays.copyOfRange(before,75,before.length),Arrays.copyOfRange(after,49,after.length));
            assertArrayEquals(before,Files.readAllBytes(src.toPath()));
            assertFalse(new String(after,StandardCharsets.ISO_8859_1).contains("PRIVATE"));
        }
    }
    // Synthetic 9x7 Pillow images containing EXIF Artist=SecretEXIF and XML SecretXMP.
    // PNG also has tEXt, zTXt, iTXt, tIME and an unknown private chunk.
    private static final String[] IMAGES={
        "iVBORw0KGgoAAAANSUhEUgAAAAkAAAAHCAYAAADam2dgAAAAE3RFWHRBdXRob3IAU2VjcmV0QXV0aG9yHJF3HwAAAB56VFh0Q29tbWVudAAAeJwLTk0uSi1xzs/NTc0rAQAjpQU6IEG/+QAAACZpVFh0WE1MOmNvbS5hZG9iZS54bXAAAAAAADx4PlNlY3JldFhNUDwveD4yeE78AAAADXZwQWdTZWNyZXRQcml2YXRlzhsnKgAAAAd0SU1FB+YKCgwgIfkzZ2IAAAAmZVhJZk1NACoAAAAIAAEBOwACAAAACwAAABoAAAAAU2VjcmV0RVhJRgAAaKgi5QAAABVJREFUeJxjNOJya2AgAJgIKRjSigAKFQEQNc4HvAAAAABJRU5ErkJggg==",
        "UklGRooAAABXRUJQVlA4WAoAAAAMAAAACAAABgAAVlA4ICYAAACQAQCdASoJAAcAAUAmJYgCdLoAA5gA/vtV4+1Niqnnd5GQ25gAAEVYSUYmAAAATU0AKgAAAAgAAQE7AAIAAAALAAAAGgAAAABTZWNyZXRFWElGAABYTVAgEAAAADx4PlNlY3JldFhNUDwveD4=",
        "UklGRpwAAABXRUJQVlA4WAoAAAAcAAAACAAABgAAQUxQSAoAAAABB1DAiAhERP8DVlA4ICYAAACQAQCdASoJAAcAAUAmJYgCdLoAA5gA/vtV4+1Niqnnd5GQ25gAAEVYSUYmAAAATU0AKgAAAAgAAQE7AAIAAAALAAAAGgAAAABTZWNyZXRFWElGAABYTVAgEAAAADx4PlNlY3JldFhNUDwveD4=",
        "UklGRnYAAABXRUJQVlA4WAoAAAAMAAAACAAABgAAVlA4TBEAAAAvCIABAAdQhcrUqP+BiOh/AABFWElGJgAAAE1NACoAAAAIAAEBOwACAAAACwAAABoAAAAAU2VjcmV0RVhJRgAAWE1QIBAAAAA8eD5TZWNyZXRYTVA8L3g+",
        "UklGRnYAAABXRUJQVlA4WAoAAAAcAAAACAAABgAAVlA4TBEAAAAvCIABEAdQhcrUqICBiOh/AABFWElGJgAAAE1NACoAAAAIAAEBOwACAAAACwAAABoAAAAAU2VjcmV0RVhJRgAAWE1QIBAAAAA8eD5TZWNyZXRYTVA8L3g+",
    };

    File src,dst;
    @Before public void setup() throws IOException {
        File dir=InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir();
        src=File.createTempFile("test-raster",".tmp",dir);
        dst=File.createTempFile("test-raster",".tmp",dir);
    }
    @After public void remove() throws IOException {
        Files.deleteIfExists(src.toPath());
        Files.deleteIfExists(dst.toPath());
    }
    private MetadataCleaner.Report load(int i,byte[] bytes) throws IOException {
        Files.write(src.toPath(),bytes);
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        r.format=i==0?"PNG":"WEBP";
        Raster.inspect(src,r);
        return r;
    }

    @Test public void taggedPngAndFourWebpVariants() throws Exception {
        for(int i=0;i<IMAGES.length;i++) {
            byte[] bytes=Base64.getDecoder().decode(IMAGES[i]);
            assertTrue(new String(bytes,StandardCharsets.ISO_8859_1).contains("SecretEXIF"));
            MetadataCleaner.Report r=load(i,bytes);
            assertTrue(r.fields.containsAll(Arrays.asList("EXIF","XMP","Author")));
            if(i==0) assertTrue(r.fields.containsAll(Arrays.asList(
                    "tEXt","zTXt","iTXt","tIME","Comment","Ancillary")));
            assertEquals(9,r.width);
            assertEquals(7,r.height);
            try { Raster.verify(src,r); fail("tagged input passed verification"); }
            catch(IOException expected) {}
            Raster.clean(src,dst,r);
            assertArrayEquals(bytes,Files.readAllBytes(src.toPath()));
            assertFalse(new String(Files.readAllBytes(dst.toPath()),StandardCharsets.ISO_8859_1).contains("Secret"));
            MetadataCleaner.Report after=new MetadataCleaner.Report();
            after.format=r.format;
            Raster.inspect(dst,after);
            assertTrue(after.fields.isEmpty());
            Bitmap a=BitmapFactory.decodeFile(src.getPath()), b=BitmapFactory.decodeFile(dst.getPath());
            assertNotNull(a); assertNotNull(b);
            assertEquals(i==1 || i==3 ? 255:128,Color.alpha(b.getPixel(0,0)));
            for(int y=0;y<7;y++) for(int x=0;x<9;x++)
                assertEquals(a.getPixel(x,y),b.getPixel(x,y));
            a.recycle(); b.recycle();
            try(FileOutputStream out=new FileOutputStream(dst,true)) { out.write(1); }
            try { Raster.verify(dst,r); fail("trailing data"); }
            catch(IOException expected) {}
        }
    }

    @Test public void rejectAnimationAndCorruption() throws Exception {
        for(int i=0;i<2;i++) {
            byte[] bytes=Base64.getDecoder().decode(IMAGES[i]);
            byte[] animation=bytes.clone();
            if(i==0) System.arraycopy("acTL".getBytes(StandardCharsets.US_ASCII),0,animation,37,4);
            else animation[20]|=2;
            try { load(i,animation); fail("animation accepted"); }
            catch(MetadataCleaner.Unsupported expected) {}
            byte[] bad=bytes.clone();
            if(i==0) bad[32]^=1; // CRC
            else bad[20]^=16; // alpha flag
            try { load(i,bad); fail("invalid chunk accepted"); } catch(IOException expected) {}
            try { load(i,Arrays.copyOf(bytes,bytes.length+1)); fail("tail accepted"); }
            catch(IOException expected) {}
        }
    }

    @Test public void preserveRgbDisplayProfile() throws Exception {
        try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext()
                .getAssets().open("synthetic-icc.png")){
            Files.copy(in,src.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        r.format="PNG";
        Raster.inspect(src,r);
        assertTrue(r.fields.isEmpty());
        assertTrue(r.retained.contains("iCCP"));
        Raster.clean(src,dst,r);
        assertArrayEquals(Files.readAllBytes(src.toPath()),Files.readAllBytes(dst.toPath()));
    }
}
