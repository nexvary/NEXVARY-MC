package com.nexvary.mc;

import android.os.Build;
import android.os.SystemClock;
import java.io.*;

/** No provider messages, URIs, filenames, arbitrary MIME strings or device identifiers. */
final class Diagnostic {
    final long started=SystemClock.elapsedRealtime();
    String phase="OPEN", code="", report="";
    int hint=R.string.failed;
    void fail(Throwable e,MetadataCleaner.Report r){
        String format=r==null || r.format==null?"UNKNOWN":r.format;
        long bytes=r==null?-1:r.size;
        String reason=e instanceof MetadataCleaner.Unsupported?e.getMessage():"";
        if(e instanceof OutOfMemoryError) code="MEM-001";
        else if(phase.equals("SAVE")) code="IO-006";
        else if(e instanceof SecurityException) code="IO-002";
        else if(e instanceof FileNotFoundException) code="IO-001";
        else if("LIMIT".equals(reason)) code="FMT-003";
        else if("PROTECTED".equals(reason)) code="PDF-001";
        else if("PDF_LIMIT".equals(reason)) code="PDF-005";
        else if("PDF_COMPLEX".equals(reason)) code="PDF-003";
        else if(phase.equals("OPEN")) code="IO-001";
        else if(phase.equals("DETECT")) code="FMT-004";
        else if(phase.equals("PROCESS")) code="PROCESS-001";
        else if(format.equals("UNKNOWN")) code="FMT-001";
        else code=format+"-001";
        code="MC-"+code;
        if(code.startsWith("MC-IO-00") && !phase.equals("SAVE")) hint=R.string.access_again;
        else if(phase.equals("PARSE") || phase.equals("DETECT")) hint=R.string.invalid_input;
        String bucket=bytes<0?"?":bytes==0?"0":bytes<1048576?"<1 MiB":bytes<8388608?"1–8 MiB":"≥8 MiB";
        String type=e instanceof SecurityException?"Security":e instanceof EOFException?"EOF":
            e instanceof FileNotFoundException?"FileNotFound":e instanceof MetadataCleaner.Unsupported?"Unsupported":
            e instanceof IOException?"IO":e instanceof OutOfMemoryError?"Memory":"Runtime";
        report="MC 1.5.1 (9) · Android API "+Build.VERSION.SDK_INT+"\n"+format+" · "+bucket+
            "\n"+phase+" · "+code+" · "+type+" · "+(SystemClock.elapsedRealtime()-started)+" ms";
    }
}
