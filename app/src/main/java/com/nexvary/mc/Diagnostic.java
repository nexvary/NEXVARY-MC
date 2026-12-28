package com.nexvary.mc;

import android.os.Build;
import android.os.SystemClock;
import java.io.*;

/** No provider messages, URIs, filenames, arbitrary MIME strings or device identifiers. */
final class Diagnostic {
    final long started=SystemClock.elapsedRealtime();
    String category="PARSER_FAILURE";
    String phase="OPEN", code="", report="";
    long bound;
    String unit="";
    int hint=R.string.failed;
    void fail(Throwable e,MetadataCleaner.Report r){
        category="PARSER_FAILURE";
        hint=R.string.failed;
        bound=0;
        unit="";
        String format=r==null || r.format==null?"UNKNOWN":r.format;
        long bytes=r==null?-1:r.size;
        String reason=e instanceof MetadataCleaner.Unsupported?e.getMessage():"";
        if(e instanceof MetadataCleaner.Unsupported u){
            bound=u.bound;
            unit=u.unit;
        }
        Throwable cause=e;
        for(int i=0;i<8 && cause.getCause()!=null;i++) cause=cause.getCause();
        if(cause instanceof android.system.ErrnoException err && err.errno==android.system.OsConstants.ENOSPC){
            hint=R.string.storage_full;
            code="STORAGE-001";
        }
        else if(phase.equals("OPEN_OUTPUT")){code="OPEN-001";hint=R.string.no_handler;}
        else if("SPACE".equals(reason)){code="STORAGE-002";hint=R.string.space_limit;}
        else if(e instanceof OutOfMemoryError){code="MEM-001";hint=R.string.memory_help;}
        else if(e instanceof InterruptedIOException){code="CANCEL-001";hint=R.string.cancelled;}
        else if(phase.equals("VERIFY")){code="VERIFY-001";hint=R.string.verify_failed;}
        else if(e instanceof EOFException && !phase.equals("WRITE") && !phase.equals("SAVE")){
            code=phase.equals("DETECT")?"FMT-004":"DATA-002";hint=R.string.incomplete_help;
        }
        else if(e instanceof MetadataCleaner.CorruptImage){code="DATA-001";hint=R.string.bad_data;}
        else if("DECODE".equals(reason)){code="CODEC-001";hint=R.string.codec_help;}
        else if("FILE_SIZE_LIMIT".equals(reason)) code="SIZE-001";
        else if("PAGE_LIMIT".equals(reason)) code="PDF-009";
        else if("FRAME_LIMIT".equals(reason)) code="FRAME-001";
        else if("PIXEL_LIMIT".equals(reason)) code="PIXEL-001";

        else if(e instanceof SecurityException){
            code="IO-002";
            hint=phase.equals("SAVE") || phase.equals("WRITE")?R.string.write_help:R.string.access_again;
        }
        else if(phase.equals("SAVE")) code="IO-006";
        else if("LIMIT".equals(reason)) code="FMT-003";
        else if(phase.equals("WRITE")) code="WRITE-001";
        else if(phase.equals("READ")){code="READ-001";hint=R.string.access_again;}
        else if(phase.equals("RECEIVE")) code="URI-001";
        else if(phase.equals("VALIDATE")) code="INPUT-002";
        else if(phase.equals("ENCODE")) code="ENCODE-001";

        else if("JPEG".equals(reason)) code="JPEG-002";
        else if("FORMAT".equals(reason)) code="FMT-001";
        else if("RESOURCE".equals(reason)) code="PDF-007";
        else if("ARCHIVE".equals(reason)) code="PDF-006";
        else if("ANIMATION".equals(reason)) code="FMT-005";
        else if("COLOR".equals(reason)) code="COLOR-001";
        else if("ORIENTATION".equals(reason)) code="EXIF-001";
        else if(e instanceof FileNotFoundException) code="IO-001";
        else if("PROTECTED".equals(reason)) code="PDF-001";
        else if("PDF_LIMIT".equals(reason)) code="PDF-005";
        else if("PDF_COMPLEX".equals(reason)) code="PDF-008";
        else if(phase.equals("OPEN")) code="IO-001";
        else if(phase.equals("DETECT")) code="FMT-004";
        else if(phase.equals("CLEAN")) code="PROCESS-001";
        else if(format.equals("UNKNOWN")) code="FMT-001";
        else code=format+"-010";
        if(e instanceof InterruptedIOException) category="CANCELLED";
        else if(code.startsWith("STORAGE")) category="INSUFFICIENT_STORAGE";
        else if(e instanceof OutOfMemoryError) category="INSUFFICIENT_MEMORY";
        else if(phase.equals("VERIFY")) category="VERIFICATION_FAILED";
        else if(e instanceof SecurityException)
            category=phase.equals("SAVE") || phase.equals("WRITE")?"WRITE_PERMISSION_ERROR":"READ_PERMISSION_ERROR";
        else if(e instanceof MetadataCleaner.CorruptImage || hint==R.string.incomplete_help) category="CORRUPTED_FILE";
        else if(e instanceof FileNotFoundException) category=phase.equals("SAVE") || phase.equals("WRITE")?"WRITE_FAILED":"READ_FAILED";
        else if(e instanceof MetadataCleaner.Unsupported u) category=switch(reason){
            case "PROTECTED" -> u.signatureHint?"SIGNED_DOCUMENT":"ENCRYPTED_DOCUMENT";
            case "DECODE" -> "DECODE_FAILURE";
            case "FORMAT" -> "UNSUPPORTED_FORMAT";
            case "LIMIT","PIXEL_LIMIT" -> "PIXEL_LIMIT";
            case "FILE_SIZE_LIMIT","PAGE_LIMIT","FRAME_LIMIT" -> reason;
            case "PDF_LIMIT" -> "INSUFFICIENT_MEMORY";
            default -> "UNSUPPORTED_FEATURE";
        };
        else if(phase.equals("SAVE") || phase.equals("WRITE")) category="WRITE_FAILED";
        else if(phase.equals("OPEN") || phase.equals("READ")) category="READ_FAILED";
        else if(phase.equals("ENCODE")) category="ENCODE_FAILED";
        code="MC-"+code;
        if(hint==R.string.failed && (phase.equals("SAVE") || phase.equals("WRITE"))) hint=R.string.write_help;
        else if(hint==R.string.failed && category.equals("PARSER_FAILURE")) hint=R.string.parser_help;
        else if(hint==R.string.failed && code.startsWith("MC-IO-00")) hint=R.string.access_again;
        else if(hint==R.string.failed && (phase.equals("ANALYZE") || phase.equals("DETECT"))) hint=category.equals("PARSER_FAILURE")?R.string.parser_help:R.string.invalid_input;
        String bucket=bytes<0?"?":bytes==0?"0":bytes<1048576?"<1 MiB":bytes<8388608?"1–8 MiB":"≥8 MiB";
        String type=e instanceof SecurityException?"Security":e instanceof EOFException?"EOF":
            e instanceof FileNotFoundException?"FileNotFound":e instanceof MetadataCleaner.Unsupported?"Unsupported":
            e instanceof IOException?"IO":e instanceof OutOfMemoryError?"Memory":"Runtime";
        report="MC 1.6.0 (16) · Android API "+Build.VERSION.SDK_INT+"\n"+format+" · "+bucket+
            "\n"+phase+" · "+code+" · "+category+" · "+type+" · "+(SystemClock.elapsedRealtime()-started)+" ms";
    }
}
