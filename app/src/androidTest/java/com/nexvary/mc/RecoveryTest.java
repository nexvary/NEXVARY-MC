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
    @Test public void taskRecoveryRestoresOnlyPendingSlotsWithoutConsent() throws Exception {
        MainActivity.Session s=new MainActivity.Session();
        MainActivity.Item[] items=new MainActivity.Item[7];
        for(int i=0;i<items.length;i++){
            items[i]=new MainActivity.Item(Uri.parse("content://example/private-"+i));
            s.items.add(items[i]);
        }
        items[0].cancelled=true;
        items[1].excluded=true;
        items[2].report=new MetadataCleaner.Report();
        items[2].report.copy=new File(ctx.getCacheDir(),"never-opened");
        items[3].error=R.string.failed;
        items[4].report=new MetadataCleaner.Report();
        items[4].report.convert=true;
        items[4].report.deep=false;
        items[6].saved=true;
        s.items.add(new MainActivity.Item(Uri.parse("file:///private")));
        s.items.add(new MainActivity.Item(Uri.parse("content://com.nexvary.mc.copies/secret")));
        android.os.Bundle snapshot=new android.os.Bundle();
        PendingReview.save(snapshot,s);
        android.os.Parcel parcel=android.os.Parcel.obtain();
        File receipt=new File(ctx.getCacheDir(),"pending-"+snapshot.getString(PendingReview.KEY)+".idx");
        try{
            parcel.writeBundle(snapshot);
            parcel.setDataPosition(0);
            android.os.Bundle state=PendingReview.extract(parcel.readBundle(getClass().getClassLoader()));
            assertEquals(Arrays.asList(items[4].uri,items[5].uri),PendingReview.read(ctx,state));
            s.ticket.completed(ctx,items[5]);
            assertEquals(Collections.singletonList(items[4].uri),PendingReview.read(ctx,state));
            assertEquals(2,receipt.length());
            assertNull(new MainActivity.Item(PendingReview.read(ctx,state).get(0)).report);
            state.putLong("mc.created",0);
            assertTrue(PendingReview.read(ctx,state).isEmpty());
            s.items.clear();
            s.items.add(new MainActivity.Item(Uri.parse("content://example/"+new String(new char[32768]).replace('\0','x'))));
            android.os.Bundle oversize=new android.os.Bundle();
            PendingReview.save(oversize,s);
            assertNull(PendingReview.extract(oversize));
        }finally{
            parcel.recycle();
            s.worker.shutdown();
            java.nio.file.Files.deleteIfExists(receipt.toPath());
        }
    }

    @Test public void allDiagnosticClassesAreDistinctAndPrivate(){
        MetadataCleaner.Unsupported signed=new MetadataCleaner.Unsupported("PROTECTED");
        signed.signatureHint=true;
        Diagnostic d=new Diagnostic();
        for(Object[] row:new Object[][]{
                {"ANALYZE",new EOFException("private"),"CORRUPTED_FILE"},
                {"ANALYZE",new MetadataCleaner.Unsupported("COLOR"),"UNSUPPORTED_FEATURE"},
                {"ANALYZE",new MetadataCleaner.Unsupported("FORMAT"),"UNSUPPORTED_FORMAT"},
                {"ANALYZE",new MetadataCleaner.Unsupported("PROTECTED"),"ENCRYPTED_DOCUMENT"},
                {"ANALYZE",signed,"SIGNED_DOCUMENT"},
                {"ANALYZE",new OutOfMemoryError(),"INSUFFICIENT_MEMORY"},
                {"WRITE",new IOException(new ErrnoException("private",OsConstants.ENOSPC)),"INSUFFICIENT_STORAGE"},
                {"ANALYZE",new MetadataCleaner.Unsupported("PIXEL_LIMIT"),"PIXEL_LIMIT"},
                {"READ",new MetadataCleaner.Unsupported("FILE_SIZE_LIMIT"),"FILE_SIZE_LIMIT"},
                {"ANALYZE",new MetadataCleaner.Unsupported("PAGE_LIMIT"),"PAGE_LIMIT"},
                {"ANALYZE",new IOException("private"),"PARSER_FAILURE"},
                {"READ",new SecurityException("private"),"READ_PERMISSION_ERROR"},
                {"SAVE",new SecurityException("private"),"WRITE_PERMISSION_ERROR"},
                {"VERIFY",new EOFException("private"),"VERIFICATION_FAILED"},
                {"CLEAN",new InterruptedIOException("private"),"CANCELLED"}}){
            d.phase=(String)row[0];
            d.fail((Throwable)row[1],null);
            assertEquals(row[2],d.category);
            assertFalse(d.report.contains("private"));
            assertFalse(d.code.contains("PDF-003"));
        }
    }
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
