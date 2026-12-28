package com.nexvary.mc;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.*;
import androidx.core.content.FileProvider;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Page {
    static final String[] LANGS={"English","العربية","Türkçe","Español","Deutsch","Italiano","Français","اردو","فارسی","Русский"};
    static final String[] TAGS={"en","ar","tr","es","de","it","fr","ur","fa","ru"};
    static final String[] TYPES={"image/jpeg","image/jpg","image/png","image/apng","image/gif","image/tiff","image/webp","image/heic","image/heif","image/avif","application/pdf"};
    static final int PAGE_SIZE=8;

    static class Item {
        final Uri uri;
        MetadataCleaner.Report report;
        volatile String name="",declared="";
        volatile int error,stage;
        volatile boolean cancelled;
        boolean excluded,duplicate,saved,saveFailed,customTarget;
        Boolean retryDeep;
        String reason="";
        Diagnostic issue=new Diagnostic();
        MetadataCleaner.Report probe;
        Item(Uri uri){this.uri=uri;}
        boolean verified(){return error==0 && !excluded && report!=null && report.copy!=null;}
        String pdfStatus(){
            if(error==R.string.cancel) return "CANCELLED";
            if(saveFailed) return "SAVE_FAILED";
            if(error!=0) return issue.category;
            if(!verified()) return "";
            return report.deep?"DEEP_VERIFIED":"STANDARD_VERIFIED";
        }
        boolean consent(){
            return report!=null && (!"HEIF".equals(report.format) || report.nativeHeif || report.convert);
        }
    }

    // The retained session owns no views. Worker notifications always go to the current activity.
    static class Session {
        final ExecutorService worker=Executors.newSingleThreadExecutor();
        final List<Item> items=new ArrayList<>();
        List<Item> jobs=Collections.emptyList();
        final Handler main=new Handler(Looper.getMainLooper());
        MainActivity owner;
        volatile boolean cancel,paused;
        volatile Bundle pending;
        PendingReview.Ticket ticket;
        List<Uri> restored=Collections.emptyList();
        synchronized void pause(boolean value){
            paused=value;
            notifyAll();
        }
        synchronized void checkpoint(){
            while(paused && !cancel){
                try{wait(200);}
                catch(InterruptedException e){Thread.currentThread().interrupt();cancel=true;}
            }
        }
        volatile int notice;
        boolean busy,results,settings;
        Item detail,replacing,exporting;
        int offset,offsetWorking;
        void progress(Item item,int stage){
            item.stage=stage;
            main.post(()->{if(owner!=null && busy) owner.progress(item);});
        }
        void run(List<Item> tasks,Runnable task){
            if(busy) return;
            offsetWorking=0;
            jobs=tasks;
            for(Item x:jobs){x.cancelled=false;x.stage=0;}
            busy=true;
            paused=false;
            cancel=false;
            owner.render();
            worker.execute(()->{
                try{task.run();}
                catch(RuntimeException|OutOfMemoryError e){notice=R.string.failed;}
                finally{
                    main.post(()->{
                        busy=false;
                        jobs=Collections.emptyList();
                        if(owner!=null) owner.render();
                    });
                }
            });
        }
    }
    Session state;
    @Override public void onCreate(Bundle bundle){
        super.onCreate(bundle);
        state=(Session)getLastNonConfigurationInstance();
        boolean fresh=state==null;
        if(fresh){
            state=new Session();
            state.pending=PendingReview.extract(bundle);
        }
        state.owner=this;
        render();
        if(fresh){
            Session session=state;
            Context app=getApplicationContext();
            session.worker.execute(()->{
                try{
                    MetadataCleaner.recover(app);
                    Bundle pending=session.pending;
                    if(pending!=null){
                        List<Uri> uris=PendingReview.read(app,pending);
                        session.main.post(()->{
                            if(session.pending!=pending || session.busy || !session.items.isEmpty()) return;
                            session.restored=uris;
                            if(uris.isEmpty()) session.pending=null;
                            if(session.owner!=null) session.owner.render();
                        });
                    }
                }
                catch(IOException | SecurityException e){
                    session.main.post(()->{if(session.owner!=null) session.owner.toast(R.string.failed);});
                }
            });
        }
        if(fresh && bundle==null){
            Intent i=getIntent();
            if(Intent.ACTION_SEND.equals(i.getAction())||Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) receive(i);
        }
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        PendingReview.save(out,state);
    }
    void forgetRecovery(){
        state.pending=null;
        state.restored=Collections.emptyList();
    }
    @Override public Object onRetainNonConfigurationInstance(){return state;}
    void discard(Item item){
        MetadataCleaner.Report report=item.report;
        if(report!=null && report.staged!=null) state.worker.execute(report::discard);
    }
    void discardInputs(){for(Item item:state.items) discard(item);}
    // Register only while Back belongs to the app. At home the system owns Back.
    private Runnable unregisterBack;

    @androidx.annotation.RequiresApi(33)
    private Runnable registerBack(){
        android.window.OnBackInvokedDispatcher dispatcher=getOnBackInvokedDispatcher();
        android.window.OnBackInvokedCallback callback=this::handleBack;
        dispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,callback);
        return ()->dispatcher.unregisterOnBackInvokedCallback(callback);
    }

    private void clearBackHandler(){
        if(unregisterBack!=null){
            unregisterBack.run();
            unregisterBack=null;
        }
    }

    @Override void page(){
        if(Build.VERSION.SDK_INT>=33){
            if(state.busy || state.detail!=null || state.settings || !state.items.isEmpty()){
                if(unregisterBack==null) unregisterBack=registerBack();
            }else clearBackHandler();
        }
        super.page();
    }

    @Override protected void onDestroy(){
        clearBackHandler();
        if(state.owner==this) state.owner=null;
        if(!isChangingConfigurations()){state.cancel=true;discardInputs();state.worker.shutdown();}
        super.onDestroy();
    }
    void buildHome(){
        page();
        logo(104);
        text(getString(R.string.app_name),30);
        text("JPEG · PNG · APNG · GIF · TIFF · WebP · HEIF/HEIC · AVIF · PDF",16).setTextColor(accent());
        text(getString(R.string.about_text),16);
        if(!state.restored.isEmpty()){
            text(getString(R.string.restore_note),15);
            button(pair(getString(R.string.restore_queue),String.valueOf(state.restored.size())),
                    v->showReview(state.restored),true);
            button(getString(R.string.skip),v->{forgetRecovery();render();},false);
        }
        button(getString(R.string.select_photos),v->pickImages(),true);
        text(getString(R.string.limits),14);
        button(getString(R.string.settings),v->{state.settings=true;render();},false);
        button(getString(R.string.about),v->startActivity(new Intent(this,AboutActivity.class)),false);
        text(getString(R.string.offline_note),14);
    }
    void settings(){
        page();
        button(getString(R.string.back),v->home(),false);
        text(getString(R.string.settings),25);
        button(getString(R.string.language),v->new AlertDialog.Builder(this).setTitle(R.string.language)
            .setItems(LANGS,(d,w)->{
                getSharedPreferences("ui",0).edit().putString("locale",TAGS[w]).apply();
                recreate();
            }).show(),true);
        SharedPreferences prefs=getSharedPreferences("ui",0);
        int current=themeIndex(prefs);
        String[] options={getString(R.string.theme_system),getString(R.string.theme_light),getString(R.string.theme_dark)};
        button(pair(getString(R.string.appearance),options[current]),v->
            new AlertDialog.Builder(this).setTitle(R.string.appearance)
                .setSingleChoiceItems(options,current,(dialog,choice)->{
                    dialog.dismiss();
                    if(choice==current) return;
                    prefs.edit().putString(THEME_KEY,THEMES[choice]).apply();
                    recreate();
                }).setNegativeButton(android.R.string.cancel,null).show(),false);
        button(getString(R.string.clear),v->confirmClear(),false);
        text(getString(R.string.offline_note),14);
        text(getString(R.string.partial),14);
    }
    void pickImages(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES,TYPES)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).addCategory(Intent.CATEGORY_OPENABLE);
        try{startActivityForResult(i,100);}catch(RuntimeException e){toast(R.string.no_handler);}
    }
    @Override protected void onActivityResult(int r,int c,Intent data){
        super.onActivityResult(r,c,data);
        if(r==102){
            Item item=state.exporting;
            state.exporting=null;
            if(!state.busy && state.items.contains(item) && c==RESULT_OK && data!=null && data.getData()!=null)
                exportCopy(item,data.getData());
        }
        if(r==101){
            Item old=state.replacing;
            state.replacing=null;
            int index=state.items.indexOf(old);
            if(!state.busy && index>=0 && c==RESULT_OK && data!=null && data.getData()!=null){
                Item x=new Item(data.getData());
                discard(old);
                state.items.set(index,x);
                state.results=false;
                submit(Collections.singletonList(x),false);
            }
        }
        if(r==100 && c==RESULT_OK && data!=null) receive(data);
    }
    void receive(Intent i){
        if(state.busy) return;
        try{
            List<Uri> list=new ArrayList<>();
            ClipData clip=i.getClipData();
            if(clip!=null){
                if(clip.getItemCount()>1000) throw new IllegalArgumentException();
                for(int n=0;n<clip.getItemCount();n++){
                    Uri u=clip.getItemAt(n).getUri();
                    if(u!=null) list.add(u);
                }
            }
            if(list.isEmpty() && (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction()) || Intent.ACTION_SEND.equals(i.getAction()))){
                Bundle extras=i.getExtras();
                Object streams=extras==null?null:extras.get(Intent.EXTRA_STREAM);
                if(streams instanceof Uri) list.add((Uri)streams);
                else if(streams instanceof List<?> batch){
                    if(batch.size()>1000) throw new IllegalArgumentException();
                    for(Object u:batch) if(u instanceof Uri) list.add((Uri)u);
                }
            }
            if(list.isEmpty() && i.getData()!=null) list.add(i.getData());
            if(list.isEmpty()) throw new IllegalArgumentException();
            showReview(list);
        }catch(RuntimeException e){toast(R.string.limits);}
    }
    void showReview(List<Uri> list){
        if(state.busy) return;
        List<Item> items=new ArrayList<>();
        for(Uri u:list) items.add(new Item(u));
        forgetRecovery();
        synchronized(state){state.ticket=null;}
        discardInputs();
        state.items.clear();
        state.results=state.settings=false;
        state.detail=null;
        state.offset=0;
        state.items.addAll(items);
        process(false);
    }

    // Read only a display label, never resolve a document to a filesystem path.
    static String label(Context app,Uri uri){
        try(Cursor c=app.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null && c.moveToFirst()){
                String name=c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME));
                if(name!=null){
                    name=name.replaceAll("[\\p{Cntrl}\\p{Cf}/\\\\]","").trim();
                    if(name.isEmpty()) return "";
                    return "\u2068"+(name.codePointCount(0,name.length())>90?name.substring(0,name.offsetByCodePoints(0,60))+"…"+name.substring(name.offsetByCodePoints(name.length(),-20)):name)+"\u2069";
                }
            }
        }catch(RuntimeException ignored){/* Optional provider column. */}
        return "";
    }
    void cancelItem(Item item){
        if(item.stage<3) item.cancelled=true;
        progress(item);
    }
    void exclude(Item item){
        if(state.busy || item.verified()) return;
        discard(item);
        item.excluded=true;
        render();
    }
    void retry(Item item){
        if(state.busy || item.verified()) return;
        item.error=0;
        item.reason="";
        item.excluded=false;
        boolean pdf=item.probe!=null && "PDF".equals(item.probe.format);
        if(item.report!=null && item.report.pages>0) item.retryDeep=item.report.deep;
        discard(item);
        item.report=null;
        // Reconfirm the mode before exporting a retried PDF.
        submit(Collections.singletonList(item),state.results && !pdf);
    }
    void retryFailed(){
        if(state.busy) return;
        List<Item> jobs=new ArrayList<>();
        for(Item item:state.items){
            if(item.verified() || item.excluded || item.error==0 || item.error==R.string.cancel) continue;
            if(item.report!=null && item.report.pages>0) item.retryDeep=item.report.deep;
            discard(item);
            item.report=null;
            item.error=0;
            item.reason="";
            jobs.add(item);
        }
        if(!jobs.isEmpty()) submit(jobs,state.results);
    }
    void process(boolean clean){
        List<Item> jobs=new ArrayList<>();
        for(Item item:state.items){
            if(item.excluded || item.error!=0 || item.verified()) continue;
            if(clean && !item.consent()) continue;
            jobs.add(item);
        }
        submit(jobs,clean);
    }
    static void perform(Context app,Session s,Item item,boolean clean){
        MetadataCleaner.Report r=item.report;
        File copy=null;
        item.issue=new Diagnostic();
        try{
            if(s.cancel || item.cancelled) return;
            s.progress(item,1);
            if(r==null){
                if(item.uri!=null && "content".equals(item.uri.getScheme())) item.name=label(app,item.uri);
                item.probe=new MetadataCleaner.Report();
                item.probe.stage=true;
                // Budget about 4 MiB for both sets of thumbnails, down to 22 px for 1000 jobs.
                item.probe.previewEdge=Math.min(192,(int)Math.sqrt(524288.0/Math.max(1,s.items.size())));
                item.probe.cancelled=()->s.cancel || item.cancelled;
                if(item.uri!=null && "content".equals(item.uri.getScheme())){
                    ContentResolver cr=app.getContentResolver();
                    try{
                        String type=cr.getType(item.uri);
                        if(Arrays.asList(TYPES).contains(type)) item.declared=type;
                    }catch(RuntimeException ignored){/* A hint only. */}
                    try(Cursor cursor=cr.query(item.uri,new String[]{OpenableColumns.SIZE},null,null,null)){
                        if(cursor!=null && cursor.moveToFirst() && !cursor.isNull(0) && cursor.getLong(0)>0)
                            item.probe.size=cursor.getLong(0);
                    }catch(RuntimeException ignored){/* Count the stream instead. */}
                }
                s.progress(item,1);
                item.report=r=MetadataCleaner.preview(app,item.uri,item.probe,item.issue);
                // A provider may return a PDF on retry even if the first probe failed
                // before detection. Never export a newly discovered PDF without review.
                if(r.pages>0){
                    r.deep=item.retryDeep!=null?item.retryDeep:app.getSharedPreferences("ui",0).getBoolean("deep",true);
                    return;
                }
            }
            if(clean && item.consent() && !s.cancel && !item.cancelled){
                s.progress(item,2);
                r.issue=item.issue;
                copy=MetadataCleaner.clean(app,item.uri,r);
            }
        }catch(MetadataCleaner.Unsupported e){
            item.issue.fail(e,item.probe);
            item.error="SPACE".equals(e.getMessage())?R.string.failed:R.string.unsupported;
            item.reason=e.signatureHint?"SIGNED":Objects.toString(e.getMessage(),"");
        }catch(Exception|OutOfMemoryError e){item.issue.fail(e,item.probe);item.error=R.string.failed;}
        finally{
            if((s.cancel || item.cancelled || item.error!=0) && r!=null) r.discard();
            item.stage=3;
            if(s.cancel || item.cancelled){
                item.error=R.string.cancel;
                if(copy!=null) try{Files.deleteIfExists(copy.toPath());}catch(IOException|SecurityException ignored){}
            }else if(copy!=null) r.copy=copy;
            PendingReview.Ticket ticket;
            synchronized(s){ticket=s.ticket;}
            if(ticket!=null && (item.verified() || item.error!=0 || item.cancelled))
                ticket.completed(app,item);
            s.progress(item,3);
        }
    }
    void submit(List<Item> jobs,boolean clean){
        Context app=getApplicationContext();
        Session s=state;
        boolean parallel=clean && jobs.size()>1 && Runtime.getRuntime().availableProcessors()>=4
                && Runtime.getRuntime().maxMemory()>=384L*1024*1024;
        for(Item item:jobs){
            MetadataCleaner.Report r=item.report;
            if(r==null || !"JPEG".equals(r.format) || (long)r.width*r.height>4000000L || r.size>4*1024*1024)
                parallel=false;
        }
        boolean paired=parallel;
        s.run(jobs,()->{
            // Only small, reviewed JPEGs may overlap. Use one decoder for every other batch.
            ExecutorService helper=paired?Executors.newSingleThreadExecutor():null;
            try{
                for(int n=0;n<jobs.size();n++){
                    s.checkpoint();
                    Item first=jobs.get(n);
                    if(helper==null || n+1==jobs.size() || s.cancel) perform(app,s,first,clean);
                    else{
                        Item second=jobs.get(++n);
                        Future<?> other=helper.submit(()->perform(app,s,second,clean));
                        perform(app,s,first,clean);
                        other.get();
                    }
                }
                Set<String> hashes=new HashSet<>();
                for(Item x:s.items) x.duplicate=x.report!=null && !hashes.add(Arrays.toString(x.report.hash));
                s.results=clean;
                for(Item x:jobs) if(x.error==0 && x.report!=null && x.report.pages>0 && !x.verified())
                    s.results=false;
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            catch(ExecutionException e){s.notice=R.string.failed;}
            finally{if(helper!=null) helper.shutdownNow();}
        });
    }
    ProgressBar bar;
    TextView counter;
    final Map<Item,Button> rows=new HashMap<>();
    final Map<Item,ProgressBar> stages=new HashMap<>();
    void progress(Item item){
        Button row=rows.get(item);

        int finished=0;
        for(Item x:state.jobs) if(x.stage==3) finished++;
        bar.setProgress(finished);
        counter.setText(String.format(Locale.ROOT,"%d / %d",finished,state.jobs.size()));
        if(row==null) return;
        stages.get(item).setProgress(item.stage);
        boolean complete=item.stage==3;
        String status=item.cancelled || item.error==R.string.cancel?getString(R.string.cancelled):
                complete?(item.saveFailed?getString(R.string.failed):item.error==0?"✓":getString(item.error)):
                item.stage==0?"…":getString(R.string.working);
        String brief=title(item);
        if(!complete && item.report==null && item.probe!=null){
            if(!item.declared.isEmpty()) brief+=" · "+item.declared;
            if(item.probe.size>0) brief+=" · "+size(item.probe.size);
        }
        row.setText(String.join(" · ",brief,status+(complete||item.cancelled?"":" · "+getString(R.string.cancel))));
        row.setEnabled(!complete && !item.cancelled);
    }
    void working(){
        page();
        text(getString(R.string.working),24);
        if(state.jobs.isEmpty()) return;
        counter=text("",20);
        counter.setTextDirection(View.TEXT_DIRECTION_LTR);
        counter.setAccessibilityHeading(false);
        counter.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(state.jobs.size());
        bar.setContentDescription(getString(R.string.working));
        body.addView(bar);
        if(state.jobs.size()>1) button(getString(state.paused?R.string.resume_queue:R.string.pause_queue),v->{
            state.pause(!state.paused);
            ((Button)v).setText(state.paused?R.string.resume_queue:R.string.pause_queue);
        },false);
        button(getString(R.string.cancel_all),v->{state.cancel=true;v.setEnabled(false);},false);
        int end=Math.min(state.jobs.size(),state.offsetWorking+PAGE_SIZE);
        if(state.offsetWorking>0) button(getString(R.string.prev_items),v->{state.offsetWorking-=PAGE_SIZE;render();},false);
        for(int i=state.offsetWorking;i<end;i++){
            Item item=state.jobs.get(i);
            button("",v->cancelItem(item),false);
            rows.put(item,(Button)body.getChildAt(body.getChildCount()-1));
            ProgressBar stage=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            stage.setMax(3);
            stage.setContentDescription(title(item));
            stages.put(item,stage);
            body.addView(stage);
            progress(item);
        }
        if(end<state.jobs.size()) button(getString(R.string.next_items),v->{state.offsetWorking=end;render();},false);
    }
    String title(Item x){
        if(x.name.isEmpty()) return getString(R.string.unnamed)+" "+(x.report==null?"":x.report.format+" ")+(1+state.items.indexOf(x));
        return "\u2066#"+(1+state.items.indexOf(x))+"\u2069  "+x.name;}
    String size(long n){return android.text.format.Formatter.formatShortFileSize(this,n);}
    String info(MetadataCleaner.Report r){
        return r.format+" · "+(r.pages>0?getString(R.string.pages)+" "+r.pages:"\u2066"+r.width+" × "+r.height+"\u2069")+" · "+size(r.size);
    }
    String fieldLabel(String key){
        int id=switch(key){
            case "TIFF Orientation","EXIF 0x0112" -> R.string.orientation;
            case "DateTimeOriginal" -> R.string.captured;
            case "Alpha" -> R.string.alpha;
            case "Ancillary" -> R.string.ancillary;
            case "Software" -> R.string.software;
            case "Make" -> R.string.maker;
            case "Model" -> R.string.model;
            case "Comment","COM","UserComment" -> R.string.comment;
            case "Author" -> R.string.author;
            case "DateTime" -> R.string.time;
            case "Thumbnail" -> R.string.thumbnail;
            case "Serial" -> R.string.serial;
            case "Copyright" -> R.string.copyright;
            case "PDF Info" -> R.string.pdf_metadata;
            case "PDF content" -> R.string.pdf_content;
            case "CreationDate","Creation Time" -> R.string.created;
            case "ModDate" -> R.string.modified;
            case "Title" -> R.string.doc_title;
            case "Subject" -> R.string.subject;
            case "Keywords" -> R.string.keywords;
            case "Creator" -> R.string.creator;
            case "Producer" -> R.string.producer;
            case "Custom PDF" -> R.string.custom_pdf;
            default -> 0;
        };
        return id==0?key:getString(id);
    }
    String describe(Collection<String> keys){
        List<String> descriptions=new ArrayList<>();
        for(String key:keys) descriptions.add(fieldLabel(key));
        return String.join(" · ",descriptions);
    }
    Set<String> fields(MetadataCleaner.Report r){
        Set<String> labels=new LinkedHashSet<>(r.fields);
        // Category identities must not depend on the interface language.
        for(int key:r.labels){
            if(key==R.string.partial) continue;
            if(key==R.string.author){
                if(!labels.contains("Copyright")) labels.add("Author");
            }else if(key==R.string.time){if(!labels.contains("DateTimeOriginal")) labels.add("DateTime");}
            else if(key==R.string.thumbnail) labels.add("Thumbnail");
            else if(key==R.string.device && Collections.disjoint(labels,Arrays.asList("Make","Model","Serial")))
                labels.add(getString(key));
        }
        return labels;
    }
    String error(Item x){
        if(x.error==R.string.cancel) return getString(R.string.cancelled);
        if("VERIFICATION_FAILED".equals(x.issue.category)) return getString(R.string.verify_failed);
        if("DECODE".equals(x.reason)) return getString(R.string.codec_help);
        if(x.error!=R.string.unsupported) return getString(x.issue.hint);
        if(x.issue.bound>0){
            String unit=switch(x.issue.unit){
                case "frames" -> getString(R.string.frames);
                case "pages" -> getString(R.string.pages);
                case "edge" -> getString(R.string.dimensions)+" (px)";
                case "expanded" -> getString(R.string.expanded_bytes);
                case "total" -> getString(R.string.frames)+" (Σ px)";
                default -> x.issue.unit;
            };
            return getString(R.string.maximum,java.text.NumberFormat.getIntegerInstance(
                    getResources().getConfiguration().getLocales().get(0)).format(x.issue.bound),unit);
        }
        return getString(R.string.unsupported)+" · "+switch(x.reason){
            case "RESOURCE" -> getString(R.string.resource_warning);
            case "SPACE" -> getString(R.string.space_limit);
            case "ARCHIVE" -> getString(R.string.archive_pdf);
            case "ANIMATION" -> getString(R.string.animation);
            case "SIGNED" -> getString(R.string.signed_help);
            case "PROTECTED" -> getString(R.string.locked_help);
            case "JPEG" -> getString(R.string.jpeg_help);
            case "PAGE_LIMIT","PDF_LIMIT" -> getString(R.string.pdf_limit);
            case "PDF_COMPLEX" -> getString(R.string.complex_pdf);
            case "HEIF" -> getString(R.string.heif_subset).replace("HEIF","AVIF".equals(x.probe==null?null:x.probe.format)?"AVIF":"HEIF");
            case "TIFF" -> getString(R.string.tiff_subset);
            case "COLOR" -> getString(R.string.color_help);
            case "ORIENTATION" -> getString(R.string.rotate_help);
            case "LIMIT","PIXEL_LIMIT","FILE_SIZE_LIMIT" -> getString(R.string.limits);
            default -> getString(R.string.invalid_input);
        };
    }
    void compare(Item item){
        state.detail=item;
        render();
    }
    // A single logical line can wrap without shrinking the font or reversing the
    // order of cells. Isolate each value in case its script differs from the UI.
    static String pair(String label,String value){
        return "\u2068"+label+"\u2069 · \u2068"+value+"\u2069";
    }
    String dimensions(MetadataCleaner.Report r){
        return r.pages>0?pair(getString(R.string.pages),String.valueOf(r.pages)):
                pair(getString(R.string.dimensions),"\u2066"+r.width+" × "+r.height+"\u2069");
    }
    void fileSummary(MetadataCleaner.Report r,String format,long bytes){
        text(pair(getString(R.string.file_format),format)+"   "+pair(getString(R.string.file_size),size(bytes)),16);
        text(dimensions(r),16);
    }
    static boolean unchangedPng(MetadataCleaner.Report r){
        return "PNG".equals(r.format) && r.fields.isEmpty() && r.copy!=null;
    }
    static int cleanResult(Item x){
        if(x.verified()) return R.string.cleaned;
        if(x.excluded) return R.string.skipped;
        if(x.error==R.string.unsupported) return R.string.unsupported;
        if(x.error==R.string.cancel) return R.string.cancelled;
        if(x.error!=0) return R.string.failed_state;
        return R.string.not_cleaned;
    }
    // A failed input read, refusal or interrupted job says nothing about an
    // independent output check. Only the engine returns a verified file.
    static int verificationResult(Item x){
        return x.verified()?R.string.verified:R.string.pending;
    }
    static List<String> inspected(String format){
        return switch(format){
            case "JPEG" -> Arrays.asList("EXIF","XMP","IPTC/APP13","COM");
            case "TIFF" -> Arrays.asList("Author","Software","Make","Model","DateTime","Copyright","XMP");
            case "GIF" -> Arrays.asList("Comment","XMP");
            case "WEBP","HEIF","AVIF" -> Arrays.asList("EXIF","XMP");
            case "PNG" -> Arrays.asList("EXIF","tEXt","iTXt","zTXt","tIME");
            case "PDF" -> Arrays.asList("PDF Info","XMP","PDF ID");
            default -> Collections.emptyList();
        };
    }
    Map<String,Integer> fieldStates(Item x){
        MetadataCleaner.Report r=x.report;
        Map<String,Integer> states=new LinkedHashMap<>();
        if(r==null) return states;
        for(String key:fields(r)) states.put(key,x.verified()?R.string.removed:R.string.pending);
        for(String key:r.retained) states.put(key,x.verified()?R.string.retained:R.string.pending);
        boolean partial=r.labels.contains(R.string.partial);
        // Negative claims apply to inspected containers only, never to
        // information that might occur in another tag, stream or visible text.
        for(String key:inspected(r.format)) states.putIfAbsent(key,partial?R.string.pending:R.string.absent);
        if("PDF".equals(r.format) || "GIF".equals(r.format) || "TIFF".equals(r.format)) return states;
        if(!"JPEG".equals(r.format)) states.putIfAbsent("IPTC/APP13",R.string.unsupported);
        for(String key:Arrays.asList("EXIF 0x0112","GPS","Make","Model","Serial","DateTimeOriginal","Software")){
            int status=R.string.pending;
            if(("Serial".equals(key) && !"JPEG".equals(r.format)) ||
                ("DateTimeOriginal".equals(key) && ("PNG".equals(r.format)||"WEBP".equals(r.format))))
                status=R.string.unsupported;
            else if(!partial && !"PNG".equals(r.format) && !r.fields.contains("EXIF")) status=R.string.absent;
            states.putIfAbsent(key,status);
        }
        return states;
    }
    private void previewImage(android.graphics.Bitmap bitmap,int description){
        if(bitmap==null) return;
        ImageView image=new ImageView(this);
        image.setImageBitmap(bitmap);
        image.setContentDescription(getString(description));
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackgroundColor(android.graphics.Color.WHITE);
        body.addView(image,dp(144),dp(144));
    }
    void details(Item x){
        page();
        button(getString(R.string.back),v->{state.detail=null;render();},false);
        text(getString(R.string.compare),25);
        text(title(x),17);
        text(pair(getString(R.string.clean_result),getString(cleanResult(x))),16).setTextColor(accent());
        text(pair(getString(R.string.check_result),getString(verificationResult(x))),16);
        if(x.error!=0) text(error(x),16);
        MetadataCleaner.Report r=x.report;
        if(r==null) return;
        pdfPanel(x,false);
        Map<String,Integer> states=fieldStates(x);
        text(getString(R.string.before),20);
        previewImage(r.thumbnail,R.string.before);
        fileSummary(r,r.format,r.size);
        if(r.frames>0) text(pair(getString(R.string.frames),String.valueOf(r.frames)),16);
        text(pair(getString(R.string.fields),String.valueOf(fields(r).size())),16);
        if(x.verified()){
            text("✓ "+getString(unchangedPng(r)?R.string.already_clean:R.string.after),20).setTextColor(accent());
            previewImage(r.afterThumbnail,R.string.after);
            fileSummary(r,outputFormat(r.copy),r.copy.length());
            if(r.reencoded) text(getString(R.string.encoded),15);
            text(pair(getString(R.string.removed),String.valueOf(Collections.frequency(states.values(),R.string.removed))),16);
            text(getString(r.pages>0?R.string.page_check:r.frames>0?R.string.frames_checked:"TIFF".equals(r.format)?R.string.tiff_check:R.string.pixel_check),15);
        }
        text(getString(R.string.metadata_status),20);
        for(Map.Entry<String,Integer> entry:states.entrySet()){
            String key=entry.getKey();
            String label=fieldLabel(key);
            if("EXIF 0x0112".equals(key) && r.orientation>=1 && r.orientation<=8)
                label+=" ("+r.orientation+")";
            String value=getString(entry.getValue());
            if(entry.getValue()==R.string.removed) value=getString(R.string.present)+" · "+value;
            TextView line=text(pair(label,value),16);
            line.setTag(key);
            if(entry.getValue()==R.string.retained) line.setTextColor(accent());
        }
        text(getString(R.string.partial),14);
        text(getString(R.string.about_text),14);
    }
    void summary(){
        int clean=0,failed=0,unsupported=0,cancelled=0,skipped=0;
        for(Item item:state.items){
            if(item.verified()) clean++;
            else if(item.excluded) skipped++;
            else if(item.error==R.string.cancel) cancelled++;
            else if(item.error==R.string.unsupported) unsupported++;
            else if(item.error!=0) failed++;
            else skipped++;
        }
        text(getString(R.string.total)+" "+state.items.size()+" · "+getString(R.string.cleaned)+" "+clean+
                " · "+getString(R.string.verified)+" "+clean,16).setTextColor(accent());
        text(getString(R.string.failed_state)+" "+failed+" · "+getString(R.string.unsupported)+" "+unsupported+
                " · "+getString(R.string.cancelled)+" "+cancelled+" · "+getString(R.string.skipped)+" "+skipped,14);
        if(clean>1){
            button(getString(R.string.save_all),v->saveAll(),true);
            button(getString(R.string.share_all),v->shareAll(),false);
        }
    }
    void render(){
        rows.clear();
        stages.clear();
        if(state.busy){working();return;}
        if(state.notice!=0){toast(state.notice);state.notice=0;}
        if(state.settings){settings();return;}
        if(state.items.isEmpty()){buildHome();return;}
        if(state.detail!=null){details(state.detail);return;}
        page();
        button(getString(R.string.back),v->home(),false);
        String heading=getString(state.results?R.string.results:R.string.review_metadata);
        body.setAccessibilityPaneTitle(heading);
        text(heading,25);
        if(state.results) summary();
        else text(getString(R.string.total)+" · "+state.items.size(),16);
        text(getString(R.string.partial),14);
        if(state.offset>0) button(getString(R.string.prev_items),v->{state.offset-=PAGE_SIZE;render();},false);
        int end=Math.min(state.offset+PAGE_SIZE,state.items.size());
        for(int n=state.offset;n<end;n++) display(state.items.get(n));
        if(end<state.items.size()) button(getString(R.string.next_items),v->{state.offset=end;render();},false);
        for(Item item:state.items){
            if(!item.excluded && item.error!=0 && item.error!=R.string.cancel){
                button(getString(R.string.retry_failed),v->retryFailed(),false);
                break;
            }
        }
        for(Item item:state.items){
            if(item.verified() && !item.saved && item.saveFailed && !item.customTarget){
                button(getString(R.string.retry_save),v->saveCopies(null,true),false);
                break;
            }
        }
        int ready=0;
        for(Item item:state.items) if(item.error==0 && !item.excluded && !item.verified() && item.consent()) ready++;
        if(ready>0) button(getString(R.string.clean)+" · "+ready,v->process(true),true);
        if(state.results){
            button(getString(R.string.clean_more),v->pickImages(),false);
            button(getString(R.string.clear),v->confirmClear(),false);
        }
    }
    void problem(Item x){
        if(x.issue.report.isEmpty()) return;
        button(getString(R.string.problem),v->new AlertDialog.Builder(this)
            .setTitle(R.string.problem).setMessage(x.issue.report)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(R.string.copy_report,(dialog,which)->{
                ClipData clip=ClipData.newPlainText("MC",x.issue.report);
                PersistableBundle flags=new PersistableBundle();
                flags.putBoolean("android.content.extra.IS_SENSITIVE",true);
                clip.getDescription().setExtras(flags);
                getSystemService(ClipboardManager.class).setPrimaryClip(clip);
            }).show(),false);
    }
    void pdfPanel(Item item,boolean controls){
        MetadataCleaner.Report r=item.report;
        if(r==null || r.pages==0) return;
        if(r.retained.contains("AcroForm")) text(getString(R.string.form_notice),16);
        text(getString(R.string.embedded),14);
        text(r.images+" · "+r.supported+" · "+r.tagged+" · "+r.skipped,16);
        TextView mode=text(getString(r.deep?R.string.deep_pdf:R.string.standard_pdf),18);
        mode.setTextColor(accent());
        text(getString(R.string.standard_note),15);
        if(!item.verified() || r.deep) text(getString(R.string.deep_note),15);
        TextView warning;
        if(r.skipped>0) {
            warning=text(getString(R.string.resource_warning),16);
            warning.setVisibility(r.deep?View.VISIBLE:View.GONE);
            if("RESOURCE".equals(item.reason) && r.tagged>0)
                text(getString(R.string.not_cleaned),14);
        }else warning=null;
        if(item.verified()){
            if(r.deep) text(pair(getString(R.string.image_check),String.valueOf(r.supported)),15);
            text(item.pdfStatus(),14);
            if(controls && !r.deep && r.skipped==0)
                button(getString(R.string.deep_pdf),v->reviewDeep(item),false);
        }else if(controls && item.error==0){
            RadioGroup group=new RadioGroup(this);
            for(boolean deep:new boolean[]{false,true}){
                RadioButton choice=new RadioButton(this);
                choice.setId(View.generateViewId());
                choice.setText(deep?R.string.deep_pdf:R.string.standard_pdf);
                choice.setTextColor(ink());
                choice.setMinHeight(dp(48));
                choice.setChecked(deep==r.deep);
                choice.setOnClickListener(v->{
                    r.deep=deep;
                    // Keep the focused radio button and scroll position while switching.
                    mode.setText(deep?R.string.deep_pdf:R.string.standard_pdf);
                    if(warning!=null) warning.setVisibility(deep?View.VISIBLE:View.GONE);
                });
                group.addView(choice);
            }
            body.addView(group);
            button(getString(R.string.remember_mode),v->{
                getSharedPreferences("ui",0).edit().putBoolean("deep",r.deep).apply();
                for(Item x:state.items) if(x.report!=null && x.report.pages>0 && !x.verified()) x.report.deep=r.deep;
                render();
            },false);
        }
    }
    // Review the verified standard output directly, without re-opening a one-shot provider.
    void reviewDeep(Item source){
        if(state.busy || !source.verified()) return;
        File f=source.report.copy;
        Item item=new Item(source.uri);
        item.name=source.name;
        Session s=state;
        int index=s.items.indexOf(source);
        if(index<0) return;
        s.run(Collections.singletonList(source),()->{
            MetadataCleaner.Report r=new MetadataCleaner.Report();
            item.probe=r;
            r.stage=true;
            r.deep=true;
            r.cancelled=()->s.cancel || source.cancelled;
            try(VerifiedFiles.Lease ignored=VerifiedFiles.acquire(f)){
                if(r.cancelled.getAsBoolean()) return;
                if(!MetadataCleaner.hasStageSpace(f,f.length())){
                    s.notice=R.string.space_limit;
                    return;
                }
                r.staged=File.createTempFile("input-", ".tmp",f.getParentFile().getParentFile());
                try(InputStream in=new FileInputStream(f); OutputStream out=new FileOutputStream(r.staged)){
                    if(!VerifiedFiles.transfer(in,out,r.cancelled)) return;
                }
                MetadataCleaner.inspectSnapshot(r.staged,r,item.issue);
                if(r.pages<=0) throw new IOException();
                item.report=r;
            }catch(Exception|OutOfMemoryError e){
                item.report=null;
                s.notice=R.string.failed;
            }finally{
                // The old verified result remains usable until review succeeds.
                source.stage=3;
                if(item.report==null || r.cancelled.getAsBoolean()) r.discard();
                else{
                    r.cancelled=()->s.cancel || item.cancelled;
                    s.items.set(index,item);
                    s.results=false;
                }
                if(item.report==null) s.progress(source,3);
            }
        });
    }
    void display(Item item){
        text(title(item),20);
        if(item.excluded){
            text(getString(R.string.skipped),16);
            button(getString(R.string.retry),v->retry(item),false);
            return;
        }
        MetadataCleaner.Report r=item.report;
        if(item.duplicate) text(getString(R.string.duplicate),16).setTextColor(accent());
        if(r!=null){
            if(r.thumbnail!=null){
                ImageView image=new ImageView(this);
                image.setImageBitmap(r.thumbnail);
                image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                body.addView(image,dp(64),dp(64));
            }
            text((r.pages>0?"▤ ":"▧ ")+info(r),16).setTextColor(accent());
            pdfPanel(item,true);
            Set<String> labels=fields(r);
            text(getString(R.string.before)+" ("+labels.size()+") · "+(labels.isEmpty()?"—":describe(labels)),15);
        }
        if(item.error!=0 || r==null){
            if(r==null && item.probe!=null && item.probe.size>=0)
                text(Objects.toString(item.probe.format,"?")+" · "+size(item.probe.size),15);
            text(error(item)+" · "+item.issue.phase+" "+item.issue.code,16)
                    .setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            if(item.probe!=null && item.probe.width>0 && r==null)
                text(item.probe.width+" × "+item.probe.height,14);
            if(item.error!=R.string.cancel) text(item.issue.category,14);
            problem(item);
            if(r!=null) button(getString(R.string.compare),v->compare(item),false);
            button(getString(R.string.reselect),v->{
                state.replacing=item;
                try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),101);}
                catch(ActivityNotFoundException e){state.replacing=null;toast(R.string.no_handler);}
            },false);
            button(getString(R.string.retry),v->retry(item),false);
        }else if(item.verified()){
            if(unchangedPng(r)) text(getString(R.string.already_clean),16);
            text("✓ "+getString(R.string.after)+" · "+outputFormat(r.copy)+" · "+size(r.copy.length()),16).setTextColor(accent());
            button(getString(R.string.compare),v->compare(item),false);
            if("OPEN_OUTPUT".equals(item.issue.phase)){text(getString(R.string.no_handler)+" "+item.issue.code,15);problem(item);}
            if(item.saveFailed){text(getString(item.issue.hint)+" "+item.issue.phase+" "+item.issue.code,15);problem(item);}
            if(item.saved) text(getString(R.string.saved),15);
            else button(getString(R.string.save),v->save(item),true);
            button(getString(R.string.open_copy),v->openCopy(item),false);
            button(getString(R.string.save_elsewhere),v->chooseTarget(item),false);
            button(getString(R.string.share),v->share(r.copy),false);
        }else{
            if("HEIF".equals(r.format)){
                if(!r.nativeHeif) text("HEIF / HEIC · "+getString(R.string.unsupported)+" → PNG",15);
                CheckBox consent=new CheckBox(this);
                consent.setText(getString(R.string.conversion));
                consent.setTextColor(ink());
                consent.setMinHeight(dp(48));
                consent.setChecked(r.convert);
                consent.setOnCheckedChangeListener((v,checked)->{r.convert=checked;render();});
                body.addView(consent);
            }
            button(getString(R.string.compare),v->compare(item),false);
            button(getString(R.string.skip),v->exclude(item),false);
        }
    }
    void home(){
        discardInputs();
        state.items.clear();
        state.results=state.settings=false;
        state.detail=null;
        buildHome();
    }
    @Override public void onBackPressed(){
        handleBack();
    }
    private void handleBack(){
        if(state.busy){state.cancel=true;state.pause(false);}
        else if(state.detail!=null){state.detail=null;render();}
        else if(state.settings || !state.items.isEmpty()) home();
        else super.onBackPressed();
    }

    static String suffix(File f){
        String name=f.getName();
        return name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
    }
    static String mime(File f){
        return switch(suffix(f)){
            case "jpg","jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "tiff" -> "image/tiff";
            case "webp" -> "image/webp";
            case "heic" -> "image/heic";
            case "avif" -> "image/avif";
            case "pdf" -> "application/pdf";
            default -> throw new IllegalArgumentException();
        };
    }
    static String outputFormat(File f){return "jpg".equals(suffix(f))?"JPEG":suffix(f).toUpperCase(Locale.ROOT);}
    void share(File file){send(file);}
    void shareAll(){send(null);}
    void send(File one){
        if(state.busy) return;
        try{
            ArrayList<Uri> streams=new ArrayList<>();
            Set<String> types=new LinkedHashSet<>();
            for(Item item:state.items){
                if(!item.verified()) continue;
                File f=item.report.copy;
                if(one!=null && !one.equals(f)) continue;
                if(!f.isFile()) throw new IllegalArgumentException();
                VerifiedFiles.touch(f);
                streams.add(FileProvider.getUriForFile(this,"com.nexvary.mc.copies",f));
                types.add(mime(f));
            }
            if(streams.isEmpty()) throw new IllegalArgumentException();
            String type=types.size()==1?types.iterator().next():types.contains("application/pdf")?"*/*":"image/*";
            Intent send=streams.size()==1?
                    new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM,streams.get(0)):
                    new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM,streams);
            ClipData clip=new ClipData("NEXVARY MC",types.toArray(new String[0]),new ClipData.Item(streams.get(0)));
            for(int n=1;n<streams.size();n++) clip.addItem(new ClipData.Item(streams.get(n)));
            send.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(clip);
            startActivity(Intent.createChooser(send,null));
        }catch(ActivityNotFoundException e){toast(R.string.no_handler);}
        catch(IOException|RuntimeException e){toast(R.string.failed);}
    }
    void openCopy(Item item){
        if(state.busy || !item.verified()) return;
        File f=item.report.copy;
        try{
            Uri u=FileProvider.getUriForFile(this,"com.nexvary.mc.copies",f);
            Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(u,mime(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            view.setClipData(ClipData.newRawUri("MC",u));
            startActivity(view);
        }catch(RuntimeException e){
            item.issue=new Diagnostic();
            item.issue.phase="OPEN_OUTPUT";
            item.issue.fail(e,item.report);
            toast(R.string.no_handler);
            render();
        }
    }
    void chooseTarget(Item item){
        if(state.busy || !item.verified()) return;
        state.exporting=item;
        File f=item.report.copy;
        try{
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(mime(f))
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,f.getName()),102);
        }catch(RuntimeException e){state.exporting=null;toast(R.string.no_handler);}
    }
    void exportCopy(Item item,Uri target){
        item.customTarget=true;
        Session session=state;
        ContentResolver cr=getApplicationContext().getContentResolver();
        session.run(Collections.singletonList(item),()->{
            item.saveFailed=false;
            session.progress(item,1);
            File f=item.report.copy;
            try(VerifiedFiles.Lease ignored=VerifiedFiles.acquire(f)){
                if(!"content".equals(target.getScheme()) || "com.nexvary.mc.copies".equals(target.getAuthority()))
                    throw new IOException();
                for(Item input:session.items) if(target.equals(input.uri)) throw new IOException();
                try(ParcelFileDescriptor p=Objects.requireNonNull(cr.openFileDescriptor(target,"rw"));
                    InputStream src=new FileInputStream(f)){
                    java.io.FileDescriptor fd=p.getFileDescriptor();
                    android.system.StructStat st=android.system.Os.fstat(fd);
                    if(!android.system.OsConstants.S_ISREG(st.st_mode) || st.st_size!=0) throw new IOException();
                    long count=0;
                    try{
                        byte[] block=new byte[32768];
                        for(int n;(n=src.read(block))!=-1;){
                            if(session.cancel || item.cancelled) throw new InterruptedIOException();
                            int written=android.system.Os.pwrite(fd,block,0,n,count);
                            count+=written;
                            if(written!=n) throw new IOException();
                        }
                        android.system.Os.fsync(fd);
                        session.progress(item,2);
                        try(InputStream check=new FileInputStream(f)){
                            byte[] actual=new byte[block.length];
                            long offset=0;
                            for(int n;(n=check.read(block))!=-1;){
                                if(session.cancel || item.cancelled) throw new InterruptedIOException();
                                if(android.system.Os.pread(fd,actual,0,n,offset)!=n)
                                    throw new IOException();
                                for(int i=0;i<n;i++) if(actual[i]!=block[i]) throw new IOException();
                                offset+=n;
                            }
                            if(offset!=count || android.system.Os.fstat(fd).st_size!=count) throw new IOException();
                        }
                        if(session.cancel || item.cancelled) throw new InterruptedIOException();
                    }catch(Exception e){
                        if(count>0 && android.system.Os.fstat(fd).st_size==count) android.system.Os.ftruncate(fd,0);
                        throw e;
                    }
                }
                item.saved=true;
            }catch(Exception|OutOfMemoryError e){
                if(e instanceof InterruptedIOException && (session.cancel || item.cancelled)){
                    item.cancelled=true;
                    return;
                }
                item.issue=new Diagnostic();
                item.issue.phase="SAVE";
                item.issue.fail(e,item.report);
                item.saveFailed=true;
            }finally{session.progress(item,3);}
        });
    }
    void save(Item item){saveCopies(item);}
    void saveAll(){saveCopies(null);}
    void saveCopies(Item one){saveCopies(one,false);}
    void saveCopies(Item one,boolean retryOnly){
        ContentResolver cr=getApplicationContext().getContentResolver();
        Session s=state;
        List<Item> jobs=new ArrayList<>();
        for(Item item:s.items)
            if((one==null || item==one) && item.verified() && !item.saved &&
                    (!retryOnly || (item.saveFailed && !item.customTarget))) jobs.add(item);
        if(jobs.isEmpty()) return;
        s.run(jobs,()->{
            for(Item item:jobs){
                s.progress(item,1);
                try{
                    s.checkpoint();
                    if(!s.cancel && !item.cancelled) {
                        item.customTarget=false;
                        saveCopy(cr,s,item);
                        if(item.saved) item.saveFailed=false;
                    }
                }catch(Exception|OutOfMemoryError e){item.issue=new Diagnostic();item.issue.phase="SAVE";item.issue.fail(e,item.report);item.saveFailed=true;s.notice=R.string.failed;}
                finally{
                    if(s.cancel && !item.saved && !item.saveFailed) item.cancelled=true;
                    s.progress(item,3);
                }
            }
        });
    }
    static void saveCopy(ContentResolver cr,Session s,Item item) throws IOException {
        File f=item.report.copy;
        try(VerifiedFiles.Lease ignored=VerifiedFiles.acquire(f)){
            if(!item.verified() || !f.isFile()) throw new IOException();
            String type=mime(f);
            ContentValues values=new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME,"MC-"+UUID.randomUUID()+"."+suffix(f));
            values.put(MediaStore.MediaColumns.MIME_TYPE,type);
            values.put(MediaStore.MediaColumns.IS_PENDING,1);
            Uri collection="application/pdf".equals(type)?MediaStore.Downloads.EXTERNAL_CONTENT_URI:MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            Uri target=Objects.requireNonNull(cr.insert(collection,values));
            // A malformed insert response never authorizes writing or deleting an existing input.
            if(!"content".equals(target.getScheme()) || !MediaStore.AUTHORITY.equals(target.getAuthority()) ||
                    target.getPathSegments().size()!=collection.getPathSegments().size()+1 ||
                    !target.getPathSegments().subList(1,collection.getPathSegments().size()).equals(collection.getPathSegments().subList(1,collection.getPathSegments().size())) ||
                    !Objects.requireNonNull(target.getLastPathSegment()).matches("[0-9]+")) throw new IOException();
            for(Item input:s.items) if(target.equals(input.uri)) throw new IOException();
            try{
                try(InputStream src=new FileInputStream(f);
                    OutputStream out=Objects.requireNonNull(cr.openOutputStream(target))){
                    if(!VerifiedFiles.transfer(src,out,()->s.cancel || item.cancelled)) return;
                }
                s.progress(item,2);
                try(InputStream in=Objects.requireNonNull(cr.openInputStream(target));
                    InputStream original=new FileInputStream(f)){
                    byte[] a=new byte[32768],b=new byte[a.length];
                    DataInputStream data=new DataInputStream(in);
                    for(int n;(n=original.read(a))!=-1;){
                        if(s.cancel || item.cancelled) return;
                        data.readFully(b,0,n);
                        for(int k=0;k<n;k++) if(a[k]!=b[k]) throw new IOException();
                    }
                    if(in.read()!=-1) throw new IOException();
                }
                values.clear();
                values.put(MediaStore.MediaColumns.IS_PENDING,0);
                if(s.cancel || item.cancelled) return;
                if(cr.update(target,values,null,null)!=1) throw new IOException();
                item.saved=true;
            }finally{
                if(!item.saved) cr.delete(target,null,null);
            }
        }
    }
    void confirmClear(){
        new AlertDialog.Builder(this).setTitle(R.string.clear).setMessage(R.string.clear_warning)
            .setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.clear,(dialog,which)->clear()).show();
    }
    void clear(){
        File dir=new File(getCacheDir(),"verified");
        Session s=state;
        s.run(Collections.emptyList(),()->{
            try{
                VerifiedFiles.clear(dir);
                for(Item x:s.items) if(x.report!=null) x.report.discard();
                s.items.clear();
                s.results=false;
                s.detail=null;
            }catch(IOException e){s.notice=R.string.failed;}
        });
    }
}
