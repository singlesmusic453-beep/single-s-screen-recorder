package com.singlesmusic.capture;
import android.content.*;
import android.view.*;
import android.graphics.*;
import android.hardware.*;
import android.hardware.display.DisplayManager;
import android.widget.*;
import android.provider.Settings;
import java.util.*;
@SuppressWarnings("deprecation")
final class LiveTools implements SensorEventListener {
 final CaptureService c;final Pro p;final WindowManager wm;final SensorManager sm;
 TextureView face;android.hardware.Camera camera;Ink ink;long last;
 final Runnable mark;
 private int sensorAngle,previewWidth,previewHeight,lastAngle=-1,lastWidth,lastHeight;
 private DisplayManager displays;
 private final DisplayManager.DisplayListener rotations=new DisplayManager.DisplayListener(){
  public void onDisplayAdded(int id){}
  public void onDisplayRemoved(int id){}
  public void onDisplayChanged(int id){
   if(face!=null&&camera!=null&&id==wm.getDefaultDisplay().getDisplayId())
    resizePreview(face.getWidth(),face.getHeight());
  }
 };
 private void resizePreview(int width,int height){
  if(face==null||camera==null||width<=0||height<=0)return;
  try{fitPreview(width,height);}catch(RuntimeException e){
   android.util.Log.w("SingleSCapture","Cannot update front camera orientation",e);
   release();Toast.makeText(c,"Facecam interrupted. Screen recording continues.",Toast.LENGTH_LONG).show();
  }
 }
 private void fitPreview(int width,int height){
  int angle=FaceGeometry.frontRotation(sensorAngle,wm.getDefaultDisplay().getRotation());
  if(angle==lastAngle&&width==lastWidth&&height==lastHeight)return;
  if(angle!=lastAngle){camera.setDisplayOrientation(angle);lastAngle=angle;}
  FaceGeometry fit=new FaceGeometry(previewWidth,previewHeight,angle,width,height);
  Matrix matrix=new Matrix();
  matrix.setScale(fit.scaleX,fit.scaleY,width*.5f,height*.5f);
  face.setTransform(matrix);
  lastWidth=width;lastHeight=height;
 }
 LiveTools(CaptureService c,Runnable mark){this.c=c;this.mark=mark;p=new Pro(c);wm=c.getSystemService(WindowManager.class);sm=c.getSystemService(SensorManager.class);}
 WindowManager.LayoutParams layout(int w,int h){
  WindowManager.LayoutParams l=new WindowManager.LayoutParams(w,h,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);
  l.gravity=Gravity.TOP|Gravity.START;return l;
 }
 void start(){
  if(p.on("shake"))sm.registerListener(this,sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),SensorManager.SENSOR_DELAY_UI);
  if(!p.on("face")||!Settings.canDrawOverlays(c))return;
  try{
   int size=(int)(c.getResources().getDisplayMetrics().density*p.n("face"));WindowManager.LayoutParams l=layout(size,size);l.y=size*2;
   face=new TextureView(c);face.setOpaque(false);
   face.setOutlineProvider(new ViewOutlineProvider(){public void getOutline(View v,Outline o){o.setRoundRect(0,0,size,size,p.on("square")?size*.08f:size*.5f);}});face.setClipToOutline(true);
   face.setOnTouchListener(new View.OnTouchListener(){float x,y;public boolean onTouch(View v,MotionEvent e){if(e.getAction()==0){x=e.getRawX()-l.x;y=e.getRawY()-l.y;}else if(e.getAction()==2){l.x=Math.max(0,(int)(e.getRawX()-x));l.y=Math.max(0,(int)(e.getRawY()-y));wm.updateViewLayout(v,l);}return true;}});
   face.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
    public void onSurfaceTextureAvailable(SurfaceTexture t,int w,int h){
     try{
      if(c.checkSelfPermission(android.Manifest.permission.CAMERA)!=android.content.pm.PackageManager.PERMISSION_GRANTED)throw new SecurityException();
      android.hardware.Camera.CameraInfo info=new android.hardware.Camera.CameraInfo();
      for(int j=0;j<android.hardware.Camera.getNumberOfCameras();j++){android.hardware.Camera.getCameraInfo(j,info);if(info.facing==1){camera=android.hardware.Camera.open(j);break;}}
      if(camera==null)throw new IllegalStateException();
      sensorAngle=info.orientation;
      startPreview(t,w,h);
      displays=c.getSystemService(DisplayManager.class);
      displays.registerDisplayListener(rotations,new android.os.Handler(android.os.Looper.getMainLooper()));
     }catch(Exception e){release();Toast.makeText(c,"Front camera unavailable",Toast.LENGTH_LONG).show();}
    }
    public boolean onSurfaceTextureDestroyed(SurfaceTexture t){release();return true;}
    public void onSurfaceTextureUpdated(SurfaceTexture t){}
    public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){resizePreview(w,h);}
   });wm.addView(face,l);
  }catch(Exception e){release();Toast.makeText(c,"Facecam unavailable",Toast.LENGTH_SHORT).show();}
 }
 private void startPreview(SurfaceTexture texture,int w,int h) throws java.io.IOException {
  android.hardware.Camera.Parameters original=camera.getParameters();
  android.hardware.Camera.Size initial=original.getPreviewSize();
  FacePreviewPlan plan=new FacePreviewPlan(initial.width,initial.height,Math.max(w,h));
  List<android.hardware.Camera.Size> sizes=original.getSupportedPreviewSizes();
  if(sizes!=null)for(android.hardware.Camera.Size size:sizes)plan.consider(size.width,size.height);
  if(plan.width!=initial.width){
   try{
    android.hardware.Camera.Parameters params=camera.getParameters();
    params.setPreviewSize(plan.width,plan.height);
    camera.setParameters(params);
    beginPreview(texture,w,h);
    return;
   }catch(RuntimeException|java.io.IOException rejected){
    android.util.Log.w("SingleSCapture","Restoring default preview",rejected);
    try{camera.stopPreview();}catch(RuntimeException ignored){}
    camera.setParameters(original);
    lastAngle=-1;
   }
  }
  beginPreview(texture,w,h);
 }
 private void beginPreview(SurfaceTexture texture,int w,int h) throws java.io.IOException {
  android.hardware.Camera.Size actual=camera.getParameters().getPreviewSize();
  previewWidth=actual.width;previewHeight=actual.height;
  fitPreview(w,h);
  camera.setPreviewTexture(texture);
  camera.startPreview();
 }
 void release(){
  if(displays!=null){displays.unregisterDisplayListener(rotations);displays=null;}
  lastAngle=-1;
  if(camera!=null){camera.release();camera=null;}
 }
 void draw(){
  if(ink!=null){remove(ink);ink=null;return;}
  if(!Settings.canDrawOverlays(c))return;
  try{ink=new Ink(c);wm.addView(ink,layout(-1,-1));}catch(Exception e){ink=null;}
 }
 void remove(View v){if(v!=null)try{wm.removeView(v);}catch(Exception ignored){}}
 void close(){sm.unregisterListener(this);remove(face);remove(ink);release();face=null;ink=null;}
 public void onAccuracyChanged(Sensor s,int a){}
 public void onSensorChanged(SensorEvent e){float[] v=e.values;if(v[0]*v[0]+v[1]*v[1]+v[2]*v[2]>550&&e.timestamp-last>1800000000L){last=e.timestamp;mark.run();}}
 final class Ink extends View{
  final Paint paint=new Paint(3);final ArrayList<Path> lines=new ArrayList<>();float x,y;int mode;Path path;
  Ink(Context ctx){super(ctx);paint.setStrokeCap(Paint.Cap.ROUND);}
  protected void onDraw(Canvas a){
   float h=56*getResources().getDisplayMetrics().density;
   paint.setStyle(Paint.Style.FILL);paint.setColor(0xee13151d);a.drawRect(0,0,getWidth(),h,paint);
   paint.setTextSize(getWidth()/30f);String[] tools={"Pen","Circle","Arrow","Clear","Done"};
   for(int j=0;j<5;j++){paint.setColor(mode==j?0xffff7777:Color.WHITE);a.drawText(tools[j],getWidth()*(.03f+j*.2f),h*.62f,paint);}
   paint.setColor(0xffff4949);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(h*.045f);for(Path l:lines)a.drawPath(l,paint);
  }
  public boolean onTouchEvent(MotionEvent e){
   float a=e.getX(),b=e.getY();
   if(e.getAction()==0){path=null;if(b<56*getResources().getDisplayMetrics().density){int j=(int)(5*a/getWidth());if(j==4)LiveTools.this.draw();else if(j==3)lines.clear();else mode=j;}
    else{x=a;y=b;path=new Path();path.moveTo(x,y);lines.add(path);}}
   else if(path!=null){if(mode==0)path.lineTo(a,b);else{path.reset();if(mode==1)path.addCircle(x,y,(float)Math.hypot(a-x,b-y),Path.Direction.CW);else{path.moveTo(x,y);path.lineTo(a,b);double angle=Math.atan2(b-y,a-x);for(double d:new double[]{-.55,.55}){path.moveTo(a,b);path.lineTo(a-48*(float)Math.cos(angle+d),b-48*(float)Math.sin(angle+d));}}}}
   invalidate();return true;
  }
 }
}
