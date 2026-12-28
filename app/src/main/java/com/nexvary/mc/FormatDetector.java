package com.nexvary.mc;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Candidate selection only. Each engine must still validate the complete structure. */
final class FormatDetector {
    static String detect(File file) throws IOException {
        byte[] h=new byte[12];
        try(DataInputStream in=new DataInputStream(new FileInputStream(file))){
            in.readFully(h);
        }
        String header=new String(h,StandardCharsets.ISO_8859_1);
        if(header.startsWith("\377\330\377")) return "JPEG";
        if(header.startsWith("\211PNG\r\n\032\n")) return "PNG";
        if(header.startsWith("II*\0") || header.startsWith("MM\0*")) return "TIFF";
        if(header.startsWith("GIF87a") || header.startsWith("GIF89a")) return "GIF";
        if(header.startsWith("RIFF") && header.startsWith("WEBP",8)) return "WEBP";
        if(header.startsWith("ftypavif",4)) return "AVIF";
        if(header.startsWith("ftyp",4)) return "HEIF";
        if(header.startsWith("%PDF-")) return "PDF";
        return "UNKNOWN";
    }
}
