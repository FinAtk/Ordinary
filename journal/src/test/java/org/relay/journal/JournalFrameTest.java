package org.relay.journal;

import java.io.*;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

public final class JournalFrameTest {
    static int checks;
    static void check(boolean yes,String reason){checks++;if(!yes)throw new AssertionError(reason);}
    interface Task{void run()throws IOException;}
    static void reject(Task task)throws IOException {
        checks++;try{task.run();throw new AssertionError("Expected invalid frame");}catch(IOException expected){}
    }
    static Binding binding(long epoch,UUID id) {
        var images=new EnumMap<Target,Image>(Target.class);
        for(var t:Target.values())images.put(t,Image.absent());
        String h="0".repeat(64);
        return new Binding(id,Start.capture(epoch,ZoneOffset.UTC),h,h,h,h,h,images,images);
    }
    static State read(byte[] bytes,Binding b,Marker m,JournalFrame.Checkpoint c)throws IOException {
        return JournalFrame.decode(new ByteArrayInputStream(bytes),b,m,c);
    }
    static byte[] resign(byte[] bytes)throws Exception {
        var result=bytes.clone();var md=MessageDigest.getInstance("SHA-256");
        System.arraycopy(md.digest(Arrays.copyOf(result,98)),0,result,98,32);return result;
    }
    static JournalFrame.Checkpoint syntheticCheckpoint(State state,byte[] frame)throws Exception {
        return new JournalFrame.Checkpoint(state.binding().transaction(),state.sequence(),state.outcome(),
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(frame)));
    }
    public static void main(String[] args)throws Exception {
        var id=UUID.fromString("00000000-0000-0000-0000-000000000001");
        var b=binding(1000,id);var m=Marker.of(b);var all=EnumSet.allOf(Target.class);
        var prepared=prepare(b,m,b.before(),all,all,true);
        var applying=beginApply(prepared);
        var applyingPartial=promotionVerified(applying,Target.ORGANISER,b.after().get(Target.ORGANISER));
        var rolling=beginRollback(applyingPartial);
        var rolled=rollbackVerified(rolling,b.before());
        var rollbackSafe=alertsVerified(rolled,true);
        var rollbackCleanup=beginCleanup(rollbackSafe,false);
        var applied=applyingPartial;
        for(Target t:all)applied=promotionVerified(applied,t,b.after().get(t));
        var committed=commit(applied,b.after(),"a".repeat(64),true);
        var replanning=beginReplan(committed);
        var forwardSafe=alertsVerified(replanning,true);
        var forwardCleanup=beginCleanup(forwardSafe,true);
        for(var s:List.of(prepared,applying,applyingPartial,rolling,rolled,rollbackSafe,
                         rollbackCleanup,applied,committed,replanning,forwardSafe,forwardCleanup)) {
            byte[] data=JournalFrame.encode(s);
            check(data.length==JournalFrame.FRAME_BYTES,"Exact size");
            check(s.equals(read(data,b,m,JournalFrame.checkpointFor(s))),"Round trip");
        }
        byte[] frame=JournalFrame.encode(committed);
        var proof=JournalFrame.checkpointFor(committed);
        for(int i=0;i<frame.length;i++){
            byte[] shortFrame=Arrays.copyOf(frame,i);
            reject(()->read(shortFrame,b,m,proof));
        }
        for(int i=0;i<frame.length;i++)for(int bit=0;bit<8;bit++){
            byte[] broken=frame.clone();broken[i]^=(byte)(1<<bit);
            reject(()->read(broken,b,m,proof));
        }
        reject(()->read(Arrays.copyOf(frame,frame.length+1),b,m,proof));
        reject(()->read(frame,b,m,null));
        reject(()->read(frame,b,null,proof));
        reject(()->read(frame,null,m,proof));
        reject(()->read(JournalFrame.encode(prepared),b,m,proof));
        reject(()->read(frame,b,m,JournalFrame.checkpointFor(prepared)));
        var other=binding(2000,id);
        reject(()->read(frame,other,Marker.of(other),proof));
        var differentTx=binding(1000,UUID.fromString("00000000-0000-0000-0000-000000000002"));
        reject(()->read(frame,differentTx,Marker.of(differentTx),proof));
        // Recomputed checksum alone cannot substitute the independent checkpoint.
        byte[] altered=frame.clone();altered[65]^=1;byte[] recomputed=resign(altered);
        reject(()->read(recomputed,b,m,proof));
        // Malformed semantic fields must still fail even if a synthetic writer
        // supplies matching checksums. These are not valid durable checkpoints.
        for(int index:new int[]{4,61,62,63,64,97}){
            byte[] data=frame.clone();data[index]=(byte)255;
            byte[] bad=resign(data);var synthetic=syntheticCheckpoint(committed,bad);
            reject(()->read(bad,b,m,synthetic));
        }
        byte[] absent=JournalFrame.encode(prepared);absent[65]=1;
        byte[] badAbsent=resign(absent);
        reject(()->read(badAbsent,b,m,syntheticCheckpointUnchecked(prepared,badAbsent)));
        // Bounded read even when the stream is much larger than the frame.
        var stream=new ByteArrayInputStream(new byte[1000000]);
        reject(()->JournalFrame.decode(stream,b,m,proof));
        check(stream.available()==1000000-JournalFrame.FRAME_BYTES-1,"Bounded read");
        System.out.println("PASS journal frame: "+checks+" assertions; synthetic frame/checkpoint evidence only");
    }
    static JournalFrame.Checkpoint syntheticCheckpointUnchecked(State s,byte[] frame) {
        try{return syntheticCheckpoint(s,frame);}catch(Exception e){throw new AssertionError(e);}
    }
}
