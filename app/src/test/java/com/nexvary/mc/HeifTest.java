package com.nexvary.mc;

import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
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
        assertEquals(Set.of("EXIF","XMP","Make","Author","EXIF 0x0112"),r.fields);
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

    private byte[] rc2(String name) throws IOException {
        return Base64.getMimeDecoder().decode(Files.readAllBytes(Path.of("src/androidTest/assets/heif-"+name+".b64")));
    }

    @Test public void allFourRotationsWithGpsAndXmp() throws Exception {
        // Known outputs independently decoded with libheif, see docs/v1.5.0/HEIF.md.
        String[] hashes={
            "8f729e94f72a49a37a1c0b4411c5a3f16e1f8b2c8a0284ae60f273bb418a8448",
            "53155bf1c4ab89bad72f544e867e7f33bc5c0d933c5181bd4c237ab9d6d862cd",
            "e780780a883a9d3f94f1dbdfe2ee3765af8cb6c2885961f7e97f53065e3af9ab",
            "f93684abcaf754756a777ad48e682ed21b1c5f9cc8ea52b9ee5cb05931716000"};
        for (int i=0;i<4;i++) {
            File f=temp.newFile(), out=temp.newFile();
            byte[] bytes=rc2("rot"+i);
            Files.write(f.toPath(),bytes);
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            Heif h=Heif.parse(f,r);
            assertEquals(new int[]{1,6,3,8}[i],r.orientation);
            assertEquals(Set.of("EXIF","EXIF 0x0112","GPS","XMP","Make","Model","Author","Software","DateTimeOriginal"),r.fields);
            assertTrue(r.nativeHeif);
            h.remux(f,out);
            byte[] result=Files.readAllBytes(out.toPath());
            assertEquals(hashes[i],HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(result)));
            for (String marker:List.of("HEIF Camera RC2","Model RC2","HEIF Author RC2","HEIF Tool RC2","2012:03:04 05:06:07","RC2-XMP")) {
                assertTrue(new String(bytes,StandardCharsets.ISO_8859_1).contains(marker));
                assertFalse(new String(result,StandardCharsets.ISO_8859_1).contains(marker));
            }
            assertArrayEquals(bytes,Files.readAllBytes(f.toPath()));
        }
    }

    @Test public void rejectGridPqAndAmbiguousTransforms() throws IOException {
        File f=temp.newFile();
        byte[] mismatch=rc2("rot1");
        int irot=new String(mismatch,StandardCharsets.ISO_8859_1).indexOf("irot");
        assertTrue(irot>0);
        mismatch[irot+4]=1; // EXIF still says 90 degrees clockwise
        for (byte[] input:new byte[][]{rc2("grid"),rc2("pq"),mismatch}) {
            Files.write(f.toPath(),input);
            assertThrows(MetadataCleaner.Unsupported.class,()->Heif.parse(f,new MetadataCleaner.Report()));
            assertArrayEquals(input,Files.readAllBytes(f.toPath()));
        }
    }

    @Test public void refuseToCopyPrefixUserData() throws IOException {
        File f=temp.newFile(),out=temp.newFile();
        Files.write(f.toPath(),rc2("prefix"));
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        Heif h=Heif.parse(f,r);
        assertFalse(r.nativeHeif);
        assertTrue(r.fields.contains("SEI"));
        assertThrows(MetadataCleaner.Unsupported.class,()->h.remux(f,out));
        assertEquals(0,out.length());
    }

    @Test public void distinctExtentsMayBeListedInDifferentOrder() throws IOException {
        File f=temp.newFile(),out=temp.newFile();
        byte[] bytes=fixture();
        // v0 iloc, three entries with 4-byte base, offset and length.
        int start=new String(bytes,StandardCharsets.ISO_8859_1).indexOf("iloc")+12;
        byte[] swapped=bytes.clone();
        System.arraycopy(bytes,start+18,swapped,start,18);
        System.arraycopy(bytes,start,swapped,start+18,18);
        Files.write(f.toPath(),swapped);
        Heif.parse(f,new MetadataCleaner.Report()).remux(f,out);
        assertEquals(527,out.length());
        // Overlap with the first byte of the next item.
        ByteBuffer b=ByteBuffer.wrap(swapped);
        int len=start+18+14;
        b.putInt(len,b.getInt(len)+1);
        Files.write(f.toPath(),swapped);
        assertThrows(IOException.class,()->Heif.parse(f,new MetadataCleaner.Report()));
    }
}
