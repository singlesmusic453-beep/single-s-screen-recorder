package com.singlesmusic.capture;
public class FaceGeometryTest {
 public static void main(String[] args){
  int count=0;
  for(int sensor:new int[]{90,270})for(int turn=0;turn<4;turn++){
   int angle=FaceGeometry.frontRotation(sensor,turn);
   if((sensor+turn*90+angle)%360!=0)throw new AssertionError("Orientation");
   for(int[] preview:new int[][]{{640,480},{1280,720},{1920,1080},{720,1280},{720,720}})
    for(int[] view:new int[][]{{240,240},{336,336},{422,422},{444,444},{320,240}}){
     FaceGeometry f=new FaceGeometry(preview[0],preview[1],angle,view[0],view[1]);
     float horizontal=view[0]*f.scaleX/preview[angle%180==0?0:1];
     float vertical=view[1]*f.scaleY/preview[angle%180==0?1:0];
     if(Math.abs(horizontal-vertical)>.00001||Math.min(f.scaleX,f.scaleY)<.99999||Math.min(f.scaleX,f.scaleY)>1.00001)throw new AssertionError("Stretch or incorrect crop");
     count++;
    }
  }
  FaceGeometry portrait=new FaceGeometry(1280,720,90,422,422);
  if(portrait.scaleX!=1||Math.abs(portrait.scaleY-16f/9)>.00001)throw new AssertionError("Portrait correction");
  System.out.println(count+" facecam ratio and rotation cases passed");
 }
}
