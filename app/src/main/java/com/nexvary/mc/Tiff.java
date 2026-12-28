package com.nexvary.mc;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.*;
import java.util.*;

/** Single-IFD, chunky 8-bit RGB or grayscale. Never decodes a full raster. */
final class Tiff {
    private final RandomAccessFile file;
    private final MetadataCleaner.Report report;
    private final TreeMap<Long,Long> ranges=new TreeMap<>();
    private final Map<Integer,byte[]> values=new HashMap<>();
    private final Map<Integer,Integer> types=new HashMap<>();
    private ByteOrder order;
    private int[] offsets,lengths;
    private int width,height,channels,photo,orientation,unit;
    private byte[] xRes,yRes;

    private static void valid(boolean ok) throws IOException {
        if(!ok) throw new IOException("Invalid TIFF");
    }
    private static void supported(boolean ok) throws IOException {
        if(!ok) throw new MetadataCleaner.Unsupported("TIFF");
    }
    private void poll() throws InterruptedIOException {
        if(report.cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())
            throw new InterruptedIOException();
    }
    private void reserve(long start,long length) throws IOException {
        long end=start+length;
        if(start<0 || length<=0 || end>file.length()) throw new MetadataCleaner.CorruptImage();
        Map.Entry<Long,Long> prev=ranges.floorEntry(start);
        Map.Entry<Long,Long> next=ranges.ceilingEntry(start);
        valid((prev==null || prev.getValue()<=start) && (next==null || next.getKey()>=end));
        ranges.put(start,end);
    }
    private ByteBuffer read(long offset,int size) throws IOException {
        byte[] data=new byte[size];
        file.seek(offset);
        file.readFully(data);
        return ByteBuffer.wrap(data).order(order);
    }
    private int[] numbers(int tag,int count) throws IOException {
        Integer type=types.get(tag);
        valid(type!=null && (type==3 || type==4));
        ByteBuffer b=ByteBuffer.wrap(values.get(tag)).order(order);
        valid(count>0 && b.remaining()==count*(type==3?2:4));
        int[] encoded=new int[count];
        for(int i=0;i<count;i++){
            encoded[i]=type==3?b.getShort()&65535:b.getInt();
            valid(encoded[i]>=0);
        }
        return encoded;
    }
    private int scalar(int tag,int fallback) throws IOException {
        return values.containsKey(tag)?numbers(tag,1)[0]:fallback;
    }
    private byte[] rational(int tag) throws IOException {
        byte[] v=values.get(tag);
        valid(v.length==8 && types.get(tag)==5);
        ByteBuffer b=ByteBuffer.wrap(v).order(order);
        valid(b.getInt()>0 && b.getInt()>0);
        return v;
    }
    private void entry(ByteBuffer dir,int tag) throws IOException {
        int type=dir.getShort()&65535;
        int count=dir.getInt();
        int bytes=switch(type){
            case 1,2,7 -> 1;
            case 3 -> 2;
            case 4 -> 4;
            case 5 -> 8;
            default -> throw new MetadataCleaner.Unsupported("TIFF");
        };
        valid(count>0);
        long n=(long)count*bytes;
        String field=switch(tag){
            case 256,257,258,259,262,273,274,277,278,279,282,283,284,296 -> null;
            case 269 -> "DocumentName";
            case 270 -> "ImageDescription";
            case 271 -> "Make";
            case 272 -> "Model";
            case 285 -> "PageName";
            case 305 -> "Software";
            case 306 -> "DateTime";
            case 315 -> "Author";
            case 316 -> "HostComputer";
            case 700 -> "XMP";
            case 33432 -> "Copyright";
            case 34675 -> throw new MetadataCleaner.Unsupported("COLOR");
            default -> throw new MetadataCleaner.Unsupported("TIFF");
        };
        int inline=dir.position();
        int pointer=dir.getInt();
        if(n>4){
            valid(pointer>=8 && (pointer&1)==0);
            reserve(pointer,n);
        }
        if(field!=null){
            valid(tag==700?(type==1 || type==7):type==2);
            report.fields.add(field);
            return;
        }
        supported(count<=(tag==273 || tag==279?16384:3));
        byte[] v=n<=4?Arrays.copyOfRange(dir.array(),inline,inline+(int)n):read(pointer,(int)n).array();
        values.put(tag,v);
        types.put(tag,type);
    }

