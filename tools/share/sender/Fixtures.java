package lab.mc.sender;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.Arrays;

public class Fixtures extends ContentProvider {
    @Override public boolean onCreate(){return true;}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        String name=uri.getLastPathSegment();
        if("pipe".equals(name) && "r".equals(mode)){
            try{
                if(!new File(getContext().getFilesDir(),"opened").createNewFile()) throw new FileNotFoundException();
                final ParcelFileDescriptor[] pair=ParcelFileDescriptor.createPipe();
                new Thread(()->{
                    try(OutputStream out=new ParcelFileDescriptor.AutoCloseOutputStream(pair[1]);
                        InputStream in=getContext().getAssets().open("other.png")){
                        android.os.SystemClock.sleep(150);
                        byte[] block=new byte[8192];
                        for(int n;(n=in.read(block))!=-1;) out.write(block,0,n);
                    }catch(IOException ignored){/* peer may cancel */}
                }).start();
                return pair[0];
            }catch(IOException e){throw new FileNotFoundException();}
        }
        if(!"r".equals(mode) || !Arrays.asList("1.jpg","6.jpg","other.png","other.webp","metadata.pdf",
                "unknown","sample.heic","corrupt","not-selected").contains(name))
            throw new FileNotFoundException();
        // A real, readable fixture outside the grant set is reserved for the negative control.
        if("not-selected".equals(name)) name="1.jpg";
        File file=new File(getContext().getFilesDir(),name);
        synchronized(this){
            try(InputStream in=getContext().getAssets().open(name)){
                if(!file.isFile()) java.nio.file.Files.copy(in,file.toPath());
            }catch(IOException e){throw new FileNotFoundException();}
        }
        return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri uri){
        String n=uri.getLastPathSegment();
        if(n.endsWith(".pdf")) return "application/pdf";
        if(n.endsWith(".webp")) return "image/webp";
        if(n.endsWith(".png")) return "image/png";
        if(n.endsWith(".heic")) return "image/heic";
        return "image/jpeg";
    }
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort){
        String name=uri.getLastPathSegment();
        if("pipe".equals(name)){
            MatrixCursor empty=new MatrixCursor(new String[]{OpenableColumns.SIZE});
            empty.addRow(new Object[]{null});
            return empty;
        }
        if("other.webp".equals(name)){
            MatrixCursor zero=new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE});
            zero.addRow(new Object[]{"صورة اختبار طويلة بمسافات"+new String(new char[120]).replace((char)0,'س')+".jpg",0});
            return zero;
        }
        MatrixCursor c=new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME});
        c.addRow(new Object[]{uri.getLastPathSegment()});
        return c;
    }
    @Override public Uri insert(Uri uri,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues v,String selection,String[] args){throw new UnsupportedOperationException();}
}
