package com.singlesmusic.capture;
public final class ProfilePlanTest {
  public static void main(String[] args) {
    java.util.List<ProfilePlan.Size> ladder=ProfilePlan.ladder(1080,2408);
    if(ladder.size()<5)throw new AssertionError("Fallback ladder missing");
    int prev=Integer.MAX_VALUE;boolean safe=false;
    for(ProfilePlan.Size s:ladder){
      int edge=Math.max(s.width,s.height);
      if(edge>prev||s.width>1080||s.height>2408)throw new AssertionError("Unexpected upscale");
      if(Math.abs(s.width/(double)s.height-1080d/2408d)>.01)throw new AssertionError("Aspect ratio distorted");
      if(edge<=1280)safe=true;
      prev=edge;
    }
    if(!safe)throw new AssertionError("No conservative fallback");
    if(ProfilePlan.alignDown(1080,16)!=1072)throw new AssertionError("Alignment");
    if(ProfilePlan.frameRates(120)[2]!=30)throw new AssertionError("FPS fallback");
    if(ProfilePlan.bitrate(12_000_000,480,960,30,1080,2408,60)>=12_000_000)throw new AssertionError("Bitrate must adapt");
    if(ProfilePlan.highFidelityBitrate(32_000_000,720,1600,30,true)!=32_000_000)throw new AssertionError("High fidelity bitrate must not silently fall");
    if(ProfilePlan.highFidelityBitrate(4_000_000,1080,2408,30,true)<15_000_000)throw new AssertionError("Quality-first bitrate floor");
    System.out.println("Adaptive profile tests passed (portrait, alignment, FPS, bitrate)");
  }
}
