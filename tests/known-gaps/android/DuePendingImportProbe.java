package org.relay.test;
import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import java.io.*;
import java.util.*;

/** Informational known gap: no production hooks or change to reserved-batch acceptance. */
public final class DuePendingImportProbe extends DueAlertProbe {
    void duePendingImportCase() throws Exception {
        final Fixture[] f={null};final String[] original={null};
        checkedMain(()->{f[0]=seed();original[0]=exportCurrent();});
        org.json.JSONObject backup=new org.json.JSONObject(original[0]);
        String imported=UUID.randomUUID().toString();
        org.json.JSONObject row=new org.json.JSONObject();
        row.put("id",imported);row.put("kind","REMINDER");row.put("title","Synthetic historical import");
        row.put("body","");row.put("when",local(f[0].at));row.put("carrier","");row.put("done",false);
        backup.getJSONArray("entries").put(row);
        File file=File.createTempFile("restore-due-pending-", ".json",c.getCacheDir());
        try {
            try(FileOutputStream out=new FileOutputStream(file)){out.write(backup.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            checkedMain(()->call(activity.getClass(),"onActivityResult",new Class[]{int.class,int.class,Intent.class},
                    activity,27,Activity.RESULT_OK,new Intent().setData(Uri.fromFile(file))));
            android.view.accessibility.AccessibilityNodeInfo button=restoreButton();
            check(p.getLong("pending",-1)==f[0].at&&p.getLong("token",-1)==f[0].token
                &&!p.contains("outbox.v1")&&!p.contains("outbox.batch")&&!p.contains("outbox.created")
                &&p.getString("ledger.v1","").isEmpty()&&notice()==null&&System.currentTimeMillis()>=f[0].at,
                "NOT REACHED: eligible existing due pending generation, not yet reserved");
            check(button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"NOT REACHED: Restore button click");
            waitForIdleSync();
            long until=SystemClock.elapsedRealtime()+10000;
            while(SystemClock.elapsedRealtime()<until&&p.getLong("pending",-1)!=f[0].later)SystemClock.sleep(100);
            final String[] after={null};
            checkedMain(()->after[0]=exportCurrent());
            check(after[0].contains(imported),"NOT REACHED: additive import did not commit");
            check(!p.getBoolean("error",false)&&p.getLong("pending",-1)==f[0].later,"future sentinel/scheduler");
            check(!p.getString("ledger.v1","").contains(imported),"REPLAY: newly imported historical reminder reserved");
            String mark=p.getString("ledger.v1","");
            check(mark.equals(f[0].due+"|"+local(f[0].at)),"LOSS: additive import discarded existing due unreserved generation");
            check(!p.contains("outbox.v1"),"existing obligation not acknowledged");
            awaitNotice(true);
            check(batch()!=null&&"A local alert is due.".contentEquals(notice().getNotification().extras.getCharSequence(Notification.EXTRA_TEXT)),
                "expected one existing occurrence, not imported historical alert");
            String posted=observation();
            checkedMain(()->{reconcile(true);oldAlarm(f[0]);});
            unchanged(f[0],mark,posted);
            nm.cancel(702);awaitNotice(false);
            checkedMain(()->{reconcile(true);oldAlarm(f[0]);});
            unchanged(f[0],mark,"NONE");
        } finally {file.delete();}
    }

    // Model a process interruption after the durable organiser merge but before
    // afterRestore. Uses the real store and real reconciliation, no production
    // hook. This is not an observed process death.
    void mergeBoundaryRecoveryCase() throws Exception {
        final Fixture[] f={null};
        final String imported=UUID.randomUUID().toString();
        checkedMain(()->{
            f[0]=seed();
            Object store=restoreStore();
            ClassLoader cl=c.getClassLoader();
            Class<?> entry=Class.forName("org.relay.home.OrganiserStore$Entry",true,cl);
            Class<?> kind=Class.forName("org.relay.home.OrganiserStore$Kind",true,cl);
            java.lang.reflect.Constructor<?> ctor=entry.getDeclaredConstructor(String.class,kind,String.class,String.class,String.class,String.class,boolean.class);
            ctor.setAccessible(true);
            Object record=ctor.newInstance(imported,Enum.valueOf((Class)kind,"REMINDER"),"Synthetic historical import","",local(f[0].at),"",false);
            check(((Integer)call(store.getClass(),"merge",new Class[]{List.class},store,Collections.singletonList(record)))==1,"NOT REACHED: durable additive merge");
            check(exportCurrent().contains(imported),"NOT REACHED: imported record persisted");
            check(p.getLong("pending",-1)==f[0].at&&p.getLong("token",-1)==f[0].token
                &&!p.contains("outbox.v1")&&p.getString("ledger.v1","").isEmpty()&&notice()==null,
                "NOT REACHED: merge boundary with original unreserved generation");
            reconcile(false);
        });
        awaitNotice(true);
        String mark=p.getString("ledger.v1","");
        check(!mark.contains(imported),"REPLAY: recovery after merge reserved newly imported history");
        check(mark.equals(f[0].due+"|"+local(f[0].at)),"LOSS: original due obligation not reserved");
        check(!p.contains("outbox.v1")&&p.getLong("pending",-1)==f[0].later&&!p.getBoolean("error",false),"future sentinel or recovery failed");
        String posted=observation();
        checkedMain(()->{reconcile(true);oldAlarm(f[0]);});
        unchanged(f[0],mark,posted);
    }

    @Override void runRestoreCases() {
        restoreTest("additive import preserves existing due unreserved obligation",()->duePendingImportCase());
        restoreTest("merge boundary recovery excludes imported history",()->mergeBoundaryRecoveryCase());
    }
}
