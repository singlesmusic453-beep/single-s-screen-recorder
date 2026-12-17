package com.singlesmusic.capture;

import java.util.*;
/** All intervals are half-open and refer to the original source, in milliseconds. */
final class EditPlan {
    static final long MIN=200;
    static final class Part {
        final long start,end;
        Part(long s,long e){start=s;end=e;}
        long length(){return end-start;}
    }
    static final class State {
        ArrayList<Part> parts=new ArrayList<>();
        int selected,rotation,filter;
        boolean muted,mirror;
        State copy(){
            State s=new State();s.parts.addAll(parts);s.selected=selected;s.rotation=rotation;
            s.muted=muted;s.mirror=mirror;s.filter=filter;return s;
        }
    }
    State state=new State();
    final ArrayDeque<State> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    final long duration;
    EditPlan(long d){duration=d;state.parts.add(new Part(0,d));}
    long length(){long t=0;for(Part p:state.parts)t+=p.length();return t;}
    long before(int index){long t=0;for(int j=0;j<index;j++)t+=state.parts.get(j).length();return t;}
    Part part(){return state.parts.get(state.selected);}
    void save(){if(undo.size()>=60)undo.removeFirst();undo.addLast(state.copy());redo.clear();}
    void back(){if(!undo.isEmpty()){redo.addLast(state.copy());state=undo.removeLast();}}
    void forward(){if(!redo.isEmpty()){undo.addLast(state.copy());state=redo.removeLast();}}
    boolean split(long source){
        Part p=part();if(source-p.start<MIN||p.end-source<MIN||state.parts.size()>=100)return false;
        save();state.parts.set(state.selected,new Part(p.start,source));state.parts.add(++state.selected,new Part(source,p.end));return true;
    }
    boolean remove(){
        if(state.parts.size()==1)return false;
        save();state.parts.remove(state.selected);state.selected=Math.min(state.selected,state.parts.size()-1);return true;
    }
    void trim(boolean left,long time){
        Part p=part();if(p.length()<MIN)return;
        int i=state.selected;
        long low=i==0?0:state.parts.get(i-1).end,high=i==state.parts.size()-1?duration:state.parts.get(i+1).start;
        state.parts.set(i,left?new Part(Math.max(low,Math.min(time,p.end-MIN)),p.end):new Part(p.start,Math.min(high,Math.max(time,p.start+MIN))));
    }
}
