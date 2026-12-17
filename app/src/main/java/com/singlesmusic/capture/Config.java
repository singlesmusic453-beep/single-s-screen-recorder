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
    private static int integer(SharedPreferences p,String key,int fallback,int min,int max){
        try{int value=p.getInt(key,fallback);return value<min||value>max?fallback:value;}
        catch(ClassCastException e){return fallback;}
    }
    private static boolean flag(SharedPreferences p,String key,boolean fallback){
        try{return p.getBoolean(key,fallback);}catch(ClassCastException e){return fallback;}
    }
    static Config read(Context c) {
        SharedPreferences p=c.getSharedPreferences("capture",0);
        Config x=new Config();
        x.resolution=integer(p,"resolution",0,0,2160); x.fps=integer(p,"fps",30,15,120); x.mbps=integer(p,"mbps",16,1,100);
        x.channels=integer(p,"channels",2,1,2); x.audioKbps=integer(p,"audioKbps",320,64,320);
        x.strict=flag(p,"strict",false);x.qualityBoost=flag(p,"qualityBoost",false);
        boolean migrate=!flag(p,"quality_v3",false);
        x.audio=integer(p,"audio",INTERNAL,0,3); x.countdown=integer(p,"countdown",3,0,60); x.orientation=integer(p,"orientation",0,0,2);
        x.limit=integer(p,"limit",0,0,1440); x.hevc=flag(p,"hevc",false); x.floating=flag(p,"floating",false); x.stopOnLock=flag(p,"stopOnLock",true);
        if(migrate){x.resolution=0;x.fps=30;x.mbps=16;x.channels=2;x.audioKbps=320;x.qualityBoost=false;}
        if(!flag(p,"smooth_v4",false)){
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
