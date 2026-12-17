package com.singlesmusic.capture;

import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.EGLExt;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import java.nio.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Rotate the captured pixels by 90 degrees counterclockwise on the GPU when
 * the hardware encoder accepts the transposed dimensions only. The MP4 muxer
 * adds a 90-degree clockwise orientation hint to restore the original view.
 */
final class ScreenRelay {
    private final HandlerThread thread=new HandlerThread("CaptureGL");
    private final Handler handler;
    private final CountDownLatch initialized=new CountDownLatch(1),closed=new CountDownLatch(1);
    private final int sourceW,sourceH,outputW,outputH;
    private final CaptureTiming.FrameGate frameGate;
    private final Surface codecSurface;
    private volatile Surface captureSurface;
    private volatile boolean closing;
    private volatile String error;
    private EGLDisplay display=EGL14.EGL_NO_DISPLAY;
    private EGLContext context=EGL14.EGL_NO_CONTEXT;
    private EGLSurface window=EGL14.EGL_NO_SURFACE;
    private SurfaceTexture texture;
    private int texId,program,positionLoc,uvLoc,matrixLoc,samplerLoc;
    private final float[] transform=new float[16];
    private final FloatBuffer vertices=buffer(new float[]{-1,-1,1,-1,-1,1,1,1});
    // For output (x,y), sample input (y, 1-x): image is rotated CCW.
    private final FloatBuffer texCoords;
    private final Pro pro;private final android.content.Context app;
    private volatile boolean magnify;private float zoom=1;private int logoTex;
    void zoom(){magnify=!magnify;}
    ScreenRelay(Surface codecSurface,int w,int h,int fps,boolean rotated,Pro pro,android.content.Context app) throws Exception{
        this.codecSurface=codecSurface;sourceW=w;sourceH=h;outputW=rotated?h:w;outputH=rotated?w:h;this.pro=pro;this.app=app;
        texCoords=buffer(rotated?new float[]{0,1,0,0,1,1,1,0}:new float[]{0,0,1,0,0,1,1,1});frameGate=new CaptureTiming.FrameGate(fps);
        thread.start();handler=new Handler(thread.getLooper());
        handler.post(()->{try{init();}catch(Exception e){error=e.getMessage();cleanup();}finally{initialized.countDown();}});
        if(!initialized.await(8,TimeUnit.SECONDS)){requestClose();throw new IllegalStateException("Video GPU rotation setup timed out.");}
        if(error!=null||captureSurface==null){requestClose();throw new IllegalStateException("Video GPU rotation failed: "+error);}
    }
    Surface input(){return captureSurface;}
    String error(){return error;}
    boolean isClosed(){return closed.getCount()==0;}
    void requestClose(){if(closing)return;closing=true;handler.post(this::cleanup);}
    void awaitClose(){try{closed.await(2,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
    private static FloatBuffer buffer(float[] data){FloatBuffer b=ByteBuffer.allocateDirect(data.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();b.put(data).position(0);return b;}
    private void init() {
        display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if(display==EGL14.EGL_NO_DISPLAY||!EGL14.eglInitialize(display,new int[2],0,new int[2],0))fail("EGL display");
        int[] configAttrs={EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,0x3142,1,EGL14.EGL_NONE};
        EGLConfig[] configs=new EGLConfig[1];int[] n=new int[1];
        if(!EGL14.eglChooseConfig(display,configAttrs,0,configs,0,1,n,0)||n[0]==0)fail("EGL config");
        context=EGL14.eglCreateContext(display,configs[0],EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE},0);
        if(context==EGL14.EGL_NO_CONTEXT)fail("EGL context");
        window=EGL14.eglCreateWindowSurface(display,configs[0],codecSurface,new int[]{EGL14.EGL_NONE},0);
        if(window==EGL14.EGL_NO_SURFACE||!EGL14.eglMakeCurrent(display,window,window,context))fail("EGL surface");
        int[] textures=new int[1];GLES20.glGenTextures(1,textures,0);texId=textures[0];GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texId);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
        int vertex=shader(GLES20.GL_VERTEX_SHADER,"attribute vec4 p;attribute vec4 t;varying highp vec2 uv;void main(){gl_Position=p;uv=t.xy;}");
        String shaderCode="#extension GL_OES_EGL_image_external : require\nprecision highp float;varying highp vec2 uv;uniform samplerExternalOES s;uniform mat4 m;uniform float z;uniform vec2 center;uniform vec4 area;uniform sampler2D logo;uniform float alpha;uniform vec2 logoSize;"+
            "vec4 src(vec2 q){return texture2D(s,(m*vec4(q,0.,1.)).xy);}void main(){vec2 q=center+(uv-center)/z;vec2 screen=vec2(q.x,1.-q.y);vec4 col=src(q);"+
            (pro.on("mask")?"if(all(greaterThanEqual(screen,area.xy))&&all(lessThanEqual(screen,area.zw))){vec2 k=floor(q*40.)/40.;col=vec4(0.);for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++)col+=src(clamp(k+vec2(float(x),float(y))*.008,0.,1.))*.04;}":"")+
            (pro.on("logo")?"vec2 u=(vec2(uv.x,1.-uv.y)-vec2(.97)+logoSize)/logoSize;if(all(greaterThanEqual(u,vec2(0.)))&&all(lessThanEqual(u,vec2(1.)))){vec4 l=texture2D(logo,u);col=col*(1.-l.a*alpha)+l*alpha;}":"")+
            "gl_FragColor=vec4(col.rgb,1.);}";
        int fragment=shader(GLES20.GL_FRAGMENT_SHADER,shaderCode);
        program=GLES20.glCreateProgram();GLES20.glAttachShader(program,vertex);GLES20.glAttachShader(program,fragment);GLES20.glLinkProgram(program);
        int[] status=new int[1];GLES20.glGetProgramiv(program,GLES20.GL_LINK_STATUS,status,0);
        GLES20.glDeleteShader(vertex);GLES20.glDeleteShader(fragment);if(status[0]==0)throw new IllegalStateException("GPU program link failed");
        positionLoc=GLES20.glGetAttribLocation(program,"p");uvLoc=GLES20.glGetAttribLocation(program,"t");matrixLoc=GLES20.glGetUniformLocation(program,"m");samplerLoc=GLES20.glGetUniformLocation(program,"s");
        GLES20.glUseProgram(program);
        int region=pro.n("mask");float[] r=region==1?new float[]{0,0,1,.2f}:region==2?new float[]{0,.8f,1,1}:region==3?new float[]{.15f,.32f,.85f,.68f}:new float[]{pro.n("x")/100f,pro.n("y")/100f,pro.n("r")/100f,pro.n("b")/100f};
        GLES20.glUniform4fv(GLES20.glGetUniformLocation(program,"area"),1,r,0);
        int focus=pro.n("zoom")-1;
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program,"center"),focus<0?.5f:(focus%3)*.5f,focus<0?.5f:1-(focus/3)*.5f);
        if(pro.on("logo")){
            android.graphics.Bitmap bmp=Pro.picture(app,"logo");if(bmp==null)fail("Choose logo again");
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1);GLES20.glGenTextures(1,textures,0);logoTex=textures[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,logoTex);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
            android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,bmp,0);
            float scale=Math.min(.22f*sourceW/bmp.getWidth(),.18f*sourceH/bmp.getHeight());
            GLES20.glUniform2f(GLES20.glGetUniformLocation(program,"logoSize"),bmp.getWidth()*scale/sourceW,bmp.getHeight()*scale/sourceH);
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"alpha"),pro.n("logo")/100f);GLES20.glUniform1i(GLES20.glGetUniformLocation(program,"logo"),1);bmp.recycle();
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        }
        texture=new SurfaceTexture(texId);texture.setDefaultBufferSize(sourceW,sourceH);
        texture.setOnFrameAvailableListener(ignored->drawFrame(),handler);captureSurface=new Surface(texture);
    }
    private void drawFrame(){
        if(closing||texture==null)return;
        try{
            texture.updateTexImage();
            long timestamp=texture.getTimestamp();
            // Keep capture from drawing every refresh on 90/120 Hz displays.
            if(!frameGate.accept(timestamp))return;
            texture.getTransformMatrix(transform);
            GLES20.glViewport(0,0,outputW,outputH);GLES20.glUseProgram(program);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texId);
            GLES20.glUniform1i(samplerLoc,0);GLES20.glUniformMatrix4fv(matrixLoc,1,false,transform,0);
            zoom+=((magnify?2f:1f)-zoom)*.22f;GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"z"),zoom);vertices.position(0);texCoords.position(0);
            GLES20.glEnableVertexAttribArray(positionLoc);GLES20.glVertexAttribPointer(positionLoc,2,GLES20.GL_FLOAT,false,0,vertices);
            GLES20.glEnableVertexAttribArray(uvLoc);GLES20.glVertexAttribPointer(uvLoc,2,GLES20.GL_FLOAT,false,0,texCoords);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
            EGLExt.eglPresentationTimeANDROID(display,window,timestamp);
            if(!EGL14.eglSwapBuffers(display,window))fail("EGL frame swap");
        }catch(RuntimeException e){error=e.getMessage();requestClose();}
    }
    private static int shader(int kind,String code){int s=GLES20.glCreateShader(kind);GLES20.glShaderSource(s,code);GLES20.glCompileShader(s);int[] ok=new int[1];GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,ok,0);if(ok[0]==0){String e=GLES20.glGetShaderInfoLog(s);GLES20.glDeleteShader(s);throw new IllegalStateException("GPU shader: "+e);}return s;}
    private static void fail(String step){throw new IllegalStateException(step+" failed ("+Integer.toHexString(EGL14.eglGetError())+")");}
    private void cleanup(){
        if(isClosed())return;
        closing=true;
        try{
            if(captureSurface!=null){captureSurface.release();captureSurface=null;}
            if(texture!=null){texture.setOnFrameAvailableListener(null);texture.release();texture=null;}
            if(context!=EGL14.EGL_NO_CONTEXT){if(program!=0)GLES20.glDeleteProgram(program);if(texId!=0)GLES20.glDeleteTextures(1,new int[]{texId},0);}
            if(display!=EGL14.EGL_NO_DISPLAY){
                EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);
                if(window!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,window);
                if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context);
                EGL14.eglReleaseThread();EGL14.eglTerminate(display);
            }
        }finally{closed.countDown();thread.quitSafely();}
    }
}
