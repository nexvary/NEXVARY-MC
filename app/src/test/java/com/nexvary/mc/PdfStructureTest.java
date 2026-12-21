package com.nexvary.mc;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
}
