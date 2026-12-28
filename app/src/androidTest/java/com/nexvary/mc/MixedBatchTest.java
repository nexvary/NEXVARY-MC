package com.nexvary.mc;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.provider.MediaStore;
import android.os.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.security.MessageDigest;
import org.junit.*;
import static org.junit.Assert.*;

public class MixedBatchTest {
    final DeviceTest fixture=new DeviceTest();
    final Instrumentation inst=fixture.inst;
    final Context ctx=fixture.ctx;
    final ContentResolver cr=fixture.cr;
    MainActivity activity;

    @After public void cleanup(){
        if(activity!=null) inst.runOnMainSync(activity::finish);
        fixture.cleanup();
    }

    Uri document(String asset,String mime,String name) throws IOException {
        ContentValues v=new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
        v.put(MediaStore.MediaColumns.MIME_TYPE,mime);
        Uri uri=Objects.requireNonNull(cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v));
        fixture.temp.add(uri);
        replace(uri,asset);
        return uri;
    }
    void replace(Uri uri,String asset) throws IOException {
        try(OutputStream out=cr.openOutputStream(uri,"wt")){
            if(asset==null){out.write(new byte[]{0,1,2,3,4});return;}
            try(InputStream in=inst.getContext().getAssets().open(asset)){
                byte[] buffer=new byte[8192];
                for(int n;(n=in.read(buffer))!=-1;) out.write(buffer,0,n);
            }
        }
    }
    byte[] hash(Uri uri) throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=cr.openInputStream(uri)){
            byte[] block=new byte[8192];
            for(int n;(n=in.read(block))!=-1;) digest.update(block,0,n);
        }
        return digest.digest();
    }

    @Test public void tiffViaProvider() throws Exception {
        for(String name:new String[]{"L.tiff","RGB.tiff","strips.tiff"}){
            Uri uri=document("tiff/"+name,"image/tiff",name);
            byte[] before=hash(uri);
            MetadataCleaner.Report r=MetadataCleaner.preview(ctx,uri);
            assertEquals("TIFF",r.format);
            assertTrue(r.fields.contains("Author"));
            File output=MetadataCleaner.clean(ctx,uri,r);
            try{
                assertEquals("image/tiff",MainActivity.mime(output));
                MetadataCleaner.Report after=new MetadataCleaner.Report();
                Tiff.inspect(output,after);
                assertEquals(r.orientation,after.orientation);
                assertTrue(after.fields.isEmpty());
                assertArrayEquals(before,hash(uri));
                Uri copy=androidx.core.content.FileProvider.getUriForFile(ctx,"com.nexvary.mc.copies",output);
                assertArrayEquals(MetadataCleaner.digest(output),hash(copy));
            }finally{java.nio.file.Files.delete(output.toPath());}
        }
    }

    @Test public void animatedCopiesAndFailureOnlyRetry() throws Exception {
        Intent multiple=new Intent(ctx,MainActivity.class).setAction(Intent.ACTION_SEND_MULTIPLE)
                .setType("*/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ArrayList<Uri> inputs=new ArrayList<>();
        List<byte[]> hashes=new ArrayList<>();
        for(String name:new String[]{"motion.gif","motion.png","poster.png","motion.webp","lossy.webp","exif.webp","still.gif"}){
            Uri uri=document("motion/"+name,"image/"+name.substring(name.lastIndexOf('.')+1),name);
            inputs.add(uri);
            hashes.add(hash(uri));
        }
        Uri damaged=document(null,"image/gif","broken.gif");
        inputs.add(damaged);
        multiple.putParcelableArrayListExtra(Intent.EXTRA_STREAM,inputs);
        activity=(MainActivity)inst.startActivitySync(multiple);
        fixture.waitForWork(activity);
        List<MainActivity.Item> items=activity.state.items;
        assertEquals(8,items.size());
        assertTrue(items.get(7).error!=0);
        CountDownLatch gate=DeviceTest.holdWorker(activity);
        try {
            inst.runOnMainSync(()->{activity.process(true);activity.state.pause(true);});
        } finally { gate.countDown(); }
        Thread.sleep(400);
        assertTrue(activity.state.paused);
        for(MainActivity.Item item:items) assertFalse(item.verified());
        inst.runOnMainSync(()->activity.state.pause(false));
        fixture.waitForWork(activity);
        List<File> successes=new ArrayList<>();
        for(int i=0;i<7;i++){
            MainActivity.Item item=items.get(i);
            assertTrue(i+" "+item.issue.report,item.verified());
            File result=item.report.copy;
            successes.add(result);
            assertEquals(i==2?3:i==6?1:4,item.report.frames);
            assertFalse(new String(java.nio.file.Files.readAllBytes(result.toPath()),
                    java.nio.charset.StandardCharsets.ISO_8859_1).contains("SyntheticPrivate"));
            assertArrayEquals(hashes.get(i),hash(inputs.get(i)));
        }
        replace(damaged,"motion/still.gif");
        inst.runOnMainSync(activity::retryFailed);
        fixture.waitForWork(activity);
        assertTrue(items.get(7).verified());
        for(int i=0;i<7;i++) assertSame(successes.get(i),items.get(i).report.copy);
        items.get(0).saveFailed=true;
        items.get(1).saveFailed=true;
        items.get(1).customTarget=true;
        inst.runOnMainSync(()->activity.saveCopies(null,true));
        fixture.waitForWork(activity);
        assertTrue(items.get(0).saved);
        assertFalse(items.get(0).saveFailed);
        for(int i=1;i<8;i++) assertFalse(items.get(i).saved);
        inst.runOnMainSync(activity::clear);
        fixture.waitForWork(activity);
    }

    @Test public void manifestAndRouting() throws Exception {
        if("true".equals(androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("lab")))
            new CrossUidShare().run();
        PackageManager pm=ctx.getPackageManager();
        PackageInfo pkg=pm.getPackageInfo(ctx.getPackageName(),PackageManager.GET_PERMISSIONS);
        assertEquals(0,pkg.applicationInfo.flags & (ApplicationInfo.FLAG_ALLOW_BACKUP |
                ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC));
        List<String> permissions=pkg.requestedPermissions==null?
            Collections.emptyList():Arrays.asList(pkg.requestedPermissions);
        for(String p:new String[]{"INTERNET","READ_MEDIA_IMAGES","MANAGE_EXTERNAL_STORAGE",
                "READ_EXTERNAL_STORAGE","WRITE_EXTERNAL_STORAGE"})
            assertFalse(p,permissions.contains("android.permission."+p));
        ProviderInfo provider=pm.resolveContentProvider("com.nexvary.mc.copies",0);
        assertNotNull(provider);
        assertFalse(provider.exported);
        assertTrue(provider.grantUriPermissions);
        for(String action:new String[]{Intent.ACTION_SEND,Intent.ACTION_SEND_MULTIPLE})
            for(String mime:new String[]{"image/jpeg","image/png","image/webp","image/gif","image/apng",
                    "image/heic","image/heif","application/pdf"}){
                Intent intent=new Intent(action).setType(mime).setPackage(ctx.getPackageName());
                ResolveInfo match=pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY);
                assertNotNull(action+" "+mime,match);
                assertEquals(MainActivity.class.getName(),match.activityInfo.name);
            }
    }

    @Test public void boundedSnapshotAndUntrustedUris() throws Exception {
        Uri source=fixture.input("1.jpg");
        for(Uri unsafe:new Uri[]{Uri.fromFile(ctx.getCacheDir()),
                Uri.parse("content://com.nexvary.mc.copies/verified/self.jpg")}){
            try{MetadataCleaner.snapshot(ctx,unsafe);fail("unexpected URI accepted");}
            catch(MetadataCleaner.Unsupported expected){}
        }
        // Exercise the transport limit without trying to decode padding as an image.
        byte[] block=new byte[65536];
        block[0]=(byte)255;block[1]=(byte)216;block[2]=(byte)255;
        for(int extra=0;extra<=1;extra++){
            try(OutputStream out=cr.openOutputStream(source,"wt")){
                for(int left=24*1024*1024+extra;left>0;left-=block.length)
                    out.write(block,0,Math.min(left,block.length));
            }
            File staged=MetadataCleaner.snapshot(ctx,source);
            try{assertEquals(24*1024*1024+extra,staged.length());}
            finally{assertTrue(staged.delete());}
        }
        for(String file:Objects.requireNonNull(ctx.getCacheDir().list()))
            assertFalse(file.startsWith("input-") && file.endsWith(".tmp"));
    }

    @Test public void exportNeverOverwritesExistingDocuments() throws Exception {
        Uri input=fixture.input("1.jpg"), occupied=fixture.input("6.jpg");
        byte[] before=hash(input), sentinel=hash(occupied);
        activity=(MainActivity)inst.startActivitySync(new Intent(ctx,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        inst.runOnMainSync(()->activity.receive(new Intent(Intent.ACTION_SEND)
                .setType("image/jpeg").putExtra(Intent.EXTRA_STREAM,input)));
        fixture.waitForWork(activity);
        inst.runOnMainSync(()->activity.process(true));
        fixture.waitForWork(activity);
        MainActivity.Item item=activity.state.items.get(0);
        assertTrue(item.verified());
        for(Uri target:Arrays.asList(input,occupied)){
            inst.runOnMainSync(()->activity.exportCopy(item,target));
            fixture.waitForWork(activity);
            assertTrue(item.saveFailed);
            assertTrue(item.verified());
        }
        assertArrayEquals(before,hash(input));
        assertArrayEquals(sentinel,hash(occupied));
    }

    @Test public void limitAndPermissionDiagnostics(){
        for(String key:new String[]{"FILE_SIZE_LIMIT","PIXEL_LIMIT","PAGE_LIMIT","FRAME_LIMIT"}){
            Diagnostic d=new Diagnostic();
            d.phase=key.equals("FILE_SIZE_LIMIT")?"READ":"ANALYZE";
            d.fail(new MetadataCleaner.Unsupported(key,987654,"B"),null);
            assertEquals(key,d.category);
            assertEquals(987654,d.bound);
            assertFalse(d.report.contains("987654"));
            assertNotEquals("MC-READ-001",d.code);
        }
        for(String phase:new String[]{"SAVE","WRITE","READ"}){
            Diagnostic d=new Diagnostic();
            d.phase=phase;
            d.fail(new SecurityException("private path"),null);
            assertEquals(phase.equals("READ")?"READ_PERMISSION_ERROR":"WRITE_PERMISSION_ERROR",d.category);
            assertEquals(phase.equals("READ")?R.string.access_again:R.string.write_help,d.hint);
            assertFalse(d.report.contains("private path"));
        }
    }

    private MainActivity rotated(MainActivity.Session session,int orientation) throws Exception {
        MainActivity[] found=new MainActivity[1];
        for(int i=0;i<120;i++){
            inst.runOnMainSync(()->{
                MainActivity owner=session.owner;
                if(owner!=null && !owner.isDestroyed() &&
                        owner.getResources().getConfiguration().orientation==orientation) found[0]=owner;
            });
            if(found[0]!=null) return found[0];
            Thread.sleep(100);
        }
        throw new AssertionError("activity did not rotate");
    }

    @Test public void rotationAndBackgroundDuringPausedClean() throws Exception {
        Uri input=fixture.input("1.jpg");
        byte[] initial=hash(input);
        activity=(MainActivity)inst.startActivitySync(new Intent(ctx,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        inst.runOnMainSync(()->activity.showReview(Collections.singletonList(input)));
        fixture.waitForWork(activity);
        MainActivity.Session session=activity.state;
        MainActivity.Item item=session.items.get(0);
        assertNotNull(item.report);
        CountDownLatch gate=DeviceTest.holdWorker(activity);
        UiAutomation ui=inst.getUiAutomation();
        int start=activity.getResources().getConfiguration().orientation;
        int portrait=android.content.res.Configuration.ORIENTATION_PORTRAIT;
        int landscape=android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        try{
            inst.runOnMainSync(()->{activity.process(true); session.pause(true);});
            gate.countDown();
            assertTrue(ui.setRotation(start==portrait?UiAutomation.ROTATION_FREEZE_90:UiAutomation.ROTATION_FREEZE_0));
            activity=rotated(session,start==portrait?landscape:portrait);
            assertSame(session,activity.state);
            assertTrue(session.paused && session.busy);
            Activity about=inst.startActivitySync(new Intent(ctx,AboutActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            try{
                assertFalse(item.verified());
                inst.runOnMainSync(()->session.pause(false));
                fixture.waitForWork(activity);
                assertTrue(item.issue.report,item.verified());
            }finally{inst.runOnMainSync(about::finish);}
            assertTrue(ui.setRotation(start==portrait?UiAutomation.ROTATION_FREEZE_0:UiAutomation.ROTATION_FREEZE_90));
            activity=rotated(session,start);
            assertSame(item,activity.state.items.get(0));
            assertTrue(item.verified() && item.report.copy.isFile());
            assertArrayEquals(initial,hash(input));
            java.nio.file.Files.delete(item.report.copy.toPath());
        }finally{
            gate.countDown();
            session.pause(false);
            ui.setRotation(UiAutomation.ROTATION_UNFREEZE);
        }
    }

    @Test public void safeDiagnosticStages() {
        Set<String> codes=new HashSet<>();
        for(String phase:new String[]{"RECEIVE","OPEN","READ","WRITE","DETECT","VALIDATE",
                "ANALYZE","CLEAN","ENCODE","VERIFY","SAVE","OPEN_OUTPUT"}){
            Diagnostic d=new Diagnostic();
            d.phase=phase;
            d.fail(new IOException("content://private/name.jpg"),null);
            assertTrue(codes.add(d.code));
            assertFalse(d.report.contains("private"));
            assertTrue(d.report.contains(phase));
        }
    }

    @Test public void fullQueueProducesDistinctCopies() throws Exception {
        Uri source=fixture.input("1.jpg");
        byte[] original=hash(source);
        activity=(MainActivity)inst.startActivitySync(new Intent(ctx,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        long start=SystemClock.elapsedRealtime();
        // Duplicate warnings must not silently discard user selections.
        inst.runOnMainSync(()->activity.receive(new Intent(Intent.ACTION_SEND_MULTIPLE)
                .setType("image/jpeg").putParcelableArrayListExtra(Intent.EXTRA_STREAM,
                        new ArrayList<>(Collections.nCopies(100,source)))));
        fixture.waitForWork(activity);
        assertEquals(100,activity.state.items.size());
        inst.runOnMainSync(()->activity.process(true));
        fixture.waitForWork(activity);
        long elapsed=SystemClock.elapsedRealtime()-start;
        Set<File> copies=new HashSet<>();
        for(MainActivity.Item item:activity.state.items){
            assertEquals(0,item.error);
            assertNotNull(item.report.copy);
            assertTrue(item.report.copy.isFile());
            assertTrue(MetadataCleaner.inspect(item.report.copy).isEmpty());
            copies.add(item.report.copy);
        }
        assertEquals(100,copies.size());
        assertArrayEquals(original,hash(source));
        try(PrintWriter report=new PrintWriter(ctx.openFileOutput("queue100.txt",0))){
            report.println("fixture=100 selections of one 96x64 baseline JPEG URI through ACTION_SEND_MULTIPLE");
            report.println("inspection_and_cleaning_elapsed_ms="+elapsed);
            report.println("distinct_copies="+copies.size());
        }
        inst.runOnMainSync(activity::clear);
        fixture.waitForWork(activity);
        for(File f:copies) assertFalse(f.exists());
    }

    @Test public void textClipFallbackAndReselection() throws Exception {
        Uri damaged=document(null,"image/jpeg","MC-private-test.jpg");
        Uri valid=document("other.png","image/png","replacement.png");
        Intent intent=new Intent(ctx,MainActivity.class).setAction(Intent.ACTION_SEND)
                .setType("image/jpeg").putExtra(Intent.EXTRA_STREAM,damaged)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.setClipData(ClipData.newPlainText("note","caption"));
        activity=(MainActivity)inst.startActivitySync(intent);
        fixture.waitForWork(activity);
        MainActivity.Item rejected=activity.state.items.get(0);
        assertEquals(damaged,rejected.uri);
        assertTrue(rejected.name.contains("MC-private"));
        assertNull(rejected.report);
        assertEquals(5,rejected.probe.size);
        assertEquals("MC-FMT-004",rejected.issue.code);
        assertFalse(rejected.issue.report.contains("MC-private"));
        assertFalse(rejected.issue.report.contains("content:"));
        inst.runOnMainSync(()->{
            activity.state.replacing=rejected;
            activity.onActivityResult(101,Activity.RESULT_OK,new Intent().setData(valid));
        });
        fixture.waitForWork(activity);
        assertEquals("PNG",activity.state.items.get(0).report.format);
        assertFalse(activity.state.items.get(0).verified());
    }

    @Test public void clipDataBatchRecoveryAndShare() throws Exception {
        String repeated="تجربة-"+UUID.randomUUID()+".jpg";
        Uri jpeg=document("1.jpg","image/jpeg",repeated);
        Uri damaged=document(null,"image/jpeg",repeated);
        Uri png=document("other.png","image/png",String.join("",Collections.nCopies(20,"صورة"))+".png");
        Uri webp=document("other.webp","image/webp","synthetic.webp");
        Uri pdf=document("metadata.pdf","application/pdf","synthetic.pdf");
        // Intentionally mislabel a HEIF image to test signature-based dispatch.
        Uri heif=document(null,"image/jpeg","mislabeled.jpg");
        try(InputStream input=Base64.getMimeDecoder().wrap(inst.getContext().getAssets().open("heif.b64"));
            OutputStream output=cr.openOutputStream(heif,"wt")){
            byte[] buf=new byte[4096];
            for(int n;(n=input.read(buf))!=-1;) output.write(buf,0,n);
        }
        List<Uri> inputs=Arrays.asList(jpeg,damaged,png,webp,pdf,jpeg,heif);
        List<byte[]> hashes=new ArrayList<>();
        for(Uri uri:inputs) hashes.add(hash(uri));

        Intent incoming=new Intent(ctx,MainActivity.class).setAction(Intent.ACTION_SEND_MULTIPLE)
                .setType("*/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ClipData clip=ClipData.newRawUri("mixed",jpeg);
        for(Uri uri:inputs.subList(1,inputs.size())) clip.addItem(new ClipData.Item(uri));
        incoming.setClipData(clip);
        activity=(MainActivity)inst.startActivitySync(incoming);
        fixture.waitForWork(activity);
        List<MainActivity.Item> items=activity.state.items;
        assertEquals(inputs.size(),items.size());
        assertTrue(items.get(1).error!=0);
        assertNull(items.get(1).report);
        assertTrue(items.get(5).duplicate);
        assertEquals("PDF",items.get(4).report.format);
        assertEquals(2,items.get(4).report.pages);
        assertTrue(items.get(4).report.fields.contains("Author"));
        inst.runOnMainSync(()->activity.exclude(items.get(5)));
        assertTrue(items.get(5).excluded);
        MetadataCleaner.Report choice=items.get(6).report;
        assertNotNull(choice);
        assertEquals("HEIF",choice.format);
        assertFalse(choice.convert);
        inst.runOnMainSync(()->{
            for(int i=0;i<activity.body.getChildCount();i++){
                android.view.View view=activity.body.getChildAt(i);
                if(view instanceof android.widget.RadioGroup group){
                    android.widget.RadioButton standard=(android.widget.RadioButton)group.getChildAt(0);
                    android.widget.RadioButton deep=(android.widget.RadioButton)group.getChildAt(1);
                    assertTrue(deep.isChecked());
                    assertFalse(standard.isChecked());
                    standard.performClick();
                    assertTrue(standard.isChecked());
                    assertFalse(items.get(4).report.deep);
                    deep.performClick();
                    assertTrue(deep.isChecked());
                    break;
                }
            }
            assertTrue(items.get(4).report.deep);
            for(int i=0;i<activity.body.getChildCount();i++){
                android.view.View view=activity.body.getChildAt(i);
                if(view instanceof android.widget.CheckBox){view.performClick();break;}
            }
        });
        assertTrue(choice.convert);
        CountDownLatch gate=DeviceTest.holdWorker(activity);
        try{
            inst.runOnMainSync(()->{
                activity.process(true);
                activity.cancelItem(items.get(3));
            });
        }finally{gate.countDown();}
        fixture.waitForWork(activity);
        assertEquals(R.string.cancel,items.get(3).error);
        assertNull(items.get(3).report.copy);
        assertNull(items.get(5).report.copy);
        assertNotNull(choice.copy);
        assertTrue(choice.copy.getName().endsWith(".png"));
        assertEquals("PNG",FormatDetector.detect(choice.copy));
        checkShare(items,0,2,4,6);
        for(int i=0;i<inputs.size();i++) assertArrayEquals(hashes.get(i),hash(inputs.get(i)));

        // The provider was repaired. A retry must inspect fresh bytes before cleaning.
        replace(damaged,"6.jpg");
        byte[] repaired=hash(damaged);
        inst.runOnMainSync(()->activity.retry(items.get(1)));
        fixture.waitForWork(activity);
        assertArrayEquals(repaired,items.get(1).report.hash);
        assertArrayEquals(repaired,hash(damaged));
        assertEquals(0,items.get(1).error);
        inst.runOnMainSync(()->activity.retry(items.get(3)));
        fixture.waitForWork(activity);
        assertEquals(0,items.get(3).error);
        checkShare(items,0,1,2,3,4,6);
        inst.runOnMainSync(activity::saveAll);
        fixture.waitForWork(activity);
        for(int i=0;i<5;i++) assertTrue("saved "+i,items.get(i).saved);
        assertFalse(items.get(5).saved);
        assertTrue(items.get(6).saved);
        List<File> outputs=new ArrayList<>();
        outputs.add(choice.copy);
        for(int i=0;i<5;i++) outputs.add(items.get(i).report.copy);
        inst.runOnMainSync(activity::clear);
        fixture.waitForWork(activity);
        for(File f:outputs) assertFalse(f.exists());
        for(int i:new int[]{0,2,3,4,6}) assertArrayEquals(hashes.get(i),hash(inputs.get(i)));
    }

    void checkShare(List<MainActivity.Item> items,int... verified) throws Exception {
        List<Intent> sent=new ArrayList<>();
        Instrumentation.ActivityMonitor monitor=new Instrumentation.ActivityMonitor(){
            @Override public Instrumentation.ActivityResult onStartActivity(Intent intent){
                sent.add(new Intent(intent));
                return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null);
            }
        };
        inst.addMonitor(monitor);
        try{inst.runOnMainSync(activity::shareAll);}
        finally{inst.removeMonitor(monitor);}
        assertEquals(1,sent.size());
        Intent send=sent.get(0).getParcelableExtra(Intent.EXTRA_INTENT);
        assertEquals(Intent.ACTION_SEND_MULTIPLE,send.getAction());
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION,send.getFlags() &
                (Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        List<Uri> streams=send.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        assertEquals(verified.length,streams.size());
        assertEquals(verified.length,send.getClipData().getItemCount());
        assertEquals(verified.length,new HashSet<>(streams).size());
        for(int i=0;i<verified.length;i++){
            MainActivity.Item item=items.get(verified[i]);
            assertNotNull(item.report.copy);
            Uri u=streams.get(i);
            assertEquals("com.nexvary.mc.copies",u.getAuthority());
            assertEquals(u,send.getClipData().getItemAt(i).getUri());
            assertArrayEquals(MetadataCleaner.digest(item.report.copy),hash(u));
        }
    }

    @Test public void retryRechecksActualFormatAndPreservesExplicitPdfChoice() throws Exception {
        Uri source=document(null,"application/pdf","fixture.pdf");
        activity=(MainActivity)inst.startActivitySync(new Intent(ctx,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        inst.runOnMainSync(()->activity.showReview(Collections.singletonList(source)));
        fixture.waitForWork(activity);
        MainActivity.Item item=activity.state.items.get(0);
        assertNotEquals(0,item.error);
        replace(source,"metadata.pdf");
        byte[] original=hash(source);
        inst.runOnMainSync(()->{
            activity.state.results=true;
            activity.retry(item);
        });
        fixture.waitForWork(activity);
        assertFalse(activity.state.results);
        assertFalse(item.verified());
        assertNotNull(item.report.staged);
        inst.runOnMainSync(()->{
            assertNotNull(activity.body.getAccessibilityPaneTitle());
            for(int i=0;i<activity.body.getChildCount();i++){
                if(activity.body.getChildAt(i) instanceof android.widget.RadioGroup group){
                    android.view.View deep=group.getChildAt(1);
                    deep.performClick();
                    assertSame(activity.body,group.getParent());
                    assertTrue(item.report.deep);
                    return;
                }
            }
            fail("Missing PDF selector");
        });
        try(FileOutputStream corrupt=new FileOutputStream(item.report.staged,true)){corrupt.write(1);}
        inst.runOnMainSync(()->activity.process(true));
        fixture.waitForWork(activity);
        assertNotEquals(0,item.error);
        assertFalse(item.verified());
        inst.runOnMainSync(()->activity.retry(item));
        fixture.waitForWork(activity);
        assertTrue(item.report.deep);
        assertFalse(item.verified());
        inst.runOnMainSync(()->activity.process(true));
        fixture.waitForWork(activity);
        assertEquals("DEEP_VERIFIED",item.pdfStatus());
        assertArrayEquals(original,hash(source));
        assertTrue(item.report.copy.delete());
    }

    @Test public void actionableDiagnosticsDoNotLeakProviderMessages(){
        Diagnostic d=new Diagnostic();
        d.phase="ANALYZE";
        d.fail(new MetadataCleaner.Unsupported("SPACE"),null);
        assertEquals("MC-STORAGE-002",d.code);
        assertEquals(R.string.space_limit,d.hint);
        d=new Diagnostic();
        d.phase="READ";
        d.fail(new IOException("content://redacted/private"),null);
        assertEquals(R.string.access_again,d.hint);
        assertFalse(d.report.contains("redacted"));
        d=new Diagnostic();
        d.phase="ANALYZE";
        d.fail(new IOException(new android.system.ErrnoException("write",android.system.OsConstants.ENOSPC)),null);
        assertEquals(R.string.storage_full,d.hint);
    }

    @Test public void cancelledDeepReviewKeepsVerifiedPdf() throws Exception {
        Uri input=document("metadata.pdf","application/pdf","review.pdf");
        activity=(MainActivity)inst.startActivitySync(new Intent(ctx,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        inst.runOnMainSync(()->activity.showReview(Collections.singletonList(input)));
        fixture.waitForWork(activity);
        MainActivity.Item source=activity.state.items.get(0);
        inst.runOnMainSync(()->{source.report.deep=false;activity.process(true);});
        fixture.waitForWork(activity);
        assertTrue(source.verified());
        CountDownLatch gate=DeviceTest.holdWorker(activity);
        try{
            inst.runOnMainSync(()->{activity.reviewDeep(source);activity.onBackPressed();});
        }finally{gate.countDown();}
        fixture.waitForWork(activity);
        assertSame(source,activity.state.items.get(0));
        assertTrue(activity.state.results && source.verified() && source.report.copy.isFile());
        inst.runOnMainSync(()->activity.reviewDeep(source));
        fixture.waitForWork(activity);
        MainActivity.Item review=activity.state.items.get(0);
        assertNotSame(source,review);
        assertTrue(review.report.deep && review.report.staged.isFile());
        assertFalse(activity.state.results);
        assertTrue(source.report.copy.delete());
    }

    @Test public void deepDefaultRespectsSavedStandardChoice() throws Exception {
        SharedPreferences prefs=ctx.getSharedPreferences("ui",0);
        boolean had=prefs.contains("deep"), prev=prefs.getBoolean("deep",true);
        Uri input=document("metadata.pdf","application/pdf","default.pdf");
        try{
            activity=(MainActivity)inst.startActivitySync(new Intent(ctx,MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            for(Boolean choice:new Boolean[]{null,false,true}){
                SharedPreferences.Editor edit=prefs.edit();
                if(choice==null) edit.remove("deep"); else edit.putBoolean("deep",choice);
                assertTrue(edit.commit());
                inst.runOnMainSync(()->activity.showReview(Collections.singletonList(input)));
                fixture.waitForWork(activity);
                MainActivity.Item item=activity.state.items.get(0);
                assertEquals(choice==null || choice,item.report.deep);
                assertFalse(item.verified());
                inst.runOnMainSync(()->activity.process(true));
                fixture.waitForWork(activity);
                assertEquals(Boolean.FALSE.equals(choice)?"STANDARD_VERIFIED":"DEEP_VERIFIED",item.pdfStatus());
                assertTrue(item.report.copy.delete());
            }
        }finally{
            if(had) prefs.edit().putBoolean("deep",prev).commit();
            else prefs.edit().remove("deep").commit();
        }
    }
    @Test public void largeRgbAndCompressedPdfThroughPickerAndShare() throws Exception {
        Uri png=document(null,"image/png","synthetic-4096.png");
        // Build a 24-bit RGB fixture to the target length, without a bitmap.
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(cr.openOutputStream(png,"wt")))){
            out.writeLong(0x89504e470d0a1a0aL);
            PerformanceTest.chunk(out,"IHDR",new byte[]{0,0,16,0,0,0,16,0,8,2,0,0,0});
            PerformanceTest.chunk(out,"tEXt","Author\0Synthetic".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            byte[] row=new byte[12289],noise=new byte[3300],block=new byte[32768];
            Random random=new Random(160);
            java.util.zip.Deflater z=new java.util.zip.Deflater(1);
            try{
                for(int y=0;y<4096;y++){
                    random.nextBytes(noise);
                    System.arraycopy(noise,0,row,1,noise.length);
                    z.setInput(row);
                    while(!z.needsInput()){
                        int n=z.deflate(block);
                        if(n>0) PerformanceTest.chunk(out,"IDAT",Arrays.copyOf(block,n));
                    }
                }
                z.finish();
                while(!z.finished()){
                    int n=z.deflate(block);
                    if(n>0) PerformanceTest.chunk(out,"IDAT",Arrays.copyOf(block,n));
                }
            }finally{z.end();}
            PerformanceTest.chunk(out,"vpAg",new byte[14876139-out.size()-24]);
            PerformanceTest.chunk(out,"IEND",new byte[0]);
            assertEquals(14876139,out.size());
        }
        Uri pdf=document("modern.pdf","application/pdf","وثيقة-تجريبية.pdf");
        byte[] pngHash=hash(png),pdfHash=hash(pdf);
        activity=(MainActivity)inst.startActivitySync(new Intent(ctx,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        ClipData clip=ClipData.newRawUri("synthetic",png);
        clip.addItem(new ClipData.Item(pdf));
        for(boolean share:new boolean[]{false,true}){
            inst.runOnMainSync(()->{
                Intent input=new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*");
                input.setClipData(clip);
                if(share) activity.receive(input);
                else activity.onActivityResult(100,Activity.RESULT_OK,input);
            });
            fixture.waitForWork(activity);
            assertEquals(2,activity.state.items.size());
            MainActivity.Item image=activity.state.items.get(0),document=activity.state.items.get(1);
            assertEquals(0,image.error);
            assertEquals(0,document.error);
            assertEquals(4096,image.report.width);
            assertEquals(4096,image.report.height);
            assertEquals(1,document.report.pages);
            inst.runOnMainSync(()->{
                document.report.deep=true;
                activity.process(true);
            });
            fixture.waitForWork(activity);
            assertTrue(image.issue.code,image.verified());
            assertTrue(document.issue.code,document.verified());
            Raster.verify(image.report.copy,image.report);
            assertTrue(new PdfProcessor.Document(document.report.copy).fields.isEmpty());
            assertArrayEquals(pngHash,hash(png));
            assertArrayEquals(pdfHash,hash(pdf));
        }
    }
}
