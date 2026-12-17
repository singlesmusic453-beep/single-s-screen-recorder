package com.singlesmusic.capture;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class CaptureService extends Service {
    static final String START="capture.start",STOP="capture.stop",PAUSE="capture.pause",MARK="capture.mark",CHANGED="capture.changed";
    static final String REPLAY="capture.replay",ZOOM="capture.zoom",DRAW="capture.draw";
    private Pro pro;private LiveTools live;
    private final java.util.ArrayList<Long> replays=new java.util.ArrayList<>();
    static volatile String levels="";
    static volatile boolean active,ready,paused;
    static volatile long elapsed;
    static volatile int markerCount;
    private final java.util.ArrayList<StudioStore.Marker> markers=new java.util.ArrayList<>();
    static volatile String status="Ready to record";
    static volatile String activeProfile="";
    private final Handler main=new Handler(Looper.getMainLooper());
    private MediaProjection projection;
    private CaptureEngine engine;
    private Uri output;
    private Config config;
    private WindowManager wm;
    private LinearLayout bubble;
    private TextView timer, pauseButton;
    private WindowManager.LayoutParams bubbleParams;
    private PowerManager.WakeLock wake;
    private boolean finishing;
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){if(config!=null&&config.stopOnLock)requestStop();}
    };
    private final Runnable tick=new Runnable(){public void run(){
        if(!active)return;
        if(engine!=null){elapsed=engine.elapsed();paused=engine.paused();}
        if(engine!=null&&ready){
            int thermal=getSystemService(PowerManager.class).getCurrentThermalStatus();
            engine.thermal(thermal>=PowerManager.THERMAL_STATUS_MODERATE||engine.backlog());
            if(pro.on("thermal")&&thermal>=PowerManager.THERMAL_STATUS_CRITICAL)requestStop();
            levels=pro.on("meter")&&config.audio!=0?String.format(Locale.US,"L %d%%   R %d%%",engine.left*100/32768,engine.right*100/32768):"";
            if(engine.hot)levels+="  •  Cooling";
        }
        if(timer!=null)timer.setText(format(elapsed)+(levels.isEmpty()?"":"\n"+levels));
        if(pauseButton!=null)pauseButton.setText(paused?"▶":"Ⅱ");
        if(Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
            getSystemService(NotificationManager.class).notify(12,notification());
        broadcast();
        main.postDelayed(this,1000);
    }};
    @Override public void onCreate(){
        super.onCreate();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("capture","Screen capture",NotificationManager.IMPORTANCE_LOW));
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF),RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null){stopSelf();return START_NOT_STICKY;}
        String action=i.getAction();
        if(REPLAY.equals(action)||ZOOM.equals(action)||DRAW.equals(action)){
            if(ready&&active&&!finishing&&engine!=null){
                if(REPLAY.equals(action)&&pro.on("replay")&&replays.size()<40){replays.add(engine.elapsed());Toast.makeText(this,"Replay queued for export after stop",Toast.LENGTH_SHORT).show();}
                if(ZOOM.equals(action)&&pro.on("zoom"))engine.zoom();
                if(DRAW.equals(action)&&live!=null)live.draw();
            }else if(!active)stopSelf();
            return START_NOT_STICKY;
        }
        if(MARK.equals(action)){mark();return START_NOT_STICKY;}
        if(STOP.equals(action)){requestStop();return START_NOT_STICKY;}
        if(PAUSE.equals(action)){if(engine!=null&&ready&&!finishing){engine.toggle();paused=engine.paused();broadcast();}return START_NOT_STICKY;}
        if(!START.equals(action)||active)return START_NOT_STICKY;
        pro=new Pro(this);levels="";replays.clear();config=Config.read(this);active=true;ready=false;paused=false;elapsed=0;finishing=false;status="Optimizing video encoder…";activeProfile="";markers.clear();markerCount=0;
        try{
            int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
            if(Build.VERSION.SDK_INT>=30&&config.microphone())type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            if(Build.VERSION.SDK_INT>=30&&pro.on("face")&&Settings.canDrawOverlays(this)&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
            startForeground(12,notification(),type);
            Intent consent=Build.VERSION.SDK_INT>=33?i.getParcelableExtra("consent",Intent.class):i.getParcelableExtra("consent");
            if(consent==null)throw new IllegalArgumentException("Screen capture permission was not provided.");
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(i.getIntExtra("result",Activity.RESULT_CANCELED),consent);
            if(projection==null)throw new IllegalStateException("Screen capture permission canceled.");
            projection.registerCallback(new MediaProjection.Callback(){@Override public void onStop(){requestStop();}},main);
            DisplayMetrics metrics=new DisplayMetrics();
            getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(metrics);
            int[] size=config.size(metrics);
            ContentValues values=new ContentValues();
            values.put(MediaStore.Video.Media.DISPLAY_NAME,"Capture_"+new SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date())+".mp4");
            values.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");
            values.put(MediaStore.Video.Media.RELATIVE_PATH,Environment.DIRECTORY_MOVIES+"/Single S Capture");
            values.put(MediaStore.Video.Media.IS_PENDING,1);
            output=getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values);
            if(output==null)throw new IllegalStateException("Unable to create recording.");
            ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(output,"rw");
            if(fd==null)throw new IllegalStateException("Unable to open recording.");
            wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"SingleSCapture:recording");
            wake.acquire(12L*60*60*1000);
            engine=new CaptureEngine(this,projection,config,size[0],size[1],metrics.densityDpi,fd,new CaptureEngine.Listener(){
                public void ready(){main.post(()->{if(finishing)return;ready=true;activeProfile=engine.profile();status="Recording";live=new LiveTools(CaptureService.this,CaptureService.this::mark);live.start();if(config.floating&&!pro.on("ghost")&&Settings.canDrawOverlays(CaptureService.this))showBubble();broadcast();});}
                public void finished(boolean saved,String error){main.post(()->finish(saved,error));}
            });
            new Thread(engine,"capture-encoder").start();
            main.post(tick);
            broadcast();
        }catch(Exception e){finish(false,e.getMessage());}
        return START_NOT_STICKY;
    }
    private void mark(){
        if(!active||!ready||paused||finishing||engine==null)return;
        long ms=engine.elapsed();
        if(markers.size()>=250||(markers.size()>0&&ms-markers.get(markers.size()-1).ms<350))return;
        markers.add(new StudioStore.Marker(ms,"Moment "+(markers.size()+1)));markerCount=markers.size();
        Toast.makeText(this,"Moment marked • "+format(ms),Toast.LENGTH_SHORT).show();broadcast();
    }
    private void requestStop(){
        if(!active||finishing)return;
        finishing=true;status="Saving recording…";removeBubble();broadcast();
        if(engine!=null)engine.stop();else finish(false,"Capture stopped");
    }
    private void finish(boolean saved,String error){
        if(!active)return;
        main.removeCallbacks(tick);removeBubble();if(live!=null)live.close();finishing=true;levels="";
        if(output!=null){
            try{if(saved){ContentValues v=new ContentValues();v.put(MediaStore.Video.Media.IS_PENDING,0);getContentResolver().update(output,v,null,null);if(!markers.isEmpty())StudioStore.saveMarkers(this,output,markers);}else getContentResolver().delete(output,null,null);}
            catch(Exception e){saved=false;error=e.getMessage();}
        }
        if(saved&&!replays.isEmpty()){
            final Uri source=output;final java.util.List<Long> times=new java.util.ArrayList<>(replays);final long span=pro.n("replay")*1000L;
            new Thread(()->{for(long end:times)try{MediaTools.trim(getApplicationContext(),source,Math.max(0,end-span)*1000,end*1000);}catch(Exception e){main.post(()->Toast.makeText(this,"Replay export failed",Toast.LENGTH_SHORT).show());}},"replay-export").start();
        }
        if(projection!=null){try{projection.stop();}catch(Exception ignored){}projection=null;}
        if(wake!=null&&wake.isHeld())wake.release();
        active=false;ready=false;paused=false;status=saved?(error==null?"Recording saved":"Recording saved • "+error):("Capture failed: "+(error==null?"Unknown error":error));
        broadcast();stopForeground(STOP_FOREGROUND_REMOVE);
        if(saved){
            Intent open=new Intent(this,MainActivity.class).putExtra("library",true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            Notification n=new Notification.Builder(this,"capture").setSmallIcon(R.drawable.ic_capture).setContentTitle("Recording saved").setContentText("Tap to open your captures").setAutoCancel(true).setContentIntent(PendingIntent.getActivity(this,13,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE)).build();
            if(Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
                getSystemService(NotificationManager.class).notify(13,n);
        }else Toast.makeText(this,status,Toast.LENGTH_LONG).show();
        stopSelf();
    }
    private void broadcast(){TileService.requestListeningState(this,new ComponentName(this,CaptureTile.class));}
    private Notification notification(){
        Intent open=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi=PendingIntent.getActivity(this,11,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=new Notification.Builder(this,"capture").setSmallIcon(R.drawable.ic_capture).setContentTitle(finishing?"Saving capture…":paused?"Capture paused":"Single S Capture").setContentText(format(elapsed)+"  •  "+(ready&&!finishing?(levels.isEmpty()?activeProfile:levels):status)).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(pi).setVisibility(Notification.VISIBILITY_PUBLIC);
        if(ready&&!finishing)b.addAction(new Notification.Action.Builder(null,paused?"Resume":"Pause",action(PAUSE,1)).build());
        if(ready&&!finishing&&!paused&&pro.on("replay"))b.addAction(new Notification.Action.Builder(null,"Replay "+pro.n("replay")+"s",action(REPLAY,4)).build());
        else if(ready&&!finishing&&!paused)b.addAction(new Notification.Action.Builder(null,"Mark moment",action(MARK,3)).build());
        b.addAction(new Notification.Action.Builder(null,"Stop & save",action(STOP,2)).build());
        return b.build();
    }
    private PendingIntent action(String a,int id){return PendingIntent.getService(this,id,new Intent(this,CaptureService.class).setAction(a),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private int dp(float d){return (int)(d*getResources().getDisplayMetrics().density+.5f);}
    private void showBubble(){
        try{
            wm=getSystemService(WindowManager.class);
            bubble=new LinearLayout(this);bubble.setGravity(Gravity.CENTER_VERTICAL);bubble.setPadding(dp(10),dp(4),dp(4),dp(4));
            GradientDrawable bg=new GradientDrawable();bg.setColor(pro.n("bubble")==1?0xda243a54:0xf21b1b22);bg.setCornerRadius(dp(pro.n("bubble")==1?10:28));bg.setStroke(dp(1),0xFF45454C);bubble.setBackground(bg);
            timer=new TextView(this);timer.setTextColor(Color.WHITE);timer.setTextSize(13);timer.setPadding(dp(4),0,dp(8),0);timer.setText(format(elapsed));bubble.addView(timer);
            pauseButton=overlayButton("Ⅱ",()->{if(engine!=null){engine.toggle();paused=engine.paused();pauseButton.setText(paused?"▶":"Ⅱ");broadcast();}});
            bubble.addView(pauseButton);TextView mark=overlayButton("◇",this::mark);mark.setContentDescription("Mark moment");if(pro.n("bubble")!=2)bubble.addView(mark);
            if(pro.on("zoom"))bubble.addView(overlayButton("2×",()->engine.zoom()));
            if(pro.on("draw"))bubble.addView(overlayButton("✎",()->live.draw()));
            bubble.addView(overlayButton("■",this::requestStop));
            bubbleParams=new WindowManager.LayoutParams(-2,dp(48),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);
            bubbleParams.gravity=Gravity.TOP|Gravity.START;bubbleParams.x=dp(12);bubbleParams.y=dp(100);
            timer.setOnTouchListener(new View.OnTouchListener(){float x,y;int ox,oy;public boolean onTouch(View v,android.view.MotionEvent e){
                if(e.getAction()==MotionEvent.ACTION_DOWN){x=e.getRawX();y=e.getRawY();ox=bubbleParams.x;oy=bubbleParams.y;return true;}
                if(e.getAction()==MotionEvent.ACTION_UP){v.performClick();return true;}
                if(e.getAction()==MotionEvent.ACTION_MOVE){bubbleParams.x=Math.max(0,ox+(int)(e.getRawX()-x));bubbleParams.y=Math.max(0,oy+(int)(e.getRawY()-y));wm.updateViewLayout(bubble,bubbleParams);return true;}return true;}});
            wm.addView(bubble,bubbleParams);
        }catch(Exception e){removeBubble();}
    }
    private TextView overlayButton(String s,Runnable r){TextView t=new TextView(this);t.setText(s);t.setTextSize(19);t.setTextColor(0xFFFF645E);t.setGravity(Gravity.CENTER);t.setLayoutParams(new LinearLayout.LayoutParams(dp(44),-1));t.setOnClickListener(v->r.run());return t;}
    private void removeBubble(){if(bubble!=null&&wm!=null)try{wm.removeView(bubble);}catch(Exception ignored){}bubble=null;timer=null;pauseButton=null;}
    static String format(long ms){long s=ms/1000;return String.format(Locale.US,"%02d:%02d:%02d",s/3600,s/60%60,s%60);}
    @Override public void onDestroy(){main.removeCallbacks(tick);removeBubble();if(live!=null)live.close();if(engine!=null&&active)engine.stop();try{unregisterReceiver(screenOff);}catch(Exception ignored){}super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
