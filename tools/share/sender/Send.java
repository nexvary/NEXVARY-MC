package lab.mc.sender;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import java.util.ArrayList;

public class Send extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        boolean mixed=getIntent().getBooleanExtra("mixed",false);
        String[] names=mixed?new String[]{"1.jpg","other.png","unknown","other.webp","missing",
                "metadata.pdf","corrupt","1.jpg","sample.heic","6.jpg"}:new String[]{"1.jpg"};
        ArrayList<Uri> streams=new ArrayList<>();
        for(String name:names) streams.add(Uri.parse("content://lab.mc.sender/"+name));
        ClipData clip=ClipData.newRawUri("Synthetic",streams.get(0));
        for(int i=1;i<streams.size();i++) clip.addItem(new ClipData.Item(streams.get(i)));
        Intent send=new Intent(mixed?Intent.ACTION_SEND_MULTIPLE:Intent.ACTION_SEND)
                .setPackage("com.nexvary.mc").setType(mixed?"*/*":"image/jpeg")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(mixed) send.putParcelableArrayListExtra(Intent.EXTRA_STREAM,streams);
        else send.putExtra(Intent.EXTRA_STREAM,streams.get(0));
        send.setClipData(clip);
        startActivity(send);
        finish();
    }
}
