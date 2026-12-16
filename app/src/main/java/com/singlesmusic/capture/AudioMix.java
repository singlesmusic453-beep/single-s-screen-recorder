package com.singlesmusic.capture;

/** Interleaved PCM16 conversion/mixing. A mono microphone is duplicated only
 * when a stereo output is explicitly requested. Internal L/R remain separate. */
final class AudioMix {
    static short[] mix(short[] mic,int micSamples,int micChannels,short[] internal,int internalSamples,int internalChannels,int outputChannels){
        int micFrames=micChannels==0?0:micSamples/micChannels,internalFrames=internalChannels==0?0:internalSamples/internalChannels;
        int frames=Math.max(micFrames,internalFrames);short[] output=new short[frames*outputChannels];
        for(int f=0;f<frames;f++){
            for(int ch=0;ch<outputChannels;ch++){
                int m=f<micFrames?sample(mic,micChannels,f,ch,outputChannels):0;
                int i=f<internalFrames?sample(internal,internalChannels,f,ch,outputChannels):0;
                int value=micFrames>0&&internalFrames>0?(m+i)/2:m+i;
                output[f*outputChannels+ch]=(short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,value));
            }
        }
        return output;
    }
    private static int sample(short[] buffer,int channels,int frame,int ch,int outputChannels){
        int offset=frame*channels;
        if(channels==1)return buffer[offset];
        if(outputChannels==1)return (buffer[offset]+buffer[offset+1])/2;
        return buffer[offset+ch];
    }
}
