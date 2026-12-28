package com.nexvary.mc;
import java.io.*;
import java.nio.file.Files;
import java.util.*;

public final class EngineLab {
    public static void main(String[] args) throws Exception {
        for(int i=1;i<args.length;i++){
            File src=new File(args[i]), dst=new File(args[0],src.getName());
            long start=System.nanoTime();
            byte[] hash=MetadataCleaner.digest(src);
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            r.format=FormatDetector.detect(src);
            if(r.format.equals("PNG")){
                Raster.inspect(src,r);
                Raster.clean(src,dst,r);
                MetadataCleaner.Report after=new MetadataCleaner.Report();
                after.format=r.format;
                Raster.inspect(dst,after);
                if(after.width!=r.width || after.height!=r.height || !after.fields.isEmpty())
                    throw new AssertionError();
            }else if(r.format.equals("AVIF")){
                Heif.parse(src,r).remux(src,dst);
            }else if(r.format.equals("TIFF")){
                Tiff.inspect(src,r);
                Tiff.clean(src,dst,r);
            }else{
                PdfProcessor.Document doc=new PdfProcessor.Document(src);
                doc.resources(true);
                doc.write(dst);
                PdfProcessor.Document output=new PdfProcessor.Document(dst);
                PdfOutputAudit.verify(output.data,()->false);
                output.resources(false);
                if(output.pages!=doc.pages || !output.fields.isEmpty() || output.skipped+output.tagged!=0)
                    throw new AssertionError();
            }
            if(!Arrays.equals(hash,MetadataCleaner.digest(src))) throw new AssertionError();
            System.out.printf(Locale.ROOT,"%s,%d,%d,%.2f,%d%n",src.getName(),src.length(),dst.length(),
                (System.nanoTime()-start)/1e6,Runtime.getRuntime().maxMemory());
        }
    }
}
