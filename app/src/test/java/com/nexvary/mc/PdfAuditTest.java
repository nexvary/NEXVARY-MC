package com.nexvary.mc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PdfAuditTest {
    @Rule public TemporaryFolder dir=new TemporaryFolder();

    private File sample(String version,String extra,String value) throws IOException {
        String[] body={
            "<< /Type /Catalog /Pages 2 0 R "+extra+" >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /MediaBox [0 0 200 200] /Resources << >> /Parent 2 0 R >>",
            "<< /Author 5 0 R /Custom <FEFF06230628> /Verified false >>",value
        };
        StringBuilder data=new StringBuilder("%PDF-"+version+"\n");
        StringBuilder xref=new StringBuilder("xref\n0 6\n0000000000 65535 f \n");
        for(int i=0;i<body.length;i++){
            xref.append(String.format(Locale.ROOT,"%010d 00000 n \n",data.length()));
            data.append(i+1).append(" 0 obj\n").append(body[i]).append("\nendobj\n");
        }
        int start=data.length();
        data.append(xref).append("trailer\n<< /Size 6 /Root 1 0 R /Info 4 0 R >>\nstartxref\n")
                .append(start).append("\n%%EOF\n");
        File input=dir.newFile();
        Files.write(input.toPath(),data.toString().getBytes(StandardCharsets.ISO_8859_1));
        return input;
    }

    @Test public void indirectUnicodeAndIndependentAudit() throws IOException {
        for(String version:new String[]{"1.0","1.1","1.2","1.3","1.4","1.5","1.6","1.7","2.0"}){
            File in=sample(version,"/Lang (ar /Metadata (/Author))","(SECRET)");
            File out=dir.newFile();
            PdfProcessor.Document d=new PdfProcessor.Document(in);
            assertTrue(d.fields.contains("Author") && d.fields.contains("Custom PDF"));
            d.write(out);
            byte[] bytes=Files.readAllBytes(out.toPath());
            PdfOutputAudit.verify(bytes,()->false);
            assertThrows(InterruptedIOException.class,()->PdfOutputAudit.verify(bytes,()->true));
            String s=new String(bytes,StandardCharsets.ISO_8859_1);
            assertTrue(s.startsWith("%PDF-"+version));
            assertFalse(s.contains("SECRET") || s.contains("FEFF") || s.contains("/Info "));
            for(String bad:new String[]{s+"x",s.replace("/Lang ","/Info "),s.replace("xref","xrag"),
                    s.replace("0000000015 ","0000000014 "),s.replace("/Root ","/Info ")}){
                assertNotEquals(s,bad);
                assertThrows(IOException.class,()->PdfOutputAudit.verify(
                        bad.getBytes(StandardCharsets.ISO_8859_1),()->false));
            }
        }
    }

    @Test public void sharedAndUnsupported() throws IOException {
        for(File invalid:new File[]{sample("1.7","/Lang 5 0 R","(SECRET)"),
                sample("2.0","","5 0 R"),sample("2.0","/DPartRoot 5 0 R","(SECRET)"),
                sample("2.1","","(SECRET)"),sample("2.0","","<< /Nested (SECRET) >>")})
            assertThrows(IOException.class,()->new PdfProcessor.Document(invalid));
    }
}
