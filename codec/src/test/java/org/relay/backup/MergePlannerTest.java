package org.relay.backup;
import java.util.*;
import java.lang.management.ManagementFactory;
import static org.relay.backup.BackupCodecTest.*;
import static org.relay.backup.MergePlanner.*;

public final class MergePlannerTest {
    static String uid(int n){return String.format(Locale.ROOT,"00000000-0000-0000-0000-%012d",n);}
    static Entry note(String id,String body){return new Entry(id,"NOTE","Note",body,"","",false);}
    static Snapshot snap(List<Entry> e,List<Person> p,Set<String> marks){
        Map<String,String> props=new HashMap<>();props.put("schema","1");props.put("count",String.valueOf(p.size()));
        for(int i=0;i<p.size();i++){Person x=p.get(i);String k="person."+x.id()+".";
            props.put("id."+i,x.id());props.put(k+"name",x.name());props.put(k+"phone",x.phone());props.put(k+"preferred",x.preferred());props.put(k+"draft.SMS.body","preserved draft");}
        return new Snapshot("snapshot",true,e,p,Set.of(),Set.of(),false,false,marks,props,0,0,30);
    }
    static final PropertiesEstimator REAL=new PropertiesEstimator();
    static BackupCodec.Decoded legacyRecords(String ... e)throws Exception{return read(legacy(String.join(",",e)));}
    static Plan p(BackupCodec.Decoded b,Snapshot d){return plan(b,d,Map.of(),REAL);}
    static String personJson(String id,String phone){return "{\"id\":"+quote(id)+",\"name\":\"Test\",\"phone\":"+quote(phone)+",\"preferred\":\"SMS\"}";}
    static BackupCodec.Decoded full(String entries,String people,String close,String event)throws Exception{
        return read(envelope(EMPTY.replace("\"entries\":[]","\"entries\":["+entries+"]").replace("\"people\":[]","\"people\":["+people+"]").replace("\"closePeople\":[]","\"closePeople\":["+close+"]").replace("\"localEventIds\":[]","\"localEventIds\":["+event+"]")));
    }
    static void run()throws Exception{
        Snapshot empty=snap(List.of(),List.of(),Set.of());
        var b=legacyRecords(entry(uid(1),"one"),entry(uid(2),"two"));
        Plan added=p(b,empty);check(added.restorable()&&added.counts().added()==2&&added.preferences().isEmpty(),"adds and legacy absence");
        check(added.equals(p(b,empty)),"determinism");
        check(p(b,snap(added.projectedEntries(),List.of(),Set.of())).counts().unchanged()==2,"idempotence");
        Snapshot d=snap(List.of(note(uid(1),"different")),List.of(),Set.of(uid(2)));
        Plan conflict=p(b,d);check(!conflict.restorable()&&conflict.counts().conflicting()==1&&conflict.notes().contains("LEFTOVER_WATERMARK:"+uid(2)),"default block/mark note");
        Item item=conflict.items().get(0);
        Plan skip=plan(b,d,Map.of(item.key(),new Skip(d.token(),item)),REAL);
        check(skip.restorable()&&skip.counts().rejected()==1&&skip.counts().added()==1&&skip.projectedEntries().get(0).body().equals("different"),"explicit skip");
        check(!p(b,snap(skip.projectedEntries(),List.of(),Set.of())).restorable(),"no skip memory");
        check(!plan(b,d,Map.of(item.key(),new Skip("stale",item)),REAL).restorable(),"stale resolution");
        String upper="AAAAAAAA-0000-0000-0000-000000000001",lower=upper.toLowerCase(Locale.ROOT);
        Plan aliases=p(legacyRecords(entry(upper,"x"),entry(lower,"x"),entry("1-1-1-1-1","legacy")),empty);
        check(aliases.restorable()&&aliases.counts().added()==3&&aliases.notes().stream().anyMatch(n->n.startsWith("NEAR_ID")),"exact spelling");
        check(aliases.projectedEntries().get(2).id().equals("1-1-1-1-1"),"legacy preserved");
        String phone="+61400000000";
        Snapshot people=snap(List.of(note(uid(4),"local")),List.of(new Person(uid(5),"Test",phone,"SMS")),Set.of());
        Plan refs=p(full("",personJson(uid(6),phone),quote(uid(5))+","+quote(uid(7)),quote(uid(4))),people);
        check(!refs.restorable()&&refs.counts().conflicting()==1&&refs.counts().excludedReferences()==2,"unique phone and unresolved/wrong-kind references");
        check(refs.references().stream().anyMatch(r->r.id().equals(uid(5))&&r.disposition().equals("PROPOSAL")),"destination reference");
        check(refs.notes().stream().anyMatch(n->n.startsWith("DUPLICATE_PHONE")),"informational duplicate");
        var dup=full("",personJson(uid(6),phone)+","+personJson(uid(7),phone),"","");
        check(p(dup,empty).counts().conflicting()==1,"same phone in decoded source distinct");
        Plan bad=p(full("",personJson("1-1-1-1-1",phone),"",""),empty);
        check(!bad.restorable()&&bad.counts().rejected()==1,"destination canonical person rule");
        check(plan(b,empty,Map.of(),(e,x,s)->new Size(ORGANISER_CAP,PEOPLE_CAP)).restorable(),"exact cap");
        check(!plan(b,empty,Map.of(),(e,x,s)->new Size(ORGANISER_CAP+1,PEOPLE_CAP)).restorable(),"organiser overflow");
        check(!plan(b,empty,Map.of(),(e,x,s)->new Size(ORGANISER_CAP,PEOPLE_CAP+1)).restorable(),"people overflow");
        check(p(b,snap(List.of(note(uid(1)+"0","bad")),List.of(),Set.of())).blockers().size()>0,"destination overlength");
        check(skip.counts().added()+skip.counts().unchanged()+skip.counts().conflicting()+skip.counts().rejected()==skip.items().size(),"count sum");
        check(refs.counts().excludedReferences()==refs.references().stream().filter(r->r.disposition().equals("EXCLUDED")).count(),"reference count sum");
        try{skip.items().clear();throw new AssertionError("mutable plan");}catch(UnsupportedOperationException expected){}
        // Source codec validates shape only; invalid identifiers still fail before planner.
        rejects("IDENTIFIER_TOO_LONG",()->legacyRecords(entry(uid(1)+"0","x")));
        System.out.println("PASS planner classification, repeat, conflicts, identity, refs, bounds, preview");
    }
    static void memory()throws Exception{
        long start=System.nanoTime();
        StringJoiner e=new StringJoiner(","),p=new StringJoiner(",");
        for(int i=0;i<2000;i++)e.add(entry(uid(i+1),"body"));
        for(int i=0;i<250;i++)p.add(personJson(uid(i+3000),String.format(Locale.ROOT,"+614%08d",i)));
        Plan result=MergePlannerTest.p(full(e.toString(),p.toString(),"",""),snap(List.of(),List.of(),Set.of()));
        check(result.restorable()&&result.counts().added()==2250,"record caps");
        long peak=ManagementFactory.getMemoryPoolMXBeans().stream().filter(x->x.getType()==java.lang.management.MemoryType.HEAP).mapToLong(x->x.getPeakUsage().getUsed()).sum();
        System.out.printf(Locale.ROOT,"PASS planner caps - peak pool sum=%d bytes, elapsed=%.3fs, heap=%d%n",peak,(System.nanoTime()-start)/1e9,Runtime.getRuntime().maxMemory());
    }
    public static void main(String[] args)throws Exception{if(args.length==1&&args[0].equals("memory"))memory();else run();}
}
