package com.singlesmusic.capture;
import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import java.io.File;
public class EditorSmoke extends Instrumentation {
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Context c=getTargetContext();
        File file=new File(c.getFilesDir(),"test-video.mp4");
        startActivitySync(new Intent(c,EditorActivity.class).setData(Uri.fromFile(file)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
