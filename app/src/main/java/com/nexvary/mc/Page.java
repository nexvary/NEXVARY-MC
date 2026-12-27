package com.nexvary.mc;

import android.app.Activity;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.Locale;

abstract class Page extends Activity {
    LinearLayout body;
    static final String THEME_KEY="appearance";
    static final String[] THEMES={"system","light","dark"};
    static int themeIndex(SharedPreferences prefs){
        String saved=prefs.getString(THEME_KEY,THEMES[0]);
        for(int i=1;i<THEMES.length;i++) if(THEMES[i].equals(saved)) return i;
        return 0;
    }
    @Override protected void attachBaseContext(Context base){
        SharedPreferences prefs=base.getSharedPreferences("ui",0);
        String tag=prefs.getString("locale","");
        int mode=themeIndex(prefs);
        if(!tag.isEmpty() || mode!=0){
            // Override only the chosen fields. Inherit font scale, rotation and device type.
            Configuration config=new Configuration();
            if(!tag.isEmpty()) config.setLocale(Locale.forLanguageTag(tag));
            if(mode!=0) config.uiMode=mode==2?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO;
            base=base.createConfigurationContext(config);
        }
        super.attachBaseContext(base);
    }
    int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    boolean dark(){
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
    }
    int ink(){return dark()?0xffeff8ff:0xff112b3a;}
    int accent(){return dark()?0xff74d7f9:0xff00647d;}
    void page(){
        ScrollView scroll=new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        int direction=getResources().getConfiguration().getLayoutDirection();
        scroll.setLayoutDirection(direction);
        scroll.setTextDirection(direction==View.LAYOUT_DIRECTION_RTL?View.TEXT_DIRECTION_RTL:View.TEXT_DIRECTION_LTR);
        body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int inset=Math.max(dp(16),(getResources().getDisplayMetrics().widthPixels-dp(640))/2);
        body.setPadding(inset,dp(16),inset,dp(64));
        scroll.addView(body);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(dark()?0xff0c1319:0xfff5faff);
        setContentView(scroll);
    }
    void logo(int size){
        ImageView icon=new ImageView(this);
        icon.setImageResource(R.drawable.lens);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(size),dp(size));
        p.gravity=Gravity.CENTER;
        body.addView(icon,p);
    }
    TextView text(String value,int size){
        TextView t=new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(size>19?ink():(dark()?0xffc5d9e8:0xff375769));
        t.setPadding(0,dp(8),0,dp(10));
        t.setLineSpacing(0,1.14f);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        body.addView(t);
        if(size>19) t.setAccessibilityHeading(true);
        return t;
    }
    void button(String title,View.OnClickListener click,boolean primary){
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setSingleLine(false);
        b.setMaxLines(Integer.MAX_VALUE);
        b.setEllipsize(null);
        b.setText(title);
        b.setTextSize(16);
        b.setMinHeight(dp(48));
        b.setTextColor(primary?0xff06202b:ink());
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(primary?0xff74d7f9:(dark()?0xff203342:0xffdfedf5));
        shape.setCornerRadius(dp(14));
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x446fb9fb),shape,null));
        b.setPadding(dp(10),dp(8),dp(10),dp(8));
        b.setOnClickListener(click);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.setMargins(0,dp(4),0,dp(4));
        body.addView(b,p);
    }
    void toast(int key){Toast.makeText(this,key,Toast.LENGTH_LONG).show();}
}
