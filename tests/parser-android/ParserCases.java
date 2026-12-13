package org.ordinary.parserprobe;

import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Shared JVM/device assertions. No copied production parser; bind the installed class loader. */
final class ParserCases {
    interface Task { void run() throws Exception; }
    interface Evidence { void pass(String id, String details); }
    static final int CAP=16384, BYTES=4*1024*1024;
    static final String ID=new UUID(0,1).toString(), PREFIX="person."+ID+".";
    static final String HEADER="schema=1\ncount=1\nid.0="+ID+"\n"+PREFIX+"name=Test\n"+PREFIX+"phone=12345678\n"+PREFIX+"preferred=SMS\n";
    final Class<?> store, route, draft;
    final File file;
    final Object sms, wa;
    final Evidence evidence;
    @SuppressWarnings({"rawtypes","unchecked"})
    ParserCases(ClassLoader loader, File file, Evidence evidence) throws Exception {
        store=Class.forName("org.relay.home.MessageStore",true,loader);
        route=Class.forName(store.getName()+"$Route",true,loader);
        draft=Class.forName(store.getName()+"$Draft",true,loader);
        sms=Enum.valueOf((Class)route,"SMS"); wa=Enum.valueOf((Class)route,"WHATSAPP");
        this.file=file; this.evidence=evidence;
    }
    static void require(boolean b,String why){if(!b)throw new AssertionError(why);}
    static Object construct(Class<?> c,Class<?>[] sig,Object... args)throws Exception{
        Constructor<?> m=c.getDeclaredConstructor(sig);m.setAccessible(true);return m.newInstance(args);
    }
    static Object field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    Object call(String name,Class<?>[] sig,Object... args)throws Exception{
        Object target=construct(store,new Class<?>[]{File.class},file);
        Method m=store.getDeclaredMethod(name,sig);m.setAccessible(true);
        try{return m.invoke(target,args);}catch(InvocationTargetException e){
            Throwable cause=e.getCause();if(cause instanceof Exception)throw (Exception)cause;
            if(cause instanceof Error)throw (Error)cause;throw new AssertionError(cause);
        }
    }
    List<?> list()throws Exception{return (List<?>)call("list",new Class<?>[0]);}
    Object add()throws Exception{return call("add",new Class<?>[]{String.class,String.class,route},"Synthetic new","87654321",sms);}
    void remove()throws Exception{call("remove",new Class<?>[]{String.class},ID);}
    Object person()throws Exception{return call("get",new Class<?>[]{String.class},ID);}
    Object getDraft()throws Exception{return call("getDraft",new Class<?>[]{String.class,route},ID,sms);}
    List<?> history()throws Exception{return (List<?>)call("history",new Class<?>[]{String.class},ID);}
    void prefer()throws Exception{call("prefer",new Class<?>[]{String.class,route},ID,wa);}
    void save(String body)throws Exception{call("saveDraft",new Class<?>[]{String.class,route,draft},ID,sms,construct(draft,new Class<?>[]{String.class,String.class},body,""));}
    // Read via the real private reader only for valid fixtures, to verify exact decoded keys.
    Properties decoded()throws Exception{return (Properties)call("read",new Class<?>[0]);}
    static String hash(File f)throws Exception{
        MessageDigest d=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(f)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)d.update(b,0,n);}
        StringBuilder out=new StringBuilder();for(byte b:d.digest())out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
    }
    static void write(File f,String s)throws IOException{try(OutputStream out=new FileOutputStream(f)){out.write(s.getBytes(StandardCharsets.ISO_8859_1));out.flush();}}
    static void count(File f,int fields,int duplicates)throws IOException{
        try(BufferedWriter out=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f),StandardCharsets.ISO_8859_1))){
            out.write("schema=1\ncount=0\n");for(int i=0;i<fields-2;i++)out.write("u"+i+"=x\n");for(int i=0;i<duplicates;i++)out.write("u0=y\n");
        }
    }
    static void reject(Task t)throws Exception{try{t.run();throw new AssertionError("expected IOException from real store");}catch(IOException expected){System.out.println("Rejected: "+expected.getClass().getName());}}
    void unchanged(String before)throws Exception{require(before.equals(hash(file)),"source bytes changed");}
    void refusal(Task t)throws Exception{String h=hash(file);reject(t);unchanged(h);}
    void pass(String id)throws Exception{evidence.pass(id,"bytes="+file.length()+" sha256="+hash(file));}
    void run()throws Exception{
        count(file,CAP,25000);String h=hash(file);require(list().isEmpty(),"P01 list");Properties p=decoded();require(p.size()==CAP&&"y".equals(p.getProperty("u0")),"P01 duplicate semantics");unchanged(h);pass("P01");
        count(file,CAP+1,0);refusal(this::list);refusal(this::add);pass("P02");
        count(file,284281,0);require(file.length()<BYTES,"P03 under cap");refusal(this::list);refusal(this::add);String p03=hash(file);write(file,HEADER);require(list().size()==1,"P03 recovery");evidence.pass("P03","refused sha256="+p03+" valid reopen sha256="+hash(file));
        try(OutputStream out=new FileOutputStream(file)){out.write((HEADER+PREFIX+"handoff.count=1\n"+PREFIX+"handoff.0=").getBytes(StandardCharsets.ISO_8859_1));byte[] b=new byte[1024];Arrays.fill(b,(byte)',');for(int i=0;i<4095;i++)out.write(b);out.write('\n');}
        require(file.length()<BYTES&&file.length()>BYTES-2048,"P04 fixture length");refusal(this::list);refusal(this::remove);pass("P04");
        count(file,CAP-4,0);add();require(list().size()==1&&decoded().size()==CAP&&"x".equals(decoded().getProperty("u0")),"P05 exact cap write");
        // A different valid number is needed to reach the field guard, rather than duplicate-phone rejection.
        refusal(()->call("add",new Class<?>[]{String.class,String.class,route},"Another","87654322",sms));pass("P05");
        write(file,HEADER+PREFIX+"name=Wrong\n"+PREFIX+"name=Te\\u0073t\n"+PREFIX+"draft.SMS.body=hello\\\n  world\nunknown\\ key=keep\n"+PREFIX+"handoff.count=1\n"+PREFIX+"handoff.0=SMS,+01,true\n");
        require("Test".equals(field(person(),"name"))&&"helloworld".equals(field(getDraft(),"body")),"P06 escapes");Object event=history().get(0);require((Long)field(event,"at")==1L&&(Boolean)field(event,"attachment"),"P06 history");prefer();require("keep".equals(decoded().getProperty("unknown key")),"P06 unknown field");pass("P06");
        Properties max=new Properties();max.setProperty("schema","1");max.setProperty("count","250");
        for(int i=0;i<250;i++){String id=new UUID(0,i+1).toString(),b="person."+id+".";max.setProperty("id."+i,id);max.setProperty(b+"name","Person "+i);max.setProperty(b+"phone",String.valueOf(10000000+i));max.setProperty(b+"preferred","SMS");for(String r:new String[]{"SMS","WHATSAPP","IMESSAGE"}){max.setProperty(b+"draft."+r+".body","sample");max.setProperty(b+"draft."+r+".attachment","");}max.setProperty(b+"handoff.count","30");for(int j=0;j<30;j++)max.setProperty(b+"handoff."+j,"SMS,"+j+",false");}
        require(max.size()==10252,"P07 field count");try(OutputStream out=new FileOutputStream(file)){max.store(out,"synthetic");}require(file.length()<BYTES&&list().size()==250&&history().size()==30,"P07 full directory");save("updated");max.setProperty(PREFIX+"draft.SMS.body","updated");require(decoded().equals(max)&&"updated".equals(field(getDraft(),"body")),"P07 mutation preservation");pass("P07");
        for(String v:new String[]{"UNKNOWN,0,true","SMS,0,true,",",,","SMS,,true","SMS,0","SMS,0,TRUE","IMESSAGE,0,true","SMS,-1,true","SMS,9223372036854775808,true"}){write(file,HEADER+PREFIX+"handoff.count=1\n"+PREFIX+"handoff.0="+v+"\n");refusal(this::list);refusal(this::remove);}pass("P08");
        // Use short comment lines to hit the exact byte ceiling without creating a giant value.
        write(file,"schema=1\ncount=0\n");try(OutputStream out=new FileOutputStream(file,true)){byte[] line=new byte[1024];Arrays.fill(line,(byte)'x');line[0]='#';line[1023]='\n';long left=BYTES-file.length();while(left>=line.length){out.write(line);left-=line.length;}if(left>0){out.write('#');for(long i=1;i<left;i++)out.write('x');}}
        require(file.length()==BYTES,"P09 exact length");h=hash(file);require(list().isEmpty(),"P09 exact accepted");unchanged(h);try(OutputStream out=new FileOutputStream(file,true)){out.write('\n');}require(file.length()==BYTES+1L,"P09 excess length");refusal(this::list);refusal(this::add);evidence.pass("P09","exact sha256="+h+" excess bytes="+file.length()+" excess sha256="+hash(file));
    }
    void seed()throws Exception{
        require(!file.exists(),"fresh upgrade fixture required");write(file,HEADER+PREFIX+"draft.SMS.body=Original\\u0020draft\n"+PREFIX+"handoff.count=1\n"+PREFIX+"handoff.0=SMS,123,true\n");verifyUpgradeFields();
    }
    void verifyUpgradeFields()throws Exception{require(list().size()==1&&"Test".equals(field(person(),"name"))&&"Original draft".equals(field(getDraft(),"body")),"P10 contacts/draft");Object event=history().get(0);require(history().size()==1&&(Long)field(event,"at")==123L&&(Boolean)field(event,"attachment"),"P10 history");}
    void upgrade(String before)throws Exception{unchanged(before);verifyUpgradeFields();unchanged(before);Properties original=decoded();save("Updated draft");original.setProperty(PREFIX+"draft.SMS.body","Updated draft");original.setProperty(PREFIX+"draft.SMS.attachment","");require(original.equals(decoded())&&"Updated draft".equals(field(getDraft(),"body")),"P10 write/read");pass("P10");}
    public static void main(String[] args)throws Exception{File file=new File(args[1]);ParserCases c=new ParserCases(ParserCases.class.getClassLoader(),file,(id,d)->System.out.println("PASS "+id+" "+d));switch(args[0]){case "seed":c.seed();System.out.println(hash(file));break;case "upgrade":c.upgrade(args[2]);break;case "cases":c.run();break;default:throw new AssertionError("unknown phase");}}
}