    private Tiff(RandomAccessFile file,MetadataCleaner.Report report) throws IOException {
        this.file=file;
        this.report=report;
        reserve(0,8);
        int mark=file.readUnsignedShort();
        valid(mark==0x4949 || mark==0x4d4d);
        order=mark==0x4949?ByteOrder.LITTLE_ENDIAN:ByteOrder.BIG_ENDIAN;
        ByteBuffer header=read(2,6);
        valid(header.getShort()==42);
        int at=header.getInt();
        valid(at>=8 && (at&1)==0);
        int count=read(at,2).getShort()&65535;
        supported(count>0 && count<=64);
        reserve(at,6+12*count);
        ByteBuffer dir=read(at+2L,12*count+4);
        int last=0;
        for(int i=0;i<count;i++){
            int tag=dir.getShort()&65535;
            valid(tag>last);
            last=tag;
            entry(dir,tag);
        }
        supported(dir.getInt()==0 && scalar(259,1)==1 && scalar(284,1)==1);
        width=scalar(256,0); height=scalar(257,0);
        photo=scalar(262,-1); channels=scalar(277,1);
        orientation=scalar(274,1);
        valid(width>0 && height>0 && orientation>=1 && orientation<=8);
        supported((channels==1 && (photo==0 || photo==1)) || (channels==3 && photo==2));
        for(int bits:numbers(258,channels)) supported(bits==8);
        long rowBytes=(long)width*channels;
        valid(rowBytes<=file.length() && rowBytes*height<=file.length());
        int rows=scalar(278,height);
        valid(rows>0);
        int strips=(height-1)/rows+1;
        supported(strips<=16384);
        offsets=numbers(273,strips);
        lengths=numbers(279,strips);
        for(int i=0;i<strips;i++){
            poll();
            if(lengths[i]!=rowBytes*Math.min(rows,height-i*rows)) throw new MetadataCleaner.CorruptImage();
            reserve(offsets[i],lengths[i]);
        }
        valid(values.containsKey(282)==values.containsKey(283));
        if(values.containsKey(282)){
            xRes=rational(282); yRes=rational(283);
            unit=scalar(296,2);
            valid(unit>=1 && unit<=3);
        }else supported(!values.containsKey(296));
        report.width=orientation>=5?height:width;
        report.height=orientation>=5?width:height;
        report.orientation=orientation;
        report.retained.add("TIFF Orientation");
        if(xRes!=null) report.retained.add("TIFF DPI");
    }

    private void tag(ByteBuffer b,int id,int type,int n,int v){
        b.putShort((short)id).putShort((short)type).putInt(n);
        if(type==3 && n==1) b.putShort((short)v).putShort((short)0);
        else b.putInt(v);
    }

    // Rebuild one contiguous strip. Never copy gaps, padding or unreferenced values.
    private byte[] header(){
        int entries=xRes==null?11:14;
        int cursor=8+6+12*entries;
        int extra=channels==3?6:0;
        int data=cursor+extra+(xRes==null?0:16);
        ByteBuffer b=ByteBuffer.allocate(data).order(order);
        b.putShort((short)(order==ByteOrder.LITTLE_ENDIAN?0x4949:0x4d4d));
        b.putShort((short)42).putInt(8).putShort((short)entries);
        tag(b,256,4,1,width);
        tag(b,257,4,1,height);
        tag(b,258,3,channels,channels==3?cursor:8);
        tag(b,259,3,1,1);
        tag(b,262,3,1,photo);
        tag(b,273,4,1,data);
        tag(b,274,3,1,orientation);
        tag(b,277,3,1,channels);
        tag(b,278,4,1,height);
        tag(b,279,4,1,width*height*channels);
        if(xRes!=null){
            tag(b,282,5,1,cursor+extra);
            tag(b,283,5,1,cursor+extra+8);
        }
        tag(b,284,3,1,1);
        if(xRes!=null) tag(b,296,3,1,unit);
        b.putInt(0);
        if(channels==3) b.putShort((short)8).putShort((short)8).putShort((short)8);
        if(xRes!=null) b.put(xRes).put(yRes);
        return b.array();
    }
    private void write(OutputStream stream) throws IOException {
        stream.write(header());
        byte[] buffer=new byte[32768];
        for(int i=0;i<offsets.length;i++){
            file.seek(offsets[i]);
            for(int left=lengths[i];left>0;){
                poll();
                int n=Math.min(left,buffer.length);
                file.readFully(buffer,0,n);
                stream.write(buffer,0,n);
                left-=n;
            }
        }
    }
    static void inspect(File src,MetadataCleaner.Report r) throws IOException {
        try(RandomAccessFile f=new RandomAccessFile(src,"r")){new Tiff(f,r);}
    }
    static void clean(File src,File dst,MetadataCleaner.Report r) throws IOException {
        MessageDigest digest;
        try{digest=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new IOException(e);}
        try(RandomAccessFile f=new RandomAccessFile(src,"r");
            OutputStream out=new DigestOutputStream(new BufferedOutputStream(new FileOutputStream(dst)),digest)){
            new Tiff(f,r).write(out);
        }
        if(r.issue!=null) r.issue.phase="VERIFY";
        MetadataCleaner.Report check=new MetadataCleaner.Report();
        check.cancelled=r.cancelled;
        inspect(dst,check);
        valid(check.fields.isEmpty() && check.orientation==r.orientation &&
                check.width==r.width && check.height==r.height &&
                MessageDigest.isEqual(digest.digest(),MetadataCleaner.digest(dst)));
    }
}
