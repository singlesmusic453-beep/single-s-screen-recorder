package com.singlesmusic.capture;

/** Pure timing helpers for capture, usable by host-side regression tests. */
final class CaptureTiming {
    static long audioPts(long samplesPerChannel,int sampleRate){
        return samplesPerChannel*1_000_000L/sampleRate;
    }
    static int fittingSamples(int remainingSamples,int remainingBytes,int channels){
        int count=Math.min(remainingSamples,remainingBytes/2);
        return count-count%channels;
    }
    static final class FrameGate {
        private final long interval;
        private long next=Long.MIN_VALUE,last=Long.MIN_VALUE;
        FrameGate(int fps){interval=1_000_000_000L/Math.max(1,fps);}
        boolean accept(long timestamp){
            if(last==Long.MIN_VALUE||timestamp<last||timestamp-next>interval*2){
                next=timestamp+interval;last=timestamp;return true;
            }
            if(timestamp==last)return false;
            last=timestamp;
            // Keep the requested cadence without accumulating scheduling drift.
            if(timestamp<next-1_000_000L)return false;
            next+=interval;
            if(next<=timestamp)next=timestamp+interval;
            return true;
        }
    }
}
