package com.singlesmusic.capture;

/** Minimize camera bandwidth without stretching or upscaling the overlay. */
final class FacePreviewPlan {
    int width, height;
    private final int edge;
    FacePreviewPlan(int width, int height, int edge) {
        this.width = width;
        this.height = height;
        this.edge = edge;
    }
    void consider(int w, int h) {
        if (Math.min(w, h) < edge || w >= width) return;
        if ((long) w * height != (long) h * width) return;
        width = w;
        height = h;
    }
}
