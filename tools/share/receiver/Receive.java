package lab.mc.receiver;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.*;

public class Receive extends Activity {
    private boolean granted(Uri uri,int flag){
        return checkUriPermission(uri,Process.myPid(),Process.myUid(),flag)==PackageManager.PERMISSION_GRANTED;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        Intent result=new Intent("lab.mc.RESULT").setPackage("com.nexvary.mc")
                .putExtra("pid",Process.myPid()).putExtra("uid",Process.myUid());
        try{
            Intent send=getIntent();
            List<Uri> uris=Intent.ACTION_SEND_MULTIPLE.equals(send.getAction())?
                    send.getParcelableArrayListExtra(Intent.EXTRA_STREAM):
                    Collections.singletonList(send.getParcelableExtra(Intent.EXTRA_STREAM));
            int read=Intent.FLAG_GRANT_READ_URI_PERMISSION,write=Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            if(uris.isEmpty() || send.getClipData().getItemCount()!=uris.size()
                    || new HashSet<>(uris).size()!=uris.size()
                    || (send.getFlags() & (read|write|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                            |Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION))!=read)
                throw new IllegalArgumentException();
            for(int i=0;i<uris.size();i++){
                Uri uri=uris.get(i);
                if(!"content".equals(uri.getScheme()) || !"com.nexvary.mc.copies".equals(uri.getAuthority())
                        || !uri.equals(send.getClipData().getItemAt(i).getUri())
                        || !granted(uri,read) || granted(uri,write)
                        || granted(Uri.withAppendedPath(uri,"outside"),read))
                    throw new SecurityException();
                MessageDigest digest=MessageDigest.getInstance("SHA-256");
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    byte[] buf=new byte[32768];
                    for(int n;(n=in.read(buf))!=-1;) digest.update(buf,0,n);
                }
                result.putExtra("sha"+i,digest.digest());
            }
            result.putExtra("count",uris.size());
        }catch(Exception e){result.putExtra("error",e.getClass().getSimpleName());}
        sendBroadcast(result);
        finish();
    }
}
