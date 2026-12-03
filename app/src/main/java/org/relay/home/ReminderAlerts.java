package org.relay.home;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.net.Uri;
import java.time.ZoneId;
import java.util.*;
/** One opt-in exact or approximate alarm for the next eligible reminder. All notification content is generic. */
final class ReminderAlerts {
    static final String CHANNEL="ordinary_reminders_v1", ENABLED="reminders.enabled", PRECISE="reminders.precise", EVENT_ALERTS="reminders.localEvents";
    static final String FIRE="org.relay.home.REMINDER_FIRE";
    private static final String PENDING="pending",TOKEN="token";
    private static final int REQUEST=701, NOTICE=702;
    static SharedPreferences settings(Context c){return c.getSharedPreferences("relay",Context.MODE_PRIVATE);}
    private static SharedPreferences state(Context c){return c.getSharedPreferences("ordinary_reminder_alarm",Context.MODE_PRIVATE);}
    private static NotificationManager manager(Context c){return c.getSystemService(NotificationManager.class);}
    static void channel(Context c){NotificationManager n=manager(c);if(n!=null){NotificationChannel ch=new NotificationChannel(CHANNEL,"Ordinary reminders",NotificationManager.IMPORTANCE_LOW);ch.setDescription("Optional local reminders; no full-screen alerts");ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);n.createNotificationChannel(ch);}}
    static boolean allowed(Context c){
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false;
        NotificationManager n=manager(c);if(n==null||!n.areNotificationsEnabled())return false;
        NotificationChannel ch=n.getNotificationChannel(CHANNEL);return ch!=null&&ch.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static boolean exactAllowed(Context c){
        AlarmManager a=c.getSystemService(AlarmManager.class);
        return a!=null&&(Build.VERSION.SDK_INT<31||a.canScheduleExactAlarms());
    }
    static Set<String> eventAlerts(Context c){
        return new HashSet<>(settings(c).getStringSet(EVENT_ALERTS,Collections.emptySet()));
    }
    static boolean setEventAlert(Context c,String id,boolean enabled){
        Set<String> ids=eventAlerts(c);
        if(enabled)ids.add(id);else ids.remove(id);
        return settings(c).edit().putStringSet(EVENT_ALERTS,ids).commit();
    }
    static ReminderPlan.Mode mode(Context c){
        return ReminderPlan.mode(settings(c).getBoolean(ENABLED,false),allowed(c),settings(c).getBoolean(PRECISE,false),exactAllowed(c));
    }
    static String status(Context c){
        if(!settings(c).getBoolean(ENABLED,false))return "Off · Local records only";
        if(!allowed(c))return "Blocked by Android notification settings";
        if(state(c).getBoolean("error",false))return "Scheduling unavailable · Review local reminders";
        if(mode(c)==ReminderPlan.Mode.PRECISE&&!state(c).getBoolean("fallback",false))return "On · Precise timing requested";
        return settings(c).getBoolean(PRECISE,false)?"On · Approximate (precise access unavailable)":"On · Approximate delivery";
    }
    private static List<OrganiserStore.Entry> records(Context c)throws java.io.IOException{return new OrganiserStore(new java.io.File(c.getFilesDir(),"organiser/entries.properties")).list();}
    private static Intent alarmIntent(Context c,long token){
        return new Intent(c,ReminderReceiver.class).setAction(FIRE)
            .setData(Uri.parse("ordinary-reminder://alarm/"+token)).putExtra(TOKEN,token);
    }
    private static PendingIntent intent(Context c,long token){
        return PendingIntent.getBroadcast(c,REQUEST,alarmIntent(c,token),PendingIntent.FLAG_IMMUTABLE);
    }
    private static void cancelOperation(Context c,AlarmManager a,Intent i){
        PendingIntent previous=PendingIntent.getBroadcast(c,REQUEST,i,PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
        if(previous!=null){if(a!=null)a.cancel(previous);previous.cancel();}
    }
    private static void cancelScheduled(Context c,AlarmManager a,long token){
        cancelOperation(c,a,alarmIntent(c,token));
        // Older builds had one PendingIntent without a data URI. Cancel it on upgrade.
        cancelOperation(c,a,new Intent(c,ReminderReceiver.class).setAction(FIRE));
    }
    private static void cancel(Context c,boolean clearNotice){
        SharedPreferences p=state(c);AlarmManager a=c.getSystemService(AlarmManager.class);
        cancelScheduled(c,a,p.getLong(TOKEN,0));
        p.edit().remove(PENDING).remove("scheduledMode").putLong(TOKEN,p.getLong(TOKEN,0)+1).commit();
        if(clearNotice&&manager(c)!=null)manager(c).cancel(NOTICE);
    }
    static void reconcile(Context c,boolean reset){
        SharedPreferences p=state(c);
        try{
            if(!settings(c).getBoolean(ENABLED,false)){cancel(c,true);return;}
            channel(c);
            if(!allowed(c)){cancel(c,true);return;}
            if(reset)cancel(c,false);
            long now=System.currentTimeMillis(),at=ReminderPlan.next(records(c),ZoneId.systemDefault(),now,p.getLong(PENDING,ReminderPlan.NONE),eventAlerts(c));
            if(at==ReminderPlan.NONE){cancel(c,false);p.edit().putBoolean("error",false).apply();return;}
            AlarmManager a=c.getSystemService(AlarmManager.class);if(a==null)throw new IllegalStateException("Alarm service unavailable");
            long previous=p.getLong(TOKEN,0),token=previous+1;
            cancelScheduled(c,a,previous);
            if(!p.edit().putLong(PENDING,at).putLong(TOKEN,token).putBoolean("error",false).commit())throw new IllegalStateException("Alarm state unavailable");
            long trigger=Math.max(now+1000L,at);
            PendingIntent operation=intent(c,token);
            boolean precise=mode(c)==ReminderPlan.Mode.PRECISE;
            boolean fallback=false;
            if(precise){
                try{a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trigger,operation);}
                catch(SecurityException denied){fallback=true;a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trigger,operation);}
            }else a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trigger,operation);
            p.edit().putBoolean("fallback",fallback).putString("scheduledMode",precise&&!fallback?"precise":"approximate").apply();
        }catch(Exception ex){cancel(c,false);p.edit().putBoolean("error",true).apply();}
    }
    static void fire(Context c,long token){
        SharedPreferences p=state(c);
        if(token!=p.getLong(TOKEN,-1))return;
        long expected=p.getLong(PENDING,ReminderPlan.NONE),now=System.currentTimeMillis();
        if(expected==ReminderPlan.NONE)return;
        if(now<expected){reconcile(c,false);return;}
        try{
            int count=ReminderPlan.due(records(c),ZoneId.systemDefault(),expected,now,eventAlerts(c));
            if(!p.edit().remove(PENDING).remove("scheduledMode").putLong(TOKEN,token+1).commit())return;
            cancelScheduled(c,c.getSystemService(AlarmManager.class),token);
            if(count>0&&settings(c).getBoolean(ENABLED,false)&&allowed(c)){
                Intent open=new Intent(c,HomeActivity.class).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PendingIntent content=PendingIntent.getActivity(c,NOTICE,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Ordinary reminders").setContentText(count==1?"A local alert is due.":"Local alerts are due.").setContentIntent(content).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true).build();
                manager(c).notify(NOTICE,n);
            }
        }catch(Exception ex){p.edit().remove(PENDING).putBoolean("error",true).apply();}
        finally{reconcile(c,false);}
    }
    private ReminderAlerts(){}
}
