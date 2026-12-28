package com.nexvary.mc;

import java.io.*;
import java.util.*;

final class Jpeg {
    static final class Malformed extends IOException {}
    static final class UnsupportedEncoding extends IOException {}
    static File reserve(File dir) throws IOException {
        return File.createTempFile("MC-", ".jpg", dir);
    }

    static int next(InputStream in) throws IOException {
        int b=in.read();
        if(b<0) throw new EOFException();
        return b;
    }

    // Parse every scan, including stuffed FF bytes and restart markers.
    // Preserve source entropy only when both oriented decodes match exactly.
    static Set<String> scan(InputStream in, OutputStream out) throws IOException {
        Set<String> fields=new LinkedHashSet<>();
        if(next(in)!=255 || next(in)!=216) throw new IOException();
        if(out!=null){out.write(255);out.write(216);}
        boolean entropy=false,frame=false,started=false;
        int segments=0,exif=0;
        while(true){
            if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            int b=next(in);
            if(b!=255){
                if(!entropy) throw new Malformed();
                if(out!=null) out.write(b);
                continue;
            }
            int m;
            do {m=next(in);} while(m==255);
            if(entropy && (m==0 || (m>=208 && m<=215))){
                if(out!=null){out.write(255);out.write(m);}
                continue;
            }
            entropy=false;
            if(m==217){
                if(!started) throw new Malformed();
                // Permit only bounded zero alignment after EOI. Never discard a second payload.
                for(int padding=0;(b=in.read())!=-1;padding++)
                    if(b!=0 || padding>=4096) throw new IOException();
                if(out!=null){out.write(255);out.write(m);}
                return fields;
            }
            if(++segments>2048) throw new IOException();
            int len=next(in)*256+next(in);
            if(len<2) throw new Malformed();
            byte[] data=new byte[len-2];
            new DataInputStream(in).readFully(data);
            if((m>=224 && m<=239)||m==254){
                String field=switch(m){
                    case 225 -> starts(data,"Exif\0\0")?"EXIF":starts(data,"http://ns.adobe.com/")?"XMP":"APP1";
                    case 226 -> starts(data,"ICC_PROFILE\0")?"ICC":"APP2";
                    case 237 -> "IPTC/APP13";
                    case 254 -> "COM";
                    default -> "APP"+(m-224);
                };
                if(starts(data,"MPF\0") || (field.equals("EXIF") && ++exif>1)) throw new UnsupportedEncoding();
                fields.add(field);
                continue;
            }
            if(m==192 || m==194){
                if(frame || data.length<9) throw new Malformed();
                if(data[5]!=1 && data[5]!=3) throw new UnsupportedEncoding();
                frame=true;
            } else if(m==218){
                if(!frame || data.length<6) throw new Malformed();
                entropy=started=true;
            } else if(m!=196 && m!=219 && m!=221) throw new UnsupportedEncoding();
            if(out!=null){out.write(255);out.write(m);out.write(len>>8);out.write(len);out.write(data);}
        }
    }
    static boolean starts(byte[] data,String prefix){
        if(data.length<prefix.length()) return false;
        for(int i=0;i<prefix.length();i++) if(data[i]!=prefix.charAt(i)) return false;
        return true;
    }
}
