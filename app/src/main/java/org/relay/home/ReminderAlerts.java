package org.relay.home;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.net.Uri;
import java.time.*;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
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
    private static OrganiserStore.Snapshot records(Context c)throws java.io.IOException{return new OrganiserStore(new java.io.File(c.getFilesDir(),"organiser/entries.properties")).snapshot();}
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
    private static final String MARKS="ledger.v1", OUTBOX="outbox.v1", BATCH="outbox.batch", CREATED="outbox.created", MARKER="org.relay.home.alertBatch";
    private static void commit(SharedPreferences.Editor edit){
        if(!edit.commit())throw new IllegalStateException("Alarm state unavailable");
    }
    private static SharedPreferences.Editor clearOutbox(SharedPreferences.Editor edit){
        return edit.remove(OUTBOX).remove(BATCH).remove(CREATED);
    }
    private static Map<String,LocalDateTime> marks(SharedPreferences p){
        return ReminderPlan.Ledger.decode(p.getString(MARKS,""));
    }
    static LocalDateTime watermark(Context c,String id){
        return marks(state(c)).get(id);
    }
    /** The store snapshot must come from a successful read. Delete orphaned
     * watermarks and corresponding pending occurrences in one state commit,
     * even when alerts are off or permission is denied. Never prune by time.
     */
    private static void prune(Context c,OrganiserStore.Snapshot snapshot){
        if(!snapshot.verified)return;
        SharedPreferences p=state(c);
        Map<String,LocalDateTime> before=marks(p);
        Map<String,LocalDateTime> retained=ReminderPlan.Ledger.pruneVerified(before,snapshot);
        SharedPreferences.Editor edit=p.edit();
        boolean changed=!before.equals(retained);
        if(changed)edit.putString(MARKS,ReminderPlan.Ledger.encode(retained));
        if(p.contains(OUTBOX)){
            Map<String,LocalDateTime> pending=ReminderPlan.Ledger.decode(p.getString(OUTBOX,""));
            Map<String,LocalDateTime> remaining=ReminderPlan.Ledger.pruneVerified(pending,snapshot);
            if(!pending.equals(remaining)){
                if(remaining.isEmpty())clearOutbox(edit);
                else edit.putString(OUTBOX,ReminderPlan.Ledger.encode(remaining));
                changed=true;
            }
        }
        if(changed)commit(edit);
    }
    /** Called after the record store has durably removed the record. If killed
     * before this runs, the next reconciliation prunes from the store snapshot.
     */
    static boolean recordRemoved(Context c){
        try{prune(c,records(c));return true;}
        catch(Exception ex){state(c).edit().putBoolean("error",true).apply();return false;}
    }
    private static void cancel(Context c,boolean clearNotice){
        SharedPreferences p=state(c);AlarmManager a=c.getSystemService(AlarmManager.class);
        cancelScheduled(c,a,p.getLong(TOKEN,0));
        SharedPreferences.Editor edit=p.edit().remove(PENDING).remove("scheduledMode").putLong(TOKEN,p.getLong(TOKEN,0)+1);
        if(clearNotice)clearOutbox(edit);
        commit(edit);
        if(clearNotice&&manager(c)!=null)manager(c).cancel(NOTICE);
    }
    /** Atomically reserve all due occurrences AND their retryable notification before
     * consuming the alarm generation. A killed process leaves either the original
     * pending alarm or a durable outbox, never a consumed, unrecorded delivery. */
    private static void stage(Context c,List<OrganiserStore.Entry> all,Set<String> enabled,long expected,long now){
        SharedPreferences p=state(c);
        if(p.contains(OUTBOX))throw new IllegalStateException("Unfinished delivery");
        long token=p.getLong(TOKEN,0);
        Map<String,LocalDateTime> previous=marks(p);
        Map<String,LocalDateTime> due=ReminderPlan.dueOccurrences(all,ZoneId.systemDefault(),expected,now,enabled,previous);
        SharedPreferences.Editor edit=p.edit().remove(PENDING).remove("scheduledMode").putLong(TOKEN,token+1);
        if(!due.isEmpty()){
            edit.putString(MARKS,ReminderPlan.Ledger.encode(ReminderPlan.Ledger.advance(previous,due)))
                .putString(OUTBOX,ReminderPlan.Ledger.encode(due))
                .putString(BATCH,UUID.randomUUID().toString()).putLong(CREATED,now);
        }
        commit(edit);
        cancelScheduled(c,c.getSystemService(AlarmManager.class),token);
    }
    /** A fixed notification ID, durable batch marker and active-notification lookup
     * make retry idempotent while the original notice remains active. Android's
     * notification service is not part of our local transaction. */
    // True means submission or matching active-batch acknowledgement occurred,
    // not merely that an expired/ineligible reservation was cleared.
    private static boolean recover(Context c,List<OrganiserStore.Entry> all,Set<String> enabled,long now){
        SharedPreferences p=state(c);
        if(!p.contains(OUTBOX))return false;
        String batch=p.getString(BATCH,"");
        if(!UUID.fromString(batch).toString().equals(batch)||!p.contains(CREATED))throw new IllegalStateException("Invalid alert outbox");
        Map<String,LocalDateTime> due=ReminderPlan.Ledger.decode(p.getString(OUTBOX,""));
        if(due.isEmpty())throw new IllegalStateException("Empty alert outbox");
        Map<String,LocalDateTime> recorded=marks(p);
        for(Map.Entry<String,LocalDateTime> entry:due.entrySet()){
            LocalDateTime mark=recorded.get(entry.getKey());
            if(mark==null||mark.isBefore(entry.getValue()))throw new IllegalStateException("Unreserved alert outbox");
        }
        NotificationManager nm=manager(c);
        if(nm==null)throw new IllegalStateException("Notification service unavailable");
        for(StatusBarNotification active:nm.getActiveNotifications()){
            if(active.getId()==NOTICE&&batch.equals(active.getNotification().extras.getString(MARKER))){
                commit(clearOutbox(p.edit()));return true;
            }
        }
        long created=p.getLong(CREATED,0);
        int count=0;
        for(OrganiserStore.Entry entry:all){
            LocalDateTime occurrence=due.get(entry.id);
            if(occurrence!=null&&ReminderPlan.Ledger.stillEligible(entry,occurrence,enabled))count++;
        }
        // Already-reserved batches can be recovered after a clock rollback. Expired,
        // disabled, edited or deleted occurrences are discarded, but marks remain.
        if(count==0||now-created>ReminderPlan.MAX_LATE){commit(clearOutbox(p.edit()));return false;}
        Intent open=new Intent(c,HomeActivity.class).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content=PendingIntent.getActivity(c,NOTICE,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Bundle extras=new Bundle();extras.putString(MARKER,batch);
        Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Ordinary reminders").setContentText(count==1?"A local alert is due.":"Local alerts are due.")
            .setContentIntent(content).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true).addExtras(extras).build();
        nm.notify(NOTICE,n);
        // Acknowledge only after submission; if interrupted, next launch checks
        // the active batch before retrying. Never claim the user saw the notice.
        commit(clearOutbox(p.edit()));return true;
    }
    static void reconcile(Context c,boolean reset){reconcileSubmission(c,reset);}
    private static boolean reconcileSubmission(Context c,boolean reset){
        SharedPreferences p=state(c);
        try{
            OrganiserStore.Snapshot snapshot=records(c);
            List<OrganiserStore.Entry> all=snapshot.entries;
            prune(c,snapshot);
            if(!settings(c).getBoolean(ENABLED,false)){cancel(c,true);return false;}
            channel(c);
            if(!allowed(c)){cancel(c,true);return false;}
            Set<String> enabled=eventAlerts(c);
            long now=System.currentTimeMillis();
            boolean submitted=recover(c,all,enabled,now);
            long pending=p.getLong(PENDING,ReminderPlan.NONE);
            // Recover a due alarm if the process died before staging the batch.
            if(pending!=ReminderPlan.NONE&&pending<=now){
                stage(c,all,enabled,pending,now);
                submitted=recover(c,all,enabled,now)||submitted;
            }
            // Reset may replace the alarm, but must not erase a due obligation before staging it.
            if(reset)cancel(c,false);
            long at=ReminderPlan.next(all,ZoneId.systemDefault(),now,ReminderPlan.NONE,enabled,marks(p));
            if(at==ReminderPlan.NONE){cancel(c,false);commit(p.edit().putBoolean("error",false));return submitted;}
            AlarmManager a=c.getSystemService(AlarmManager.class);if(a==null)throw new IllegalStateException("Alarm service unavailable");
            long previous=p.getLong(TOKEN,0),token=previous+1;
            // Record new generation first; an old callback can no longer stage it.
            commit(p.edit().putLong(PENDING,at).putLong(TOKEN,token).putBoolean("error",false));
            cancelScheduled(c,a,previous);
            long trigger=Math.max(System.currentTimeMillis()+1000L,at);
            PendingIntent operation=intent(c,token);
            boolean precise=mode(c)==ReminderPlan.Mode.PRECISE,fallback=false;
            if(precise){
                try{a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trigger,operation);}
                catch(SecurityException denied){fallback=true;a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trigger,operation);}
            }else a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,trigger,operation);
            p.edit().putBoolean("fallback",fallback).putString("scheduledMode",precise&&!fallback?"precise":"approximate").apply();
            return submitted;
        }catch(Exception ex){
            // Preserve pending/ledger/outbox for the next permitted reconciliation.
            // Core launcher and record storage must survive scheduler failure.
            p.edit().putBoolean("error",true).apply();return false;
        }
    }
    static void fire(Context c,long token){
        SharedPreferences p=state(c);
        if(token!=p.getLong(TOKEN,-1))return;
        reconcile(c,false);
    }
    enum ImportReadiness { READY, DEFERRED, REVIEWED, PENDING, UNAVAILABLE }
    /** Import confirmation and receiver both run on the app main thread.
     * Never reset a generation for a non-timed import. If an eligible old
     * obligation is already due, use ordinary recovery and defer mutation.
     * A due occurrence crossing a non-timed write still belongs to the same
     * pending generation, which the normal receiver/reconcile will handle. */
    static ImportReadiness beforeImport(Context c){
        SharedPreferences p=state(c);
        try{
            OrganiserStore.Snapshot snapshot=records(c);
            long now=System.currentTimeMillis(),pending=p.getLong(PENDING,ReminderPlan.NONE);
            boolean enabled=settings(c).getBoolean(ENABLED,false);
            boolean reserved=p.contains(OUTBOX)||p.contains(BATCH)||p.contains(CREATED);
            boolean due=enabled&&pending!=ReminderPlan.NONE&&pending<=now
                &&!ReminderPlan.dueOccurrences(snapshot.entries,ZoneId.systemDefault(),pending,now,eventAlerts(c),marks(p)).isEmpty();
            if(!reserved&&!due)return ImportReadiness.READY;
            // Do not use a permission-blocked reconciliation to clear a
            // reservation just to make the import possible.
            channel(c);
            if(!enabled||!allowed(c)||!snapshot.verified)return ImportReadiness.PENDING;
            if(reserved&&!p.contains(OUTBOX))return ImportReadiness.PENDING;
            boolean submitted=reconcileSubmission(c,false);
            if(p.getBoolean("error",false)||p.contains(OUTBOX)||p.contains(BATCH)||p.contains(CREATED))
                return ImportReadiness.PENDING;
            return submitted?ImportReadiness.DEFERRED:ImportReadiness.REVIEWED;
        }catch(Exception ex){return ImportReadiness.UNAVAILABLE;}
    }
    private ReminderAlerts(){}
}
