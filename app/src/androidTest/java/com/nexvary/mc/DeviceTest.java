package com.nexvary.mc;

import static org.junit.Assert.*;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.*;

public class DeviceTest {
    final Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    final Context ctx=inst.getTargetContext();
    final ContentResolver cr=ctx.getContentResolver();
    final List<Uri> temp=new ArrayList<>();

    @After public void cleanup(){
        for(Uri u:temp) cr.delete(u,null,null);
    }
    Uri input(String name) throws Exception {
        ContentValues values=new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME,"sample-"+UUID.randomUUID()+".jpg");
        values.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");
        Uri uri=cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
        temp.add(uri);
        try(InputStream in=inst.getContext().getAssets().open(name);OutputStream out=cr.openOutputStream(uri)){
            byte[] bytes=new byte[8192];
            for(int n;(n=in.read(bytes))!=-1;) out.write(bytes,0,n);
        }
        return uri;
    }
    @Test public void orientationsAndFormats() throws Exception {
        String[] corners={"BRGR","RBRG","GRBR","RGRB","BRGR","RBRG","GRBR","RGRB"};
        for(int i=1;i<=8;i++){
            Uri uri=input(i+".jpg");
            MetadataCleaner.Report r=MetadataCleaner.preview(ctx,uri);
            assertTrue(r.fields.containsAll(Arrays.asList("EXIF","GPS","ICC")));
            File f=MetadataCleaner.clean(ctx,uri,r);
            assertTrue(MetadataCleaner.inspect(f).isEmpty());
            Bitmap b=BitmapFactory.decodeFile(f.getPath());
            int w=b.getWidth(),h=b.getHeight();
            assertEquals(i>4?64:96,w);
            assertEquals(i>4?96:64,h);
            String actual="";
            for(int[] xy:new int[][]{{8,8},{w-9,8},{w-9,h-9},{8,h-9}}){
                int pixel=b.getPixel(xy[0],xy[1]);
                actual+=Color.blue(pixel)>200?"B":Color.red(pixel)>200?"R":Color.green(pixel)>100?"G":"?";
            }
            assertEquals("orientation "+i,corners[i-1],actual);
            b.recycle();
            assertTrue(f.delete());
        }
        for(String other:new String[]{"other.png","other.webp"}){
            Uri u=input(other);
            try{MetadataCleaner.preview(ctx,u);fail();}catch(MetadataCleaner.Unsupported expected){}
        }
    }
    @Test public void batchAndChangedSource() throws Exception {
        // Reuse the identical URI/name. No filename or clock participates in reservation.
        Uri u=input("1.jpg");
        MetadataCleaner.Report stale=MetadataCleaner.preview(ctx,u);
        Map<File,Integer> expected=new HashMap<>();
        Bitmap bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888);
        for(int i=0;i<100;i++){
            int color=Color.rgb(25*(i%10),25*(i/10),100);
            bitmap.eraseColor(color);
            try(OutputStream out=cr.openOutputStream(u,"wt")){
                assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG,99,out));
            }
            MetadataCleaner.Report r=MetadataCleaner.preview(ctx,u);
            File file=MetadataCleaner.clean(ctx,u,r);
            assertArrayEquals(r.hash,MetadataCleaner.preview(ctx,u).hash);
            expected.put(file,color);
        }
        bitmap.recycle();
        assertEquals(100,expected.size());
        for(Map.Entry<File,Integer> pair:expected.entrySet()){
            Bitmap result=BitmapFactory.decodeFile(pair.getKey().getPath());
            int actual=result.getPixel(8,8),color=pair.getValue();
            assertTrue(Math.abs(Color.red(actual)-Color.red(color))<8);
            assertTrue(Math.abs(Color.green(actual)-Color.green(color))<8);
            assertTrue(Math.abs(Color.blue(actual)-Color.blue(color))<8);
            result.recycle();
            assertTrue(pair.getKey().delete());
        }
        try{MetadataCleaner.clean(ctx,u,stale);fail();}catch(IOException expectedFailure){}
        try(OutputStream out=cr.openOutputStream(u,"wt")){
            out.write(new byte[]{-1,-40,-1,-31,0,20,1});
        }
        try{MetadataCleaner.preview(ctx,u);fail();}catch(IOException expectedFailure){}
    }

    void waitForWork(MainActivity a) throws Exception {
        long end=SystemClock.elapsedRealtime()+120000;
        while(SystemClock.elapsedRealtime()<end){
            boolean[] busy={true};
            inst.runOnMainSync(()->busy[0]=a.state.busy);
            if(!busy[0]) return;
            Thread.sleep(250);
        }
        fail("Timed out");
    }
    void shot(String label) throws Exception {
        inst.waitForIdleSync();
        Thread.sleep(1400);
        Bitmap bitmap=inst.getUiAutomation().takeScreenshot();
        assertNotNull(bitmap);
        try(FileOutputStream file=ctx.openFileOutput(label+".png",0)){
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,file));
        }
        bitmap.recycle();
    }
    @Test public void screens() throws Exception {
        Uri jpeg=input("6.jpg"),png=input("other.png");
        for(String lang:new String[]{"en","ar"}){
            ctx.getSharedPreferences("ui",0).edit().putString("locale",lang).commit();
            MainActivity a=(MainActivity)inst.startActivitySync(new Intent(ctx,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            shot(lang+"-home");
            AboutActivity about=(AboutActivity)inst.startActivitySync(new Intent(ctx,AboutActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            assertEquals(12,about.body.getChildCount());
            shot(lang+"-about");
            inst.runOnMainSync(about::finish);
            inst.runOnMainSync(()->a.receive(new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM,jpeg)));
            waitForWork(a);
            shot(lang+"-review");
            inst.runOnMainSync(()->a.process(true));
            waitForWork(a);
            MainActivity.Item item=a.state.items.get(0);
            assertNotNull(item.report.copy);
            shot(lang+"-results");
            inst.runOnMainSync(()->a.save(item));
            waitForWork(a);
            assertTrue(item.saved);
            shot(lang+"-saved");
            inst.runOnMainSync(()->a.receive(new Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM,new ArrayList<>(Arrays.asList(png,jpeg)))));
            waitForWork(a);
            assertEquals(R.string.unsupported,a.state.items.get(0).error);
            shot(lang+"-mixed");
            inst.runOnMainSync(a::finish);
        }
    }
}
