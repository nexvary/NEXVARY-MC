package com.nexvary.mc;

import android.graphics.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** PNG, APNG and WebP. Never re-encode the image bitstream. */
final class Raster {
    private static void poll(MetadataCleaner.Report r) throws InterruptedIOException {
        if(r.cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())
            throw new InterruptedIOException();
    }

    private static final long PNG = 0x89504e470d0a1a0aL;
    private static final Set<String> PNG_CORE = new HashSet<>(Arrays.asList(
            "IHDR","PLTE","tRNS","cHRM","gAMA","sRGB","iCCP","cICP","IDAT","IEND"));

    private static void check(boolean ok) throws IOException {
        if (!ok) throw new IOException();
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    private static void size(int w, int h) throws IOException {
        check(w > 0 && h > 0);
        if(w>65535 || h>65535) throw new MetadataCleaner.Unsupported("LIMIT",65535,"edge");
        if((long)w*h>Runtime.getRuntime().maxMemory()/10)
            throw new MetadataCleaner.Unsupported("LIMIT",Runtime.getRuntime().maxMemory()/10,"px");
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
        int animationFlags;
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
            } catch(DataFormatException bad) { throw new MetadataCleaner.CorruptImage(); }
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
    private static void color(boolean allowed) throws IOException {
        if(!allowed) throw new MetadataCleaner.Unsupported("COLOR");
    }

    // A profile label, description, copyright or unused padding can identify its owner.
    // Only single-language stock labels are retained. Never guess a replacement color space.
    private static void stockLabel(java.nio.ByteBuffer b,int offset,int size,String name) throws IOException {
        color(size>=28 && size<=256 && b.getInt(offset)==0x6d6c7563 &&
                b.getInt(offset+8)==1 && b.getInt(offset+12)==12 &&
                b.getInt(offset+16)==0x656e5553 && b.getInt(offset+20)==size-28 &&
                b.getInt(offset+24)==28 && size%2==0);
        String value=new String(b.array(),offset+28,size-28,StandardCharsets.UTF_16BE);
        if(name.equals("desc"))
            color(Arrays.asList("sRGB","sRGB built-in","Display P3","sRGB IEC61966-2.1").contains(value));
        else color(value.equals("No copyright, use freely") || value.equals("Copyright Google")
                || value.matches("Google Inc[.] 20[0-9]{2}"));
    }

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
        color(Arrays.asList("ICC Profile","icc","ICC","sRGB","Display P3","sRGB IEC61966-2.1")
                .contains(new String(compressed,0,i,StandardCharsets.US_ASCII)));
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
            for(int pos:new int[]{4,80}) color(b.getInt(pos)==0 || b.getInt(pos)==0x6c636d73);
            color(b.getInt(40)==0 || b.getInt(40)==0x4150504c);
            for(int pos=44;pos<64;pos++) color(raw[pos]==0);
            for(int pos=84;pos<128;pos++) color(raw[pos]==0);
            color(b.getInt(64)>=0 && b.getInt(64)<=3);
            int count=b.getInt(128);
            check(count>=7 && count<=32 && 132+12*count<=length);
            Set<String> required=new HashSet<>(Arrays.asList("rXYZ","gXYZ","bXYZ","wtpt","rTRC","gTRC","bTRC"));
            Set<String> seen=new HashSet<>();
            BitSet used=new BitSet(length);
            Map<Integer,Integer> spans=new HashMap<>();
            for(int j=132;j<132+12*count;j+=12){
                String name=new String(raw,j,4,StandardCharsets.US_ASCII);
                check(seen.add(name));
                if(!required.remove(name) && !Arrays.asList("desc","cprt","chad","bkpt","chrm").contains(name))
                    throw new MetadataCleaner.Unsupported("COLOR");
                int offset=b.getInt(j+4),size=b.getInt(j+8);
                check(offset>=132+12*count && offset%4==0 && size>=8 && offset<=length-size);
                String kind=new String(raw,offset,4,StandardCharsets.US_ASCII);
                color(b.getInt(offset+4)==0);
                int next=used.nextSetBit(offset);
                color(next<0 || next>=offset+size || Objects.equals(spans.get(offset),size));
                used.set(offset,offset+size);
                spans.put(offset,size);
                if(name.endsWith("XYZ") || name.endsWith("pt")) color(kind.equals("XYZ ") && size==20);
                else if(name.endsWith("TRC")){
                    color(size>=12);
                    if(kind.equals("curv")) color(b.getInt(offset+8)>=0 && size==12+2L*b.getInt(offset+8));
                    else{
                        int f=b.getShort(offset+8);
                        color(kind.equals("para") && f>=0 && f<=4 && b.getShort(offset+10)==0 &&
                                size==12+4*new int[]{1,3,4,5,7}[f]);
                    }
                }else if(name.equals("chad")) color(kind.equals("sf32") && size==44);
                else if(name.equals("chrm")) color(kind.equals("chrm") && size==36 && b.getShort(offset+8)==3);
                else stockLabel(b,offset,size,name);
            }
            for(int pos=132+12*count;pos<length;pos++) color(used.get(pos) || raw[pos]==0);
            check(required.isEmpty());
        }catch(DataFormatException e){throw new MetadataCleaner.CorruptImage();}
        finally{z.end();}
    }

    private static Plan png(RandomAccessFile in, MetadataCleaner.Report r) throws IOException {
        check(in.readLong()==PNG);
        Plan p=new Plan();
        p.keep.add(new Range(0,8));
        int count=0, type=-1, depth=0, palette=0, bits=0;
        int declared=0, frames=0, sequence=0;
        boolean interlaced=false, subframe=false;
        long expanded=0;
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
                if(seen.contains("cICP") && (seen.contains("sRGB") || seen.contains("iCCP")
                        || seen.contains("cHRM") || seen.contains("gAMA") || declared!=0 || k.equals("acTL")))
                    throw new MetadataCleaner.Unsupported("COLOR");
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
                        if(p.w>1000000 || p.h>1000000)
                            throw new MetadataCleaner.Unsupported("PIXEL_LIMIT",1000000,"edge");
                        if(row*p.h>(1L<<30)) throw new MetadataCleaner.Unsupported("PIXEL_LIMIT",1L<<30,"expanded");
                        bits=channels*depth;
                        interlaced=interlace==1;
                        expanded=row*p.h;
                        rows.init(p.w,p.h,bits,interlaced);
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
                    case "acTL":
                        if(data || declared!=0 || n!=8) throw new MetadataCleaner.Unsupported("ANIMATION");
                        declared=in.readInt();
                        check(declared>0);
                        if(declared>10000) throw new MetadataCleaner.Unsupported("FRAME_LIMIT",10000,"frames");
                        p.keep.add(new Range(start,12+n));
                        break;
                    case "fcTL":
                        check(declared>0 && n==26 && frames<declared && in.readInt()==sequence++);
                        int w=in.readInt(), h=in.readInt(), x=in.readInt(), y=in.readInt();
                        check(w>0 && h>0 && x>=0 && y>=0 && x<=p.w-w && y<=p.h-h);
                        in.readInt(); // Both delay fields are retained, including zero denominators.
                        check(in.readUnsignedByte()<=2 && in.readUnsignedByte()<=1);
                        if(!data) {
                            check(frames==0 && w==p.w && h==p.h);
                        } else {
                            rows.finish();
                            rows.z.reset();
                            rows.init(w,h,bits,interlaced);
                            subframe=true;
                            expanded+=(1+((long)w*bits+7)/8)*h;
                            if(expanded>(1L<<30)) throw new MetadataCleaner.Unsupported("PIXEL_LIMIT",1L<<30,"expanded");
                        }
                        frames++;
                        p.keep.add(new Range(start,12+n));
                        break;
                    case "fdAT":
                        check(subframe && n>4 && in.readInt()==sequence++);
                        p.keep.add(new Range(start,12+n));
                        break;
                    case "IEND":
                        check(data && n==0 && start+12==in.length() && frames==declared);
                        rows.finish();
                        r.frames=frames;
                        break;
                    case "cICP":
                        // Static 16-bit RGB(A), BT.2020, PQ or HLG, identity matrix, full range.
                        // Keep the complete declaration and pixel stream without tone mapping.
                        if(data || palette!=0 || depth!=16 || (type!=2 && type!=6) || n!=4)
                            throw new MetadataCleaner.Unsupported("COLOR");
                        int cicp=in.readInt();
                        if(cicp!=0x09100001 && cicp!=0x09120001)
                            throw new MetadataCleaner.Unsupported("COLOR");
                        break;
                    case "mDCV": case "cLLI":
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
                    if(k.equals("fdAT")) {
                        int offset=left==n?4:0;
                        if(offset!=0) System.arraycopy(buf,offset,buf,0,len-offset);
                        rows.accept(buf,len-offset);
                    }
                    left-=len;
                }
                if(in.readInt()!=(int)crc.getValue()) throw new MetadataCleaner.CorruptImage();
                if(k.equals("IEND")) return p;
            }
        } finally { rows.z.end(); }
    }

    private static void canvas(DataOutputStream out,int flags,int width,int height) throws IOException {
        out.writeBytes("VP8X");
        out.writeInt(Integer.reverseBytes(10));
        out.writeInt(flags<<24);
        for(int v:new int[]{width-1,height-1}) {
            out.writeByte(v); out.writeByte(v>>8); out.writeByte(v>>16);
        }
    }

    // An ANMF may contain one ALPH+VP8 pair or a single VP8 or VP8L frame.
    // Reject unknown child chunks instead of retaining uninspected metadata.
    private static boolean frame(RandomAccessFile in,long end,int w,int h) throws IOException {
        boolean alpha=false;
        String kind=tag(in);
        int length=Integer.reverseBytes(in.readInt());
        if(kind.equals("ALPH")) {
            check(length>1 && in.getFilePointer()+length+(length&1)<end);
            int flags=in.readUnsignedByte();
            check((flags&0xc0)==0 && (flags&3)<=1 && (flags&0x30)<=16 &&
                    ((flags&3)!=0 || length==1+(long)w*h));
            in.seek(in.getFilePointer()+length-1);
            if((length&1)!=0) check(in.read()==0);
            alpha=true;
            kind=tag(in);
            length=Integer.reverseBytes(in.readInt());
        }
        check(length>=5 && in.getFilePointer()+length+(length&1)==end);
        if(kind.equals("VP8L")) {
            check(!alpha && in.readUnsignedByte()==47);
            int image=Integer.reverseBytes(in.readInt());
            check((image>>>29)==0 && w==1+(image&16383) && h==1+((image>>>14)&16383));
            alpha=(image&(1<<28))!=0;
        } else {
            check(kind.equals("VP8 ") && length>=10);
            int code=le24(in);
            check((code&17)==16 && (code>>>5)<=length-10 && le24(in)==0x2a019d);
            check((Short.reverseBytes(in.readShort())&65535)==w &&
                    (Short.reverseBytes(in.readShort())&65535)==h);
        }
        if((length&1)!=0) { in.seek(end-1); check(in.read()==0); }
        return alpha;
    }

    // The platform animated drawable may decode only the first frame. Independently
    // decode each frame as a bounded, temporary static WebP in memory.
    private static void decodeFrames(File src,MetadataCleaner.Report r) throws IOException {
        try(RandomAccessFile in=new RandomAccessFile(src,"r")) {
            in.seek(12);
            int count=0;
            while(in.getFilePointer()<in.length()) {
                poll(r);
                String kind=tag(in);
                int n=Integer.reverseBytes(in.readInt());
                long end=in.getFilePointer()+n+(n&1);
                check(n>=0 && end<=in.length());
                if(kind.equals("ANMF")) {
                    check(n>24 && n<=Runtime.getRuntime().maxMemory()/12);
                    in.skipBytes(6);
                    int w=le24(in)+1,h=le24(in)+1;
                    size(w,h);
                    in.skipBytes(4);
                    long start=in.getFilePointer();
                    boolean alpha=tag(in).equals("ALPH");
                    in.seek(start);
                    int payload=n-16;
                    byte[] header;
                    try(ByteArrayOutputStream buf=new ByteArrayOutputStream();
                        DataOutputStream out=new DataOutputStream(buf)) {
                        out.writeBytes("RIFF");
                        out.writeInt(Integer.reverseBytes((alpha?22:4)+payload));
                        out.writeBytes("WEBP");
                        if(alpha) canvas(out,16,w,h);
                        header=buf.toByteArray();
                    }
                    byte[] data=Arrays.copyOf(header,header.length+payload);
                    in.readFully(data,header.length,payload);
                    Bitmap image=ImageDecoder.decodeBitmap(ImageDecoder.createSource(
                            java.nio.ByteBuffer.wrap(data)),(decoder,info,source)->{
                        if(info.isAnimated() || info.getSize().getWidth()!=w || info.getSize().getHeight()!=h)
                            throw new IllegalArgumentException();
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        decoder.setOnPartialImageListener(e->false);
                    });
                    try { check(image.getWidth()==w && image.getHeight()==h); }
                    finally { image.recycle(); }
                    count++;
                }
                in.seek(end);
            }
            check(count==r.frames);
        }
    }

    private static Plan webp(RandomAccessFile in, MetadataCleaner.Report r) throws IOException {
        check(tag(in).equals("RIFF") && Integer.reverseBytes(in.readInt())==in.length()-8 &&
                tag(in).equals("WEBP"));
        Plan p=new Plan();
        int flags=-1, count=0, canvasW=0, canvasH=0;
        boolean pixels=false, alpha=false, exif=false, xmp=false, animated=false, control=false;
        long expanded=0;
        int frames=0;
        while(in.getFilePointer()<in.length()) {
            long start=in.getFilePointer();
            String k=tag(in);
            int n=Integer.reverseBytes(in.readInt());
            long end=start+8+n+(n&1);
            check(++count<=Math.min(250000,Runtime.getRuntime().maxMemory()/1024) && n>=0 && end<=in.length());
            if(animated && !control && !k.equals("ANIM") && !k.equals("ICCP"))
                throw new MetadataCleaner.Unsupported("ANIMATION");
            if(p.alphaChunk && !pixels) check(k.equals("VP8 "));
            switch(k) {
                case "VP8X":
                    check(count==1 && n==10);
                    flags=in.readUnsignedByte();
                    animated=(flags&2)!=0;
                    check((flags&0xc1)==0 && le24(in)==0);
                    canvasW=1+le24(in); canvasH=1+le24(in);
                    r.width=canvasW; r.height=canvasH;
                    size(canvasW,canvasH);
                    break;
                case "ANIM":
                    check(animated && !control && n==6);
                    control=true;
                    p.w=canvasW; p.h=canvasH;
                    p.animationFlags=flags&18;
                    p.keep.add(new Range(start,14));
                    break;
                case "ANMF":
                    check(control && !xmp && !exif && n>=30 && (n&1)==0);
                    int x=2*le24(in), y=2*le24(in), w=1+le24(in), h=1+le24(in);
                    check(x<=canvasW-w && y<=canvasH-h);
                    le24(in);
                    check(in.readUnsignedByte()<=3);
                    expanded+=(long)w*h;
                    if(++frames>10000) throw new MetadataCleaner.Unsupported("FRAME_LIMIT",10000,"frames");
                    if(expanded>(1L<<28)) throw new MetadataCleaner.Unsupported("PIXEL_LIMIT",1L<<28,"total");
                    alpha|=frame(in,end,w,h);
                    pixels=true;
                    p.keep.add(new Range(start,8+n));
                    break;
                case "ALPH":
                    check(!animated && !pixels && flags>=0 && n>1);
                    int hdr=in.readUnsignedByte();
                    check((hdr&0xc0)==0 && (hdr&3)<=1 && (hdr&0x30)<=16 &&
                            ((hdr&3)!=0 || n==1+canvasW*canvasH));
                    alpha=p.alphaChunk=true;
                    break;
                case "VP8 ":
                    check(!animated && !pixels && n>=10);
                    int frame=le24(in);
                    check((frame&17)==16 && (frame>>>5)<=n-10 && le24(in)==0x2a019d);
                    p.w=Short.reverseBytes(in.readShort())&65535;
                    p.h=Short.reverseBytes(in.readShort())&65535;
                    check(p.w<16384 && p.h<16384);
                    pixels=true;
                    break;
                case "VP8L":
                    check(!animated && !pixels && n>=5 && in.readUnsignedByte()==47);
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
        check(pixels && animated==(frames>0));
        r.frames=frames;
        r.width=p.w; r.height=p.h;
        size(p.w,p.h);
        if(flags>=0) check(canvasW==p.w && canvasH==p.h &&
                flags==((animated?2:0)|(xmp?4:0)|(exif?8:0)|(alpha?16:0)));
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
        if("WEBP".equals(r.format)) {
            if(r.frames>0) decodeFrames(dst,r);
            else check(MessageDigest.isEqual(pixels(src,r),pixels(dst,r)));
        }
    }

    static void rewrite(File src, File dst, MetadataCleaner.Report r) throws IOException {
        boolean png=r.format.equals("PNG");
        try(RandomAccessFile in=new RandomAccessFile(src,"r")) {
            MetadataCleaner.Report audit=new MetadataCleaner.Report();
            audit.format=r.format;
            audit.cancelled=r.cancelled;
            Plan p=plan(in,audit);
            check(p.w==r.width && p.h==r.height && r.frames==audit.frames && audit.fields.equals(r.fields));
            // Bind the verified file to every retained source byte (including IDAT and color).
            MessageDigest expected;
            try { expected=MessageDigest.getInstance("SHA-256"); }
            catch(NoSuchAlgorithmException e) { throw new AssertionError(e); }
            try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(
                    new DigestOutputStream(new FileOutputStream(dst),expected)))) {
                if(!png) {
                    int length=(p.alphaChunk || p.animationFlags!=0)?22:4;
                    for(Range range:p.keep) length+=range.length;
                    out.writeBytes("RIFF");
                    out.writeInt(Integer.reverseBytes(length));
                    out.writeBytes("WEBP");
                    // VP8L carries its own alpha. Only a separate ALPH chunk requires VP8X.
                    if(p.animationFlags!=0) canvas(out,p.animationFlags,p.w,p.h);
                    else if(p.alphaChunk) canvas(out,16,p.w,p.h);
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
        if(r.frames>0) {
            MetadataCleaner.Report result=new MetadataCleaner.Report();
            result.format=r.format;
            result.cancelled=r.cancelled;
            inspect(dst,result);
            check(result.fields.isEmpty() && result.frames==r.frames && result.width==r.width && result.height==r.height);
        }
    }

    // Independent sequential reader of the much smaller allowed output grammar.
    static void verify(File dst, MetadataCleaner.Report r) throws IOException {
        byte[] b=new byte[16384];
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(dst)))) {
            if(r.format.equals("PNG")) {
                check(in.readLong()==PNG);
                boolean header=false, pixels=false, animation=false;
                int frameCount=0;
                Set<String> seen=new HashSet<>();
                while(true) {
                    int n=in.readInt();
                    String k=tag(in);
                    boolean frame=k.equals("fcTL") || k.equals("fdAT");
                    check(n>=0 && n<=MetadataCleaner.LIMIT &&
                            (PNG_CORE.contains(k) || frame || k.equals("acTL")));
                    check(frame || k.equals("IDAT") || seen.add(k));
                    if(k.equals("acTL")) { check(!pixels && n==8); animation=true; }
                    if(frame) {
                        check(animation);
                        if(k.equals("fcTL")) { check(n==26); frameCount++; }
                        else check(pixels && frameCount>0 && n>4);
                    }
                    if(!header) { check(k.equals("IHDR") && n==13); header=true; }
                    if(k.equals("IDAT")) pixels=true;
                    else if(pixels && !frame) check(k.equals("IEND") && n==0);
                    CRC32 crc=new CRC32();
                    crc.update(k.getBytes(StandardCharsets.ISO_8859_1));
                    for(int left=n;left>0;) {
                        poll(r);
                        int len=Math.min(left,b.length);
                        in.readFully(b,0,len);
                        crc.update(b,0,len); left-=len;
                    }
                    if(in.readInt()!=(int)crc.getValue()) throw new MetadataCleaner.CorruptImage();
                    if(k.equals("IEND")) {
                        check(pixels && frameCount==r.frames && animation==(frameCount>0));
                        break;
                    }
                }
            } else {
                check(tag(in).equals("RIFF") && Integer.reverseBytes(in.readInt())==dst.length()-8 &&
                        tag(in).equals("WEBP"));
                String k=tag(in);
                if(r.frames>0) {
                    check(k.equals("VP8X") && Integer.reverseBytes(in.readInt())==10);
                    int flags=in.readInt();
                    check((flags==0x02000000 || flags==0x12000000) &&
                            le24(in)+1==r.width && le24(in)+1==r.height);
                    check(tag(in).equals("ANIM") && Integer.reverseBytes(in.readInt())==6);
                    in.readFully(b,0,6);
                    for(int i=0;i<r.frames;i++) {
                        poll(r);
                        check(tag(in).equals("ANMF"));
                        consume(in,b);
                    }
                    check(in.read()==-1);
                    return;
                }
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
