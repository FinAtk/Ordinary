package org.relay.test;
import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import android.service.notification.StatusBarNotification;
import java.io.*;
import java.lang.reflect.*;
import java.time.*;
import java.util.*;

public class DueAlertProbe extends Instrumentation {
    Context c; Class<?> alerts; SharedPreferences p,settings; NotificationManager nm; Activity activity;
    final List<String> failed=new ArrayList<>(),passed=new ArrayList<>();
    long seq=90000;
    String scenario="regression";
    int restoreCaseIndex=-1,restoreCaseSeen=0;
    final List<String> diagnostics=new ArrayList<>();
    @Override public void onCreate(Bundle args){
        super.onCreate(args);
        if(args!=null){
            scenario=args.getString("scenario","regression");
            restoreCaseIndex=Integer.parseInt(args.getString("restore_case_index","-1"));
        }
        start();
    }
    static void check(boolean yes,String why){if(!yes)throw new AssertionError(why);}
    Object call(Class<?> cls,String name,Class<?>[] sig,Object instance,Object... args)throws Exception{
        Method m=cls.getDeclaredMethod(name,sig);m.setAccessible(true);return m.invoke(instance,args);
    }
    void reconcile(boolean reset)throws Exception{call(alerts,"reconcile",new Class[]{Context.class,boolean.class},null,c,reset);}
    void main(Runnable r){runOnMainSync(r);}
    String local(long millis){return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis),ZoneId.systemDefault()).toString();}
    StatusBarNotification notice(){
        StatusBarNotification found=null;
        for(StatusBarNotification n:nm.getActiveNotifications())if(n.getId()==702){
            check(found==null,"more than one active reminder notice");found=n;
        }
        return found;
    }
    String batch(){
        StatusBarNotification n=notice();
        return n==null?null:n.getNotification().extras.getString("org.relay.home.alertBatch");
    }
    void awaitNotice(boolean present){
        long until=SystemClock.elapsedRealtime()+10000;
        while((notice()!=null)!=present && SystemClock.elapsedRealtime()<until)SystemClock.sleep(100);
        check((notice()!=null)==present,present?"notification not observable":"stale notice");
    }
    String observation(){
        StatusBarNotification n=notice();
        return n==null?"NONE":n.getNotification().extras.getString("org.relay.home.alertBatch")+" "+n.getPostTime();
    }
    void boot()throws Exception{
        BroadcastReceiver r=(BroadcastReceiver)Class.forName("org.relay.home.ReminderReceiver",true,c.getClassLoader()).getConstructor().newInstance();
        r.onReceive(c,new Intent(Intent.ACTION_BOOT_COMPLETED));
    }
    void oldAlarm(Fixture f)throws Exception{
        BroadcastReceiver r=(BroadcastReceiver)Class.forName("org.relay.home.ReminderReceiver",true,c.getClassLoader()).getConstructor().newInstance();
        r.onReceive(c,new Intent("org.relay.home.REMINDER_FIRE").setData(Uri.parse("ordinary-reminder://alarm/"+f.token)).putExtra("token",f.token));
    }
    static final class Fixture {String due,event;long at,later,token;Fixture(String d,String e,long a,long l,long t){due=d;event=e;at=a;later=l;token=t;}}
    Fixture seed()throws Exception{
        settings.edit().putBoolean("reminders.enabled",false).commit();reconcile(false);
        nm.cancel(702);
        // NotificationManager cancellation is asynchronous on some emulator images.
        awaitNotice(false);
        long now=System.currentTimeMillis(),at=(now/1000-10)*1000,later=at+900000,token=++seq;
        String due=UUID.randomUUID().toString(),event=UUID.randomUUID().toString(),future=UUID.randomUUID().toString();
        File f=new File(c.getFilesDir(),"organiser/entries.properties");f.getParentFile().mkdirs();
        ClassLoader cl=c.getClassLoader();
        Class<?> store=Class.forName("org.relay.home.OrganiserStore",true,cl),entry=Class.forName("org.relay.home.OrganiserStore$Entry",true,cl),kind=Class.forName("org.relay.home.OrganiserStore$Kind",true,cl);
        Constructor<?> sc=store.getDeclaredConstructor(File.class),ec=entry.getDeclaredConstructor(String.class,kind,String.class,String.class,String.class,String.class,boolean.class);
        sc.setAccessible(true);ec.setAccessible(true);
        if(f.exists())check(f.delete(),"fixture store reset");
        Object st=sc.newInstance(f);
        for(String[] row:new String[][]{{due,"REMINDER",local(at)},{event,"EVENT",local(later+60000)},{future,"REMINDER",local(later)}}){
            Object en=ec.newInstance(row[0],Enum.valueOf((Class)kind,row[1]),"Synthetic "+row[1],"",row[2],"",false);
            call(store,"put",new Class[]{entry},st,en);
        }
        check(settings.edit().putBoolean("reminders.enabled",true).putBoolean("reminders.precise",true).remove("reminders.localEvents").commit(),"settings seed");
        check(p.edit().clear().putLong("pending",at).putLong("token",token).putString("scheduledMode","precise").commit(),"pending seed");
        // Represents crash after durable registration state commit but before OS registration.
        Intent operation=new Intent().setClassName(c,"org.relay.home.ReminderReceiver").setAction("org.relay.home.REMINDER_FIRE").setData(Uri.parse("ordinary-reminder://alarm/"+token));
        check(PendingIntent.getBroadcast(c,701,operation,PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE)==null,"fixture unexpectedly registered");
        check(batch()==null,"stale notice");
        return new Fixture(due,event,at,later,token);
    }
    String delivered(Fixture f){
        check(!p.getBoolean("error",false),"scheduler error");
        check(p.getLong("pending",-1)==f.later,"future sentinel missing");
        String mark=p.getString("ledger.v1","");
        // Preserve the original loss assertion; only wait for visibility once the durable mark exists.
        check(mark.contains(f.due+"|"+local(f.at))&&!p.contains("outbox.v1"),"LOSS: eligible due occurrence not submitted/reserved");
        awaitNotice(true);
        check(batch()!=null,"LOSS: eligible due occurrence not submitted/reserved");
        return mark;
    }
    void unchanged(Fixture f,String mark,String posted){
        check(!p.getBoolean("error",false)&&p.getLong("pending",-1)==f.later,"scheduler or future sentinel changed");
        check(mark.equals(p.getString("ledger.v1",""))&&posted.equals(observation())&&!p.contains("outbox.v1"),"duplicate or changed watermark after reset/stale callback");
    }
    void verify(Fixture f)throws Exception{
        String mark=delivered(f),posted=observation();
        reconcile(true);
        oldAlarm(f);
        unchanged(f,mark,posted);
    }
    interface Case {void run()throws Exception;}
    void test(String name,Case x){
        final Throwable[] error={null};
        main(()->{try{x.run();}catch(Throwable e){error[0]=e;}});
        if(error[0]==null){passed.add(name);System.out.println("PASS "+name);}
        else {failed.add(name+": "+error[0]);System.out.println("FAIL "+name+": "+error[0]);error[0].printStackTrace();}
    }

    // Exercise the current organiser import confirmation on the real Activity.
    // Seed the exact durable stage state via the production stage method; this
    // models an interruption before notify(), not an observed process death.
    Object restoreStore() throws Exception {
        Class<?> type=Class.forName("org.relay.home.OrganiserStore",true,c.getClassLoader());
        Constructor<?> ctor=type.getDeclaredConstructor(File.class);
        ctor.setAccessible(true);
        return ctor.newInstance(new File(c.getFilesDir(),"organiser/entries.properties"));
    }
    void checkedMain(Case task) throws Exception {
        final Throwable[] error={null};
        main(()->{try{task.run();}catch(Throwable e){error[0]=e;}});
        if(error[0]!=null)throw new AssertionError("main-thread fixture/action",error[0]);
    }
    String exportCurrent() throws Exception {
        Object store=restoreStore();
        return (String)call(store.getClass(),"exportJson",new Class[]{},store);
    }
    void stageRestore(Fixture f) throws Exception {
        Object store=restoreStore();
        List<?> entries=(List<?>)call(store.getClass(),"list",new Class[]{},store);
        call(alerts,"stage",new Class[]{Context.class,List.class,Set.class,long.class,long.class},
             null,c,entries,Collections.emptySet(),f.at,System.currentTimeMillis());
        check(p.contains("outbox.v1")&&p.contains("outbox.batch")&&p.contains("outbox.created"),"NOT REACHED: durable reservation");
        check(p.getString("outbox.v1","").equals(f.due+"|"+local(f.at)),"NOT REACHED: exact reserved occurrence");
        check(p.getString("ledger.v1","").equals(p.getString("outbox.v1","")),"NOT REACHED: ledger reservation");
        check(!p.contains("pending")&&notice()==null,"NOT REACHED: unsubmitted batch");
    }
    android.view.accessibility.AccessibilityNodeInfo restoreButton() {
        long until=SystemClock.elapsedRealtime()+10000;
        while(SystemClock.elapsedRealtime()<until) {
            android.view.accessibility.AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
            if(root!=null) {
                boolean title=!root.findAccessibilityNodeInfosByText("Restore organiser data").isEmpty();
                if(title) for(android.view.accessibility.AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText("Restore"))
                    if(node.isVisibleToUser()&&node.isClickable()&&"Restore".equalsIgnoreCase(String.valueOf(node.getText())))return node;
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("NOT REACHED: actual restore confirmation");
    }
    void dismissImportMessage(String expected) {
        long until=SystemClock.elapsedRealtime()+10000;
        while(SystemClock.elapsedRealtime()<until){
            android.view.accessibility.AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
            if(root!=null&&!root.findAccessibilityNodeInfosByText(expected).isEmpty()){
                for(android.view.accessibility.AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText("OK"))
                    if(node.isVisibleToUser()&&node.isClickable()&&"OK".equalsIgnoreCase(String.valueOf(node.getText()))){
                        check(node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"dismiss import message");waitForIdleSync();return;
                    }
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("Expected explicit import message: "+expected);
    }
    void confirmImport(File file)throws Exception{
        checkedMain(()->call(activity.getClass(),"onActivityResult",new Class[]{int.class,int.class,Intent.class},
                activity,27,Activity.RESULT_OK,new Intent().setData(Uri.fromFile(file))));
        check(restoreButton().performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"NOT REACHED: Restore button click");
        waitForIdleSync();
    }
    void restoreCase(boolean additive, boolean alreadyPosted) throws Exception {
        final Fixture[] f={null}; final String[] original={null},reserved={null},mark={null},posted={null},newId={null};
        checkedMain(()->{
            f[0]=seed();
            stageRestore(f[0]);
            original[0]=exportCurrent();
            reserved[0]=p.getString("outbox.batch","");
            mark[0]=p.getString("ledger.v1","");
        });
        if(alreadyPosted) {
            // Recreate the acknowledged-vs-active interruption window without a
            // production hook; the actual recover() posts the original batch.
            final Map<String,?> before=new HashMap<>(p.getAll());
            checkedMain(()->reconcile(false));
            awaitNotice(true);
            check(reserved[0].equals(batch()),"NOT REACHED: positive active batch");
            posted[0]=observation();
            checkedMain(()->check(p.edit().putString("outbox.v1",(String)before.get("outbox.v1"))
                .putString("outbox.batch",reserved[0]).putLong("outbox.created",(Long)before.get("outbox.created")).commit(),"active-batch reservation seed"));
        }
        org.json.JSONObject backup=new org.json.JSONObject(original[0]);
        if(additive) {
            newId[0]=UUID.randomUUID().toString();
            org.json.JSONObject row=new org.json.JSONObject();
            row.put("id",newId[0]);row.put("kind","NOTE");row.put("title","Synthetic imported note");
            row.put("body","");row.put("when","");row.put("carrier","");row.put("done",false);
            backup.getJSONArray("entries").put(row);
        }
        File file=File.createTempFile("restore-outbox-", ".json",c.getCacheDir());
        try {
            try(FileOutputStream out=new FileOutputStream(file)){out.write(backup.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            checkedMain(()->call(activity.getClass(),"onActivityResult",new Class[]{int.class,int.class,Intent.class},
                    activity,27,Activity.RESULT_OK,new Intent().setData(Uri.fromFile(file))));
            android.view.accessibility.AccessibilityNodeInfo button=restoreButton();
            check(reserved[0].equals(p.getString("outbox.batch",""))&&mark[0].equals(p.getString("ledger.v1",""))
                &&(alreadyPosted?posted[0].equals(observation()):notice()==null),"NOT REACHED: reservation survived until confirmation");
            check(button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"NOT REACHED: Restore button click");
            // Wait for the real merge and callback, not simply a rendered dialog.
            waitForIdleSync();
            long until=SystemClock.elapsedRealtime()+10000;
            while(SystemClock.elapsedRealtime()<until){
                if(!p.contains("outbox.v1")&&p.getLong("pending",-1)==f[0].later)break;
                SystemClock.sleep(100);
            }
            final String[] after={null};
            checkedMain(()->after[0]=exportCurrent());
            check(original[0].equals(after[0]),"Reserved alert must defer without adding data");
            dismissImportMessage("A reminder was due. Your import has not started.");
            if(additive){
                confirmImport(file);
                checkedMain(()->after[0]=exportCurrent());
                check(after[0].contains(newId[0]),"Non-timed retry must import");
            }
            check(p.getLong("pending",-1)==f[0].later&&!p.getBoolean("error",false),"future sentinel/scheduler");
            check(mark[0].equals(p.getString("ledger.v1",""))&&!p.contains("outbox.v1")
                &&!p.contains("outbox.batch")&&!p.contains("outbox.created"),"ledger/outbox semantics changed");
            until=SystemClock.elapsedRealtime()+10000;
            while(notice()==null&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(100);
            check(reserved[0].equals(batch()),"LOSS: current import discarded reserved unsubmitted batch");
            String delivered=observation();
            if(alreadyPosted)check(posted[0].equals(delivered),"duplicate submission of already-active batch");
            checkedMain(()->{reconcile(true);oldAlarm(f[0]);});
            unchanged(f[0],mark[0],delivered);
            nm.cancel(702);awaitNotice(false);
            checkedMain(()->{reconcile(true);oldAlarm(f[0]);});
            unchanged(f[0],mark[0],"NONE");
        } finally {file.delete();}
    }
    // A fresh instrumentation invocation may select exactly one case.
    // Every case is still mandatory in the shell runner; this avoids a failed
    // dialog leaving the next case under an unrelated window or lifecycle.
    void restoreTest(String name,Case task) {
        int index=restoreCaseSeen++;
        if(restoreCaseIndex>=0&&restoreCaseIndex!=index)return;
        try{awaitRestoreForeground();task.run();passed.add(name);System.out.println("PASS "+name);}
        catch(Throwable ex){
            failed.add(name+": "+ex);
            diagnostics.add("FAILED CASE "+index+" "+name+" | "+restoreEvidence());
            java.io.StringWriter trace=new java.io.StringWriter();
            ex.printStackTrace(new java.io.PrintWriter(trace));
            diagnostics.add(trace.toString());
            System.out.println("FAIL "+name+": "+ex);ex.printStackTrace();
        }
    }
    void awaitRestoreForeground() throws Exception {
        // Establish a resumed, focused Activity before planting a due or
        // reserved fixture. A late initial onResume can otherwise legitimately
        // recover that fixture before the confirmation is reached.
        long until=SystemClock.elapsedRealtime()+10000;
        do{
            waitForIdleSync();
            final boolean[] focused={false};
            checkedMain(()->focused[0]=!activity.isFinishing()&&!activity.isDestroyed()&&activity.hasWindowFocus());
            if(focused[0])return;
            SystemClock.sleep(100);
        }while(SystemClock.elapsedRealtime()<until);
        throw new AssertionError("NOT REACHED: focused restore Activity");
    }
    String restoreEvidence(){
        StringBuilder out=new StringBuilder();
        try{
            out.append("pending=").append(p.getLong("pending",-1))
                .append(" token=").append(p.getLong("token",-1))
                .append(" mark=").append(p.getString("ledger.v1",""))
                .append(" outbox=").append(p.getString("outbox.v1",""))
                .append(" batch=").append(p.getString("outbox.batch",""))
                .append(" created=").append(p.getLong("outbox.created",-1))
                .append(" error=").append(p.getBoolean("error",false))
                .append(" notice=").append(observation());
            android.view.accessibility.AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
            if(root==null)out.append(" root=null");
            else{
                out.append(" root=").append(root.getPackageName());
                ArrayDeque<android.view.accessibility.AccessibilityNodeInfo> queue=new ArrayDeque<>();
                queue.add(root);int visited=0;
                while(!queue.isEmpty()&&visited++<50){
                    android.view.accessibility.AccessibilityNodeInfo node=queue.remove();
                    if(node.getText()!=null)out.append(" | ").append(node.getText());
                    for(int i=0;i<node.getChildCount();i++){
                        android.view.accessibility.AccessibilityNodeInfo child=node.getChild(i);
                        if(child!=null)queue.add(child);
                    }
                }
            }
        }catch(Throwable ex){out.append(" evidence unavailable: ").append(ex);}
        return out.toString();
    }

    void runRestoreCases() {
        restoreTest("restore positive control: real recovery without import",()->{
            final Fixture[] f={null};final String[] reserved={null};
            checkedMain(()->{f[0]=seed();stageRestore(f[0]);reserved[0]=p.getString("outbox.batch","");reconcile(false);});
            awaitNotice(true);check(reserved[0].equals(batch()),"NOT REACHED: real recovery positive control");
            delivered(f[0]);
        });
        restoreTest("restore no-op preserves unsubmitted batch",()->restoreCase(false,false));
        restoreTest("restore additive note preserves only existing batch",()->restoreCase(true,false));
        restoreTest("restore active batch is not posted twice",()->restoreCase(false,true));
    }

    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            c=getTargetContext();alerts=Class.forName("org.relay.home.ReminderAlerts",true,c.getClassLoader());
            p=c.getSharedPreferences("ordinary_reminder_alarm",0);settings=c.getSharedPreferences("relay",0);nm=c.getSystemService(NotificationManager.class);
            if("inspect".equals(scenario)){
                result.putString("stream","\nNOTICE "+observation()+"\n");finish(Activity.RESULT_OK,result);return;
            }
            activity=startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(c,"org.relay.home.HomeActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if("seed-reboot".equals(scenario)){
                final Fixture[] fixture={null};final Throwable[] failure={null};
                main(()->{try{fixture[0]=seed();}catch(Throwable ex){failure[0]=ex;}});
                if(failure[0]!=null)throw new IllegalStateException("reboot fixture",failure[0]);
                Fixture f=fixture[0];
                result.putString("stream","\nREBOOT_FIXTURE "+f.due+" "+f.at+" "+f.later+" "+f.token+" "+local(f.at)+"\n");
                finish(Activity.RESULT_OK,result);return;
            }
            if("restore-outbox".equals(scenario)){
                runRestoreCases();
                if(restoreCaseIndex>=0&&(restoreCaseIndex>=restoreCaseSeen||passed.size()+failed.size()!=1))
                    failed.add("NOT REACHED: requested single restore case "+restoreCaseIndex);
                result.putString("stream","\n"+String.join("\n",passed.stream().map(n->"PASS CASE "+n).toArray(String[]::new))+"\n"+String.join("\n",diagnostics)+"\n"+(failed.isEmpty()?"PASS all restore outbox cases":"FAIL restore outbox cases: "+failed)+"\n");
                finish(failed.isEmpty()?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);return;
            }
            check("regression".equals(scenario),"unknown scenario");
            test("ordinary launch control / interrupted registration recovery without reset",()->{Fixture f=seed();reconcile(false);verify(f);});
            test("precise timing toggle while due (actual HomeActivity handler)",()->{Fixture f=seed();call(activity.getClass(),"reminderPrecision",new Class[]{},activity);check(!settings.getBoolean("reminders.precise",true),"toggle not applied");verify(f);});
            test("unrelated event opt-in while due (actual scheduler call path)",()->{Fixture f=seed();check((Boolean)call(alerts,"setEventAlert",new Class[]{Context.class,String.class,boolean.class},null,c,f.event,true),"event opt-in");reconcile(true);verify(f);});
            test("interrupted registration persisted state followed by boot reset (receiver invoked in app process)",()->{Fixture f=seed();BroadcastReceiver receiver=(BroadcastReceiver)Class.forName("org.relay.home.ReminderReceiver",true,c.getClassLoader()).getConstructor().newInstance();receiver.onReceive(c,new Intent(Intent.ACTION_BOOT_COMPLETED));verify(f);});
            test("exactly once: reset twice",()->{Fixture f=seed();reconcile(true);String mark=delivered(f),posted=observation();reconcile(true);unchanged(f,mark,posted);nm.cancel(702);awaitNotice(false);reconcile(true);unchanged(f,mark,"NONE");});
            test("exactly once: reset then old alarm callback",()->{Fixture f=seed();reconcile(true);String mark=delivered(f),posted=observation();check(p.getLong("token",-1)!=f.token,"old token still current");oldAlarm(f);unchanged(f,mark,posted);nm.cancel(702);awaitNotice(false);oldAlarm(f);unchanged(f,mark,"NONE");});
            result.putString("stream","\n"+String.join("\n",passed.stream().map(n->"PASS CASE "+n).toArray(String[]::new))+"\n"+(failed.isEmpty()?"PASS all runtime regression cases":"FAIL runtime regression cases: "+failed)+"\n");
            finish(failed.isEmpty()?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
        }catch(Throwable e){result.putString("stream","\nHARNESS/INFRASTRUCTURE: "+e+"\n");finish(Activity.RESULT_CANCELED,result);}
    }
}
