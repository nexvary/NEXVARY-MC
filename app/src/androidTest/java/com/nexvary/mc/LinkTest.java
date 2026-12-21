package com.nexvary.mc;

import android.app.*;
import android.content.*;
import android.widget.Button;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class LinkTest {
    @Test public void destinationsAndMissingHandler() {
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Context ctx=inst.getTargetContext();
        String[] expected={"https://github.com/nexvary/NEXVARY-MC","https://nexvary.com/",
            "https://nexvary.net/","https://github.com/nexvary","https://www.facebook.com/share/14p9krEn5ij/",
            "https://www.youtube.com/@NexvaryInc","https://x.com/Nexvary","mailto:info@nexvary.com"};
        for(String lang:new String[]{"en","ar"}){
            ctx.getSharedPreferences("ui",0).edit().putString("locale",lang).commit();
            AboutActivity a=(AboutActivity)inst.startActivitySync(new Intent(ctx,AboutActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            List<Intent> sent=new ArrayList<>();
            Instrumentation.ActivityMonitor monitor=new Instrumentation.ActivityMonitor(){
                @Override public Instrumentation.ActivityResult onStartActivity(Intent intent){
                    sent.add(new Intent(intent));
                    if(sent.size()>expected.length) throw new ActivityNotFoundException();
                    return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null);
                }
            };
            inst.addMonitor(monitor);
            try{
                inst.runOnMainSync(()->{
                    for(int i=0;i<expected.length;i++) ((Button)a.body.getChildAt(i+3)).performClick();
                    a.body.getChildAt(4).performClick();
                });
                assertEquals(9,sent.size());
                for(int i=0;i<expected.length;i++){
                    Intent actual=sent.get(i);
                    assertEquals(expected[i],actual.getDataString());
                    assertEquals(i==7?Intent.ACTION_SENDTO:Intent.ACTION_VIEW,actual.getAction());
                    assertNull(actual.getClipData());
                    assertFalse(actual.hasExtra(Intent.EXTRA_STREAM));
                }
                assertFalse(a.isFinishing());
                inst.runOnMainSync(()->a.body.getChildAt(0).performClick());
                assertTrue(a.isFinishing());
            }finally{
                inst.removeMonitor(monitor);
                inst.runOnMainSync(a::finish);
            }
        }
    }
}
