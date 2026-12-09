package org.relay.journal;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

/** Real temporary filesystem operations with test-owned interruption wrappers.
 * No forced process death or physical power cut. */
public final class FileCheckpointStorageTest {
    static int checks;
    static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    interface Task{void run()throws IOException;}
    static void reject(Task t)throws IOException{checks++;try{t.run();throw new AssertionError("Expected failure");}catch(IOException expected){}}
    static String slot(State s){return (s.sequence()&1L)==0?"slot-a":"slot-b";}
    static void seed(Path dir,State s)throws IOException {
        // Test fixture only: not the production initialization protocol.
        Files.write(dir.resolve(slot(s)),JournalFrame.encode(s));
        Files.write(dir.resolve("checkpoint"),CheckpointStore.encode(JournalFrame.checkpointFor(s)));
    }
    enum Boundary { BEFORE_SLOT, AFTER_SLOT, BEFORE_CHECKPOINT, AFTER_CHECKPOINT }
    static final class Interrupted implements CheckpointStore.Storage {
        final FileCheckpointStorage actual;final Boundary boundary;
        Interrupted(FileCheckpointStorage actual,Boundary boundary){this.actual=actual;this.boundary=boundary;}
        void at(Boundary b)throws IOException{if(boundary==b)throw new IOException("Test interruption");}
        public InputStream readCheckpoint()throws IOException{return actual.readCheckpoint();}
        public InputStream readSlot(int slot)throws IOException{return actual.readSlot(slot);}
        public void writeInactiveSlotDurably(int slot,byte[] frame)throws IOException{
            at(Boundary.BEFORE_SLOT);actual.writeInactiveSlotDurably(slot,frame);at(Boundary.AFTER_SLOT);
        }
        public void replaceCheckpointDurably(byte[] checkpoint)throws IOException{
            at(Boundary.BEFORE_CHECKPOINT);actual.replaceCheckpointDurably(checkpoint);at(Boundary.AFTER_CHECKPOINT);
        }
    }
    static void remove(Path dir)throws IOException{
        try(var paths=Files.walk(dir)){
            for(Path path:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(path);
        }
    }
    public static void main(String[] args)throws Exception {
        var images=new EnumMap<Target,Image>(Target.class);
        for(Target t:Target.values())images.put(t,Image.absent());
        String h="0".repeat(64);
        var b=new Binding(UUID.fromString("00000000-0000-0000-0000-000000000001"),
            Start.capture(1000,ZoneOffset.UTC),h,h,h,h,h,images,images);
        var m=Marker.of(b);var all=EnumSet.allOf(Target.class);
        var prepared=prepare(b,m,b.before(),all,all,true);
        var applying=beginApply(prepared);
        State accumulation=applying;
        for(Target t:all)accumulation=promotionVerified(accumulation,t,b.after().get(t));
        final State complete=accumulation;
        var committed=commit(complete,b.after(),"a".repeat(64),true);
        var rolling=beginRollback(applying);
        var rolled=rollbackVerified(rolling,b.before());
        var pairs=List.of(new State[]{prepared,applying},new State[]{complete,committed},new State[]{rolling,rolled});
        for(var pair:pairs)for(Boundary boundary:Boundary.values()){
            State old=pair[0],next=pair[1];
            Path dir=Files.createTempDirectory("ordinary-file-checkpoint-");
            try {
                seed(dir,old);
                try(var storage=new FileCheckpointStorage(dir)){
                    check(CheckpointStore.read(storage,b,m).equals(old),"Seed read");
                    reject(()->CheckpointStore.advance(new Interrupted(storage,boundary),b,m,old,next));
                }
                try(var reopened=new FileCheckpointStorage(dir)){
                    State expected=boundary==Boundary.AFTER_CHECKPOINT?next:old;
                    check(CheckpointStore.read(reopened,b,m).equals(expected),"Checkpoint authority after reopen");
                    check(Arrays.equals(Files.readAllBytes(dir.resolve(slot(old))),JournalFrame.encode(old)),"Old slot modified");
                    if(expected.equals(old))CheckpointStore.advance(reopened,b,m,old,next);
                    else reject(()->CheckpointStore.advance(reopened,b,m,old,next));
                    check(CheckpointStore.read(reopened,b,m).equals(next),"Retry converges");
                }
                try(var stream=Files.list(dir)){
                    check(stream.noneMatch(p->p.getFileName().toString().endsWith(".tmp")),"Temporary file remained after handled interruption");
                }
            }finally{remove(dir);}
        }
        Path dir=Files.createTempDirectory("ordinary-file-guards-");
        try {
            seed(dir,prepared);
            try(var storage=new FileCheckpointStorage(dir)){
                reject(()->{try(var ignored=new FileCheckpointStorage(dir)){throw new AssertionError("Second writer opened");}});
                reject(()->storage.readSlot(2).close());
                reject(()->storage.writeInactiveSlotDurably((int)(prepared.sequence()&1L),JournalFrame.encode(prepared)));
                reject(()->storage.writeInactiveSlotDurably(1-(int)(prepared.sequence()&1L),new byte[1]));
                reject(()->storage.replaceCheckpointDurably(CheckpointStore.encode(JournalFrame.checkpointFor(prepared))));
                check(CheckpointStore.read(storage,b,m).equals(prepared),"Invalid operations changed state");
                CheckpointStore.advance(storage,b,m,prepared,applying);
                check(CheckpointStore.read(storage,b,m).equals(applying),"Normal advance");
            }
            var closed=new FileCheckpointStorage(dir);closed.close();
            reject(()->closed.readCheckpoint().close());
            try(var storage=new FileCheckpointStorage(dir)){
                Files.delete(dir.resolve(slot(applying)));
                reject(()->CheckpointStore.read(storage,b,m));
                // A symlink in the active slot must not be followed.
                Files.createSymbolicLink(dir.resolve(slot(applying)),Path.of(slot(prepared)));
                reject(()->CheckpointStore.read(storage,b,m));
                Files.delete(dir.resolve(slot(applying)));
                Files.delete(dir.resolve("checkpoint"));
                reject(()->CheckpointStore.read(storage,b,m));
            }
            Files.delete(dir.resolve("writer.lock"));
            Files.createSymbolicLink(dir.resolve("writer.lock"),Path.of(slot(prepared)));
            reject(()->{try(var ignored=new FileCheckpointStorage(dir)){throw new AssertionError("Followed lock symlink");}});
        }finally{remove(dir);}
        System.out.println("PASS file checkpoint storage: "+checks+" assertions; 12 interruption/transition combinations; host filesystem only");
    }
}
