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

public final class DueAlertProbe extends Instrumentation {
    Context c; Class<?> alerts; SharedPreferences p,settings; NotificationManager nm; Activity activity;
    final List<String> failed=new ArrayList<>(),passed=new ArrayList<>();
    long seq=90000;
    String scenario="regression";
    @Override public void onCreate(Bundle args){super.onCreate(args);if(args!=null)scenario=args.getString("scenario","regression");start();}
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
