package com.nexvary.mc;

import android.content.Context;
import android.net.Uri;
import android.os.*;
import androidx.core.content.FileProvider;
import java.io.*;

/** Android checks the individual URI grant before entering this non-exported provider. */
public final class VerifiedProvider extends FileProvider {
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode) throws FileNotFoundException {
        Context c=getContext();
        String name=uri.getLastPathSegment();
        if(c==null || !"r".equals(mode) || name==null ||
                !name.matches("MC-[a-zA-Z0-9-]+[.](jpg|heic|webp|pdf|png|gif|tiff|avif)")) throw new FileNotFoundException();
        File file=new File(new File(c.getCacheDir(),"verified"),name);
        if(!uri.equals(getUriForFile(c,"com.nexvary.mc.copies",file))) throw new FileNotFoundException();
        if(Binder.getCallingUid()==android.os.Process.myUid()) return super.openFile(uri,mode);
        try{
            VerifiedFiles.Lease lease=VerifiedFiles.acquire(file);
            try{
                return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY,
                        new Handler(Looper.getMainLooper()),error->lease.close());
            }catch(Throwable failure){
                lease.close();
                throw failure;
            }
        }catch(IOException ex){throw new FileNotFoundException();}
    }
    @Override public int delete(Uri uri,String selection,String[] args){
        throw new UnsupportedOperationException();
    }
}
