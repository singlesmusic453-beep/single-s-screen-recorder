package com.singlesmusic.capture;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.*;
import android.media.projection.MediaProjection;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.concurrent.ArrayBlockingQueue;

/** One MediaProjection per session. MediaCodec video + optional AAC, written directly to MP4. */
final class CaptureEngine implements Runnable {
    interface Listener { void ready(); void finished(boolean saved,String error); }
    private final Context context;
    private final MediaProjection projection;
    private final Config config;
    private final int width,height,density;
    private final ParcelFileDescriptor destination;
    private final Listener listener;
    private volatile boolean stop,paused,needKeyframe;
    private volatile long started,pausedAt,pausedTotal;
    private volatile String audioError;
    private MediaCodec video,aac;
    private MediaMuxer muxer;
    private Surface surface;
    private VirtualDisplay display;
    private AudioRecord mic,internal;
    private Thread audioThread;
    private final ArrayBlockingQueue<short[]> pcm=new ArrayBlockingQueue<>(64);
    private final ArrayList<Sample> pending=new ArrayList<>();
    private long pendingBytes,videoBase=-1,videoLast=-1,audioFrames;
    private int videoTrack=-1,audioTrack=-1,videoSamples;
    private boolean muxStarted,videoEos,audioEos,videoEndSent,audioEndSent;
    private static final int SR=48000,CHUNK=1024;
    CaptureEngine(Context context,MediaProjection p,Config c,int w,int h,int d,ParcelFileDescriptor f,Listener l){
        this.context=context.getApplicationContext();projection=p;config=c;width=w;height=h;density=d;destination=f;listener=l;
    }
    synchronized void toggle(){
        if(stop||started==0)return;
        if(paused){pausedTotal+=SystemClock.elapsedRealtime()-pausedAt;needKeyframe=true;paused=false;
            try{Bundle b=new Bundle();b.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME,0);video.setParameters(b);}catch(Exception ignored){}
        }else{pausedAt=SystemClock.elapsedRealtime();paused=true;pcm.clear();}
    }
    boolean paused(){return paused;}
    long elapsed(){long s=started;if(s==0)return 0;return Math.max(0,(paused?pausedAt:SystemClock.elapsedRealtime())-s-pausedTotal);}
    void stop(){stop=true;}
    private void stopAudio(){try{if(mic!=null)mic.stop();}catch(Exception ignored){}try{if(internal!=null)internal.stop();}catch(Exception ignored){}}
    private void setup() throws Exception {
        muxer=new MediaMuxer(destination.getFileDescriptor(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        String mime=config.hevc?MediaFormat.MIMETYPE_VIDEO_HEVC:MediaFormat.MIMETYPE_VIDEO_AVC;
        MediaFormat vf=MediaFormat.createVideoFormat(mime,width,height);
        vf.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        vf.setInteger(MediaFormat.KEY_BIT_RATE,config.mbps*1_000_000);
        vf.setInteger(MediaFormat.KEY_FRAME_RATE,config.fps);vf.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
        String encoder=new MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(vf);
        if(encoder==null)throw new IllegalArgumentException("Selected video settings are unsupported. Try lower resolution, frame rate, bitrate or H.264.");
        video=MediaCodec.createByCodecName(encoder);
        video.configure(vf,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
        surface=video.createInputSurface();video.start();
        if(config.audio!=Config.NONE){
            if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new SecurityException("Audio recording permission was not granted. Choose Silent audio or grant permission.");
            MediaFormat af=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,SR,1);
            af.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            af.setInteger(MediaFormat.KEY_BIT_RATE,128000);af.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,4096);
            aac=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            aac.configure(af,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);aac.start();
            AudioFormat format=new AudioFormat.Builder().setSampleRate(SR).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build();
            int buffer=Math.max(8192,AudioRecord.getMinBufferSize(SR,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)*2);
            if(config.microphone())mic=new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC).setAudioFormat(format).setBufferSizeInBytes(buffer).build();
            if(config.internal()){
                AudioPlaybackCaptureConfiguration capture=new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build();
                internal=new AudioRecord.Builder().setAudioPlaybackCaptureConfig(capture).setAudioFormat(format).setBufferSizeInBytes(buffer).build();
            }
            if(mic!=null&&mic.getState()!=AudioRecord.STATE_INITIALIZED||internal!=null&&internal.getState()!=AudioRecord.STATE_INITIALIZED)
                throw new IllegalStateException("Audio source could not initialize on this device.");
        }
        if(stop)return;
        display=projection.createVirtualDisplay("Single S Capture",width,height,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,surface,null,null);
        if(display==null)throw new IllegalStateException("Screen capture display was not created.");
        if(mic!=null||internal!=null){
            if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new SecurityException("Audio recording permission was revoked.");
            if(mic!=null)mic.startRecording();if(internal!=null)internal.startRecording();
        }
        started=SystemClock.elapsedRealtime();
        if(aac!=null){audioThread=new Thread(this::collectAudio,"capture-pcm");audioThread.start();}
        listener.ready();
    }
    private int read(AudioRecord r,short[] b){
        if(r==null)return 0;
        int total=0;
        while(total<b.length&&!stop){int got=r.read(b,total,b.length-total,AudioRecord.READ_BLOCKING);
            if(got<0)throw new IllegalStateException("Audio capture interrupted ("+got+")");
            if(got==0)break;total+=got;}
        return total;
    }
    private void collectAudio(){
        try{
            short[] m=new short[CHUNK],i=new short[CHUNK];
            while(!stop){
                int a=read(mic,m),b=read(internal,i),n=Math.max(a,b);
                if(n==0||paused||stop)continue;
                short[] result=new short[n];
                for(int k=0;k<n;k++){
                    int x=k<a?m[k]:0,y=k<b?i[k]:0;
                    int mix=mic!=null&&internal!=null?(int)((x+y)*0.65):x+y;
                    result[k]=(short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,mix));
                }
                if(!pcm.offer(result)){pcm.poll();pcm.offer(result);}
            }
        }catch(Exception e){if(!stop){audioError=e.getMessage();stop=true;}}
    }
    private void feedAudio(){
        if(aac==null||audioEndSent)return;
        short[] chunk=pcm.peek();
        if(chunk==null&&!stop)return;
        int index=aac.dequeueInputBuffer(0);if(index<0)return;
        ByteBuffer b=aac.getInputBuffer(index);
        if(b==null)throw new IllegalStateException("Audio buffer missing");
        b.clear();
        long ts=audioFrames*1_000_000L/SR;
        if(chunk==null){aac.queueInputBuffer(index,0,0,ts,MediaCodec.BUFFER_FLAG_END_OF_STREAM);audioEndSent=true;return;}
        pcm.poll();b.order(java.nio.ByteOrder.nativeOrder());for(short s:chunk)b.putShort(s);
        aac.queueInputBuffer(index,0,chunk.length*2,ts,0);audioFrames+=chunk.length;
    }
    private static final class Sample{
        final boolean isVideo;final byte[] bytes;final MediaCodec.BufferInfo info;
        Sample(boolean v,ByteBuffer b,MediaCodec.BufferInfo source,long pts){
            isVideo=v;bytes=new byte[source.size];b.position(source.offset);b.limit(source.offset+source.size);b.get(bytes);
            info=new MediaCodec.BufferInfo();info.set(0,bytes.length,pts,source.flags&~MediaCodec.BUFFER_FLAG_END_OF_STREAM);
        }
    }
    private void startMuxIfReady(){
        if(muxStarted||videoTrack<0||(aac!=null&&audioTrack<0))return;
        muxer.start();muxStarted=true;
        for(Sample s:pending)write(s);pending.clear();pendingBytes=0;
    }
    private void write(Sample s){
        muxer.writeSampleData(s.isVideo?videoTrack:audioTrack,ByteBuffer.wrap(s.bytes),s.info);
        if(s.isVideo)videoSamples++;
    }
    private boolean drain(MediaCodec codec,boolean v){
        if(codec==null)return true;
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        for(int j=0;j<24;j++){
            int n=codec.dequeueOutputBuffer(info,0);
            if(n==MediaCodec.INFO_TRY_AGAIN_LATER)return false;
            if(n==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                int track=muxer.addTrack(codec.getOutputFormat());if(v)videoTrack=track;else audioTrack=track;startMuxIfReady();continue;
            }
            if(n<0)continue;
            boolean eos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
            try{
                if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                    ByteBuffer bytes=codec.getOutputBuffer(n);
                    if(bytes!=null&&(!v||(!paused&&(!needKeyframe||(info.flags&MediaCodec.BUFFER_FLAG_KEY_FRAME)!=0)))){
                        if(v)needKeyframe=false;
                        long pts=info.presentationTimeUs;
                        if(v){
                            if(videoBase<0)videoBase=pts;
                            long adjusted=pts-videoBase-pausedTotal*1000;
                            pts=Math.max(videoLast+1,Math.max(0,adjusted));videoLast=pts;
                        }
                        Sample s=new Sample(v,bytes,info,pts);
                        if(muxStarted)write(s);else{pending.add(s);pendingBytes+=s.bytes.length;if(pendingBytes>48_000_000)throw new IllegalStateException("Encoder could not initialize both tracks.");}
                    }
                }
            }finally{codec.releaseOutputBuffer(n,false);}
            if(eos)return true;
        }
        return false;
    }
    @Override public void run(){
        String error=null;boolean saved=false;
        try{
            setup();
            if(started==0)throw new IllegalStateException("Capture canceled before start.");
            long stopAt=0;
            while(true){
                if(stop){
                    if(stopAt==0){stopAt=SystemClock.elapsedRealtime();stopAudio();if(display!=null){display.release();display=null;}}
                    if(!videoEndSent){video.signalEndOfInputStream();videoEndSent=true;}
                }
                if(aac!=null)feedAudio();
                if(!videoEos)videoEos=drain(video,true);
                if(aac!=null&&!audioEos)audioEos=drain(aac,false);
                if(stop&&videoEos&&(aac==null||audioEos))break;
                if(stopAt>0&&SystemClock.elapsedRealtime()-stopAt>6000)throw new IllegalStateException("Encoder did not finalize in time.");
                if(!stop&&config.limit>0&&elapsed()>=config.limit*60_000L)stop=true;
                SystemClock.sleep(4);
            }
            if(audioError!=null)throw new IllegalStateException(audioError);
            if(!muxStarted||videoSamples==0)throw new IllegalStateException("No video frames captured.");
            muxer.stop();muxStarted=false;saved=true;
        }catch(Exception e){error=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
        finally{
            stop();stopAudio();
            if(audioThread!=null)try{audioThread.join(900);}catch(InterruptedException ignored){}
            if(display!=null)try{display.release();}catch(Exception ignored){}
            if(mic!=null)try{mic.release();}catch(Exception ignored){}
            if(internal!=null)try{internal.release();}catch(Exception ignored){}
            if(video!=null)try{video.stop();video.release();}catch(Exception ignored){}
            if(aac!=null)try{aac.stop();aac.release();}catch(Exception ignored){}
            if(surface!=null)try{surface.release();}catch(Exception ignored){}
            if(muxer!=null)try{muxer.release();}catch(Exception ignored){}
            try{destination.close();}catch(Exception ignored){}
            listener.finished(saved,error);
        }
    }
}
