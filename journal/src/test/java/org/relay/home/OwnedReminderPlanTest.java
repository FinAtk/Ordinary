package org.relay.home;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.relay.backup.*;
import org.relay.journal.*;
import static org.relay.journal.JournalMachine.*;

public final class OwnedReminderPlanTest {
    static int checks;
    static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    interface Task{void run()throws IOException;}
    static void reject(Task task)throws IOException{checks++;try{task.run();throw new AssertionError("Expected rejection");}catch(IOException expected){}}
    static String id(int n){return new UUID(0,n).toString();}
    static final ZoneId Z=ZoneOffset.UTC;
    static long epoch(String local){return LocalDateTime.parse(local).toInstant(ZoneOffset.UTC).toEpochMilli();}
    static String row(String id,String kind,String when,boolean done){
        return "{\"id\":\""+id+"\",\"kind\":\""+kind+"\",\"title\":\"Test\",\"body\":\"\",\"when\":\""+when+"\",\"carrier\":\"\",\"done\":"+done+"}";
    }
    static MergePlanner.Entry row(String id,String kind,String when){return new MergePlanner.Entry(id,kind,"Test","",when,"",false);}
    static OrganiserStore.Entry live(MergePlanner.Entry e){return new OrganiserStore.Entry(e.id(),OrganiserStore.Kind.valueOf(e.kind()),e.title(),e.body(),e.when(),e.carrier(),e.done());}
    public static void main(String[] args)throws Exception{
        String time="2026-12-09T10:00",later="2026-12-09T10:02";
        long pending=epoch(time),now=epoch(later),startMillis=pending+60000;
        var before=List.of(row(id(1),"REMINDER",time),row(id(2),"EVENT_DAILY","2026-12-08T10:00"),row(id(3),"EVENT",later),row(id(4),"REMINDER",later),row(id(5),"EVENT",time));
        var snapshot=new MergePlanner.Snapshot("snapshot",true,before,List.of(),Set.of(),Set.of(id(2),id(3)),true,false,Set.of(),Map.of("schema","1","count","0"),0,0,30);
        String json="{\"schema\":1,\"entries\":["+row(id(6),"REMINDER",time,false)+","+row(id(7),"REMINDER",later,false)+","+row(id(8),"EVENT_DAILY","2026-12-08T10:00",false)+"]}";
        var decoded=BackupCodec.decode(new ByteArrayInputStream(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var skips=Map.<MergePlanner.Key,MergePlanner.Skip>of();
        var plan=MergePlanner.plan(decoded,snapshot,skips,new MergePlanner.PropertiesEstimator());
        var start=Start.capture(startMillis,Z);var tx=UUID.fromString(id(9));
        var ownership=RestoreOwnership.derive(decoded,snapshot,skips,start,tx,7,pending);
        var images=new EnumMap<Target,Image>(Target.class);for(Target t:Target.values())images.put(t,Image.absent());
        String h="a".repeat(64);var b=new Binding(tx,start,h,h,h,h,ownership.digest(),images,images);var marker=Marker.of(b);
        var reconstructed=RestoreOwnership.decode(new ByteArrayInputStream(ownership.encode()),b,marker);
        Path dir=Files.createTempDirectory("ordinary-reminder-plan-");
        try{
            var store=new OrganiserStore(dir.resolve("organiser").toFile());
            store.merge(before.stream().map(OwnedReminderPlanTest::live).toList());
            var oldStore=store.snapshot();
            var optIns=Set.of(id(2),id(3),id(8));var marks=Map.<String,LocalDateTime>of();
            var dueBefore=OwnedReminderPlan.oldGeneration(b,marker,reconstructed,oldStore,7,7,pending,now,Z,true,true,optIns,marks);
            check(dueBefore.decision()==OwnedReminderPlan.Decision.RESERVATION_REQUIRED,"Due reservation required");
            check(dueBefore.due().keySet().equals(Set.of(id(1),id(2),id(3),id(4))),"Existing due and crossing, not opted-out");
            store.merge(plan.projectedEntries().stream().map(OwnedReminderPlanTest::live).toList());
            var merged=store.snapshot();
            var raw=ReminderPlan.dueOccurrences(merged.entries,Z,pending,now,optIns,marks);
            check(raw.containsKey(id(6))&&raw.containsKey(id(7))&&raw.containsKey(id(8)),"Original replay counterexample");
            var dueAfter=OwnedReminderPlan.oldGeneration(b,marker,reconstructed,merged,7,7,pending,now,Z,true,true,optIns,marks);
            check(dueAfter.equals(dueBefore),"Old ownership survives additive merge");
            var advanced=ReminderPlan.Ledger.advance(marks,dueAfter.due());
            check(marks.isEmpty(),"Candidate does not mutate ledger");
            check(OwnedReminderPlan.oldGeneration(b,marker,reconstructed,merged,7,7,pending,now,Z,true,true,optIns,advanced).decision()==OwnedReminderPlan.Decision.NO_ELIGIBLE,"Already reserved marks suppress repeats");
            check(OwnedReminderPlan.oldGeneration(b,marker,reconstructed,merged,6,7,pending,now,Z,true,true,optIns,marks).decision()==OwnedReminderPlan.Decision.STALE,"Stale callback");
            check(OwnedReminderPlan.oldGeneration(b,marker,reconstructed,merged,7,8,pending,now,Z,true,true,optIns,marks).decision()==OwnedReminderPlan.Decision.STALE,"Generation replaced");
            check(OwnedReminderPlan.oldGeneration(b,marker,reconstructed,merged,7,7,pending,pending-1,Z,true,true,optIns,marks).decision()==OwnedReminderPlan.Decision.EARLY,"Early callback");
            check(OwnedReminderPlan.oldGeneration(b,marker,reconstructed,merged,7,7,pending,pending+ReminderPlan.MAX_LATE+1,Z,true,true,optIns,marks).decision()==OwnedReminderPlan.Decision.EXPIRED,"Expired window");
            check(OwnedReminderPlan.oldGeneration(b,marker,reconstructed,merged,7,7,pending,now,Z,false,true,optIns,marks).decision()==OwnedReminderPlan.Decision.DISABLED,"Disabled");
            check(OwnedReminderPlan.oldGeneration(b,marker,reconstructed,merged,7,7,pending,now,Z,true,false,optIns,marks).decision()==OwnedReminderPlan.Decision.DISABLED,"Permission denied");
            reject(()->OwnedReminderPlan.oldGeneration(b,marker,reconstructed,merged,7,7,pending+1,now,Z,true,true,optIns,marks));
            reject(()->OwnedReminderPlan.oldGeneration(b,marker,reconstructed,merged,7,7,pending,now,ZoneId.of("Australia/Melbourne"),true,true,optIns,marks));
            var absent=new OrganiserStore(dir.resolve("absent").toFile()).snapshot();
            reject(()->OwnedReminderPlan.oldGeneration(b,marker,reconstructed,absent,7,7,pending,now,Z,true,true,optIns,marks));
            var wrongStore=new OrganiserStore(dir.resolve("wrong").toFile());
            wrongStore.merge(List.of(live(row(id(1),"REMINDER",later))));
            var wrong=wrongStore.snapshot();
            reject(()->OwnedReminderPlan.oldGeneration(b,marker,reconstructed,wrong,7,7,pending,now,Z,true,true,optIns,marks));
            var unknownStore=new OrganiserStore(dir.resolve("unknown").toFile());
            unknownStore.merge(before.stream().map(OwnedReminderPlanTest::live).toList());unknownStore.merge(List.of(live(row(id(99),"REMINDER",time))));
            var unknown=unknownStore.snapshot();
            reject(()->OwnedReminderPlan.oldGeneration(b,marker,reconstructed,unknown,7,7,pending,now,Z,true,true,optIns,marks));
            reject(()->OwnedReminderPlan.oldGeneration(b,null,reconstructed,merged,7,7,pending,now,Z,true,true,optIns,marks));
        }finally{try(var files=Files.walk(dir)){for(Path path:files.sorted(Comparator.reverseOrder()).toList())Files.delete(path);}}
        System.out.println("PASS owned reminder planning: "+checks+" assertions; real ReminderPlan and OrganiserStore; no notification submission");
    }
}
