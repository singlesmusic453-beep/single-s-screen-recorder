package com.singlesmusic.capture;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.util.DisplayMetrics;

final class Config {
    static final int NONE=0, MIC=1, INTERNAL=2, BOTH=3;
    int resolution=0, fps=30, mbps=16, audio=INTERNAL, countdown=3, orientation=0, limit=0;
    int channels=2,audioKbps=320;
    boolean strict=false,qualityBoost=false;
    boolean hevc=false, floating=false, stopOnLock=true;
    static Config read(Context c) {
        SharedPreferences p=c.getSharedPreferences("capture",0);
        Config x=new Config();
        x.resolution=p.getInt("resolution",0); x.fps=p.getInt("fps",30); x.mbps=p.getInt("mbps",16);
        x.channels=p.getInt("channels",2)==1?1:2; x.audioKbps=p.getInt("audioKbps",320);
        x.strict=p.getBoolean("strict",false);x.qualityBoost=p.getBoolean("qualityBoost",false);
        boolean migrate=!p.getBoolean("quality_v3",false);
        x.audio=p.getInt("audio",INTERNAL); x.countdown=p.getInt("countdown",3); x.orientation=p.getInt("orientation",0);
        x.limit=p.getInt("limit",0); x.hevc=p.getBoolean("hevc",false); x.floating=p.getBoolean("floating",false); x.stopOnLock=p.getBoolean("stopOnLock",true);
        if(migrate){x.resolution=0;x.fps=30;x.mbps=16;x.channels=2;x.audioKbps=320;x.qualityBoost=false;}
        if(!p.getBoolean("smooth_v4",false)){
            // Replace V3's standard native profile, but preserve deliberate custom/highest settings.
            if(x.resolution==0&&x.fps==30&&x.mbps==32&&!x.strict&&x.qualityBoost){x.mbps=16;x.qualityBoost=false;}
            x.save(c);
        }
        return x;
    }
    void save(Context c) {
        c.getSharedPreferences("capture",0).edit().putBoolean("quality_v3",true).putBoolean("smooth_v4",true).putInt("channels",channels).putInt("audioKbps",audioKbps).putBoolean("strict",strict).putBoolean("qualityBoost",qualityBoost).putInt("resolution",resolution).putInt("fps",fps).putInt("mbps",mbps).putInt("audio",audio).putInt("countdown",countdown).putInt("orientation",orientation).putInt("limit",limit).putBoolean("hevc",hevc).putBoolean("floating",floating).putBoolean("stopOnLock",stopOnLock).apply();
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
