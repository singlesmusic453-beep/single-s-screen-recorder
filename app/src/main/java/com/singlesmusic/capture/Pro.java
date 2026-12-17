package com.singlesmusic.capture;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import java.io.*;
final class Pro {
 final SharedPreferences p;
 Pro(Context c){p=c.getSharedPreferences("pro6",0);}
 int n(String k){return p.getInt(k,0);}
 boolean on(String k){return n(k)!=0;}
 void put(String k,int v){p.edit().putInt(k,v).apply();}
 boolean gpu(){return on("zoom")||on("mask")||on("logo");}
 static Bitmap picture(Context c,String key){return BitmapFactory.decodeFile(new File(c.getFilesDir(),key+".png").getPath());}
 static void importImage(Context c,Uri u,String key)throws Exception{
  Bitmap b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(),u),(d,i,s)->{
   int max=Math.max(i.getSize().getWidth(),i.getSize().getHeight());
   d.setTargetSampleSize(Math.max(1,(max+719)/720));d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
  });
  File tmp=new File(c.getFilesDir(),key+".tmp");
  try(FileOutputStream o=new FileOutputStream(tmp)){if(!b.compress(Bitmap.CompressFormat.PNG,100,o))throw new IOException("Image save failed");}
  b.recycle();if(!tmp.renameTo(new File(c.getFilesDir(),key+".png")))throw new IOException("Image unavailable");
 }
 static Bitmap wallpaper(Context c,int blur){
  Bitmap b=picture(c,"wall");if(b==null||blur==0)return b;
  int w=b.getWidth(),h=b.getHeight();Bitmap soft=Bitmap.createScaledBitmap(b,Math.max(1,w/blur),Math.max(1,h/blur),true);
  return Bitmap.createScaledBitmap(soft,w,h,true);
 }
}
