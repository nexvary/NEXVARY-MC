package com.nexvary.mc;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.Assert.*;

public class NewProfilesTest {
    @Test public void normalAppearancesAndFilteredImagesFailClosed() throws IOException {
        for(String[] edit:new String[][]{{"appearance20.pdf","/N 22 0 R","/N  2 0 R"},
                {"appearance20.pdf","/AP ","/AA "},{"appearance20.pdf","/P 6 0 R","/P 7 0 R"},
                {"filtered.pdf","/Columns 256","/Columns 255"},{"filtered.pdf","/Colors 3","/Colors 4"},
                {"filtered.pdf","/Predictor 15","/Predictor 16"}}){
            String raw=new String(Files.readAllBytes(new File(assets,edit[0]).toPath()),ISO_8859_1);
            String changed=raw.replace(edit[1],edit[2]);
            assertNotEquals(changed,raw);
            assertEquals(raw.length(),changed.length());
            File src=files.newFile();
            Files.write(src.toPath(),changed.getBytes(ISO_8859_1));
            assertThrows(IOException.class,()->new PdfProcessor.Document(src).resources(true));
        }
    }
    @Test public void rejectInvalidHdrAndConflictingDeclarations() throws IOException {
        byte[] data=Files.readAllBytes(new File(assets,"hdr-pq.png").toPath());
        for(int offset:new int[]{41,42,43,44}){
            byte[] changed=data.clone();
            changed[offset]=7;
            java.util.zip.CRC32 crc=new java.util.zip.CRC32();
            crc.update(changed,37,8);
            java.nio.ByteBuffer.wrap(changed).putInt(45,(int)crc.getValue());
            File f=files.newFile();
            Files.write(f.toPath(),changed);
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            r.format="PNG";
            assertEquals("COLOR",assertThrows(MetadataCleaner.Unsupported.class,()->Raster.inspect(f,r)).getMessage());
        }
        File f=files.newFile();
        try(OutputStream out=new FileOutputStream(f)){
            out.write(data,0,49);
            out.write(new byte[]{0,0,0,1,'s','R','G','B',0,(byte)174,(byte)206,28,(byte)233});
            out.write(data,49,data.length-49);
        }
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        r.format="PNG";
        assertEquals("COLOR",assertThrows(MetadataCleaner.Unsupported.class,()->Raster.inspect(f,r)).getMessage());
    }
    @Rule public TemporaryFolder files=new TemporaryFolder();
    private final File assets=new File("src/androidTest/assets");

    @Test public void singleFrameAvifKeepsExactFrameAndDropsMetadata() throws IOException {
        File src=new File(assets,"avif-still.avif"),dst=files.newFile();
        byte[] data=Files.readAllBytes(src.toPath());
        assertEquals("AVIF",FormatDetector.detect(src));
        Heif.parse(src,new MetadataCleaner.Report()).remux(src,dst);
        byte[] copy=Files.readAllBytes(dst.toPath());
        assertTrue(new String(data,ISO_8859_1).contains("Synthetic Name"));
        assertFalse(new String(copy,ISO_8859_1).contains("Synthetic Name"));
        assertArrayEquals(Arrays.copyOfRange(data,data.length-114,data.length),
                Arrays.copyOfRange(copy,copy.length-114,copy.length));
        assertArrayEquals(data,Files.readAllBytes(src.toPath()));
    }

    @Test public void rejectHiddenObusInvalidFlagsAndTruncation() throws IOException {
        byte[] src=Files.readAllBytes(new File(assets,"avif-still.avif").toPath());
        String text=new String(src,ISO_8859_1);
        int frame=src.length-101;
        assertEquals(0x32,src[frame]);
        for(int[] edit:new int[][]{{text.indexOf("av01"),'x'},{text.indexOf("av1C")+6,76},
                {frame,0x2a},{frame,0x0a},{frame,0x36},{frame+1,123},{src.length-110,0}}){
            byte[] bytes=src.clone();
            assertNotEquals(bytes[edit[0]],edit[1]);
            bytes[edit[0]]=(byte)edit[1];
            File f=files.newFile();
            Files.write(f.toPath(),bytes);
            assertThrows(IOException.class,()->Heif.parse(f,new MetadataCleaner.Report()));
            assertArrayEquals(bytes,Files.readAllBytes(f.toPath()));
        }
    }

    @Test public void refuseBrokenWidgetLinksActiveFieldsAndMetadataCycles() throws IOException {
        String raw=new String(Files.readAllBytes(new File(assets,"editable.pdf").toPath()),ISO_8859_1);
        for(String[] edit:new String[][]{{"/P 3 0 R","/P 2 0 R"},{"/Fields [5","/Fields [6"},
                {"11 0 R]","10 0 R]"},{"11 0 R]"," 7 0 R]"},{"/AP ","/AA "},
                {"/FT /Tx","/FT /Ch"},{"/N 6 0 R","/N 7 0 R"},{"false","true "}}){
            String bad=raw.replace(edit[0],edit[1]);
            assertNotEquals(raw,bad);
            assertEquals(raw.length(),bad.length());
            File f=files.newFile();
            Files.write(f.toPath(),bad.getBytes(ISO_8859_1));
            assertThrows(edit[0],IOException.class,()->new PdfProcessor.Document(f));
        }
    }
}
