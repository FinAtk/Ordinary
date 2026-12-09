package org.relay.journal;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

public final class BindingFrameTest {
    static int checks;
    static void check(boolean ok,String reason){checks++;if(!ok)throw new AssertionError(reason);}
    interface Task{void run()throws IOException;}
    static void reject(Task task)throws IOException{checks++;try{task.run();throw new AssertionError("Expected rejection");}catch(IOException expected){}}
    static InputStream stream(byte[] b){return new ByteArrayInputStream(b);}
    static Binding with(Binding b,Start start,String review,Map<Target,Image> after){
        return new Binding(b.transaction(),start,review,b.selection(),b.choices(),b.snapshot(),b.obligations(),b.before(),after);
    }
    public static void main(String[] args)throws Exception{
        var before=new EnumMap<Target,Image>(Target.class);
        before.put(Target.ORGANISER,new Image(true,2097152,"a".repeat(64)));
        before.put(Target.PEOPLE,Image.absent());
        before.put(Target.SETTINGS,new Image(true,0,"b".repeat(64)));
        var after=new EnumMap<Target,Image>(before);
        after.put(Target.PEOPLE,new Image(true,4194304,"c".repeat(64)));
        var start=Start.capture(Instant.parse("2026-04-04T16:30:00Z").toEpochMilli(),ZoneId.of("Australia/Melbourne"));
        var b=new Binding(UUID.fromString("00000000-0000-0000-0000-000000000001"),start,
            "1".repeat(64),"2".repeat(64),"3".repeat(64),"4".repeat(64),"5".repeat(64),before,after);
        var gate=LifecycleGate.begin(LifecycleGate.Gate.provisionedIdle(),b,true);
        byte[] frame=BindingFrame.encode(b);
        check(frame.length<=BindingFrame.MAX_BYTES,"Frame bound");
        check(BindingFrame.decode(stream(frame),gate).equals(b),"Round trip");
        reject(()->BindingFrame.decode(stream(frame),null));
        reject(()->BindingFrame.decode(stream(frame),LifecycleGate.Gate.provisionedIdle()));
        var changed=with(b,start,"6".repeat(64),after);
        reject(()->BindingFrame.decode(stream(BindingFrame.encode(changed)),gate));
        var shifted=with(b,Start.capture(start.epochMillis()+3600000,ZoneId.of(start.zone())),b.review(),after);
        reject(()->BindingFrame.decode(stream(BindingFrame.encode(shifted)),gate));
        var alteredAfter=new EnumMap<Target,Image>(after);alteredAfter.put(Target.PEOPLE,new Image(true,1,"d".repeat(64)));
        reject(()->BindingFrame.decode(stream(BindingFrame.encode(with(b,start,b.review(),alteredAfter))),gate));
        var oversized=new EnumMap<Target,Image>(after);oversized.put(Target.ORGANISER,new Image(true,2097153,"a".repeat(64)));
        reject(()->BindingFrame.encode(with(b,start,b.review(),oversized)));
        for(int i=0;i<frame.length;i++){byte[] prefix=Arrays.copyOf(frame,i);reject(()->BindingFrame.decode(stream(prefix),gate));}
        for(int i=0;i<frame.length;i++)for(int bit=0;bit<8;bit++){
            byte[] bad=frame.clone();bad[i]^=(byte)(1<<bit);reject(()->BindingFrame.decode(stream(bad),gate));
        }
        reject(()->BindingFrame.decode(stream(Arrays.copyOf(frame,frame.length+1)),gate));
        var huge=new ByteArrayInputStream(new byte[1000000]);
        reject(()->BindingFrame.decode(huge,gate));
        check(huge.available()==1000000-BindingFrame.MAX_BYTES-1,"Bounded read");
        // Persist independently in a host fixture, reconstruct without retaining
        // the original Binding object as a decoder argument. No durable creation proof.
        Path dir=Files.createTempDirectory("ordinary-binding-frame-");
        try{
            var all=EnumSet.allOf(Target.class);var prepared=prepare(b,Marker.of(b),before,all,all,true);
            var active=LifecycleGate.activate(gate,prepared,prepared);
            Files.write(dir.resolve("binding"),frame);Files.write(dir.resolve("lifecycle"),LifecycleGate.encode(active));
            Files.write(dir.resolve("slot-b"),JournalFrame.encode(prepared));
            Files.write(dir.resolve("checkpoint"),CheckpointStore.encode(JournalFrame.checkpointFor(prepared)));
            LifecycleGate.Gate observed;
            try(InputStream in=Files.newInputStream(dir.resolve("lifecycle"))){observed=LifecycleGate.decode(in);}
            Binding reconstructed;
            try(InputStream in=Files.newInputStream(dir.resolve("binding"))){reconstructed=BindingFrame.decode(in,observed);}
            check(reconstructed.equals(b)&&reconstructed!=b,"Reconstructed original binding");
            var marker=new Marker(observed.transaction(),observed.bindingDigest());
            try(var storage=new FileCheckpointStorage(dir)){
                check(CheckpointStore.read(storage,reconstructed,marker).equals(prepared),"Recover checkpoint with reconstructed binding");
            }
            Files.delete(dir.resolve("binding"));
            reject(()->{try(InputStream in=Files.newInputStream(dir.resolve("binding"))){BindingFrame.decode(in,observed);}});
        }finally{try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
        System.out.println("PASS immutable binding frame: "+checks+" assertions; "+frame.length+" bytes; host reconstruction fixture only");
    }
}
