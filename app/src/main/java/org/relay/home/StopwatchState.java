package org.relay.home;
import java.util.Locale;
/** Monotonic session stopwatch, independent of wall-clock changes. */
final class StopwatchState {
    private long elapsed,started=-1;
    boolean running(){return started>=0;}
    long elapsed(long now){return elapsed+(running()?Math.max(0,now-started):0);}
    void toggle(long now){if(running()){elapsed=elapsed(now);started=-1;}else started=now;}
    void reset(){elapsed=0;started=-1;}
    static String format(long ms){long t=Math.max(0,ms)/100;return String.format(Locale.ROOT,"%02d:%02d:%02d.%d",t/36000,(t/600)%60,(t/10)%60,t%10);}
}
