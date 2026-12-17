package com.singlesmusic.capture;
import android.content.*;
import android.provider.MediaStore;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.nio.*;
final class WaveFile {
 final Context c;final int channels;final String name;long size;
 Uri uri;FileOutputStream out;final ByteBuffer data=ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
 WaveFile(Context c,String name,int channels)throws Exception{this.c=c;this.name=name;this.channels=channels;open();}
 void open()throws Exception{
  ContentValues v=new ContentValues();v.put("_display_name",name+"_"+System.currentTimeMillis()+".wav");v.put("mime_type","audio/wav");v.put("relative_path","Music/Single S Capture");v.put("is_pending",1);
  uri=c.getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,v);
  try{out=new ParcelFileDescriptor.AutoCloseOutputStream(c.getContentResolver().openFileDescriptor(uri,"rw"));out.write(SoundTools.header(channels,0));size=0;}catch(Exception e){close();throw e;}
 }
 void append(short[] samples)throws Exception{
  if(samples==null)return;if(size>4000000000L){close();open();}
  data.clear();data.asShortBuffer().put(samples);out.write(data.array(),0,samples.length*2);size+=samples.length*2;
 }
 void close(){
  if(uri==null)return;
  try{if(out!=null){try{out.getChannel().position(0);out.write(SoundTools.header(channels,size));}finally{out.close();}}
   if(size==0)c.getContentResolver().delete(uri,null,null);else{ContentValues v=new ContentValues();v.put("is_pending",0);c.getContentResolver().update(uri,v,null,null);}
  }catch(Exception e){android.util.Log.e("Capture","WAV finalize",e);}finally{uri=null;out=null;}
 }
}
