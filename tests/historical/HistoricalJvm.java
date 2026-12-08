package org.relay.home;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Same code, isolated harness. Not historical APK evidence.
 * Compiled alongside untouched source retrieved from the pinned Git revision.
 * Synthetic inputs mirror HistoricalProbe, including deletion and invalid Unicode.
 */
public final class HistoricalJvm {
    private final Path output;
    private HistoricalJvm(Path output){this.output=output;}
    public static void main(String[] args)throws Exception{
        if(args.length!=1)throw new IllegalArgumentException("output directory");
        Path out=Path.of(args[0]);Files.createDirectories(out);
        new HistoricalJvm(out).generate();
        System.out.println("PASS same code, isolated harness");
    }
    private void generate()throws Exception{
            OrganiserStore empty=store("empty");save(empty,"empty",0,false);
            OrganiserStore typical=store("typical");insert(typical,1,"NOTE","Test note","A synthetic note","","",false);
            insert(typical,2,"REMINDER","Test reminder","Synthetic","2027-01-02T09:00","",false);
            insert(typical,3,"SHOPPING","Test shopping","Milk","","",true);
            save(typical,"typical",3,false);
            OrganiserStore edge=store("edge");
            String[] kinds={"NOTE","TASK","SHOPPING","PARCEL","REMINDER","EVENT","EVENT_DAILY","EVENT_WEEKLY","EVENT_MONTHLY"};
            for(int i=0;i<kinds.length;i++){
                String kind=kinds[i],date=(kind.startsWith("EVENT")||kind.equals("REMINDER"))?"2028-02-29T23:59:59.123456789":"";
                String title=i==0?repeat("x",248)+"😀":"Fixture "+kind;
                String body=i==0?repeat("\"",49998)+"😀":i==3?repeat("9",200):"Quotes \" slash \\ newline\n é 日本語 😀";
                insert(edge,i+10,kind,title,body,date,i==3?"OTHER":"",i==1);
            }
            insert(edge,99,"NOTE","Deleted","Must not appear","","",false);
            edge.remove(id(99));save(edge,"edge",9,false);
            OrganiserStore lone=store("lone");
            insert(lone,100,"NOTE","Surrogate","before"+(char)0xd800+"after","","",false);
            save(lone,"lone-surrogate",1,true);
    }
    private static String repeat(String s,int count){StringBuilder b=new StringBuilder();for(int i=0;i<count;i++)b.append(s);return b.toString();}
    private static String id(int n){return String.format(Locale.ROOT,"00000000-0000-0000-0000-%012d",n);}
    private OrganiserStore store(String name)throws IOException{
        Path file=output.resolve(name+".properties");Files.deleteIfExists(file);
        return new OrganiserStore(file.toFile());
    }
    private void insert(OrganiserStore store,int id,String kind,String title,String body,String when,String carrier,boolean done)throws IOException{
        store.put(new OrganiserStore.Entry(id(id),OrganiserStore.Kind.valueOf(kind),title,body,when,carrier,done));
    }
    private void save(OrganiserStore store,String name,int count,boolean reject)throws IOException{
        if(store.list().size()!=count)throw new AssertionError("Unexpected count: "+name);
        byte[] bytes=store.exportJson().getBytes(StandardCharsets.UTF_8);
        Files.write(output.resolve(name+".json"),bytes);
        String json=new String(bytes,StandardCharsets.UTF_8);
        if(name.equals("edge")&&json.contains(id(99)))throw new AssertionError("Deleted record exported");
        if(reject&&!json.contains("\\ud800"))throw new AssertionError("Lone surrogate export not preserved");
    }
}
