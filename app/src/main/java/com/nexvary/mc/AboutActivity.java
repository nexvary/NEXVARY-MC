package com.nexvary.mc;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.LinearLayout;

public class AboutActivity extends Page {
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        page();
        button(getString(R.string.back),v->finish(),false);
        logo(84);
        text(getString(R.string.about_text),16);
        link("NEXVARY MC",AppLinks.PROJECT);
        link("Nexvary.com",AppLinks.WEBSITE);
        link("Nexvary.net",AppLinks.WEBSITE_NET);
        link("GitHub",AppLinks.GITHUB);
        link("Facebook",AppLinks.FACEBOOK);
        link("YouTube",AppLinks.YOUTUBE);
        link("X",AppLinks.X);
        link("info@nexvary.com",AppLinks.EMAIL);
        text("Apache-2.0 · © NEXVARY",14);
    }
    void link(String label,String url){
        button("\u2066"+label+"\u2069",v->{
            try{
                startActivity(new Intent(AppLinks.EMAIL.equals(url)?Intent.ACTION_SENDTO:Intent.ACTION_VIEW,Uri.parse(url)));
            }catch(RuntimeException e){toast(R.string.no_handler);}
        },url.equals(AppLinks.PROJECT));
    }
}
