package com.nexvary.mc;

import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;

public class JpegTest {
    @Test public void rejectForeignAndBroken() {
        for (String hex : List.of("89504e47","52494646","ffd8ffe10001","ffd8ffd9","ffd8ffda0002ff","ffd8ffc00002ffda0002ffd900"))
            assertThrows(IOException.class, () -> Jpeg.scan(new ByteArrayInputStream(HexFormat.of().parseHex(hex)),null));
    }
    @Test public void boundedAlignmentOnly() throws Exception {
        byte[] original=Files.readAllBytes(Path.of("src/androidTest/assets/1.jpg"));
        byte[] aligned=Arrays.copyOf(original,original.length+4096);
        ByteArrayOutputStream a=new ByteArrayOutputStream(),b=new ByteArrayOutputStream();
        Jpeg.scan(new ByteArrayInputStream(original),a);
        Jpeg.scan(new ByteArrayInputStream(aligned),b);
        assertArrayEquals(a.toByteArray(),b.toByteArray());
        assertThrows(IOException.class,()->Jpeg.scan(new ByteArrayInputStream(Arrays.copyOf(aligned,aligned.length+1)),null));
        aligned[aligned.length-1]=1;
        assertThrows(IOException.class,()->Jpeg.scan(new ByteArrayInputStream(aligned),null));
    }
    @Test public void uniqueCopies() throws Exception {
        File dir = Files.createTempDirectory("batch").toFile();
        Set<File> outputs = new HashSet<>();
        for(int i=0;i<100;i++) {
            File f=Jpeg.reserve(dir);
            assertTrue(f.isFile());
            assertTrue(outputs.add(f));
            assertTrue(f.delete() || !f.exists());
        }
    }
}
