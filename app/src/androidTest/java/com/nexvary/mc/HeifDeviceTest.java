package com.nexvary.mc;

import static org.junit.Assert.*;
import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import org.junit.*;

public class HeifDeviceTest {
    @Test public void platformDecodeRemuxAndExplicitConversion() throws Exception {
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        File cache=inst.getTargetContext().getCacheDir();
        File source=File.createTempFile("sample-", ".heic", cache);
        File output=File.createTempFile("clean-", ".tmp", cache);
        try (InputStream in=inst.getContext().getAssets().open("heif.b64")) {
            byte[] encoded=new byte[4096];
            int size=0;
            for (int n;(n=in.read(encoded,size,encoded.length-size))>0;) size+=n;
            byte[] fixture=Base64.decode(encoded,0,size,Base64.DEFAULT);
            Files.write(source.toPath(),fixture);
            Bitmap original=BitmapFactory.decodeFile(source.getPath());
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            if (original==null) {
                try {
                    Heif.inspect(source,r);
                    fail("No platform decoder available");
                } catch (MetadataCleaner.Unsupported expected) {
                    Assume.assumeTrue("HEIC decoder unavailable on this device",false);
                }
            }
            try {
                Heif.inspect(source,r);
                assertTrue(r.nativeHeif);
                assertFalse(r.convert);
                assertEquals(128,r.width);
                assertEquals(96,r.height);
                for (boolean png:new boolean[]{false,true}) {
                    r.convert=png;
                    Heif.clean(source,output,r);
                    assertEquals(png,r.reencoded);
                    byte[] data=Files.readAllBytes(output.toPath());
                    String content=new String(data,StandardCharsets.ISO_8859_1);
                    assertTrue(png ? content.startsWith("\u0089PNG") : content.startsWith("ftypheic",4));
                    assertFalse(content.contains("HEIF-42"));
                    assertFalse(content.contains("HEIF-XMP-42"));
                    Bitmap decoded=BitmapFactory.decodeFile(output.getPath());
                    assertNotNull(decoded);
                    try { assertTrue(decoded.sameAs(original)); }
                    finally { decoded.recycle(); }
                    assertArrayEquals(fixture,Files.readAllBytes(source.toPath()));
                }
            } finally { original.recycle(); }
        } finally {
            Files.deleteIfExists(output.toPath());
            Files.deleteIfExists(source.toPath());
        }
    }
}
