package com.nexvary.mc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import org.junit.Test;
import static org.junit.Assert.*;

public class PdfNavigationTest {
    private static File make(File dir, String link, String second) throws IOException {
        String[] obj={
            "<< /Type /Catalog /Pages 2 0 R /Outlines 6 0 R >>",
            "<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 300] /Resources << >> /Annots [5 0 R] >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 300] /Resources << >> >>",
            "<< /Type /Annot /Subtype /Link /P 3 0 R /Rect [1 2 25 42] /Border [0 0 0] "+link+" >>",
            "<< /Type /Outlines /First 7 0 R /Last 8 0 R /Count 2 >>",
            "<< /Count 0 /Title (First) /Parent 6 0 R /Next 8 0 R /Dest [3 0 R /Fit] >>",
            "<< /Title (Second) /Parent 6 0 R /Prev 7 0 R /Dest [4 0 R /XYZ null 50 1] "+second+" >>",
            "<< /Author (secret) /Title (remove) >>",
            "<< /Type /Page /MediaBox [0 0 300 300] >>"
        };
        StringBuilder pdf=new StringBuilder("%PDF-1.7\n");
        StringBuilder xref=new StringBuilder("xref\n0 11\n0000000000 65535 f \n");
        for(int i=0;i<obj.length;i++){
            xref.append(String.format(Locale.ROOT,"%010d 00000 n \n",pdf.length()));
            pdf.append(i+1).append(" 0 obj\n").append(obj[i]).append("\nendobj\n");
        }
        int pos=pdf.length();
        pdf.append(xref).append("trailer\n<< /Size 11 /Root 1 0 R /Info 9 0 R >>\nstartxref\n")
                .append(pos).append("\n%%EOF\n");
        File input=new File(dir,"nav.pdf");
        Files.write(input.toPath(),pdf.toString().getBytes(StandardCharsets.ISO_8859_1));
        return input;
    }

    @Test public void writerLeafWithExplicitZeroCount() throws Exception {
        File input=File.createTempFile("writer-heading",".pdf");
        byte[] encoded=Files.readAllBytes(new File("src/androidTest/assets/writer-heading.b64").toPath());
        Files.write(input.toPath(),java.util.Base64.getMimeDecoder().decode(encoded));
        PdfProcessor.Document document=new PdfProcessor.Document(input);
        assertTrue(document.pages > 0);
        Files.delete(input.toPath());
    }

    @Test public void markupAndOutlineValidation() throws IOException {
        File f=File.createTempFile("nav-test-",".pdf");
        try{
            File sample=new File("src/androidTest/assets/markup.pdf");
            PdfProcessor.Document document=new PdfProcessor.Document(sample);
            document.resources(true);
            document.write(f);
            PdfOutputAudit.verify(Files.readAllBytes(f.toPath()),()->false);
            String src=new String(Files.readAllBytes(sample.toPath()),StandardCharsets.ISO_8859_1);
            for(String bad:new String[]{src.replace("/Count -1","/Count -2"),src.replace("/Last 8","/Last 7"),
                    src.replace("/First 8","/First 6"),src.replace("/F 4","/T 4"),
                    src.replace("/QuadPoints","/MyComments"),src.replace("/GoTo ","/URI  ")}){
                assertNotEquals(src,bad);
                assertEquals(src.length(),bad.length());
                Files.write(f.toPath(),bad.getBytes(StandardCharsets.ISO_8859_1));
                assertThrows(IOException.class,()->new PdfProcessor.Document(f));
            }
        }finally{Files.deleteIfExists(f.toPath());}
    }

    @Test public void navigation() throws Exception {
        File dir=Files.createTempDirectory("nav-test").toFile();
        File output=new File(dir,"result.pdf");
        String local="/Dest [4 0 R /Fit]";
        for(String link:new String[]{local,"/A << /S /GoTo /D [4 0 R /FitH 90] >>"}){
            PdfProcessor.Document d=new PdfProcessor.Document(make(dir,link,""));
            d.resources(true);
            d.write(output);
            PdfProcessor.Document check=new PdfProcessor.Document(output);
            String body=new String(Files.readAllBytes(output.toPath()),StandardCharsets.ISO_8859_1);
            assertTrue(check.pages==2 && check.fields.isEmpty());
            assertTrue(body.contains("/Link") && body.contains("(First)") && body.contains("(Second)"));
            assertTrue(body.contains(link.startsWith("/A")?"/FitH 90":"/Dest [ 4 0 R /Fit"));
            assertFalse(body.contains("secret") || body.contains("(remove)"));
            Files.delete(output.toPath());
        }
        for(String bad:new String[]{local+" /T (secret)", local+" /Contents (secret)",
                "/A << /S /URI /URI (https://example.org) >>","/Dest [10 0 R /Fit]",
                "/Dest [4 0 R /XYZ null (secret) null]",local+" /A << /S /GoTo /D [4 0 R /Fit] >>",
                "/A << /S /GoTo /D [4 0 R /Fit] /Next 7 0 R >>"}){
            File input=make(dir,bad,"");
            assertThrows(IOException.class,()->new PdfProcessor.Document(input));
        }
        File invalidCount=make(dir,local,"/Count 2");
        assertThrows(IOException.class,()->new PdfProcessor.Document(invalidCount));
        File cyclic=make(dir,local,"/Next 7 0 R");
        assertThrows(IOException.class,()->new PdfProcessor.Document(cyclic));
        Files.delete(cyclic.toPath());
        Files.delete(dir.toPath());
    }
}
