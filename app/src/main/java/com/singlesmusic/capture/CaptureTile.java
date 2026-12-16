package com.singlesmusic.capture;
import android.app.PendingIntent;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
public class CaptureTile extends TileService {
    @Override public void onStartListening(){super.onStartListening(); Tile t=getQsTile(); if(t!=null){t.setState(CaptureService.active?Tile.STATE_ACTIVE:Tile.STATE_INACTIVE); t.setLabel(CaptureService.active?"Stop capture":"Single S Capture");t.updateTile();}}
    @Override public void onClick(){
        if(CaptureService.active){startService(new Intent(this,CaptureService.class).setAction(CaptureService.STOP));return;}
        Intent i=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("quickRecord",true);
        if(Build.VERSION.SDK_INT>=34)startActivityAndCollapse(PendingIntent.getActivity(this,44,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        else openLegacy(i);
    }
    // The PendingIntent overload only exists on API 34 and later.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private void openLegacy(Intent i){startActivityAndCollapse(i);}
}
