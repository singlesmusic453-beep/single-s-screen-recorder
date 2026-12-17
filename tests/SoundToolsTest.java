package com.singlesmusic.capture;
import java.nio.*;
public class SoundToolsTest {
 public static void main(String[] args){
  ByteBuffer h=ByteBuffer.wrap(SoundTools.header(2,192000)).order(ByteOrder.LITTLE_ENDIAN);
  if(h.getInt(4)!=192036||h.getInt(24)!=48000||h.getInt(40)!=192000||h.getShort(22)!=2)throw new AssertionError();
  short[] a={-32768,500,123,600};if(SoundTools.peak(a,2,0)!=32768||SoundTools.peak(a,2,1)!=600)throw new AssertionError();
  SoundTools.limit(a);if(a[0]!=-29384||a[1]!=500)throw new AssertionError();
  short[] x=new short[100];x[0]=111;x[1]=222;new SoundTools.Delay(1,2).apply(x);
  if(x[96]!=111||x[97]!=222||x[0]!=0)throw new AssertionError();
  System.out.println("WAV, channel peaks, delay and limiter passed");
 }
}
