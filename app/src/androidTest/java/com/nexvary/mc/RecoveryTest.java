package com.nexvary.mc;

import static org.junit.Assert.*;
import android.app.Instrumentation;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.OsConstants;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;

public class RecoveryTest {
    @Test public void pngCrcIsDamageNotAnUnsupportedFeature() throws IOException {
        File sample=File.createTempFile("crc-",".png",ctx.getCacheDir());
        try(InputStream in=inst.getContext().getAssets().open("other.png")){
            java.nio.file.Files.copy(in,sample.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            try(RandomAccessFile f=new RandomAccessFile(sample,"rw")){
                f.seek(29);
                int value=f.readUnsignedByte();
                f.seek(29);
                f.writeByte(value^1);
            }
            Diagnostic issue=new Diagnostic();
            MetadataCleaner.Report report=new MetadataCleaner.Report();
            try{MetadataCleaner.inspectSnapshot(sample,report,issue);fail("Accepted broken CRC");}
            catch(MetadataCleaner.CorruptImage bad){issue.fail(bad,report);}
            assertEquals("CORRUPTED_FILE",issue.category);
            assertEquals("MC-DATA-001",issue.code);
            assertEquals(R.string.bad_data,issue.hint);
            assertFalse(issue.report.contains(sample.getName()));
        }finally{java.nio.file.Files.deleteIfExists(sample.toPath());}
    }
    final Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    final Context ctx=inst.getTargetContext();

    @Test public void lowSpaceAndWriteFailure() throws Exception {
        DeviceTest fixture=new DeviceTest();
        try{
            Uri u=fixture.input("6.jpg");
            MetadataCleaner.Report r=MetadataCleaner.preview(ctx,u);
            File temp=ctx.getCacheDir();
            Set<String> before=new HashSet<>(Arrays.asList(temp.list()));
            Context full=new ContextWrapper(ctx){
                int calls;
                @Override public File getCacheDir(){
                    if(++calls==2) throw new IllegalStateException(new ErrnoException("write",OsConstants.ENOSPC));
                    return temp;
                }
            };
            try{MetadataCleaner.clean(full,u,r);fail("published after simulated ENOSPC");}
            catch(IllegalStateException e){assertTrue(e.getCause() instanceof ErrnoException);}
            for(String name:temp.list())
                if(name.endsWith(".tmp")) assertTrue(before.contains(name));
            assertArrayEquals(r.hash,MetadataCleaner.preview(ctx,u).hash);
            try(InputStream in=inst.getContext().getAssets().open("6.jpg");
                OutputStream sink=new OutputStream(){
                    int left=24;
                    @Override public void write(int b) throws IOException {
                        if(--left==0) throw new IOException(new ErrnoException("write",OsConstants.ENOSPC));
                    }
                }){
                try{Jpeg.scan(in,sink);fail("write error suppressed");}
                catch(IOException expected){assertEquals(OsConstants.ENOSPC,((ErrnoException)expected.getCause()).errno);}
            }
        }finally{fixture.cleanup();}
    }

    private boolean shellCanRead(Uri uri) throws Exception {
        try(ParcelFileDescriptor fd=inst.getUiAutomation().executeShellCommand("content read --uri "+uri);
            InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){
            byte[] data=new byte[4096];
            int count=0,n;
            while(count<data.length && (n=in.read(data,count,data.length-count))>0) count+=n;
            return count>=4 && data[0]==-1 && data[1]==-40 && data[count-2]==-1 && data[count-1]==-39;
        }
    }
    @Test public void receiverGrantAndRevocation() throws Exception {
        DeviceTest fixture=new DeviceTest();
        try{
            Uri source=fixture.input("6.jpg");
            File copy=MetadataCleaner.clean(ctx,source,MetadataCleaner.preview(ctx,source));
            Uri uri=androidx.core.content.FileProvider.getUriForFile(ctx,"com.nexvary.mc.copies",copy);
            assertFalse(shellCanRead(uri));
            ctx.grantUriPermission("com.android.shell",uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try{assertTrue(shellCanRead(uri));}
            finally{ctx.revokeUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            assertFalse(shellCanRead(uri));
            assertTrue(copy.delete());
        }finally{fixture.cleanup();}
    }

    @Test public void rotateDuringBatch() throws Exception {
        DeviceTest fixture=new DeviceTest();
        MainActivity first=(MainActivity)inst.startActivitySync(new Intent(ctx,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        MainActivity.Session session=first.state;
        CountDownLatch start=new CountDownLatch(1);
        try{
            Uri uri=fixture.input("2.jpg");
            session.worker.execute(()->{
                try{start.await(60,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
            });
            inst.runOnMainSync(()->{
                first.showReview(Collections.nCopies(4,uri));
                first.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            });
            long until=SystemClock.elapsedRealtime()+45000;
            MainActivity[] active={null};
            while(SystemClock.elapsedRealtime()<until){
                inst.runOnMainSync(()->active[0]=session.owner);
                if(active[0]!=null && active[0]!=first) break;
                Thread.sleep(200);
            }
            assertNotNull(active[0]);
            assertNotSame(first,active[0]);
            start.countDown();
            fixture.waitForWork(active[0]);
            assertEquals(4,session.items.size());
            for(MainActivity.Item item:session.items) assertNotNull(item.report);
        }finally{
            start.countDown();
            inst.runOnMainSync(()->{if(session.owner!=null) session.owner.finish();});
            fixture.cleanup();
        }
    }
}
