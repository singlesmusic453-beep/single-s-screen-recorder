package com.singlesmusic.capture;
import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.nio.*;
import java.util.*;
final class SilenceCut {
 static List<long[]> scan(Context c,Uri u)throws Exception{
  MediaExtractor e=new MediaExtractor();MediaCodec d=null;List<long[]> speech=new ArrayList<>();
  try{
   e.setDataSource(c,u,null);MediaFormat audio=null;
   for(int j=0;j<e.getTrackCount();j++){MediaFormat f=e.getTrackFormat(j);if("audio/mp4a-latm".equals(f.getString("mime"))){audio=f;e.selectTrack(j);break;}}
   if(audio==null)throw new IllegalArgumentException("This clip needs an AAC audio track.");
   d=MediaCodec.createDecoderByType("audio/mp4a-latm");d.configure(audio,null,null,0);d.start();
   MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();boolean sent=false;int idle=0;
   for(;;){
    if(++idle>500)throw new IllegalStateException("Audio decoding timed out");
    if(!sent){int n=d.dequeueInputBuffer(5000);if(n>=0){ByteBuffer b=d.getInputBuffer(n);b.clear();int size=e.readSampleData(b,0);sent=size<0;d.queueInputBuffer(n,0,Math.max(0,size),sent?0:e.getSampleTime(),sent?4:0);if(!sent)e.advance();idle=0;}}
    int n=d.dequeueOutputBuffer(info,5000);if(n<0)continue;idle=0;
    ByteBuffer b=d.getOutputBuffer(n).order(ByteOrder.nativeOrder());double sum=0;int count=0;
    while(b.remaining()>=2){int x=b.getShort();sum+=x*x;count++;}
    if(count>0&&sum/count>330*330){
     long pts=info.presentationTimeUs;long[] prev=speech.isEmpty()?null:speech.get(speech.size()-1);
     if(prev==null||pts-prev[1]>650000)speech.add(new long[]{Math.max(0,pts-200000),pts+250000});else prev[1]=pts+250000;
    }
    d.releaseOutputBuffer(n,false);if((info.flags&4)!=0)break;
   }
  }finally{e.release();if(d!=null)d.release();}
  if(speech.isEmpty())throw new IllegalStateException("No audible sections found.");return speech;
 }
 static void export(Context c,Uri u,long duration)throws Exception{
  List<long[]> speech=scan(c,u);MediaExtractor ex=new MediaExtractor();MediaMuxer mux=null;ParcelFileDescriptor fd=null;Uri out=null;boolean ok=false;
  try{
   ex.setDataSource(c,u,null);int video=-1;int[] ids=new int[ex.getTrackCount()];Arrays.fill(ids,-1);
   for(int i=0;i<ids.length;i++)if(ex.getTrackFormat(i).getString("mime").startsWith("video/"))video=i;
   if(video<0)throw new IllegalArgumentException("No video");
   ex.selectTrack(video);List<long[]> parts=new ArrayList<>();long kept=0;
   for(long[] range:speech){
    ex.seekTo(range[0],MediaExtractor.SEEK_TO_PREVIOUS_SYNC);long start=ex.getSampleTime();if(start<0)continue;
    long[] prev=parts.isEmpty()?null:parts.get(parts.size()-1);
    if(prev!=null&&start<=prev[1])prev[1]=range[1];else parts.add(new long[]{start,range[1]});
   }
   for(long[] part:parts)kept+=part[1]-part[0];
   if(parts.isEmpty()||kept>=duration-250000)throw new IllegalStateException("No removable quiet stretch at a video keyframe.");
   ContentValues v=new ContentValues();v.put("_display_name","SilenceCut_"+System.currentTimeMillis()+".mp4");v.put("relative_path","Movies/Single S Capture");v.put("mime_type","video/mp4");v.put("is_pending",1);
   out=c.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);fd=c.getContentResolver().openFileDescriptor(out,"rw");mux=new MediaMuxer(fd.getFileDescriptor(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
   MediaFormat vf=ex.getTrackFormat(video);if(vf.containsKey("rotation-degrees"))mux.setOrientationHint(vf.getInteger("rotation-degrees"));
   for(int i=0;i<ids.length;i++){MediaFormat f=ex.getTrackFormat(i);if(i==video||f.getString("mime").startsWith("audio/")){ids[i]=mux.addTrack(f);if(i!=video)ex.selectTrack(i);}}
   mux.start();ByteBuffer data=ByteBuffer.allocateDirect(8*1024*1024);MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();long offset=0;
   for(long[] part:parts){
    ex.seekTo(part[0],MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
    while(ex.getSampleTime()>=0&&ex.getSampleTime()<part[1]){
     long t=ex.getSampleTime();
     if(t>=part[0]){data.clear();int n=ex.readSampleData(data,0);if(n<0)break;info.set(0,n,offset+t-part[0],(ex.getSampleFlags()&MediaExtractor.SAMPLE_FLAG_SYNC)!=0?MediaCodec.BUFFER_FLAG_KEY_FRAME:0);mux.writeSampleData(ids[ex.getSampleTrackIndex()],data,info);}
     if(!ex.advance())break;
    }
    offset+=part[1]-part[0];
   }
   mux.stop();ok=true;
  }finally{ex.release();if(mux!=null)try{mux.release();}catch(Exception ignored){}if(fd!=null)fd.close();if(out!=null){if(ok){ContentValues v=new ContentValues();v.put("is_pending",0);c.getContentResolver().update(out,v,null,null);}else c.getContentResolver().delete(out,null,null);}}
 }
}
