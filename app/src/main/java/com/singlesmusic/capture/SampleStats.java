package com.singlesmusic.capture;

/** Presentation timestamp and encoded-byte statistics. */
final class SampleStats {
        long samples,bytes,first=Long.MAX_VALUE,last=Long.MIN_VALUE,previous=-1,maxGap,longGaps;
        void add(long pts,long size){
            samples++;bytes+=Math.max(0,size);first=Math.min(first,pts);last=Math.max(last,pts);
            if(previous>=0&&pts>previous){long gap=pts-previous;maxGap=Math.max(maxGap,gap);if(gap>100_000)longGaps++;}
            previous=pts;
        }
        double rate(){return samples>1&&last>first?(samples-1)*1e6/(last-first):0;}
        double mbps(){return samples>1&&last>first?bytes*8.0/(last-first):0;}
    }
