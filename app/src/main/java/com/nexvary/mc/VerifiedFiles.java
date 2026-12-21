package com.nexvary.mc;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.LongSupplier;

/** The only expirable entries are direct, non-symlink MC copies inside private cache. */
final class VerifiedFiles {
    static final long TTL=7L*24*60*60*1000;
    private static final Map<File,Integer> readers=new HashMap<>();

    static final class Lease implements AutoCloseable {
        private File key;
        private Lease(File file){key=file;}
        @Override public void close(){
            synchronized(VerifiedFiles.class){
                if(key==null) return;
                int remaining=readers.get(key)-1;
                if(remaining==0) readers.remove(key);
                else readers.put(key,remaining);
                key=null;
            }
        }
    }
    static synchronized Lease acquire(File file) throws IOException {
        File key=file.getCanonicalFile();
        touch(file);
        readers.put(key,readers.getOrDefault(key,0)+1);
        return new Lease(key);
    }
    static synchronized void touch(File file) throws IOException {
        if(!Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS) ||
                !file.setLastModified(System.currentTimeMillis())) throw new IOException();
    }
    static void clear(File directory) throws IOException {
        sweep(directory,0,true);
    }
    static void expire(File directory,LongSupplier clock) throws IOException {
        sweep(directory,clock.getAsLong(),false);
    }
    private static synchronized void sweep(File directory,long now,boolean manual) throws IOException {
        if(!Files.isDirectory(directory.toPath(),LinkOption.NOFOLLOW_LINKS)) return;
        File[] files=directory.listFiles();
        if(files==null) throw new IOException();
        for(File file:files){
            if(!file.getName().matches("MC-[a-zA-Z0-9-]+[.](jpg|heic|webp|pdf|png)") ||
                    !Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS) ||
                    readers.containsKey(file.getCanonicalFile())) continue;
            long modified=file.lastModified();
            if(manual || (modified>0 && modified<=now-TTL)) Files.deleteIfExists(file.toPath());
        }
    }
}
