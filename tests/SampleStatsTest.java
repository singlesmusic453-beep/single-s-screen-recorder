package com.singlesmusic.capture;
public class SampleStatsTest {
    public static void main(String[] args){
        SampleStats v=new SampleStats();
        for(int i=0;i<=30;i++)v.add(i*1000000L/30,10000);
        if(Math.abs(v.rate()-30)>0.001||v.longGaps!=0||v.samples!=31)throw new AssertionError("sample cadence");
        v.add(1500000,10000);
        if(v.longGaps!=1||v.maxGap!=500000)throw new AssertionError("gap statistics");
        SampleStats empty=new SampleStats();if(empty.rate()!=0||empty.mbps()!=0)throw new AssertionError("empty stats");
        System.out.println("Quality inspector sample statistics passed");
    }
}
