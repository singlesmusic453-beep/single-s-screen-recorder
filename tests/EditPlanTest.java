package com.singlesmusic.capture;
public final class EditPlanTest {
 public static void main(String[] args){
  EditPlan p=new EditPlan(10000);
  if(p.split(10)||!p.split(3000)||!p.split(6000))throw new AssertionError("split");
  p.state.selected=1;p.remove();
  if(p.length()!=7000||p.before(1)!=3000||p.part().start!=6000)throw new AssertionError("delete");
  p.back();if(p.length()!=10000)throw new AssertionError("undo");
  p.forward();p.save();p.trim(true,100);if(p.part().start!=3000)throw new AssertionError("clamp");
  p.trim(false,2500);if(p.part().length()!=200)throw new AssertionError("minimum length");
  p.back();p.save();p.state.muted=true;p.back();if(p.state.muted)throw new AssertionError("mute");
  System.out.println("Timeline tests passed");
 }
}
