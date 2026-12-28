package com.nexvary.mc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.CRC32;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class ResidualPrivacyTest {
    @Rule public TemporaryFolder tmp=new TemporaryFolder();
    private File pdf(String extra, String annots) throws Exception {
        String[] objects={
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Count 1 /Kids [3 0 R] >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 32 32] /Thumb 4 0 R "+extra+" "+annots+" >>",
            "<< /Type /XObject /Subtype /Image /Width 4 /Height 1 /ColorSpace /DeviceRGB /BitsPerComponent 8 /Length 12 >>\nstream\nPRIVATE-PREV\nendstream",
            "[6 0 R]",
            "<< /Type /Annot /Subtype /Link /Rect [0 0 12 12] /Dest [3 0 R /Fit] >>"};
        StringBuilder s=new StringBuilder("%PDF-1.7\n");
        StringBuilder x=new StringBuilder("xref\n0 7\n0000000000 65535 f \n");
        for(int i=0;i<objects.length;i++){
            x.append(String.format(Locale.ROOT,"%010d 00000 n \n",s.length()));
            s.append(i+1).append(" 0 obj\n").append(objects[i]).append("\nendobj\n");
        }
        int pos=s.length();
        s.append(x).append("trailer\n<< /Size 7 /Root 1 0 R >>\nstartxref\n").append(pos).append("\n%%EOF\n");
        File f=tmp.newFile();
        Files.write(f.toPath(),s.toString().getBytes(StandardCharsets.US_ASCII));
        return f;
    }
    @Test public void discardOnlyDetachedPreview() throws Exception {
        PdfProcessor.Document d=new PdfProcessor.Document(pdf("",""));
        assertTrue(d.fields.contains("Thumbnail"));
        File out=tmp.newFile();
        d.write(out);
        String raw=new String(Files.readAllBytes(out.toPath()),StandardCharsets.ISO_8859_1);
        assertFalse(raw.contains("/Thumb")||raw.contains("PRIVATE-PREV"));
        assertTrue(new PdfProcessor.Document(out).fields.isEmpty());
        PdfOutputAudit.verify(Files.readAllBytes(out.toPath()),()->false);
    }
    @Test public void refuseSharedPreview() {
        assertThrows(IOException.class,()->new PdfProcessor.Document(pdf("/Resources << /XObject << /Im 4 0 R >> >>","")));
    }
    @Test public void indirectAnnotationArrayKeepsLocalLink() throws Exception {
        PdfProcessor.Document d=new PdfProcessor.Document(pdf("","/Annots 5 0 R"));
        File out=tmp.newFile();
        d.write(out);
        assertTrue(new String(Files.readAllBytes(out.toPath()),StandardCharsets.ISO_8859_1).contains("/Link"));
        assertEquals(1,new PdfProcessor.Document(out).pages);
        assertThrows(IOException.class,()->new PdfProcessor.Document(pdf("","/Annots 4 0 R")));
    }
    @Test public void privateProfileLabelCannotSurvive() throws Exception {
        byte[] data=Files.readAllBytes(new File("src/androidTest/assets/synthetic-icc.png").toPath());
        java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(data);
        int n=b.getInt(33);
        b.position(41);
        b.put("GPS PRIVATE".getBytes(StandardCharsets.US_ASCII));
        CRC32 crc=new CRC32();
        crc.update(data,37,n+4);
        b.putInt(41+n,(int)crc.getValue());
        File f=tmp.newFile();
        Files.write(f.toPath(),data);
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        r.format="PNG";
        assertThrows(MetadataCleaner.Unsupported.class,()->Raster.inspect(f,r));
    }
    @Test public void embeddedPrivateDescriptionRefusedEvenWithValidCrc() throws Exception {
        byte[] data=Files.readAllBytes(new File("src/androidTest/assets/synthetic-icc.png").toPath());
        int n=java.nio.ByteBuffer.wrap(data).getInt(33);
        ByteArrayOutputStream icc=new ByteArrayOutputStream();
        try(java.util.zip.InflaterInputStream in=new java.util.zip.InflaterInputStream(
                new ByteArrayInputStream(data,54,n-13))){
            byte[] block=new byte[128];
            for(int k;(k=in.read(block))!=-1;) icc.write(block,0,k);
        }
        byte[] profile=icc.toByteArray();
        int description=java.nio.ByteBuffer.wrap(profile).getInt(136);
        System.arraycopy("Private Owner".getBytes(StandardCharsets.UTF_16BE),0,profile,description+28,26);
        ByteArrayOutputStream payload=new ByteArrayOutputStream();
        payload.write(data,37,17);
        try(java.util.zip.DeflaterOutputStream zip=new java.util.zip.DeflaterOutputStream(payload)){
            zip.write(profile);
        }
        CRC32 crc=new CRC32();
        crc.update(payload.toByteArray());
        File f=tmp.newFile();
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(f))){
            out.write(data,0,33);
            out.writeInt(payload.size()-4);
            out.write(payload.toByteArray());
            out.writeInt((int)crc.getValue());
            out.write(data,45+n,data.length-45-n);
        }
        MetadataCleaner.Report report=new MetadataCleaner.Report();
        report.format="PNG";
        assertEquals("COLOR",assertThrows(MetadataCleaner.Unsupported.class,()->Raster.inspect(f,report)).getMessage());
    }
}
