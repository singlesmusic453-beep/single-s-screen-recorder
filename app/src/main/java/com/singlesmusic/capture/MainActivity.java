package com.singlesmusic.capture;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.LruCache;
import android.util.Size;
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
    static final int BG=0xFF0C0D12, PANEL=0xFF181921, BORDER=0xFF2A2C36, INK=0xFFF5F3F5, MUTED=0xFFA2A3B0, ACCENT=0xFFFF666A;
    static final int SOFT=0xFF22232D, GREEN=0xFF91DCB4;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Config config;
    private LinearLayout root,body,nav;
    private TextView timer,state,record,pause,actualProfile;
    private StudioIcon.RecordOrbit orbit;
    private final java.util.concurrent.ExecutorService imageWorker=java.util.concurrent.Executors.newFixedThreadPool(2);
    private final LruCache<String,Bitmap> thumbs=new LruCache<>(40);
    private int page=0;
    private boolean launching;
    private Intent captureConsent;
    private AlertDialog countdownDialog;
    // Session state is process-local, so no externally reachable broadcast is needed.
    private final Runnable statusRefresh=new Runnable(){public void run(){refreshState();handler.postDelayed(this,500);}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        config=Config.read(this);
        page=getIntent().getBooleanExtra("library",false)?1:0;render();
        if(getIntent().getBooleanExtra("quickRecord",false))handler.postDelayed(this::begin,350);
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);if(i.getBooleanExtra("library",false)){page=1;render();}else if(i.getBooleanExtra("quickRecord",false)){page=0;render();begin();}}
    @Override protected void onResume(){super.onResume();if(config!=null){config=Config.read(this);render();}handler.removeCallbacks(statusRefresh);handler.post(statusRefresh);}
    @Override protected void onPause(){handler.removeCallbacks(statusRefresh);super.onPause();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);if(countdownDialog!=null)countdownDialog.dismiss();imageWorker.shutdownNow();super.onDestroy();}
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable rounded(int color,int radius,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    private RippleDrawable ripple(int color,int radius,int stroke){return new RippleDrawable(ColorStateList.valueOf(0x24FFFFFF),rounded(color,radius,stroke),rounded(Color.WHITE,radius,0));}
    private GradientDrawable gradient(int[] colors,int radius,int stroke){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setIncludeFontPadding(false);return t;}
    private void gap(LinearLayout l,int h){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private void add(LinearLayout l,View v,int height){l.addView(v,new LinearLayout.LayoutParams(-1,height<0?height:dp(height)));}
    private TextView button(String label,int color,Runnable action){TextView t=text(label,15,color==ACCENT?0xFF1D1113:INK,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(12),dp(12),dp(12),dp(12));t.setBackground(ripple(color,18,color==PANEL?BORDER:0));t.setOnClickListener(v->action.run());return t;}
    private LinearLayout card(){LinearLayout l=vertical();l.setBackground(rounded(PANEL,23,BORDER));l.setPadding(dp(18),dp(18),dp(18),dp(18));return l;}
    private void render(){
        root=vertical();root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,insets)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);}return insets;});
        if(Build.VERSION.SDK_INT<35)root.setOnApplyWindowInsetsListener(null);
        setContentView(root);
        root.requestApplyInsets();
        LinearLayout header=horizontal();header.setPadding(dp(20),dp(12),dp(20),dp(12));
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_brand);header.addView(logo,new LinearLayout.LayoutParams(dp(46),dp(46)));
        LinearLayout brand=vertical();brand.setPadding(dp(11),0,0,0);TextView brandName=text("CAPTURE",22,INK,true);brandName.setLetterSpacing(.06f);brand.addView(brandName);
        gap(brand,4);brand.addView(text("SINGLE S MUSIC",10,MUTED,true));header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout local=horizontal();local.setPadding(dp(9),dp(7),dp(9),dp(7));local.setBackground(rounded(SOFT,20,0));
        StudioIcon shield=new StudioIcon(this,"shield",GREEN);local.addView(shield,new LinearLayout.LayoutParams(dp(17),dp(17)));TextView device=text("On-device",11,GREEN,true);device.setPadding(dp(5),0,0,0);local.addView(device);header.addView(local);add(root,header,-2);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        body=vertical();body.setPadding(dp(19),dp(7),dp(19),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        timer=null;state=null;record=null;pause=null;actualProfile=null;orbit=null;
        if(page==0)home();else if(page==1)library();else settings();
        nav=horizontal();nav.setPadding(dp(12),dp(7),dp(12),dp(7));nav.setBackgroundColor(0xFF13141B);
        String[] labels={"Capture","Library","Settings"},glyphs={"capture","library","settings"};
        for(int j=0;j<3;j++){final int p=j;LinearLayout item=vertical();item.setGravity(Gravity.CENTER);int col=j==page?ACCENT:MUTED;
            LinearLayout iconWrap=vertical();iconWrap.setGravity(Gravity.CENTER);if(j==page)iconWrap.setBackground(rounded(0xFF39232E,18,0));
            StudioIcon icon=new StudioIcon(this,glyphs[j],col);iconWrap.addView(icon,new LinearLayout.LayoutParams(dp(24),dp(24)));item.addView(iconWrap,new LinearLayout.LayoutParams(dp(60),dp(34)));
            gap(item,4);TextView l=text(labels[j],12,col,true);item.addView(l);item.setOnClickListener(w->{if(page!=p){page=p;render();}});item.setContentDescription(labels[j]);nav.addView(item,new LinearLayout.LayoutParams(0,dp(62),1));}
        add(root,nav,-2);refreshState();
    }
    private void heading(String title,String sub){body.addView(text(title,29,INK,true));if(!sub.isEmpty()){gap(body,6);body.addView(text(sub,14,MUTED,false));}gap(body,18);}
    private void section(String title,String action,Runnable on){LinearLayout line=horizontal();line.addView(text(title,17,INK,true),new LinearLayout.LayoutParams(0,-2,1));if(action!=null){TextView a=text(action,13,ACCENT,true);a.setPadding(dp(8),dp(8),0,dp(8));a.setOnClickListener(v->on.run());line.addView(a);}add(body,line,-2);gap(body,10);}
    private void home(){
        heading("Screen recorder","");
        LinearLayout hero=card();hero.setGravity(Gravity.CENTER_HORIZONTAL);hero.setBackground(gradient(new int[]{0xFF24212C,0xFF15161F,0xFF181821},28,0xFF3B333F));hero.setPadding(dp(18),dp(17),dp(18),dp(17));
        LinearLayout top=horizontal();TextView mode=text(config.strict?"Exact resolution":"Hardware capture",12,GREEN,true);mode.setPadding(dp(11),dp(7),dp(11),dp(7));mode.setBackground(rounded(0xFF25352F,16,0));top.addView(mode);
        TextView mp4=text("MP4",12,MUTED,true);mp4.setGravity(Gravity.END);top.addView(mp4,new LinearLayout.LayoutParams(0,-2,1));add(hero,top,-2);
        gap(hero,8);orbit=new StudioIcon.RecordOrbit(this);hero.addView(orbit,new LinearLayout.LayoutParams(dp(134),dp(134)));
        timer=text("00:00:00",38,INK,false);timer.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));timer.setLetterSpacing(.04f);hero.addView(timer);gap(hero,7);
        state=text("Ready to record",13,MUTED,false);state.setGravity(Gravity.CENTER);hero.addView(state);
        actualProfile=text("",12,GREEN,true);actualProfile.setGravity(Gravity.CENTER);gap(hero,5);hero.addView(actualProfile);
        gap(hero,16);record=button("Start recording",ACCENT,()->{if(CaptureService.active)send(CaptureService.STOP);else begin();});add(hero,record,54);
        gap(hero,8);pause=button("Pause",SOFT,()->send(CaptureService.PAUSE));add(hero,pause,46);add(body,hero,-2);gap(body,19);
        section("Video quality","Customize",()->{page=2;render();});
        LinearLayout specs=horizontal();String quality=config.resolution==0?"Native":config.resolution+"p";
        metric(specs,quality,"Resolution",()->chooseInts("Resolution",new String[]{"360p","480p","720p","1080p","1440p","2160p","Native display"},new int[]{360,480,720,1080,1440,2160,0},config.resolution,n->config.resolution=n));
        metric(specs,config.fps+" FPS","Frame rate",()->chooseInts("Frame rate",new String[]{"24 fps","30 fps","48 fps","60 fps","90 fps","120 fps"},new int[]{24,30,48,60,90,120},config.fps,n->config.fps=n));
        metric(specs,config.mbps+" Mb/s","Bitrate",()->chooseInts("Bitrate",new String[]{"4 Mbps","8 Mbps","12 Mbps","16 Mbps","24 Mbps","32 Mbps","48 Mbps","64 Mbps","80 Mbps","100 Mbps"},new int[]{4,8,12,16,24,32,48,64,80,100},config.mbps,n->config.mbps=n));add(body,specs,-2);gap(body,18);
        section("Quick controls",null,null);
        LinearLayout options=horizontal();quick(options,"audio","Audio source",audioName(config.audio),()->choice("Audio source",new String[]{"No audio","Microphone","Internal audio","Internal + microphone"},config.audio,n->config.audio=n));
        quick(options,"timer","Countdown",config.countdown==0?"Off":config.countdown+" sec",this::seconds);add(body,options,-2);gap(body,10);
        LinearLayout setup=card();setup.setPadding(dp(15),dp(7),dp(15),dp(7));row(setup,"Audio channels",config.channels==2?"Stereo L/R":"Mono",this::audioChannels);row(setup,"Recording preset",presetName(),this::preset);row(setup,"Auto-stop",config.limit==0?"Off":config.limit+" min",()->chooseInts("Auto-stop",new String[]{"Off","5 minutes","10 minutes","30 minutes","60 minutes"},new int[]{0,5,10,30,60},config.limit,n->config.limit=n));add(body,setup,-2);gap(body,15);
        LinearLayout storage=horizontal();StudioIcon drive=new StudioIcon(this,"storage",MUTED);storage.addView(drive,new LinearLayout.LayoutParams(dp(21),dp(21)));TextView free=text(storageText(),12,MUTED,false);free.setPadding(dp(8),0,0,0);storage.addView(free);add(body,storage,-2);
    }
    private String presetName(){if(config.resolution==0)return config.strict?"Native exact":config.fps==30&&config.mbps==16&&!config.qualityBoost?"Native smooth":"Native quality";if(config.resolution==720&&config.fps==30&&config.mbps==12)return "Balanced";if(config.resolution==480&&config.fps==30&&config.mbps==4)return "Compact";if(config.resolution==1080&&config.fps==60)return "Gameplay";if(config.resolution==1080&&config.fps==30)return "High quality";return "Custom";}
    private String storageText(){try{StatFs stats=new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());return String.format(Locale.US,"%.1f GB free  •  ~%.0f MB/min",stats.getAvailableBytes()/1e9,config.mbps*7.5);}catch(Exception e){return "Saved locally in Movies / Single S Capture";}}
    private void metric(LinearLayout l,String a,String b,Runnable on){LinearLayout c=vertical();c.setGravity(Gravity.CENTER);c.setBackground(ripple(PANEL,19,BORDER));c.setPadding(dp(5),dp(15),dp(5),dp(15));TextView n=text(a,18,INK,true);n.setGravity(Gravity.CENTER);c.addView(n);gap(c,7);c.addView(text(b,11,MUTED,false));c.setOnClickListener(v->on.run());LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),0,dp(3),0);l.addView(c,p);}
    private void quick(LinearLayout l,String icon,String title,String value,Runnable on){LinearLayout c=vertical();c.setBackground(ripple(PANEL,20,BORDER));c.setPadding(dp(14),dp(13),dp(12),dp(13));StudioIcon i=new StudioIcon(this,icon,ACCENT);c.addView(i,new LinearLayout.LayoutParams(dp(24),dp(24)));gap(c,12);c.addView(text(title,12,MUTED,false));gap(c,5);TextView v=text(value,15,INK,true);v.setMaxLines(1);v.setEllipsize(TextUtils.TruncateAt.END);c.addView(v);c.setOnClickListener(w->on.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),0,dp(3),0);l.addView(c,lp);}
    private void row(LinearLayout l,String a,String b,Runnable r){LinearLayout line=horizontal();line.setMinimumHeight(dp(54));line.setBackground(ripple(Color.TRANSPARENT,12,0));TextView label=text(a,15,INK,true);line.addView(label,new LinearLayout.LayoutParams(0,-2,1));TextView detail=text(b,13,MUTED,false);detail.setGravity(Gravity.END);detail.setMaxLines(1);detail.setEllipsize(TextUtils.TruncateAt.END);line.addView(detail,new LinearLayout.LayoutParams(-2,-2));StudioIcon arrow=new StudioIcon(this,"arrow",MUTED);LinearLayout.LayoutParams arrowParams=new LinearLayout.LayoutParams(dp(16),dp(16));arrowParams.leftMargin=dp(6);line.addView(arrow,arrowParams);line.setOnClickListener(v->r.run());add(l,line,-2);}
    private String audioName(int n){return new String[]{"Silent","Microphone","Internal audio","Internal + mic"}[Math.max(0,Math.min(3,n))];}
    interface Selected{void select(int i);}
    private void choice(String title,String[] options,int selected,Selected on){if(CaptureService.active){toast("Stop recording before changing settings.");return;}new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(options,selected,(d,n)->{on.select(n);config.save(this);d.dismiss();render();}).setNegativeButton("Cancel",null).show();}
    private int index(int[] items,int v){for(int i=0;i<items.length;i++)if(items[i]==v)return i;return -1;}
    private void chooseInts(String title,String[] labels,int[] values,int current,java.util.function.IntConsumer set){choice(title,labels,index(values,current),n->set.accept(values[n]));}
    private void seconds(){chooseInts("Countdown",new String[]{"Off","3 seconds","5 seconds","10 seconds"},new int[]{0,3,5,10},config.countdown,n->config.countdown=n);}
    private void audioChannels(){choice("Audio channels",new String[]{"Mono (1 channel)","Stereo L/R (2 channels)"},config.channels==2?1:0,n->config.channels=n+1);}
    private void preset(){choice("Quality preset",new String[]{"Native smooth • 30 fps / 16 Mbps (recommended)","Native quality • 30 fps / 32 Mbps","Native exact • no resolution downgrade / 32 Mbps","1080p high fidelity • 30 fps / 24 Mbps","1080p gameplay • 60 fps / 48 Mbps","Balanced • 720p / 30 fps / 12 Mbps","Compact • 480p / 30 fps / 4 Mbps"},-1,n->{int[] r={0,0,0,1080,1080,720,480},f={30,30,30,30,60,30,30},b={16,32,32,24,48,12,4};config.resolution=r[n];config.fps=f[n];config.mbps=b[n];config.strict=n==2;config.qualityBoost=n>=1&&n<=4;if(n==0)config.hevc=false;});}
    private void settings(){
        heading("Settings","");
        LinearLayout v=card();v.addView(text("Video",18,INK,true));gap(v,8);
        row(v,"Quality preset","Select",this::preset);
        row(v,"Resolution",config.resolution==0?"Native display":config.resolution+"p",()->chooseInts("Resolution",new String[]{"360p","480p","720p","1080p","1440p","2160p","Native display"},new int[]{360,480,720,1080,1440,2160,0},config.resolution,n->config.resolution=n));
        row(v,"Frame rate",config.fps+" FPS",()->chooseInts("Frame rate",new String[]{"24 fps","30 fps","48 fps","60 fps","90 fps","120 fps"},new int[]{24,30,48,60,90,120},config.fps,n->config.fps=n));
        row(v,"Bitrate",config.mbps+" Mbps",()->chooseInts("Bitrate",new String[]{"4 Mbps","8 Mbps","12 Mbps","16 Mbps","24 Mbps","32 Mbps","48 Mbps","64 Mbps","80 Mbps","100 Mbps"},new int[]{4,8,12,16,24,32,48,64,80,100},config.mbps,n->config.mbps=n));
        toggle(v,"Exact resolution (no downgrade)",config.strict,x->config.strict=x);
        toggle(v,"Quality-first bitrate",config.qualityBoost,x->config.qualityBoost=x);
        row(v,"Video encoder",config.hevc?"H.265 / HEVC":"H.264 / AVC",()->choice("Video encoder",new String[]{"H.264 • best compatibility","H.265 • efficient compression"},config.hevc?1:0,n->config.hevc=n==1));
        row(v,"Orientation",new String[]{"Current display","Portrait","Landscape"}[config.orientation],()->choice("Orientation",new String[]{"Current display","Portrait","Landscape"},config.orientation,n->config.orientation=n));
        gap(v,10);TextView note=text("Native smooth uses hardware encoding at 30 FPS / 16 Mbps. Exact resolution refuses downscaling; other profiles may reduce resolution or FPS when hardware cannot support them. Actual profile is shown while recording.",12,GREEN,false);note.setBackground(rounded(0xFF20352D,13,0));note.setPadding(dp(12),dp(12),dp(12),dp(12));v.addView(note);gap(v,8);v.addView(text(String.format(Locale.US,"Estimated %.0f MB/min at the selected bitrate.",config.mbps*7.5),12,MUTED,false));add(body,v,-2);gap(body,14);
        LinearLayout a=card();a.addView(text("Audio & controls",18,INK,true));
        row(a,"Audio source",audioName(config.audio),()->choice("Audio source",new String[]{"Silent","Microphone","Internal audio","Internal + microphone"},config.audio,n->config.audio=n));
        row(a,"Audio channels",config.channels==2?"Stereo L/R":"Mono",this::audioChannels);
        row(a,"Audio bitrate",config.audioKbps+" kb/s",()->chooseInts("AAC bitrate",new String[]{"128 kb/s","192 kb/s","256 kb/s","320 kb/s"},new int[]{128,192,256,320},config.audioKbps,n->config.audioKbps=n));
        a.addView(text("48 kHz AAC. Stereo preserves internal left/right audio; a mono-only microphone may be duplicated across both channels.",12,MUTED,false));
        row(a,"Countdown",config.countdown==0?"Off":config.countdown+" seconds",this::seconds);
        row(a,"Auto-stop",config.limit==0?"Off":config.limit+" min",()->chooseInts("Auto-stop",new String[]{"Off","5 minutes","10 minutes","30 minutes","60 minutes"},new int[]{0,5,10,30,60},config.limit,n->config.limit=n));
        toggle(a,"Stop when screen locks",config.stopOnLock,x->config.stopOnLock=x);
        toggle(a,"Floating controls",config.floating,x->{config.floating=x;if(x&&!Settings.canDrawOverlays(this))startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));});
        gap(a,6);a.addView(text("Floating controls may be visible in full-screen recordings. Add the Capture tile from your phone's Quick Settings editor.",12,MUTED,false));add(body,a,-2);gap(body,14);
        LinearLayout p=card();p.addView(text("Privacy & storage",18,INK,true));gap(p,12);p.addView(text("No ads, account, network access or watermark. MP4 files are saved in Movies/Single S Capture. Protected apps can block capture or audio.",14,MUTED,false));add(body,p,-2);
    }
    interface BoolSet{void set(boolean value);}
    private void toggle(LinearLayout l,String title,boolean value,BoolSet s){Switch w=new Switch(this);w.setText(title);w.setTextColor(INK);w.setTextSize(15);w.setChecked(value);w.setThumbTintList(ColorStateList.valueOf(INK));w.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{ACCENT,0xFF515361}));w.setPadding(0,dp(12),0,dp(12));w.setOnCheckedChangeListener((b,x)->{if(CaptureService.active){b.setOnCheckedChangeListener(null);b.setChecked(value);toast("Stop recording first.");return;}s.set(x);config.save(this);});add(l,w,-2);}
    private void refreshState(){
        if(timer!=null)timer.setText(CaptureService.format(CaptureService.elapsed));
        if(state!=null){state.setText(CaptureService.paused?"Paused":CaptureService.status);state.setTextColor(CaptureService.status.startsWith("Capture failed")?ACCENT:MUTED);}
        if(actualProfile!=null){actualProfile.setText(CaptureService.activeProfile.isEmpty()?(config.strict?"Exact selected resolution":"Highest compatible resolution")+" • "+(config.audio==Config.NONE?"Silent":config.channels==2?"Stereo":"Mono"):CaptureService.activeProfile);}
        if(orbit!=null)orbit.state(CaptureService.active,CaptureService.paused);
        if(record!=null)record.setText(CaptureService.active?"Stop & save":"Start recording");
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
        heading("Your recordings","");
        ArrayList<Clip> clips=clips();
        if(clips.isEmpty()){LinearLayout empty=card();empty.setGravity(Gravity.CENTER);empty.setPadding(dp(18),dp(42),dp(18),dp(42));StudioIcon emptyIcon=new StudioIcon(this,"library",MUTED);empty.addView(emptyIcon,new LinearLayout.LayoutParams(dp(53),dp(53)));gap(empty,20);empty.addView(text("No recordings yet",20,INK,true));gap(empty,10);empty.addView(text("Your saved captures will appear here.",14,MUTED,false));gap(empty,24);add(empty,button("Start recording",ACCENT,()->{page=0;render();begin();}),52);add(body,empty,-2);return;}
        LinearLayout list=vertical();TextView count=text(clips.size()+" recordings",14,MUTED,true);list.addView(count);gap(list,12);
        EditText search=new EditText(this);search.setSingleLine();search.setHint("Search recordings");search.setTextSize(14);search.setTextColor(INK);search.setHintTextColor(MUTED);search.setPadding(dp(15),0,dp(15),0);search.setBackground(rounded(PANEL,18,BORDER));add(body,search,52);gap(body,12);add(body,list,-2);
        LinearLayout items=vertical();add(list,items,-2);
        java.util.function.Consumer<String> fill=q->{items.removeAllViews();for(Clip c:clips){if(!c.name.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))continue;LinearLayout item=card();item.setPadding(dp(12),dp(12),dp(12),dp(12));LinearLayout line=horizontal();ImageView im=new ImageView(this);im.setBackground(rounded(0xFF292931,12,0));im.setScaleType(ImageView.ScaleType.CENTER_CROP);im.setImageResource(R.drawable.ic_brand);im.setClipToOutline(true);loadThumb(c,im);line.addView(im,new LinearLayout.LayoutParams(dp(72),dp(72)));
            LinearLayout info=vertical();info.setPadding(dp(12),0,dp(6),0);TextView name=text(c.name,14,INK,true);name.setMaxLines(2);info.addView(name);gap(info,6);info.addView(text(CaptureService.format(c.ms)+"  •  "+String.format(Locale.US,"%.1f MB",c.bytes/1_000_000.0),12,MUTED,false));line.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout more=vertical();more.setGravity(Gravity.CENTER);StudioIcon moreIcon=new StudioIcon(this,"more",MUTED);more.addView(moreIcon,new LinearLayout.LayoutParams(dp(22),dp(22)));line.addView(more,new LinearLayout.LayoutParams(dp(44),dp(52)));more.setContentDescription("Recording options");more.setOnClickListener(w->clipMenu(c));info.setOnClickListener(w->preview(c));im.setOnClickListener(w->preview(c));add(item,line,-2);add(items,item,-2);gap(items,10);}};
        fill.accept("");search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){fill.accept(s.toString());}public void afterTextChanged(android.text.Editable e){}});
    }
    private void loadThumb(Clip c,ImageView im){
        String key=c.uri.toString()+":"+c.bytes;Bitmap cached=thumbs.get(key);if(cached!=null){im.setImageBitmap(cached);return;}
        if(imageWorker.isShutdown())return;
        imageWorker.execute(()->{try{Bitmap bitmap=getContentResolver().loadThumbnail(c.uri,new Size(240,240),null);thumbs.put(key,bitmap);handler.post(()->{if(!isDestroyed()&&im.isAttachedToWindow())im.setImageBitmap(bitmap);});}catch(Exception ignored){}});
    }
    private void preview(Clip c){VideoView vv=new VideoView(this);MediaController ctrl=new MediaController(this);ctrl.setAnchorView(vv);vv.setMediaController(ctrl);AlertDialog d=new AlertDialog.Builder(this).setTitle(c.name).setView(vv).setPositiveButton("Close",null).setNeutralButton("Share",(x,y)->share(c)).setNegativeButton("Open in player",(x,y)->openInPlayer(c)).create();d.setOnDismissListener(x->vv.stopPlayback());vv.setOnPreparedListener(player->{if(d.isShowing())vv.start();});vv.setOnErrorListener((player,what,extra)->{toast("Preview decoder could not play this file. Try Open in player.");return true;});d.show();vv.setVideoURI(c.uri);}
    private void openInPlayer(Clip c){try{Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(c.uri,"video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Play recording"));}catch(Exception ex){toast("No compatible video player found.");}}
    private void share(Clip c){Intent i=new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM,c.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Share recording"));}
    private void clipMenu(Clip c){String[] options={"Play","Share","Rename","Trim a copy","Export frame","Extract audio (M4A)","Video details","Delete"};new AlertDialog.Builder(this).setTitle(c.name).setItems(options,(d,n)->{switch(n){case 0:preview(c);break;case 1:share(c);break;case 2:rename(c);break;case 3:trim(c);break;case 4:frame(c);break;case 5:runEdit("Extracting audio…",()->MediaTools.exportAudio(this,c.uri));break;case 6:details(c);break;case 7:delete(c);break;}}).show();}
    private void details(Clip c){
        android.media.MediaMetadataRetriever retriever=new android.media.MediaMetadataRetriever();
        android.media.MediaExtractor extractor=new android.media.MediaExtractor();
        String details=CaptureService.format(c.ms)+"  •  "+String.format(Locale.US,"%.1f MB",c.bytes/1_000_000.0);
        try{
            retriever.setDataSource(this,c.uri);
            String w=retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),h=retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),rot=retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            boolean sideways="90".equals(rot)||"270".equals(rot);
            details+="\nResolution: "+(sideways?h:w)+" × "+(sideways?w:h);
            String br=retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE);
            if(br!=null)details+=String.format(Locale.US,"\nAverage total bitrate: %.2f Mb/s",Long.parseLong(br)/1e6);
            extractor.setDataSource(this,c.uri,null);
            boolean hasAudio=false;
            for(int i=0;i<extractor.getTrackCount();i++){
                android.media.MediaFormat f=extractor.getTrackFormat(i);String mime=f.getString(android.media.MediaFormat.KEY_MIME);
                if(mime!=null&&mime.startsWith("audio/")){
                    hasAudio=true;int channels=f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT),sr=f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE);
                    details+="\nAudio: "+(channels==2?"Stereo (L/R)":channels==1?"Mono":channels+" channels")+" • "+sr+" Hz";
                }
            }
            if(!hasAudio)details+="\nAudio: None";
        }catch(Exception ignored){}finally{try{retriever.release();}catch(Exception ignored){}extractor.release();}
        new AlertDialog.Builder(this).setTitle(c.name).setMessage(details).setPositiveButton("Done",null).show();
    }
    private void rename(Clip c){EditText e=new EditText(this);e.setSingleLine();e.setText(c.name.replaceFirst("(?i)\\.mp4$",""));new AlertDialog.Builder(this).setTitle("Rename recording").setView(e).setPositiveButton("Save",(d,n)->{String name=e.getText().toString().trim().replaceAll("[/\\\\]","_");if(name.isEmpty())return;try{ContentValues cv=new ContentValues();cv.put(MediaStore.Video.Media.DISPLAY_NAME,name+".mp4");getContentResolver().update(c.uri,cv,null,null);render();}catch(Exception ex){toast(ex.getMessage());}}).setNegativeButton("Cancel",null).show();}
    private void delete(Clip c){new AlertDialog.Builder(this).setTitle("Delete recording?").setMessage(c.name+" will be permanently deleted.").setPositiveButton("Delete",(d,n)->{try{getContentResolver().delete(c.uri,null,null);render();}catch(Exception e){toast(e.getMessage());}}).setNegativeButton("Cancel",null).show();}
    private void trim(Clip c){LinearLayout box=vertical();box.setPadding(dp(20),dp(12),dp(20),dp(8));EditText start=new EditText(this),end=new EditText(this);start.setInputType(8194);end.setInputType(8194);start.setHint("Start (seconds)");end.setHint("End (seconds)");start.setText("0");end.setText(String.format(Locale.US,"%.2f",c.ms/1000.0));box.addView(start);box.addView(end);box.addView(text("Creates a new MP4 starting at the nearest earlier keyframe. Original stays unchanged.",12,MUTED,false));
        new AlertDialog.Builder(this).setTitle("Trim a copy").setView(box).setPositiveButton("Export",(d,n)->{try{double a=Double.parseDouble(start.getText().toString()),b=Double.parseDouble(end.getText().toString());if(!Double.isFinite(a)||!Double.isFinite(b)||a<0||b<=a||b>c.ms/1000.0+.05)throw new IllegalArgumentException("Choose a valid time range.");runEdit("Trimming…",()->MediaTools.trim(this,c.uri,(long)(a*1e6),(long)(b*1e6)));}catch(Exception e){toast(e.getMessage());}}).setNegativeButton("Cancel",null).show();}
    private void frame(Clip c){EditText t=new EditText(this);t.setInputType(8194);t.setHint("Time (seconds)");t.setText("0");new AlertDialog.Builder(this).setTitle("Export screenshot from video").setView(t).setPositiveButton("Save PNG",(d,n)->{try{double v=Double.parseDouble(t.getText().toString());if(!Double.isFinite(v)||v<0||v>c.ms/1000.0)throw new IllegalArgumentException("Choose a valid time.");runEdit("Exporting frame…",()->MediaTools.frame(this,c.uri,(long)(v*1e6)));}catch(Exception e){toast(e.getMessage());}}).setNegativeButton("Cancel",null).show();}
    interface EditTask{void execute() throws Exception;}
    private void runEdit(String title,EditTask task){ProgressDialog progress=new ProgressDialog(this);progress.setMessage(title);progress.setCancelable(false);progress.show();new Thread(()->{String msg="Export saved";try{task.execute();}catch(Exception e){msg="Export failed: "+e.getMessage();}String result=msg;runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){progress.dismiss();toast(result);render();}});},"capture-export").start();}
}
