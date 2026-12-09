package org.relay.home;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import org.relay.backup.*;
import org.relay.journal.*;
import org.relay.restore.ReminderRestorePolicy;
import static org.relay.journal.JournalMachine.*;
import static org.relay.home.OwnedReminderPlanTest.*;
import org.relay.home.OwnedAlertReservation.Alarm;
import org.relay.home.OwnedAlertReservation.AtomicAlarm;

/** Composition test, not a production coordinator. Real organiser bytes and
 * host journal, simulated alarm persistence/notice service, explicit fixtures
 * for absent People/settings images, provisioning and commit receipt. */
public final class RestoreSequenceTest {
    static int assertions;
    static void verify(boolean ok,String reason){assertions++;if(!ok)throw new AssertionError(reason);}
    interface Task{void run()throws IOException;}
    static void refuse(Task t)throws IOException{assertions++;try{t.run();throw new AssertionError("Expected refusal");}catch(IOException expected){}}
    static String digest(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    static Map<Target,Image> images(byte[] bytes)throws Exception{
        var result=new EnumMap<Target,Image>(Target.class);
        for(Target t:Target.values())result.put(t,Image.absent());
        result.put(Target.ORGANISER,new Image(true,bytes.length,digest(bytes)));
        return result;
    }
    static void advance(OwnedJournalLifecycle l,State from,State to)throws IOException{l.advance(from,to);}
    static final class Memory implements AtomicAlarm {
        Alarm state;boolean uncertain;int writes;
        Memory(Alarm state){this.state=state;}
        public Alarm read(){return state;}
        public void replace(Alarm expected,Alarm next)throws IOException{
            if(!state.equals(expected))throw new IOException("Stale alarm");
            state=next;writes++;
            if(uncertain){uncertain=false;throw new IOException("Uncertain atomic commit");}
        }
    }
    static final class Notices implements OwnedAlertAcknowledgement.Notices {
        UUID active;int submissions;boolean uncertain;
        public OwnedAlertAcknowledgement.Active inspect(UUID batch){
            return active==null?OwnedAlertAcknowledgement.Active.ABSENT:
                active.equals(batch)?OwnedAlertAcknowledgement.Active.MATCH:OwnedAlertAcknowledgement.Active.OTHER;
        }
        public void submit(UUID batch,int count)throws IOException{
            if(count!=1)throw new AssertionError("Unexpected reservation count");
            active=batch;submissions++;
            if(uncertain){uncertain=false;throw new IOException("Uncertain notification submission");}
        }
    }
    // All fixture writes are explicit. Stage promotion here models the file
    // boundary, not the future production multi-store promotion adapter.
    public static void main(String[] args)throws Exception{
        String due="2026-12-09T10:00",future="2026-12-09T10:05";
        long pending=epoch(due),startMillis=pending+30000,now=pending+60000;
        var original=List.of(row(id(1),"REMINDER",due));
        String json="{\"schema\":1,\"entries\":["+row(id(2),"REMINDER",due,false)+","+row(id(3),"REMINDER",future,false)+"]}";
        byte[] raw=json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var decoded=BackupCodec.decode(new ByteArrayInputStream(raw));
        var skips=Map.<MergePlanner.Key,MergePlanner.Skip>of();
        var start=Start.capture(startMillis,Z);var tx=UUID.fromString(id(9));
        var optIns=Set.<String>of();var choices=new ReminderRestorePolicy.Choices(true,false,optIns,true,false);
        var context=new ReminderRestorePolicy.Context("snapshot",startMillis,Z,startMillis,Z,true,Map.of(),Map.of(),Map.of());
        var all=EnumSet.allOf(Target.class);
        for(int cut=0;cut<4;cut++){
            Path dir=Files.createTempDirectory("ordinary-restore-sequence-");
            try{
                Path livePath=dir.resolve("live.properties"),staged=dir.resolve("staged.properties");
                var store=new OrganiserStore(livePath.toFile());store.merge(original.stream().map(OwnedReminderPlanTest::live).toList());
                byte[] before=Files.readAllBytes(livePath);
                var snapshot=new MergePlanner.Snapshot("snapshot",true,original,List.of(),Set.of(),optIns,true,false,Set.of(),Map.of("schema","1","count","0"),before.length,0,30);
                var plan=MergePlanner.plan(decoded,snapshot,skips,new MergePlanner.PropertiesEstimator());
                var stage=new OrganiserStore(staged.toFile());
                stage.merge(plan.projectedEntries().stream().map(OwnedReminderPlanTest::live).toList());
                byte[] after=Files.readAllBytes(staged);
                var owner=RestoreOwnership.derive(decoded,snapshot,skips,start,tx,7,pending);
                var b=ReviewBinding.captureVerifiedSource(new ByteArrayInputStream(raw),digest(raw),snapshot,skips,plan,choices,context,start,tx,7,pending,images(before),images(after));
                var prepared=prepare(b,Marker.of(b),images(before),all,all,true);
                Path journal=Files.createDirectory(dir.resolve("journal"));
                Files.write(journal.resolve("lifecycle"),LifecycleGate.encode(LifecycleGate.Gate.provisionedIdle()));
                var alarm=new Memory(new Alarm(7,pending,Map.of(),Optional.empty()));
                var service=new Notices();UUID batch=UUID.fromString(id(10));
                try(var storage=new FileCheckpointStorage(journal)){
                    var lifecycle=new OwnedJournalLifecycle(storage);
                    lifecycle.begin(b,owner);lifecycle.initialize(prepared,owner);lifecycle.activate(prepared);
                    var applying=beginApply(prepared);advance(lifecycle,prepared,applying);
                    Files.write(livePath,after);
                    var promoted=promotionVerified(applying,Target.ORGANISER,images(Files.readAllBytes(livePath)).get(Target.ORGANISER));
                    if(cut!=0)advance(lifecycle,applying,promoted);
                    // Cut 0: live image promoted but not checkpointed.
                    if(cut>=2){
                        var p2=promotionVerified(promoted,Target.PEOPLE,Image.absent());advance(lifecycle,promoted,p2);
                        var p3=promotionVerified(p2,Target.SETTINGS,Image.absent());advance(lifecycle,p2,p3);
                        // Receipt is a synthetic fixture, not an independently durable receipt.
                        var committed=commit(p3,images(Files.readAllBytes(livePath)),digest(after),true);advance(lifecycle,p3,committed);
                        var replan=beginReplan(committed);advance(lifecycle,committed,replan);
                    }
                    // Reserve original due reminder after the actual organiser promotion.
                    var opened=lifecycle.reopen();
                    alarm.uncertain=cut==1;
                    if(cut==1)refuse(()->OwnedAlertReservation.reserve(alarm,b,Marker.of(b),opened.ownership(),store.snapshot(),7,now,Z,true,true,optIns,batch));
                    else verify(OwnedAlertReservation.reserve(alarm,b,Marker.of(b),opened.ownership(),store.snapshot(),7,now,Z,true,true,optIns,batch).status()==OwnedAlertReservation.Status.RESERVED,"Reservation");
                    verify(alarm.state.outbox().orElseThrow().occurrences().keySet().equals(Set.of(id(1))),"No historical import replay");
                    verify(alarm.state.pending()==-1&&alarm.state.generation()==8,"Original generation consumed with outbox");
                    if(cut==3){
                        service.uncertain=true;
                        refuse(()->OwnedAlertAcknowledgement.recover(alarm,service,b,Marker.of(b),opened.ownership(),store.snapshot(),now,Z,true,true,optIns));
                    }
                }
                try(var storage=new FileCheckpointStorage(journal)){
                    var lifecycle=new OwnedJournalLifecycle(storage);var opened=lifecycle.reopen();
                    var gate=lifecycle.read();
                    var marker=new Marker(gate.transaction(),gate.bindingDigest());var state=opened.state();
                    var next=JournalMachine.recover(new Evidence(marker,state,false,images(Files.readAllBytes(livePath)),all,all,cut>=2,false,false));
                    verify(next.next()==(cut<2?Next.ROLLBACK:Next.REPLAN_FORWARD),"Correct irreversible recovery direction");
                    if(cut<2){
                        var rolling=beginRollback(state);advance(lifecycle,state,rolling);
                        Files.write(livePath,before);
                        var rolled=rollbackVerified(rolling,images(Files.readAllBytes(livePath)));advance(lifecycle,rolling,rolled);state=rolled;
                    }
                    verify(Arrays.equals(Files.readAllBytes(livePath),cut<2?before:after),"Exact organiser image");
                    var result=OwnedAlertAcknowledgement.recover(alarm,service,state.binding(),marker,opened.ownership(),store.snapshot(),now,Z,true,true,optIns);
                    verify(result.status()==(cut==3?OwnedAlertAcknowledgement.Status.ACTIVE_ACKNOWLEDGED:OwnedAlertAcknowledgement.Status.SUBMITTED_ACKNOWLEDGED),"Recovered acknowledgement");
                    verify(service.submissions==1&&alarm.state.outbox().isEmpty(),"One modeled submission while active");
                    verify(alarm.state.marks().keySet().equals(Set.of(id(1))),"Only original mark, no alarm rewind");
                    if(cut>=2){
                        var futurePlan=OwnedFuturePlan.propose(state.binding(),marker,opened.ownership(),store.snapshot(),alarm.state,now,Z,true,true,optIns,Map.of());
                        verify(futurePlan.status()==OwnedFuturePlan.Status.READY&&futurePlan.next()==epoch(future),"Future import resumes");
                        verify(futurePlan.absoluteBoundaries().get(id(2))==startMillis&&!futurePlan.absoluteBoundaries().containsKey(id(1)),"Only ADD cutoff");
                    }else{
                        // Current forward planner correctly refuses missing ADD on rollback.
                        refuse(()->OwnedFuturePlan.propose(b,marker,opened.ownership(),store.snapshot(),alarm.state,now,Z,true,true,optIns,Map.of()));
                        verify(store.snapshot().entries.size()==1,"Rollback kept original only");
                    }
                    // Do not manufacture alertsSafe or terminal proof merely
                    // because simulated acknowledgement and a proposal succeeded.
                    verify(!lifecycle.reopen().state().alertsSafe(),"No fake terminal alert proof");
                    verify(lifecycle.read().phase()==LifecycleGate.Phase.ACTIVE,"No premature cleanup");
                }
            }finally{try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
        }
        System.out.println("PASS composed restore sequence: "+assertions+" assertions; four host interruption fixtures; simulated alarm/notice evidence; cleanup held");
    }
}
