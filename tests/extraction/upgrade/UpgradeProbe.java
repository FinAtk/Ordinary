package org.ordinary.extraction.upgrade;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

public final class UpgradeProbe extends Instrumentation {
    private Context c;
    private Activity activity;
    private ClassLoader cl;
    private String phase;
    private final String note="11111111-1111-4111-8111-111111111111";
    private final String reminder="22222222-2222-4222-8222-222222222222";
    private final String person="33333333-3333-4333-8333-333333333333";
    private final String copy="44444444-4444-4444-8444-444444444444";
    private static final String TEXT="Ordinary synthetic upgrade fixture";
    @Override public void onCreate(Bundle args){super.onCreate(args);phase=args.getString("phase","");start();}
    private static void require(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    private Class<?> cls(String suffix)throws Exception{return Class.forName("org.relay.home."+suffix,true,cl);}
    private Object call(Class<?> type,String name,Class<?>[] sig,Object target,Object... args)throws Exception{
        Method m=type.getDeclaredMethod(name,sig);m.setAccessible(true);return m.invoke(target,args);
    }
    private Object construct(Class<?> type,Class<?>[] sig,Object... args)throws Exception{
        Constructor<?> m=type.getDeclaredConstructor(sig);m.setAccessible(true);return m.newInstance(args);
    }
    private File files(String path){return new File(c.getFilesDir(),path);}
    private File organiserFile(){return files("organiser/entries.properties");}
    private File peopleFile(){return files("messages/correspondence.properties");}
    private File libraryFile(){return files("library/complete/"+copy+"/original");}
    private File metadataFile(){return files("library/complete/"+copy+"/metadata");}
    private File evidence(){return new File(c.getNoBackupFilesDir(),"ordinary-upgrade-evidence.properties");}
    private File exportFile(){return files("library/complete/ordinary-upgrade-export.json");}
    private Object store()throws Exception{return construct(cls("OrganiserStore"),new Class[]{File.class},organiserFile());}
    private String export()throws Exception{return (String)call(cls("OrganiserStore"),"exportJson",new Class[]{},store());}
    private void insert(String id,String kind,String when)throws Exception{
        Class<?> k=cls("OrganiserStore$Kind"),e=cls("OrganiserStore$Entry");
        Object row=construct(e,new Class[]{String.class,k,String.class,String.class,String.class,String.class,boolean.class},
            id,Enum.valueOf((Class)k,kind),TEXT+" "+kind,"Synthetic data — é 日本語",""+when,"",false);
        call(cls("OrganiserStore"),"put",new Class[]{e},store(),row);
    }
    private static void write(File f,byte[] b)throws Exception{
        require(f.getParentFile().isDirectory()||f.getParentFile().mkdirs(),"fixture directory");
        try(FileOutputStream out=new FileOutputStream(f)){out.write(b);out.getFD().sync();}
    }
    private static void props(File f,Properties p)throws Exception{
        require(f.getParentFile().isDirectory()||f.getParentFile().mkdirs(),"fixture directory");
        try(FileOutputStream out=new FileOutputStream(f)){p.store(out,"synthetic fixture");out.getFD().sync();}
    }
    private static String hash(File f)throws Exception{
        require(f.isFile(),"missing fixture "+f.getName());
        byte[] bytes=MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f.toPath()));
        StringBuilder b=new StringBuilder();for(byte v:bytes)b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();
    }
    private void verifyOtherData(Properties before)throws Exception{
        require(before.getProperty("people").equals(hash(peopleFile())),"People/drafts changed");
        require(before.getProperty("library").equals(hash(libraryFile())),"local file changed");
        require(before.getProperty("metadata").equals(hash(metadataFile())),"local file metadata changed");
        Object messages=construct(cls("MessageStore"),new Class[]{File.class},peopleFile());
        List<?> contacts=(List<?>)call(cls("MessageStore"),"list",new Class[]{},messages);
        require(contacts.size()==1,"real People reader cannot recover fixture");
        Class<?> route=cls("MessageStore$Route");
        Object draft=call(cls("MessageStore"),"getDraft",new Class[]{String.class,route},messages,person,Enum.valueOf((Class)route,"IMESSAGE"));
        Field body=draft.getClass().getDeclaredField("body");body.setAccessible(true);
        require(TEXT.equals(body.get(draft)),"real draft reader mismatch");
        Object library=construct(cls("ImportStore"),new Class[]{File.class},files("library"));
        List<?> copies=(List<?>)call(cls("ImportStore"),"list",new Class[]{String.class},library,"files");
        require(copies.size()==1,"real library reader mismatch");
        require(c.getSharedPreferences("relay",0).getBoolean("large",false),"local preference changed");
        require(!c.getSharedPreferences("relay",0).getBoolean("reminders.enabled",false),"unexpected alert setting");
    }
    private interface Task {void run()throws Exception;}
    private void main(Task task)throws Exception{
        final Throwable[] err={null};runOnMainSync(()->{try{task.run();}catch(Throwable e){err[0]=e;}});
        if(err[0]!=null)throw new AssertionError("Activity handler",err[0]);
    }
    private Uri uri(File file)throws Exception{
        Class<?> fp=Class.forName("androidx.core.content.FileProvider",true,cl);
        return (Uri)fp.getMethod("getUriForFile",Context.class,String.class,File.class).invoke(null,c,c.getPackageName()+".files",file);
    }
    private void activityResult(int request,Uri uri)throws Exception{
        main(()->call(activity.getClass(),"onActivityResult",new Class[]{int.class,int.class,Intent.class},activity,request,Activity.RESULT_OK,new Intent().setData(uri)));
    }
    private void exportViaActivity(File f,String expected)throws Exception{
        if(f.exists())require(f.delete(),"stale export destination");
        // Actual app content-provider output and Activity result handler. The
        // system picker UI itself is not automated by this test.
        activityResult(26,uri(f));
        long end=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<end){
            if(f.isFile()&&expected.equals(new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8)))return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("actual export did not produce expected bytes");
    }
    private void confirmRestore()throws Exception{
        long end=SystemClock.elapsedRealtime()+10000;
        while(SystemClock.elapsedRealtime()<end){
            AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
            if(root!=null&&!root.findAccessibilityNodeInfosByText("Restore organiser data").isEmpty()){
                for(AccessibilityNodeInfo button:root.findAccessibilityNodeInfosByText("Restore")){
                    if(button.isClickable()&&button.isVisibleToUser()&&"Restore".equalsIgnoreCase(String.valueOf(button.getText()))){
                        require(button.performAction(AccessibilityNodeInfo.ACTION_CLICK),"restore click");waitForIdleSync();return;
                    }
                }
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("NOT REACHED: real import confirmation");
    }
    private void seed()throws Exception{
        require(!organiserFile().exists()&&!peopleFile().exists()&&!evidence().exists(),"fresh baseline install required");
        insert(note,"NOTE","");
        insert(reminder,"REMINDER",LocalDateTime.now().plusDays(7).withNano(0).toString());
        Properties p=new Properties();String b="person."+person+".";
        p.setProperty("schema","1");p.setProperty("count","1");p.setProperty("id.0",person);
        p.setProperty(b+"name","Synthetic contact");p.setProperty(b+"phone","5550100");p.setProperty(b+"preferred","IMESSAGE");
        p.setProperty(b+"draft.IMESSAGE.body",TEXT);p.setProperty(b+"draft.IMESSAGE.attachment","");
        props(peopleFile(),p);
        write(libraryFile(),TEXT.getBytes(StandardCharsets.UTF_8));
        Properties meta=new Properties();meta.setProperty("name","synthetic.txt");meta.setProperty("mime","text/plain");
        meta.setProperty("kind","files");meta.setProperty("size",Long.toString(libraryFile().length()));meta.setProperty("sha256",hash(libraryFile()));
        props(metadataFile(),meta);
        require(c.getSharedPreferences("relay",0).edit().putBoolean("large",true).putBoolean("reminders.enabled",false).commit(),"settings");
        String expected=export();require(expected.contains(note)&&expected.contains(reminder),"baseline rows");
        exportViaActivity(exportFile(),expected);
        Properties before=new Properties();
        before.setProperty("organiser",hash(organiserFile()));before.setProperty("people",hash(peopleFile()));
        before.setProperty("library",hash(libraryFile()));before.setProperty("metadata",hash(metadataFile()));
        before.setProperty("export",hash(exportFile()));before.setProperty("uid",Integer.toString(android.os.Process.myUid()));
        verifyOtherData(before);props(evidence(),before);
    }
    private void upgrade()throws Exception{
        Properties before=new Properties();try(InputStream in=new FileInputStream(evidence())){before.load(in);}
        require(before.getProperty("uid").equals(Integer.toString(android.os.Process.myUid())),"app UID changed");
        require(before.getProperty("organiser").equals(hash(organiserFile())),"organiser bytes changed");
        require(before.getProperty("export").equals(hash(exportFile())),"baseline exported bytes changed");
        verifyOtherData(before);
        String expected=new String(Files.readAllBytes(exportFile().toPath()),StandardCharsets.UTF_8);
        require(expected.equals(export()),"candidate reader changed baseline data");
        File second=files("library/complete/ordinary-upgrade-reexport.json");exportViaActivity(second,expected);
        require(hash(second).equals(before.getProperty("export")),"candidate export differs");
        System.out.println("PASS SAME KEY REPLACEMENT: UID, organiser, People/draft, library, preferences and export unchanged");
        // Remove only the known synthetic organiser entries via the real store.
        main(()->{call(cls("OrganiserStore"),"remove",new Class[]{String.class},store(),note);call(cls("OrganiserStore"),"remove",new Class[]{String.class},store(),reminder);});
        require(!export().contains(note)&&!export().contains(reminder),"synthetic rows not removed");
        activityResult(27,uri(exportFile()));confirmRestore();
        long end=SystemClock.elapsedRealtime()+10000;
        while(SystemClock.elapsedRealtime()<end&&!expected.equals(export()))SystemClock.sleep(100);
        require(expected.equals(export()),"real re-import did not recover exact exported records");
        verifyOtherData(before);
        exportViaActivity(second,expected);
        activityResult(27,uri(exportFile()));confirmRestore();
        require(expected.equals(export()),"identical re-import changed organiser records");
        verifyOtherData(before);
        System.out.println("PASS ACTUAL EXPORT REIMPORT: baseline and candidate content URI handlers, additive and identical restore, other local data retained");
    }
    @Override public void onStart(){
        Bundle out=new Bundle();try{
            c=getTargetContext();cl=c.getClassLoader();
            activity=startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(c,"org.relay.home.HomeActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if("seed".equals(phase))seed();else if("upgrade".equals(phase))upgrade();else throw new AssertionError("unknown phase");
            if("upgrade".equals(phase))out.putString("stream","\nPASS SAME KEY REPLACEMENT: verified persisted UID, local stores and settings\nPASS ACTUAL EXPORT REIMPORT: verified Activity handlers and exact records\n");
            out.putString("ordinary_result","PASS "+phase);finish(Activity.RESULT_OK,out);
        }catch(Throwable e){out.putString("ordinary_result","FAIL "+phase);out.putString("error",android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,out);}
    }
}
