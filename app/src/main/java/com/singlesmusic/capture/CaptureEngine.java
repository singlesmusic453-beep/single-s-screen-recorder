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
    private int width,height;
    private final int density;
    private volatile String activeProfile="";
    private final ParcelFileDescriptor destination;
    private final Listener listener;
    private volatile boolean stop,paused,needKeyframe;
    private volatile long started,pausedAt,pausedTotal;
    private volatile String audioError;
    private MediaCodec video,aac;
    private MediaMuxer muxer;
    private Surface surface;
    private ScreenRelay relay;
    private int micChannels,internalChannels,outputChannels,aacKbps;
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
    String profile(){return activeProfile;}
    long elapsed(){long s=started;if(s==0)return 0;return Math.max(0,(paused?pausedAt:SystemClock.elapsedRealtime())-s-pausedTotal);}
    void stop(){stop=true;}
    private void stopAudio(){try{if(mic!=null)mic.stop();}catch(Exception ignored){}try{if(internal!=null)internal.stop();}catch(Exception ignored){}}
    private void setup() throws Exception {
        muxer=new MediaMuxer(destination.getFileDescriptor(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        EncoderSelector.Result selected=EncoderSelector.select(config,width,height,()->stop);
        video=selected.codec;surface=selected.surface;width=selected.width;height=selected.height;activeProfile=selected.label();
        Surface projectionSurface=surface;
        if(selected.rotated){relay=new ScreenRelay(surface,width,height);projectionSurface=relay.input();muxer.setOrientationHint(90);}
        outputChannels=config.channels;
        if(config.audio!=Config.NONE){
            if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new SecurityException("Audio recording permission was not granted.");
            if(config.microphone()){
                if(outputChannels==2){try{mic=openAudio(false,2);}catch(Exception ignored){}}
                if(mic==null)mic=openAudio(false,1);
                micChannels=mic.getChannelCount();
            }
            if(config.internal()){
                try{internal=openAudio(true,2);}
                catch(Exception e){
                    if(outputChannels==2)throw new IllegalStateException("Stereo internal audio is unavailable on this device. Select Mono and retry.");
                    internal=openAudio(true,1);
                }
                internalChannels=internal.getChannelCount();
                if(outputChannels==2&&internalChannels!=2)throw new IllegalStateException("This device returned a mono internal source. Choose Mono to continue.");
            }
            Exception last=null;
            int[] candidates={config.audioKbps,Math.min(config.audioKbps,256),Math.min(config.audioKbps,192),128};
            java.util.HashSet<Integer> used=new java.util.HashSet<>();
            for(int kbps:candidates){
                if(!used.add(kbps))continue;
                MediaCodec candidate=null;
                try{
                    MediaFormat af=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,SR,outputChannels);
                    af.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
                    af.setInteger(MediaFormat.KEY_BIT_RATE,kbps*1000);af.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,8192);
                    candidate=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
                    candidate.configure(af,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);candidate.start();aac=candidate;aacKbps=kbps;break;
                }catch(Exception e){last=e;if(candidate!=null)try{candidate.release();}catch(Exception ignored){}}
            }
            if(aac==null)throw new IllegalStateException("Unable to start "+outputChannels+"-channel AAC encoder",last);
            activeProfile+=" • "+(outputChannels==2?"Stereo":"Mono")+" "+aacKbps+" kb/s";
            if(outputChannels==2&&micChannels==1)activeProfile+=" (mono mic)";
        }else activeProfile+=" • Silent";
        if(stop)return;
        display=projection.createVirtualDisplay("Single S Capture",width,height,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,projectionSurface,null,null);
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
    private AudioRecord openAudio(boolean playback,int channels){
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("Audio recording permission was not granted.");
        int mask=channels==2?AudioFormat.CHANNEL_IN_STEREO:AudioFormat.CHANNEL_IN_MONO;
        AudioFormat format=new AudioFormat.Builder().setSampleRate(SR).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(mask).build();
        int buffer=Math.max(16384,AudioRecord.getMinBufferSize(SR,mask,AudioFormat.ENCODING_PCM_16BIT)*2);
        AudioRecord.Builder builder=new AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(buffer);
        if(playback){
            AudioPlaybackCaptureConfiguration capture=new AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build();
            builder.setAudioPlaybackCaptureConfig(capture);
        }else builder.setAudioSource(MediaRecorder.AudioSource.MIC);
        AudioRecord record=builder.build();
        if(record.getState()!=AudioRecord.STATE_INITIALIZED){record.release();throw new IllegalStateException("Audio source initialization failed");}
        return record;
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
            short[] m=new short[CHUNK*micChannels],i=new short[CHUNK*internalChannels];
            while(!stop){
                int a=read(mic,m),b=read(internal,i);
                if((a==0&&b==0)||paused||stop)continue;
                short[] result=AudioMix.mix(m,a,micChannels,i,b,internalChannels,outputChannels);
                if(result.length==0)continue;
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
        aac.queueInputBuffer(index,0,chunk.length*2,ts,0);audioFrames+=chunk.length/outputChannels;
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
                    if(stopAt==0){stopAt=SystemClock.elapsedRealtime();stopAudio();if(display!=null){display.release();display=null;}if(relay!=null)relay.requestClose();}
                    if(!videoEndSent&&(relay==null||relay.isClosed())){video.signalEndOfInputStream();videoEndSent=true;}
                }
                if(relay!=null&&relay.error()!=null&&!stop)throw new IllegalStateException("GPU capture: "+relay.error());
                if(aac!=null)feedAudio();
                if(!videoEos)videoEos=drain(video,true);
                if(aac!=null&&!audioEos)audioEos=drain(aac,false);
                if(stop&&videoEos&&(aac==null||audioEos))break;
                if(stopAt>0&&SystemClock.elapsedRealtime()-stopAt>12000)throw new IllegalStateException("Encoder did not finalize in time.");
                if(!stop&&config.limit>0&&elapsed()>=config.limit*60_000L)stop=true;
                SystemClock.sleep(4);
            }
            if(!muxStarted||videoSamples==0)throw new IllegalStateException("No video frames captured.");
            muxer.stop();muxStarted=false;saved=true;
            if(audioError!=null)error="Audio interrupted: "+audioError;
        }catch(Exception e){error=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
        finally{
            stop();stopAudio();
            if(audioThread!=null)try{audioThread.join(900);}catch(InterruptedException ignored){}
            if(display!=null)try{display.release();}catch(Exception ignored){}
            if(relay!=null){relay.requestClose();relay.awaitClose();}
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
