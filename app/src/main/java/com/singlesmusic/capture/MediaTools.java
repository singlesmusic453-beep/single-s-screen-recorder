package com.singlesmusic.capture;

import android.content.*;
import android.graphics.Bitmap;
import android.media.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;

final class MediaTools {
    private static Uri create(Context c,boolean image,String prefix){
        ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,prefix+System.currentTimeMillis()+(image?".png":".mp4"));
        v.put(MediaStore.MediaColumns.MIME_TYPE,image?"image/png":"video/mp4");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH,(image?"Pictures":"Movies")+"/Single S Capture");
        v.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri uri=c.getContentResolver().insert(image?MediaStore.Images.Media.EXTERNAL_CONTENT_URI:MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);
        if(uri==null)throw new IllegalStateException("Could not create export");return uri;
    }
    private static void publish(Context c,Uri u,boolean ok){if(ok){ContentValues cv=new ContentValues();cv.put(MediaStore.MediaColumns.IS_PENDING,0);c.getContentResolver().update(u,cv,null,null);}else c.getContentResolver().delete(u,null,null);}
    static void frame(Context c,Uri input,long us)throws Exception{
        MediaMetadataRetriever r=new MediaMetadataRetriever();Uri out=null;Bitmap b=null;boolean ok=false;
        try{r.setDataSource(c,input);b=r.getFrameAtTime(us,MediaMetadataRetriever.OPTION_CLOSEST);if(b==null)throw new IllegalStateException("No frame available");out=create(c,true,"Frame_");try(OutputStream o=c.getContentResolver().openOutputStream(out)){ok=o!=null&&b.compress(Bitmap.CompressFormat.PNG,100,o);}if(!ok)throw new IllegalStateException("Could not write PNG");}
        finally{r.release();if(b!=null)b.recycle();if(out!=null)publish(c,out,ok);}
    }
    static void exportAudio(Context c,Uri input)throws Exception{
        MediaExtractor extractor=new MediaExtractor();MediaMuxer mux=null;ParcelFileDescriptor fd=null;Uri out=null;boolean success=false,started=false;
        try{
            extractor.setDataSource(c,input,null);int track=-1;MediaFormat audio=null;
            for(int i=0;i<extractor.getTrackCount();i++){MediaFormat f=extractor.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);
                if(MediaFormat.MIMETYPE_AUDIO_AAC.equals(mime)){track=i;audio=f;break;}}
            if(audio==null)throw new IllegalArgumentException("This recording has no AAC audio track.");
            ContentValues values=new ContentValues();values.put(MediaStore.Audio.Media.DISPLAY_NAME,"Capture_Audio_"+System.currentTimeMillis()+".m4a");
            values.put(MediaStore.Audio.Media.MIME_TYPE,"audio/mp4");values.put(MediaStore.Audio.Media.RELATIVE_PATH,"Music/Single S Capture");values.put(MediaStore.Audio.Media.IS_PENDING,1);
            out=c.getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,values);
            if(out==null)throw new IllegalStateException("Unable to create audio export");
            fd=c.getContentResolver().openFileDescriptor(out,"rw");if(fd==null)throw new IllegalStateException("Unable to open audio export");
            mux=new MediaMuxer(fd.getFileDescriptor(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);int outTrack=mux.addTrack(audio);mux.start();started=true;
            extractor.selectTrack(track);ByteBuffer data=ByteBuffer.allocateDirect(256*1024);MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();long base=extractor.getSampleTime();int count=0;
            while(extractor.getSampleTime()>=0){data.clear();int n=extractor.readSampleData(data,0);if(n<0)break;info.set(0,n,extractor.getSampleTime()-base,0);mux.writeSampleData(outTrack,data,info);count++;if(!extractor.advance())break;}
            if(count==0)throw new IllegalStateException("No audio samples found");mux.stop();started=false;success=true;
        }finally{extractor.release();if(mux!=null){if(started)try{mux.stop();}catch(Exception ignored){}mux.release();}if(fd!=null)fd.close();if(out!=null)publish(c,out,success);}
    }
    static void trim(Context c,Uri input,long start,long end)throws Exception{
        MediaExtractor ex=new MediaExtractor();MediaMuxer mux=null;ParcelFileDescriptor fd=null;Uri out=null;boolean ok=false,started=false;
        try{
            ex.setDataSource(c,input,null);
            out=create(c,false,"Trim_");fd=c.getContentResolver().openFileDescriptor(out,"rw");
            if(fd==null)throw new IllegalStateException("Could not open export");
            mux=new MediaMuxer(fd.getFileDescriptor(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            HashMap<Integer,Integer> tracks=new HashMap<>();int video=-1,bufSize=1024*1024;
            for(int i=0;i<ex.getTrackCount();i++){MediaFormat f=ex.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);if(mime!=null&&(mime.startsWith("video/")||mime.startsWith("audio/"))){tracks.put(i,mux.addTrack(f));if(mime.startsWith("video/"))video=i;if(f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))bufSize=Math.max(bufSize,f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));}}
            if(video<0)throw new IllegalArgumentException("No video track");
            MediaMetadataRetriever metadata=new MediaMetadataRetriever();
            try{metadata.setDataSource(c,input);String r=metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);if(r!=null){int rotation=Integer.parseInt(r);if(rotation==90||rotation==180||rotation==270)mux.setOrientationHint(rotation);}}catch(Exception ignored){}finally{try{metadata.release();}catch(Exception ignored){}}

            ex.selectTrack(video);ex.seekTo(start,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);long base=ex.getSampleTime();if(base<0)throw new IllegalArgumentException("No keyframe");
            for(int track:tracks.keySet())if(track!=video)ex.selectTrack(track);
            ex.seekTo(base,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            mux.start();started=true;ByteBuffer data=ByteBuffer.allocateDirect(Math.min(Math.max(bufSize,8*1024*1024),64*1024*1024));MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();int count=0;
            while(true){int track=ex.getSampleTrackIndex();long pts=ex.getSampleTime();if(track<0||pts<0||pts>=end)break;
                if(pts>=base){data.clear();int len=ex.readSampleData(data,0);if(len<0)break;info.set(0,len,pts-base,(ex.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC)!=0?MediaCodec.BUFFER_FLAG_KEY_FRAME:0);mux.writeSampleData(tracks.get(track),data,info);if(track==video)count++;}
                if(!ex.advance())break;
            }
            if(count==0)throw new IllegalStateException("No frames within selected range");mux.stop();started=false;ok=true;
        }finally{ex.release();if(mux!=null){if(started)try{mux.stop();}catch(Exception ignored){}mux.release();}if(fd!=null)fd.close();if(out!=null)publish(c,out,ok);}
    }
}
