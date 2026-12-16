package com.singlesmusic.capture;
public final class CaptureTimingTest {
    public static void main(String[] args){
        if(CaptureTiming.audioPts(48000,48000)!=1000000)throw new AssertionError("Per-channel timestamps");
        if(CaptureTiming.audioPts(1024,48000)!=21333)throw new AssertionError("AAC frame timestamp");
        if(CaptureTiming.fittingSamples(2048,4095,2)!=2046)throw new AssertionError("Split must honor stereo sample pairs");
        if(CaptureTiming.fittingSamples(1024,1024,1)!=512)throw new AssertionError("Mono buffer splitting");
        for(int refresh:new int[]{60,90,120})for(int target:new int[]{24,30}){
            CaptureTiming.FrameGate gate=new CaptureTiming.FrameGate(target);
            int accepted=0;
            for(int j=0;j<refresh*10;j++)if(gate.accept(j*1_000_000_000L/refresh))accepted++;
            if(Math.abs(accepted-target*10)>2)throw new AssertionError(refresh+"Hz -> "+target+"fps: "+accepted);
        }
        CaptureTiming.FrameGate gate=new CaptureTiming.FrameGate(30);
        if(!gate.accept(0)||gate.accept(0)||gate.accept(1_000_000)||!gate.accept(20_000_000_000L))throw new AssertionError("Idle recovery");
        System.out.println("Capture timing tests passed (audio frame boundaries, 60/90/120Hz frame pacing)");
    }
}
