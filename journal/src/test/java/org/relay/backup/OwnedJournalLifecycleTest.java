package org.relay.backup;

import org.relay.journal.*;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static org.relay.backup.BackupCodecTest.*;
import static org.relay.backup.MergePlannerTest.*;
import static org.relay.journal.JournalMachine.*;

public final class OwnedJournalLifecycleTest {
    static int checks;
    static void verify(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    interface Task{void run()throws IOException;}
    static void reject(Task t)throws IOException{checks++;try{t.run();throw new AssertionError("Expected rejection");}catch(IOException expected){}}
    static String row(String id,String when){return "{\"id\":"+quote(id)+",\"kind\":\"REMINDER\",\"title\":\"Test\",\"body\":\"\",\"when\":"+quote(when)+",\"carrier\":\"\",\"done\":false}";}
    public static void main(String[] args)throws Exception{
        String when="2026-12-09T10:00:00",old=uid(1),added=uid(2);
        var snapshot=snap(List.of(new MergePlanner.Entry(old,"REMINDER","Test","",when,"",false)),List.of(),Set.of());
        var incoming=legacyRecords(row(old,when),row(added,when));
        var tx=UUID.fromString(uid(9));
        var start=Start.capture(Instant.parse("2026-12-09T10:01:00Z").toEpochMilli(),ZoneOffset.UTC);
        long pending=Instant.parse("2026-12-09T10:00:00Z").toEpochMilli();
        var ownership=RestoreOwnership.derive(incoming,snapshot,Map.of(),start,tx,7,pending);
        var changed=RestoreOwnership.derive(incoming,snapshot,Map.of(),start,tx,8,pending);
        var images=new EnumMap<Target,Image>(Target.class);for(Target t:Target.values())images.put(t,Image.absent());
        String h="0".repeat(64);var b=new Binding(tx,start,h,h,h,h,ownership.digest(),images,images);
        var all=EnumSet.allOf(Target.class);var prepared=prepare(b,Marker.of(b),b.before(),all,all,true);
        var applying=beginApply(prepared);var rolling=beginRollback(applying);var rolled=rollbackVerified(rolling,b.before());
        var safe=alertsVerified(rolled,true);var cleanup=beginCleanup(safe,false);
        var proof=new LifecycleGate.Terminal(cleanup,"a".repeat(64));
        for(int cut=0;cut<6;cut++){
            Path dir=Files.createTempDirectory("ordinary-owned-lifecycle-");
            try{
                Files.write(dir.resolve("lifecycle"),LifecycleGate.encode(LifecycleGate.Gate.provisionedIdle()));
                try(var storage=new FileCheckpointStorage(dir)){
                    var l=new OwnedJournalLifecycle(storage);
                    reject(()->l.begin(b,changed));verify(l.read().phase()==LifecycleGate.Phase.IDLE,"Bad ownership changed gate");
                    l.begin(b,ownership);verify(Files.isRegularFile(dir.resolve("ownership")),"Ownership persisted");
                    if(cut==0)Files.delete(dir.resolve("ownership")); // before first checkpoint
                    if(cut==1){l.initialize(prepared,ownership);Files.delete(dir.resolve("ownership"));reject(()->l.initialize(prepared,ownership));reject(()->l.activate(prepared));continue;}
                    if(cut==2){Files.write(dir.resolve("ownership"),changed.encode());reject(()->l.initialize(prepared,ownership));continue;}
                    l.initialize(prepared,ownership);l.activate(prepared);
                }
                try(var storage=new FileCheckpointStorage(dir)){
                    var l=new OwnedJournalLifecycle(storage);
                    if(cut==3){Files.delete(dir.resolve("ownership"));reject(l::reopen);reject(()->l.advance(prepared,applying));verify(l.read().phase()==LifecycleGate.Phase.ACTIVE,"Missing ownership clears active gate");continue;}
                    var opened=l.reopen();
                    verify(opened.state().equals(prepared),"Reopened state");
                    verify(opened.ownership().oldGenerationMayConsider(old,7),"Old obligation preserved");
                    verify(!opened.ownership().oldGenerationMayConsider(added,7),"Imported history excluded");
                    l.advance(prepared,applying);l.advance(applying,rolling);l.advance(rolling,rolled);
                    l.advance(rolled,safe);l.advance(safe,cleanup);l.beginCleanup(proof);
                    reject(()->l.finish(proof));verify(Files.exists(dir.resolve("ownership")),"Ownership removed too early");
                    for(int i=0;i<3;i++)l.remove(i,proof);
                    if(cut==4)Files.delete(dir.resolve("ownership")); // after checkpoint deletion, before idle
                }
                try(var storage=new FileCheckpointStorage(dir)){
                    var l=new OwnedJournalLifecycle(storage);
                    verify(l.read().phase()==LifecycleGate.Phase.CLEANING,"Cleanup persists");
                    l.finish(proof);verify(l.read().phase()==LifecycleGate.Phase.IDLE,"Cleanup complete");
                    verify(!Files.exists(dir.resolve("ownership"))&&!Files.exists(dir.resolve("binding")),"Owned records removed");
                }
            }finally{try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
        }
        System.out.println("PASS managed ownership lifecycle: "+checks+" assertions; six host restart/corruption fixtures; no scheduler evidence");
    }
}
