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
        final MediaCodec codec;final Surface surface;final int width,height,fps,bitrate;final String mime;final boolean rotated,hardware;
        Result(MediaCodec c,Surface s,int w,int h,int f,int b,String m,boolean rot,boolean hw){codec=c;surface=s;width=w;height=h;fps=f;bitrate=b;mime=m;rotated=rot;hardware=hw;}
        String label(){return width+"×"+height+" • "+fps+" fps • "+String.format(Locale.US,"%.1f Mb/s",bitrate/1e6)+" • "+(mime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC)?"HEVC":"AVC");}
    }
    private static final class Candidate {
        final String name,mime;final int w,h,fps,bitrate;final boolean rotate,hw,reported,vbr;
        Candidate(String name,String mime,int w,int h,int fps,int bitrate,boolean rotate,boolean hw,boolean reported,boolean vbr){
            this.name=name;this.mime=mime;this.w=w;this.h=h;this.fps=fps;this.bitrate=bitrate;this.rotate=rotate;this.hw=hw;this.reported=reported;this.vbr=vbr;
        }
        String key(){return name+"/"+mime+"/"+w+"/"+h+"/"+fps+"/"+rotate;}
    }
    static Result select(Config cfg,int initialW,int initialH,Canceled cancel) throws Exception {
        MediaCodecInfo[] all=new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
        String[] mimes=cfg.hevc?new String[]{MediaFormat.MIMETYPE_VIDEO_HEVC,MediaFormat.MIMETYPE_VIDEO_AVC}:new String[]{MediaFormat.MIMETYPE_VIDEO_AVC,MediaFormat.MIMETYPE_VIDEO_HEVC};
        List<ProfilePlan.Size> sizes=cfg.strict?Collections.singletonList(new ProfilePlan.Size(initialW,initialH)):ProfilePlan.ladder(initialW,initialH);
        HashSet<String> tried=new HashSet<>();
        for(ProfilePlan.Size size:sizes){
            if(cancel.canceled())throw new IllegalStateException("Recording canceled");
            ArrayList<Candidate> pool=new ArrayList<>();
            for(String mime:mimes){
                for(MediaCodecInfo info:all){
                    if(!info.isEncoder()||info.isAlias())continue;
                    boolean hw=info.isHardwareAccelerated();
                    MediaCodecInfo.CodecCapabilities caps;
                    try{caps=info.getCapabilitiesForType(mime);}catch(RuntimeException e){continue;}
                    boolean supportsSurface=false;
                    for(int color:caps.colorFormats)if(color==MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)supportsSurface=true;
                    MediaCodecInfo.VideoCapabilities vc=caps.getVideoCapabilities();
                    if(!supportsSurface||vc==null)continue;
                    boolean vbr=false;
                    try{vbr=caps.getEncoderCapabilities().isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);}catch(RuntimeException ignored){}
                    // Prefer the original dimensions, then minimal alignment only in best-available mode.
                    for(boolean rotated:new boolean[]{false,true}){
                        int encW=rotated?size.height:size.width,encH=rotated?size.width:size.height;
                        int aw=ProfilePlan.alignDown(encW,vc.getWidthAlignment()),ah=ProfilePlan.alignDown(encH,vc.getHeightAlignment());
                        int[][] options=cfg.strict?new int[][]{{encW,encH}}:new int[][]{{encW,encH},{aw,ah}};
                        for(int[] dims:options){
                            int w=dims[0],h=dims[1];if(w<128||h<128)continue;
                            for(int fps:ProfilePlan.frameRates(cfg.fps)){
                                if(!hw&&fps>30)continue;
                                boolean reported=false;
                                try{reported=vc.areSizeAndRateSupported(w,h,fps);}catch(RuntimeException ignored){}
                                // Vendor tables occasionally underreport valid rotated screen sizes.
                                // Try unreported hardware profiles at 30/24 fps, and only advertised software profiles.
                                if(!reported&&(!hw||fps>30))continue;
                                int requested=ProfilePlan.highFidelityBitrate(cfg.mbps*1_000_000,w,h,fps,cfg.qualityBoost);
                                int br=vc.getBitrateRange().clamp(requested);
                                pool.add(new Candidate(info.getName(),mime,w,h,fps,br,rotated,hw,reported,vbr));
                            }
                        }
                    }
                }
            }
            // Resolution dominates, including rotated codec output. Prefer hardware,
            // advertised support, requested frame rate and codec, then quality bitrate.
            pool.sort(Comparator.comparing((Candidate c)->!c.hw)
                .thenComparingInt(c->-(c.w*c.h))
                .thenComparing(c->!c.reported)
                .thenComparingInt(c->-c.fps)
                .thenComparing(c->!mimes[0].equals(c.mime))
                .thenComparing(c->c.rotate)
                .thenComparingInt(c->-c.bitrate));
            int attempts=0;
            for(Candidate c:pool){
                if(cancel.canceled())throw new IllegalStateException("Recording canceled");
                if(!tried.add(c.key()))continue;
                Result r=attempt(c);
                if(r!=null)return r;
                // Avoid an endless vendor codec probe loop.
                if(++attempts>=32)break;
            }
        }
        if(!cfg.strict){
            // Conservative direct default encoder fallback; do not automatically reduce requested bitrate.
            for(ProfilePlan.Size size:sizes){
                if(Math.max(size.width,size.height)>1280||Math.max(size.width,size.height)<480)continue;
                if(cancel.canceled())throw new IllegalStateException("Recording canceled");
                for(boolean rot:new boolean[]{false,true}){
                    int w=ProfilePlan.alignDown(rot?size.height:size.width,16),h=ProfilePlan.alignDown(rot?size.width:size.height,16);
                    if(w<128||h<128)continue;
                    int br=ProfilePlan.highFidelityBitrate(cfg.mbps*1_000_000,w,h,30,cfg.qualityBoost);
                    Result r=attempt(new Candidate(null,MediaFormat.MIMETYPE_VIDEO_AVC,w,h,30,br,rot,true,false,false));
                    if(r==null)r=attempt(new Candidate(null,MediaFormat.MIMETYPE_VIDEO_AVC,w,h,30,8_000_000,rot,true,false,false));
                    if(r!=null)return r;
                }
            }
        }
        if(cfg.strict)throw new IllegalStateException("The device encoder cannot start "+initialW+"×"+initialH+" at this profile. Disable Exact resolution or lower FPS.");
        throw new IllegalStateException("No compatible video encoder could start. Close other camera or recorder apps and retry.");
    }
    private static Result attempt(Candidate candidate){
        MediaCodec codec=null;Surface surface=null;boolean started=false;
        try{
            MediaFormat f=MediaFormat.createVideoFormat(candidate.mime,candidate.w,candidate.h);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            f.setInteger(MediaFormat.KEY_FRAME_RATE,candidate.fps);
            f.setInteger(MediaFormat.KEY_BIT_RATE,candidate.bitrate);
            f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
            if(candidate.vbr)f.setInteger(MediaFormat.KEY_BITRATE_MODE,MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
            codec=candidate.name==null?MediaCodec.createEncoderByType(candidate.mime):MediaCodec.createByCodecName(candidate.name);
            codec.configure(f,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);surface=codec.createInputSurface();codec.start();started=true;
            int actualW=candidate.rotate?candidate.h:candidate.w,actualH=candidate.rotate?candidate.w:candidate.h;
            Log.i("SingleSCapture","Selected "+candidate.name+" "+actualW+"x"+actualH+" @"+candidate.fps+" ("+candidate.bitrate+"bps; rotated="+candidate.rotate+")");
            return new Result(codec,surface,actualW,actualH,candidate.fps,candidate.bitrate,candidate.mime,candidate.rotate,candidate.hw);
        }catch(Exception e){
            Log.w("SingleSCapture","Rejected "+candidate.name+" "+candidate.w+"x"+candidate.h+" @"+candidate.fps+" : "+e.getClass().getSimpleName());
            if(codec!=null){if(started)try{codec.stop();}catch(Exception ignored){}try{codec.release();}catch(Exception ignored){}}
            if(surface!=null)try{surface.release();}catch(Exception ignored){}
            return null;
        }
    }
}
