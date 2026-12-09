package org.relay.journal;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

public final class StoredLifecycleTest {
    static int checks;
    static void check(boolean ok,String reason){checks++;if(!ok)throw new AssertionError(reason);}
    interface Task{void run()throws IOException;}
    static void reject(Task task)throws IOException{checks++;try{task.run();throw new AssertionError("Expected rejection");}catch(IOException expected){}}
    public static void main(String[] args)throws Exception{
        var images=new EnumMap<Target,Image>(Target.class);for(Target t:Target.values())images.put(t,Image.absent());
        String h="a".repeat(64);
        var b=new Binding(UUID.fromString("00000000-0000-0000-0000-000000000001"),
            Start.capture(1000,ZoneOffset.UTC),h,h,h,h,h,images,images);
        var m=Marker.of(b);var all=EnumSet.allOf(Target.class);
        var prepared=prepare(b,m,b.before(),all,all,true);var applying=beginApply(prepared);
        var rolling=beginRollback(applying);var rolled=rollbackVerified(rolling,b.before());
        var safe=alertsVerified(rolled,true);var cleanup=beginCleanup(safe,false);
        var proof=new LifecycleGate.Terminal(cleanup,"b".repeat(64));
        for(int cut=0;cut<5;cut++){
            Path dir=Files.createTempDirectory("ordinary-stored-lifecycle-");
            try{
                Files.write(dir.resolve("lifecycle"),LifecycleGate.encode(LifecycleGate.Gate.provisionedIdle()));
                try(var storage=new FileCheckpointStorage(dir)){
                    var l=new FileJournalLifecycle(storage);
                    l.begin(b);
                    check(Files.isRegularFile(dir.resolve("binding")),"Binding persisted during preparation");
                    reject(l::reopenActive);
                    if(cut==0)Files.delete(dir.resolve("binding"));
                    if(cut==1){l.initialize(prepared);Files.delete(dir.resolve("binding"));reject(()->l.initialize(prepared));}
                    if(cut==2){byte[] changed=BindingFrame.encode(b);changed[0]^=1;Files.write(dir.resolve("binding"),changed);reject(()->l.initialize(prepared));}
                    if(cut==1||cut==2)continue;
                    l.initialize(prepared);l.activate(prepared);
                }
                try(var storage=new FileCheckpointStorage(dir)){
                    var l=new FileJournalLifecycle(storage);
                    check(l.reopenActive().equals(prepared),"Reopen from stored authority");
                    l.advance(b,m,prepared,applying);l.advance(b,m,applying,rolling);
                    l.advance(b,m,rolling,rolled);l.advance(b,m,rolled,safe);l.advance(b,m,safe,cleanup);
                    check(l.reopenActive().equals(cleanup),"Reopen latest state");
                    l.beginCleanup(b,m,proof);
                    reject(l::reopenActive);
                    reject(()->l.finish(proof));
                    check(Files.isRegularFile(dir.resolve("binding")),"Binding retained until checkpoint cleanup");
                    for(int i=0;i<3;i++)l.remove(i,proof);
                    if(cut==3)Files.delete(dir.resolve("binding"));
                }
                try(var storage=new FileCheckpointStorage(dir)){
                    var l=new FileJournalLifecycle(storage);
                    check(l.read().phase()==LifecycleGate.Phase.CLEANING,"Cleaning survives restart");
                    l.finish(proof);
                    check(l.read().phase()==LifecycleGate.Phase.IDLE&&storage.recoveryFilesAbsent(),"Finish clears only after verified absence");
                    reject(l::reopenActive);
                }
            }finally{try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
        }
        Path dir=Files.createTempDirectory("ordinary-stored-invalid-");
        try(var storage=new FileCheckpointStorage(dir)){
            Files.write(dir.resolve("lifecycle"),LifecycleGate.encode(LifecycleGate.Gate.provisionedIdle()));
            var l=new FileJournalLifecycle(storage);
            Files.write(dir.resolve("binding"),BindingFrame.encode(b));reject(l::read);
            Files.delete(dir.resolve("binding"));l.begin(b);l.initialize(prepared);l.activate(prepared);
            Files.delete(dir.resolve("binding"));reject(l::reopenActive);reject(()->l.advance(b,m,prepared,applying));
            check(l.read().phase()==LifecycleGate.Phase.ACTIVE,"Missing binding does not clear gate");
        }finally{try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
        System.out.println("PASS stored lifecycle: "+checks+" assertions; host restart fixtures only");
    }
}
