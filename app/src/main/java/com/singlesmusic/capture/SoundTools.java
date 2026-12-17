package com.singlesmusic.capture;
import java.nio.*;
final class SoundTools {
 static int peak(short[] a,int c,int channel){
  int max=0;for(int j=Math.min(c-1,channel);j<a.length;j+=c)max=Math.max(max,Math.abs((int)a[j]));return max;
 }
 static void limit(short[] a){
  for(int j=0;j<a.length;j++){int x=Math.abs((int)a[j]);if(x>26000)a[j]=(short)(Integer.signum(a[j])*(26000+(x-26000)/2));}
 }
 static byte[] header(int channels,long bytes){
  ByteBuffer b=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
  b.putInt(0x46464952).putInt((int)(36+bytes)).putInt(0x45564157).putInt(0x20746d66).putInt(16).putShort((short)1).putShort((short)channels).putInt(48000).putInt(96000*channels).putShort((short)(channels*2)).putShort((short)16).putInt(0x61746164).putInt((int)bytes);return b.array();
 }
 static class Delay {
  final short[] ring;int pos;
  Delay(int ms,int channels){ring=new short[48*ms*channels];}
  void apply(short[] block){if(ring.length==0)return;for(int j=0;j<block.length;j++){short old=ring[pos];ring[pos]=block[j];block[j]=old;pos=(pos+1)%ring.length;}}
 }
}
