package com.singlesmusic.capture;

import android.content.Context;
import android.graphics.Color;
final class CaptureTheme {
    final String name,description;final int bg,panel,soft,border,ink,muted,accent,positive,onAccent;final boolean light;final int style;
    CaptureTheme(String n,String d,int bg,int panel,int soft,int border,int ink,int muted,int accent,int positive,boolean light,int style){
        name=n;description=d;this.bg=bg;this.panel=panel;this.soft=soft;this.border=border;this.ink=ink;this.muted=muted;this.accent=accent;this.positive=positive;this.light=light;this.style=style;
        double lum=.2126*linear(Color.red(accent))+.7152*linear(Color.green(accent))+.0722*linear(Color.blue(accent));
        onAccent=lum>.179?0xff08090c:Color.WHITE;
    }
    private static double linear(int channel){double x=channel/255.0;return x<=.04045?x/12.92:Math.pow((x+.055)/1.055,2.4);}
    static final CaptureTheme[] ALL={
        new CaptureTheme("Obsidian","Charcoal · coral",0xff0b0c11,0xff171920,0xff22252e,0xff30333e,0xfff6f6fa,0xffa3a8b8,0xffff747e,0xff92e5b6,false,R.style.ThemeObsidian),
        new CaptureTheme("Monochrome","Pure black · silver",0xff080808,0xff151515,0xff222222,0xff383838,0xfffafafa,0xffb5b5b5,0xffededed,0xffb9ebc8,false,R.style.ThemeMonochrome),
        new CaptureTheme("Royal Gold","Espresso · champagne",0xff120f0b,0xff201a14,0xff30271b,0xff443725,0xfffff3da,0xffc3af8d,0xffe8bb65,0xffb4d9a0,false,R.style.ThemeGold),
        new CaptureTheme("Aurora","Ink · electric violet",0xff0d0b1b,0xff1a1731,0xff282248,0xff393263,0xfff4efff,0xffb2a9d5,0xffae9bff,0xff78e7d3,false,R.style.ThemeAurora),
        new CaptureTheme("Midnight","Navy · ice blue",0xff080f20,0xff142239,0xff1d304d,0xff30496a,0xffedf5ff,0xffa5b9d5,0xff80bfff,0xff7dddc3,false,R.style.ThemeMidnight),
        new CaptureTheme("Crimson","Oxide · red",0xff150b10,0xff24151c,0xff36202b,0xff563041,0xffffedf3,0xffcaa5b2,0xffff8197,0xffade4ba,false,R.style.ThemeCrimson),
        new CaptureTheme("Ocean","Deep teal · mint",0xff071618,0xff10272b,0xff1c3639,0xff315258,0xffeafffa,0xffa3c1bd,0xff69e5c4,0xffa3ebad,false,R.style.ThemeOcean),
        new CaptureTheme("Ivory","Porcelain · ink",0xfff2f1ed,0xffffffff,0xffe7e6e1,0xffd2d2cb,0xff191b22,0xff59616c,0xff294e8f,0xff12674b,true,R.style.ThemeIvory),
        new CaptureTheme("AMOLED","True black · pearl",0xff000000,0xff0b0b0b,0xff171717,0xff262626,0xffffffff,0xffbfbfbf,0xfff9f9ff,0xff97ebbd,false,R.style.ThemeMonochrome),
        new CaptureTheme("Liquid Glass","Frosted · sapphire",0xff0b1020,0xff172338,0xff223348,0xff435879,0xfff2f8ff,0xffb6cce2,0xff8bd7ff,0xff92ebd3,false,R.style.ThemeMidnight)
    };
    static CaptureTheme selected(Context c){return ALL[index(c)];}
    static int index(Context c){
        try{return Math.max(0,Math.min(ALL.length-1,c.getSharedPreferences("studio",0).getInt("theme",0)));}
        catch(ClassCastException e){return 0;}
    }
    static void select(Context c,int i){c.getSharedPreferences("studio",0).edit().putInt("theme",i).apply();}
    static int blend(int a,int b,float amount){return Color.rgb(Math.round(Color.red(a)*(1-amount)+Color.red(b)*amount),Math.round(Color.green(a)*(1-amount)+Color.green(b)*amount),Math.round(Color.blue(a)*(1-amount)+Color.blue(b)*amount));}
}
