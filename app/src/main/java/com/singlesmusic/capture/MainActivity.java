package com.singlesmusic.capture;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    static final int BG=0xFF101014, PANEL=0xFF1A1A21, BORDER=0xFF303039, INK=0xFFF5F4F7, MUTED=0xFF9999AA, ACCENT=0xFFFF645E;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Config config;
    private LinearLayout root,body,nav;
    private TextView timer,state,record,pause;
    private int page=0;
    private boolean launching,receiverRegistered;
    private Intent captureConsent;
    private AlertDialog countdownDialog;
    private final BroadcastReceiver changes=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){refreshState();}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        config=Config.read(this);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(changes,new IntentFilter(CaptureService.CHANGED),RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes,new IntentFilter(CaptureService.CHANGED));
        receiverRegistered=true;
        page=getIntent().getBooleanExtra("library",false)?1:0;render();
        if(getIntent().getBooleanExtra("quickRecord",false))handler.postDelayed(this::begin,350);
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);if(i.getBooleanExtra("library",false)){page=1;render();}else if(i.getBooleanExtra("quickRecord",false)){page=0;render();begin();}}
    @Override protected void onResume(){super.onResume();if(config!=null){config=Config.read(this);render();}}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);if(countdownDialog!=null)countdownDialog.dismiss();if(receiverRegistered)unregisterReceiver(changes);super.onDestroy();}
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable rounded(int color,int radius,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setIncludeFontPadding(false);return t;}
    private void gap(LinearLayout l,int h){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private void add(LinearLayout l,View v,int height){l.addView(v,new LinearLayout.LayoutParams(-1,height<0?height:dp(height)));}
    private TextView button(String label,int color,Runnable action){TextView t=text(label,15,color==ACCENT?0xFF1D1113:INK,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(12),dp(12),dp(12),dp(12));t.setBackground(rounded(color,18,color==PANEL?BORDER:0));t.setOnClickListener(v->action.run());return t;}
    private LinearLayout card(){LinearLayout l=vertical();l.setBackground(rounded(PANEL,24,BORDER));l.setPadding(dp(18),dp(18),dp(18),dp(18));return l;}
    private void render(){
        root=vertical();root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,insets)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);}return insets;});
        if(Build.VERSION.SDK_INT<35)root.setOnApplyWindowInsetsListener(null);
        setContentView(root);
        root.requestApplyInsets();
        LinearLayout header=horizontal();header.setPadding(dp(22),dp(16),dp(22),dp(14));
        ImageView logo=new ImageView(this);logo.setImageResource(com.singlesmusic.capture.R.drawable.ic_capture);header.addView(logo,new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout brand=vertical();brand.setPadding(dp(12),0,0,0);brand.addView(text("Single S",14,MUTED,true));gap(brand,4);brand.addView(text("CAPTURE",22,INK,true));header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView v=text("v1.0",12,MUTED,false);header.addView(v);add(root,header,-2);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        body=vertical();body.setPadding(dp(20),dp(8),dp(20),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        timer=null;state=null;record=null;pause=null;
        if(page==0)home();else if(page==1)library();else settings();
        nav=horizontal();nav.setPadding(dp(12),dp(8),dp(12),dp(11));nav.setBackgroundColor(0xFF15151A);
        String[] labels={"Capture","Library","Settings"},glyphs={"◉","▣","⚙"};
        for(int j=0;j<3;j++){final int p=j;LinearLayout item=vertical();item.setGravity(Gravity.CENTER);int col=j==page?ACCENT:MUTED;
            TextView icon=text(glyphs[j],23,col,true);icon.setGravity(Gravity.CENTER);item.addView(icon);gap(item,6);
            TextView l=text(labels[j],12,col,true);item.addView(l);item.setOnClickListener(w->{page=p;render();});nav.addView(item,new LinearLayout.LayoutParams(0,dp(62),1));}
        add(root,nav,-2);refreshState();
    }
    private void heading(String title,String sub){body.addView(text(title,32,INK,true));gap(body,7);body.addView(text(sub,14,MUTED,false));gap(body,22);}
    private void home(){
        heading("Screen capture","Create clean, high-quality recordings.");
        LinearLayout hero=card();hero.setGravity(Gravity.CENTER_HORIZONTAL);hero.setPadding(dp(20),dp(25),dp(20),dp(20));
        TextView label=text("SCREEN RECORDER",12,MUTED,true);label.setLetterSpacing(.12f);hero.addView(label);gap(hero,20);
        View outer=new View(this);GradientDrawable ring=new GradientDrawable();ring.setShape(GradientDrawable.OVAL);ring.setColor(0xFF342126);ring.setStroke(dp(2),ACCENT);outer.setBackground(ring);hero.addView(outer,new LinearLayout.LayoutParams(dp(76),dp(76)));
        gap(hero,18);timer=text("00:00:00",42,INK,true);timer.setTypeface(Typeface.create("monospace",Typeface.NORMAL));hero.addView(timer);gap(hero,8);state=text("Ready to record",14,MUTED,false);state.setGravity(Gravity.CENTER);hero.addView(state);gap(hero,24);
        record=button("●   Start recording",ACCENT,()->{if(CaptureService.active)send(CaptureService.STOP);else begin();});add(hero,record,56);
        gap(hero,10);pause=button("Pause",PANEL,()->send(CaptureService.PAUSE));add(hero,pause,48);
        add(body,hero,-2);gap(body,22);
        LinearLayout specs=horizontal();
        String quality=config.resolution==0?"Native":config.resolution+"p";
        metric(specs,quality,"Resolution");metric(specs,config.fps+" FPS","Frame rate");metric(specs,config.mbps+" Mbps","Bitrate");add(body,specs,-2);gap(body,20);
        body.addView(text("Recording setup",19,INK,true));gap(body,12);
        LinearLayout setup=card();row(setup,"Audio source",audioName(config.audio),()->choice("Audio source",new String[]{"No audio","Microphone","Internal audio","Internal + microphone"},config.audio,n->config.audio=n));
        row(setup,"Quality preset","Customize",()->preset());row(setup,"Countdown",config.countdown==0?"Off":config.countdown+" seconds",()->seconds());row(setup,"More settings","→",()->{page=2;render();});
        add(body,setup,-2);gap(body,12);body.addView(text("Recordings stay on your device. Screen capture always requires Android permission.",12,MUTED,false));
    }
    private void metric(LinearLayout l,String a,String b){LinearLayout c=card();c.setGravity(Gravity.CENTER);c.setPadding(dp(5),dp(14),dp(5),dp(14));TextView n=text(a,17,INK,true);n.setGravity(Gravity.CENTER);c.addView(n);gap(c,6);c.addView(text(b,11,MUTED,false));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),0,dp(3),0);l.addView(c,p);}
    private void row(LinearLayout l,String a,String b,Runnable r){LinearLayout line=horizontal();line.setMinimumHeight(dp(54));TextView label=text(a,15,INK,true);line.addView(label,new LinearLayout.LayoutParams(0,-2,1));TextView detail=text(b,13,MUTED,false);detail.setGravity(Gravity.END);line.addView(detail,new LinearLayout.LayoutParams(-2,-2));line.setOnClickListener(v->r.run());add(l,line,-2);}
    private String audioName(int n){return new String[]{"Silent","Microphone","Internal audio","Internal + mic"}[Math.max(0,Math.min(3,n))];}
    interface Selected{void select(int i);}
    private void choice(String title,String[] options,int selected,Selected on){if(CaptureService.active){toast("Stop recording before changing settings.");return;}new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(options,selected,(d,n)->{on.select(n);config.save(this);d.dismiss();render();}).setNegativeButton("Cancel",null).show();}
    private int index(int[] items,int v){for(int i=0;i<items.length;i++)if(items[i]==v)return i;return -1;}
    private void chooseInts(String title,String[] labels,int[] values,int current,java.util.function.IntConsumer set){choice(title,labels,index(values,current),n->set.accept(values[n]));}
    private void seconds(){chooseInts("Countdown",new String[]{"Off","3 seconds","5 seconds","10 seconds"},new int[]{0,3,5,10},config.countdown,n->config.countdown=n);}
    private void preset(){choice("Quality preset",new String[]{"Compact • 480p / 30 fps / 4 Mbps","Balanced • 720p / 30 fps / 8 Mbps","High quality • 1080p / 30 fps / 12 Mbps","Gameplay • 1080p / 60 fps / 20 Mbps","Native display • 30 fps / 24 Mbps"},-1,n->{int[] r={480,720,1080,1080,0},f={30,30,30,60,30},b={4,8,12,20,24};config.resolution=r[n];config.fps=f[n];config.mbps=b[n];});}
    private void settings(){
        heading("Settings","Fine-tune your capture.");
        LinearLayout v=card();v.addView(text("Video",18,INK,true));gap(v,8);
        row(v,"Quality preset","Select",this::preset);
        row(v,"Resolution",config.resolution==0?"Native display":config.resolution+"p",()->chooseInts("Resolution",new String[]{"360p","480p","720p","1080p","1440p","2160p","Native display"},new int[]{360,480,720,1080,1440,2160,0},config.resolution,n->config.resolution=n));
        row(v,"Frame rate",config.fps+" FPS",()->chooseInts("Frame rate",new String[]{"24 fps","30 fps","48 fps","60 fps","90 fps","120 fps"},new int[]{24,30,48,60,90,120},config.fps,n->config.fps=n));
        row(v,"Bitrate",config.mbps+" Mbps",()->chooseInts("Bitrate",new String[]{"2 Mbps","4 Mbps","8 Mbps","12 Mbps","16 Mbps","20 Mbps","24 Mbps","32 Mbps","48 Mbps","64 Mbps"},new int[]{2,4,8,12,16,20,24,32,48,64},config.mbps,n->config.mbps=n));
        row(v,"Video encoder",config.hevc?"H.265 / HEVC":"H.264 / AVC",()->choice("Video encoder",new String[]{"H.264 • best compatibility","H.265 • efficient compression"},config.hevc?1:0,n->config.hevc=n==1));
        row(v,"Orientation",new String[]{"Current display","Portrait","Landscape"}[config.orientation],()->choice("Orientation",new String[]{"Current display","Portrait","Landscape"},config.orientation,n->config.orientation=n));
        gap(v,6);v.addView(text(String.format(Locale.US,"Approx. %.0f MB/min at this bitrate. Resolution is capped at native display size; codec support varies by device.",config.mbps*7.5),12,MUTED,false));add(body,v,-2);gap(body,14);
        LinearLayout a=card();a.addView(text("Audio & controls",18,INK,true));
        row(a,"Audio source",audioName(config.audio),()->choice("Audio source",new String[]{"Silent","Microphone","Internal audio","Internal + microphone"},config.audio,n->config.audio=n));
        row(a,"Countdown",config.countdown==0?"Off":config.countdown+" seconds",this::seconds);
        row(a,"Auto-stop",config.limit==0?"Off":config.limit+" min",()->chooseInts("Auto-stop",new String[]{"Off","5 minutes","10 minutes","30 minutes","60 minutes"},new int[]{0,5,10,30,60},config.limit,n->config.limit=n));
        toggle(a,"Stop when screen locks",config.stopOnLock,x->config.stopOnLock=x);
        toggle(a,"Floating controls",config.floating,x->{config.floating=x;if(x&&!Settings.canDrawOverlays(this))startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));});
        gap(a,6);a.addView(text("Floating controls may be visible in full-screen recordings. Add the Capture tile from your phone's Quick Settings editor.",12,MUTED,false));add(body,a,-2);gap(body,14);
        LinearLayout p=card();p.addView(text("Privacy & storage",18,INK,true));gap(p,12);p.addView(text("No ads, account, network access or watermark. MP4 files are saved in Movies/Single S Capture. Protected apps can block capture or audio.",14,MUTED,false));add(body,p,-2);
    }
    interface BoolSet{void set(boolean value);}
    private void toggle(LinearLayout l,String title,boolean value,BoolSet s){Switch w=new Switch(this);w.setText(title);w.setTextColor(INK);w.setTextSize(15);w.setChecked(value);w.setPadding(0,dp(12),0,dp(12));w.setOnCheckedChangeListener((b,x)->{if(CaptureService.active){b.setOnCheckedChangeListener(null);b.setChecked(value);toast("Stop recording first.");return;}s.set(x);config.save(this);});add(l,w,-2);}
    private void refreshState(){
        if(timer!=null)timer.setText(CaptureService.format(CaptureService.elapsed));
        if(state!=null)state.setText(CaptureService.paused?"Paused":CaptureService.status);
        if(record!=null)record.setText(CaptureService.active?"■   Stop & save":"●   Start recording");
        if(pause!=null){pause.setVisibility(CaptureService.active&&CaptureService.ready?View.VISIBLE:View.GONE);pause.setText(CaptureService.paused?"Resume recording":"Pause recording");}
    }
    private void send(String action){startService(new Intent(this,CaptureService.class).setAction(action));}
    private void begin(){
        if(CaptureService.active||launching)return;launching=true;
        config=Config.read(this);
        ArrayList<String> permissions=new ArrayList<>();
        if(config.audio!=Config.NONE&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.RECORD_AUDIO);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        if(!permissions.isEmpty()){requestPermissions(permissions.toArray(new String[0]),50);return;}
        requestCapture();
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] results){super.onRequestPermissionsResult(code,p,results);if(code!=50)return;
        if(config.audio!=Config.NONE&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){launching=false;toast("Allow microphone/audio access or select Silent audio.");return;}requestCapture();}
    private void countdown(){
        if(config.countdown==0){launchService();return;}
        countdownDialog=new AlertDialog.Builder(this).setTitle("Get ready").setMessage("Starting in "+config.countdown+"…").setNegativeButton("Cancel",(d,w)->{launching=false;captureConsent=null;}).setOnCancelListener(d->{launching=false;captureConsent=null;}).create();countdownDialog.show();
        final int[] left={config.countdown};
        handler.postDelayed(new Runnable(){public void run(){if(!launching||countdownDialog==null||!countdownDialog.isShowing())return;left[0]--;if(left[0]==0){countdownDialog.dismiss();countdownDialog=null;launchService();}else{countdownDialog.setMessage("Starting in "+left[0]+"…");handler.postDelayed(this,1000);}}},1000);
    }
    private void requestCapture(){try{startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),51);}catch(Exception e){launching=false;toast(e.getMessage());}}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req!=51)return;
        if(result!=RESULT_OK||data==null){launching=false;toast("Screen recording canceled.");return;}
        captureConsent=data;countdown();}
    private void launchService(){launching=false;Intent data=captureConsent;captureConsent=null;if(data==null)return;
        Intent service=new Intent(this,CaptureService.class).setAction(CaptureService.START).putExtra("result",RESULT_OK).putExtra("consent",data);
        try{startForegroundService(service);moveTaskToBack(true);}catch(Exception e){toast("Unable to start recording: "+e.getMessage());}}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private static final class Clip{Uri uri;String name;long ms,bytes;}
    private ArrayList<Clip> clips(){
        ArrayList<Clip> list=new ArrayList<>();
        String[] cols={MediaStore.Video.Media._ID,MediaStore.Video.Media.DISPLAY_NAME,MediaStore.Video.Media.DURATION,MediaStore.Video.Media.SIZE};
        try(Cursor c=getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,cols,MediaStore.Video.Media.RELATIVE_PATH+" = ? AND "+MediaStore.Video.Media.IS_PENDING+" = 0",new String[]{"Movies/Single S Capture/"},MediaStore.Video.Media.DATE_ADDED+" DESC")){
            if(c!=null)while(c.moveToNext()){Clip clip=new Clip();clip.uri=ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,c.getLong(0));clip.name=c.getString(1);clip.ms=c.getLong(2);clip.bytes=c.getLong(3);list.add(clip);}
        }catch(Exception e){toast("Unable to load captures.");}
        return list;
    }
    private void library(){
        heading("Your library","Browse, edit and share your recordings.");
        ArrayList<Clip> clips=clips();
        if(clips.isEmpty()){LinearLayout empty=card();empty.setGravity(Gravity.CENTER);empty.setPadding(dp(18),dp(42),dp(18),dp(42));empty.addView(text("▣",42,MUTED,true));gap(empty,20);empty.addView(text("No recordings yet",20,INK,true));gap(empty,10);empty.addView(text("Your saved captures will appear here.",14,MUTED,false));gap(empty,24);add(empty,button("Start recording",ACCENT,()->{page=0;render();begin();}),52);add(body,empty,-2);return;}
        LinearLayout list=vertical();TextView count=text(clips.size()+" recordings",14,MUTED,true);list.addView(count);gap(list,12);
        EditText search=new EditText(this);search.setSingleLine();search.setHint("Search recordings");search.setTextSize(14);add(body,search,52);gap(body,12);add(body,list,-2);
        LinearLayout items=vertical();add(list,items,-2);
        java.util.function.Consumer<String> fill=q->{items.removeAllViews();for(Clip c:clips){if(!c.name.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))continue;LinearLayout item=card();item.setPadding(dp(12),dp(12),dp(12),dp(12));LinearLayout line=horizontal();ImageView im=new ImageView(this);im.setBackground(rounded(0xFF292931,12,0));im.setScaleType(ImageView.ScaleType.CENTER_CROP);im.setImageResource(R.drawable.ic_capture);line.addView(im,new LinearLayout.LayoutParams(dp(72),dp(72)));
            LinearLayout info=vertical();info.setPadding(dp(12),0,dp(6),0);TextView name=text(c.name,14,INK,true);name.setMaxLines(2);info.addView(name);gap(info,6);info.addView(text(CaptureService.format(c.ms)+"  •  "+String.format(Locale.US,"%.1f MB",c.bytes/1_000_000.0),12,MUTED,false));line.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView more=text("⋮",26,INK,true);more.setGravity(Gravity.CENTER);line.addView(more,new LinearLayout.LayoutParams(dp(44),dp(52)));more.setOnClickListener(w->clipMenu(c));info.setOnClickListener(w->preview(c));im.setOnClickListener(w->preview(c));add(item,line,-2);add(items,item,-2);gap(items,10);}};
        fill.accept("");search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){fill.accept(s.toString());}public void afterTextChanged(android.text.Editable e){}});
    }
    private void preview(Clip c){VideoView vv=new VideoView(this);vv.setVideoURI(c.uri);MediaController ctrl=new MediaController(this);ctrl.setAnchorView(vv);vv.setMediaController(ctrl);AlertDialog d=new AlertDialog.Builder(this).setTitle(c.name).setView(vv).setPositiveButton("Close",null).setNeutralButton("Share",(x,y)->share(c)).create();d.setOnDismissListener(x->vv.stopPlayback());d.show();vv.start();}
    private void share(Clip c){Intent i=new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM,c.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Share recording"));}
    private void clipMenu(Clip c){String[] options={"Play","Share","Rename","Trim a copy","Export frame","Delete"};new AlertDialog.Builder(this).setTitle(c.name).setItems(options,(d,n)->{switch(n){case 0:preview(c);break;case 1:share(c);break;case 2:rename(c);break;case 3:trim(c);break;case 4:frame(c);break;case 5:delete(c);break;}}).show();}
    private void rename(Clip c){EditText e=new EditText(this);e.setSingleLine();e.setText(c.name.replaceFirst("(?i)\\.mp4$",""));new AlertDialog.Builder(this).setTitle("Rename recording").setView(e).setPositiveButton("Save",(d,n)->{String name=e.getText().toString().trim().replaceAll("[/\\\\]","_");if(name.isEmpty())return;try{ContentValues cv=new ContentValues();cv.put(MediaStore.Video.Media.DISPLAY_NAME,name+".mp4");getContentResolver().update(c.uri,cv,null,null);render();}catch(Exception ex){toast(ex.getMessage());}}).setNegativeButton("Cancel",null).show();}
    private void delete(Clip c){new AlertDialog.Builder(this).setTitle("Delete recording?").setMessage(c.name+" will be permanently deleted.").setPositiveButton("Delete",(d,n)->{try{getContentResolver().delete(c.uri,null,null);render();}catch(Exception e){toast(e.getMessage());}}).setNegativeButton("Cancel",null).show();}
    private void trim(Clip c){LinearLayout box=vertical();box.setPadding(dp(20),dp(12),dp(20),dp(8));EditText start=new EditText(this),end=new EditText(this);start.setInputType(8194);end.setInputType(8194);start.setHint("Start (seconds)");end.setHint("End (seconds)");start.setText("0");end.setText(String.format(Locale.US,"%.2f",c.ms/1000.0));box.addView(start);box.addView(end);box.addView(text("Creates a new MP4 starting at the nearest earlier keyframe. Original stays unchanged.",12,MUTED,false));
        new AlertDialog.Builder(this).setTitle("Trim a copy").setView(box).setPositiveButton("Export",(d,n)->{try{double a=Double.parseDouble(start.getText().toString()),b=Double.parseDouble(end.getText().toString());if(!Double.isFinite(a)||!Double.isFinite(b)||a<0||b<=a||b>c.ms/1000.0+.05)throw new IllegalArgumentException("Choose a valid time range.");runEdit("Trimming…",()->MediaTools.trim(this,c.uri,(long)(a*1e6),(long)(b*1e6)));}catch(Exception e){toast(e.getMessage());}}).setNegativeButton("Cancel",null).show();}
    private void frame(Clip c){EditText t=new EditText(this);t.setInputType(8194);t.setHint("Time (seconds)");t.setText("0");new AlertDialog.Builder(this).setTitle("Export screenshot from video").setView(t).setPositiveButton("Save PNG",(d,n)->{try{double v=Double.parseDouble(t.getText().toString());if(!Double.isFinite(v)||v<0||v>c.ms/1000.0)throw new IllegalArgumentException("Choose a valid time.");runEdit("Exporting frame…",()->MediaTools.frame(this,c.uri,(long)(v*1e6)));}catch(Exception e){toast(e.getMessage());}}).setNegativeButton("Cancel",null).show();}
    interface EditTask{void execute() throws Exception;}
    private void runEdit(String title,EditTask task){ProgressDialog progress=new ProgressDialog(this);progress.setMessage(title);progress.setCancelable(false);progress.show();new Thread(()->{String msg="Export saved";try{task.execute();}catch(Exception e){msg="Export failed: "+e.getMessage();}String result=msg;runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){progress.dismiss();toast(result);render();}});},"capture-export").start();}
}
