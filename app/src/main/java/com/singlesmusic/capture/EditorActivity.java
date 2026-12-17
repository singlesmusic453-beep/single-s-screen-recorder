package com.singlesmusic.capture;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.effect.RgbFilter;
import androidx.media3.effect.ScaleAndRotateTransformation;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.media3.transformer.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class EditorActivity extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static final int BG=0xff0c0e13,INK=0xfff5f7ff,DIM=0xffa2a9b9,PANEL=0xff1b1e27;
    private int accent;
    private Uri input;
    private EditPlan plan;
    private ExoPlayer player;
    private PlayerView preview;
    private Timeline timeline;
    private TextView time,play,undo,redo,mute,filter,mirror,selection,export;
    private LinearLayout root;
    private final Bitmap[] frames=new Bitmap[36];
    private long head;
    private boolean playing,busy,dirty,closed;
    private Transformer transformer;
    private File temp;
    private AlertDialog progress;
    private int dp(float size){return Math.round(size*getResources().getDisplayMetrics().density);}
    private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    private GradientDrawable pill(int color){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(14));return g;}
    private TextView label(String title,int size,int color){
        TextView v=new TextView(this);v.setText(title);v.setTextColor(color);v.setTextSize(size);
        v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER);v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;
    }
    private TextView control(LinearLayout parent,String name,int width,Runnable action){
        TextView t=label(name,14,INK);t.setBackground(pill(PANEL));t.setOnClickListener(v->{if(!busy&&plan!=null)action.run();});
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(dp(width),dp(44));params.setMargins(dp(3),0,dp(3),0);parent.addView(t,params);return t;
    }
    private void message(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private void bar(View v,int h){root.addView(v,new LinearLayout.LayoutParams(-1,dp(h)));}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);input=getIntent().getData();if(input==null){finish();return;}
        accent=CaptureTheme.selected(this).accent;if(Color.luminance(accent)<.25f)accent=0xff80d8ff;
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,w)->{Insets i=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(i.left,i.top,i.right,i.bottom);return w;});
        setContentView(root);getWindow().setNavigationBarColor(BG);getWindow().setStatusBarColor(BG);
        LinearLayout header=row();header.setPadding(dp(8),0,dp(8),0);
        TextView close=control(header,"×",44,this::onBackPressed);close.setTextSize(25);close.setContentDescription("Close editor");close.setBackground(null);
        TextView title=label("Visual editor",18,INK);title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        export=control(header,"Export",86,this::startExport);export.setBackground(pill(accent));export.setTextColor(BG);export.setEnabled(false);bar(header,60);
        preview=new PlayerView(this);preview.setUseController(false);preview.setBackgroundColor(Color.BLACK);
        root.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout transport=row();transport.setPadding(dp(8),0,dp(8),0);
        play=control(transport,"▶",46,this::togglePlay);play.setContentDescription("Play preview");
        time=label("Loading video…",12,INK);time.setTypeface(Typeface.MONOSPACE);transport.addView(time,new LinearLayout.LayoutParams(0,-2,1));
        undo=control(transport,"↶",42,()->{plan.back();refresh(true);});redo=control(transport,"↷",42,()->{plan.forward();refresh(true);});
        undo.setTextSize(23);redo.setTextSize(23);undo.setContentDescription("Undo");redo.setContentDescription("Redo");bar(transport,56);
        LinearLayout detail=row();detail.setPadding(dp(14),0,dp(8),0);selection=label("Drag clip edges to trim",12,DIM);selection.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);detail.addView(selection,new LinearLayout.LayoutParams(0,-2,1));
        control(detail,"−",42,()->timeline.zoom(.5f)).setContentDescription("Zoom out");control(detail,"+",42,()->timeline.zoom(2)).setContentDescription("Zoom in");bar(detail,46);
        timeline=new Timeline();bar(timeline,118);
        HorizontalScrollView strip=new HorizontalScrollView(this);strip.setHorizontalScrollBarEnabled(false);
        LinearLayout tools=row();tools.setPadding(dp(8),dp(7),dp(8),dp(7));strip.addView(tools);
        control(tools,"Split",64,()->{if(plan.split(head))refresh(false);else message("Place the playhead at least 0.2 s from each edge");});
        control(tools,"Delete",70,()->{if(plan.remove())refresh(false);else message("Split first to remove a section");});
        mute=control(tools,"Mute",68,()->{plan.save();plan.state.muted=!plan.state.muted;refresh(false);});
        filter=control(tools,"Filter",84,this::filters);
        control(tools,"Rotate",72,()->{plan.save();plan.state.rotation=(plan.state.rotation+90)%360;refresh(true);});
        mirror=control(tools,"Mirror",74,()->{plan.save();plan.state.mirror=!plan.state.mirror;refresh(true);});
        control(tools,"Frame PNG",104,this::frame);
        control(tools,"Reset",68,()->{plan.save();plan.state=new EditPlan(plan.duration).state;head=0;timeline.scale=1;refresh(true);});
        bar(strip,60);
        worker.execute(this::load);
    }
    private void load(){
        MediaMetadataRetriever m=new MediaMetadataRetriever();
        try{
            m.setDataSource(this,input);long duration=Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            if(duration<=0||m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)==null)throw new IOException();
            ui.post(()->{if(closed)return;plan=new EditPlan(duration);prepare();update();ui.post(tick);});
            for(int j=0;j<frames.length&&!Thread.currentThread().isInterrupted();j++){
                final int i=j;
                try{Bitmap b=m.getScaledFrameAtTime((long)((i+.5)*duration*1000/frames.length),MediaMetadataRetriever.OPTION_CLOSEST,144,144);
                    if(b!=null)ui.post(()->{if(!closed){frames[i]=b;timeline.invalidate();}});
                }catch(RuntimeException ignored){}
            }
        }catch(Exception e){ui.post(()->{if(!closed){message("Unable to open this video");finish();}});}
        finally{try{m.release();}catch(Exception ignored){}}
    }
    private List<Effect> effects(){
        List<Effect> list=new ArrayList<>();
        if(plan.state.filter==1)list.add(RgbFilter.createGrayscaleFilter());
        if(plan.state.filter==2)list.add(RgbFilter.createInvertedFilter());
        if(plan.state.rotation!=0||plan.state.mirror)list.add(new ScaleAndRotateTransformation.Builder().setScale(plan.state.mirror?-1f:1f,1f).setRotationDegrees(-plan.state.rotation).build());
        return list;
    }
    private void prepare(){
        releasePlayer();player=new ExoPlayer.Builder(this).build();preview.setPlayer(player);
        player.setVideoEffects(effects());player.setMediaItem(MediaItem.fromUri(input),head);player.setVolume(plan.state.muted?0:1);
        player.addListener(new Player.Listener(){
            @Override public void onPlayerError(PlaybackException e){stopPreview();message("Cannot preview this format. Try Reset.");}
            @Override public void onPlaybackStateChanged(int state){if(state==Player.STATE_READY)export.setEnabled(true);if(state==Player.STATE_ENDED&&playing)stopPreview();}
        });player.prepare();
    }
    private void releasePlayer(){if(player!=null){preview.setPlayer(null);player.release();player=null;}}
    private void stopPreview(){playing=false;if(player!=null)player.pause();play.setText("▶");play.setContentDescription("Play preview");}
    private void togglePlay(){
        if(player==null)return;if(playing){stopPreview();return;}
        if(head>=plan.state.parts.get(plan.state.parts.size()-1).end-1){plan.state.selected=0;head=plan.part().start;}
        if(head>=plan.part().end&&plan.state.selected+1<plan.state.parts.size()){plan.state.selected++;head=plan.part().start;}
        player.seekTo(head);playing=true;player.play();play.setText("Ⅱ");play.setContentDescription("Pause preview");
    }
    private final Runnable tick=new Runnable(){public void run(){
        if(closed)return;
        if(playing&&player!=null&&player.getPlaybackState()==Player.STATE_READY){
            head=player.getCurrentPosition();
            if(head>=plan.part().end){
                if(plan.state.selected+1<plan.state.parts.size()){plan.state.selected++;head=plan.part().start;player.seekTo(head);}
                else{head=plan.part().end;stopPreview();}
            }
            timeline.follow();update();
        }
        ui.postDelayed(this,45);
    }};
    private void refresh(boolean fx){
        stopPreview();dirty=!plan.undo.isEmpty();head=Math.max(plan.part().start,Math.min(head,plan.part().end-1));
        if(fx)prepare();else if(player!=null){player.setVolume(plan.state.muted?0:1);player.seekTo(head);}
        timeline.follow();update();
    }
    static String clock(long t){return String.format(Locale.US,"%02d:%02d.%d",t/60000,t/1000%60,t/100%10);}
    private void update(){
        long pos=plan.before(plan.state.selected)+head-plan.part().start;
        time.setText(clock(pos)+" / "+clock(plan.length()));
        selection.setText("Clip "+(plan.state.selected+1)+" of "+plan.state.parts.size()+"   ·   "+clock(plan.part().length())+"   ·   "+(int)timeline.scale+"×");
        mute.setText(plan.state.muted?"Unmute":"Mute");mute.setTextColor(plan.state.muted?accent:INK);
        mirror.setTextColor(plan.state.mirror?accent:INK);filter.setText(new String[]{"Filter","B&W","Invert"}[plan.state.filter]);filter.setTextColor(plan.state.filter==0?INK:accent);
        undo.setEnabled(!plan.undo.isEmpty());redo.setEnabled(!plan.redo.isEmpty());undo.setAlpha(undo.isEnabled()?1f:.32f);redo.setAlpha(redo.isEnabled()?1f:.32f);timeline.invalidate();
    }
    private void filters(){new AlertDialog.Builder(this).setTitle("Video filter").setSingleChoiceItems(new String[]{"Original","Black & white","Invert colors"},plan.state.filter,(d,i)->{d.dismiss();plan.save();plan.state.filter=i;refresh(true);}).show();}
    private void frame(){
        stopPreview();long t=head;
        worker.execute(()->{try{MediaTools.frame(this,input,t*1000);ui.post(()->message("Source frame saved to Pictures"));}catch(Exception ex){ui.post(()->message("Frame export failed"));}});
    }
    private final class Timeline extends View {
        final Paint brush=new Paint(3);float scale=1;double start;int edge;boolean saved;
        Timeline(){super(EditorActivity.this);setContentDescription("Source timeline. Drag the highlighted ends to trim. Drag the ruler to seek.");}
        double span(){return plan.duration/(double)scale;}
        float x(double t){return dp(18)+(float)((t-start)/span()*(getWidth()-dp(36)));}
        long at(float x){return Math.max(0,Math.min(plan.duration,Math.round(start+(x-dp(18))*span()/Math.max(1,getWidth()-dp(36)))));}
        void zoom(float by){scale=Math.min(128,Math.max(1,scale*by));center();update();}
        void center(){start=Math.max(0,Math.min(plan.duration-span(),head-span()/2));}
        void follow(){if(head<start||head>start+span())center();}
        protected void onDraw(Canvas c){
            if(plan==null||getWidth()<=dp(36))return;
            float y=dp(32),bottom=dp(96);brush.setStyle(Paint.Style.FILL);brush.setTextSize(dp(10));brush.setColor(DIM);
            for(int i=0;i<=20;i++){
                float a=x(start+span()*i/20);c.drawRect(a,dp(i%5==0?21:25),a+dp(1),dp(29),brush);
                if(i%5==0){brush.setTextAlign(i==0?Paint.Align.LEFT:i==20?Paint.Align.RIGHT:Paint.Align.CENTER);c.drawText(clock((long)(start+span()*i/20)),a,dp(16),brush);}
            }
            c.save();c.clipRect(dp(18),y,getWidth()-dp(18),bottom);
            brush.setColor(PANEL);c.drawRect(0,y,getWidth(),bottom,brush);
            int tiles=Math.max(6,getWidth()/dp(45));
            for(int j=0;j<tiles;j++){
                int i=Math.min(frames.length-1,(int)((start+span()*(j+.5)/tiles)*frames.length/plan.duration));
                Bitmap b=frames[i];if(b==null)continue;
                float l=x(start+span()*j/tiles),r=x(start+span()*(j+1)/tiles);
                float k=Math.max((r-l)/b.getWidth(),(bottom-y)/b.getHeight());
                int w=Math.max(1,(int)((r-l)/k)),h=Math.max(1,(int)((bottom-y)/k)),cx=b.getWidth()/2,cy=b.getHeight()/2;
                c.drawBitmap(b,new Rect(Math.max(0,cx-w/2),Math.max(0,cy-h/2),Math.min(b.getWidth(),cx+(w+1)/2),Math.min(b.getHeight(),cy+(h+1)/2)),new RectF(l,y,r+1,bottom),brush);
            }
            long previous=0;
            for(EditPlan.Part p:plan.state.parts){brush.setColor(0xc5090b12);c.drawRect(x(previous),y,x(p.start),bottom,brush);brush.setColor(BG);c.drawRect(x(p.start)-dp(1),y,x(p.start)+dp(1),bottom,brush);previous=p.end;}
            brush.setColor(0xc5090b12);c.drawRect(x(previous),y,getWidth(),bottom,brush);c.restore();
            float l=x(plan.part().start),r=x(plan.part().end);
            brush.setColor(accent);brush.setStyle(Paint.Style.STROKE);brush.setStrokeWidth(dp(2));
            c.drawRoundRect(l,y,r,bottom,dp(5),dp(5),brush);brush.setStyle(Paint.Style.FILL);
            for(float h:new float[]{l-dp(6),r+dp(6)}){brush.setColor(accent);c.drawRoundRect(h-dp(7),y-2,h+dp(7),bottom+2,dp(5),dp(5),brush);brush.setColor(BG);c.drawRect(h-dp(1),y+dp(22),h+dp(1),bottom-dp(22),brush);}
            float cursor=x(head);brush.setColor(Color.WHITE);c.drawRect(cursor-dp(1),dp(23),cursor+dp(1),dp(106),brush);c.drawCircle(cursor,dp(26),dp(4),brush);
        }
        public boolean onTouchEvent(MotionEvent event){
            if(plan==null||busy||player==null)return false;
            float a=event.getX();int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                stopPreview();saved=false;float dl=Math.abs(a-x(plan.part().start)+dp(6)),dr=Math.abs(a-x(plan.part().end)-dp(6));
                edge=event.getY()>=dp(32)&&Math.min(dl,dr)<dp(15)?(dl<dr?-1:1):0;
                if(edge!=0)return true;
            }
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){performClick();if(edge!=0&&!saved)return true;edge=0;follow();update();return true;}
            if(edge!=0){
                if(!saved){plan.save();dirty=true;saved=true;}
                plan.trim(edge<0,at(a+(-edge)*dp(6)));head=edge<0?plan.part().start:plan.part().end-1;
            }else{
                long t=at(a),best=Long.MAX_VALUE;
                for(int i=0;i<plan.state.parts.size();i++){EditPlan.Part p=plan.state.parts.get(i);long t2=Math.max(p.start,Math.min(p.end-1,t));if(Math.abs(t2-t)<best){best=Math.abs(t2-t);head=t2;plan.state.selected=i;}}
            }
            player.seekTo(head);update();return true;
        }
        public boolean performClick(){super.performClick();return true;}
    }
    private void startExport(){
        if(busy||CaptureService.active){message("Finish recording before export");return;}
        stopPreview();busy=true;releasePlayer();getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        progress=new AlertDialog.Builder(this).setTitle("Exporting MP4").setMessage("Preparing video…").setCancelable(false)
            .setNegativeButton("Cancel",(d,i)->{if(transformer!=null)transformer.cancel();complete("Export canceled",false);}).show();
        try{
            temp=File.createTempFile("edit_",".mp4",getCacheDir());temp.delete();
            List<EditedMediaItem> clips=new ArrayList<>();
            Effects fx=new Effects(Collections.emptyList(),effects());
            for(EditPlan.Part p:plan.state.parts){
                MediaItem item=new MediaItem.Builder().setUri(input).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(p.start).setEndPositionMs(p.end).build()).build();
                clips.add(new EditedMediaItem.Builder(item).setRemoveAudio(plan.state.muted).setEffects(fx).build());
            }
            Composition composition=new Composition.Builder(new EditedMediaItemSequence.Builder(clips).build()).build();
            transformer=new Transformer.Builder(this).addListener(new Transformer.Listener(){
                @Override public void onCompleted(Composition c,ExportResult result){
                    transformer=null;progress.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);progress.setMessage("Saving to Library…");
                    final File file=temp;
                    new Thread(()->{
                        try{publish(file);ui.post(()->complete("Edited copy saved in Library",true));}
                        catch(Exception e){ui.post(()->complete("Could not save copy. Check free space.",false));}
                        finally{file.delete();}
                    },"save-edit").start();
                }
                @Override public void onError(Composition c,ExportResult result,ExportException e){complete("Export failed · "+e.getErrorCodeName(),false);}
            }).build();
            transformer.start(composition,temp.getAbsolutePath());
            ui.post(new Runnable(){public void run(){
                if(transformer==null||closed)return;
                ProgressHolder holder=new ProgressHolder();
                if(transformer.getProgress(holder)==Transformer.PROGRESS_STATE_AVAILABLE)progress.setMessage(holder.progress+"%  ·  "+clock(plan.length()));
                ui.postDelayed(this,400);
            }});
        }catch(Exception e){complete("Export failed · "+e.getMessage(),false);}
    }
    private void publish(File file)throws Exception{
        if(file.length()==0)throw new IOException();
        ContentResolver r=getContentResolver();ContentValues v=new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME,"Edit_"+System.currentTimeMillis()+".mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH,"Movies/Single S Capture");v.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");v.put(MediaStore.Video.Media.IS_PENDING,1);
        Uri out=r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);if(out==null)throw new IOException();
        try{
            try(InputStream in=new FileInputStream(file);OutputStream stream=r.openOutputStream(out)){
                byte[] b=new byte[131072];int n;while((n=in.read(b))>0)stream.write(b,0,n);
            }
            v.clear();v.put(MediaStore.Video.Media.IS_PENDING,0);if(r.update(out,v,null,null)<1)throw new IOException();
        }catch(Exception e){r.delete(out,null,null);throw e;}
    }
    private void complete(String text,boolean ok){
        transformer=null;if(temp!=null)temp.delete();busy=false;if(closed)return;
        progress.dismiss();getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);message(text);
        if(ok){dirty=false;finish();}else prepare();
    }
    @Override public void onBackPressed(){
        if(busy)return;
        if(dirty)new AlertDialog.Builder(this).setTitle("Discard edits?").setMessage("The original video will stay in your library.").setPositiveButton("Discard",(d,i)->finish()).setNegativeButton("Keep editing",null).show();
        else finish();
    }
    @Override protected void onPause(){if(play!=null)stopPreview();super.onPause();}
    @Override protected void onDestroy(){
        closed=true;worker.shutdownNow();ui.removeCallbacksAndMessages(null);releasePlayer();
        if(transformer!=null){transformer.cancel();if(temp!=null)temp.delete();}
        if(progress!=null)progress.dismiss();super.onDestroy();
    }
}
