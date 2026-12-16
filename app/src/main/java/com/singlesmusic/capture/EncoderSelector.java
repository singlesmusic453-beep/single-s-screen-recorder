package com.singlesmusic.capture;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.util.Log;
import android.view.Surface;
import java.util.*;

final class EncoderSelector {
    interface Canceled { boolean canceled(); }
    static final class Result {
        final MediaCodec codec;final Surface surface;final int width,height,fps,bitrate;final String mime;
        Result(MediaCodec c,Surface s,int w,int h,int f,int b,String m){codec=c;surface=s;width=w;height=h;fps=f;bitrate=b;mime=m;}
        String label(){return width+"×"+height+" • "+fps+" fps • "+(mime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC)?"HEVC":"AVC");}
    }
    static Result select(Config cfg,int initialW,int initialH,Canceled cancel) throws Exception {
        MediaCodecInfo[] all=new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
        String[] mimes=cfg.hevc?new String[]{MediaFormat.MIMETYPE_VIDEO_HEVC,MediaFormat.MIMETYPE_VIDEO_AVC}:new String[]{MediaFormat.MIMETYPE_VIDEO_AVC};
        ArrayList<MediaCodecInfo> codecs=new ArrayList<>();
        for(MediaCodecInfo info:all)if(info.isEncoder()&&!info.isAlias())codecs.add(info);
        // Try hardware before slower software encoding. Codec capability checks are hints,
        // and configure/start is the final authority on vendor-specific support.
        codecs.sort(Comparator.comparing((MediaCodecInfo c)->!c.isHardwareAccelerated()));
        List<ProfilePlan.Size> ladder=ProfilePlan.ladder(initialW,initialH);
        HashSet<String> tried=new HashSet<>();
        int attempts=0;
        for(boolean hardware:new boolean[]{true,false}){
            for(String mime:mimes){
                for(ProfilePlan.Size size:ladder){
                    for(int fps:ProfilePlan.frameRates(cfg.fps)){
                        for(MediaCodecInfo info:codecs){
                            if(cancel.canceled())throw new IllegalStateException("Recording canceled");
                            if(info.isHardwareAccelerated()!=hardware)continue;
                            MediaCodecInfo.CodecCapabilities caps;
                            try{caps=info.getCapabilitiesForType(mime);}catch(IllegalArgumentException bad){continue;}
                            boolean surfaceCapable=false;
                            for(int format:caps.colorFormats)if(format==MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface){surfaceCapable=true;break;}
                            if(!surfaceCapable)continue;
                            MediaCodecInfo.VideoCapabilities vc=caps.getVideoCapabilities();
                            if(vc==null)continue;
                            int w=ProfilePlan.alignDown(size.width,vc.getWidthAlignment()),h=ProfilePlan.alignDown(size.height,vc.getHeightAlignment());
                            if(w<128||h<128)continue;
                            if(!hardware&&(Math.max(w,h)>1280||fps>30))continue;
                            // A portrait display can exceed the encoder's largest allowed edge.
                            // Downshift size/rate before calling configure; actual configure can still fail.
                            boolean supported=false;
                            try{supported=vc.areSizeAndRateSupported(w,h,fps);}catch(RuntimeException ignored){}
                            if(!supported)continue;
                            String key=info.getName()+"/"+w+"/"+h+"/"+fps;
                            if(!tried.add(key))continue;
                            int br=vc.getBitrateRange().clamp(ProfilePlan.bitrate(cfg.mbps*1_000_000,w,h,fps,initialW,initialH,cfg.fps));
                            Result result=attempt(info.getName(),mime,w,h,fps,br);
                            if(result!=null)return result;
                            if(++attempts>=40)break;
                        }
                        if(attempts>=40)break;
                    }
                    if(attempts>=40)break;
                }
                if(attempts>=40)break;
            }
            if(attempts>=40)break;
        }
        // Some vendor encoders underreport portrait support. Try conservative
        // aligned AVC configurations directly without findEncoderForFormat().
        for(ProfilePlan.Size size:ladder){
            if(Math.max(size.width,size.height)>1280)continue;
            for(MediaCodecInfo info:codecs){
                if(cancel.canceled())throw new IllegalStateException("Recording canceled");
                try {
                    MediaCodecInfo.VideoCapabilities vc=info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).getVideoCapabilities();
                    if(vc==null)continue;
                    int w=ProfilePlan.alignDown(size.width,vc.getWidthAlignment()),h=ProfilePlan.alignDown(size.height,vc.getHeightAlignment());
                    if(w<128||h<128)continue;
                    String key=info.getName()+"/"+w+"/"+h+"/30";
                    if(!tried.add(key))continue;
                    int br=vc.getBitrateRange().clamp(ProfilePlan.bitrate(Math.min(cfg.mbps,6)*1_000_000,w,h,30,initialW,initialH,cfg.fps));
                    Result result=attempt(info.getName(),MediaFormat.MIMETYPE_VIDEO_AVC,w,h,30,br);
                    if(result!=null)return result;
                }catch(RuntimeException ignored){}
            }
        }
        // Last resort: ask Android for its default AVC encoder directly.
        for(ProfilePlan.Size size:ladder){
            if(cancel.canceled())throw new IllegalStateException("Recording canceled");
            if(Math.max(size.width,size.height)>1280||Math.max(size.width,size.height)<480)continue;
            int w=ProfilePlan.alignDown(size.width,16),h=ProfilePlan.alignDown(size.height,16);
            if(w<128||h<128)continue;
            Result result=attempt(null,MediaFormat.MIMETYPE_VIDEO_AVC,w,h,30,Math.min(cfg.mbps,4)*1_000_000);
            if(result!=null)return result;
        }
        throw new IllegalStateException("No compatible screen video encoder could start. Close other camera/recording apps and try again.");
    }
    private static Result attempt(String name,String mime,int w,int h,int fps,int bitrate){
        MediaCodec codec=null;Surface surface=null;boolean started=false;
        try{
            MediaFormat f=MediaFormat.createVideoFormat(mime,w,h);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            f.setInteger(MediaFormat.KEY_FRAME_RATE,fps);
            f.setInteger(MediaFormat.KEY_BIT_RATE,bitrate);
            f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
            codec=name==null?MediaCodec.createEncoderByType(mime):MediaCodec.createByCodecName(name);codec.configure(f,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
            surface=codec.createInputSurface();codec.start();started=true;
            Log.i("SingleSCapture","Selected "+name+" "+w+"x"+h+" @"+fps);
            return new Result(codec,surface,w,h,fps,bitrate,mime);
        }catch(Exception e){
            Log.w("SingleSCapture","Encoder rejected "+name+" "+w+"x"+h+" @"+fps+": "+e.getClass().getSimpleName());
            if(codec!=null){if(started)try{codec.stop();}catch(Exception ignored){}try{codec.release();}catch(Exception ignored){}}
            if(surface!=null)try{surface.release();}catch(Exception ignored){}
            return null;
        }
    }
}
