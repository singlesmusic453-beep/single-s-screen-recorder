package com.singlesmusic.capture;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Consistent, original line icons for the recorder UI. */
final class StudioIcon extends View {
    final String type;int color;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    StudioIcon(Context c,String t,int color){super(c);type=t;this.color=color;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    private void line(Canvas c,float a,float b,float d,float e){c.drawLine(a,b,d,e,p);}
    private void rect(Canvas c,float l,float t,float r,float b,float rad){c.drawRoundRect(l,t,r,b,rad,rad,p);}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);c.save();float scale=Math.min(getWidth(),getHeight())/24f;c.translate((getWidth()-24*scale)/2,(getHeight()-24*scale)/2);c.scale(scale,scale);
        p.setColor(color);p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.65f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        switch(type){
            case "capture":
                line(c,4,9,4,6);line(c,4,6,7,4);line(c,7,4,9,4);line(c,15,4,18,4);line(c,18,4,20,6);line(c,20,6,20,9);
                line(c,4,15,4,18);line(c,4,18,6,20);line(c,6,20,9,20);line(c,15,20,18,20);line(c,18,20,20,18);line(c,20,18,20,15);
                p.setStyle(Paint.Style.FILL);c.drawCircle(12,12,4,p);break;
            case "library":
                rect(c,4,5,20,19,2);line(c,4,9,20,9);line(c,9,5,10,9);line(c,15,5,16,9);
                Path triangle=new Path();triangle.moveTo(10,12);triangle.lineTo(15,15);triangle.lineTo(10,18);triangle.close();p.setStyle(Paint.Style.FILL);c.drawPath(triangle,p);break;
            case "studio":
                rect(c,4,4,20,20,3);line(c,12,7,12,17);line(c,7,12,17,12);c.drawCircle(12,12,4.5f,p);break;
            case "palette":
                c.drawCircle(12,12,9,p);p.setStyle(Paint.Style.FILL);c.drawCircle(8,8,1.5f,p);c.drawCircle(15,7,1.5f,p);c.drawCircle(17,14,1.5f,p);c.drawCircle(7,15,1.5f,p);break;
            case "bookmark":
                Path flag=new Path();flag.moveTo(7,4);flag.lineTo(17,4);flag.lineTo(17,20);flag.lineTo(12,16);flag.lineTo(7,20);flag.close();c.drawPath(flag,p);break;
            case "settings":
                for(int y:new int[]{6,12,18})line(c,4,y,20,y);p.setStyle(Paint.Style.FILL);c.drawCircle(9,6,2.8f,p);c.drawCircle(15,12,2.8f,p);c.drawCircle(8,18,2.8f,p);break;
            case "audio":
                line(c,3,11,3,13);line(c,7,7,7,17);line(c,12,3,12,21);line(c,17,7,17,17);line(c,21,11,21,13);break;
            case "timer":
                c.drawCircle(12,13,8,p);line(c,9,2,15,2);line(c,12,5,12,2);line(c,12,13,15,10);break;
            case "video":
                rect(c,3,5,21,19,2);line(c,9,22,15,22);line(c,12,19,12,22);break;
            case "arrow":
                line(c,9,6,15,12);line(c,15,12,9,18);break;
            case "search":
                c.drawCircle(10,10,6,p);line(c,14.5f,14.5f,20,20);break;
            case "storage":
                rect(c,3,5,21,19,3);line(c,3,14,21,14);p.setStyle(Paint.Style.FILL);c.drawCircle(7,16.5f,1,p);break;
            case "more":
                p.setStyle(Paint.Style.FILL);c.drawCircle(12,5,1.8f,p);c.drawCircle(12,12,1.8f,p);c.drawCircle(12,19,1.8f,p);break;
            case "shield":
                Path shield=new Path();shield.moveTo(12,3);shield.lineTo(20,6);shield.lineTo(20,12);shield.quadTo(20,17,12,21);shield.quadTo(4,17,4,12);shield.lineTo(4,6);shield.close();c.drawPath(shield,p);line(c,8,12,11,15);line(c,11,15,16,9);break;
        }
        c.restore();
    }
    static final class RecordOrbit extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);boolean recording,paused;final int accent,soft,onAccent;
        RecordOrbit(Context context,int accent,int soft,int onAccent){super(context);this.accent=accent;this.soft=soft;this.onAccent=onAccent;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void state(boolean rec,boolean pause){if(rec!=recording||pause!=paused){recording=rec;paused=pause;invalidate();}}
        @Override protected void onDraw(Canvas c){float cx=getWidth()/2f,cy=getHeight()/2f,r=Math.min(cx,cy)*.93f;if(r<=0)return;
            p.setShader(new RadialGradient(cx,cy,r,new int[]{(accent&0xffffff)|0x33000000,(accent&0xffffff)|0x11000000,accent&0xffffff},null,Shader.TileMode.CLAMP));
            p.setStyle(Paint.Style.FILL);c.drawCircle(cx,cy,r,p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(r*.018f);p.setColor(soft);c.drawCircle(cx,cy,r*.84f,p);
            p.setColor(CaptureTheme.blend(soft,accent,.55f));p.setStrokeWidth(r*.027f);c.drawArc(cx-r*.94f,cy-r*.94f,cx+r*.94f,cy+r*.94f,27,112,false,p);c.drawArc(cx-r*.94f,cy-r*.94f,cx+r*.94f,cy+r*.94f,207,112,false,p);
            p.setStrokeWidth(r*.026f);p.setColor(CaptureTheme.blend(soft,accent,.25f));c.drawCircle(cx,cy,r*.65f,p);
            p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(cx-r,cy-r,cx+r,cy+r,new int[]{CaptureTheme.blend(accent,Color.WHITE,.25f),accent,CaptureTheme.blend(accent,Color.BLACK,.18f)},null,Shader.TileMode.CLAMP));c.drawCircle(cx,cy,r*.52f,p);p.setShader(null);
            if(recording){p.setColor(onAccent);if(paused){c.drawRoundRect(cx-r*.17f,cy-r*.22f,cx-r*.065f,cy+r*.22f,r*.04f,r*.04f,p);c.drawRoundRect(cx+r*.065f,cy-r*.22f,cx+r*.17f,cy+r*.22f,r*.04f,r*.04f,p);}else c.drawRoundRect(cx-r*.17f,cy-r*.17f,cx+r*.17f,cy+r*.17f,r*.04f,r*.04f,p);}
        }
    }
}
