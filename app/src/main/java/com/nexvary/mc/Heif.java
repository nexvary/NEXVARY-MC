package com.nexvary.mc;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import com.drew.lang.ByteArrayReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.BufferUnderflowException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;

/**
 * Strict HEVC and AV1 still-image subsets of ISO BMFF. No encoder required:
 * rebuild the container around a single IDR picture, or explicitly export PNG.
 * Never transfer an original metadata item, item name, handler name or padding.
 */
final class Heif {
    private int primary, offset, length, width, height, quarterTurns;
    private byte[] properties;
    private boolean nativeCopy = true;
    private boolean avif;

    private static void require(boolean ok) throws IOException {
        if (!ok) throw new MetadataCleaner.Unsupported("HEIF");
    }

    private static String type(ByteBuffer b) {
        byte[] bytes=new byte[4];
        b.get(bytes);
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    private static int u16(ByteBuffer b) {
        return b.getShort() & 65535;
    }

    private static ByteBuffer part(ByteBuffer b,int n) throws IOException {
        require(n>=0 && n<=b.remaining());
        ByteBuffer v=b.slice();
        v.limit(n);
        b.position(b.position()+n);
        return v;
    }

    // No nested unknown boxes and no duplicate controls.
    private static Map<String,ByteBuffer> boxes(ByteBuffer b,String... allowed) throws IOException {
        Map<String,ByteBuffer> result=new LinkedHashMap<>();
        while (b.hasRemaining()) {
            int size=b.getInt();
            String key=type(b);
            require(size>=8 && Arrays.asList(allowed).contains(key));
            require(result.put(key,part(b,size-8))==null);
        }
        return result;
    }

    private static ByteBuffer get(Map<String,ByteBuffer> boxes,String key) throws IOException {
        ByteBuffer b=boxes.get(key);
        require(b!=null);
        return b;
    }

    private static byte[] body(RandomAccessFile f,String name,int max) throws IOException {
        int size=f.readInt();
        require(size>=8 && size<=max && f.readInt()==ByteBuffer.wrap(ascii(name)).getInt());
        byte[] bytes=new byte[size-8];
        f.readFully(bytes);
        return bytes;
    }

    static Heif parse(File src,MetadataCleaner.Report report) throws IOException {
        Heif h=new Heif();
        try (RandomAccessFile f=new RandomAccessFile(src,"r")) {
            require(f.length()<=MetadataCleaner.LIMIT);
            ByteBuffer brands=ByteBuffer.wrap(body(f,"ftyp",256));
            String major=type(brands);
            h.avif="avif".equals(major);
            require(h.avif || "heic".equals(major) || "mif1".equals(major));
            brands.getInt();
            boolean still=false;
            while (brands.hasRemaining()) {
                String brand=type(brands);
                require((h.avif?Arrays.asList("avif","mif1","miaf","MA1B"):
                        Arrays.asList("mif1","heic","miaf","MiHB","MiHA")).contains(brand));
                still |= (h.avif?"avif":"heic").equals(brand);
            }
            require(still);
            ByteBuffer meta=ByteBuffer.wrap(body(f,"meta",128*1024));
            require(meta.getInt()==0);
            Map<String,ByteBuffer> boxes=boxes(meta,"hdlr","iloc","iinf","pitm","iprp","iref");
            ByteBuffer handler=get(boxes,"hdlr");
            require(handler.getLong()==0 && "pict".equals(type(handler)) && handler.remaining()>=12);
            ByteBuffer pitm=get(boxes,"pitm");
            require(pitm.getInt()==0 && pitm.remaining()==2);
            h.primary=u16(pitm);
            require(h.primary!=0);
            h.properties=new byte[get(boxes,"iprp").remaining()];
            boxes.get("iprp").get(h.properties);
            h.checkProperties();
            int size=f.readInt();
            require(size>8 && f.readInt()==0x6d646174 && f.getFilePointer()+size-8==f.length());
            h.items(boxes,f,report);
            if(h.avif) h.checkAv1(f);
            else h.checkPicture(f,report);
            report.nativeHeif=h.nativeCopy;
            return h;
        } catch (BufferUnderflowException | EOFException | IllegalArgumentException e) {
            throw new MetadataCleaner.Unsupported("HEIF");
        }
    }

    private static void checkConfig(ByteBuffer b) throws IOException {
        // HEVC Main or Main Still Picture, 4:2:0, 8-bit, length-prefixed NALs.
        require(b.remaining()>=23 && b.get(0)==1 && (b.get(1)==1 || b.get(1)==3));
        require((b.get(16)&3)==1 && (b.get(17)&7)==0 && (b.get(18)&7)==0);
        require((b.get(21)&3)==3 && b.get(22)==3);
        b.position(23);
        for (int kind=32;kind<=34;kind++) {
            // Exactly one VPS, SPS and PPS. Exclude extra arrays including SEI.
            require((b.get()&63)==kind && u16(b)==1);
            ByteBuffer unit=part(b,u16(b));
            require(unit.remaining()>=3 && unit.remaining()<=4096);
            require((unit.get()&255)==2*kind && unit.get()==1);
        }
        require(!b.hasRemaining());
    }

    private void checkProperties() throws IOException {
        Map<String,ByteBuffer> props=boxes(ByteBuffer.wrap(properties),"ipco","ipma");
        Map<String,ByteBuffer> p=boxes(get(props,"ipco"),avif?"av1C":"hvcC","ispe","pixi","colr","irot");
        if(avif){
            ByteBuffer av1=get(p,"av1C");
            // Main, 8-bit 4:2:0. No configOBUs, alternate pictures or hidden metadata.
            require(av1.remaining()==4 && (av1.get()&255)==129 && (av1.get()&224)==0 &&
                    (av1.get()&252)==12 && av1.get()==0 && p.containsKey("pixi"));
        }else checkConfig(get(p,"hvcC"));
        ByteBuffer dimensions=get(p,"ispe");
        require(dimensions.remaining()==12 && dimensions.getInt()==0);
        width=dimensions.getInt();
        height=dimensions.getInt();
        require(width>0 && height>0);
        if((long)width*height>pixelLimit())
            throw new MetadataCleaner.Unsupported("PIXEL_LIMIT",pixelLimit(),"px");
        if (p.containsKey("pixi")) {
            ByteBuffer bits=p.get("pixi");
            require(bits.remaining()==8 && bits.getLong()==0x03080808L);
        }
        // Require an explicit SDR color declaration. Never normalize HDR or ICC silently.
        ByteBuffer color=get(p,"colr");
        require(color.remaining()==11 && "nclx".equals(type(color)) && u16(color)==1);
        int transfer=u16(color), matrix=u16(color);
        require((transfer==1 || transfer==13) && (matrix==1 || matrix==6) && (color.get()&127)==0);
        if (p.containsKey("irot")) {
            ByteBuffer rotation=p.get("irot");
            require(rotation.remaining()==1 && (rotation.get()&255)<=3);
            quarterTurns=rotation.get(0);
            if ((quarterTurns&1)!=0) {
                int temp=width;
                width=height;
                height=temp;
            }
        }
        ByteBuffer assoc=get(props,"ipma");
        require(assoc.getInt()==0 && assoc.getInt()==1 && u16(assoc)==primary);
        require((assoc.get()&255)==p.size() && assoc.remaining()==p.size());
        Set<Integer> indices=new HashSet<>();
        while (assoc.hasRemaining()) {
            int idx=assoc.get()&127;
            require(idx>0 && idx<=p.size() && indices.add(idx));
        }
    }

    private void items(Map<String,ByteBuffer> boxes,RandomAccessFile f,MetadataCleaner.Report report) throws IOException {
        ByteBuffer info=get(boxes,"iinf");
        require(info.getInt()==0);
        int count=u16(info);
        require(count>0 && count<=3);
        Map<Integer,String> items=new HashMap<>();
        for (int i=0;i<count;i++) {
            int size=info.getInt();
            require(size>=21 && "infe".equals(type(info)));
            ByteBuffer item=part(info,size-8);
            int flags=item.getInt();
            require((flags&~1)==0x02000000);
            int id=u16(item);
            require(id>0 && u16(item)==0 && (id!=primary || (flags&1)==0));
            String kind=type(item);
            require(id==primary ? (avif?"av01":"hvc1").equals(kind) : "Exif".equals(kind) || "mime".equals(kind));
            require(!items.containsValue(kind) && items.put(id,kind)==null);
            while (item.get()!=0) { /* omit item name */ }
            if ("mime".equals(kind)) {
                for (byte c:ascii("application/rdf+xml\0")) require(item.get()==c);
                if (item.hasRemaining()) require(item.get()==0);
                report.fields.add("XMP");
            }
            require(!item.hasRemaining());
        }
        require(!info.hasRemaining() && items.containsKey(primary));
        Set<Integer> refs=new HashSet<>(items.keySet());
        refs.remove(primary);
        if (boxes.containsKey("iref")) {
            ByteBuffer ref=boxes.get("iref");
            require(ref.getInt()==0);
            while (ref.hasRemaining()) {
                require(ref.getInt()==14 && "cdsc".equals(type(ref)));
                require(refs.remove(u16(ref)) && u16(ref)==1 && u16(ref)==primary);
            }
        }
        require(refs.isEmpty());
        ByteBuffer loc=get(boxes,"iloc");
        int version=loc.getInt();
        require(version==0 || version==0x01000000);
        int widths=loc.get()&255, base=loc.get()&255;
        require((base&15)==0 && u16(loc)==count);
        long start=f.getFilePointer();
        // Item IDs, iloc table order and physical extent order can differ.
        // The sorted extents must still partition exactly one mdat without gaps.
        Map<Long,Long> extents=new TreeMap<>();
        for (int i=0;i<count;i++) {
            String kind=items.remove(u16(loc));
            require(kind!=null);
            if (version!=0) require(u16(loc)==0); // local file offsets only
            require(u16(loc)==0);
            long pos=number(loc,base>>4);
            require(u16(loc)==1);
            pos+=number(loc,widths>>4);
            int len=number(loc,widths&15);
            require(pos>=start && len>0 && pos+len<=f.length() && extents.put(pos,pos+len)==null);
            if ((avif?"av01":"hvc1").equals(kind)) {
                offset=(int)pos;
                length=len;
            } else if ("Exif".equals(kind)) {
                require(len<=256*1024);
                byte[] exif=new byte[len];
                f.seek(pos);
                f.readFully(exif);
                exif(exif,report);
            }
        }
        for (Map.Entry<Long,Long> e:extents.entrySet()) {
            require(e.getKey()==start);
            start=e.getValue();
        }
        require(!loc.hasRemaining() && start==f.length());
    }

    private static int number(ByteBuffer b,int bytes) throws IOException {
        require(bytes==0 || bytes==4 || bytes==8);
        long value=bytes==0 ? 0 : bytes==4 ? b.getInt() : b.getLong();
        require(value>=0 && value<=MetadataCleaner.LIMIT);
        return (int)value;
    }

    private void exif(byte[] bytes,MetadataCleaner.Report report) throws IOException {
        int skip=ByteBuffer.wrap(bytes).getInt();
        require(skip>=0 && skip<=bytes.length-12);
        Metadata meta=new Metadata();
        new ExifReader().extract(new ByteArrayReader(bytes,4+skip),meta);
        ExifIFD0Directory d=meta.getFirstDirectoryOfType(ExifIFD0Directory.class);
        require(d!=null && !meta.hasErrors());
        // HEIF irot is counter-clockwise. The EXIF tag may be redundant,
        // but it may not contradict the display transform or be the only one.
        if (d.containsTag(274)) {
            Integer orientation=d.getInteger(274);
            int expected=new int[]{1,8,3,6}[quarterTurns];
            require(orientation!=null && (orientation==1 || orientation==expected));
            report.orientation=orientation;
            report.fields.add("EXIF 0x0112");
        }
        report.fields.add("EXIF");
        if (meta.containsDirectoryOfType(GpsDirectory.class)) report.fields.add("GPS");
        if (meta.containsDirectoryOfType(ExifThumbnailDirectory.class)) {
            report.labels.add(R.string.thumbnail);
            report.fields.add("Thumbnail");
        }
        if (d.containsTag(271)) report.fields.add("Make");
        if (d.containsTag(272)) report.fields.add("Model");
        if (d.containsTag(271) || d.containsTag(272)) report.labels.add(R.string.device);
        if (d.containsTag(315) || d.containsTag(33432)) report.labels.add(R.string.author);
        if (d.containsTag(315)) report.fields.add("Author");
        if (d.containsTag(33432)) report.fields.add("Copyright");
        ExifSubIFDDirectory sub=meta.getFirstDirectoryOfType(ExifSubIFDDirectory.class);
        if (sub!=null && sub.containsTag(36867)) report.fields.add("DateTimeOriginal");
        if (d.containsTag(306)) report.fields.add("DateTime");
        if (d.containsTag(306) || report.fields.contains("DateTimeOriginal")) report.labels.add(R.string.time);
        if (d.containsTag(305)) report.fields.add("Software");
    }

    // Only the low-overhead sequence header and one complete frame are allowed.
    // Do not copy metadata, padding, tile lists, other layers or repeated frames.
    private void checkAv1(RandomAccessFile f) throws IOException {
        f.seek(offset);
        long end=(long)offset+length;
        boolean sequence=false,frame=false;
        for(int units=0;f.getFilePointer()<end;units++){
            require(units<3 && !frame);
            int header=f.readUnsignedByte();
            require((header&0x87)==2);
            int kind=header>>3;
            long size=0;
            int b,shift=0;
            do{
                require(shift<=28 && f.getFilePointer()<end);
                b=f.readUnsignedByte();
                size|=(long)(b&127)<<shift;
                shift+=7;
            }while((b&128)!=0);
            long next=f.getFilePointer()+size;
            require(next<=end);
            if(kind==2) require(units==0 && size==0);
            else if(kind==1){
                require(!sequence && size>=2 && size<=128 && (f.readUnsignedByte()&0xf8)==0x18);
                sequence=true;
            }else{
                require(kind==6 && sequence && size>0);
                frame=true;
            }
            f.seek(next);
        }
        require(frame);
    }

    private void checkPicture(RandomAccessFile f,MetadataCleaner.Report report) throws IOException {
        f.seek(offset);
        long end=offset+length;
        boolean picture=false;
        int units=0;
        while (f.getFilePointer()<end) {
            int len=f.readInt();
            long next=f.getFilePointer()+len;
            require(len>=3 && next<=end && ++units<=1024);
            int first=f.readUnsignedByte();
            require((first&0x81)==0 && f.readUnsignedByte()==1);
            int kind=first>>1;
            int data=f.readUnsignedByte();
            if (kind==39 && data==5 && !picture) {
                // Prefix user data can include a software identifier. Never forward it.
                nativeCopy=false;
                report.fields.add("SEI");
            } else {
                require((kind==19 || kind==20) && ((data&128)!=0)==!picture);
                picture=true;
            }
            f.seek(next);
        }
        require(picture);
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static byte[] box(String key,byte[]... parts) {
        int size=8;
        for (byte[] p:parts) size+=p.length;
        ByteBuffer b=ByteBuffer.allocate(size).putInt(size).put(ascii(key));
        for (byte[] p:parts) b.put(p);
        return b.array();
    }

    private byte[] header(int start) {
        byte[] handler=box("hdlr",new byte[8],ascii("pict"),new byte[13]);
        byte[] pitm=box("pitm",ByteBuffer.allocate(6).putInt(0).putShort((short)primary).array());
        byte[] item=box("infe",ByteBuffer.allocate(8).putInt(0x02000000).putShort((short)primary).array(),ascii(avif?"av01\0":"hvc1\0"));
        byte[] info=box("iinf",new byte[]{0,0,0,0,0,1},item);
        byte[] loc=box("iloc",ByteBuffer.allocate(22).putInt(0).putInt(0x44000001)
                .putShort((short)primary).putInt(1).putInt(start).putInt(length).array());
        byte[] meta=box("meta",new byte[4],handler,loc,info,pitm,box("iprp",properties));
        byte[] brand=avif?box("ftyp",ascii("avif"),new byte[4],ascii("avifmif1")):box("ftyp",ascii("heic"),new byte[4],ascii("mif1heic"));
        return ByteBuffer.allocate(brand.length+meta.length+8).put(brand).put(meta)
                .putInt(length+8).put(ascii("mdat")).array();
    }

    void remux(File src,File dst) throws IOException {
        require(nativeCopy);
        byte[] header=header(header(0).length);
        try (RandomAccessFile f=new RandomAccessFile(src,"r"); OutputStream out=new FileOutputStream(dst)) {
            out.write(header);
            f.seek(offset);
            byte[] buf=new byte[32768];
            for (int left=length;left>0;) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                int n=Math.min(left,buf.length);
                f.readFully(buf,0,n);
                out.write(buf,0,n);
                left-=n;
            }
        }
        MetadataCleaner.Report check=new MetadataCleaner.Report();
        Heif output=parse(dst,check);
        require(check.fields.isEmpty() && output.nativeCopy && output.length==length && output.offset==header.length);
        require(output.avif==avif && output.primary==primary && Arrays.equals(properties,output.properties));
        // Re-read the copy from disk, independently of the remux writer. Exact
        // equality covers color, transforms, pixel depth and all compressed slices.
        try (RandomAccessFile input=new RandomAccessFile(src,"r");
             DataInputStream copy=new DataInputStream(new FileInputStream(dst))) {
            byte[] actual=new byte[header.length];
            copy.readFully(actual);
            require(Arrays.equals(actual,header));
            input.seek(offset);
            byte[] a=new byte[32768], b=new byte[32768];
            for (int left=length;left>0;) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                int n=Math.min(left,a.length);
                input.readFully(a,0,n);
                copy.readFully(b,0,n);
                require(Arrays.equals(a,b));
                left-=n;
            }
            require(copy.read()==-1);
        }
    }

