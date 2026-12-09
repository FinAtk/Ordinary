package org.relay.journal;

import java.io.*;
import java.time.*;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

public final class CheckpointStoreTest {
    static int checks;
    static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    interface Task{void run()throws IOException;}
    static void reject(Task t)throws IOException{checks++;try{t.run();throw new AssertionError("Expected failure");}catch(IOException expected){}}
    enum Fault{NONE,BEFORE_SLOT,TORN_SLOT,AFTER_SLOT,BAD_SLOT_RETURN,
               BEFORE_CHECKPOINT,AFTER_CHECKPOINT,TORN_CHECKPOINT}
    /** Test-owned model of persisted bytes. Not real disk, process or power loss.
     * TORN_CHECKPOINT intentionally violates the atomic replacement contract. */
    static final class Memory implements CheckpointStore.Storage {
        byte[][] slots=new byte[2][];
        byte[] checkpoint;
        Fault fault=Fault.NONE;
        int slotWrites,checkpointWrites;
        Memory(State initial){
            slots[(int)(initial.sequence()&1)]=JournalFrame.encode(initial);
            checkpoint=CheckpointStore.encode(JournalFrame.checkpointFor(initial));
        }
        static InputStream input(byte[] b)throws IOException{
            if(b==null)throw new IOException("Missing");
            return new ByteArrayInputStream(b);
        }
        public InputStream readCheckpoint()throws IOException{return input(checkpoint);}
        public InputStream readSlot(int slot)throws IOException{return input(slots[slot]);}
        public void writeInactiveSlotDurably(int slot,byte[] frame)throws IOException{
            slotWrites++;
            if(fault==Fault.BEFORE_SLOT)throw new IOException("Before slot");
            if(fault==Fault.TORN_SLOT){slots[slot]=Arrays.copyOf(frame,30);throw new IOException("Torn slot");}
            slots[slot]=frame.clone();
            if(fault==Fault.BAD_SLOT_RETURN)slots[slot][0]^=1;
            if(fault==Fault.AFTER_SLOT)throw new IOException("After slot");
        }
        public void replaceCheckpointDurably(byte[] bytes)throws IOException{
            checkpointWrites++;
            if(fault==Fault.BEFORE_CHECKPOINT)throw new IOException("Before checkpoint");
            if(fault==Fault.TORN_CHECKPOINT){checkpoint=Arrays.copyOf(bytes,32);throw new IOException("Torn checkpoint");}
            checkpoint=bytes.clone();
            if(fault==Fault.AFTER_CHECKPOINT)throw new IOException("After checkpoint");
        }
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
        var promoted=promotionVerified(applying,Target.ORGANISER,b.after().get(Target.ORGANISER));
        var accumulated=promoted;
        for(Target t:all)accumulated=promotionVerified(accumulated,t,b.after().get(t));
        final State complete=accumulated;
        var committed=commit(complete,b.after(),"a".repeat(64),true);
        var replanning=beginReplan(committed);
        var safe=alertsVerified(replanning,true);
        var cleanup=beginCleanup(safe,true);
        var rolling=beginRollback(promoted);
        var rolled=rollbackVerified(rolling,b.before());
        var rolledSafe=alertsVerified(rolled,true);
        var rolledCleanup=beginCleanup(rolledSafe,false);
        var pairs=List.of(new State[]{prepared,applying},new State[]{applying,promoted},
            new State[]{complete,committed},new State[]{committed,replanning},
            new State[]{replanning,safe},new State[]{safe,cleanup},
            new State[]{promoted,rolling},new State[]{rolling,rolled},
            new State[]{rolled,rolledSafe},new State[]{rolledSafe,rolledCleanup});
        for(var pair:pairs)for(Fault fault:Fault.values()){
            State old=pair[0],next=pair[1];var store=new Memory(old);store.fault=fault;
            if(fault==Fault.NONE)CheckpointStore.advance(store,b,m,old,next);
            else reject(()->CheckpointStore.advance(store,b,m,old,next));
            check(Arrays.equals(store.slots[(int)(old.sequence()&1)],JournalFrame.encode(old)),"Active slot overwritten");
            if(fault==Fault.TORN_CHECKPOINT)reject(()->CheckpointStore.read(store,b,m));
            else {
                State expected=fault==Fault.NONE||fault==Fault.AFTER_CHECKPOINT?next:old;
                check(CheckpointStore.read(store,b,m).equals(expected),"Wrong recovery authority");
                store.fault=Fault.NONE;
                if(expected.equals(old))CheckpointStore.advance(store,b,m,old,next);
                else reject(()->CheckpointStore.advance(store,b,m,old,next));
                check(CheckpointStore.read(store,b,m).equals(next),"Retry did not converge");
            }
            if(fault==Fault.BAD_SLOT_RETURN)check(store.checkpointWrites==1,"Failed read-back changed checkpoint"); // one successful retry only
        }
        byte[] encoded=CheckpointStore.encode(JournalFrame.checkpointFor(committed));
        check(encoded.length==CheckpointStore.CHECKPOINT_BYTES,"Checkpoint size");
        check(CheckpointStore.decode(new ByteArrayInputStream(encoded)).equals(JournalFrame.checkpointFor(committed)),"Round trip");
        for(int i=0;i<encoded.length;i++){
            byte[] shortBytes=Arrays.copyOf(encoded,i);
            reject(()->CheckpointStore.decode(new ByteArrayInputStream(shortBytes)));
        }
        for(int i=0;i<encoded.length;i++)for(int bit=0;bit<8;bit++){
            byte[] changed=encoded.clone();changed[i]^=(byte)(1<<bit);
            reject(()->CheckpointStore.decode(new ByteArrayInputStream(changed)));
        }
        reject(()->CheckpointStore.decode(new ByteArrayInputStream(Arrays.copyOf(encoded,encoded.length+1))));
        var longStream=new ByteArrayInputStream(new byte[1000000]);
        reject(()->CheckpointStore.decode(longStream));
        check(longStream.available()==1000000-CheckpointStore.CHECKPOINT_BYTES-1,"Unbounded checkpoint read");
        var missing=new Memory(committed);missing.checkpoint=null;
        reject(()->CheckpointStore.read(missing,b,m));
        var badActive=new Memory(committed);badActive.slots[(int)(committed.sequence()&1)]=null;
        badActive.slots[1-(int)(committed.sequence()&1)]=JournalFrame.encode(complete);
        reject(()->CheckpointStore.read(badActive,b,m)); // no fallback
        var stale=new Memory(committed);
        reject(()->CheckpointStore.advance(stale,b,m,complete,committed));
        check(stale.slotWrites==0&&stale.checkpointWrites==0,"Stale writer mutated");
        var rewind=new State(b,committed.sequence()+1,Phase.APPLYING,Outcome.UNDECIDED,all,"",false);
        reject(()->CheckpointStore.advance(stale,b,m,committed,rewind));
        check(stale.slotWrites==0&&stale.checkpointWrites==0,"Outcome rewind mutated");
        var receipt=new State(b,committed.sequence()+1,Phase.REPLANNING,Outcome.COMMITTED,all,"b".repeat(64),false);
        reject(()->CheckpointStore.advance(stale,b,m,committed,receipt));
        check(stale.slotWrites==0&&stale.checkpointWrites==0,"Receipt change mutated");
        System.out.println("PASS two-slot checkpoint protocol: "+checks+" assertions; 80 fault/transition combinations; simulated durability only");
    }
}
