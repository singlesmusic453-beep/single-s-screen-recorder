package com.singlesmusic.capture;

import java.util.ArrayList;
import java.util.List;

/** Pure, deterministic quality ladder. Keep aspect ratio, never upscale. */
final class ProfilePlan {
    static final class Size {
        final int width,height;
        Size(int w,int h){width=w;height=h;}
    }
    static List<Size> ladder(int requestedWidth,int requestedHeight) {
        ArrayList<Size> result=new ArrayList<>();
        int longest=Math.max(requestedWidth,requestedHeight);
        for(int cap:new int[]{longest,2160,1920,1600,1440,1280,1080,960,720,640,480}){
            if(cap>longest||cap<=0)continue;
            int w=Math.max(2,(int)((long)requestedWidth*cap/longest))&~1;
            int h=Math.max(2,(int)((long)requestedHeight*cap/longest))&~1;
            boolean duplicate=false;
            for(Size s:result)if(s.width==w&&s.height==h){duplicate=true;break;}
            if(!duplicate)result.add(new Size(w,h));
        }
        return result;
    }
    static int alignDown(int dimension,int alignment){int a=Math.max(2,alignment);return dimension/a*a;}
    static int[] frameRates(int requested) {
        if(requested>60)return new int[]{requested,60,30,24};
        if(requested>30)return new int[]{requested,30,24};
        if(requested>24)return new int[]{requested,24};
        return new int[]{Math.max(15,requested)};
    }
    static int highFidelityBitrate(int requested,int w,int h,int fps,boolean boost){
        // Maintain the chosen bitrate instead of reducing it silently when resolution changes.
        long floor=(long)((double)w*h*fps*.28);
        return (int)Math.min(100_000_000L,Math.max(requested,boost?floor:0));
    }
    static int bitrate(int requested,int w,int h,int fps,int initialW,int initialH,int initialFps){
        double ratio=(double)w*h*fps/Math.max(1.0,(double)initialW*initialH*initialFps);
        return Math.min(requested,(int)Math.max(700_000,requested*ratio));
    }
}