    private static long pixelLimit() {
        return Runtime.getRuntime().maxMemory()/14;
    }

    private Bitmap decode(File src) throws IOException {
        Bitmap b;
        try {
            b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(src),(d,info,s)->{
                if (info.isAnimated() || (avif?!"image/avif".equals(info.getMimeType()):!Arrays.asList("image/heif","image/heic").contains(info.getMimeType()))
                        || info.getSize().getWidth()!=width || info.getSize().getHeight()!=height
                        || info.getColorSpace()==null || info.getColorSpace().isWideGamut())
                    throw new IllegalArgumentException();
                d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                d.setOnPartialImageListener(error->false);
            });
        } catch (IOException ex) {
            throw new MetadataCleaner.Unsupported(avif?"DECODE":"HEIF");
        } catch (IllegalArgumentException ex) {
            throw new MetadataCleaner.Unsupported("HEIF");
        }
        if (b.hasAlpha() || b.getConfig()!=Bitmap.Config.ARGB_8888 || b.getWidth()!=width || b.getHeight()!=height) {
            b.recycle();
            throw new MetadataCleaner.Unsupported("HEIF");
        }
        return b;
    }

    static void inspect(File src,MetadataCleaner.Report report) throws IOException {
        Heif h=parse(src,report);
        report.width=h.width;
        report.height=h.height;
        h.decode(src).recycle();
    }

    static void clean(File src,File dst,MetadataCleaner.Report report) throws IOException {
        Heif h=parse(src,new MetadataCleaner.Report());
        require((!h.avif || !report.convert) && (report.convert || h.nativeCopy));
        Bitmap original=h.decode(src);
        try {
            if (report.convert) {
                try (OutputStream out=new FileOutputStream(dst)) {
                    if (!original.compress(Bitmap.CompressFormat.PNG,100,out)) throw new IOException();
                }
                verifyPng(dst);
            } else {
                h.remux(src,dst);
            }
            // BitmapFactory ignores container rotation. Reopen transformed
            // HEIF using ImageDecoder before comparing displayed pixels.
            if(report.issue!=null) report.issue.phase="VERIFY";
            Bitmap result=report.convert || (!h.avif && h.quarterTurns==0) ?
                    BitmapFactory.decodeFile(dst.getPath()) : h.decode(dst);
            if (result==null) throw new IOException();
            try {
                if (!original.sameAs(result)) throw new IOException();
            } finally { result.recycle(); }
            report.reencoded=report.convert;
            if (!report.convert) {
                report.retained.add(h.avif?"AV1":"HEVC");
                report.retained.add("nclx");
                if (h.quarterTurns!=0) report.retained.add("irot");
            }
        } finally { original.recycle(); }
    }

    // Only permit Android's pixel-only PNG output and fixed-format display chunks.
    private static void verifyPng(File dst) throws IOException {
        try (DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(dst)))) {
            require(in.readLong()==0x89504e470d0a1a0aL);
            byte[] buffer=new byte[32768];
            boolean data=false;
            for (int i=0;i<8192;i++) {
                int len=in.readInt();
                in.readFully(buffer,0,4);
                String key=new String(buffer,0,4,StandardCharsets.ISO_8859_1);
                require(len>=0 && (i==0 ? key.equals("IHDR") && len==13 :
                        key.equals("IDAT") || key.equals("sRGB") && len==1 ||
                        key.equals("sBIT") && (len==3 || len==4) || key.equals("IEND") && len==0));
                CRC32 crc=new CRC32();
                crc.update(buffer,0,4);
                while (len>0) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    int n=Math.min(len,buffer.length);
                    in.readFully(buffer,0,n);
                    crc.update(buffer,0,n);
                    len-=n;
                }
                require((int)crc.getValue()==in.readInt());
                if ("IDAT".equals(key)) data=true;
                if ("IEND".equals(key)) {
                    require(data && in.read()==-1);
                    return;
                }
            }
            throw new IOException();
        }
    }
}
