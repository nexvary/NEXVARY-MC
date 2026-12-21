package com.nexvary.mc;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import androidx.core.content.FileProvider;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Page {
    static final String[] LANGS={"English","العربية","Türkçe","Español","Deutsch","Italiano","Français","اردو","فارسی","Русский"};
    static final String[] TAGS={"en","ar","tr","es","de","it","fr","ur","fa","ru"};
    static class Item {
        final Uri uri;
        MetadataCleaner.Report report;
        int error;
        boolean saved;
        Item(Uri uri){this.uri=uri;}
    }
    static class Session {
        final ExecutorService worker=Executors.newSingleThreadExecutor();
        final List<Item> items=new ArrayList<>();
        final Handler main=new Handler(Looper.getMainLooper());
        MainActivity owner;
        volatile boolean cancel;
        volatile int notice;
        boolean busy,results;
        void run(Runnable task){
            busy=true;
            cancel=false;
            owner.render();
            worker.execute(()->{
                try{task.run();}
                catch(RuntimeException|OutOfMemoryError e){notice=R.string.failed;}
                finally{
                    main.post(()->{
                        busy=false;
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
        if(fresh) state=new Session();
        state.owner=this;
        render();
        if(fresh){
            Session session=state;
            Context app=getApplicationContext();
            session.worker.execute(()->{
                try{MetadataCleaner.recover(app);}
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
    @Override public Object onRetainNonConfigurationInstance(){return state;}
    @Override protected void onDestroy(){
        state.owner=null;
        if(!isChangingConfigurations()){state.cancel=true;state.worker.shutdownNow();}
        super.onDestroy();
    }
    void buildHome(){
        page();
        logo(124);
        text(getString(R.string.app_name),30);
        text(getString(R.string.about_text),17);
        button(getString(R.string.select_photos),v->pickImages(),true);
        button(getString(R.string.language),v->new AlertDialog.Builder(this).setTitle(R.string.language)
            .setItems(LANGS,(d,w)->{
                getSharedPreferences("ui",0).edit().putString("locale",TAGS[w]).apply();
                recreate();
            }).show(),false);
        button(getString(R.string.about),v->startActivity(new Intent(this,AboutActivity.class)),false);
        button(getString(R.string.clear),v->clear(),false);
        text(getString(R.string.offline_note),14);
    }
    void pickImages(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/jpeg")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).addCategory(Intent.CATEGORY_OPENABLE);
        try{startActivityForResult(i,100);}catch(RuntimeException e){toast(R.string.no_handler);}
    }
    @Override protected void onActivityResult(int r,int c,Intent data){
        super.onActivityResult(r,c,data);
        if(r==100 && c==RESULT_OK && data!=null) receive(data);
    }
    void receive(Intent i){
        try{
            List<Uri> list=new ArrayList<>();
            ClipData clip=i.getClipData();
            if(clip!=null){
                if(clip.getItemCount()>100) throw new IllegalArgumentException();
                for(int n=0;n<clip.getItemCount();n++) list.add(clip.getItemAt(n).getUri());
            }else if(Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())){
                list=i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            }else list.add(i.getData()!=null?i.getData():i.getParcelableExtra(Intent.EXTRA_STREAM));
            if(list==null || list.isEmpty() || list.size()>100) throw new IllegalArgumentException();
            showReview(list);
        }catch(RuntimeException e){toast(R.string.unsupported);}
    }
    void showReview(List<Uri> list){
        state.items.clear();
        state.results=false;
        for(Uri u:list) state.items.add(new Item(u));
        process(false);
    }
    void process(boolean clean){
        Context app=getApplicationContext();
        Session s=state;
        s.run(()->{
            for(Item item:s.items){
                if(item.error!=0) continue;
                if(s.cancel){item.error=R.string.cancel;continue;}
                try{
                    if(clean) item.report.copy=MetadataCleaner.clean(app,item.uri,item.report);
                    else item.report=MetadataCleaner.preview(app,item.uri);
                }catch(MetadataCleaner.Unsupported e){item.error=R.string.unsupported;}
                catch(Exception|OutOfMemoryError e){item.error=R.string.failed;}
            }
            s.results=clean;
        });
    }
    void render(){
        if(state.busy){
            page();
            text(getString(R.string.working),24);
            if(!state.items.isEmpty()) button(getString(R.string.cancel),v->state.cancel=true,false);
            return;
        }
        if(state.notice!=0){toast(state.notice);state.notice=0;}
        if(state.items.isEmpty()){buildHome();return;}
        page();
        button(getString(R.string.back),v->home(),false);
        text(getString(state.results?R.string.results:R.string.review_metadata),25);
        text(getString(R.string.partial),14);
        int n=0;
        boolean eligible=false;
        for(Item item:state.items){
            text("#"+(++n),20);
            MetadataCleaner.Report r=item.report;
            if(r!=null){
                List<String> labels=new ArrayList<>(r.fields);
                for(int key:r.labels) labels.add(getString(key));
                text(getString(R.string.before)+" · "+(labels.isEmpty()?"—":String.join(" · ",labels)),16);
            }
            if(item.error!=0 || r==null) text(getString(item.error==0?R.string.failed:item.error),16);
            else if(r.copy!=null){
                text(getString(R.string.after),16);
                if(item.saved) text(getString(R.string.saved),15);
                else button(getString(R.string.save),v->save(item),true);
                button(getString(R.string.share),v->share(r.copy),false);
            }else eligible=true;
        }
        if(!state.results && eligible) button(getString(R.string.clean),v->process(true),true);
        if(state.results){
            button(getString(R.string.clean_more),v->pickImages(),false);
            button(getString(R.string.clear),v->clear(),false);
        }
    }
    void home(){state.items.clear();state.results=false;buildHome();}
    @Override public void onBackPressed(){
        if(state.busy) state.cancel=true;
        else if(!state.items.isEmpty()) home();
        else super.onBackPressed();
    }
    void share(File file){
        if(!file.isFile()){toast(R.string.failed);return;}
        Uri u=FileProvider.getUriForFile(this,"com.nexvary.mc.copies",file);
        Intent send=new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM,u)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri("JPEG",u));
        try{startActivity(Intent.createChooser(send,null));}catch(RuntimeException e){toast(R.string.no_handler);}
    }
    void save(Item item){
        ContentResolver cr=getContentResolver();
        Session s=state;
        s.run(()->{
            Uri target=null;
            try{
                ContentValues values=new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME,"MC-"+UUID.randomUUID()+".jpg");
                values.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");
                values.put(MediaStore.Images.Media.IS_PENDING,1);
                target=Objects.requireNonNull(cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values));
                File f=item.report.copy;
                try(OutputStream out=Objects.requireNonNull(cr.openOutputStream(target))){Files.copy(f.toPath(),out);}
                try(InputStream in=Objects.requireNonNull(cr.openInputStream(target));
                    InputStream original=new FileInputStream(f)){
                    byte[] a=new byte[32768],b=new byte[a.length];
                    DataInputStream data=new DataInputStream(in);
                    for(int n;(n=original.read(a))!=-1;){
                        data.readFully(b,0,n);
                        for(int k=0;k<n;k++) if(a[k]!=b[k]) throw new IOException();
                    }
                    if(in.read()!=-1 || s.cancel) throw new IOException();
                }
                values.clear();
                values.put(MediaStore.Images.Media.IS_PENDING,0);
                if(cr.update(target,values,null,null)!=1) throw new IOException();
                item.saved=true;
            }catch(Exception e){
                s.notice=R.string.failed;
                if(target!=null) cr.delete(target,null,null);
            }
        });
    }
    void clear(){
        File dir=new File(getCacheDir(),"verified");
        Session s=state;
        s.run(()->{
            try{
                if(dir.exists()) for(File f:Objects.requireNonNull(dir.listFiles())) Files.deleteIfExists(f.toPath());
                s.items.clear();
                s.results=false;
            }catch(IOException e){s.notice=R.string.failed;}
        });
    }
}
