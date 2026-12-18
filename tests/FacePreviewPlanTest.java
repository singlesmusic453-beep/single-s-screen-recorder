package com.singlesmusic.capture;

public class FacePreviewPlanTest {
    static void check(int w, int h, int edge, int expectedW, int expectedH) {
        FacePreviewPlan plan = new FacePreviewPlan(w, h, edge);
        int[][] sizes = {{320,240},{640,480},{1280,720},{960,540},{800,600},{480,640},{1920,1080}};
        for (int[] size : sizes) plan.consider(size[0], size[1]);
        if (plan.width != expectedW || plan.height != expectedH) throw new AssertionError();
    }
    public static void main(String[] args) {
        check(1920,1080,444,960,540);
        check(1920,1080,550,1280,720);
        check(1600,1200,336,640,480);
        check(1600,1200,240,320,240);
        check(1200,1600,336,480,640);
        check(640,480,600,640,480);
        check(1080,1080,336,1080,1080);
    }
}
