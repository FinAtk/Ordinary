package org.relay.home;
import android.content.Context;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.*;
/** Live device clock plus stopwatch; no background timer or exact-alarm claim. */
final class ClockScreen {
    static void show(Context c,LinearLayout parent,float scale,StopwatchState state){
        TextClock clock=new TextClock(c);clock.setFormat12Hour("h:mm a");clock.setFormat24Hour("HH:mm");clock.setTextColor(RelayDesign.FG);clock.setTextSize(48*scale);clock.setFontFeatureSettings("tnum");parent.addView(clock);
        TextClock date=new TextClock(c);date.setFormat12Hour("EEEE, d MMMM");date.setFormat24Hour("EEEE, d MMMM");date.setTextColor(RelayDesign.MUTED);date.setTextSize(15*scale);parent.addView(date);
        TextView heading=new TextView(c);heading.setText("Stopwatch");heading.setTextColor(RelayDesign.FG);heading.setTextSize(20*scale);heading.setPadding(0,RelayUi.dp(c,24),0,RelayUi.dp(c,8));parent.addView(heading);
        TextView display=new TextView(c){
            final Runnable tick=new Runnable(){public void run(){setText(StopwatchState.format(state.elapsed(SystemClock.elapsedRealtime())));if(isAttachedToWindow()&&state.running())postDelayed(this,100);}};
            @Override protected void onAttachedToWindow(){super.onAttachedToWindow();tick.run();}
            @Override protected void onDetachedFromWindow(){removeCallbacks(tick);super.onDetachedFromWindow();}
            @Override public void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(tick!=null){removeCallbacks(tick);if(visibility==VISIBLE&&isAttachedToWindow())tick.run();}}
        };
        display.setText(StopwatchState.format(state.elapsed(SystemClock.elapsedRealtime())));display.setTextColor(RelayDesign.FG);display.setTextSize(31*scale);display.setGravity(Gravity.CENTER);display.setFontFeatureSettings("tnum");display.setPadding(0,RelayUi.dp(c,16),0,RelayUi.dp(c,16));display.setBackground(RelayUi.surface(c,RelayDesign.SURFACE));parent.addView(display);
        LinearLayout buttons=new LinearLayout(c);TextView start=new TextView(c),reset=new TextView(c);
        start.setText(state.running()?"Pause":"Start");reset.setText("Reset");
        for(TextView b:new TextView[]{start,reset}){b.setGravity(Gravity.CENTER);b.setTextSize(17*scale);b.setTextColor(b==start?RelayDesign.BG:RelayDesign.FG);RelayUi.action(b,null);RelayUi.materialKey(b,b==start);LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,RelayUi.dp(c,56),1);params.setMargins(RelayUi.dp(c,3),RelayUi.dp(c,8),RelayUi.dp(c,3),RelayUi.dp(c,8));buttons.addView(b,params);}
        parent.addView(buttons);
        // Reattach the display to restart its single foreground refresh callback.
        Runnable refresh=()->{int index=parent.indexOfChild(display);parent.removeView(display);parent.addView(display,index);};
        start.setOnClickListener(v->{state.toggle(SystemClock.elapsedRealtime());start.setText(state.running()?"Pause":"Start");refresh.run();});
        reset.setOnClickListener(v->{state.reset();start.setText("Start");refresh.run();});
    }
    private ClockScreen(){}
}
