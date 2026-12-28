package com.nexvary.mc;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.net.Uri;
import android.text.Layout;
import android.view.View;
import android.widget.*;
import androidx.core.graphics.ColorUtils;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import static org.junit.Assert.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.FutureTask;

/** Real activity layouts and screenshots. System overrides are made only by the lab host. */
public class AppearanceTest {
    private final DeviceTest device=new DeviceTest();
    private final Instrumentation inst=device.inst;
    private final Context ctx=device.ctx;
    private final String profile=InstrumentationRegistry.getArguments().getString("appearance","normal");
    private final StringBuilder log=new StringBuilder();
    private String prefix;
    private int direction;

    private void ui(Runnable action) throws Exception {
        FutureTask<Void> task=new FutureTask<>(action,null);
        inst.runOnMainSync(task);
        task.get();
    }
    private <T extends Activity> T open(Class<T> type){
        return type.cast(inst.startActivitySync(new Intent(ctx,type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
    }
    private void check(Page page,String name) throws Exception {
        inst.waitForIdleSync();
        // ViewRoot schedules the first measurement for the next display frame.
        for(int i=0;page.body.isLayoutRequested() && i<40;i++) Thread.sleep(25);
        ui(()->{
            LinearLayout body=page.body;
            assertEquals(direction,body.getLayoutDirection());
            assertTrue(body.getWidth()>0);
            int bottom=0;
            for(int i=0;i<body.getChildCount();i++){
                View v=body.getChildAt(i);
                assertTrue(name+" overlap",v.getTop()>=bottom);
                assertTrue(name+" bounds",v.getLeft()>=0 && v.getRight()<=body.getWidth());
                bottom=v.getBottom();
                if(v instanceof TextView t){
                    Layout layout=t.getLayout();
                    assertNotNull(name,layout);
                    assertTrue(name+" clipped text",layout.getHeight()<=t.getHeight());
                    for(int n=0;n<layout.getLineCount();n++) assertEquals(name,0,layout.getEllipsisCount(n));
                    if(v instanceof Button){
                        assertTrue(name+" touch target",t.getHeight()>=page.dp(48));
                        assertTrue(name+" accessible name",t.getText().length()>0);
                    }
                }
            }
            int bg=page.dark()?0xff0c1319:0xfff5faff;
            assertTrue(ColorUtils.calculateContrast(page.ink(),bg)>=4.5);
            assertTrue(ColorUtils.calculateContrast(page.accent(),bg)>=4.5);
            assertTrue(ColorUtils.calculateContrast(0xff06202b,0xff74d7f9)>=4.5);
            assertTrue(ColorUtils.calculateContrast(page.ink(),page.dark()?0xff203342:0xffdfedf5)>=4.5);
            log.append(' ').append(name);
        });
    }
    private void shot(String name) throws Exception {
        inst.waitForIdleSync();
        Thread.sleep(350);
        Bitmap screenshot=inst.getUiAutomation().takeScreenshot();
        assertNotNull(screenshot);
        try(OutputStream out=ctx.openFileOutput(prefix+"-"+name+".png",0)){
            assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG,100,out));
        }finally{screenshot.recycle();}
    }
    private void checkReport(MainActivity a,MainActivity.Item item,String format) throws Exception {
        ui(()->a.compare(item));
        check(a,format);
        ui(()->{
            assertEquals(format,item.report.format);
            assertNotNull(format,item.report.thumbnail);
            assertNotNull(format,item.report.afterThumbnail);
            assertNotSame(item.report.thumbnail,item.report.afterThumbnail);
            int previews=0;
            for(int i=0;i<a.body.getChildCount();i++){
                if(a.body.getChildAt(i) instanceof ImageView image && image.getContentDescription()!=null)
                    previews++;
            }
            assertEquals(format,2,previews);
            assertTrue(item.verified());
            assertEquals(R.string.cleaned,MainActivity.cleanResult(item));
            assertEquals(R.string.verified,MainActivity.verificationResult(item));
            Map<String,Integer> states=a.fieldStates(item);
            for(Map.Entry<String,Integer> entry:states.entrySet()){
                TextView t=a.body.findViewWithTag(entry.getKey());
                assertNotNull(entry.getKey(),t);
                String shown=t.getText().toString();
                assertTrue(shown.contains(a.fieldLabel(entry.getKey())));
                assertTrue(shown.contains(a.getString(entry.getValue())));
                if(entry.getValue()==R.string.removed) assertTrue(a.fields(item.report).contains(entry.getKey()));
            }
            if("JPEG".equals(format)){
                assertEquals(6,item.report.orientation);
                for(String key:new String[]{"EXIF","GPS","EXIF 0x0112"})
                    assertEquals(key,Integer.valueOf(R.string.removed),states.get(key));
                for(String key:new String[]{"XMP","IPTC/APP13","Make","Model","Serial","DateTimeOriginal","Software"})
                    assertTrue(key,states.containsKey(key));
            }else if("PDF".equals(format)){
                assertEquals(Integer.valueOf(R.string.removed),states.get("Author"));
                assertEquals(Integer.valueOf(R.string.retained),states.get("PDF content"));
                assertFalse(states.containsKey("GPS"));
            }else assertEquals(Integer.valueOf(R.string.unsupported),states.get("IPTC/APP13"));
        });
    }
    private void outcome(MainActivity a,MainActivity.Item x,int status,String scenario) throws Exception {
        ui(()->a.compare(x));
        check(a,scenario);
        ui(()->{
            assertEquals(status,MainActivity.cleanResult(x));
            assertEquals(R.string.pending,MainActivity.verificationResult(x));
            assertFalse(a.fieldStates(x).containsValue(R.string.removed));
            assertFalse(a.fieldStates(x).containsValue(R.string.retained));
        });
    }

    @Test public void compareAllLocales() throws Exception {
        SharedPreferences prefs=ctx.getSharedPreferences("ui",0);
        String old=prefs.getString("locale",null);
        MixedBatchTest files=new MixedBatchTest();
        try{
            Uri jpg=files.document("6.jpg","image/jpeg","صورة-"+String.join("",Collections.nCopies(12,"long-name-"))+"123.jpg");
            Uri pdf=files.document("metadata.pdf","application/pdf","metadata.pdf");
            Uri png=files.document("other.png","image/png","test.png");
            Uri webp=files.document("other.webp","image/webp","test.webp");
            Uri bad=files.document(null,"image/jpeg","invalid.jpg");
            try(OutputStream out=files.cr.openOutputStream(bad,"wt")){out.write(new byte[24]);}
            Uri changing=files.document("6.jpg","image/jpeg","changing.jpg");
            String[] languages="wide".equals(profile)?new String[]{"ar","en"}:MainActivity.TAGS;
            for(String lang:languages){
                assertTrue(prefs.edit().putString("locale",lang).commit());
                MainActivity a=open(MainActivity.class);
                try{
                    Configuration config=a.getResources().getConfiguration();
                    assertEquals(lang,config.getLocales().get(0).getLanguage());
                    direction=Arrays.asList("ar","ur","fa").contains(lang)?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR;
                    boolean night=(ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
                    assertEquals(night,a.dark());
                    if(java.util.Arrays.asList("compact","enlarged","maximum").contains(profile)){
                        if(android.os.Build.VERSION.SDK_INT!=29) assertTrue(night);
                        assertTrue(config.fontScale>=("maximum".equals(profile)?2f:"enlarged".equals(profile)?1.5f:1.3f));
                        assertTrue(config.screenWidthDp<=380);
                    }
                    if("wide".equals(profile)){
                        assertFalse(night);
                        assertEquals(Configuration.ORIENTATION_LANDSCAPE,config.orientation);
                        assertTrue(config.screenWidthDp>=600);
                    }
                    prefix="ui-"+lang+"-"+(night?"night":"day")+("wide".equals(profile)?"-wide":"");
                    log.append(prefix).append(" width_dp=").append(config.screenWidthDp)
                       .append(" font=").append(config.fontScale).append(" density=").append(config.densityDpi)
                       .append(direction==View.LAYOUT_DIRECTION_RTL?" RTL":" LTR");
                    check(a,"home");
                    ui(()->{a.state.settings=true;a.render();});
                    check(a,"settings");
                    ui(a::home);
                    files.replace(changing,"6.jpg");
                    ui(()->a.showReview(Arrays.asList(jpg,pdf,png,webp,bad,jpg,changing)));
                    device.waitForWork(a);
                    check(a,"review");
                    List<MainActivity.Item> list=a.state.items;
                    assertEquals(R.string.unsupported,list.get(4).error);
                    outcome(a,list.get(0),R.string.not_cleaned,"before");
                    // Exercise the failure state on a previously inspected input.
                    MainActivity.Item failed=list.get(6);
                    files.replace(changing,"2.jpg");
                    // Changing the provider alone no longer changes the inspected bytes.
                    // Tamper with the test-only cache entry to exercise the digest guard.
                    try(java.io.FileOutputStream corrupt=new java.io.FileOutputStream(failed.report.staged,true)){
                        corrupt.write(42);
                    }
                    java.util.concurrent.CountDownLatch gate=DeviceTest.holdWorker(a);
                    try{
                        ui(()->{a.state.detail=null;a.process(true);a.cancelItem(list.get(5));});
                        check(a,"queue");
                    }finally{gate.countDown();}
                    device.waitForWork(a);
                    check(a,"results");
                    outcome(a,list.get(4),R.string.unsupported,"rejected");
                    outcome(a,list.get(5),R.string.cancelled,"cancelled");
                    outcome(a,failed,R.string.failed_state,"failed-ui");
                    checkReport(a,list.get(1),"PDF");
                    checkReport(a,list.get(2),"PNG");
                    checkReport(a,list.get(3),"WEBP");
                    checkReport(a,list.get(0),"JPEG");
                    shot("compare");
                    if("ar".equals(lang)||"en".equals(lang)){
                        ui(()->((ScrollView)a.body.getParent()).fullScroll(View.FOCUS_DOWN));
                        shot("fields");
                        AboutActivity about=open(AboutActivity.class);
                        try{check(about,"about");}finally{ui(about::finish);}
                    }
                    for(MainActivity.Item item:list) if(item.verified()) assertTrue(item.report.copy.delete());
                    log.append(" PASS\n");
                }finally{ui(a::finish);}
            }
            try(OutputStream out=ctx.openFileOutput("ui-audit.txt",0)){
                out.write(log.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }finally{
            prefs.edit().putString("locale",old).commit();
            files.fixture.cleanup();
        }
    }

    @Test public void appearanceAndArabicSurviveRelaunch() throws Exception {
        SharedPreferences prefs=ctx.getSharedPreferences("ui",0);
        String oldTheme=prefs.getString(Page.THEME_KEY,null);
        String oldLocale=prefs.getString("locale",null);
        boolean system=(ctx.getResources().getConfiguration().uiMode &
                Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        direction=View.LAYOUT_DIRECTION_RTL;
        try{
            for(String mode:new String[]{"dark","light","system","unknown"}){
                assertTrue(prefs.edit().putString("locale","ar").putString(Page.THEME_KEY,mode).commit());
                boolean expected=mode.equals("dark") || (!mode.equals("light") && system);
                MainActivity main=open(MainActivity.class);
                try{
                    assertEquals(expected,main.dark());
                    ui(()->{main.state.settings=true;main.render();});
                    check(main,"settings-"+mode);
                    AboutActivity about=open(AboutActivity.class);
                    try{
                        assertEquals(expected,about.dark());
                        check(about,"about-"+mode);
                    }finally{ui(about::finish);}
                }finally{ui(main::finish);}
            }
        }finally{
            prefs.edit().putString(Page.THEME_KEY,oldTheme).putString("locale",oldLocale).commit();
        }
    }
}
