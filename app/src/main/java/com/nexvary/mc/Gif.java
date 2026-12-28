package com.nexvary.mc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;

/** GIF87a/89a. Preserve compressed frames and playback controls exactly. */
final class Gif {
    private static void require(boolean ok) throws IOException {
        if (!ok) throw new MetadataCleaner.CorruptImage();
    }

    private static int little(DataInputStream in) throws IOException {
        return Short.reverseBytes(in.readShort()) & 65535;
    }

    private final MetadataCleaner.Report report;
    private final DataInputStream in;
    private final OutputStream out;
    private final byte[] buffer = new byte[768];
    private int frames;
    private long expanded;

    private Gif(DataInputStream in, OutputStream out, MetadataCleaner.Report report) {
        this.in=in;
        this.out=out;
        this.report=report;
    }

    private void poll() throws InterruptedIOException {
        if (report.cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())
            throw new InterruptedIOException();
    }

    private void transfer(int n) throws IOException {
        in.readFully(buffer,0,n);
        if (out!=null) out.write(buffer,0,n);
    }

    private void emit(int value) throws IOException {
        if (out!=null) out.write(value);
    }

    private int palette(int flags) throws IOException {
        if ((flags&128)==0) return 0;
        int count=2<<(flags&7);
        transfer(3*count);
        return count;
    }

    // LZW dictionary entries only need their decoded length. Every literal
    // is checked when introduced, so no decoded index can escape the palette.
    private void imageData(int colors, long pixels) throws IOException {
        int minimum=in.readUnsignedByte();
        require(minimum>=2 && minimum<=8);
        emit(minimum);
        int clear=1<<minimum, stop=clear+1, next=stop+1, width=minimum+1;
        int previous=-1, bits=0, value=0;
        int[] length=new int[4096];
        Arrays.fill(length,0,clear,1);
        boolean first=true, ended=false;
        while (true) {
            poll();
            int n=in.readUnsignedByte();
            emit(n);
            if (n==0) break;
            transfer(n);
            for (int i=0;i<n;i++) {
                require(!ended);
                value|=(buffer[i]&255)<<bits;
                bits+=8;
                while (bits>=width) {
                    int code=value&((1<<width)-1);
                    value>>>=width;
                    bits-=width;
                    require(!first || code==clear);
                    first=false;
                    if (code==clear) {
                        previous=-1; next=stop+1; width=minimum+1;
                        continue;
                    }
                    if (code==stop) {
                        require(pixels==0 && bits<8 && value==0);
                        ended=true;
                        break;
                    }
                    require(code<=next && (code>=clear || code<colors));
                    if (previous<0) require(code<clear);
                    if (previous>=0 && next<4096) {
                        length[next++]=length[previous]+1;
                        if (width<12 && next==(1<<width)) width++;
                    }
                    pixels-=length[code];
                    require(pixels>=0);
                    previous=code;
                }
            }
        }
        require(ended);
    }

    private void skipBlocks() throws IOException {
        for (int n;(n=in.readUnsignedByte())!=0;) {
            poll();
            in.readFully(buffer,0,n);
        }
    }

    private void scan() throws IOException {
        transfer(6);
        String version=new String(buffer,0,6,StandardCharsets.US_ASCII);
        require(version.equals("GIF87a") || version.equals("GIF89a"));
        transfer(7);
        DataInputStream screen=new DataInputStream(new ByteArrayInputStream(buffer,0,7));
        int width=little(screen),height=little(screen);
        require(width>0 && height>0);
        report.width=width;
        report.height=height;
        if ((long)width*height>Runtime.getRuntime().maxMemory()/10)
            throw new MetadataCleaner.Unsupported("PIXEL_LIMIT",Runtime.getRuntime().maxMemory()/10,"px");
        int background=buffer[5]&255;
        int global=palette(buffer[4]&255);
        require(global==0 || background<global);
        int transparent=-1;
        boolean pending=false, loop=false;
        while (true) {
            poll();
            int marker=in.readUnsignedByte();
            if (marker==0x3b) {
                require(!pending && frames>0 && in.read()==-1);
                emit(marker);
                report.frames=frames;
                return;
            }
            if (marker==0x2c) {
                emit(marker);
                transfer(9);
                DataInputStream desc=new DataInputStream(new ByteArrayInputStream(buffer,0,9));
                int x=little(desc),y=little(desc),w=little(desc),h=little(desc);
                require(w>0 && h>0 && x+w<=width && y+h<=height && (buffer[8]&24)==0);
                int local=palette(buffer[8]&255);
                int colors=local>0?local:global;
                require(colors>0 && transparent<colors);
                expanded+=(long)w*h;
                if(++frames>10000) throw new MetadataCleaner.Unsupported("FRAME_LIMIT",10000,"frames");
                if(expanded>(1L<<28)) throw new MetadataCleaner.Unsupported("PIXEL_LIMIT",1L<<28,"total");
                imageData(colors,(long)w*h);
                pending=false;
                transparent=-1;
                continue;
            }
            require(marker==0x21);
            int type=in.readUnsignedByte();
            if (type==0xfe) {
                skipBlocks();
                report.fields.add("Comment");
            } else if (type==0xf9) {
                require(!pending);
                emit(marker); emit(type);
                transfer(6);
                require(buffer[0]==4 && buffer[5]==0 && (buffer[1]&0xe0)==0 && (buffer[1]&28)<=16);
                if ((buffer[1]&1)!=0) {
                    transparent=buffer[4]&255;
                    report.retained.add("Alpha");
                }
                pending=true;
            } else if (type==0xff) {
                require(in.readUnsignedByte()==11);
                in.readFully(buffer,0,11);
                String app=new String(buffer,0,11,StandardCharsets.US_ASCII);
                if (app.equals("XMP DataXMP")) {
                    skipBlocks();
                    report.fields.add("XMP");
                } else if (app.equals("NETSCAPE2.0") || app.equals("ANIMEXTS1.0")) {
                    require(!loop && frames==0);
                    loop=true;
                    emit(marker); emit(type); emit(11);
                    if (out!=null) out.write(buffer,0,11);
                    transfer(5);
                    require(buffer[0]==3 && buffer[1]==1 && buffer[4]==0);
                } else throw new MetadataCleaner.Unsupported("ANIMATION");
            } else throw new MetadataCleaner.Unsupported("ANIMATION");
        }
    }

    private static void parse(File file, OutputStream out, MetadataCleaner.Report report) throws IOException {
        try (DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            new Gif(in,out,report).scan();
        }
    }

    static void inspect(File file, MetadataCleaner.Report report) throws IOException {
        parse(file,null,report);
    }

    static void clean(File src, File dst, MetadataCleaner.Report before) throws IOException {
        MessageDigest digest;
        try { digest=MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
        MetadataCleaner.Report audit=new MetadataCleaner.Report(), after=new MetadataCleaner.Report();
        audit.cancelled=after.cancelled=before.cancelled;
        try (OutputStream out=new BufferedOutputStream(new DigestOutputStream(new FileOutputStream(dst),digest))) {
            parse(src,out,audit);
        }
        if (before.issue!=null) before.issue.phase="VERIFY";
        require(MessageDigest.isEqual(digest.digest(),MetadataCleaner.digest(dst)));
        inspect(dst,after);
        require(audit.fields.equals(before.fields) && after.fields.isEmpty() && audit.frames==before.frames &&
                after.frames==audit.frames && after.width==before.width && after.height==before.height &&
                after.retained.equals(before.retained));
    }
}
