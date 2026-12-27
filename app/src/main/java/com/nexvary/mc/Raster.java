package com.nexvary.mc;

import android.graphics.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Static PNG and WebP. Never re-encode the image bitstream. */
final class Raster {
    private static void poll(MetadataCleaner.Report r) throws InterruptedIOException {
        if(r.cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())
            throw new InterruptedIOException();
    }

    private static final long PNG = 0x89504e470d0a1a0aL;
    private static final Set<String> PNG_CORE = new HashSet<>(Arrays.asList(
            "IHDR","PLTE","tRNS","cHRM","gAMA","sRGB","iCCP","IDAT","IEND"));

    private static void check(boolean ok) throws IOException {
        if (!ok) throw new IOException();
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    private static void size(int w, int h) throws IOException {
        check(w > 0 && h > 0);
        if(w>65535 || h>65535 || (long)w*h>Runtime.getRuntime().maxMemory()/10)
            throw new MetadataCleaner.Unsupported("LIMIT");
    }

    private static String tag(DataInput in) throws IOException {
        byte[] b = new byte[4];
        in.readFully(b);
        return new String(b, StandardCharsets.ISO_8859_1);
    }

    private static int le24(DataInput in) throws IOException {
        return in.readUnsignedByte() | in.readUnsignedByte()<<8 | in.readUnsignedByte()<<16;
    }

    private static final class Range {
        final long offset;
        final int length;
        Range(long start, int bytes) { offset=start; length=bytes; }
    }

    private static final class Plan {
        final List<Range> keep = new ArrayList<>();
        int w, h;
        boolean alphaChunk;
    }

    // Validate exact zlib termination, row lengths and filter bytes, including Adam7.
    private static final class Rows {
        final Inflater z = new Inflater();
        final byte[] decoded = new byte[16384];
        final int[] lengths = new int[8], counts = new int[8];
        int pass, left;
        void init(int w, int h, int bits, boolean interlace) {
            int[][] steps = {{0,0,8,8},{4,0,8,8},{0,4,4,8},{2,0,4,4},
                    {0,2,2,4},{1,0,2,2},{0,1,1,2},{0,0,1,1}};
            pass = interlace ? 0 : 7;
            for (int i=pass;i<(interlace?7:8);i++) {
                int[] s=steps[i];
                int columns=(w+s[2]-1-s[0])/s[2];
                if(columns>0) {
                    lengths[i]=(columns*bits+7)/8;
                    counts[i]=(h+s[3]-1-s[1])/s[3];
                }
            }
        }
        void accept(byte[] b, int n) throws IOException {
            check(!z.finished());
            z.setInput(b,0,n);
            try {
                while(true) {
                    int read=z.inflate(decoded);
                    check(!z.needsDictionary());
                    for(int i=0;i<read;) {
                        if(left==0) {
                            while(pass<8 && counts[pass]==0) pass++;
                            check(pass<8 && (decoded[i++]&255)<=4);
                            counts[pass]--;
                            left=lengths[pass];
                        }
                        int skip=Math.min(left,read-i);
                        i+=skip;
                        left-=skip;
                    }
                    if(z.finished()) { check(z.getRemaining()==0); return; }
                    if(z.needsInput() && read<decoded.length) return;
                    check(read>0);
                }
            } catch(DataFormatException bad) { throw new IOException(); }
        }
        void finish() throws IOException {
            check(z.finished() && left==0);
            for(int i:counts) check(i==0);
        }
    }

    private static int word(RandomAccessFile in, boolean little) throws IOException {
        short n=in.readShort();
        return (little?Short.reverseBytes(n):n)&0xffff;
    }
    // Some platform codecs ignore orientation in PNG/WebP. Do not silently
    // remove an orientation transform even when both Android renders match.
    private static void exif(RandomAccessFile in, int n, MetadataCleaner.Report r) throws IOException {
        long start=in.getFilePointer(), end=start+n;
        check(n>=8);
        if(tag(in).equals("Exif") && in.readUnsignedShort()==0) start+=6;
        in.seek(start);
        int order=in.readUnsignedShort();
        check(order==0x4949 || order==0x4d4d);
        boolean little=order==0x4949;
        check(word(in,little)==42);
        int offset=in.readInt();
        if(little) offset=Integer.reverseBytes(offset);
        check(offset>=8 && start+offset+2<=end);
        in.seek(start+offset);
        int entries=word(in,little);
        check(entries<=4096 && in.getFilePointer()+12L*entries+4<=end);
        for(int i=0;i<entries;i++) {
            long next=in.getFilePointer()+12;
            switch(word(in,little)) {
                case 274:
                    check(word(in,little)==3 && in.readInt()==(little?0x01000000:1));
                    r.orientation=word(in,little);
                    if(r.orientation!=1) throw new MetadataCleaner.Unsupported("ORIENTATION");
                    r.fields.add("EXIF 0x0112");
                    break;
                case 271: r.fields.add("Make"); break;
                case 272: r.fields.add("Model"); break;
                case 315: r.fields.add("Author"); break;
                case 305: r.fields.add("Software"); break;
                case 306: r.fields.add("DateTime"); break;
                case 34853: r.fields.add("GPS"); break;
                case 33432: r.fields.add("Copyright"); break;
            }
            in.seek(next);
        }
        if(in.readInt()!=0) r.fields.add("IFD1");
    }

    // Never display values or untrusted chunk names.
    private static void metadata(RandomAccessFile in, String kind, int n, MetadataCleaner.Report r)
            throws IOException {
        switch(kind) {
            case "tEXt": case "zTXt": case "iTXt":
                r.fields.add(kind);
                byte[] b=new byte[Math.min(n,80)];
                in.readFully(b);
                String key=new String(b,StandardCharsets.ISO_8859_1);
                int end=key.indexOf(0);
                if(end>0) switch(key.substring(0,end).toLowerCase(Locale.ROOT)) {
                    case "xml:com.adobe.xmp": r.fields.add("XMP"); break;
                    case "comment": r.fields.add("Comment"); break;
                    case "author": r.fields.add("Author"); break;
                    case "software": r.fields.add("Software"); break;
                    case "creation time": r.fields.add("Creation Time"); break;
                }
                break;
            case "EXIF": case "eXIf": r.fields.add("EXIF"); exif(in,n,r); break;
            case "tIME": r.fields.add(kind); break;
            case "XMP ": r.fields.add("XMP"); break;

            default: r.fields.add("Ancillary");
        }
    }

    // Preserve bounded RGB matrix/TRC display profiles byte-for-byte. Reject unknown
    // tag families (including metadata dictionaries), truncated and trailing streams.
    private static void profile(RandomAccessFile in,int n,int type) throws IOException {
        if(n<4 || n>1048576 || (type!=2 && type!=3 && type!=6))
            throw new MetadataCleaner.Unsupported("COLOR");
        byte[] compressed=new byte[n];
        in.readFully(compressed);
        int i=0;
        while(i<n && compressed[i]!=0) {
            int ch=compressed[i++]&255;
            check(ch>=32 && (ch<=126 || ch>=161) && i<=79);
        }
        check(i>0 && i+2<n && compressed[i+1]==0);
        Inflater z=new Inflater();
        try {
            z.setInput(compressed,i+2,n-i-2);
            byte[] raw=new byte[1048577];
            int length=0;
            while(!z.finished()){
                int k=z.inflate(raw,length,raw.length-length);
                check(k!=0 || z.finished());
                length+=k;
                check(length<raw.length);
            }
            check(z.getRemaining()==0 && length>=132);
            java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(raw);
            check(b.getInt(0)==length && b.getInt(36)==0x61637370);
            if(b.getInt(12)!=0x6d6e7472 || b.getInt(16)!=0x52474220 || b.getInt(20)!=0x58595a20)
                throw new MetadataCleaner.Unsupported("COLOR");
            int count=b.getInt(128);
            check(count>=7 && count<=32 && 132+12*count<=length);
            Set<String> required=new HashSet<>(Arrays.asList("rXYZ","gXYZ","bXYZ","wtpt","rTRC","gTRC","bTRC"));
            Set<String> seen=new HashSet<>();
            for(int j=132;j<132+12*count;j+=12){
                String name=new String(raw,j,4,StandardCharsets.US_ASCII);
                check(seen.add(name));
                if(!required.remove(name) && !Arrays.asList("desc","cprt","chad","bkpt","chrm").contains(name))
                    throw new MetadataCleaner.Unsupported("COLOR");
                int offset=b.getInt(j+4),size=b.getInt(j+8);
                check(offset>=132+12*count && offset%4==0 && size>=8 && offset<=length-size);
                String kind=new String(raw,offset,4,StandardCharsets.US_ASCII);
                if(name.endsWith("XYZ") || name.endsWith("pt")) check(kind.equals("XYZ ") && size>=20);
                if(name.endsWith("TRC")) check((kind.equals("curv") || kind.equals("para")) && size>=12);
            }
            check(required.isEmpty());
        }catch(DataFormatException e){throw new IOException(e);}
        finally{z.end();}
    }

    private static Plan png(RandomAccessFile in, MetadataCleaner.Report r) throws IOException {
        check(in.readLong()==PNG);
        Plan p=new Plan();
        p.keep.add(new Range(0,8));
        int count=0, type=-1, depth=0, palette=0;
        boolean data=false, past=false;
        Set<String> seen=new HashSet<>();
        Rows rows=new Rows();
        byte[] buf=new byte[32768];
        try {
            while(true) {
                poll(r);
                long start=in.getFilePointer();
                int n=in.readInt();
                String k=tag(in);
                check(++count<=Math.min(250000,Runtime.getRuntime().maxMemory()/1024) && n>=0 && start+12+n<=in.length() &&
                        k.matches("[a-zA-Z]{2}[A-Z][a-zA-Z]"));
                check(count!=1 || k.equals("IHDR"));
                if(data && !k.equals("IDAT")) past=true;
                if(PNG_CORE.contains(k)) {
                    check(k.equals("IDAT") || seen.add(k));
                    p.keep.add(new Range(start,12+n));
                    if(!k.equals("IHDR") && !k.equals("IDAT") && !k.equals("IEND"))
                        r.retained.add(k);
                }
                switch(k) {
                    case "IHDR":
                        check(n==13);
                        p.w=in.readInt(); p.h=in.readInt(); r.width=p.w; r.height=p.h;
                        check(p.w>0 && p.h>0);
                        depth=in.readUnsignedByte(); type=in.readUnsignedByte();
                        int channels=switch(type) {
                            case 0,3 -> 1;
                            case 2 -> 3;
                            case 4 -> 2;
                            case 6 -> 4;
                            default -> throw new IOException();
                        };
                        check(depth==8 || (depth==16 && type!=3) ||
                                (channels==1 && (depth==1 || depth==2 || depth==4)));
                        check(in.readUnsignedShort()==0);
                        int interlace=in.readUnsignedByte();
                        check(interlace<=1);
                        // Bound CPU work by expanded scanline bytes. No full bitmap allocation.
                        long row=1+((long)p.w*channels*depth+7)/8;
                        if(p.w>1000000 || p.h>1000000 || row*p.h>(1L<<30))
                            throw new MetadataCleaner.Unsupported("PIXEL_LIMIT");
                        rows.init(p.w,p.h,channels*depth,interlace==1);
                        break;
                    case "PLTE":
                        check(!data && !seen.contains("tRNS") && type!=0 && type!=4 &&
                                n>0 && n<=768 && n%3==0 && (type!=3 || n/3<=1<<depth));
                        palette=n/3;
                        break;
                    case "tRNS":
                        check(!data && ((type==0 && n==2) || (type==2 && n==6) ||
                                (type==3 && n>0 && n<=palette)));
                        break;
                    case "iCCP":
                        check(!data && palette==0 && !seen.contains("sRGB"));
                        profile(in,n,type);
                        break;
                    case "sRGB": check(!seen.contains("iCCP") && !data && palette==0 && n==1 && in.readUnsignedByte()<=3); break;
                    case "gAMA": check(!data && palette==0 && n==4 && in.readInt()>0); break;
                    case "cHRM": check(!data && palette==0 && n==32); break;
                    case "IDAT":
                        check(!past && (type!=3 || palette>0)); data=true; break;
                    case "IEND": check(data && n==0 && start+12==in.length()); rows.finish(); break;
                    case "acTL": case "fcTL": case "fdAT":
                        throw new MetadataCleaner.Unsupported("ANIMATION");
                    case "cICP": case "mDCV": case "cLLI":
                        throw new MetadataCleaner.Unsupported("COLOR");
                    default:
                        check(Character.isLowerCase(k.charAt(0)));
                        metadata(in,k,n,r);
                }
                in.seek(start+4);
                CRC32 crc=new CRC32();
                in.readFully(buf,0,4);
                crc.update(buf,0,4);
                for(int left=n;left>0;) {
                    poll(r);
                    int len=Math.min(left,buf.length);
                    in.readFully(buf,0,len);
                    crc.update(buf,0,len);
                    if(k.equals("IDAT")) rows.accept(buf,len);
                    left-=len;
                }
                check(in.readInt()==(int)crc.getValue());
                if(k.equals("IEND")) return p;
            }
        } finally { rows.z.end(); }
    }

    private static Plan webp(RandomAccessFile in, MetadataCleaner.Report r) throws IOException {
        check(tag(in).equals("RIFF") && Integer.reverseBytes(in.readInt())==in.length()-8 &&
                tag(in).equals("WEBP"));
        Plan p=new Plan();
        int flags=-1, count=0, canvasW=0, canvasH=0;
        boolean pixels=false, alpha=false, exif=false, xmp=false;
        while(in.getFilePointer()<in.length()) {
            long start=in.getFilePointer();
            String k=tag(in);
            int n=Integer.reverseBytes(in.readInt());
            long end=start+8+n+(n&1);
            check(++count<=Math.min(250000,Runtime.getRuntime().maxMemory()/1024) && n>=0 && end<=in.length());
            if(p.alphaChunk && !pixels) check(k.equals("VP8 "));
            switch(k) {
                case "VP8X":
                    check(count==1 && n==10);
                    flags=in.readUnsignedByte();
                    if((flags&2)!=0) throw new MetadataCleaner.Unsupported("ANIMATION");
                    check((flags&0xc1)==0 && le24(in)==0);
                    canvasW=1+le24(in); canvasH=1+le24(in);
                    size(canvasW,canvasH);
                    break;
                case "ANIM": case "ANMF": throw new MetadataCleaner.Unsupported("ANIMATION");
                case "ALPH":
                    check(!pixels && flags>=0 && n>1);
                    int hdr=in.readUnsignedByte();
                    check((hdr&0xc0)==0 && (hdr&3)<=1 && (hdr&0x30)<=16 &&
                            ((hdr&3)!=0 || n==1+canvasW*canvasH));
                    alpha=p.alphaChunk=true;
                    break;
                case "VP8 ":
                    check(!pixels && n>=10);
                    int frame=le24(in);
                    check((frame&17)==16 && (frame>>>5)<=n-10 && le24(in)==0x2a019d);
                    p.w=Short.reverseBytes(in.readShort())&65535;
                    p.h=Short.reverseBytes(in.readShort())&65535;
                    check(p.w<16384 && p.h<16384);
                    pixels=true;
                    break;
                case "VP8L":
                    check(!pixels && n>=5 && in.readUnsignedByte()==47);
                    int image=Integer.reverseBytes(in.readInt());
                    check((image>>>29)==0);
                    p.w=(image&16383)+1; p.h=((image>>>14)&16383)+1;
                    alpha=(image&(1<<28))!=0;
                    pixels=true;
                    break;
                case "ICCP": throw new MetadataCleaner.Unsupported("COLOR");
                case "EXIF": check(!exif && pixels); exif=true; metadata(in,k,n,r); break;
                case "XMP ": check(!xmp && pixels); xmp=true; metadata(in,k,n,r); break;
                default: metadata(in,"RIFF",n,r);
            }
            if(k.equals("VP8 ") || k.equals("VP8L") || k.equals("ALPH"))
                p.keep.add(new Range(start,(int)(end-start)));
            in.seek(end-(n&1));
            if((n&1)!=0) check(in.read()==0);
        }
        check(pixels);
        size(p.w,p.h);
        if(flags>=0) check(canvasW==p.w && canvasH==p.h &&
                flags==((xmp?4:0)|(exif?8:0)|(alpha?16:0)));
        else check(!xmp && !exif);
        if(alpha) r.retained.add("Alpha");
        return p;
    }

    private static Plan plan(RandomAccessFile file, MetadataCleaner.Report r) throws IOException {
        check(file.length()<=MetadataCleaner.LIMIT);
        return r.format.equals("PNG") ? png(file,r) : webp(file,r);
    }

    static void inspect(File src, MetadataCleaner.Report r) throws IOException {
        try(RandomAccessFile file=new RandomAccessFile(src,"r")) {
            Plan p=plan(file,r);
            r.width=p.w;
            r.height=p.h;
        }
    }

    static void clean(File src, File dst, MetadataCleaner.Report r) throws IOException {
        rewrite(src,dst,r);
        if(!"PNG".equals(r.format)) check(MessageDigest.isEqual(pixels(src,r),pixels(dst,r)));
    }

    static void rewrite(File src, File dst, MetadataCleaner.Report r) throws IOException {
        boolean png=r.format.equals("PNG");
        try(RandomAccessFile in=new RandomAccessFile(src,"r")) {
            MetadataCleaner.Report audit=new MetadataCleaner.Report();
            audit.format=r.format;
            audit.cancelled=r.cancelled;
            Plan p=plan(in,audit);
            check(p.w==r.width && p.h==r.height && audit.fields.equals(r.fields));
            // Bind the verified file to every retained source byte (including IDAT and color).
            MessageDigest expected;
            try { expected=MessageDigest.getInstance("SHA-256"); }
            catch(NoSuchAlgorithmException e) { throw new AssertionError(e); }
            try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(
                    new DigestOutputStream(new FileOutputStream(dst),expected)))) {
                if(!png) {
                    int length=p.alphaChunk?22:4;
                    for(Range range:p.keep) length+=range.length;
                    out.writeBytes("RIFF");
                    out.writeInt(Integer.reverseBytes(length));
                    out.writeBytes("WEBP");
                    // VP8L carries its own alpha. Only a separate ALPH chunk requires VP8X.
                    if(p.alphaChunk) {
                        out.writeBytes("VP8X");
                        out.writeInt(Integer.reverseBytes(10));
                        out.writeInt(0x10000000);
                        for(int value:new int[]{p.w-1,p.h-1}) {
                            out.writeByte(value); out.writeByte(value>>8); out.writeByte(value>>16);
                        }
                    }
                }
                byte[] b=new byte[32768];
                for(Range range:p.keep) {
                    in.seek(range.offset);
                    for(int left=range.length;left>0;) {
                        poll(r);
                        int n=Math.min(left,b.length);
                        in.readFully(b,0,n); out.write(b,0,n); left-=n;
                    }
                }
            }
            if(r.issue!=null) r.issue.phase="VERIFY";
            check(MessageDigest.isEqual(expected.digest(),MetadataCleaner.digest(dst)));
        }
        verify(dst,r);
    }

    // Independent sequential reader of the much smaller allowed output grammar.
    static void verify(File dst, MetadataCleaner.Report r) throws IOException {
        byte[] b=new byte[16384];
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(dst)))) {
            if(r.format.equals("PNG")) {
                check(in.readLong()==PNG);
                boolean header=false, pixels=false;
                Set<String> seen=new HashSet<>();
                while(true) {
                    int n=in.readInt();
                    String k=tag(in);
                    check(n>=0 && n<=MetadataCleaner.LIMIT && PNG_CORE.contains(k));
                    check(k.equals("IDAT") || seen.add(k));
                    if(!header) { check(k.equals("IHDR") && n==13); header=true; }
                    if(k.equals("IDAT")) pixels=true;
                    else if(pixels) check(k.equals("IEND") && n==0);
                    CRC32 crc=new CRC32();
                    crc.update(k.getBytes(StandardCharsets.ISO_8859_1));
                    for(int left=n;left>0;) {
                        poll(r);
                        int len=Math.min(left,b.length);
                        in.readFully(b,0,len);
                        crc.update(b,0,len); left-=len;
                    }
                    check(in.readInt()==(int)crc.getValue());
                    if(k.equals("IEND")) { check(pixels); break; }
                }
            } else {
                check(tag(in).equals("RIFF") && Integer.reverseBytes(in.readInt())==dst.length()-8 &&
                        tag(in).equals("WEBP"));
                String k=tag(in);
                if(k.equals("VP8X")) {
                    check(Integer.reverseBytes(in.readInt())==10 && in.readInt()==0x10000000 &&
                            le24(in)+1==r.width && le24(in)+1==r.height && tag(in).equals("ALPH"));
                    consume(in,b);
                    check(tag(in).equals("VP8 "));
                } else check(k.equals("VP8 ") || k.equals("VP8L"));
                consume(in,b);
            }
            check(in.read()==-1);
        }
    }
    private static void consume(DataInputStream in,byte[] b) throws IOException {
        int n=Integer.reverseBytes(in.readInt());
        check(n>0 && n<=MetadataCleaner.LIMIT);
        for(int left=n;left>0;) {
            int len=Math.min(b.length,left);
            in.readFully(b,0,len); left-=len;
        }
        if((n&1)!=0) check(in.read()==0);
    }

    // Decode sequentially: at most one software bitmap lives at any time.
    private static byte[] pixels(File file, MetadataCleaner.Report r) throws IOException {
        MessageDigest digest;
        try { digest=MessageDigest.getInstance("SHA-256"); }
        catch(NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
        String mime=r.format.equals("PNG")?"image/png":"image/webp";
        Bitmap bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(file),(decoder,info,s)->{
            if(info.isAnimated() || !mime.equals(info.getMimeType()) ||
                    info.getSize().getWidth()!=r.width || info.getSize().getHeight()!=r.height)
                throw new IllegalArgumentException();
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setOnPartialImageListener(e->false);
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
        });
        try {
            check(bitmap.getWidth()==r.width && bitmap.getHeight()==r.height);
            int[] row=new int[r.width];
            byte[] bytes=new byte[r.width*4];
            for(int y=0;y<r.height;y++) {
                check(true);
                bitmap.getPixels(row,0,row.length,0,y,row.length,1);
                int index=0;
                for(int c:row) {
                    bytes[index++]=(byte)(c>>>24); bytes[index++]=(byte)(c>>>16);
                    bytes[index++]=(byte)(c>>>8); bytes[index++]=(byte)c;
                }
                digest.update(bytes);
            }
            return digest.digest();
        } finally { bitmap.recycle(); }
    }
}
