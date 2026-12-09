package org.relay.test;
import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import java.io.*;
import java.util.*;

public final class DuePendingImportProbe extends DueAlertProbe {
    org.json.JSONObject row(String id,String kind,String when)throws Exception{
        org.json.JSONObject row=new org.json.JSONObject();
        row.put("id",id);row.put("kind",kind);row.put("title","Synthetic import");row.put("body","");
        row.put("when",when);row.put("carrier","");row.put("done",false);return row;
    }
    File backup(String original,org.json.JSONObject... rows)throws Exception{
        org.json.JSONObject json=new org.json.JSONObject(original);
        for(org.json.JSONObject row:rows)json.getJSONArray("entries").put(row);
        File file=File.createTempFile("restore-due-pending-",".json",c.getCacheDir());
        try(FileOutputStream out=new FileOutputStream(file)){out.write(json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        return file;
    }
    void duePendingImportCase() throws Exception {
        final Fixture[] f={null};final String[] original={null};
        checkedMain(()->{f[0]=seed();original[0]=exportCurrent();});
        String imported=UUID.randomUUID().toString(),note=UUID.randomUUID().toString();
        File file=backup(original[0],row(imported,"REMINDER",local(f[0].at)),row(note,"NOTE",""));
        try{
            checkedMain(()->call(activity.getClass(),"onActivityResult",new Class[]{int.class,int.class,Intent.class},
                    activity,27,Activity.RESULT_OK,new Intent().setData(Uri.fromFile(file))));
            android.view.accessibility.AccessibilityNodeInfo button=restoreButton();
            check(p.getLong("pending",-1)==f[0].at&&p.getLong("token",-1)==f[0].token
                &&!p.contains("outbox.v1")&&!p.contains("outbox.batch")&&!p.contains("outbox.created")
                &&p.getString("ledger.v1","").isEmpty()&&notice()==null&&System.currentTimeMillis()>=f[0].at,
                "NOT REACHED: eligible existing due pending generation, not yet reserved");
            check(button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"NOT REACHED: Restore button click");
            waitForIdleSync();
            final String[] after={null};checkedMain(()->after[0]=exportCurrent());
            check(original[0].equals(after[0]),"LOSS/REPLAY: import must defer without mutation");
            check(!p.getBoolean("error",false)&&p.getLong("pending",-1)==f[0].later,"future sentinel/scheduler");
            check(!p.getString("ledger.v1","").contains(imported),"REPLAY: newly imported historical reminder reserved");
            String mark=p.getString("ledger.v1","");
            check(mark.equals(f[0].due+"|"+local(f[0].at)),"LOSS: additive import discarded existing due unreserved generation");
            check(!p.contains("outbox.v1"),"existing obligation not acknowledged");
            awaitNotice(true);
            check(batch()!=null&&"A local alert is due.".contentEquals(notice().getNotification().extras.getCharSequence(Notification.EXTRA_TEXT)),
                "expected one existing occurrence, not imported historical alert");
            String posted=observation();
            dismissImportMessage("A reminder was due. Your import has not started.");
            confirmImport(file);
            dismissImportMessage("New timed items cannot be imported yet. Nothing was added.");
            checkedMain(()->after[0]=exportCurrent());
            check(original[0].equals(after[0]),"REPLAY: mixed timed import must be refused atomically");
            unchanged(f[0],mark,posted);
            File notes=backup(original[0],row(note,"NOTE",""));
            try{
                confirmImport(notes);checkedMain(()->after[0]=exportCurrent());
                check(after[0].contains(note)&&!after[0].contains(imported),"Non-timed import must succeed");
                unchanged(f[0],mark,posted);
                confirmImport(notes);final String importedOnce=after[0];checkedMain(()->after[0]=exportCurrent());
                check(importedOnce.equals(after[0]),"Repeat non-timed import must be no-op");
            }finally{notes.delete();}
            checkedMain(()->{reconcile(true);oldAlarm(f[0]);});
            unchanged(f[0],mark,posted);
            nm.cancel(702);awaitNotice(false);
            checkedMain(()->{reconcile(true);oldAlarm(f[0]);});
            unchanged(f[0],mark,"NONE");
        }finally{file.delete();}
    }
    // Retain raw real-store replay counterexample, but the approved bounded
    // behaviour now requires the historical timed ADD to be rejected at the
    // store boundary, before any mutation. Prove a real non-timed merge still
    // permits original pending recovery at the former boundary.
    void mergeBoundaryRecoveryCase() throws Exception {
        final Fixture[] f={null};String imported=UUID.randomUUID().toString(),note=UUID.randomUUID().toString();
        checkedMain(()->{
            f[0]=seed();String original=exportCurrent();Object store=restoreStore();
            ClassLoader cl=c.getClassLoader();
            Class<?> entry=Class.forName("org.relay.home.OrganiserStore$Entry",true,cl);
            Class<?> kind=Class.forName("org.relay.home.OrganiserStore$Kind",true,cl);
            java.lang.reflect.Constructor<?> ctor=entry.getDeclaredConstructor(String.class,kind,String.class,String.class,String.class,String.class,boolean.class);
            ctor.setAccessible(true);
            Object record=ctor.newInstance(imported,Enum.valueOf((Class)kind,"REMINDER"),"Synthetic historical import","",local(f[0].at),"",false);
            boolean refused=false;
            try{call(store.getClass(),"merge",new Class[]{List.class},store,Collections.singletonList(record));}
            catch(java.lang.reflect.InvocationTargetException ex){
                refused=ex.getCause().getClass().getSimpleName().equals("TimedImportUnavailable");
                if(!refused)throw ex;
            }
            check(refused&&original.equals(exportCurrent()),"REPLAY: historical timed ADD crossed store boundary");
            Object nonTimed=ctor.newInstance(note,Enum.valueOf((Class)kind,"NOTE"),"Synthetic note","","","",false);
            check(((Integer)call(store.getClass(),"merge",new Class[]{List.class},store,Collections.singletonList(nonTimed)))==1,"Non-timed merge must persist");
            check(exportCurrent().contains(note)&&!exportCurrent().contains(imported),"REPLAY: wrong committed rows");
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
        String posted=observation();checkedMain(()->{reconcile(true);oldAlarm(f[0]);});unchanged(f[0],mark,posted);
    }
    @Override void runRestoreCases() {
        super.runRestoreCases();
        restoreTest("additive import preserves existing due unreserved obligation",()->duePendingImportCase());
        restoreTest("merge boundary recovery excludes imported history",()->mergeBoundaryRecoveryCase());
    }
}
