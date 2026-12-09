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
import org.relay.home.OwnedAlertReservation.AtomicAlarm;
import org.relay.home.OwnedAlertReservation.Batch;
import static org.relay.home.OwnedAlertAcknowledgement.*;

public final class OwnedAlertAcknowledgementTest {
    static int assertions;
    static void verify(boolean ok,String why){assertions++;if(!ok)throw new AssertionError(why);}
    interface Task{void run()throws IOException;}
    static void reject(Task task)throws IOException{assertions++;try{task.run();throw new AssertionError("Expected failure");}catch(IOException expected){}}
    enum Fault { NONE, INSPECT, BEFORE_SUBMIT, AFTER_SUBMIT, BEFORE_ACK, AFTER_ACK }
    static final class Memory implements AtomicAlarm {
        Alarm state;Fault fault;int commits;
        Memory(Alarm state,Fault fault){this.state=state;this.fault=fault;}
        public Alarm read(){return state;}
        public void replace(Alarm expected,Alarm next)throws IOException{
            if(!state.equals(expected)||fault==Fault.BEFORE_ACK)throw new IOException("Before acknowledgement");
            state=next;commits++;
            if(fault==Fault.AFTER_ACK)throw new IOException("After acknowledgement");
        }
    }
    static final class Service implements Notices {
        Fault fault;UUID active;int submits,lastCount;
        Service(Fault fault){this.fault=fault;}
        public Active inspect(UUID batch)throws IOException{
            if(fault==Fault.INSPECT)throw new IOException("Notification lookup unavailable");
            return active==null?Active.ABSENT:active.equals(batch)?Active.MATCH:Active.OTHER;
        }
        public void submit(UUID batch,int count)throws IOException{
            if(fault==Fault.BEFORE_SUBMIT)throw new IOException("Before submission");
            active=batch;submits++;lastCount=count;
            if(fault==Fault.AFTER_SUBMIT)throw new IOException("Uncertain submission");
        }
    }
    public static void main(String[] args)throws Exception{
        String time="2026-12-09T10:00";
        long pending=epoch(time),now=pending+60000;
        var before=List.of(row(id(1),"REMINDER",time),row(id(2),"EVENT",time));
        var snapshot=new MergePlanner.Snapshot("snapshot",true,before,List.of(),Set.of(),Set.of(id(2)),true,false,Set.of(),Map.of("schema","1","count","0"),0,0,30);
        String json="{\"schema\":1,\"entries\":["+row(id(3),"REMINDER",time,false)+"]}";
        var decoded=BackupCodec.decode(new ByteArrayInputStream(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var skips=Map.<MergePlanner.Key,MergePlanner.Skip>of();
        var plan=MergePlanner.plan(decoded,snapshot,skips,new MergePlanner.PropertiesEstimator());
        var start=Start.capture(now,Z);var tx=UUID.fromString(id(9));
        var owner=RestoreOwnership.derive(decoded,snapshot,skips,start,tx,7,pending);
        var images=new EnumMap<Target,Image>(Target.class);for(Target t:Target.values())images.put(t,Image.absent());
        String h="a".repeat(64);var b=new Binding(tx,start,h,h,h,h,owner.digest(),images,images);var marker=Marker.of(b);
        var recovered=RestoreOwnership.decode(new ByteArrayInputStream(owner.encode()),b,marker);
        var due=Map.of(id(1),LocalDateTime.parse(time),id(2),LocalDateTime.parse(time));
        UUID batch=UUID.fromString(id(10));var initial=new Alarm(8,-1,due,Optional.of(new Batch(batch,now,due)));
        Path dir=Files.createTempDirectory("ordinary-owned-ack-");
        try{
            var store=new OrganiserStore(dir.resolve("organiser").toFile());
            store.merge(plan.projectedEntries().stream().map(OwnedReminderPlanTest::live).toList());
            var live=store.snapshot();var opts=Set.of(id(2));
            for(Fault fault:Fault.values()){
                var mem=new Memory(initial,fault);var svc=new Service(fault);
                if(fault==Fault.NONE)verify(recover(mem,svc,b,marker,recovered,live,now,Z,true,true,opts).status()==Status.SUBMITTED_ACKNOWLEDGED,"Normal submit");
                else reject(()->recover(mem,svc,b,marker,recovered,live,now,Z,true,true,opts));
                boolean acked=fault==Fault.NONE||fault==Fault.AFTER_ACK;
                verify(mem.state.outbox().isEmpty()==acked,"Outbox retained until acknowledgement");
                verify(mem.state.marks().equals(due)&&mem.state.generation()==8&&mem.state.pending()==-1,"No ledger or alarm change");
                var reopened=new Memory(mem.state,Fault.NONE);svc.fault=Fault.NONE;
                var retry=recover(reopened,svc,b,marker,recovered,live,now,Z,true,true,opts);
                verify(retry.status()==(acked?Status.NO_OUTBOX:(fault==Fault.AFTER_SUBMIT||fault==Fault.BEFORE_ACK)?Status.ACTIVE_ACKNOWLEDGED:Status.SUBMITTED_ACKNOWLEDGED),"Retry evidence");
                verify(reopened.state.outbox().isEmpty()&&reopened.state.marks().equals(due),"Retry complete");
                verify(svc.submits==1&&svc.active.equals(batch)&&svc.lastCount==2,"Single modeled submission while active");
                verify(mem.commits+reopened.commits==1,"One acknowledgement");
            }
            var mem=new Memory(initial,Fault.NONE);var svc=new Service(Fault.NONE);
            verify(recover(mem,svc,b,marker,recovered,live,now,Z,false,true,opts).status()==Status.DEFERRED,"Disabled");
            verify(recover(mem,svc,b,marker,recovered,live,now,Z,true,false,opts).status()==Status.DEFERRED,"Denied");
            svc.active=UUID.fromString(id(11));
            verify(recover(mem,svc,b,marker,recovered,live,now,Z,true,true,opts).status()==Status.OTHER_ACTIVE,"Do not overwrite unrelated batch");
            verify(mem.state.equals(initial)&&svc.submits==0,"Deferred state retained");
            svc.active=null;
            verify(recover(mem,svc,b,marker,recovered,live,now+ReminderPlan.MAX_LATE+1,Z,true,true,opts).status()==Status.EXPIRED,"Expired classification");
            verify(mem.state.outbox().isEmpty()&&mem.state.marks().equals(due)&&svc.submits==0,"Expiry is not submission");
            var clock=new Memory(initial,Fault.NONE);
            verify(recover(clock,svc,b,marker,recovered,live,now-1,Z,true,true,opts).status()==Status.SUBMITTED_ACKNOWLEDGED,"Clock rollback preserves reservation");
            var eventDue=Map.of(id(2),LocalDateTime.parse(time));
            var eventOnly=new Memory(new Alarm(8,-1,eventDue,Optional.of(new Batch(batch,now,eventDue))),Fault.NONE);
            svc.active=null;
            verify(recover(eventOnly,svc,b,marker,recovered,live,now,Z,true,true,Set.of()).status()==Status.NO_ELIGIBLE,"Revoked opt-in");
            verify(eventOnly.state.marks().equals(eventDue)&&eventOnly.state.outbox().isEmpty(),"Ineligible retains marks");
            var importDue=Map.of(id(3),LocalDateTime.parse(time));
            var bad=new Memory(new Alarm(8,-1,importDue,Optional.of(new Batch(batch,now,importDue))),Fault.NONE);
            reject(()->recover(bad,svc,b,marker,recovered,live,now,Z,true,true,opts));
            verify(bad.commits==0,"Unowned reservation never cleared");
            // Explicitly retain the existing policy's irreducible ambiguity:
            // notification accepted, acknowledgement interrupted, user dismisses
            // before restart. An absent active marker can cause resubmission.
            var uncertain=new Memory(initial,Fault.NONE);var dismissed=new Service(Fault.AFTER_SUBMIT);
            reject(()->recover(uncertain,dismissed,b,marker,recovered,live,now,Z,true,true,opts));
            dismissed.active=null;dismissed.fault=Fault.NONE;
            verify(recover(uncertain,dismissed,b,marker,recovered,live,now,Z,true,true,opts).status()==Status.SUBMITTED_ACKNOWLEDGED,"Absent marker retries");
            verify(dismissed.submits==2,"Known duplicate submission counterexample");
        }finally{try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
        System.out.println("PASS owned alert acknowledgement: "+assertions+" assertions; 6 interruption cases; dismissal ambiguity retained; simulated service only");
    }
}
