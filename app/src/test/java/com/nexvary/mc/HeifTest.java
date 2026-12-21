package com.nexvary.mc;

import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class HeifTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    // Synthetic two-color 128 x 96 RGB image encoded with libheif, with EXIF and XMP.
    private byte[] fixture() throws IOException {
        return Base64.getMimeDecoder().decode(Files.readAllBytes(Path.of("src/androidTest/assets/heif.b64")));
    }

    @Test public void rebuildWithoutMetadataOrRecompression() throws IOException {
        File in=temp.newFile(), out=temp.newFile();
        byte[] source=fixture();
        Files.write(in.toPath(),source);
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        Heif h=Heif.parse(in,r);
        assertTrue(r.nativeHeif);
        assertEquals(Set.of("EXIF","XMP"),r.fields);
        assertTrue(r.labels.containsAll(List.of(R.string.author,R.string.device)));
        h.remux(in,out);
        byte[] copy=Files.readAllBytes(out.toPath());
        String original=new String(source,StandardCharsets.ISO_8859_1);
        String result=new String(copy,StandardCharsets.ISO_8859_1);
        for (String name:List.of("DEVICE-HEIF-42","AUTHOR-HEIF-42","HEIF-XMP-42","Exif","application/rdf+xml")) {
            assertTrue(original.contains(name));
            assertFalse(result.contains(name));
        }
        assertArrayEquals(Arrays.copyOfRange(source,original.indexOf("mdat")+4,original.indexOf("Exif\0\0MM")-4),
                          Arrays.copyOfRange(copy,result.indexOf("mdat")+4,copy.length));
        assertArrayEquals(source,Files.readAllBytes(in.toPath()));
    }

    @Test public void rejectUnsafeBoxesAndAuxiliaryImages() throws IOException {
        File f=temp.newFile();
        byte[] bytes=fixture();
        String original=new String(bytes,StandardCharsets.ISO_8859_1);
        for (String[] pair:new String[][]{{"cdsc","auxl"},{"heic","hevc"},{"hvc1","grid"},{"mime","hvc1"},
                 {"nclx","prof"},{"ispe","auxC"},{"ipma","irot"},{"iref","moov"}}) {
            Files.write(f.toPath(),original.replace(pair[0],pair[1]).getBytes(StandardCharsets.ISO_8859_1));
            assertThrows(IOException.class,()->Heif.parse(f,new MetadataCleaner.Report()));
        }
        for (int n:new int[]{0,3,8,16,32,bytes.length-1,bytes.length+1}) {
            Files.write(f.toPath(),Arrays.copyOf(bytes,n));
            assertThrows(IOException.class,()->Heif.parse(f,new MetadataCleaner.Report()));
        }
        bytes[original.indexOf("nclx")+7]=16; // SMPTE ST 2084 (PQ)
        Files.write(f.toPath(),bytes);
        assertThrows(IOException.class,()->Heif.parse(f,new MetadataCleaner.Report()));
    }
}
