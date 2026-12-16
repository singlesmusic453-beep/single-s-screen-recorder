package com.singlesmusic.capture;
import java.util.Arrays;
public final class AudioMixTest {
    private static void check(short[] actual,short... expected){if(!Arrays.equals(actual,expected))throw new AssertionError(Arrays.toString(actual)+" != "+Arrays.toString(expected));}
    public static void main(String[] args){
        short[] empty=new short[0],lr={1000,3000,-6000,2000};
        check(AudioMix.mix(empty,0,0,lr,4,2,2),(short)1000,(short)3000,(short)-6000,(short)2000);
        check(AudioMix.mix(empty,0,0,lr,4,2,1),(short)2000,(short)-2000);
        short[] mic={2000,1000};
        check(AudioMix.mix(mic,2,1,lr,4,2,2),(short)1500,(short)2500,(short)-2500,(short)1500);
        check(AudioMix.mix(mic,2,1,empty,0,0,2),(short)2000,(short)2000,(short)1000,(short)1000);
        System.out.println("Stereo separation, mono downmix and mixed audio passed");
    }
}
