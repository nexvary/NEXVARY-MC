package com.nexvary.mc;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import java.io.*;
import java.util.*;

/** Only the system-held task state knows the URIs. No persisted grants, bytes or prior consent. */
final class PendingReview {
    static final String LIST="mc.pending", KEY="mc.ticket";
    static final int MAX_CHARS=32768;
    private static final long TTL=86400000L;

    private static boolean allowed(Uri u){
        return u!=null && "content".equals(u.getScheme()) && u.getAuthority()!=null
                && !u.getAuthority().isEmpty() && !"com.nexvary.mc.copies".equals(u.getAuthority());
    }

    // Worker writes after a background completion. The only disk data is a sequence of
    // two-byte slots, scoped to a random snapshot. Never store paths or user content.
    static final class Ticket {
        final String id=UUID.randomUUID().toString();
        final IdentityHashMap<MainActivity.Item,Integer> slots=new IdentityHashMap<>();
        synchronized void completed(Context app,MainActivity.Item item){
            Integer slot=slots.remove(item);
            if(slot==null) return;
            try(DataOutputStream out=new DataOutputStream(new FileOutputStream(file(app,id),true))){
                out.writeShort(slot);
            }catch(IOException|SecurityException ignored){
                // A lost marker can offer another review, never an automatic clean or save.
            }
        }
    }

    private static File file(Context app,String id){
        return new File(app.getCacheDir(),"pending-"+id+".idx");
    }

    static void save(Bundle out,MainActivity.Session session){
        if(session.pending!=null){
            out.putAll(session.pending);
            return;
        }
        if(session.cancel || session.items.isEmpty()) return;
        ArrayList<String> list=new ArrayList<>();
        Ticket t=new Ticket();
        int chars=0;
        synchronized(session){
            for(MainActivity.Item item:session.items){
                if(item.saved || item.excluded || item.verified() || item.cancelled || item.error!=0 || !allowed(item.uri)) continue;
                String uri=item.uri.toString();
                if(uri.length()>MAX_CHARS-chars || list.size()>=1000) return;
                chars+=uri.length();
                t.slots.put(item,list.size());
                list.add(uri);
            }
            if(list.isEmpty()) return;
            out.putStringArrayList(LIST,list);
            out.putString(KEY,t.id);
            out.putLong("mc.created",System.currentTimeMillis());
            session.ticket=t;
        }
    }

    static Bundle extract(Bundle in){
        if(in==null || !in.containsKey(KEY)) return null;
        Bundle result=new Bundle();
        result.putString(KEY,in.getString(KEY));
        result.putStringArrayList(LIST,in.getStringArrayList(LIST));
        result.putLong("mc.created",in.getLong("mc.created"));
        return result;
    }

    static List<Uri> read(Context app,Bundle bundle) throws IOException {
        String id=bundle.getString(KEY);
        ArrayList<String> raw=bundle.getStringArrayList(LIST);
        long age=System.currentTimeMillis()-bundle.getLong("mc.created");
        if(id==null || !id.matches("[0-9a-f-]{36}") || raw==null || raw.size()>1000 || age<0 || age>TTL)
            return Collections.emptyList();
        BitSet done=new BitSet();
        File f=file(app,id);
        if(f.exists()){
            long n=f.length();
            if(n>2L*raw.size() || n%2!=0) throw new IOException();
            try(DataInputStream in=new DataInputStream(new FileInputStream(f))){
                for(int i=0;i<n/2;i++){
                    int slot=in.readUnsignedShort();
                    if(slot>=raw.size()) throw new IOException();
                    done.set(slot);
                }
            }
        }
        int chars=0;
        List<Uri> uris=new ArrayList<>();
        for(int i=0;i<raw.size();i++){
            String s=raw.get(i);
            if(s==null || s.length()>MAX_CHARS-chars) throw new IOException();
            chars+=s.length();
            Uri uri=Uri.parse(s);
            if(!allowed(uri)) throw new IOException();
            if(!done.get(i)) uris.add(uri);
        }
        return uris;
    }
}
