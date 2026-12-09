package org.relay.home;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.relay.backup.*;
import org.relay.journal.*;
import static org.relay.journal.JournalMachine.*;
import static org.relay.home.OwnedReminderPlanTest.*;

public final class OwnedAlertReservationTest {
    static int assertions;
    static void verify(boolean b,String why){assertions++;if(!b)throw new AssertionError(why);}
    interface Action{void run()throws IOException;}
    static void refused(Action a)throws IOException{assertions++;try{a.run();throw new AssertionError("Expected failure");}catch(IOException expected){}}
    enum Fault { NONE, BEFORE, AFTER, STALE }
    static final class Memory implements OwnedAlertReservation.AtomicAlarm {
        OwnedAlertReservation.Alarm state;Fault fault=Fault.NONE;int writes;
        Memory(OwnedAlertReservation.Alarm initial){state=initial;}
        public OwnedAlertReservation.Alarm read(){return state;}
        public void replace(OwnedAlertReservation.Alarm expected,OwnedAlertReservation.Alarm next)throws IOException{
            if(!state.equals(expected)||fault==Fault.STALE||fault==Fault.BEFORE)throw new IOException("Before commit");
            state=next;writes++;
            if(fault==Fault.AFTER)throw new IOException("Uncertain acknowledgement");
        }
    }
    public static void main(String[] args)throws Exception{
        String time="2026-12-09T10:00",later="2026-12-09T10:02";
        long pending=epoch(time),now=epoch(later);
        var before=List.of(row(id(1),"REMINDER",time),row(id(2),"EVENT_DAILY","2026-12-08T10:00"),row(id(3),"REMINDER",later));
        var snapshot=new MergePlanner.Snapshot("snapshot",true,before,List.of(),Set.of(),Set.of(id(2)),true,false,Set.of(),Map.of("schema","1","count","0"),0,0,30);
        String json="{\"schema\":1,\"entries\":["+row(id(4),"REMINDER",time,false)+","+row(id(5),"REMINDER",later,false)+"]}";
        var decoded=BackupCodec.decode(new ByteArrayInputStream(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var skips=Map.<MergePlanner.Key,MergePlanner.Skip>of();
        var plan=MergePlanner.plan(decoded,snapshot,skips,new MergePlanner.PropertiesEstimator());
        var start=Start.capture(pending+60000,Z);var tx=UUID.fromString(id(9));
        var ownership=RestoreOwnership.derive(decoded,snapshot,skips,start,tx,7,pending);
        var images=new EnumMap<Target,Image>(Target.class);for(Target t:Target.values())images.put(t,Image.absent());
        String h="a".repeat(64);var b=new Binding(tx,start,h,h,h,h,ownership.digest(),images,images);var marker=Marker.of(b);
        var reconstructed=RestoreOwnership.decode(new ByteArrayInputStream(ownership.encode()),b,marker);
        var initial=new OwnedAlertReservation.Alarm(7,pending,Map.of(),Optional.empty());
        var batch=UUID.fromString(id(10));var retryBatch=UUID.fromString(id(11));var optIns=Set.of(id(2));
        Path dir=Files.createTempDirectory("ordinary-owned-reservation-");
        try{
            var store=new OrganiserStore(dir.resolve("organiser").toFile());
            store.merge(before.stream().map(OwnedReminderPlanTest::live).toList());
            var old=store.snapshot();store.merge(plan.projectedEntries().stream().map(OwnedReminderPlanTest::live).toList());
            var merged=store.snapshot();
            for(var live:List.of(old,merged))for(Fault fault:Fault.values()){
                var memory=new Memory(initial);memory.fault=fault;
                if(fault==Fault.NONE){
                    var reserved=OwnedAlertReservation.reserve(memory,b,marker,reconstructed,live,7,now,Z,true,true,optIns,batch);
                    verify(reserved.status()==OwnedAlertReservation.Status.RESERVED,"Reservation result");
                }else refused(()->OwnedAlertReservation.reserve(memory,b,marker,reconstructed,live,7,now,Z,true,true,optIns,batch));
                var observed=memory.read();
                boolean committed=fault==Fault.NONE||fault==Fault.AFTER;
                verify(committed?observed.generation()==8:observed.equals(initial),"Atomic generation boundary");
                verify(committed?observed.pending()==ReminderPlan.NONE:observed.pending()==pending,"Pending boundary");
                verify(committed==observed.outbox().isPresent(),"Outbox boundary");
                verify(committed?observed.marks().keySet().equals(Set.of(id(1),id(2),id(3))):observed.marks().isEmpty(),"Ledger boundary");
                // Reopen from durable-model state. Same original alarm callback,
                // but another proposed batch ID must never replace an existing one.
                var reopened=new Memory(observed);
                var retry=OwnedAlertReservation.reserve(reopened,b,marker,reconstructed,live,7,now,Z,true,true,optIns,retryBatch);
                verify(retry.status()==(committed?OwnedAlertReservation.Status.RECOVER_EXISTING_OUTBOX:OwnedAlertReservation.Status.RESERVED),"Retry disposition");
                var finalState=reopened.read();var reserved=finalState.outbox().orElseThrow();
                verify(reserved.id().equals(committed?batch:retryBatch),"Stable committed batch identity");
                verify(reserved.occurrences().keySet().equals(Set.of(id(1),id(2),id(3))),"Old due and crossing only");
                verify(finalState.marks().equals(reserved.occurrences()),"Marks and batch reserved together");
                verify(memory.writes+reopened.writes==1,"Exactly one modeled commit");
            }
            var memory=new Memory(initial);
            verify(OwnedAlertReservation.reserve(memory,b,marker,reconstructed,merged,6,now,Z,true,true,optIns,batch).status()==OwnedAlertReservation.Status.STALE,"Stale callback");
            verify(OwnedAlertReservation.reserve(memory,b,marker,reconstructed,merged,7,pending-1,Z,true,true,optIns,batch).status()==OwnedAlertReservation.Status.DEFER,"Early callback");
            verify(OwnedAlertReservation.reserve(memory,b,marker,reconstructed,merged,7,now,Z,false,true,optIns,batch).status()==OwnedAlertReservation.Status.DEFER,"Disabled");
            verify(OwnedAlertReservation.reserve(memory,b,marker,reconstructed,merged,7,now,Z,true,false,optIns,batch).status()==OwnedAlertReservation.Status.DEFER,"Denied");
            verify(OwnedAlertReservation.reserve(memory,b,marker,reconstructed,merged,7,pending+ReminderPlan.MAX_LATE+1,Z,true,true,optIns,batch).status()==OwnedAlertReservation.Status.DEFER,"Expired");
            verify(memory.writes==0&&memory.read().equals(initial),"Deferred does not consume old alarm");
            var bad=new OwnedAlertReservation.Batch(batch,now,Map.of(id(4),LocalDateTime.parse(time)));
            var unowned=new Memory(new OwnedAlertReservation.Alarm(8,-1,bad.occurrences(),Optional.of(bad)));
            refused(()->OwnedAlertReservation.reserve(unowned,b,marker,reconstructed,merged,7,now,Z,true,true,optIns,retryBatch));
            verify(unowned.writes==0,"Unowned outbox not discarded");
        }finally{try(var files=Files.walk(dir)){for(Path path:files.sorted(Comparator.reverseOrder()).toList())Files.delete(path);}}
        System.out.println("PASS owned alert reservation: "+assertions+" assertions; 8 atomic fault/store combinations; simulated persistence only");
    }
}
