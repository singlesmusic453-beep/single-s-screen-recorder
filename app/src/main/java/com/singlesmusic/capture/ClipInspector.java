package com.singlesmusic.capture;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import java.util.Locale;

/** Inspect actual sample timing without decoding video frames. */
final class ClipInspector {
    static String inspect(Context c,Uri uri)throws Exception{
        MediaExtractor ex=new MediaExtractor();MediaMetadataRetriever meta=new MediaMetadataRetriever();
        try{
            ex.setDataSource(c,uri,null);meta.setDataSource(c,uri);
            int video=-1,audio=-1;MediaFormat vf=null,af=null;
            for(int i=0;i<ex.getTrackCount();i++){
                MediaFormat f=ex.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);
                if(mime!=null&&mime.startsWith("video/")&&video<0){video=i;vf=f;}
                if(mime!=null&&mime.startsWith("audio/")&&audio<0){audio=i;af=f;}
            }
            if(vf==null)throw new IllegalArgumentException("No video track");
            ex.selectTrack(video);if(audio>=0)ex.selectTrack(audio);
            SampleStats v=new SampleStats(),a=new SampleStats();
            while(ex.getSampleTrackIndex()>=0){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException("Analysis canceled");
                int track=ex.getSampleTrackIndex();long pts=ex.getSampleTime(),bytes=ex.getSampleSize();
                if(track==video)v.add(pts,bytes);else if(track==audio)a.add(pts,bytes);
                if(!ex.advance())break;
            }
            String w=meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),h=meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),rot=meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            boolean sideways="90".equals(rot)||"270".equals(rot);
            StringBuilder result=new StringBuilder("VIDEO\n").append(sideways?h:w).append(" × ").append(sideways?w:h).append("  •  ").append(vf.getString(MediaFormat.KEY_MIME)).append('\n');
            result.append(String.format(Locale.US,"%.2f measured samples/sec (average)\n%.2f Mb/s video stream\n%,d video samples\n%d timestamp gaps > 100 ms\nLongest gap: %.0f ms\n",v.rate(),v.mbps(),v.samples,v.longGaps,v.maxGap/1000.0));
            result.append("\nAUDIO\n");
            if(af==null)result.append("No audio track");
            else{int channels=af.getInteger(MediaFormat.KEY_CHANNEL_COUNT);result.append(channels==2?"Stereo track":channels==1?"Mono track":channels+" channels")
                .append("  •  ").append(af.getInteger(MediaFormat.KEY_SAMPLE_RATE)).append(" Hz\n")
                .append(String.format(Locale.US,"%.0f kb/s average audio stream\nLongest audio timestamp gap: %.1f ms\nAudio/video start difference: %.1f ms",a.mbps()*1000,a.maxGap/1000.0,a.samples>0&&v.samples>0?(a.first-v.first)/1000.0:0));}
            result.append("\n\nThese are file measurements, not a glitch detector. Static screens can legitimately have long gaps; a stereo track does not prove independent L/R content.");
            return result.toString();
        }finally{ex.release();try{meta.release();}catch(Exception ignored){}}
    }
}
