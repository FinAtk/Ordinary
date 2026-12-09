package org.relay.home;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.relay.backup.*;
import org.relay.journal.*;
import static org.relay.journal.JournalMachine.*;
import static org.relay.home.OwnedReminderPlanTest.*;
import org.relay.home.OwnedAlertReservation.Alarm;
import org.relay.home.OwnedAlertReservation.Batch;

public final class OwnedFuturePlanTest {
    static int assertions;
    static void verify(boolean ok,String why){assertions++;if(!ok)throw new AssertionError(why);}
    interface Task{void run()throws IOException;}
    static void refuse(Task task)throws IOException{assertions++;try{task.run();throw new AssertionError("Expected rejection");}catch(IOException expected){}}
    public static void main(String[] args)throws Exception{
        String time="2026-12-09T10:00",oldTime="2026-12-09T10:02",newTime="2026-12-09T10:03";
        long startMillis=epoch(time),oldAt=epoch(oldTime),newAt=epoch(newTime);
        var before=List.of(row(id(1),"REMINDER",oldTime),row(id(2),"EVENT","2026-12-09T09:00"));
        var snapshot=new MergePlanner.Snapshot("snapshot",true,before,List.of(),Set.of(),Set.of(),true,false,Set.of(),Map.of("schema","1","count","0"),0,0,30);
        String json="{\"schema\":1,\"entries\":["+row(id(3),"REMINDER","2026-12-09T09:00",false)+","+row(id(4),"REMINDER",time,false)+","+row(id(5),"REMINDER",newTime,false)+","+row(id(6),"EVENT_DAILY","2026-12-08T09:00",false)+"]}";
        var decoded=BackupCodec.decode(new ByteArrayInputStream(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var skips=Map.<MergePlanner.Key,MergePlanner.Skip>of();
        var plan=MergePlanner.plan(decoded,snapshot,skips,new MergePlanner.PropertiesEstimator());
        var start=Start.capture(startMillis,Z);var tx=UUID.fromString(id(9));
        var owner=RestoreOwnership.derive(decoded,snapshot,skips,start,tx,7,-1);
        var images=new EnumMap<Target,Image>(Target.class);for(Target t:Target.values())images.put(t,Image.absent());
        String h="a".repeat(64);var b=new Binding(tx,start,h,h,h,h,owner.digest(),images,images);var marker=Marker.of(b);
        var restored=RestoreOwnership.decode(new ByteArrayInputStream(owner.encode()),b,marker);
        var previousMark=LocalDateTime.parse("2026-12-09T08:00");
        var marks=Map.of(id(2),previousMark);var abs=Map.of(id(2),epoch("2026-12-09T08:00"));
        var idle=new Alarm(7,-1,marks,Optional.empty());var opts=Set.of(id(6));
        Path dir=Files.createTempDirectory("ordinary-future-plan-");
        try{
            var store=new OrganiserStore(dir.resolve("organiser").toFile());
            store.merge(before.stream().map(OwnedReminderPlanTest::live).toList());
            var partial=store.snapshot();store.merge(plan.projectedEntries().stream().map(OwnedReminderPlanTest::live).toList());
            var live=store.snapshot();
            var ready=OwnedFuturePlan.propose(b,marker,restored,live,idle,startMillis,Z,true,true,opts,abs);
            verify(ready.status()==OwnedFuturePlan.Status.READY,"Ready proposal");
            verify(ready.next()==oldAt,"Original earlier alert takes priority");
            verify(ready.localBoundaries().get(id(2)).equals(previousMark)&&!ready.localBoundaries().containsKey(id(1)),"Original marks unchanged");
            verify(ready.absoluteBoundaries().get(id(2)).equals(abs.get(id(2)))&&!ready.absoluteBoundaries().containsKey(id(1)),"Original cutoffs unchanged");
            for(int i=3;i<=6;i++){
                verify(ready.localBoundaries().get(id(i)).equals(start.local()),"Imported local floor");
                verify(ready.absoluteBoundaries().get(id(i))==startMillis,"Imported UTC floor");
            }
            verify(idle.marks().equals(marks)&&idle.pending()==-1,"Proposal does not mutate alarm");
            var rollback=OwnedFuturePlan.propose(b,marker,restored,live,idle,startMillis-7200000,Z,true,true,opts,abs);
            verify(rollback.next()==oldAt,"Clock rollback does not reactivate imported history");
            var oldPending=new Alarm(8,oldAt,marks,Optional.empty());
            verify(OwnedFuturePlan.propose(b,marker,restored,live,oldPending,startMillis,Z,true,true,opts,abs).status()==OwnedFuturePlan.Status.PENDING_OLD_ALARM,"Future pending preserved");
            var due=Map.of(id(1),LocalDateTime.parse(oldTime));
            var reserved=new Alarm(8,-1,due,Optional.of(new Batch(UUID.fromString(id(10)),oldAt,due)));
            verify(OwnedFuturePlan.propose(b,marker,restored,live,reserved,oldAt,Z,true,true,opts,abs).status()==OwnedFuturePlan.Status.RESERVED_OUTBOX,"Unfinished batch");
            verify(OwnedFuturePlan.propose(b,marker,restored,live,idle,oldAt,Z,true,true,opts,abs).status()==OwnedFuturePlan.Status.OLD_CROSSING,"Old crossing not skipped");
            var delivered=new Alarm(8,-1,ReminderPlan.Ledger.advance(marks,due),Optional.empty());
            var afterOld=OwnedFuturePlan.propose(b,marker,restored,live,delivered,oldAt,Z,true,true,opts,abs);
            verify(afterOld.status()==OwnedFuturePlan.Status.READY&&afterOld.next()==newAt,"Future imported one-shot after old reservation");
            verify(OwnedFuturePlan.propose(b,marker,restored,live,delivered,newAt,Z,true,true,opts,abs).status()==OwnedFuturePlan.Status.IMPORT_CROSSING,"Post-start import crossing not silently suppressed");
            var importedMark=ReminderPlan.Ledger.advance(delivered.marks(),Map.of(id(5),LocalDateTime.parse(newTime)));
            var allReserved=new Alarm(9,-1,importedMark,Optional.empty());
            var recurring=OwnedFuturePlan.propose(b,marker,restored,live,allReserved,newAt,Z,true,true,opts,abs);
            verify(recurring.status()==OwnedFuturePlan.Status.READY&&recurring.next()==epoch("2026-12-10T09:00"),"Recurring resumes next valid future occurrence");
            verify(recurring.localBoundaries().get(id(5)).equals(LocalDateTime.parse(newTime)),"Higher mark retained");
            verify(OwnedFuturePlan.propose(b,marker,restored,live,allReserved,newAt,Z,true,true,Set.of(),abs).next()==-1,"Opted-out recurring stays silent");
            verify(OwnedFuturePlan.propose(b,marker,restored,live,idle,startMillis,Z,false,true,opts,abs).status()==OwnedFuturePlan.Status.DISABLED,"Disabled remains deferred");
            verify(OwnedFuturePlan.propose(b,marker,restored,live,idle,startMillis,Z,true,false,opts,abs).status()==OwnedFuturePlan.Status.DISABLED,"Denied remains deferred");
            verify(OwnedFuturePlan.propose(b,marker,restored,live,idle,startMillis+ReminderPlan.MAX_LATE+1,Z,true,true,opts,abs).status()==OwnedFuturePlan.Status.WINDOW_UNVERIFIED,"Long interval not classified empty");
            refuse(()->OwnedFuturePlan.propose(b,marker,restored,partial,idle,startMillis,Z,true,true,opts,abs));
            refuse(()->OwnedFuturePlan.propose(b,marker,restored,live,idle,startMillis,ZoneId.of("Australia/Melbourne"),true,true,opts,abs));
            refuse(()->OwnedFuturePlan.propose(b,null,restored,live,idle,startMillis,Z,true,true,opts,abs));
            refuse(()->OwnedFuturePlan.propose(b,marker,restored,live,idle,startMillis,Z,true,true,opts,Map.of(id(3),Long.MAX_VALUE)));
        }finally{try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
        System.out.println("PASS owned future planning: "+assertions+" assertions; existing planner and restore policy; no alarm scheduling");
    }
}
