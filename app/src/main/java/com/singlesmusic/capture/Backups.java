package com.singlesmusic.capture;
import android.content.*;
import android.media.*;
import java.nio.*;
import java.io.*;
import android.provider.MediaStore;
import android.net.Uri;
final class Backups{
 final long since=System.currentTimeMillis();final Context c;final boolean rotated;MediaFormat video,audio;MediaMuxer mux;File tmp;long base;int vt,at;
 Backups(Context c,boolean rotated){this.c=c;this.rotated=rotated;}
 void write(boolean v,ByteBuffer bytes,MediaCodec.BufferInfo info)throws Exception{
  long pts=info.presentationTimeUs;
  if(v&&(info.flags&1)!=0&&(mux==null||pts-base>=10000000)){
   close();base=pts;tmp=new File(c.getFilesDir(),"rescue_"+System.currentTimeMillis()+".part");
   mux=new MediaMuxer(tmp.getPath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);if(rotated)mux.setOrientationHint(90);
   vt=mux.addTrack(video);if(audio!=null)at=mux.addTrack(audio);mux.start();
  }
  if(mux==null||pts<base)return;
  MediaCodec.BufferInfo b=new MediaCodec.BufferInfo();b.set(info.offset,info.size,pts-base,info.flags);
  mux.writeSampleData(v?vt:at,bytes.duplicate(),b);
 }
 void close(){if(mux==null)return;try{mux.stop();tmp.renameTo(new File(tmp.getPath()+".mp4"));}catch(Exception ignored){}finally{try{mux.release();}catch(Exception ignored){}mux=null;}}
 static File[] list(Context c){File[] files=c.getFilesDir().listFiles((dir,n)->n.startsWith("rescue_")&&n.endsWith(".part.mp4"));return files==null?new File[0]:files;}
 static void restore(Context c)throws Exception{
  for(File file:list(c)){
   ContentValues v=new ContentValues();v.put("_display_name",file.getName().replace(".part",""));v.put("relative_path","Movies/Single S Capture");v.put("mime_type","video/mp4");v.put("is_pending",1);
   Uri u=c.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);
   try{try(InputStream in=new FileInputStream(file);OutputStream out=c.getContentResolver().openOutputStream(u)){byte[] buf=new byte[65536];int n;while((n=in.read(buf))>0)out.write(buf,0,n);}
    v.clear();v.put("is_pending",0);if(c.getContentResolver().update(u,v,null,null)>0)file.delete();
   }catch(Exception ex){c.getContentResolver().delete(u,null,null);throw ex;}
  }
 }
}
