package com.nexvary.mc;

import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

public final class Endurance {
    public static void main(String[] args) throws Exception {
        Path directory=Files.createDirectory(Paths.get(args[0]));
        String[] names={"modern.pdf","hybrid.pdf","linear.pdf","other.png","synthetic-icc.png"};
        byte[][] source=new byte[names.length][], cleaned=new byte[names.length][];
        for(int i=0;i<names.length;i++)
            source[i]=MetadataCleaner.digest(new File(args[1],names[i]));
        PrintStream log=System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        long start=System.nanoTime(), next=start, loops=0, peak=0, longest=0;
        Instant last=Instant.now();
        log.println("utc,elapsed_ms,cycles,verified_files,heap_peak_sample,max_cycle_ms,state");
        while(true){
            long begin=System.nanoTime();
            for(int i=0;i<names.length;i++){
                File input=new File(args[1],names[i]), output=directory.resolve(names[i]).toFile();
                if(!Arrays.equals(source[i],MetadataCleaner.digest(input))) throw new IOException("Input mutated");
                EngineLab.main(new String[]{args[0],input.toString()});
                byte[] digest=MetadataCleaner.digest(output);
                if(loops==0) cleaned[i]=digest;
                if(!Arrays.equals(cleaned[i],digest)) throw new IOException("Output changed");
                Files.delete(output.toPath());
            }
            loops++;
            Runtime vm=Runtime.getRuntime();
            peak=Math.max(peak,vm.totalMemory()-vm.freeMemory());
            long now=System.nanoTime(), elapsed=(now-start)/1000000;
            longest=Math.max(longest,(now-begin)/1000000);
            Instant wall=Instant.now();
            if(java.time.Duration.between(last,wall).abs().toSeconds()>60)
                throw new IOException("Clock discontinuity or suspended process");
            last=wall;
            boolean done=elapsed>=28800000;
            if(now>=next || done){
                log.printf("%s,%d,%d,%d,%d,%d,%s%n",wall,elapsed,loops,loops*names.length,peak,longest,done?"PASS":"RUNNING");
                log.flush();
                if(log.checkError()) throw new IOException("Log failure");
                next=now+60000000000L;
            }
            if(done) return;
            Thread.sleep(500);
        }
    }
}
