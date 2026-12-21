package com.nexvary.mc;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipEntry;
import static org.junit.Assert.*;

public class PdfStructureTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    private final File fixture = new File("src/androidTest/assets/metadata.pdf");

    private void reject(String from, String to) throws IOException {
        String sample = new String(Files.readAllBytes(fixture.toPath()), StandardCharsets.ISO_8859_1);
        assertTrue(sample.contains(from));
        assertEquals(from.length(), to.length());
        File f = files.newFile();
        Files.write(f.toPath(), sample.replace(from, to).getBytes(StandardCharsets.ISO_8859_1));
        assertThrows(IOException.class, () -> new PdfProcessor.Document(f));
    }

    @Test public void sharedMetadataCannotBeRetained() throws IOException {
        reject("(SYNTHETIC-author)", "5 0 R             ");
        reject("/Font<</helv 5 0 R", "/Font<</hlo 12 0 R");
        reject("/Font<</helv 5 0 R", "/Font<</hlo 13 0 R");
        reject("/Metadata", "/Met#61da");
        reject("SYNTHETIC-XMP", "pdfaid:part 1");
    }

    @Test public void strictStructureAndLimits() throws IOException {
        reject("/Count 2", "/Count 9");
        reject("/Length 85", "/Length 99");
        reject("/Kids[4 0 R", "/Kids[2 0 R");
        reject("/FlateDecode", "/OtherDecode");
        reject("0000000016 00000 n", "0000000019 00000 n");
        reject("/Info", "/Prev");
        reject("/Metadata", "/AcroForm");
        reject("/Metadata", "/Encrypt ");
        reject("/Metadata", "/Sig     ");
    }

    @Test public void canonicalRewritingIsIdempotent() throws IOException {
        PdfProcessor.Document input = new PdfProcessor.Document(fixture);
        File first = files.newFile(), second = files.newFile();
        assertTrue(input.fields.contains("XMP") && input.fields.contains("Author"));
        input.write(first);
        PdfProcessor.Document clean = new PdfProcessor.Document(first);
        assertTrue(clean.fields.isEmpty());
        assertEquals(2, clean.pages);
        clean.write(second);
        assertArrayEquals(Files.readAllBytes(first.toPath()), Files.readAllBytes(second.toPath()));
    }

    private static final File LAB = new File("src/androidTest/assets/pdf-lab.b64");

    @Test public void protectedAndComplexFilesHaveNoOutput() throws IOException {
        Map<String, String> refused = new HashMap<>();
        for (String name : Arrays.asList("signed", "double", "encrypted", "password"))
            refused.put(name, "PROTECTED");
        for (String name : Arrays.asList("form", "attachment", "annotation", "revised", "damaged"))
            refused.put(name, "PDF_COMPLEX");
        refused.put("pages33", "PDF_LIMIT");
        Map<String, Integer> accepted = new HashMap<>();
        accepted.put("arabic", 1);
        accepted.put("pages31", 31);
        accepted.put("pages32", 32);
        try (ZipInputStream zip = new ZipInputStream(
                Base64.getMimeDecoder().wrap(new FileInputStream(LAB)))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                String name = entry.getName();
                byte[] bytes = zip.readAllBytes();
                if (accepted.containsKey(name)) {
                    rewrite(name, bytes, accepted.remove(name));
                } else {
                    assertTrue(name, refused.containsKey(name));
                    refuse(bytes, refused.remove(name));
                }
            }
        }
        assertTrue(refused.isEmpty() && accepted.isEmpty());
    }

    private void refuse(byte[] bytes, String reason) throws IOException {
        File src = files.newFile(), dst = files.newFile();
        Files.write(src.toPath(), bytes);
        MetadataCleaner.Unsupported rejection = assertThrows(MetadataCleaner.Unsupported.class,
                () -> PdfProcessor.inspect(src, new MetadataCleaner.Report()));
        assertEquals(reason, rejection.getMessage());
        MetadataCleaner.Unsupported second = assertThrows(MetadataCleaner.Unsupported.class,
                () -> PdfProcessor.clean(src, dst, new MetadataCleaner.Report()));
        assertEquals(reason, second.getMessage());
        assertEquals(0, dst.length());
        assertArrayEquals(bytes, Files.readAllBytes(src.toPath()));
    }

    private void rewrite(String name, byte[] bytes, int pages) throws IOException {
        File src = files.newFile();
        Files.write(src.toPath(), bytes);
        File out = new File("build/reports/pdf");
        Files.createDirectories(out.toPath());
        File dst = new File(out, name + ".clean.pdf");
        PdfProcessor.Document document = new PdfProcessor.Document(src);
        assertTrue(document.fields.contains("Author"));
        assertEquals(pages, document.pages);
        document.write(dst);
        PdfProcessor.Document result = new PdfProcessor.Document(dst);
        assertTrue(result.fields.isEmpty());
        assertEquals(pages, result.pages);
        assertArrayEquals(bytes, Files.readAllBytes(src.toPath()));
        Files.copy(src.toPath(), new File(out, name + ".input.pdf").toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    @Test public void exactByteLimits() throws IOException {
        // Padding goes before xref so the final EOF and offsets remain valid.
        String original = new String(Files.readAllBytes(fixture.toPath()), StandardCharsets.ISO_8859_1);
        int xref = original.indexOf("xref\n");
        String tail = original.substring(xref);
        for (int delta = -1; delta <= 1; ++delta) {
            int total = 8 * 1024 * 1024 + delta;
            int newOffset = total - tail.length() - (7 - Integer.toString(xref).length());
            String newTail = tail.replace("startxref\n" + xref, "startxref\n" + newOffset);
            byte[] bytes = new byte[total];
            System.arraycopy(original.getBytes(StandardCharsets.ISO_8859_1), 0, bytes, 0, xref);
            Arrays.fill(bytes, xref, newOffset, (byte)' ');
            bytes[newOffset - 1] = 10;
            System.arraycopy(newTail.getBytes(StandardCharsets.ISO_8859_1), 0, bytes, newOffset, newTail.length());
            if (delta > 0) refuse(bytes, "PDF_LIMIT");
            else rewrite("bytes" + total, bytes, 2);
        }
    }
}
