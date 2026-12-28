package com.nexvary.mc;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Independent reader for the single classic revision emitted by the writer.
 * No dependency on the input parser, object map or writer offsets. It audits
 * document metadata keys outside strings and stream data, not visible text.
 */
final class PdfOutputAudit {
    private static final Pattern TRAILER=Pattern.compile(
            "trailer\n<< /Size ([0-9]{1,6}) /Root ([0-9]{1,6}) 0 R >>\nstartxref\n([0-9]{1,10})\n%%EOF\n\\z");
    private static final Set<String> BLOCKED=new HashSet<>(Arrays.asList(
            "Info","Metadata","Thumb","XML","Author","Subject","Keywords","Producer","Creator",
            "CreationDate","ModDate","Trapped","DocChecksum","ObjStm","XRefStm","XRef","Encrypt"));
    private final byte[] bytes;
    private final BooleanSupplier cancelled;
    private PdfOutputAudit(byte[] bytes,BooleanSupplier cancelled) {
        this.bytes=bytes;
        this.cancelled=cancelled;
    }
    static void verify(byte[] encoded,BooleanSupplier cancelled) throws IOException {
        new PdfOutputAudit(encoded,cancelled).scan();
    }

    private void require(boolean ok) throws IOException {
        if (!ok) throw new IOException("PDF output audit");
    }

    private boolean at(int pos,String word) {
        if(pos<0 || pos>bytes.length-word.length()) return false;
        for(int i=0;i<word.length();i++) if((bytes[pos+i]&255)!=word.charAt(i)) return false;
        return true;
    }

    private void poll() throws IOException {
        if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    private void scan() throws IOException {
        int tail=Math.max(0,bytes.length-128);
        Matcher m=TRAILER.matcher(new String(bytes,tail,bytes.length-tail,StandardCharsets.ISO_8859_1));
        require(m.find());
        int total=Integer.parseInt(m.group(1)),root=Integer.parseInt(m.group(2));
        long start=Long.parseLong(m.group(3));
        String head="xref\n0 "+total+"\n";
        require(total>=2 && total<=65536 && root>0 && root<total && start>15 &&
                start+head.length()+20L*total==tail+m.start() && at((int)start,head));
        int last=-1;
        long nextFree=0;
        int cursor=(int)start+head.length();
        for(int id=0;id<total;id++,cursor+=20) {
            poll();
            long offset=0;
            for(int p=cursor;p<cursor+10;p++) {
                require(bytes[p]>='0' && bytes[p]<='9');
                offset=offset*10+bytes[p]-'0';
            }
            if(at(cursor+10," 00000 n \n")) {
                require(id>0 && offset>last && offset<start && at((int)offset,id+" 0 obj\n"));
                if(last>=0) object(last,(int)offset);
                else require(offset==15);
                last=(int)offset;
            } else {
                require(id==nextFree && id!=root && offset<total && at(cursor+10,id==0?" 65535 f \n":" 00001 f \n"));
                nextFree=offset;
            }
        }
        require(last>=0 && nextFree==0);
        object(last,(int)start);
    }

    private void object(int from,int end) throws IOException {
        require(at(end-8,"\nendobj\n"));
        for(int p=from;p<end-8;p++) {
            if((p&65535)==0) poll();
            if(bytes[p]=='(') {
                int depth=1;
                while(depth>0) {
                    require(++p<end-8);
                    if(bytes[p]==92) p++;
                    else if(bytes[p]=='(') depth++;
                    else if(bytes[p]==')') depth--;
                }
            } else if(bytes[p]=='/') {
                int pos=++p;
                while(p<end-8 && bytes[p]!=' ') p++;
                require(p>pos && p-pos<=127);
                String name=new String(bytes,pos,p-pos,StandardCharsets.ISO_8859_1);
                require(!BLOCKED.contains(name) && name.replace("#20"," ").indexOf('#')<0);
            } else if(bytes[p]==10 && at(p,"\nstream\n")) {
                // Stream length and bytes are checked against the source graph
                // and the independent renderer. Never lex compressed data.
                require(at(end-18,"\nendstream\nendobj\n"));
                return;
            }
        }
    }
}
