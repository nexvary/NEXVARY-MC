package com.nexvary.mc;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.os.Process;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import androidx.core.content.ContextCompat;
import static org.junit.Assert.*;

/** Only invoked from tools/share-test.sh once both independent fixture packages are installed. */
final class CrossUidShare {
    final DeviceTest fixture=new DeviceTest();
    final Instrumentation inst=fixture.inst;
    final Context ctx=fixture.ctx;
    final int read=Intent.FLAG_GRANT_READ_URI_PERMISSION;

    void run() throws Exception {
        ctx.deleteFile("share-report.txt");
        scenario(false);
        scenario(true);
        try(PrintWriter out=new PrintWriter(ctx.openFileOutput("share-report.txt",0))){
            out.println("PASS cross-UID single and mixed delivery, payload digests, expiring URI grants");
        }
    }

    void expires(Uri uri,int pid,int uid) throws Exception {
        long end=SystemClock.elapsedRealtime()+15000;
        while(ctx.checkUriPermission(uri,pid,uid,read)==PackageManager.PERMISSION_GRANTED){
            assertTrue("temporary grant survived activity completion",SystemClock.elapsedRealtime()<end);
            Thread.sleep(150);
        }
    }

    MainActivity receive(boolean mixed) throws Exception {
        Instrumentation.ActivityMonitor watcher=inst.addMonitor(MainActivity.class.getName(),null,false);
        try{
            String launch="am start -W -n lab.mc.sender/.Send --ez mixed "+mixed;
            try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(
                    inst.getUiAutomation().executeShellCommand(launch))){
                byte[] buffer=new byte[4096];
                while(in.read(buffer)!=-1){/* consume only shell status */}
            }
            MainActivity a=(MainActivity)inst.waitForMonitorWithTimeout(watcher,45000);
            assertNotNull("Sender could not route the public action",a);
            fixture.waitForWork(a);
            return a;
        }finally{inst.removeMonitor(watcher);}
    }

    void scenario(boolean mixed) throws Exception {
        MainActivity a=receive(mixed);
        Uri first=a.state.items.get(0).uri;
        try{
            String action=mixed?Intent.ACTION_SEND_MULTIPLE:Intent.ACTION_SEND;
            assertEquals(action,a.getIntent().getAction());
            List<MainActivity.Item> items=a.state.items;
            assertEquals(mixed?10:1,items.size());
            assertEquals("lab.mc.sender",first.getAuthority());
            int pid=Process.myPid(), uid=Process.myUid();
            assertEquals(PackageManager.PERMISSION_GRANTED,ctx.checkUriPermission(first,pid,uid,read));
            assertEquals(PackageManager.PERMISSION_DENIED,ctx.checkUriPermission(first,pid,uid,
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
            Uri unrelated=Uri.parse("content://lab.mc.sender/not-selected");
            assertEquals(PackageManager.PERMISSION_DENIED,ctx.checkUriPermission(unrelated,pid,uid,read));
            if(mixed){
                for(int index:new int[]{2,4,6}) assertTrue("accepted invalid source",items.get(index).error!=0);
                MainActivity.Item pipe=items.get(1);
                assertTrue(pipe.name.isEmpty());
                assertTrue(a.title(pipe).contains("PNG"));
                assertEquals("PNG",pipe.report.format);
                assertTrue(pipe.report.size>0);
                assertTrue(pipe.report.staged.isFile());
                try(java.io.InputStream again=ctx.getContentResolver().openInputStream(pipe.uri)){
                    fail("second access to a one-shot URI");
                }catch(java.io.FileNotFoundException expected){ /* single use */ }
                assertTrue(items.get(3).name.contains("…"));
                assertEquals("WEBP",items.get(3).report.format);
                assertTrue(items.get(3).report.size>0);
                assertTrue(items.get(7).duplicate);
                MainActivity.Item heif=items.get(8);
                if(heif.report!=null){
                    assertEquals("HEIF",heif.report.format);
                    assertFalse(heif.report.convert);
                    heif.report.convert=true; // explicit test-user conversion choice
                }else assertTrue("unclassified HEIF",heif.error!=0);
            }
            CountDownLatch gate=DeviceTest.holdWorker(a);
            try{
                inst.runOnMainSync(()->{
                    a.process(true);
                    if(mixed) a.cancelItem(items.get(9));
                });
            }finally{gate.countDown();}
            fixture.waitForWork(a);
            if(mixed) assertNull(items.get(1).report.staged);
            if(mixed) assertEquals(R.string.cancel,items.get(9).error);
            List<File> copies=new ArrayList<>();
            for(int i=0;i<items.size();i++){
                MainActivity.Item item=items.get(i);
                boolean expected=i==0||i==1||i==3||i==5||i==7||(i==8&&item.report!=null);
                assertEquals("eligibility at "+i,expected,item.verified());
                if(expected) copies.add(item.report.copy);
            }
            Intent send=payload(a,mixed);
            assertEquals(action,send.getAction());
            assertEquals(copies.size(),send.getClipData().getItemCount());
            Intent response=deliver(a,send);
            assertNull(response.getStringExtra("error"));
            assertEquals(copies.size(),response.getIntExtra("count",-1));
            int receiverUid=response.getIntExtra("uid",-1),receiverPid=response.getIntExtra("pid",-1);
            assertTrue(receiverUid>0 && receiverPid>0 && receiverUid!=uid);
            for(int i=0;i<copies.size();i++){
                assertArrayEquals(MetadataCleaner.digest(copies.get(i)),response.getByteArrayExtra("sha"+i));
                expires(send.getClipData().getItemAt(i).getUri(),receiverPid,receiverUid);
            }
        }finally{inst.runOnMainSync(a::finish);}
        expires(first,Process.myPid(),Process.myUid());
    }

    Intent payload(MainActivity a,boolean mixed){
        List<Intent> sent=new ArrayList<>();
        Instrumentation.ActivityMonitor monitor=new Instrumentation.ActivityMonitor(){
            @Override public Instrumentation.ActivityResult onStartActivity(Intent i){
                sent.add(i);
                return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null);
            }
        };
        inst.addMonitor(monitor);
        try{
            inst.runOnMainSync(()->{
                if(mixed) a.shareAll();
                else a.share(a.state.items.get(0).report.copy);
            });
        }finally{inst.removeMonitor(monitor);}
        assertEquals(1,sent.size());
        assertEquals(Intent.ACTION_CHOOSER,sent.get(0).getAction());
        return sent.get(0).getParcelableExtra(Intent.EXTRA_INTENT);
    }

    Intent deliver(MainActivity a,Intent send) throws Exception {
        BlockingQueue<Intent> replies=new ArrayBlockingQueue<>(1);
        BroadcastReceiver receiver=new BroadcastReceiver(){
            @Override public void onReceive(Context c,Intent i){replies.offer(i);}
        };
        IntentFilter filter=new IntentFilter("lab.mc.RESULT");
        ContextCompat.registerReceiver(ctx,receiver,filter,ContextCompat.RECEIVER_EXPORTED);
        try{
            // Resolve the exact chooser payload to the test recipient without relying on OEM picker UI.
            inst.runOnMainSync(()->a.startActivity(send.setPackage("lab.mc.receiver")));
            Intent result=replies.poll(45,TimeUnit.SECONDS);
            assertNotNull("Receiver did not return a verdict",result);
            return result;
        }finally{ctx.unregisterReceiver(receiver);}
    }
}
