package org.ordinary.parserprobe;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.*;
import java.util.*;

/** Test-only instrumentation; all fixtures are synthetic and the app is disposable. */
public final class ParserProbe extends Instrumentation {
    private Bundle args, result=new Bundle();
    private Context target;
    private final Set<String> passed=new LinkedHashSet<>();
    @Override public void onCreate(Bundle b){super.onCreate(b);args=b;start();}
    private void pass(String id,String details){ParserCases.require(passed.add(id),"duplicate case "+id);result.putString(id,"PASS "+details);}
    private File live(){return new File(target.getFilesDir(),"messages/correspondence.properties");}
    private File proof(){return new File(target.getNoBackupFilesDir(),"parser-probe-seed.properties");}
    private ParserCases cases(File f)throws Exception{return new ParserCases(target.getClassLoader(),f,this::pass);}
    private void seed()throws Exception{
        ParserCases.require(!live().exists()&&!proof().exists(),"fresh baseline required");
        ParserCases.require(live().getParentFile().mkdirs()||live().getParentFile().isDirectory(),"fixture parent");
        cases(live()).seed();Properties p=new Properties();p.setProperty("sha256",ParserCases.hash(live()));p.setProperty("uid",Integer.toString(android.os.Process.myUid()));
        try(FileOutputStream out=new FileOutputStream(proof())){p.store(out,"synthetic baseline");out.getFD().sync();}result.putString("seed_sha256",p.getProperty("sha256"));result.putString("seed_uid",p.getProperty("uid"));
    }
    private void upgrade()throws Exception{
        Properties p=new Properties();try(InputStream in=new FileInputStream(proof())){p.load(in);}
        ParserCases.require(Integer.toString(android.os.Process.myUid()).equals(p.getProperty("uid")),"upgrade UID changed");
        cases(live()).upgrade(p.getProperty("sha256"));result.putString("before_sha256",p.getProperty("sha256"));result.putString("after_sha256",ParserCases.hash(live()));
    }
    // Select real visible accessibility actions. Do not call private UI methods or inject a production hook.
    private AccessibilityNodeInfo root(){return getUiAutomation().getRootInActiveWindow();}
    private static String str(CharSequence s){return s==null?"":s.toString();}
    private AccessibilityNodeInfo find(AccessibilityNodeInfo n,String text,boolean action){
        if(n==null)return null;String t=str(n.getText()),d=str(n.getContentDescription());
        if(n.isVisibleToUser()&&(text.equals(t)||text.equals(d)||d.startsWith(text+", ")||d.startsWith(text+". ")||d.startsWith(text+" · "))&&(!action||n.isClickable()))return n;
        for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo a=find(n.getChild(i),text,action);if(a!=null)return a;}return null;
    }
    private AccessibilityNodeInfo scroll(AccessibilityNodeInfo n){if(n==null)return null;if(n.isScrollable())return n;for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo a=scroll(n.getChild(i));if(a!=null)return a;}return null;}
    private AccessibilityNodeInfo await(String label,boolean action,boolean allowScroll){
        long end=SystemClock.elapsedRealtime()+12000;int moves=0;
        while(SystemClock.elapsedRealtime()<end){AccessibilityNodeInfo r=root(),n=find(r,label,action);if(n!=null)return n;
            if(allowScroll&&moves<12){AccessibilityNodeInfo sc=scroll(r);if(sc!=null&&sc.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))moves++;}
            SystemClock.sleep(250);
        }throw new AssertionError("UI NOT REACHED: "+label);
    }
    private void click(String label){ParserCases.require(await(label,true,true).performAction(AccessibilityNodeInfo.ACTION_CLICK),"UI click "+label);waitForIdleSync();}
    private void visible(String label){await(label,false,true);}
    private boolean containsPrefix(AccessibilityNodeInfo n,String prefix){if(n==null)return false;if(str(n.getText()).startsWith(prefix)||str(n.getContentDescription()).startsWith(prefix))return true;for(int i=0;i<n.getChildCount();i++)if(containsPrefix(n.getChild(i),prefix))return true;return false;}
    private void screenshot(String name)throws Exception{
        Bitmap b=getUiAutomation().takeScreenshot();ParserCases.require(b!=null,"screenshot unavailable");
        File dir=new File(target.getFilesDir(),"parser-probe-evidence");ParserCases.require(dir.isDirectory()||dir.mkdirs(),"evidence directory");
        try(OutputStream out=new FileOutputStream(new File(dir,name+".png"))){ParserCases.require(b.compress(Bitmap.CompressFormat.PNG,100,out),"screenshot encoding");}finally{b.recycle();}
    }
    private void ui()throws Exception{
        // This phase uses only the disposable app's live path, after P10 completed.
        ParserCases.count(live(),ParserCases.CAP+1,0);String before=ParserCases.hash(live());
        Intent i=new Intent(Intent.ACTION_MAIN).setClassName(target.getPackageName(),"org.relay.home.HomeActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity=startActivitySync(i);waitForIdleSync();
        try{
            click("Tools");click("Messages");visible("Saved correspondence could not be read. Existing data has been retained.");
            ParserCases.require(!containsPrefix(root(),"No people saved")&&!containsPrefix(root(),"No matching people"),"false empty Messages state");screenshot("messages-unavailable");
            // Search is not a repair operation. Check after view creation and return.
            click("Back");click("Phone");visible("Saved people unavailable. Android phone remains accessible.");
            ParserCases.require(!containsPrefix(root(),"No people saved")&&!containsPrefix(root(),"No matching saved people"),"false empty Phone state");screenshot("phone-unavailable");
            await("Choose a device contact",true,true);click("Open phone app");
            String expected=args.getString("dialPackage","");ParserCases.require(!expected.isEmpty()&&!expected.equals(target.getPackageName()),"external dialler expectation missing");
            long end=SystemClock.elapsedRealtime()+12000;boolean found=false;while(SystemClock.elapsedRealtime()<end){AccessibilityNodeInfo r=root();if(r!=null&&expected.equals(str(r.getPackageName()))){found=true;break;}SystemClock.sleep(250);}
            ParserCases.require(found,"native dialler not foreground");screenshot("native-dialler");
            ParserCases.require(before.equals(ParserCases.hash(live())),"UI changed refused bytes");pass("P11","retained sha256="+before+" dialler="+expected);
        }finally{runOnMainSync(activity::finish);}
    }
    @Override public void onStart(){
        String phase=args.getString("phase","");int code=Activity.RESULT_CANCELED;
        try{
            target=getTargetContext();ParserCases.require("org.relay.home".equals(target.getPackageName()),"wrong target");
            ParserCases.require(Build.VERSION.SDK_INT==Integer.parseInt(args.getString("expectedApi","-1")),"wrong API");
            result.putString("api",Integer.toString(Build.VERSION.SDK_INT));result.putString("fingerprint",Build.FINGERPRINT);result.putString("max_heap_bytes",Long.toString(Runtime.getRuntime().maxMemory()));
            if("seed".equals(phase)){seed();}else if("candidate".equals(phase)){File f=new File(target.getCacheDir(),"parser-probe.properties");ParserCases.require(!f.exists(),"fresh isolated file required");try{cases(f).run();}finally{ParserCases.require(f.delete()||!f.exists(),"fixture cleanup");}upgrade();ui();ParserCases.require(passed.size()==11,"missing case");}else throw new AssertionError("unknown phase");
            result.putString("ordinary_result","PASS "+phase);code=Activity.RESULT_OK;
        }catch(Throwable t){result.putString("ordinary_result","FAIL "+phase);result.putString("error",android.util.Log.getStackTraceString(t));}
        finish(code,result);
    }
}
