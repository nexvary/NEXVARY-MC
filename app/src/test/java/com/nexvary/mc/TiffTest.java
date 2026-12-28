package com.nexvary.mc;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class TiffTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private final File dir=new File("src/androidTest/assets/tiff");

    @Test public void removedMetadataAndStableRebuild() throws Exception {
        for(String name:new String[]{"strips.tiff","RGB.tiff","L.tiff"}){
            File src=new File(dir,name),dst=folder.newFile(),repeat=folder.newFile();
            byte[] before=MetadataCleaner.digest(src);
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            assertEquals("TIFF",FormatDetector.detect(src));
            Tiff.inspect(src,r);
            assertTrue(r.fields.contains("Author"));
            Tiff.clean(src,dst,r);
            assertArrayEquals(before,MetadataCleaner.digest(src));
            assertFalse(new String(Files.readAllBytes(dst.toPath()),StandardCharsets.ISO_8859_1)
                    .contains("SyntheticPrivate"));
            Tiff.clean(dst,repeat,new MetadataCleaner.Report());
            assertArrayEquals(MetadataCleaner.digest(dst),MetadataCleaner.digest(repeat));
            r.cancelled=()->true;
            assertThrows(InterruptedIOException.class,()->Tiff.inspect(src,r));
        }
    }

    @Test public void rejectInvalidOrAmbiguousStrips() throws IOException {
        File f=folder.newFile();
        for(int[] patch:new int[][]{
            {4,0},{130,8},{134,2},{134,200},{134,158},{134,250},{138,-1},{146,23},
            {10,0},{10+3*12+8,5<<16},{10+6*12+8,9<<16},{10+7*12+8,0}}){
            byte[] data=Files.readAllBytes(new File(dir,"strips.tiff").toPath());
            ByteBuffer.wrap(data).putInt(patch[0],patch[1]);
            Files.write(f.toPath(),data);
            assertThrows(IOException.class,()->Tiff.inspect(f,new MetadataCleaner.Report()));
        }
    }
}
