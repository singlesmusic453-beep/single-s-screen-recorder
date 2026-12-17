package com.singlesmusic.capture;
import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.*;
public class EditorSmoke extends Instrumentation {
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Context c=getTargetContext();
        File file=new File(c.getFilesDir(),"test-video.mp4");
        try{
            ContentValues v=new ContentValues();v.put("_display_name","Fixture.mp4");v.put("relative_path","Movies/Single S Capture");v.put("mime_type","video/mp4");
            Uri u=c.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);
            try(InputStream in=new FileInputStream(file);OutputStream out=c.getContentResolver().openOutputStream(u)){
                byte[] b=new byte[65536];int n;while((n=in.read(b))>0)out.write(b,0,n);
            }
            startActivitySync(new Intent(c,EditorActivity.class).setData(u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }catch(Exception error){throw new IllegalStateException(error);}
    }
}
