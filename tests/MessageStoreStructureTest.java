package org.relay.home;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Exercises actual MessageStore entry points; run in a separate -Xmx32m JVM. */
public final class MessageStoreStructureTest {
    private static final String ID="00000000-0000-0000-0000-000000000001", PREFIX="person."+ID+".";
    private static final String HEADER="schema=1\ncount=1\nid.0="+ID+"\n"+PREFIX+"name=Test\n"+PREFIX+"phone=12345678\n"+PREFIX+"preferred=SMS\n";
    private static int checks;
    interface Checked {void run()throws Exception;}
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);checks++;System.out.println("PASS "+what);}
    static void reject(Checked f,String what)throws Exception{try{f.run();throw new AssertionError(what);}catch(IOException expected){check(true,what);}}
    static byte[] hash(Path p)throws Exception{MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=Files.newInputStream(p)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)d.update(b,0,n);}return d.digest();}
    static void fixture(Path p,int fields,int duplicates)throws IOException{try(BufferedWriter w=Files.newBufferedWriter(p,StandardCharsets.ISO_8859_1)){w.write("schema=1\ncount=0\n");for(int i=0;i<fields-2;i++){w.write("u"+i+"=x\n");}for(int i=0;i<duplicates;i++)w.write("u0=y\n");}}
    static Properties read(Path p)throws IOException{Properties x=new Properties();try(InputStream in=Files.newInputStream(p)){x.load(in);}return x;}
    static void mainBody(Path p,String mode)throws Exception{
        MessageStore s=new MessageStore(p.toFile());
        if(mode.equals("baseline-count")){fixture(p,284281,0);System.out.println("bytes="+Files.size(p));s.list();return;}
        if(mode.equals("baseline-history")||mode.equals("history")){
            try(OutputStream w=Files.newOutputStream(p)){w.write((HEADER+PREFIX+"handoff.count=1\n"+PREFIX+"handoff.0=").getBytes(StandardCharsets.ISO_8859_1));byte[] b=new byte[1024];Arrays.fill(b,(byte)',');for(int i=0;i<4095;i++)w.write(b);w.write('\n');}
            check(Files.size(p)<=MessageStore.MAX_BYTES,"comma fixture inside byte cap");byte[] before=hash(p);
            reject(s::list,"comma-heavy history refused");reject(()->s.remove(ID),"mutation refuses malformed history");check(Arrays.equals(before,hash(p)),"comma-heavy bytes unchanged");return;
        }
        int cap=16384;
        fixture(p,cap,25000);check(s.list().isEmpty(),"exact distinct-field cap with duplicate lines accepted");check(read(p).getProperty("u0").equals("y"),"duplicate last value wins");
        byte[] before=hash(p);reject(()->s.add("New","12345678",MessageStore.Route.SMS),"write crossing field cap refused");check(Arrays.equals(before,hash(p)),"write refusal preserves file");
        fixture(p,cap-4,0);s.add("New","12345678",MessageStore.Route.SMS);check(read(p).size()==cap&&s.list().size()==1,"write reaches exact field cap and reopens");check(read(p).getProperty("u0").equals("x"),"unknown fields retained through mutation");
        fixture(p,cap+1,0);before=hash(p);reject(s::list,"first excess distinct field rejected");reject(()->s.add("New","12345678",MessageStore.Route.SMS),"oversize table mutation rejected");check(Arrays.equals(before,hash(p)),"oversize table bytes unchanged");
        fixture(p,284281,0);check(Files.size(p)<MessageStore.MAX_BYTES,"amplification fixture inside byte cap");before=hash(p);reject(s::list,"many-field amplification safely refused");check(Arrays.equals(before,hash(p)),"amplification fixture retained");
        // Preserve Java Properties escaping, logical continuation, last-value-wins and unknown fields.
        Files.writeString(p,HEADER+PREFIX+"name=Wrong\n"+PREFIX+"name=Te\\u0073t\n"+PREFIX+"draft.SMS.body=hello\\\n  world\nunknown\\ key=keep\n"+PREFIX+"handoff.count=1\n"+PREFIX+"handoff.0=SMS,+01,true\n",StandardCharsets.ISO_8859_1);
        check(s.get(ID).name.equals("Test")&&s.getDraft(ID,MessageStore.Route.SMS).body.equals("helloworld"),"legacy escape, continuation and duplicate semantics");
        check(s.history(ID).get(0).at==1&&s.history(ID).get(0).attachment,"historical numeric spelling accepted");s.prefer(ID,MessageStore.Route.WHATSAPP);check(read(p).getProperty("unknown key").equals("keep"),"escaped unknown field survives write");
        for(String v:new String[]{"SMS,0,true,",",,","SMS,,true","SMS,0,TRUE","IMESSAGE,0,true","SMS,-1,true","SMS,9223372036854775808,true"}){Files.writeString(p,HEADER+PREFIX+"handoff.count=1\n"+PREFIX+"handoff.0="+v+"\n");reject(s::list,"invalid history: "+v);}
        // Maximum schema field count, all three draft routes, 30 history entries per person.
        Properties max=new Properties();max.setProperty("schema","1");max.setProperty("count","250");
        for(int i=0;i<250;i++){String id=new UUID(0,i+1).toString(),b="person."+id+".";max.setProperty("id."+i,id);max.setProperty(b+"name","Person "+i);max.setProperty(b+"phone",String.valueOf(10000000+i));max.setProperty(b+"preferred","SMS");for(MessageStore.Route r:MessageStore.Route.values()){max.setProperty(b+"draft."+r+".body","sample");max.setProperty(b+"draft."+r+".attachment","");}max.setProperty(b+"handoff.count","30");for(int j=0;j<30;j++)max.setProperty(b+"handoff."+j,"SMS,"+j+",false");}
        check(max.size()==10252,"maximum canonical schema fields calculated");try(OutputStream out=Files.newOutputStream(p)){max.store(out,"fixture");}check(s.list().size()==250&&s.history(ID).size()==30,"maximum canonical schema reopens");s.saveDraft(ID,MessageStore.Route.SMS,new MessageStore.Draft("updated",""));check(s.getDraft(ID,MessageStore.Route.SMS).body.equals("updated")&&read(p).size()==10252,"maximal schema mutation reopens");
    }
    public static void main(String[] args)throws Exception{Path p=Files.createTempFile("ordinary-structure-",".properties");try{mainBody(p,args.length==0?"normal":args[0]);System.out.println("Checks: "+checks);}finally{Files.deleteIfExists(p);}}
}
