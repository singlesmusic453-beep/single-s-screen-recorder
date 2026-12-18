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
    private CaptureTheme theme;private Pro pro;private ScrollView currentScroll;private int shownPage=-1;private int contrast;
    private int BG,PANEL,BORDER,INK,MUTED,ACCENT,SOFT,GREEN;
    private TextView markMoment;
    private boolean favoritesOnly;
    private int sortMode;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Config config;
    private LinearLayout root,body,nav;
    private TextView timer,state,record,pause,actualProfile;
    private StudioIcon.RecordOrbit orbit;
    private final java.util.concurrent.ExecutorService imageWorker=java.util.concurrent.Executors.newFixedThreadPool(2);
    private final LruCache<String,Bitmap> thumbs=new LruCache<>(40);
    private int page=0;
    private boolean launching,recoveryMode,initializing;
    private String launchError="";
    private Intent captureConsent;
    private AlertDialog countdownDialog;
    // Session state is process-local, so no externally reachable broadcast is needed.
    private final Runnable statusRefresh=new Runnable(){public void run(){refreshState();handler.postDelayed(this,500);}};
    @Override public void onCreate(Bundle b){
        // Keep the framework's manifest theme and Activity startup path identical to V4.
        // Theme selection and vendor-specific system UI work happen only after super.onCreate.
        super.onCreate(b);pro=new Pro(this);
        initializing=true;
        android.content.SharedPreferences startup=getSharedPreferences("startup_health",0);
        // A second Activity in the same process is not a crash. Recover only after
        // repeated interruptions in separate processes or a known layout failure.
        boolean pending=startup.getBoolean("pending",false);
        int pid=android.os.Process.myPid();
        int failures=pending?startup.getInt("attempts",1):0;
        boolean newProcess=pid!=startup.getInt("pid",-1);
        boolean interrupted=pending&&newProcess&&(failures>=2||startup.contains("last_error"));
        if(interrupted){launchError=startup.getString("last_error","Previous startup did not finish.");recoveryMode=true;}
        startup.edit().putBoolean("pending",true).putInt("attempts",newProcess?failures+1:Math.max(1,failures)).putInt("pid",pid).commit();
        applyPalette(recoveryMode?CaptureTheme.ALL[0]:CaptureTheme.selected(this));
        try{
            config=Config.read(this);
            page=b!=null?Math.max(0,Math.min(4,b.getInt("page",0))):getIntent().getBooleanExtra("library",false)?1:0;
            if(recoveryMode){showRecovery(launchError);}else render();
        }catch(RuntimeException ex){
            recover(ex);
        }
        initializing=false;
        // Wait until after the first layout. No InsetsController call before a view is attached.
        handler.postDelayed(()->{if(!isFinishing()&&!isDestroyed()){startup.edit().putBoolean("pending",false).remove("attempts").apply();applySystemBars();}},1200);
        if(!recoveryMode&&b==null&&getIntent().getBooleanExtra("quickRecord",false))handler.postDelayed(this::begin,350);
    }
    private void applyPalette(CaptureTheme value){
        theme=value;BG=value.bg;PANEL=value.panel;BORDER=value.border;INK=value.ink;MUTED=value.muted;ACCENT=value.accent;SOFT=value.soft;GREEN=value.positive;
        if(pro.on("accent"))ACCENT=pro.n("accent");
        for(int j=0;j<12;j++){float a=Color.luminance(ACCENT),b=Color.luminance(PANEL);if((Math.max(a,b)+.05f)/(Math.min(a,b)+.05f)>=4.5)break;ACCENT=CaptureTheme.blend(ACCENT,INK,.15f);}
        contrast=Color.luminance(ACCENT)>.18f?Color.BLACK:Color.WHITE;
        if(value.name.equals("Liquid Glass")){PANEL=0xe51a2438;SOFT=0xdd283855;}
    }
    private void applySystemBars(){
        try{
            getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
            View decor=getWindow().getDecorView();
            if(Build.VERSION.SDK_INT>=30&&decor.isAttachedToWindow()){
                WindowInsetsController controller=decor.getWindowInsetsController();
                if(controller!=null){int flags=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;controller.setSystemBarsAppearance(theme.light?flags:0,flags);}
            }else{int flags=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;decor.setSystemUiVisibility((decor.getSystemUiVisibility()&~flags)|(theme.light?flags:0));}
        }catch(RuntimeException vendorException){android.util.Log.w("SingleSCapture","System bar appearance unavailable",vendorException);}
    }
    private void recover(RuntimeException ex){
        launchError=ex.getClass().getSimpleName()+": "+String.valueOf(ex.getMessage());
        android.util.Log.e("SingleSCapture","Activity layout error",ex);
        getSharedPreferences("startup_health",0).edit().putString("last_error",launchError).apply();
        recoveryMode=true;applyPalette(CaptureTheme.ALL[0]);if(config==null)config=new Config();
        showRecovery(launchError);
    }
    private void showRecovery(String reason){
        // No custom drawables, theme widgets or full Studio initialization in recovery.
        timer=null;state=null;record=null;pause=null;actualProfile=null;orbit=null;markMoment=null;
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);layout.setGravity(Gravity.CENTER);layout.setPadding(dp(24),dp(40),dp(24),dp(24));layout.setBackgroundColor(0xff0c0d12);
        TextView title=new TextView(this);title.setText("Single S Capture");title.setTextSize(27);title.setTextColor(Color.WHITE);layout.addView(title);
        TextView message=new TextView(this);message.setText("Recovery mode\nYour recordings and recording settings are retained. Retry the normal interface with the default theme.");message.setTextColor(0xffcccccc);message.setTextSize(15);message.setPadding(0,dp(18),0,dp(18));layout.addView(message);
        Button retry=new Button(this);retry.setText("Retry normal interface");retry.setOnClickListener(v->{CaptureTheme.select(this,0);recoveryMode=false;applyPalette(CaptureTheme.ALL[0]);try{config=Config.read(this);page=0;render();if(recoveryMode)return;applySystemBars();getSharedPreferences("startup_health",0).edit().remove("last_error").putBoolean("pending",false).apply();}catch(RuntimeException ex){recover(ex);}});layout.addView(retry,new LinearLayout.LayoutParams(-1,-2));
        Button start=new Button(this);start.setText("Start / stop recording");start.setOnClickListener(v->{if(CaptureService.active)send(CaptureService.STOP);else begin();});layout.addView(start,new LinearLayout.LayoutParams(-1,-2));
        Button copy=new Button(this);copy.setText("Copy error report");copy.setOnClickListener(v->{android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);clipboard.setPrimaryClip(ClipData.newPlainText("Single S launch report","Capture 7.2 • Android "+Build.VERSION.SDK_INT+" • "+reason));Toast.makeText(this,"Error report copied",Toast.LENGTH_SHORT).show();});layout.addView(copy,new LinearLayout.LayoutParams(-1,-2));setContentView(layout);
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);if(recoveryMode)return;if(i.getBooleanExtra("library",false)){page=1;render();}else if(i.getBooleanExtra("quickRecord",false)){page=0;render();begin();}}
    @Override protected void onResume(){super.onResume();if(!recoveryMode&&config!=null&&!initializing){try{config=Config.read(this);if(page==1)render();else refreshState();}catch(RuntimeException ex){recover(ex);}}handler.removeCallbacks(statusRefresh);handler.post(statusRefresh);}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putInt("page",page);}
    private android.animation.ObjectAnimator recordPulse;
    @Override protected void onStop(){if(recordPulse!=null)recordPulse.pause();super.onStop();}
    @Override protected void onStart(){super.onStart();if(recordPulse!=null)recordPulse.resume();}
    @Override protected void onPause(){handler.removeCallbacks(statusRefresh);super.onPause();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);if(countdownDialog!=null)countdownDialog.dismiss();imageWorker.shutdownNow();super.onDestroy();}
    private Context dialogContext(){return new ContextThemeWrapper(this,theme.style);}
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable rounded(int color,int radius,int stroke){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    private RippleDrawable ripple(int color,int radius,int stroke){return new RippleDrawable(ColorStateList.valueOf(theme.light?0x18000000:0x24FFFFFF),rounded(color,radius,stroke),rounded(Color.WHITE,radius,0));}
    private GradientDrawable gradient(int[] colors,int radius,int stroke){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setIncludeFontPadding(false);return t;}
    private void gap(LinearLayout l,int h){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private void add(LinearLayout l,View v,int height){l.addView(v,new LinearLayout.LayoutParams(-1,height<0?height:dp(height)));}
    private TextView button(String label,int color,Runnable action){TextView t=text(label,15,color==ACCENT?contrast:INK,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(12),dp(12),dp(12),dp(12));t.setBackground(ripple(color,18,color==PANEL?BORDER:0));t.setOnClickListener(v->action.run());return t;}
    private LinearLayout card(){LinearLayout l=vertical();l.setBackground(rounded(PANEL,24,0));l.setPadding(dp(18),dp(18),dp(18),dp(18));return l;}
    private void render(){
        if(recoveryMode)return;
        try{renderContent();}catch(RuntimeException ex){recover(ex);}
    }
    private void renderContent(){
        root=vertical();root.setBackgroundColor(BG);
        final LinearLayout target=root;
        if(theme.name.equals("Liquid Glass"))target.setBackground(gradient(new int[]{0xff244364,0xff13192e,0xff292041},0,0));
        if(pro.on("wall")&&!imageWorker.isShutdown())imageWorker.execute(()->{try{Bitmap b=Pro.wallpaper(this,pro.n("wall"));if(b!=null)handler.post(()->{if(target!=root||isDestroyed())return;android.graphics.drawable.BitmapDrawable wallpaper=new android.graphics.drawable.BitmapDrawable(getResources(),b);wallpaper.setColorFilter(theme.light?0x99ffffff:0x88000000,android.graphics.PorterDuff.Mode.SRC_ATOP);target.setBackground(wallpaper);});}catch(Exception ignored){}});
        root.setOnApplyWindowInsetsListener((v,insets)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);}return insets;});
        if(Build.VERSION.SDK_INT<35)root.setOnApplyWindowInsetsListener(null);
        setContentView(root);
        root.requestApplyInsets();
        LinearLayout header=horizontal();header.setPadding(dp(20),dp(12),dp(20),dp(12));
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_brand);header.addView(logo,new LinearLayout.LayoutParams(dp(46),dp(46)));
        LinearLayout brand=vertical();brand.setPadding(dp(11),0,0,0);TextView brandName=text("Capture",23,INK,true);brand.addView(brandName);
        gap(brand,4);brand.addView(text("SINGLE S MUSIC",10,MUTED,true));header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout local=horizontal();local.setPadding(dp(12),dp(12),dp(12),dp(12));local.setMinimumHeight(dp(44));local.setBackground(rounded(SOFT,20,0));local.setOnClickListener(v->themes());local.setContentDescription("Change theme");
        StudioIcon shield=new StudioIcon(this,"palette",ACCENT);local.addView(shield,new LinearLayout.LayoutParams(dp(17),dp(17)));TextView device=text(theme.name,11,ACCENT,true);device.setPadding(dp(5),0,0,0);local.addView(device);header.addView(local);add(root,header,-2);
        int oldY=page==4&&shownPage==4&&currentScroll!=null?currentScroll.getScrollY():0;
        ScrollView scroll=new ScrollView(this);currentScroll=scroll;shownPage=page;if(oldY>0)scroll.post(()->scroll.scrollTo(0,oldY));scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        body=vertical();body.setPadding(dp(19),dp(7),dp(19),dp(24));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        timer=null;state=null;record=null;pause=null;actualProfile=null;orbit=null;markMoment=null;
        if(page==0)home();else if(page==1)library();else if(page==2)studio();else if(page==4)advanced();else settings();
        nav=horizontal();nav.setPadding(dp(12),dp(7),dp(12),dp(7));nav.setBackgroundColor(PANEL);
        String[] labels={"Capture","Library","Studio","Settings"},glyphs={"capture","library","studio","settings"};
        for(int j=0;j<labels.length;j++){final int p=j;LinearLayout item=vertical();item.setGravity(Gravity.CENTER);int col=j==page?ACCENT:MUTED;
            LinearLayout iconWrap=vertical();iconWrap.setGravity(Gravity.CENTER);if(j==page||page==4&&j==3)iconWrap.setBackground(rounded(CaptureTheme.blend(PANEL,ACCENT,.16f),18,0));
            StudioIcon icon=new StudioIcon(this,glyphs[j],col);iconWrap.addView(icon,new LinearLayout.LayoutParams(dp(24),dp(24)));item.addView(iconWrap,new LinearLayout.LayoutParams(dp(60),dp(34)));
            gap(item,4);TextView l=text(labels[j],12,col,true);item.addView(l);item.setOnClickListener(w->{if(page!=p){page=p;render();}});item.setContentDescription(labels[j]);nav.addView(item,new LinearLayout.LayoutParams(0,dp(62),1));}
        add(root,nav,-2);refreshState();root.post(this::applySystemBars);
    }
    private void heading(String title,String sub){TextView h=text(title,30,INK,true);body.addView(h);if(!sub.isEmpty()){gap(body,6);body.addView(text(sub,14,MUTED,false));}gap(body,18);}
    private void section(String title,String action,Runnable on){LinearLayout line=horizontal();line.addView(text(title,17,INK,true),new LinearLayout.LayoutParams(0,-2,1));if(action!=null){TextView a=text(action,13,ACCENT,true);a.setPadding(dp(8),dp(8),0,dp(8));a.setOnClickListener(v->on.run());line.addView(a);}add(body,line,-2);gap(body,10);}
    private void home(){
        heading("Screen recorder","");
        LinearLayout hero=card();hero.setGravity(Gravity.CENTER_HORIZONTAL);hero.setBackground(gradient(new int[]{CaptureTheme.blend(PANEL,ACCENT,.16f),PANEL,CaptureTheme.blend(PANEL,ACCENT,.035f)},30,BORDER));hero.setPadding(dp(18),dp(17),dp(18),dp(17));
        LinearLayout top=horizontal();TextView mode=text(config.strict?"Exact resolution":"Hardware capture",12,GREEN,true);mode.setPadding(dp(11),dp(7),dp(11),dp(7));mode.setBackground(rounded(CaptureTheme.blend(PANEL,GREEN,.13f),16,0));top.addView(mode);
        TextView mp4=text("MP4",12,MUTED,true);mp4.setGravity(Gravity.END);top.addView(mp4,new LinearLayout.LayoutParams(0,-2,1));add(hero,top,-2);
        gap(hero,8);orbit=new StudioIcon.RecordOrbit(this,ACCENT,SOFT,contrast);hero.addView(orbit,new LinearLayout.LayoutParams(dp(134),dp(134)));
        if(pro.on("pulse")){android.animation.ObjectAnimator pulse=android.animation.ObjectAnimator.ofFloat(orbit,"alpha",1f,.66f,1f);recordPulse=pulse;pulse.setDuration(1800);pulse.setRepeatCount(-1);orbit.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){public void onViewAttachedToWindow(View v){pulse.start();}public void onViewDetachedFromWindow(View v){pulse.cancel();if(recordPulse==pulse)recordPulse=null;}});if(orbit.isAttachedToWindow())pulse.start();}
        timer=text("00:00:00",38,INK,false);timer.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));timer.setLetterSpacing(.04f);hero.addView(timer);gap(hero,7);
        state=text("Ready to record",13,MUTED,false);state.setGravity(Gravity.CENTER);hero.addView(state);
        actualProfile=text("",12,GREEN,true);actualProfile.setGravity(Gravity.CENTER);gap(hero,5);hero.addView(actualProfile);
        gap(hero,16);record=button("Start recording",ACCENT,()->{if(CaptureService.active)send(CaptureService.STOP);else begin();});add(hero,record,54);
        gap(hero,8);pause=button("Pause",SOFT,()->send(CaptureService.PAUSE));add(hero,pause,46);
        markMoment=button("Mark moment",SOFT,()->send(CaptureService.MARK));add(hero,markMoment,44);add(body,hero,-2);gap(body,19);
        section("Video quality","Customize",()->{page=3;render();});
        LinearLayout specs=horizontal();String quality=config.resolution==0?"Native":config.resolution+"p";
        metric(specs,quality,"Resolution",()->chooseInts("Resolution",new String[]{"360p","480p","720p","1080p","1440p","2160p","Native display"},new int[]{360,480,720,1080,1440,2160,0},config.resolution,n->config.resolution=n));
        metric(specs,config.fps+" FPS","Frame rate",()->chooseInts("Frame rate",new String[]{"24 fps","30 fps","48 fps","60 fps","90 fps","120 fps"},new int[]{24,30,48,60,90,120},config.fps,n->config.fps=n));
        metric(specs,config.mbps+" Mb/s","Bitrate",()->chooseInts("Bitrate",new String[]{"4 Mbps","8 Mbps","12 Mbps","16 Mbps","24 Mbps","32 Mbps","48 Mbps","64 Mbps","80 Mbps","100 Mbps"},new int[]{4,8,12,16,24,32,48,64,80,100},config.mbps,n->config.mbps=n));add(body,specs,-2);gap(body,18);
        section("Quick controls","Profiles",this::profiles);
        LinearLayout options=horizontal();quick(options,"audio","Audio source",audioName(config.audio),()->choice("Audio source",new String[]{"No audio","Microphone","Internal audio","Internal + microphone"},config.audio,n->config.audio=n));
        quick(options,"timer","Countdown",config.countdown==0?"Off":config.countdown+" sec",this::seconds);add(body,options,-2);gap(body,10);
        LinearLayout setup=card();setup.setPadding(dp(15),dp(7),dp(15),dp(7));row(setup,"Audio channels",config.channels==2?"Stereo L/R":"Mono",this::audioChannels);row(setup,"Recording preset",presetName(),this::preset);row(setup,"Auto-stop",pro.on("seconds")?pro.n("seconds")+" sec":config.limit==0?"Off":config.limit+" min",()->chooseInts("Auto-stop",new String[]{"Off","5 minutes","10 minutes","30 minutes","60 minutes"},new int[]{0,5,10,30,60},config.limit,n->{config.limit=n;pro.put("seconds",0);}));add(body,setup,-2);gap(body,15);
        LinearLayout storage=horizontal();StudioIcon drive=new StudioIcon(this,"storage",MUTED);storage.addView(drive,new LinearLayout.LayoutParams(dp(21),dp(21)));TextView free=text(storageText(),12,MUTED,false);free.setPadding(dp(8),0,0,0);storage.addView(free);add(body,storage,-2);
    }
    private String presetName(){if(config.resolution==0)return config.strict?"Native exact":config.fps==30&&config.mbps==16&&!config.qualityBoost?"Native smooth":"Native quality";if(config.resolution==720&&config.fps==30&&config.mbps==12)return "Balanced";if(config.resolution==480&&config.fps==30&&config.mbps==4)return "Compact";if(config.resolution==1080&&config.fps==60)return "Gameplay";if(config.resolution==1080&&config.fps==30)return "High quality";return "Custom";}
    private String storageText(){try{StatFs stats=new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());double rate=(config.mbps*(pro.on("rescue")?2:1)+(config.audio==0?0:config.audioKbps/1000.0+(pro.on("wav")?.768*config.channels:0)+(pro.on("dual")?3.072:0)))*7.5;return String.format(Locale.US,"%.1f GB free  •  ~%.0f min remaining",stats.getAvailableBytes()/1e9,Math.max(0,stats.getAvailableBytes()/1e6-300)/rate);}catch(Exception e){return "Saved locally in Movies / Single S Capture";}}
    private void metric(LinearLayout l,String a,String b,Runnable on){LinearLayout c=vertical();c.setGravity(Gravity.CENTER);c.setBackground(ripple(PANEL,19,BORDER));c.setPadding(dp(5),dp(15),dp(5),dp(15));TextView n=text(a,18,INK,true);n.setGravity(Gravity.CENTER);c.addView(n);gap(c,7);c.addView(text(b,11,MUTED,false));c.setOnClickListener(v->on.run());LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),0,dp(3),0);l.addView(c,p);}
    private void quick(LinearLayout l,String icon,String title,String value,Runnable on){LinearLayout c=vertical();c.setBackground(ripple(PANEL,20,BORDER));c.setPadding(dp(14),dp(13),dp(12),dp(13));StudioIcon i=new StudioIcon(this,icon,ACCENT);c.addView(i,new LinearLayout.LayoutParams(dp(24),dp(24)));gap(c,12);c.addView(text(title,12,MUTED,false));gap(c,5);TextView v=text(value,15,INK,true);v.setMaxLines(1);v.setEllipsize(TextUtils.TruncateAt.END);c.addView(v);c.setOnClickListener(w->on.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),0,dp(3),0);l.addView(c,lp);}
    private void row(LinearLayout l,String a,String b,Runnable r){LinearLayout line=horizontal();line.setMinimumHeight(dp(54));line.setBackground(ripple(Color.TRANSPARENT,12,0));TextView label=text(a,15,INK,true);line.addView(label,new LinearLayout.LayoutParams(0,-2,1));TextView detail=text(b,13,MUTED,false);detail.setGravity(Gravity.END);detail.setMaxWidth(dp(150));detail.setMaxLines(1);detail.setEllipsize(TextUtils.TruncateAt.END);line.addView(detail,new LinearLayout.LayoutParams(-2,-2));StudioIcon arrow=new StudioIcon(this,"arrow",MUTED);LinearLayout.LayoutParams arrowParams=new LinearLayout.LayoutParams(dp(16),dp(16));arrowParams.leftMargin=dp(6);line.addView(arrow,arrowParams);line.setOnClickListener(v->r.run());add(l,line,-2);}
    private String audioName(int n){return new String[]{"Silent","Microphone","Internal audio","Internal + mic"}[Math.max(0,Math.min(3,n))];}
    interface Selected{void select(int i);}
    private void choice(String title,String[] options,int selected,Selected on){if(CaptureService.active){toast("Stop recording before changing settings.");return;}new AlertDialog.Builder(dialogContext()).setTitle(title).setSingleChoiceItems(options,selected,(d,n)->{on.select(n);config.save(this);d.dismiss();render();}).setNegativeButton("Cancel",null).show();}
    private int index(int[] items,int v){for(int i=0;i<items.length;i++)if(items[i]==v)return i;return -1;}
    private void chooseInts(String title,String[] labels,int[] values,int current,java.util.function.IntConsumer set){choice(title,labels,index(values,current),n->set.accept(values[n]));}
    private void seconds(){chooseInts("Countdown",new String[]{"Off","3 seconds","5 seconds","10 seconds"},new int[]{0,3,5,10},config.countdown,n->config.countdown=n);}
    private void audioChannels(){choice("Audio channels",new String[]{"Mono (1 channel)","Stereo L/R (2 channels)"},config.channels==2?1:0,n->config.channels=n+1);}
    private void preset(){choice("Quality preset",new String[]{"Native smooth • 30 fps / 16 Mbps (recommended)","Native quality • 30 fps / 32 Mbps","Native exact • no resolution downgrade / 32 Mbps","1080p high fidelity • 30 fps / 24 Mbps","1080p gameplay • 60 fps / 48 Mbps","Balanced • 720p / 30 fps / 12 Mbps","Compact • 480p / 30 fps / 4 Mbps"},-1,n->{int[] r={0,0,0,1080,1080,720,480},f={30,30,30,30,60,30,30},b={16,32,32,24,48,12,4};config.resolution=r[n];config.fps=f[n];config.mbps=b[n];config.strict=n==2;config.qualityBoost=n>=1&&n<=4;if(n==0)config.hevc=false;});}
    private void openTools(){if(CaptureService.active){toast("Finish recording to edit tools");return;}page=4;render();}
    @Override public void onBackPressed(){if(page==4){page=3;render();}else super.onBackPressed();}
    private void settings(){
        heading("Settings","");
        add(body,button("Recording tools",ACCENT,this::openTools),50);gap(body,12);
        LinearLayout appearance=card();appearance.addView(text("Appearance",18,INK,true));row(appearance,"App theme",theme.name,this::themes);row(appearance,"Saved profiles",String.valueOf(StudioStore.names(this).length),this::profiles);add(body,appearance,-2);gap(body,14);
        LinearLayout v=card();v.addView(text("Video",18,INK,true));gap(v,8);
        row(v,"Quality preset","Select",this::preset);
        row(v,"Resolution",config.resolution==0?"Native display":config.resolution+"p",()->chooseInts("Resolution",new String[]{"360p","480p","720p","1080p","1440p","2160p","Native display"},new int[]{360,480,720,1080,1440,2160,0},config.resolution,n->config.resolution=n));
        row(v,"Frame rate",config.fps+" FPS",()->chooseInts("Frame rate",new String[]{"24 fps","30 fps","48 fps","60 fps","90 fps","120 fps"},new int[]{24,30,48,60,90,120},config.fps,n->config.fps=n));
        row(v,"Bitrate",config.mbps+" Mbps",()->chooseInts("Bitrate",new String[]{"4 Mbps","8 Mbps","12 Mbps","16 Mbps","24 Mbps","32 Mbps","48 Mbps","64 Mbps","80 Mbps","100 Mbps"},new int[]{4,8,12,16,24,32,48,64,80,100},config.mbps,n->config.mbps=n));
        toggle(v,"Exact resolution (no downgrade)",config.strict,x->config.strict=x);
        toggle(v,"Quality-first bitrate",config.qualityBoost,x->config.qualityBoost=x);
        row(v,"Video encoder",config.hevc?"H.265 / HEVC":"H.264 / AVC",()->choice("Video encoder",new String[]{"H.264 • best compatibility","H.265 • efficient compression"},config.hevc?1:0,n->config.hevc=n==1));
        row(v,"Orientation",new String[]{"Current display","Portrait","Landscape"}[config.orientation],()->choice("Orientation",new String[]{"Current display","Portrait","Landscape"},config.orientation,n->config.orientation=n));
        gap(v,10);TextView note=text("Native smooth uses hardware encoding at 30 FPS / 16 Mbps. Exact resolution refuses downscaling; other profiles may reduce resolution or FPS when hardware cannot support them. Actual profile is shown while recording.",12,GREEN,false);note.setBackground(rounded(CaptureTheme.blend(PANEL,GREEN,.12f),13,0));note.setPadding(dp(12),dp(12),dp(12),dp(12));v.addView(note);gap(v,8);v.addView(text(String.format(Locale.US,"Estimated %.0f MB/min at the selected bitrate.",config.mbps*7.5),12,MUTED,false));add(body,v,-2);gap(body,14);
        LinearLayout a=card();a.addView(text("Audio & controls",18,INK,true));
        row(a,"Audio source",audioName(config.audio),()->choice("Audio source",new String[]{"Silent","Microphone","Internal audio","Internal + microphone"},config.audio,n->config.audio=n));
        row(a,"Audio channels",config.channels==2?"Stereo L/R":"Mono",this::audioChannels);
        row(a,"Audio bitrate",config.audioKbps+" kb/s",()->chooseInts("AAC bitrate",new String[]{"128 kb/s","192 kb/s","256 kb/s","320 kb/s"},new int[]{128,192,256,320},config.audioKbps,n->config.audioKbps=n));
        a.addView(text("48 kHz AAC. Stereo preserves internal left/right audio; a mono-only microphone may be duplicated across both channels.",12,MUTED,false));
        row(a,"Countdown",config.countdown==0?"Off":config.countdown+" seconds",this::seconds);
        row(a,"Auto-stop",pro.on("seconds")?pro.n("seconds")+" sec":config.limit==0?"Off":config.limit+" min",()->chooseInts("Auto-stop",new String[]{"Off","5 minutes","10 minutes","30 minutes","60 minutes"},new int[]{0,5,10,30,60},config.limit,n->{config.limit=n;pro.put("seconds",0);}));
        toggle(a,"Stop when screen locks",config.stopOnLock,x->config.stopOnLock=x);
        toggle(a,"Floating controls",config.floating,x->{config.floating=x;if(x)pro.put("ghost",0);if(x&&!Settings.canDrawOverlays(this))startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));});
        gap(a,6);a.addView(text("Floating controls may be visible in full-screen recordings. Add the Capture tile from your phone's Quick Settings editor.",12,MUTED,false));add(body,a,-2);gap(body,14);
        LinearLayout p=card();p.addView(text("Privacy & storage",18,INK,true));gap(p,12);p.addView(text("No ads, account, network access or watermark. MP4 files are saved in Movies/Single S Capture. Protected apps can block capture or audio.",14,MUTED,false));add(body,p,-2);
    }
    interface BoolSet{void set(boolean value);}
    private void toggle(LinearLayout l,String title,boolean value,BoolSet s){Switch w=new Switch(this);w.setText(title);w.setTextColor(INK);w.setTextSize(15);w.setChecked(value);w.setThumbTintList(ColorStateList.valueOf(INK));w.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{ACCENT,BORDER}));w.setPadding(0,dp(12),0,dp(12));w.setOnCheckedChangeListener((b,x)->{if(CaptureService.active){b.setOnCheckedChangeListener(null);b.setChecked(value);toast("Stop recording first.");return;}s.set(x);config.save(this);});add(l,w,-2);}
    private void refreshState(){
        if(timer!=null)timer.setText(CaptureService.format(CaptureService.elapsed));
        if(state!=null){state.setText(CaptureService.paused?"Paused":CaptureService.status);state.setTextColor(CaptureService.status.startsWith("Capture failed")?ACCENT:MUTED);}
        if(actualProfile!=null){actualProfile.setText(CaptureService.activeProfile.isEmpty()?(config.strict?"Exact selected resolution":"Highest compatible resolution")+" • "+(config.audio==Config.NONE?"Silent":config.channels==2?"Stereo":"Mono"):CaptureService.activeProfile);}
        if(actualProfile!=null&&CaptureService.active&&!CaptureService.levels.isEmpty())actualProfile.append("\n"+CaptureService.levels);
        if(orbit!=null)orbit.state(CaptureService.active,CaptureService.paused);
        if(record!=null)record.setText(CaptureService.active?"Stop & save":"Start recording");
        if(markMoment!=null){markMoment.setVisibility(CaptureService.active&&CaptureService.ready&&!CaptureService.paused?View.VISIBLE:View.GONE);markMoment.setText("Mark moment  ·  "+CaptureService.markerCount);}
        if(pause!=null){pause.setVisibility(CaptureService.active&&CaptureService.ready?View.VISIBLE:View.GONE);pause.setText(CaptureService.paused?"Resume recording":"Pause recording");}
    }
    private void send(String action){startService(new Intent(this,CaptureService.class).setAction(action));}
    private void begin(){
        if(CaptureService.active||launching)return;launching=true;
        config=Config.read(this);
        if(pro.on("dual")&&config.audio!=Config.BOTH){launching=false;toast("Select Internal + microphone or disable separate WAVs.");return;}
        if((pro.on("face")||pro.on("draw")||pro.on("zoom"))&&!Settings.canDrawOverlays(this)){launching=false;toast("Allow display over other apps for live tools");startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));return;}
        if(pro.on("logo")&&!new java.io.File(getFilesDir(),"logo.png").exists()){launching=false;toast("Choose a watermark logo first.");return;}
        ArrayList<String> permissions=new ArrayList<>();
        if(pro.on("face")&&checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.CAMERA);
        if(config.audio!=Config.NONE&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.RECORD_AUDIO);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        if(!permissions.isEmpty()){requestPermissions(permissions.toArray(new String[0]),50);return;}
        requestCapture();
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] results){super.onRequestPermissionsResult(code,p,results);if(code!=50)return;if(pro.on("face")&&checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){launching=false;toast("Allow camera or turn facecam off");return;}
        if(config.audio!=Config.NONE&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){launching=false;toast("Allow microphone/audio access or select Silent audio.");return;}requestCapture();}
    private void countdown(){
        if(config.countdown==0){launchService();return;}
        countdownDialog=new AlertDialog.Builder(dialogContext()).setTitle("Get ready").setMessage("Starting in "+config.countdown+"…").setNegativeButton("Cancel",(d,w)->{launching=false;captureConsent=null;}).setOnCancelListener(d->{launching=false;captureConsent=null;}).create();countdownDialog.show();
        final int[] left={config.countdown};
        handler.postDelayed(new Runnable(){public void run(){if(!launching||countdownDialog==null||!countdownDialog.isShowing())return;left[0]--;if(left[0]==0){countdownDialog.dismiss();countdownDialog=null;launchService();}else{countdownDialog.setMessage("Starting in "+left[0]+"…");handler.postDelayed(this,1000);}}},1000);
    }
    private void requestCapture(){try{startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(),51);}catch(Exception e){launching=false;toast(e.getMessage());}}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==83){if(result==RESULT_OK&&data!=null&&data.getData()!=null)editVideo(data.getData());return;}if(req==81||req==82){if(result==RESULT_OK&&data!=null&&data.getData()!=null){String k=req==81?"wall":"logo";runEdit("Preparing image…",()->{Pro.importImage(this,data.getData(),k);pro.put(k,req==81?12:75);});}return;}if(req!=51)return;
        if(result!=RESULT_OK||data==null){launching=false;toast("Screen recording canceled.");return;}
        captureConsent=data;countdown();}
    private void launchService(){launching=false;Intent data=captureConsent;captureConsent=null;if(data==null)return;
        Intent service=new Intent(this,CaptureService.class).setAction(CaptureService.START).putExtra("result",RESULT_OK).putExtra("consent",data);
        try{startForegroundService(service);handler.postDelayed(()->{if(!isFinishing()&&CaptureService.active)moveTaskToBack(true);},400);}catch(Exception e){toast("Unable to start recording: "+e.getMessage());}}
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
        LinearLayout filters=horizontal();TextView all=button("All",favoritesOnly?SOFT:ACCENT,()->{favoritesOnly=false;render();});filters.addView(all,new LinearLayout.LayoutParams(0,dp(43),1));
        TextView fav=button("Favorites",favoritesOnly?ACCENT:SOFT,()->{favoritesOnly=true;render();});LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(0,dp(43),1);fp.setMargins(dp(7),0,dp(7),0);filters.addView(fav,fp);
        TextView sort=button("Sort",SOFT,()->new AlertDialog.Builder(dialogContext()).setTitle("Sort recordings").setSingleChoiceItems(new String[]{"Newest","Name","Longest","Largest"},sortMode,(d,i)->{sortMode=i;d.dismiss();render();}).show());filters.addView(sort,new LinearLayout.LayoutParams(0,dp(43),1));add(body,filters,-2);gap(body,12);
        if(sortMode==1)clips.sort(Comparator.comparing(c->c.name,String.CASE_INSENSITIVE_ORDER));else if(sortMode==2)clips.sort((a,b)->Long.compare(b.ms,a.ms));else if(sortMode==3)clips.sort((a,b)->Long.compare(b.bytes,a.bytes));
        EditText search=new EditText(dialogContext());search.setSingleLine();search.setHint("Search recordings");search.setTextSize(14);search.setTextColor(INK);search.setHintTextColor(MUTED);search.setPadding(dp(15),0,dp(15),0);search.setBackground(rounded(PANEL,18,BORDER));add(body,search,52);gap(body,12);add(body,list,-2);
        LinearLayout items=vertical();add(list,items,-2);
        java.util.function.Consumer<String> fill=q->{items.removeAllViews();for(Clip c:clips){if(favoritesOnly&&!StudioStore.favorite(this,c.uri))continue;if(!c.name.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))&&!StudioStore.note(this,c.uri).toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))continue;LinearLayout item=card();item.setPadding(dp(12),dp(12),dp(12),dp(12));LinearLayout line=horizontal();ImageView im=new ImageView(this);im.setBackground(rounded(SOFT,12,0));im.setScaleType(ImageView.ScaleType.CENTER_CROP);im.setImageResource(R.drawable.ic_brand);im.setClipToOutline(true);loadThumb(c,im);line.addView(im,new LinearLayout.LayoutParams(dp(72),dp(72)));
            LinearLayout info=vertical();info.setPadding(dp(12),0,dp(6),0);TextView name=text((StudioStore.favorite(this,c.uri)?"♥  ":"")+c.name,14,INK,true);name.setMaxLines(2);info.addView(name);gap(info,6);info.addView(text(CaptureService.format(c.ms)+"  •  "+String.format(Locale.US,"%.1f MB",c.bytes/1_000_000.0),12,MUTED,false));int moments=StudioStore.markers(this,c.uri).size();if(moments>0){gap(info,5);info.addView(text(moments+" moments",11,ACCENT,true));}line.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView edit=button("Edit",SOFT,()->editVideo(c.uri));edit.setPadding(0,0,0,0);line.addView(edit,new LinearLayout.LayoutParams(dp(50),dp(44)));LinearLayout more=vertical();more.setGravity(Gravity.CENTER);StudioIcon moreIcon=new StudioIcon(this,"more",MUTED);more.addView(moreIcon,new LinearLayout.LayoutParams(dp(22),dp(22)));line.addView(more,new LinearLayout.LayoutParams(dp(44),dp(52)));more.setContentDescription("Recording options");more.setOnClickListener(w->clipMenu(c));info.setOnClickListener(w->preview(c));im.setOnClickListener(w->preview(c));add(item,line,-2);add(items,item,-2);gap(items,10);}if(items.getChildCount()==0){TextView empty=text("No matching recordings",14,MUTED,false);empty.setGravity(Gravity.CENTER);empty.setPadding(0,dp(24),0,dp(24));items.addView(empty);}};
        fill.accept("");search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){fill.accept(s.toString());}public void afterTextChanged(android.text.Editable e){}});
    }
    private void loadThumb(Clip c,ImageView im){
        String key=c.uri.toString()+":"+c.bytes;Bitmap cached=thumbs.get(key);if(cached!=null){im.setImageBitmap(cached);return;}
        if(imageWorker.isShutdown()||CaptureService.active)return;
        imageWorker.execute(()->{try{Bitmap bitmap=getContentResolver().loadThumbnail(c.uri,new Size(240,240),null);thumbs.put(key,bitmap);handler.post(()->{if(!isDestroyed()&&im.isAttachedToWindow())im.setImageBitmap(bitmap);});}catch(Exception ignored){}});
    }
    private void preview(Clip c){preview(c,0);}
    private void preview(Clip c,long fromMs){if(CaptureService.active){toast("Finish recording before playback.");return;}VideoView vv=new VideoView(this);MediaController ctrl=new MediaController(this);ctrl.setAnchorView(vv);vv.setMediaController(ctrl);AlertDialog d=new AlertDialog.Builder(dialogContext()).setTitle(c.name).setView(vv).setPositiveButton("Close",null).setNeutralButton("Share",(x,y)->share(c)).setNegativeButton("Open in player",(x,y)->openInPlayer(c)).create();d.setOnDismissListener(x->vv.stopPlayback());vv.setOnPreparedListener(player->{if(d.isShowing()){if(fromMs>0)vv.seekTo((int)Math.min(Integer.MAX_VALUE,fromMs));vv.start();}});vv.setOnErrorListener((player,what,extra)->{toast("Preview decoder could not play this file. Try Open in player.");return true;});d.show();vv.setVideoURI(c.uri);}
    private void openInPlayer(Clip c){try{Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(c.uri,"video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Play recording"));}catch(Exception ex){toast("No compatible video player found.");}}
    private void share(Clip c){Intent i=new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM,c.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Share recording"));}
    private void clipMenu(Clip c){
        boolean fav=StudioStore.favorite(this,c.uri);
        String[] options={"Visual editor","Play","Moment timeline",fav?"Remove favorite":"Add to favorites","Creator notes","Quality inspector","Storyboard (PNG)","Share","Rename","Trim a copy","Export frame","Extract audio (M4A)","Video details","Delete"};
        new AlertDialog.Builder(dialogContext()).setTitle(c.name).setItems(options,(d,n)->{switch(n-1){
            case -1:editVideo(c.uri);break;case 0:preview(c);break;case 1:moments(c);break;case 2:StudioStore.favorite(this,c.uri,!fav);render();break;
            case 3:notes(c);break;case 4:inspect(c);break;case 5:runEdit("Creating storyboard…",()->MediaTools.storyboard(this,c.uri,c.ms));break;
            case 6:share(c);break;case 7:rename(c);break;case 8:trim(c);break;case 9:frame(c);break;case 10:runEdit("Extracting audio…",()->MediaTools.exportAudio(this,c.uri));break;case 11:details(c);break;case 12:delete(c);break;}}).show();
    }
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
        new AlertDialog.Builder(dialogContext()).setTitle(c.name).setMessage(details).setPositiveButton("Done",null).show();
    }
    private void rename(Clip c){EditText e=new EditText(dialogContext());e.setSingleLine();e.setText(c.name.replaceFirst("(?i)\\.mp4$",""));new AlertDialog.Builder(dialogContext()).setTitle("Rename recording").setView(e).setPositiveButton("Save",(d,n)->{String name=e.getText().toString().trim().replaceAll("[/\\\\]","_");if(name.isEmpty())return;try{ContentValues cv=new ContentValues();cv.put(MediaStore.Video.Media.DISPLAY_NAME,name+".mp4");getContentResolver().update(c.uri,cv,null,null);render();}catch(Exception ex){toast(ex.getMessage());}}).setNegativeButton("Cancel",null).show();}
    private void delete(Clip c){new AlertDialog.Builder(dialogContext()).setTitle("Delete recording?").setMessage(c.name+" will be permanently deleted.").setPositiveButton("Delete",(d,n)->{try{getContentResolver().delete(c.uri,null,null);StudioStore.clear(this,c.uri);render();}catch(Exception e){toast(e.getMessage());}}).setNegativeButton("Cancel",null).show();}
    private void trim(Clip c){LinearLayout box=vertical();box.setPadding(dp(20),dp(12),dp(20),dp(8));EditText start=new EditText(dialogContext()),end=new EditText(dialogContext());start.setInputType(8194);end.setInputType(8194);start.setHint("Start (seconds)");end.setHint("End (seconds)");start.setText("0");end.setText(String.format(Locale.US,"%.2f",c.ms/1000.0));box.addView(start);box.addView(end);box.addView(text("Creates a new MP4 starting at the nearest earlier keyframe. Original stays unchanged.",12,MUTED,false));
        new AlertDialog.Builder(dialogContext()).setTitle("Trim a copy").setView(box).setPositiveButton("Export",(d,n)->{try{double a=Double.parseDouble(start.getText().toString()),b=Double.parseDouble(end.getText().toString());if(!Double.isFinite(a)||!Double.isFinite(b)||a<0||b<=a||b>c.ms/1000.0+.05)throw new IllegalArgumentException("Choose a valid time range.");runEdit("Trimming…",()->MediaTools.trim(this,c.uri,(long)(a*1e6),(long)(b*1e6)));}catch(Exception e){toast(e.getMessage());}}).setNegativeButton("Cancel",null).show();}
    private void frame(Clip c){EditText t=new EditText(dialogContext());t.setInputType(8194);t.setHint("Time (seconds)");t.setText("0");new AlertDialog.Builder(dialogContext()).setTitle("Export screenshot from video").setView(t).setPositiveButton("Save PNG",(d,n)->{try{double v=Double.parseDouble(t.getText().toString());if(!Double.isFinite(v)||v<0||v>c.ms/1000.0)throw new IllegalArgumentException("Choose a valid time.");runEdit("Exporting frame…",()->MediaTools.frame(this,c.uri,(long)(v*1e6)));}catch(Exception e){toast(e.getMessage());}}).setNegativeButton("Cancel",null).show();}
    private void pickPro(String title,String key,String[] names,int... values){
        choice(title,names,index(values,pro.n(key)),i->{
            int value=values[i];pro.put(key,value);
            if(value>0&&(key.equals("draw")||key.equals("zoom"))){config.floating=true;pro.put("ghost",0);}
            if(value>0&&(key.equals("draw")||key.equals("zoom")||key.equals("face"))&&!Settings.canDrawOverlays(this))startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));
            if(key.equals("seconds"))config.limit=0;
            applyPalette(CaptureTheme.selected(this));
        });
    }
    private void option(LinearLayout panel,String name,String key){toggle(panel,name,pro.on(key),x->{pro.put(key,x?1:0);if(key.equals("dual")&&x){config.audio=Config.BOTH;toast("Internal + microphone selected");}if(key.equals("ghost")&&x){config.floating=false;pro.put("draw",0);pro.put("zoom",0);toast("Ghost mode turns off zoom and drawing controls");handler.post(this::render);}});}
    private void imagePick(int code){if(CaptureService.active)return;startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),code);}
    private void region(){
        LinearLayout l=vertical();EditText[] e=new EditText[4];int[] def={10,10,90,30};String[] keys={"x","y","r","b"};
        for(int j=0;j<4;j++){e[j]=new EditText(dialogContext());e[j].setInputType(2);e[j].setText(String.valueOf(pro.n("mask")==4?pro.n(keys[j]):def[j]));l.addView(e[j]);}
        new AlertDialog.Builder(dialogContext()).setTitle("Left, top, right, bottom (%)").setView(l).setPositiveButton("Apply",(d,i)->{
            try{int[] n=new int[4];for(int j=0;j<4;j++){n[j]=Integer.parseInt(e[j].getText().toString());if(n[j]<0||n[j]>100)throw new Exception();}if(n[0]>=n[2]||n[1]>=n[3])throw new Exception();for(int j=0;j<4;j++)pro.put(keys[j],n[j]);pro.put("mask",4);render();}catch(Exception ex){toast("Enter a rectangle inside 0–100%.");}
        }).setNegativeButton("Cancel",null).show();
    }
    private void advanced(){
        heading("Recording tools","");
        LinearLayout a=card();a.addView(text("Audio studio",19,INK,true));
        option(a,"Save PCM WAV mix","wav");option(a,"Separate mic + internal WAV","dual");option(a,"Live L/R peaks","meter");option(a,"Soft limiter","limiter");option(a,"Mic noise suppression","noise");
        row(a,"MP4 audio offset",pro.n("sync")+" ms",()->numberOption("Audio offset in ms (−500 to 500)","sync",-500,500));
        a.addView(text("48 kHz PCM files save in Music / Single S Capture. Dual requires both sources. Negative offset trims the start, positive delays the mix. Mic processing varies by device.",13,MUTED,false));add(body,a,-2);gap(body,14);
        LinearLayout v=card();v.addView(text("Live controls",19,INK,true));
        row(v,"Replay window",pro.on("replay")?pro.n("replay")+" s":"Off",()->pickPro("Replay after stop","replay",new String[]{"Off","15 seconds","30 seconds","60 seconds"},0,15,30,60));
        option(v,"Shake to mark","shake");
        row(v,"Zoom focus",pro.on("zoom")?"2×":"Off",()->pickPro("2× zoom position","zoom",new String[]{"Off","Top left","Top","Top right","Left","Center","Right","Bottom left","Bottom","Bottom right"},0,1,2,3,4,5,6,7,8,9));
        row(v,"Facecam",pro.on("face")?pro.n("face")+" dp":"Off",()->pickPro("Front camera size","face",new String[]{"Off","Small","Medium","Large"},0,80,112,148));
        option(v,"Rounded square facecam","square");
        row(v,"Live drawing",pro.on("draw")?"Enabled":"Off",()->pickPro("Pen, circles and arrows","draw",new String[]{"Off","Enable floating pencil"},0,1));
        row(v,"Stop after",pro.on("seconds")?pro.n("seconds")+" s":"Use preset",()->numberOption("Duration in seconds (0 disables)","seconds",0,86400));
        v.addView(text("Use Replay in the recording notification. Clips save after stop, starting at an earlier keyframe. Drag facecam to move it. Drawing and facecam require full-screen sharing and overlay permission.",13,MUTED,false));add(body,v,-2);gap(body,14);
        LinearLayout g=card();g.addView(text("Performance & privacy",19,INK,true));
        option(g,"Thermal bitrate adjustment","thermal");option(g,"Ghost • hide floating controls","ghost");option(g,"Rescue checkpoints","rescue");
        row(g,"Blur area",new String[]{"Off","Top 20%","Bottom 20%","Center","Custom"}[pro.n("mask")],()->pickPro("Blur in recorded video","mask",new String[]{"Off","Top 20%","Bottom 20%","Center"},0,1,2,3));
        row(g,"Custom blur rectangle","Set area",this::region);
        g.addView(text("Blur stays in the selected area. Test before recording private content. Ghost uses notification controls. Rescue keeps additional MP4 segments until a successful save and can double video storage.",13,MUTED,false));
        row(g,"Recover segments",Backups.list(this).length+" found",()->{if(Backups.list(this).length==0)toast("No completed rescue segments");else runEdit("Restoring clips…",()->Backups.restore(this));});add(body,g,-2);gap(body,14);
        LinearLayout d=card();d.addView(text("Personalize",19,INK,true));
        row(d,"Accent color","Choose",()->pickPro("Accent","accent",new String[]{"Theme default","Coral","Mint","Cobalt","Violet","Gold","Rose"},0,0xffff7784,0xff62e6bd,0xff65adff,0xffb894ff,0xfff6c466,0xffff92cc));
        row(d,"Custom HEX","Enter",this::accentHex);
        row(d,"Wallpaper","Pick image",()->imagePick(81));
        row(d,"Wallpaper blur",pro.on("wall")?"On":"Off",()->pickPro("Wallpaper","wall",new String[]{"Off","Sharp","Soft","Heavy"},0,1,12,32));
        row(d,"Floating style","Choose",()->pickPro("Controls","bubble",new String[]{"Pill","Blue square","Minimal"},0,1,2));
        row(d,"Watermark logo","Pick image",()->imagePick(82));
        row(d,"Logo opacity",pro.n("logo")+"%",()->pickPro("Bottom right logo","logo",new String[]{"Off","25%","50%","75%","100%"},0,25,50,75,100));
        option(d,"Animate record control","pulse");add(body,d,-2);
    }
    private void accentHex(){
        EditText field=new EditText(dialogContext());field.setHint("#9D87FF");new AlertDialog.Builder(dialogContext()).setTitle("Accent color").setView(field).setPositiveButton("Apply",(d,i)->{try{String hex=field.getText().toString().trim();if(!hex.matches("#[a-fA-F0-9]{6}"))throw new Exception();pro.put("accent",Color.parseColor(hex));applyPalette(theme);render();}catch(Exception e){toast("Use #RRGGBB");}}).setNegativeButton("Cancel",null).show();
    }
    private void numberOption(String title,String key,int min,int max){
        EditText field=new EditText(dialogContext());field.setInputType(4098);field.setText(String.valueOf(pro.n(key)));
        new AlertDialog.Builder(dialogContext()).setTitle(title).setView(field).setPositiveButton("Save",(d,i)->{try{int n=Integer.parseInt(field.getText().toString());if(n<min||n>max)throw new Exception();pro.put(key,n);if(key.equals("seconds")){config.limit=0;config.save(this);}render();}catch(Exception e){toast("Use "+min+" to "+max);}}).setNegativeButton("Cancel",null).show();
    }
    private void editVideo(Uri uri){
        if(CaptureService.active){toast("Stop recording before editing.");return;}
        startActivity(new Intent(this,EditorActivity.class).setData(uri));
    }
    private void studio(){
        heading("Creator studio","");
        LinearLayout editor=card();editor.setBackground(gradient(new int[]{CaptureTheme.blend(PANEL,ACCENT,.18f),PANEL},24,BORDER));
        editor.addView(text("Visual editor",22,INK,true));gap(editor,8);editor.addView(text("Trim, split and style your video on a timeline.",14,MUTED,false));gap(editor,16);
        add(editor,button("Edit a recording",ACCENT,()->pickClip("Select a video",clip->editVideo(clip.uri))),48);
        gap(editor,8);add(editor,button("Import video",SOFT,()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*"),83)),46);
        add(body,editor,-2);gap(body,12);
        add(body,button("Recording tools",ACCENT,this::openTools),50);gap(body,12);
        LinearLayout feature=card();feature.setBackground(gradient(new int[]{CaptureTheme.blend(PANEL,ACCENT,.18f),PANEL},28,BORDER));
        LinearLayout top=horizontal();StudioIcon icon=new StudioIcon(this,"bookmark",ACCENT);top.addView(icon,new LinearLayout.LayoutParams(dp(28),dp(28)));TextView label=text("Moment timeline",22,INK,true);label.setPadding(dp(10),0,0,0);top.addView(label);feature.addView(top);gap(feature,12);
        feature.addView(text("Mark important moments from the recording notification or floating controls. Jump to them, name chapters, and export highlight clips later.",14,MUTED,false));gap(feature,17);
        add(feature,button("Open timeline",ACCENT,()->pickClip("Choose recording",this::moments)),48);add(body,feature,-2);gap(body,14);
        LinearLayout tools=horizontal();quick(tools,"video","Quality inspector","Analyze file",()->pickClip("Analyze recording",this::inspect));quick(tools,"library","Storyboard","6-frame PNG",()->pickClip("Create storyboard",c->runEdit("Creating storyboard…",()->MediaTools.storyboard(this,c.uri,c.ms))));add(body,tools,-2);gap(body,12);
        LinearLayout workflow=card();workflow.addView(text("Workflow",19,INK,true));row(workflow,"Profile vault",StudioStore.names(this).length+" saved",this::profiles);row(workflow,"Creator notes","Edit notes",()->pickClip("Choose recording",this::notes));row(workflow,"Extract audio","M4A",()->pickClip("Choose recording",c->runEdit("Extracting audio…",()->MediaTools.exportAudio(this,c.uri))));row(workflow,"Smart silence cut","Save copy",()->pickClip("Remove quiet sections",c->runEdit("Analyzing audio…",()->SilenceCut.export(this,c.uri,c.ms*1000))));row(workflow,"Lossless clip","Trim copy",()->pickClip("Choose recording",this::trim));add(body,workflow,-2);gap(body,14);
        LinearLayout design=card();design.addView(text("Make it yours",19,INK,true));row(design,"Theme collection",CaptureTheme.ALL.length+" themes",this::themes);add(body,design,-2);
    }
    private void pickClip(String title,java.util.function.Consumer<Clip> action){
        if(CaptureService.active){toast("Finish the recording first.");return;}
        ArrayList<Clip> all=clips();if(all.isEmpty()){toast("Record a video first.");return;}
        String[] labels=new String[all.size()];for(int i=0;i<all.size();i++)labels[i]=all.get(i).name+"\n"+CaptureService.format(all.get(i).ms);
        new AlertDialog.Builder(dialogContext()).setTitle(title).setItems(labels,(d,i)->action.accept(all.get(i))).setNegativeButton("Cancel",null).show();
    }
    private void themes(){
        if(launching)return;
        ScrollView scroll=new ScrollView(this);LinearLayout list=vertical();list.setPadding(dp(12),dp(8),dp(12),dp(8));scroll.addView(list);
        AlertDialog dialog=new AlertDialog.Builder(dialogContext()).setTitle("Theme collection").setView(scroll).setNegativeButton("Close",null).create();
        for(int start=0;start<CaptureTheme.ALL.length;start+=2){
            LinearLayout line=horizontal();
            for(int j=start;j<Math.min(start+2,CaptureTheme.ALL.length);j++){
                final int index=j;CaptureTheme t=CaptureTheme.ALL[j];boolean selected=j==CaptureTheme.index(this);
                LinearLayout tile=vertical();tile.setPadding(dp(12),dp(12),dp(12),dp(12));tile.setBackground(rounded(t.panel,20,selected?t.accent:t.border));
                LinearLayout sample=horizontal();sample.setPadding(dp(8),dp(8),dp(8),dp(8));sample.setBackground(gradient(new int[]{CaptureTheme.blend(t.bg,t.accent,.12f),t.bg},14,0));View dot=new View(this);dot.setBackground(rounded(t.accent,100,0));sample.addView(dot,new LinearLayout.LayoutParams(dp(26),dp(26)));LinearLayout bars=vertical();bars.setPadding(dp(8),0,0,0);View bar=new View(this);bar.setBackground(rounded(t.ink,4,0));bars.addView(bar,new LinearLayout.LayoutParams(dp(39),dp(5)));gap(bars,5);View bar2=new View(this);bar2.setBackground(rounded(t.muted,4,0));bars.addView(bar2,new LinearLayout.LayoutParams(dp(28),dp(4)));sample.addView(bars);add(tile,sample,52);gap(tile,10);
                tile.addView(text(t.name,15,t.ink,true));gap(tile,4);TextView desc=text(selected?"Selected":t.description,11,selected?t.accent:t.muted,false);desc.setMaxLines(2);tile.addView(desc);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(dp(4),dp(4),dp(4),dp(4));line.addView(tile,lp);tile.setContentDescription(t.name+(selected?", selected":""));tile.setOnClickListener(v->{dialog.dismiss();if(index!=CaptureTheme.index(this)){CaptureTheme.select(this,index);applyPalette(CaptureTheme.ALL[index]);try{render();applySystemBars();}catch(RuntimeException ex){recover(ex);}}});
            }
            add(list,line,-2);
        }
        dialog.show();
    }
    private void profiles(){
        if(CaptureService.active){toast("Stop recording before changing profiles.");return;}
        String[] names=StudioStore.names(this);
        String[] options=new String[names.length+1];options[0]="+ Save current settings as profile";System.arraycopy(names,0,options,1,names.length);
        new AlertDialog.Builder(dialogContext()).setTitle("Profile vault").setItems(options,(d,i)->{if(i==0){saveProfile();return;}String name=names[i-1];try{
            Config saved=StudioStore.loadProfile(this,name);String desc=(saved.resolution==0?"Native":saved.resolution+"p")+" • "+saved.fps+" FPS • "+saved.mbps+" Mbps\n"+audioName(saved.audio)+" • "+(saved.channels==2?"Stereo":"Mono");
            new AlertDialog.Builder(dialogContext()).setTitle(name).setMessage(desc).setPositiveButton("Apply",(x,y)->{if(CaptureService.active)return;config=saved;config.save(this);render();toast("Profile applied");}).setNeutralButton("Delete",(x,y)->new AlertDialog.Builder(dialogContext()).setTitle("Delete profile?").setMessage(name).setPositiveButton("Delete",(a,b)->{StudioStore.deleteProfile(this,name);render();}).setNegativeButton("Cancel",null).show()).setNegativeButton("Cancel",null).show();
        }catch(Exception ex){toast("Could not open profile.");}}).setNegativeButton("Close",null).show();
    }
    private void saveProfile(){
        EditText input=new EditText(dialogContext());input.setSingleLine();input.setHint("e.g. Music demo");
        new AlertDialog.Builder(dialogContext()).setTitle("Save current recording setup").setView(input).setPositiveButton("Save",(d,i)->{
            String name=input.getText().toString().trim();if(name.isEmpty()||name.length()>40){toast("Use a profile name of 1–40 characters.");return;}
            for(String existing:StudioStore.names(this))if(existing.equalsIgnoreCase(name)){new AlertDialog.Builder(dialogContext()).setTitle("Replace profile?").setMessage(existing).setPositiveButton("Replace",(x,y)->writeProfile(existing)).setNegativeButton("Cancel",null).show();return;}
            if(StudioStore.names(this).length>=30){toast("Delete a profile before creating another.");return;}writeProfile(name);
        }).setNegativeButton("Cancel",null).show();
    }
    private void writeProfile(String name){try{StudioStore.saveProfile(this,name,Config.read(this));toast("Profile saved");render();}catch(Exception e){toast("Unable to save profile.");}}
    private void notes(Clip clip){
        EditText e=new EditText(dialogContext());e.setGravity(Gravity.TOP|Gravity.START);e.setMinLines(4);e.setHint("Ideas, take notes, editing instructions…");e.setText(StudioStore.note(this,clip.uri));e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4000)});
        new AlertDialog.Builder(dialogContext()).setTitle("Creator notes").setView(e).setPositiveButton("Save",(d,i)->{StudioStore.note(this,clip.uri,e.getText().toString());render();}).setNegativeButton("Cancel",null).show();
    }
    private void moments(Clip clip){
        if(CaptureService.active){toast("Finish recording first.");return;}
        List<StudioStore.Marker> markers=StudioStore.markers(this,clip.uri);
        String[] labels=new String[markers.size()+1];labels[0]="+ Add a moment manually";
        for(int i=0;i<markers.size();i++){StudioStore.Marker m=markers.get(i);labels[i+1]=CaptureService.format(m.ms)+"  •  "+m.name;}
        new AlertDialog.Builder(dialogContext()).setTitle("Moment timeline · "+markers.size()).setItems(labels,(d,i)->{if(i==0)addMoment(clip,markers);else momentActions(clip,markers,i-1);}).setNeutralButton("Share chapters",(d,i)->{
            if(markers.isEmpty()){toast("Add a moment first.");return;}
            StringBuilder out=new StringBuilder(clip.name).append('\n');
            for(StudioStore.Marker m:markers)out.append(CaptureService.format(m.ms)).append("  ").append(m.name).append('\n');
            Intent intent=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,out.toString());startActivity(Intent.createChooser(intent,"Share chapters"));
        }).setNegativeButton("Close",null).show();
    }
    private void addMoment(Clip clip,List<StudioStore.Marker> markers){
        if(markers.size()>=250){toast("Moment limit reached.");return;}
        LinearLayout box=vertical();box.setPadding(dp(18),0,dp(18),dp(8));EditText time=new EditText(dialogContext()),name=new EditText(dialogContext());time.setInputType(8194);time.setHint("Time in seconds");name.setSingleLine();name.setHint("Moment name");box.addView(time);box.addView(name);
        new AlertDialog.Builder(dialogContext()).setTitle("Add moment").setView(box).setPositiveButton("Add",(d,i)->{try{double sec=Double.parseDouble(time.getText().toString());if(!Double.isFinite(sec)||sec<0||sec*1000>=clip.ms)throw new IllegalArgumentException();String n=name.getText().toString().trim();markers.add(new StudioStore.Marker((long)(sec*1000),n.isEmpty()?"Moment "+(markers.size()+1):n.substring(0,Math.min(n.length(),80))));StudioStore.saveMarkers(this,clip.uri,markers);render();moments(clip);}catch(Exception e){toast("Enter a valid time inside the recording.");}}).setNegativeButton("Cancel",null).show();
    }
    private void momentActions(Clip clip,List<StudioStore.Marker> markers,int position){
        StudioStore.Marker m=markers.get(position);
        new AlertDialog.Builder(dialogContext()).setTitle(CaptureService.format(m.ms)+" · "+m.name).setItems(new String[]{"Play from moment","Export highlight (5s before / 10s after)","Export frame","Rename moment","Delete moment"},(d,i)->{
            if(i==0)preview(clip,m.ms);
            else if(i==1){long from=Math.max(0,m.ms-5000),to=Math.min(clip.ms,m.ms+10000);if(to<=from){toast("No video at this moment.");return;}runEdit("Exporting highlight…",()->MediaTools.trim(this,clip.uri,from*1000,to*1000));}
            else if(i==2)runEdit("Exporting moment…",()->MediaTools.frame(this,clip.uri,m.ms*1000));
            else if(i==3){EditText name=new EditText(dialogContext());name.setSingleLine();name.setText(m.name);name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});new AlertDialog.Builder(dialogContext()).setTitle("Rename moment").setView(name).setPositiveButton("Save",(x,y)->{String n=name.getText().toString().trim();if(!n.isEmpty()){markers.set(position,new StudioStore.Marker(m.ms,n));StudioStore.saveMarkers(this,clip.uri,markers);moments(clip);}}).setNegativeButton("Cancel",null).show();}
            else new AlertDialog.Builder(dialogContext()).setTitle("Delete moment?").setPositiveButton("Delete",(x,y)->{markers.remove(position);StudioStore.saveMarkers(this,clip.uri,markers);render();moments(clip);}).setNegativeButton("Cancel",null).show();
        }).setNegativeButton("Back",(d,i)->moments(clip)).show();
    }
    private void inspect(Clip clip){
        if(CaptureService.active){toast("Finish recording before analyzing.");return;}
        ProgressDialog progress=new ProgressDialog(this);progress.setMessage("Reading actual video and audio sample timing…");progress.setCancelable(false);progress.show();
        new Thread(()->{String report;try{report=ClipInspector.inspect(this,clip.uri);}catch(Exception ex){report="Could not inspect recording: "+ex.getMessage();}String result=report;
            runOnUiThread(()->{if(isDestroyed()||isFinishing())return;progress.dismiss();new AlertDialog.Builder(dialogContext()).setTitle("Quality inspector").setMessage(result).setPositiveButton("Done",null).setNeutralButton("Copy report",(d,i)->{android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);cm.setPrimaryClip(ClipData.newPlainText("Capture report",result));toast("Report copied");}).show();});
        },"capture-inspector").start();
    }
    interface EditTask{void execute() throws Exception;}
    private void runEdit(String title,EditTask task){if(CaptureService.active){toast("Finish recording before exporting.");return;}ProgressDialog progress=new ProgressDialog(this);progress.setMessage(title);progress.setCancelable(false);progress.show();new Thread(()->{String msg="Export saved";try{task.execute();}catch(Exception e){msg="Export failed: "+e.getMessage();}String result=msg;runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){progress.dismiss();toast(result);render();}});},"capture-export").start();}
}
