package org.relay.home;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Explicit, foreground-only audition. No alert delivery or background playback. */
final class SensoryPreview {
    enum Cue {
        MESSAGE("Presence", R.raw.relay_01_message,new long[]{0,85},new int[]{0,110}),
        PRIORITY("Reach",R.raw.relay_02_priority,new long[]{0,85,105,125},new int[]{0,145,0,175}),
        REMINDER("Mark",R.raw.relay_03_reminder,new long[]{0,160},new int[]{0,140}),
        ACTION("Attend",R.raw.relay_05_action_required,new long[]{0,85,105,180},new int[]{0,140,0,165}),
        CALL("Ring",R.raw.relay_04_call,new long[]{0,300,180,300},new int[]{0,180,0,180}),
        ALARM("Rise",R.raw.relay_06_alarm,new long[]{0,250,200,250},new int[]{0,170,0,190});
        final String label;final int sound;final long[] times;final int[] amplitudes;
        Cue(String l,int s,long[] t,int[] a){label=l;sound=s;times=t;amplitudes=a;}
    }
    private final Context context;
    private MediaPlayer player;
    private Vibrator activeVibrator;
    SensoryPreview(Context c){context=c;}
    void stop(){if(player!=null){player.release();player=null;}if(activeVibrator!=null){activeVibrator.cancel();activeVibrator=null;}}
    private boolean allowed(boolean sound){
        NotificationManager n=context.getSystemService(NotificationManager.class);
        AudioManager a=context.getSystemService(AudioManager.class);
        if(n==null||a==null||n.getCurrentInterruptionFilter()!=NotificationManager.INTERRUPTION_FILTER_ALL)return false;
        int r=a.getRingerMode();return sound?r==AudioManager.RINGER_MODE_NORMAL&&a.getStreamVolume(AudioManager.STREAM_NOTIFICATION)>0:r!=AudioManager.RINGER_MODE_SILENT;
    }
    String play(Cue cue,boolean audio){stop();if(!allowed(audio))return "Preview is quiet under the current Android sound or Do Not Disturb settings.";
        try {
            if(audio){player=MediaPlayer.create(context,cue.sound,new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),0);if(player==null)return "Sound preview unavailable.";player.setVolume(.35f,.35f);player.setLooping(false);player.setOnCompletionListener(p->{if(player==p){p.release();player=null;}});player.start();return "Playing a short sound preview.";}
            Vibrator v=context.getSystemService(Vibrator.class);if(v==null||!v.hasVibrator())return "This device does not expose vibration.";
            VibrationEffect effect=v.hasAmplitudeControl()?VibrationEffect.createWaveform(cue.times,cue.amplitudes,-1):VibrationEffect.createWaveform(cue.times,-1);
            activeVibrator=v;v.vibrate(effect,new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build());return "Playing a single vibration preview.";
        }catch(RuntimeException ex){stop();return "Preview unavailable on this device.";}
    }
}
