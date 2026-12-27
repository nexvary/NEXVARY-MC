package com.nexvary.mc;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Host structural tests only. Never substitutes for Android codecs or PDF rendering. */
public class StructuralLab {
    static void rewrite(Path file, Path root) throws IOException {
        File src=file.toFile(), dst=root.resolve("outputs").resolve(file.getFileName()).toFile();
        MetadataCleaner.Report report=new MetadataCleaner.Report();
        report.format=FormatDetector.detect(src);
        switch(report.format){
            case "JPEG" -> {
                try(InputStream in=new BufferedInputStream(new FileInputStream(src))){
                    ByteArrayOutputStream out=new ByteArrayOutputStream();
                    Set<String> fields=Jpeg.scan(in,out);
                    if(!Collections.disjoint(fields,Set.of("ICC","APP14"))) throw new IOException("profile");
                    if(!Jpeg.scan(new ByteArrayInputStream(out.toByteArray()),null).isEmpty()) throw new AssertionError();
                    Files.write(dst.toPath(),out.toByteArray());
                }
            }
            case "PNG","WEBP" -> { Raster.inspect(src,report); Raster.rewrite(src,dst,report); }
            case "HEIF" -> {
                Heif.parse(src,report).remux(src,dst);
                MetadataCleaner.Report audit=new MetadataCleaner.Report();
                Heif.parse(dst,audit);
                if(!audit.fields.isEmpty()) throw new AssertionError();
            }
            case "PDF" -> {
                PdfProcessor.Document doc=new PdfProcessor.Document(src);
                doc.write(dst);
                doc=new PdfProcessor.Document(src);
                doc.resources(true);
                File deep=root.resolve("deep").resolve(file.getFileName()).toFile();
                doc.write(deep);
                PdfProcessor.Document checked=new PdfProcessor.Document(deep);
                checked.resources(false);
                if(checked.skipped!=0 || checked.tagged!=0 || checked.images!=doc.images) throw new AssertionError();
            }
            default -> throw new IOException("unknown");
        }
    }

    public static void main(String[] args) throws IOException {
        Path root=Path.of(args[0]);
        Files.createDirectory(root.resolve("outputs"));
        Files.createDirectory(root.resolve("deep"));
        try(var paths=Files.list(root.resolve("inputs"))){
            for(Path file:paths.sorted().toList()){
                boolean negative=file.getFileName().toString().startsWith("reject");
                try{rewrite(file,root);}
                catch(IOException error){
                    if(!negative || Files.exists(root.resolve("outputs").resolve(file.getFileName())))
                        throw new IOException(file.getFileName().toString(),error);
                    continue;
                }
                if(negative) throw new AssertionError(file);
            }
        }
    }
}
