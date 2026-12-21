package com.nexvary.mc;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class FormatDetectorTest {
    @Test public void actualHeaderOverridesSuffix() throws Exception {
        Path path=Files.createTempFile("mislabelled",".pdf");
        try {
            for(String[] sample:new String[][]{{"1.jpg","JPEG"},{"other.png","PNG"},{"other.webp","WEBP"},{"metadata.pdf","PDF"}}){
                Files.copy(Path.of("src/androidTest/assets",sample[0]),path,StandardCopyOption.REPLACE_EXISTING);
                assertEquals(sample[1],FormatDetector.detect(path.toFile()));
            }
            Files.write(path,Base64.getMimeDecoder().decode(Files.readAllBytes(Path.of("src/androidTest/assets/heif.b64"))));
            assertEquals("HEIF",FormatDetector.detect(path.toFile()));
            Files.write(path,new byte[12]);
            assertEquals("UNKNOWN",FormatDetector.detect(path.toFile()));
            Files.write(path,new byte[11]);
            assertThrows(EOFException.class,()->FormatDetector.detect(path.toFile()));
        }finally{Files.delete(path);}
    }

    @Test public void metadataRemovedWithoutChangingJpegScan() throws Exception {
        for(String sample:List.of("1.jpg","2.jpg")){
            byte[] bytes=Files.readAllBytes(Path.of("src/androidTest/assets",sample));
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            Set<String> found=Jpeg.scan(new ByteArrayInputStream(bytes),out);
            assertTrue(found.containsAll(List.of("EXIF","ICC")));
            assertTrue(Jpeg.scan(new ByteArrayInputStream(out.toByteArray()),null).isEmpty());
            assertArrayEquals(scan(bytes),scan(out.toByteArray()));
        }
    }
    private byte[] scan(byte[] data) throws IOException {
        for(int i=2;i+3<data.length;){
            if((data[i]&255)!=255) throw new IOException();
            if((data[i+1]&255)==218) return Arrays.copyOfRange(data,i,data.length);
            i+=2+(data[i+2]&255)*256+(data[i+3]&255);
        }
        throw new IOException();
    }
}
