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
import java.util.concurrent.TimeUnit;

/** One MediaProjection per session. MediaCodec video + optional AAC, written directly to MP4. */
final class CaptureEngine implements Runnable {
    interface Listener { void ready(); void finished(boolean saved,String error); }
    private final Context context;
    private final Pro pro;
    private WaveFile mixFile,micFile,internalFile;
    private android.media.audiofx.NoiseSuppressor suppressor;
    private Backups backups;
    private int bitrate;
    private boolean throttled;
    boolean backlog(){return (micSource!=null&&micSource.queue.size()>24)||(internalSource!=null&&internalSource.queue.size()>24);}
    volatile int left,right;
    volatile boolean hot;
    void thermal(boolean high){
        if(!pro.on("thermal")||video==null||stop||high==throttled)return;
        try{Bundle b=new Bundle();b.putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE,high?Math.max(1000000,bitrate*2/3):bitrate);video.setParameters(b);throttled=high;hot=high;}catch(Exception ignored){}
    }
    void zoom(){if(relay!=null)relay.zoom();}
    private void backup(boolean v,ByteBuffer b,MediaCodec.BufferInfo info){
        if(backups!=null)try{backups.write(v,b,info);}catch(Exception e){backups.close();backups=null;android.util.Log.e("Capture","Backup interrupted",e);}
    }
    private final MediaProjection projection;
    private final Config config;
    private int width,height;
    private final int density;
    private volatile String activeProfile="";
    private final ParcelFileDescriptor destination;
    private final Listener listener;
    private volatile boolean stop,paused,needKeyframe,audioEos,abortAudio;
    private volatile int pauseEpoch;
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
    private PcmSource micSource,internalSource;
    private final Object muxLock=new Object();
    private final ArrayList<Sample> pending=new ArrayList<>();
    private long pendingBytes,videoBase=-1,videoLast=-1,audioFrames;
    private int videoTrack=-1,audioTrack=-1,videoSamples;
    private boolean muxStarted,videoEos,videoEndSent,audioEndSent;
    private static final int SR=48000,CHUNK=1024;
    CaptureEngine(Context context,MediaProjection p,Config c,int w,int h,int d,ParcelFileDescriptor f,Listener l){
        this.context=context.getApplicationContext();pro=new Pro(context);projection=p;config=c;width=w;height=h;density=d;destination=f;listener=l;
    }
    synchronized void toggle(){
        if(stop||started==0)return;
        pauseEpoch++;
        if(paused){pausedTotal+=SystemClock.elapsedRealtime()-pausedAt;needKeyframe=true;paused=false;
            try{Bundle b=new Bundle();b.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME,0);video.setParameters(b);}catch(Exception ignored){}
        }else{pausedAt=SystemClock.elapsedRealtime();paused=true;}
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
        bitrate=selected.bitrate;
        if(pro.on("rescue"))backups=new Backups(context,selected.rotated);
        if(selected.rotated||pro.gpu()){relay=new ScreenRelay(surface,width,height,selected.fps,selected.rotated,pro,context);projectionSurface=relay.input();if(selected.rotated)muxer.setOrientationHint(90);}
        outputChannels=config.channels;
        if(config.audio!=Config.NONE){
            if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new SecurityException("Audio recording permission was not granted.");
            if(config.microphone()){
                if(outputChannels==2){try{mic=openAudio(false,2);}catch(Exception ignored){}}
                if(mic==null)mic=openAudio(false,1);
                micChannels=mic.getChannelCount();
                if(pro.on("noise"))try{suppressor=android.media.audiofx.NoiseSuppressor.create(mic.getAudioSessionId());if(suppressor!=null)suppressor.setEnabled(true);}catch(Exception ignored){}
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
            if(pro.on("wav"))mixFile=new WaveFile(context,"Mix",outputChannels);
            if(pro.on("dual")&&mic!=null&&internal!=null){micFile=new WaveFile(context,"Mic",micChannels);internalFile=new WaveFile(context,"Internal",internalChannels);}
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
        if(aac!=null){
            if(mic!=null){micSource=new PcmSource(mic,micChannels,"mic");micSource.start();}
            if(internal!=null){internalSource=new PcmSource(internal,internalChannels,"internal");internalSource.start();}
            audioThread=new Thread(this::encodeAudio,"capture-aac");audioThread.start();
        }
        listener.ready();
    }
    private AudioRecord openAudio(boolean playback,int channels){
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("Audio recording permission was not granted.");
        int mask=channels==2?AudioFormat.CHANNEL_IN_STEREO:AudioFormat.CHANNEL_IN_MONO;
        AudioFormat format=new AudioFormat.Builder().setSampleRate(SR).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(mask).build();
        int min=AudioRecord.getMinBufferSize(SR,mask,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IllegalStateException("Unsupported audio capture format");
        // At least 500 ms of native input buffering; Android minimum is only an initialization threshold.
        int buffer=Math.max(SR*channels*2/2,min*4);
        buffer=(buffer+channels*2-1)/(channels*2)*(channels*2);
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
    private void failAudio(String message){
        if(audioError==null)audioError=message;
        stop=true;
    }
    // Separate, high-priority readers never wait for the video codec or the other audio source.
    private final class PcmSource implements Runnable {
        final AudioRecord record;final int channels;final String name;
        final ArrayBlockingQueue<short[]> queue=new ArrayBlockingQueue<>(192);
        final ArrayBlockingQueue<short[]> free=new ArrayBlockingQueue<>(193);
        final Thread thread;
        volatile boolean done;
        PcmSource(AudioRecord record,int channels,String name){
            this.record=record;this.channels=channels;this.name=name;
            for(int n=0;n<193;n++)free.add(new short[CHUNK*channels]);
            thread=new Thread(this,"capture-pcm-"+name);
        }
        void start(){thread.start();}
        void recycle(short[] block){if(block!=null)free.offer(block);}
        void join(){try{thread.join(1200);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
        @Override public void run(){
            try{
                try{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);}catch(SecurityException ignored){}
                while(!stop){
                    short[] block=free.poll();
                    if(block==null){failAudio(name+" audio buffer full; try a lower FPS or bitrate");break;}
                    int epoch=pauseEpoch,total=0;
                    boolean wasPaused=paused;
                    while(total<block.length&&!stop){
                        int got=record.read(block,total,block.length-total,AudioRecord.READ_BLOCKING);
                        if(got<0){if(!stop)throw new IllegalStateException(name+" audio interrupted ("+got+")");break;}
                        if(got==0){SystemClock.sleep(1);continue;}
                        total+=got;
                    }
                    if(total!=block.length||stop||wasPaused||paused||epoch!=pauseEpoch){recycle(block);continue;}
                    // Never silently remove old PCM when the encoder/storage cannot keep up.
                    if(!queue.offer(block)){recycle(block);failAudio(name+" audio buffer full; try a lower FPS or bitrate");break;}
                }
            }catch(Exception e){if(!stop)failAudio(e.getMessage());}
            finally{done=true;}
        }
    }
    private static boolean sourceDrained(PcmSource source){return source==null||(source.done&&source.queue.isEmpty());}
    private static short[] take(PcmSource source)throws InterruptedException{
        if(source==null)return null;
        return source.queue.poll(5,TimeUnit.MILLISECONDS);
    }
    private void encodeAudio(){
        short[] m=null,i=null,chunk=null;
        int offset=0;
        SoundTools.Delay delay=new SoundTools.Delay(Math.max(0,pro.n("sync")),outputChannels);
        int skip=Math.max(0,-pro.n("sync"))*48*outputChannels;
        try{
            while(!audioEos&&!abortAudio){
                // Drain output even while waiting for data, independent of video and screen frame cadence.
                audioEos=drain(aac,false);
                if(audioEos)break;
                if(chunk==null&&!audioEndSent){
                    if(m==null)m=take(micSource);
                    if(i==null)i=take(internalSource);
                    if((m!=null||sourceDrained(micSource))&&(i!=null||sourceDrained(internalSource))){
                        if(m!=null||i!=null){
                            chunk=AudioMix.mix(m==null?new short[0]:m,m==null?0:m.length,micChannels,i==null?new short[0]:i,i==null?0:i.length,internalChannels,outputChannels);
                            if(micFile!=null)micFile.append(m);if(internalFile!=null)internalFile.append(i);
                            if(micSource!=null)micSource.recycle(m);if(internalSource!=null)internalSource.recycle(i);
                            m=null;i=null;offset=0;
                            if(pro.on("limiter"))SoundTools.limit(chunk);
                            if(mixFile!=null)mixFile.append(chunk);
                            if(pro.on("meter")){left=Math.max(left*95/100,SoundTools.peak(chunk,outputChannels,0));right=Math.max(right*95/100,SoundTools.peak(chunk,outputChannels,1));}
                            delay.apply(chunk);
                            if(skip>0){offset=Math.min(skip,chunk.length);skip-=offset;if(offset==chunk.length){chunk=null;continue;}}
                        }
                    }
                }
                boolean finish=stop&&chunk==null&&m==null&&i==null&&sourceDrained(micSource)&&sourceDrained(internalSource);
                if(!audioEndSent&&(chunk!=null||finish)){
                    int index=aac.dequeueInputBuffer(5000);
                    if(index>=0){
                        ByteBuffer b=aac.getInputBuffer(index);
                        if(b==null)throw new IllegalStateException("Audio encoder buffer missing");
                        b.clear();b.order(java.nio.ByteOrder.nativeOrder());
                        long ts=CaptureTiming.audioPts(audioFrames,SR);
                        if(finish){aac.queueInputBuffer(index,0,0,ts,MediaCodec.BUFFER_FLAG_END_OF_STREAM);audioEndSent=true;}
                        else{
                            int count=CaptureTiming.fittingSamples(chunk.length-offset,b.remaining(),outputChannels);
                            if(count<=0)throw new IllegalStateException("Audio encoder input buffer is too small");
                            for(int j=0;j<count;j++)b.putShort(chunk[offset+j]);
                            aac.queueInputBuffer(index,0,count*2,ts,0);
                            audioFrames+=count/outputChannels;offset+=count;
                            if(offset==chunk.length)chunk=null;
                        }
                    }
                }else SystemClock.sleep(2);
            }
        }catch(Exception e){failAudio(e.getMessage());audioEos=true;}
        finally{if(micSource!=null)micSource.recycle(m);if(internalSource!=null)internalSource.recycle(i);}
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
        backup(s.isVideo,ByteBuffer.wrap(s.bytes),s.info);muxer.writeSampleData(s.isVideo?videoTrack:audioTrack,ByteBuffer.wrap(s.bytes),s.info);
        if(s.isVideo)videoSamples++;
    }
    // Each encoder has its own drain thread. Never share mutable metadata across them.
    private final MediaCodec.BufferInfo videoInfo=new MediaCodec.BufferInfo(), audioInfo=new MediaCodec.BufferInfo();
    private boolean drain(MediaCodec codec,boolean v){
        if(codec==null)return true;
        MediaCodec.BufferInfo info=v?videoInfo:audioInfo;
        for(int j=0;j<24;j++){
            // Block only on the first video sample. Audio must keep feeding its input.
            int n=codec.dequeueOutputBuffer(info,v&&j==0&&!stop?12000:0);
            if(n==MediaCodec.INFO_TRY_AGAIN_LATER)return false;
            if(n==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                synchronized(muxLock){MediaFormat fmt=codec.getOutputFormat();if(backups!=null){if(v)backups.video=fmt;else backups.audio=fmt;}int track=muxer.addTrack(fmt);if(v)videoTrack=track;else audioTrack=track;startMuxIfReady();}continue;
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
                        synchronized(muxLock){
                            if(muxStarted){
                                // Write straight from the codec output: no video-sized byte[] allocation per frame.
                                MediaCodec.BufferInfo adjusted=new MediaCodec.BufferInfo();
                                adjusted.set(info.offset,info.size,pts,info.flags&~MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                backup(v,bytes,adjusted);muxer.writeSampleData(v?videoTrack:audioTrack,bytes,adjusted);
                                if(v)videoSamples++;
                            }else{
                                Sample s=new Sample(v,bytes,info,pts);pending.add(s);pendingBytes+=s.bytes.length;
                                if(pendingBytes>48_000_000)throw new IllegalStateException("Encoder could not initialize both tracks.");
                            }
                        }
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
                if(!videoEos)videoEos=drain(video,true);
                if(stop&&videoEos&&(aac==null||audioEos))break;
                if(stopAt>0&&SystemClock.elapsedRealtime()-stopAt>12000)throw new IllegalStateException("Encoder did not finalize in time.");
                if(!stop&&config.limit>0&&elapsed()>=config.limit*60_000L)stop=true;
                if(!stop&&pro.on("seconds")&&elapsed()>=pro.n("seconds")*1000L)stop=true;
                if(stop||videoEos)SystemClock.sleep(4);
            }
            if(!muxStarted||videoSamples==0)throw new IllegalStateException("No video frames captured.");
            synchronized(muxLock){muxer.stop();muxStarted=false;}saved=true;
            if(audioError!=null)error="Audio interrupted: "+audioError;
        }catch(Exception e){error=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
        finally{
            abortAudio=true;stop();stopAudio();
            if(micSource!=null)micSource.join();if(internalSource!=null)internalSource.join();
            if(audioThread!=null)try{audioThread.join(2000);}catch(InterruptedException e){Thread.currentThread().interrupt();}
            if(display!=null)try{display.release();}catch(Exception ignored){}
            if(relay!=null){relay.requestClose();relay.awaitClose();}
            if(suppressor!=null)try{suppressor.release();}catch(Exception ignored){}
            if(mixFile!=null)mixFile.close();if(micFile!=null)micFile.close();if(internalFile!=null)internalFile.close();
            if(backups!=null){backups.close();if(saved)for(java.io.File file:Backups.list(context))if(file.lastModified()>=backups.since)file.delete();}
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
