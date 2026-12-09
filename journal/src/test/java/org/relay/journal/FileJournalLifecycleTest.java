package org.relay.journal;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

public final class FileJournalLifecycleTest {
    static int checks;
    static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    interface Task{void run()throws IOException;}
    static void reject(Task task)throws IOException{checks++;try{task.run();throw new AssertionError("Expected rejection");}catch(IOException expected){}}
    static void remove(Path dir)throws IOException{
        try(var files=Files.walk(dir)){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}
    }
    static void advance(FileJournalLifecycle lifecycle,Binding b,Marker m,State... states)throws IOException{
        for(int i=1;i<states.length;i++)lifecycle.advance(b,m,states[i-1],states[i]);
    }
    static void provision(Path dir)throws IOException{
        // Fixture only: trusted first-install evidence is not implemented.
        Files.write(dir.resolve("lifecycle"),LifecycleGate.encode(LifecycleGate.Gate.provisionedIdle()));
    }
    public static void main(String[] args)throws Exception{
        var images=new EnumMap<Target,Image>(Target.class);
        for(Target t:Target.values())images.put(t,Image.absent());
        String h="0".repeat(64);
        var b=new Binding(UUID.fromString("00000000-0000-0000-0000-000000000001"),
            Start.capture(1000,ZoneOffset.UTC),h,h,h,h,h,images,images);
        var m=Marker.of(b);var all=EnumSet.allOf(Target.class);
        var prepared=prepare(b,m,b.before(),all,all,true);
        var applying=beginApply(prepared);
        var p1=promotionVerified(applying,Target.ORGANISER,b.after().get(Target.ORGANISER));
        var p2=promotionVerified(p1,Target.PEOPLE,b.after().get(Target.PEOPLE));
        var p3=promotionVerified(p2,Target.SETTINGS,b.after().get(Target.SETTINGS));
        var committed=commit(p3,b.after(),"a".repeat(64),true);
        var replanning=beginReplan(committed);var safe=alertsVerified(replanning,true);
        var cleanup=beginCleanup(safe,true);
        var rolling=beginRollback(applying);var rolled=rollbackVerified(rolling,b.before());
        var rolledSafe=alertsVerified(rolled,true);var rollbackCleanup=beginCleanup(rolledSafe,false);
        for(boolean forward:new boolean[]{false,true})for(int cut=0;cut<=3;cut++){
            Path dir=Files.createTempDirectory("ordinary-lifecycle-");
            try {
                var proof=new LifecycleGate.Terminal(forward?cleanup:rollbackCleanup,"b".repeat(64));
                var changed=new LifecycleGate.Terminal(proof.state(),"c".repeat(64));
                try(var s=new FileCheckpointStorage(dir)){
                    var l=new FileJournalLifecycle(s);
                    reject(l::read);reject(()->l.begin(b));
                    provision(dir);
                    check(l.read().phase()==LifecycleGate.Phase.IDLE,"Fixture idle");
                    l.begin(b);
                    check(l.read().phase()==LifecycleGate.Phase.PREPARING,"Preparing published");
                    reject(()->l.activeState(b,m));reject(()->l.activate(prepared));
                    // Seed the exact partial initial slot (models interruption).
                    Files.write(dir.resolve("slot-b"),JournalFrame.encode(prepared));
                }
                try(var s=new FileCheckpointStorage(dir)){
                    var l=new FileJournalLifecycle(s);
                    check(l.read().phase()==LifecycleGate.Phase.PREPARING,"Restart preparation");
                    l.initialize(prepared);l.initialize(prepared);
                    reject(()->l.advance(b,m,prepared,applying));
                    l.activate(prepared);
                    check(l.activeState(b,m).equals(prepared),"Verified activation");
                    reject(()->l.begin(b));
                    if(forward)advance(l,b,m,prepared,applying,p1,p2,p3,committed,replanning,safe,cleanup);
                    else advance(l,b,m,prepared,applying,rolling,rolled,rolledSafe,rollbackCleanup);
                    l.beginCleanup(b,m,proof);
                    check(l.read().phase()==LifecycleGate.Phase.CLEANING,"Cleanup gate published");
                    reject(()->l.activeState(b,m));reject(()->l.remove(0,changed));reject(()->l.finish(proof));
                    for(int i=0;i<cut;i++)l.remove(i,proof);
                }
                try(var s=new FileCheckpointStorage(dir)){
                    var l=new FileJournalLifecycle(s);
                    check(l.read().phase()==LifecycleGate.Phase.CLEANING,"Cleanup survives restart");
                    reject(()->l.finish(changed));
                    for(int i=0;i<3;i++)l.remove(i,proof); // repeated deletion safe
                    l.finish(proof);
                    check(l.read().phase()==LifecycleGate.Phase.IDLE&&s.recoveryFilesAbsent(),"Idle only after absence");
                    reject(()->l.remove(0,proof));
                }
            }finally{remove(dir);}
        }
        Path dir=Files.createTempDirectory("ordinary-lifecycle-invalid-");
        try(var s=new FileCheckpointStorage(dir)){
            var l=new FileJournalLifecycle(s);provision(dir);
            Files.write(dir.resolve("slot-a"),new byte[]{1});
            reject(l::read);reject(()->l.begin(b));
            Files.delete(dir.resolve("slot-a"));l.begin(b);
            Files.write(dir.resolve("slot-b"),new byte[]{1});
            reject(()->l.initialize(prepared));reject(()->l.activate(prepared));
            check(l.read().phase()==LifecycleGate.Phase.PREPARING,"Bad seed does not clear owner");
        }finally{remove(dir);}
        byte[] idle=LifecycleGate.encode(LifecycleGate.Gate.provisionedIdle());
        check(idle.length==LifecycleGate.BYTES,"Gate size");
        for(int i=0;i<idle.length;i++){byte[] prefix=Arrays.copyOf(idle,i);reject(()->LifecycleGate.decode(new ByteArrayInputStream(prefix)));}
        for(int i=0;i<idle.length;i++)for(int bit=0;bit<8;bit++){
            byte[] broken=idle.clone();broken[i]^=(byte)(1<<bit);
            reject(()->LifecycleGate.decode(new ByteArrayInputStream(broken)));
        }
        System.out.println("PASS host lifecycle: "+checks+" assertions; 8 terminal cleanup combinations; fixture provisioning and interruption only");
    }
}
