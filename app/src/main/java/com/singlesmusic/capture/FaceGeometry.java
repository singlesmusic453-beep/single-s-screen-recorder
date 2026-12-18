package com.singlesmusic.capture;

/** Undo TextureView's independent X/Y fit, keeping one uniform camera-to-screen scale. */
final class FaceGeometry {
    final float scaleX,scaleY;
    static int frontRotation(int sensor,int displayQuarterTurns) {
        return (360-(sensor+displayQuarterTurns*90)%360)%360;
    }
    FaceGeometry(int previewW,int previewH,int degrees,int viewW,int viewH) {
        if(previewW<=0||previewH<=0||viewW<=0||viewH<=0)
            throw new IllegalArgumentException("Camera and view dimensions must be positive");
        boolean swap=degrees%180!=0;
        double w=swap?previewH:previewW,h=swap?previewW:previewH;
        double cover=Math.max(viewW/w,viewH/h);
        scaleX=(float)(cover*w/viewW);
        scaleY=(float)(cover*h/viewH);
    }
}
