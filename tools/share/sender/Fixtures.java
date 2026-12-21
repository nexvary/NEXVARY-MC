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
        MatrixCursor c=new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME});
        c.addRow(new Object[]{uri.getLastPathSegment()});
        return c;
    }
    @Override public Uri insert(Uri uri,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues v,String selection,String[] args){throw new UnsupportedOperationException();}
}
