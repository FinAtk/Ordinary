package org.relay.home;
import static org.relay.home.AttentionPolicy.*;
public class AttentionPolicyTest {
    static int count;
    static void eq(Object a,Object b){if(!a.equals(b))throw new AssertionError(a+" != "+b);count++;}
    static Event event(String id,String conversation,Kind k,long time,boolean fg,boolean replay,boolean external){return new Event(id,conversation,k,time,fg,replay,external);}
    public static void main(String[] args){long t=1_000_000; AttentionPolicy p=new AttentionPolicy();
        for(Mode mode:Mode.values())for(Kind k:new Kind[]{Kind.CALL,Kind.ALARM,Kind.EMERGENCY})eq(defaultSignal(mode,k),Signal.NATIVE);
        for(Mode mode:Mode.values())for(Kind k:new Kind[]{Kind.GROUP,Kind.MAIL,Kind.DELIVERY,Kind.SUCCESS})eq(defaultSignal(mode,k),Signal.SILENT);
        eq(defaultSignal(Mode.EVERYDAY,Kind.MESSAGE),Signal.VIBRATION);eq(defaultSignal(Mode.EVERYDAY,Kind.PRIORITY_MESSAGE),Signal.SOUND);eq(defaultSignal(Mode.QUIET,Kind.ACTION_REQUIRED),Signal.VIBRATION);eq(defaultSignal(Mode.FOCUS,Kind.PRIORITY_MESSAGE),Signal.VIBRATION);eq(defaultSignal(Mode.FOCUS,Kind.MESSAGE),Signal.SILENT);eq(defaultSignal(Mode.REST,Kind.PRIORITY_MESSAGE),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("1","a",Kind.MESSAGE,t,false,false,false),t,true),Signal.VIBRATION);
        eq(p.decide(Mode.EVERYDAY,event("1","a",Kind.MESSAGE,t,false,false,false),t+60000,true),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("2","a",Kind.MESSAGE,t+1000,false,false,false),t+1000,true),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("3","b",Kind.MESSAGE,t+1000,false,false,false),t+1000,true),Signal.VIBRATION);
        eq(p.decide(Mode.EVERYDAY,event("4","a",Kind.PRIORITY_MESSAGE,t+2000,false,false,false),t+2000,true),Signal.SOUND);
        eq(p.decide(Mode.EVERYDAY,event("5","a",Kind.PRIORITY_MESSAGE,t+3000,false,false,false),t+3000,true),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("6","a",Kind.MESSAGE,t+60000,false,false,false),t+60000,true),Signal.VIBRATION);
        eq(p.decide(Mode.EVERYDAY,event("7","c",Kind.MESSAGE,t,false,true,false),t,true),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("8","c",Kind.MESSAGE,t,true,false,false),t,true),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("9","c",Kind.MESSAGE,t,false,false,false),t+120001,true),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("10","c",Kind.MESSAGE,t+1,false,false,false),t,true),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("11","c",Kind.MESSAGE,t,false,false,false),t,false),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("11","c",Kind.MESSAGE,t,false,false,false),t,true),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("12","c",Kind.MESSAGE,t,false,false,true),t,true),Signal.NATIVE);
        eq(p.decide(Mode.REST,event("13","c",Kind.EMERGENCY,t,false,false,false),t,false),Signal.NATIVE);
        eq(p.decide(Mode.EVERYDAY,event("14","c",Kind.MESSAGE,t,false,false,false),t,true),Signal.VIBRATION);
        eq(p.decide(Mode.EVERYDAY,event("15","c",Kind.MESSAGE,t-1,false,false,false),t-1,true),Signal.SILENT);
        eq(p.decide(Mode.EVERYDAY,event("16","c",Kind.MESSAGE,t+60001,false,false,false),t+60001,true),Signal.VIBRATION);
        boolean bad=false;try{event("","",Kind.MESSAGE,t,false,false,false);}catch(IllegalArgumentException e){bad=true;}eq(bad,true);
        // Verify finite cache by exercising more than capacity, then latest event remains deduplicated.
        for(int i=0;i<2200;i++)p.decide(Mode.REST,event("bulk"+i,"",Kind.MESSAGE,t,false,false,false),t,true);
        eq(p.decide(Mode.EVERYDAY,event("bulk2199","",Kind.MESSAGE,t,false,false,false),t,true),Signal.SILENT);
        System.out.println("Attention policy checks passed: "+count);
    }
}
