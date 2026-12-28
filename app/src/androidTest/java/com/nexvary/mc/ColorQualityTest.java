package com.nexvary.mc;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import java.io.*;
import java.util.Locale;
import org.junit.*;
import static org.junit.Assert.*;

public class ColorQualityTest {
    @Test public void redundantSrgbProfileDoesNotForceRecompression() throws Exception {
        Uri uri=device.input("1.jpg");
        MetadataCleaner.Report r=MetadataCleaner.preview(device.ctx,uri);
        assertTrue(r.fields.contains("ICC"));
        ByteArrayOutputStream stripped=new ByteArrayOutputStream();
        try(InputStream in=device.cr.openInputStream(uri)){Jpeg.scan(in,stripped);}
        File copy=MetadataCleaner.clean(device.ctx,uri,r);
        try{
            assertFalse(r.reencoded);
            assertArrayEquals(stripped.toByteArray(),java.nio.file.Files.readAllBytes(copy.toPath()));
        }finally{java.nio.file.Files.deleteIfExists(copy.toPath());}
    }
    private final DeviceTest device=new DeviceTest();
    @After public void cleanup(){device.cleanup();}

    @Test public void cmykDoesNotReachExport() throws Exception {
        Uri uri=device.input("reject-cmyk.jpg");
        try{
            MetadataCleaner.preview(device.ctx,uri);
            fail("CMYK was accepted");
        }catch(IOException expected){
            try(InputStream in=device.cr.openInputStream(uri)){
                assertThrows(IOException.class,()->Jpeg.scan(in,null));
            }
        }
    }

    @Test public void p3ToSrgbQuality() throws Exception {
        Context ctx=device.ctx;
        Uri uri=device.input("display-p3.jpg");
        MetadataCleaner.Report report=MetadataCleaner.preview(ctx,uri);
        assertTrue(report.fields.contains("ICC"));
        assertTrue(report.reencoded);
        File out=MetadataCleaner.clean(ctx,uri,report);
        try(PrintWriter log=new PrintWriter(ctx.openFileOutput("quality.csv",0))){
            assertTrue(MetadataCleaner.inspect(out).isEmpty());
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inPreferredColorSpace=ColorSpace.get(ColorSpace.Named.SRGB);
            Bitmap before;
            try(InputStream in=device.cr.openInputStream(uri)){
                before=BitmapFactory.decodeStream(in,null,opts);
            }
            Bitmap after=BitmapFactory.decodeFile(out.getPath(),opts);
            assertEquals(before.getWidth(),after.getWidth());
            assertEquals(before.getHeight(),after.getHeight());
            // Global RGB-channel statistics on decoded, display-referred samples.
            double sx=0,sy=0,xx=0,yy=0,xy=0,absolute=0,squared=0,n=0;
            for(int y=0;y<after.getHeight();y++) for(int x=0;x<after.getWidth();x++){
                int a=before.getPixel(x,y),b=after.getPixel(x,y);
                for(int shift=0;shift<24;shift+=8){
                    int u=(a>>shift)&255,v=(b>>shift)&255;
                    sx+=u; sy+=v; xx+=u*u; yy+=v*v; xy+=u*v;
                    absolute+=Math.abs(u-v); squared+=(u-v)*(u-v); n++;
                }
            }
            before.recycle(); after.recycle();
            double mx=sx/n,my=sy/n;
            double mae=absolute/n,psnr=10*Math.log10(65025*n/squared);
            double ssim=(2*mx*my+6.5025)*(2*(xy/n-mx*my)+58.5225)/
                    ((mx*mx+my*my+6.5025)*((xx+yy)/n-mx*mx-my*my+58.5225));
            log.println("profile,psnr_db,global_ssim,mae");
            log.printf(Locale.ROOT,"P3_to_sRGB,%.4f,%.6f,%.4f%n",psnr,ssim,mae);
            assertTrue("PSNR "+psnr,psnr>=25);
            assertTrue("SSIM "+ssim,ssim>=0.90);
            assertTrue("MAE "+mae,mae<=12);
        }finally{assertTrue(out.delete());}
    }
}
