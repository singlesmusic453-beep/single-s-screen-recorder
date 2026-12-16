package com.singlesmusic.capture;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.util.DisplayMetrics;

final class Config {
    static final int NONE=0, MIC=1, INTERNAL=2, BOTH=3;
    int resolution=1080, fps=30, mbps=12, audio=INTERNAL, countdown=3, orientation=0, limit=0;
    boolean hevc=false, floating=false, stopOnLock=true;
    static Config read(Context c) {
        SharedPreferences p=c.getSharedPreferences("capture",0);
        Config x=new Config();
        x.resolution=p.getInt("resolution",1080); x.fps=p.getInt("fps",30); x.mbps=p.getInt("mbps",12);
        x.audio=p.getInt("audio",INTERNAL); x.countdown=p.getInt("countdown",3); x.orientation=p.getInt("orientation",0);
        x.limit=p.getInt("limit",0); x.hevc=p.getBoolean("hevc",false); x.floating=p.getBoolean("floating",false); x.stopOnLock=p.getBoolean("stopOnLock",true);
        return x;
    }
    void save(Context c) {
        c.getSharedPreferences("capture",0).edit().putInt("resolution",resolution).putInt("fps",fps).putInt("mbps",mbps).putInt("audio",audio).putInt("countdown",countdown).putInt("orientation",orientation).putInt("limit",limit).putBoolean("hevc",hevc).putBoolean("floating",floating).putBoolean("stopOnLock",stopOnLock).apply();
    }
    boolean microphone(){return audio==MIC||audio==BOTH;}
    boolean internal(){return audio==INTERNAL||audio==BOTH;}
    int[] size(DisplayMetrics m) {
        int shortSide=Math.min(m.widthPixels,m.heightPixels);
        int longSide=Math.max(m.widthPixels,m.heightPixels);
        int s=resolution==0?shortSide:Math.min(resolution,shortSide);
        int l=(int)Math.round((double)longSide*s/shortSide);
        boolean landscape=orientation==2||(orientation==0&&m.widthPixels>m.heightPixels);
        return new int[]{(landscape?l:s)/2*2,(landscape?s:l)/2*2};
    }
}
