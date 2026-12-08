package org.relay.backup;

import android.app.Instrumentation;
import android.app.Activity;
import android.os.Bundle;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Test-only instrumentation of the pinned historical APK; never ship this. */
public final class HistoricalProbe extends Instrumentation {
    private File output;
    private Class<?> storeClass, kindClass, entryClass;
    private Constructor<?> storeCtor, entryCtor;
    private Method put, remove, export;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    private void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            output=new File(getTargetContext().getCacheDir(),"ordinary-fixtures");
            if(!output.mkdirs()&&!output.isDirectory())throw new IOException("fixture directory");
            ClassLoader cl=getTargetContext().getClassLoader();
            storeClass=Class.forName("org.relay.home.OrganiserStore",true,cl);
            kindClass=Class.forName("org.relay.home.OrganiserStore$Kind",true,cl);
            entryClass=Class.forName("org.relay.home.OrganiserStore$Entry",true,cl);
            storeCtor=storeClass.getDeclaredConstructor(File.class);storeCtor.setAccessible(true);
            entryCtor=entryClass.getDeclaredConstructor(String.class,kindClass,String.class,String.class,String.class,String.class,boolean.class);entryCtor.setAccessible(true);
            put=storeClass.getDeclaredMethod("put",entryClass);put.setAccessible(true);
            remove=storeClass.getDeclaredMethod("remove",String.class);remove.setAccessible(true);
            export=storeClass.getDeclaredMethod("exportJson");export.setAccessible(true);
            Object empty=store("empty");save(empty,"empty",0,false);
            Object typical=store("typical");insert(typical,1,"NOTE","Test note","A synthetic note","","",false);
            insert(typical,2,"REMINDER","Test reminder","Synthetic","2027-01-02T09:00","",false);
            insert(typical,3,"SHOPPING","Test shopping","Milk","","",true);
            save(typical,"typical",3,false);
            Object edge=store("edge");
            String[] kinds={"NOTE","TASK","SHOPPING","PARCEL","REMINDER","EVENT","EVENT_DAILY","EVENT_WEEKLY","EVENT_MONTHLY"};
            for(int i=0;i<kinds.length;i++){
                String kind=kinds[i],date=(kind.startsWith("EVENT")||kind.equals("REMINDER"))?"2028-02-29T23:59:59.123456789":"";
                String title=i==0?repeat("x",248)+"😀":"Fixture "+kind;
                String body=i==0?repeat("\"",49998)+"😀":i==3?repeat("9",200):"Quotes \" slash \\ newline\n é 日本語 😀";
                insert(edge,i+10,kind,title,body,date,i==3?"OTHER":"",i==1);
            }
            insert(edge,99,"NOTE","Deleted","Must not appear","","",false);
            remove.invoke(edge,id(99));save(edge,"edge",9,false);
            Object lone=store("lone");
            insert(lone,100,"NOTE","Surrogate","before"+(char)0xd800+"after","","",false);
            save(lone,"lone-surrogate",1,true);
            // JVM and Android may differ in UUID parsing, but the codec must reject
            // overlength tokens before invoking the platform parser.
            String valid=id(1);
            check(BackupCodec.identifier(valid).equals(valid),"canonical identity");
            String bad=valid+"0";
            try{BackupCodec.identifier(bad);throw new AssertionError("long identifier accepted");}
            catch(BackupCodec.Invalid e){check(e.code.equals("IDENTIFIER_TOO_LONG"),e.code);}
            String wire="{\"schema\":1,\"entries\":[{\"id\":\""+bad+"\",\"kind\":\"NOTE\",\"title\":\"Test\",\"body\":\"\",\"when\":\"\",\"carrier\":\"\",\"done\":false}]}";
            try{BackupCodec.decode(new ByteArrayInputStream(wire.getBytes(StandardCharsets.UTF_8)));throw new AssertionError("long wire ID accepted");}
            catch(BackupCodec.Invalid e){check(e.code.equals("IDENTIFIER_TOO_LONG"),e.code);}
            String parser;
            try{parser="accepted "+UUID.fromString(bad);}catch(IllegalArgumentException e){parser="rejected";}
            result.putString("platform_uuid_overlength",parser);
            result.putString("ordinary_result","PASS");
            finish(Activity.RESULT_OK,result);
        }catch(Throwable e){result.putString("ordinary_result","FAIL");result.putString("error",android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,result);}
    }
    private static String repeat(String s,int count){StringBuilder b=new StringBuilder();for(int i=0;i<count;i++)b.append(s);return b.toString();}
    private static String id(int n){return String.format(Locale.ROOT,"00000000-0000-0000-0000-%012d",n);}
    private Object store(String name)throws Exception{
        File f=new File(output,name+".properties");if(f.exists()&&!f.delete())throw new IOException("stale fixture store");
        return storeCtor.newInstance(f);
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    private void insert(Object store,int id,String kind,String title,String body,String when,String carrier,boolean done)throws Exception{
        Object entry=entryCtor.newInstance(id(id),Enum.valueOf((Class)kindClass,kind),title,body,when,carrier,done);
        put.invoke(store,entry);
    }
    private void save(Object store,String name,int count,boolean reject)throws Exception{
        byte[] bytes=((String)export.invoke(store)).getBytes(StandardCharsets.UTF_8);
        try(FileOutputStream f=new FileOutputStream(new File(output,name+".json"))){f.write(bytes);}
        try{
            BackupCodec.Decoded d=BackupCodec.decode(new ByteArrayInputStream(bytes));
            check(!reject,"lone surrogate must be rejected");
            check(d.schema==1&&((List<?>)d.data.get("entries")).size()==count,"record count");
            if(name.equals("edge"))check(!new String(bytes,StandardCharsets.UTF_8).contains(id(99)),"deleted record present");
        }catch(BackupCodec.Invalid e){check(reject&&e.code.equals("INVALID_UNICODE_LONE_SURROGATE"),e.code);}
    }
}
