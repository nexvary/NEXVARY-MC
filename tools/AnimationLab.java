package com.nexvary.mc;

import java.io.File;
import java.nio.file.Files;

public final class AnimationLab {
    public static void main(String[] args) throws Exception {
        File output=new File(args[0]);
        Files.createDirectories(output.toPath());
        for(int i=1;i<args.length;i++){
            File input=new File(args[i]), dest=new File(output,input.getName());
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            r.format=FormatDetector.detect(input);
            System.out.println(input.getName()+" "+r.format);
            if(r.format.equals("GIF")){
                Gif.inspect(input,r);
                Gif.clean(input,dest,r);
            }else{
                Raster.inspect(input,r);
                Raster.rewrite(input,dest,r);
            }
            if(r.fields.isEmpty() || r.frames<1) throw new AssertionError();
        }
    }
}
