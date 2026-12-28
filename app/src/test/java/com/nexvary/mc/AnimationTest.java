package com.nexvary.mc;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.CRC32;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class AnimationTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private static final File DIR=new File("src/androidTest/assets/motion");
    private static byte[] read(String name) throws IOException {
        return Files.readAllBytes(new File(DIR,name).toPath());
    }
    private static MetadataCleaner.Report inspect(File file) throws IOException {
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        r.format=FormatDetector.detect(file);
        if(r.format.equals("GIF")) Gif.inspect(file,r);
        else Raster.inspect(file,r);
        return r;
    }
    private void reject(byte[] data) throws IOException {
        File f=temp.newFile();
        Files.write(f.toPath(),data);
        assertThrows(IOException.class,()->inspect(f));
    }
    @Test public void retainedFrameDataAndCancellation() throws Exception {
        for(File file:Objects.requireNonNull(DIR.listFiles())) {
            byte[] original=Files.readAllBytes(file.toPath());
            MetadataCleaner.Report before=inspect(file);
            assertEquals(file.getName(),file.getName().startsWith("still")?1:
                    file.getName().startsWith("poster")?3:4,before.frames);
            assertFalse(before.fields.isEmpty());
            File out=temp.newFile();
            if(before.format.equals("GIF")) Gif.clean(file,out,before);
            else Raster.rewrite(file,out,before);
            MetadataCleaner.Report after=inspect(out);
            assertTrue(after.fields.isEmpty());
            assertEquals(before.frames,after.frames);
            assertEquals(before.width,after.width);
            assertEquals(before.height,after.height);
            assertArrayEquals(original,Files.readAllBytes(file.toPath()));
            assertFalse(new String(Files.readAllBytes(out.toPath()),StandardCharsets.ISO_8859_1)
                    .contains("SyntheticPrivate"));
            reject(Arrays.copyOf(original,original.length-1));
            reject(Arrays.copyOf(original,original.length+1));
            before.cancelled=()->true;
            assertThrows(InterruptedIOException.class,()->{
                if(before.format.equals("GIF")) Gif.clean(file,out,before);
                else Raster.rewrite(file,out,before);
            });
        }
    }

    private static int locate(byte[] data,String tag) {
        int offset=new String(data,StandardCharsets.ISO_8859_1).indexOf(tag);
        assertTrue(offset>0);
        return offset;
    }

    @Test public void invalidFrameControlsWithValidCrc() throws Exception {
        for(String key:new String[]{"acTL","fcTL","fdAT"}) {
            byte[] data=read("motion.png");
            int off=locate(data,key);
            ByteBuffer bytes=ByteBuffer.wrap(data);
            int length=bytes.getInt(off-4);
            bytes.putInt(off+4,927);
            CRC32 crc=new CRC32();
            crc.update(data,off,length+4);
            bytes.putInt(off+4+length,(int)crc.getValue());
            reject(data);
        }
        byte[] webp=read("motion.webp");
        int at=locate(webp,"ANMF");
        webp[at+8]=(byte)255;
        reject(webp);
        webp=read("motion.webp");
        webp[at+24]='X';
        reject(webp);
        byte[] gif=read("motion.gif");
        gif[locate(gif,"NETSCAPE2.0")]='X';
        reject(gif);
        gif=read("still.gif");
        gif[gif.length-3]=(byte)255;
        reject(gif);
    }
}
