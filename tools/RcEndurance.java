package com.nexvary.mc;

import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Isolated host qualification, using only synthetic fixtures and a newly created directory. */
public final class RcEndurance {
    static void require(boolean valid) throws IOException {
        if(!valid) throw new IOException("Host endurance invariant failed");
    }
    static long ms(long start){ return (System.nanoTime()-start)/1000000; }
    static void run(File input,File output) throws Exception {
        MetadataCleaner.Report r=new MetadataCleaner.Report();
        r.format=FormatDetector.detect(input);
        switch(r.format){
            case "JPEG":
                try(InputStream src=new BufferedInputStream(new FileInputStream(input));
                    OutputStream dst=new BufferedOutputStream(new FileOutputStream(output))){
                    Jpeg.scan(src,dst);
                }
                try(InputStream src=new FileInputStream(output)){require(Jpeg.scan(src,null).isEmpty());}
                break;
            case "GIF":
                Gif.inspect(input,r);
                Gif.clean(input,output,r);
                break;
            case "WEBP":
                Raster.inspect(input,r);
                Raster.rewrite(input,output,r);
                MetadataCleaner.Report after=new MetadataCleaner.Report();
                after.format=r.format;
                Raster.inspect(output,after);
                require(after.fields.isEmpty() && r.frames==after.frames);
                break;
            default: EngineLab.main(new String[]{output.getParent(),input.getPath()});
        }
        require(output.length()>0 && r.format.equals(FormatDetector.detect(output)));
    }
    public static void main(String[] args) throws Exception {
        Path out=Files.createDirectory(Path.of(args[0]));
        Path assets=Path.of(args[1]);
        String[] names={"modern.pdf","hybrid.pdf","linear.pdf","other.png","synthetic-icc.png",
                "hdr-pq.png","hdr-hlg.png","editable.pdf","planes.pdf","avif-still.avif",
                "appearance20.pdf","filtered.pdf","1.jpg","other.webp","motion/motion.gif",
                "motion/motion.png","motion/motion.webp","motion/lossy.webp"};
        int count=names.length;
        byte[][] originals=new byte[count][], expected=new byte[count][];
        for(int i=0;i<count;i++) originals[i]=MetadataCleaner.digest(assets.resolve(names[i]).toFile());
        File invalid=out.resolve("invalid").toFile();
        Files.write(invalid.toPath(),new byte[0],StandardOpenOption.CREATE_NEW);
        PrintStream log=System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        var bean=(com.sun.management.OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
        var runtime=ManagementFactory.getRuntimeMXBean();
        long start=System.nanoTime(),next=0,cycles=0,peak=0,maxCycle=0,maxBytes=0;
        Instant prev=Instant.now();
        log.println("utc,elapsed_ms,pid,start_ms,cycles,verified_files,expected_refusals,heap_bytes,peak_heap,cpu_ns,threads,work_peak_bytes,max_cycle_ms,state");
        boolean smoke=args.length==3 && "--smoke".equals(args[2]);
        for(;;){
            long begin=System.nanoTime();
            for(int i=0;i<count;i++){
                File src=assets.resolve(names[i]).toFile(), dst=out.resolve(src.getName()).toFile();
                require(!dst.exists() && Arrays.equals(originals[i],MetadataCleaner.digest(src)));
                run(src,dst);
                byte[] digest=MetadataCleaner.digest(dst);
                if(cycles==0) expected[i]=digest;
                require(Arrays.equals(digest,expected[i]) && Arrays.equals(originals[i],MetadataCleaner.digest(src)));
                maxBytes=Math.max(maxBytes,dst.length());
                Files.delete(dst.toPath());
            }
            try{FormatDetector.detect(invalid);throw new AssertionError("Empty file accepted");}
            catch(EOFException expectedRefusal){require(invalid.length()==0);}
            cycles++;
            Instant wall=Instant.now();
            long elapsed=ms(start);
            require(wall.isAfter(prev) && Duration.between(prev,wall).toMillis()<60000);
            prev=wall;
            long heap=Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory();
            peak=Math.max(heap,peak);
            maxCycle=Math.max(maxCycle,ms(begin));
            boolean done=elapsed>=28800000;
            if(elapsed>=next || done || smoke){
                log.printf(Locale.ROOT,"%s,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%s%n",wall,elapsed,
                    ProcessHandle.current().pid(),runtime.getStartTime(),cycles,cycles*count,cycles,heap,peak,
                    bean.getProcessCpuTime(),ManagementFactory.getThreadMXBean().getThreadCount(),maxBytes,maxCycle,
                    smoke?"SMOKE":done?"PASS":"RUNNING");
                require(!log.checkError());
                next=elapsed+30000;
            }
            if(done || (smoke && cycles==3))return;
            Thread.sleep(500);
        }
    }
}
