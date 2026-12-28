package com.nexvary.mc;

import static org.junit.Assert.*;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Base64;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class PdfProcessorTest {
    @Test public void verifyPdf20AppearancesAndFilteredRgb() throws IOException {
        for(String name:new String[]{"appearance20.pdf","filtered.pdf"}){
            try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name)){
                Files.copy(in,src.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            byte[] before=MetadataCleaner.digest(src);
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            r.deep=true;
            PdfProcessor.inspect(src,r);
            PdfProcessor.clean(src,dst,r);
            assertFalse(read(dst).contains("SyntheticPrivate"));
            if(name.equals("appearance20.pdf")){
                for(String key:new String[]{"/Highlight","/Squiggly","/StrikeOut","/Underline","/Line",
                        "/Circle","/Square","/Polygon","/PolyLine","/AP","/Link"})
                    assertTrue(read(dst).contains(key));
            }else{
                assertEquals(1,r.supported);
                assertTrue(read(dst).contains("/Predictor"));
            }
            assertArrayEquals(before,MetadataCleaner.digest(src));
        }
    }
    @Test public void preserveEditableContentAndColorPlanes() throws IOException {
        for(String name:new String[]{"editable.pdf","planes.pdf"}){
            try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name)){
                Files.copy(in,src.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            byte[] before=MetadataCleaner.digest(src);
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            r.deep=true;
            PdfProcessor.inspect(src,r);
            PdfProcessor.clean(src,dst,r);
            String output=read(dst);
            assertFalse(output.contains("PRIVATE"));
            assertFalse(output.contains("/Info "));
            if(name.equals("editable.pdf")){
                assertTrue(r.retained.contains("AcroForm"));
                assertTrue(output.contains("/Widget") && output.contains("ORDER-135"));
            }else assertTrue(output.contains("/SMask") && output.contains("/ICCBased"));
            assertArrayEquals(before,MetadataCleaner.digest(src));
        }
    }
    private File src, dst;
    private String original;

    @Before public void setup() throws IOException {
        File cache = InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir();
        src = File.createTempFile("pdf-input-", ".pdf", cache);
        dst = File.createTempFile("pdf-output-", ".pdf", cache);
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext()
                .getAssets().open("metadata.pdf"); OutputStream out = new FileOutputStream(src)) {
            byte[] data = new byte[4096];
            for (int n; (n = in.read(data)) != -1;) out.write(data, 0, n);
        }
        original = read(src);
    }

    @After public void cleanup() throws IOException {
        if (src != null) Files.deleteIfExists(src.toPath());
        if (dst != null) Files.deleteIfExists(dst.toPath());
    }

    private String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.ISO_8859_1);
    }

    @Test public void writerHeadingAndScannedPages() throws IOException {
        for (String asset : new String[]{"writer-heading.b64","scan-three.b64"}) {
            try (InputStream in = Base64.getMimeDecoder().wrap(InstrumentationRegistry.getInstrumentation()
                    .getContext().getAssets().open(asset)); OutputStream out = new FileOutputStream(src)) {
                byte[] block = new byte[4096];
                for (int n; (n=in.read(block)) != -1;) out.write(block,0,n);
            }
            MetadataCleaner.Report report = new MetadataCleaner.Report();
            PdfProcessor.inspect(src,report);
            assertEquals(asset.startsWith("writer") ? 1 : 3, report.pages);
            PdfProcessor.clean(src,dst,report);
            assertFalse(read(dst).contains("/DocChecksum"));
            assertFalse(read(dst).contains("/Info "));
        }
    }

    @Test public void nestedOutlinesAndMarkup() throws IOException {
        try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("markup.pdf")){
            Files.copy(in,src.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        byte[] originalHash=MetadataCleaner.digest(src);
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        r.deep=true;
        PdfProcessor.inspect(src,r);
        PdfProcessor.clean(src,dst,r);
        String output=read(dst);
        for(String kept:new String[]{"/Highlight","/StrikeOut","/Squiggly","/Underline","/Link",
                "(Chapter)","(Section)","(Topic)"}) assertTrue(output.contains(kept));
        assertFalse(output.contains("SyntheticPrivate"));
        assertArrayEquals(originalHash,MetadataCleaner.digest(src));
    }

    @Test public void compatiblePdf20AndTamperedOutput() throws IOException {
        String v2 = original.replace("%PDF-1.7","%PDF-2.0");
        assertNotEquals(original,v2);
        Files.write(src.toPath(),v2.getBytes(StandardCharsets.ISO_8859_1));
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        PdfProcessor.inspect(src,r);
        PdfProcessor.clean(src,dst,r);
        String clean=read(dst);
        assertTrue(clean.startsWith("%PDF-2.0"));
        assertEquals(v2,read(src));
        for(String tamper:new String[]{clean.replace("/Type ","/Info "),clean+"junk",
                clean.replace("/Pages ","/Author "),clean.replace("/Root ","/Info ")}) {
            assertNotEquals(clean,tamper);
            try {
                PdfOutputAudit.verify(tamper.getBytes(StandardCharsets.ISO_8859_1),()->false);
                fail("tampered output accepted");
            } catch(IOException expected) { assertEquals("PDF output audit",expected.getMessage()); }
        }
    }

    @Test public void rewriteAndCompareTwoPages() throws IOException {
        MetadataCleaner.Report report = new MetadataCleaner.Report();
        PdfProcessor.inspect(src, report);
        assertEquals(2, report.pages);
        assertTrue(report.fields.containsAll(Arrays.asList("Author", "Title", "Subject",
            "Keywords", "Producer", "Creator", "CreationDate", "ModDate", "XMP", "PDF ID", "PDF Info")));
        PdfProcessor.clean(src, dst, report);
        assertEquals(original, read(src));
        String result = read(dst);
        for (String marker : new String[]{ "SYNTHETIC-author", "SYNTHETIC-title",
                "SYNTHETIC-subject", "SYNTHETIC-keywords", "SYNTHETIC-producer", "SYNTHETIC-creator",
                "D:20010101121212", "D:20020202121212", "SYNTHETIC-XMP", "/Info", "/ID", "/Metadata" }) {
            assertTrue(original.contains(marker));
            assertFalse(result.contains(marker));
        }
        MetadataCleaner.Report after = new MetadataCleaner.Report();
        PdfProcessor.inspect(dst, after);
        assertTrue(after.fields.isEmpty());
        assertEquals(2, after.pages);
    }

    private void reject(String modified, String reason) throws IOException {
        assertNotEquals(original, modified);
        Files.write(src.toPath(), modified.getBytes(StandardCharsets.ISO_8859_1));
        try {
            PdfProcessor.inspect(src, new MetadataCleaner.Report());
            fail("Invalid or unsupported PDF accepted");
        } catch (MetadataCleaner.Unsupported expected) {
            assertEquals(reason, expected.getMessage());
        }
        assertEquals(modified, read(src));
        assertEquals(0, dst.length());
    }

    @Test public void refuseProtectedAndSignedMarkers() throws IOException {
        // Length-preserving substitutions leave the cross-reference table intact.
        reject(original.replace("/Catalog", "/Encrypt"), "PROTECTED");
        reject(original.replace("/Catalog", "/Sig    "), "PROTECTED");
        reject(original.replace("/Metadata", "/ByteRange"), "PROTECTED");
    }

    @Test public void refuseInteractiveMalformedAndIncremental() throws IOException {
        reject(original.replace("/Metadata", "/AcroForm"), "PDF_COMPLEX");
        reject(original.replace("/Metadata", "/Annots  "), "PDF_COMPLEX");
        reject(original.replace("/Metadata", "/XFA     "), "PDF_COMPLEX");
        reject(original.replace("/Count 2", "/Count 3"), "PDF_COMPLEX");
        reject(original.replace("/Length 85", "/Length 88"), "PDF_COMPLEX");
        reject(original + "tail", "PDF_COMPLEX");
        reject(original + "xref\ntrailer\n<< /Prev 42 >>\n%%EOF", "PDF_COMPLEX");
        reject(original.substring(0, original.length() / 2), "PDF_COMPLEX");
    }

    @Test public void realSignaturesProtectionLimitsAndArabic() throws IOException {
        int cases = 0;
        try (InputStream asset = InstrumentationRegistry.getInstrumentation().getContext()
                    .getAssets().open("pdf-lab.b64");
             ZipInputStream zip = new ZipInputStream(Base64.getMimeDecoder().wrap(asset))) {
            byte[] block = new byte[4096];
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                String name = entry.getName();
                try (OutputStream out = new FileOutputStream(src)) {
                    for (int n; (n = zip.read(block)) != -1;) out.write(block, 0, n);
                }
                byte[] hash = MetadataCleaner.digest(src);
                Files.write(dst.toPath(), new byte[0]);
                MetadataCleaner.Report preview = new MetadataCleaner.Report();
                int pages = switch (name) {
                    case "arabic" -> 1;
                    case "pages31" -> 31;
                    case "pages32" -> 32;
                    case "pages33" -> 33; case "revised" -> 2;
                    default -> 0;
                };
                if (pages > 0) {
                    PdfProcessor.inspect(src, preview);
                    assertEquals(name, pages, preview.pages);
                    assertTrue(preview.fields.contains("Author"));
                    PdfProcessor.clean(src, dst, preview);
                    MetadataCleaner.Report after = new MetadataCleaner.Report();
                    PdfProcessor.inspect(dst, after);
                    assertEquals(name, pages, after.pages);
                    assertTrue(after.fields.isEmpty());
                } else {
                    String reason = switch (name) {
                        case "signed", "double", "password", "encrypted" -> "PROTECTED";

                        case "annotation", "form", "attachment", "damaged" -> "PDF_COMPLEX";
                        default -> throw new AssertionError(name);
                    };
                    try {
                        PdfProcessor.inspect(src, preview);
                        fail(name);
                    } catch (MetadataCleaner.Unsupported refusal) {
                        assertEquals(name, reason, refusal.getMessage());
                    }
                    assertEquals(0, dst.length());
                }
                assertArrayEquals(name, hash, MetadataCleaner.digest(src));
                ++cases;
            }
        }
        assertEquals(13, cases);
    }

    @Test public void sharedAndNestedPrivateResources() throws IOException {
        android.content.Context target=InstrumentationRegistry.getInstrumentation().getTargetContext();
        try(PrintWriter log=new PrintWriter(target.openFileOutput("deep.csv",0))){
            log.println("fixture,round,deep,images,elapsed_ns,pss_kib,gc_count");
            for(String asset:new String[]{"nested.b64","shared.b64"}){
                try(InputStream in=Base64.getMimeDecoder().wrap(InstrumentationRegistry.getInstrumentation()
                        .getContext().getAssets().open(asset))){
                    Files.copy(in,src.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                String before=read(src);
                assertTrue(before.contains("MC-PRIVATE"));
                MetadataCleaner.Report r=new MetadataCleaner.Report();
                PdfProcessor.inspect(src,r);
                assertEquals(asset.startsWith("nested")?2:1,r.images);
                assertEquals(r.images,r.tagged);
                assertEquals(0,r.skipped);
                for(int round=0;round<6;round++) for(boolean deep:new boolean[]{false,true}){
                    r.deep=deep;
                    long t=System.nanoTime();
                    PdfProcessor.clean(src,dst,r);
                    log.println(asset+","+round+","+deep+","+r.images+","+(System.nanoTime()-t)+","+
                        android.os.Debug.getPss()+","+android.os.Debug.getRuntimeStat("art.gc.gc-count"));
                    assertEquals(!deep,read(dst).contains("MC-PRIVATE"));
                    assertEquals(before,read(src));
                }
                r.cancelled=()->true;
                try{PdfProcessor.clean(src,dst,r);fail("cancel ignored");}
                catch(InterruptedIOException expected){assertEquals(before,read(src));}
            }
        }
    }

    @Test public void compressedObjectsAndPredictor() throws IOException {
        try(InputStream in=InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("modern.pdf")){
            Files.copy(in,src.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        assertEquals(17467,src.length());
        MetadataCleaner.Report report=new MetadataCleaner.Report();
        report.deep=true;
        PdfProcessor.inspect(src,report);
        assertEquals(1,report.pages);
        assertTrue(report.fields.contains("Author"));
        PdfProcessor.clean(src,dst,report);
        assertFalse(read(dst).contains("SYNTHETIC-"));
        assertFalse(read(dst).contains("/ObjStm"));
    }
}
