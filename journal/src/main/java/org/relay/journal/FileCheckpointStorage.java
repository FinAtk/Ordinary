package org.relay.journal;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;

/** Experimental host filesystem adapter. Caller owns a trusted private directory
 * and supplies an already initialized transaction. No Android wiring, initial
 * creation, cleanup protocol or power-loss guarantee. Cooperating writers must
 * hold the same lock. Do not delete or replace the lock file. */
public final class FileCheckpointStorage implements CheckpointStore.Storage, AutoCloseable {
    private final Path directory;
    private final FileChannel lockChannel;
    private final FileLock lock;

    public FileCheckpointStorage(Path path)throws IOException {
        if(!Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Private directory required");
        directory=path.toRealPath();
        Path lockPath=directory.resolve("writer.lock");
        requireRegularOrAbsent(lockPath);
        FileChannel channel=FileChannel.open(lockPath,StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
        try {
            FileLock acquired;
            try{acquired=channel.tryLock();}
            catch(OverlappingFileLockException ex){throw new IOException("Writer already active",ex);}
            if(acquired==null)throw new IOException("Writer already active");
            lockChannel=channel;
            lock=acquired;
            // Refuse unsupported directory synchronization before any state write.
            syncDirectory();
        }catch(IOException|RuntimeException ex){
            try{channel.close();}catch(IOException close){ex.addSuppressed(close);}
            throw ex;
        }
    }
    private void checkOpen()throws IOException {
        if(!lock.isValid()||!lockChannel.isOpen())throw new IOException("Writer lock unavailable");
    }
    private static void requireRegularOrAbsent(Path path)throws IOException {
        try {
            if(!Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS).isRegularFile())
                throw new IOException("Unexpected recovery path type");
        }catch(NoSuchFileException absent){/* missing is permitted for a write only */}
    }
    private Path slot(int slot)throws IOException {
        if(slot!=0&&slot!=1)throw new IOException("Invalid slot");
        return directory.resolve(slot==0?"slot-a":"slot-b");
    }
    private InputStream read(Path path)throws IOException {
        checkOpen();
        if(!Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS).isRegularFile())
            throw new IOException("Invalid recovery path type");
        return Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS);
    }
    public InputStream readCheckpoint()throws IOException{return read(directory.resolve("checkpoint"));}
    public InputStream readSlot(int slot)throws IOException{return read(slot(slot));}

    private void syncDirectory()throws IOException {
        try(FileChannel channel=FileChannel.open(directory,StandardOpenOption.READ)){
            channel.force(true);
        }
    }
    private void replace(Path target,byte[] bytes,int expectedSize)throws IOException {
        checkOpen();
        if(bytes==null||bytes.length!=expectedSize)throw new IOException("Wrong recovery record size");
        requireRegularOrAbsent(target);
        Path temp=Files.createTempFile(directory,".ordinary-write-",".tmp");
        try {
            try(FileChannel channel=FileChannel.open(temp,StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS)){
                ByteBuffer buffer=ByteBuffer.wrap(bytes);
                while(buffer.hasRemaining()){
                    if(channel.write(buffer)<=0)throw new IOException("Incomplete write");
                }
                channel.force(true);
            }
            // Never substitute a non-atomic rename or delete-then-move.
            Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            syncDirectory();
        }finally{
            // Only remove this invocation's unused temporary file. No directory scan.
            Files.deleteIfExists(temp);
        }
    }
    public void writeInactiveSlotDurably(int slot,byte[] frame)throws IOException{
        checkOpen();
        JournalFrame.Checkpoint current;
        try(InputStream in=readCheckpoint()){current=CheckpointStore.decode(in);}
        if(slot==(int)(current.sequence()&1L))throw new IOException("Active slot write refused");
        replace(slot(slot),frame,JournalFrame.FRAME_BYTES);
    }
    public void replaceCheckpointDurably(byte[] bytes)throws IOException{
        checkOpen();
        JournalFrame.Checkpoint current,next;
        try(InputStream in=readCheckpoint()){current=CheckpointStore.decode(in);}
        if(bytes==null||bytes.length!=CheckpointStore.CHECKPOINT_BYTES)throw new IOException("Wrong checkpoint size");
        try(InputStream in=new ByteArrayInputStream(bytes)){next=CheckpointStore.decode(in);}
        if(!current.transaction().equals(next.transaction())||current.sequence()==Long.MAX_VALUE
                ||next.sequence()!=current.sequence()+1
                ||(current.outcome()!=JournalMachine.Outcome.UNDECIDED&&current.outcome()!=next.outcome()))
            throw new IOException("Invalid checkpoint advance");
        replace(directory.resolve("checkpoint"),bytes,CheckpointStore.CHECKPOINT_BYTES);
    }
    // Package-private host lifecycle operations, called under this same writer lock.
    LifecycleGate.Gate lifecycle()throws IOException{
        try(InputStream in=read(directory.resolve("lifecycle"))){return LifecycleGate.decode(in);}
    }
    void replaceLifecycle(LifecycleGate.Gate expected,LifecycleGate.Gate next)throws IOException{
        if(!lifecycle().equals(expected)||expected.revision()==Long.MAX_VALUE
                ||next.revision()!=expected.revision()+1)throw new IOException("Stale lifecycle");
        replace(directory.resolve("lifecycle"),LifecycleGate.encode(next),LifecycleGate.BYTES);
    }
    private boolean absent(Path path)throws IOException{
        checkOpen();
        try{Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);return false;}
        catch(NoSuchFileException ex){return true;}
    }
    boolean checkpointFilesAbsent()throws IOException{
        return absent(directory.resolve("checkpoint"))&&absent(slot(0))&&absent(slot(1));
    }
    boolean recoveryFilesAbsent()throws IOException{
        return checkpointFilesAbsent()&&absent(directory.resolve("binding"))&&absent(directory.resolve("ownership"));
    }
    JournalMachine.Binding readBinding(LifecycleGate.Gate expected)throws IOException{
        if(!lifecycle().equals(expected))throw new IOException("Stale lifecycle");
        try(InputStream in=read(directory.resolve("binding"))){return BindingFrame.decode(in,expected);}
    }
    void persistPreparingBinding(JournalMachine.Binding b)throws IOException{
        var g=lifecycle();
        if(g.phase()!=LifecycleGate.Phase.PREPARING||!g.owns(b))
            throw new IOException("Preparation owner mismatch");
        Path path=directory.resolve("binding");
        if(absent(path)){
            if(!checkpointFilesAbsent())throw new IOException("Missing binding with checkpoint artifacts");
            byte[] bytes=BindingFrame.encode(b);
            replace(path,bytes,bytes.length);
        }
        if(!readBinding(g).equals(b))throw new IOException("Stored binding mismatch");
        syncDirectory();
    }
    RestoreOwnership.Projection readOwnership(LifecycleGate.Gate g,JournalMachine.Binding b)throws IOException{
        if(!lifecycle().equals(g)||!g.owns(b)||!readBinding(g).equals(b))
            throw new IOException("Ownership binding mismatch");
        try(InputStream in=read(directory.resolve("ownership"))){
            return RestoreOwnership.decode(in,b,new JournalMachine.Marker(g.transaction(),g.bindingDigest()));
        }
    }
    void persistPreparingOwnership(JournalMachine.Binding b,RestoreOwnership.Projection projection)throws IOException{
        var g=lifecycle();
        if(g.phase()!=LifecycleGate.Phase.PREPARING||!g.owns(b)||!readBinding(g).equals(b)
                ||!projection.matches(b,new JournalMachine.Marker(g.transaction(),g.bindingDigest())))
            throw new IOException("Preparation ownership mismatch");
        Path path=directory.resolve("ownership");
        if(absent(path)){
            if(!checkpointFilesAbsent())throw new IOException("Ownership missing alongside checkpoint");
            byte[] bytes=projection.encode();replace(path,bytes,bytes.length);
        }
        readOwnership(g,b);
        syncDirectory();
    }
    void removeOwnershipAfterCheckpoints(LifecycleGate.Terminal proof)throws IOException{
        var g=lifecycle();LifecycleGate.requireCleanup(g,proof);
        if(!checkpointFilesAbsent())throw new IOException("Checkpoint artifacts remain");
        Path path=directory.resolve("ownership");
        if(!absent(path)){
            readOwnership(g,proof.state().binding());
            Files.delete(path);
        }
        syncDirectory();
    }
    void removeBindingLast(LifecycleGate.Terminal proof)throws IOException{
        var g=lifecycle();LifecycleGate.requireCleanup(g,proof);
        if(!checkpointFilesAbsent()||!absent(directory.resolve("ownership")))
            throw new IOException("Checkpoint or ownership artifacts remain");
        Path path=directory.resolve("binding");
        if(!absent(path)){
            if(!readBinding(g).equals(proof.state().binding()))throw new IOException("Cleanup binding mismatch");
            Files.delete(path);
        }
        syncDirectory();
    }
    void initializePrepared(JournalMachine.State state)throws IOException{
        LifecycleGate.requirePrepared(lifecycle(),state);
        int active=(int)(state.sequence()&1L);
        Path target=slot(active),checkpoint=directory.resolve("checkpoint");
        if(!absent(slot(1-active)))throw new IOException("Unexpected second slot during preparation");
        if(absent(target)){
            if(!absent(checkpoint))throw new IOException("Checkpoint without initial slot");
            replace(target,JournalFrame.encode(state),JournalFrame.FRAME_BYTES);
        }
        var proof=JournalFrame.checkpointFor(state);
        try(InputStream in=readSlot(active)){
            if(!state.equals(JournalFrame.decode(in,state.binding(),JournalMachine.Marker.of(state.binding()),proof)))
                throw new IOException("Unexpected initial slot");
        }
        if(absent(checkpoint))replace(checkpoint,CheckpointStore.encode(proof),CheckpointStore.CHECKPOINT_BYTES);
        if(!state.equals(CheckpointStore.read(this,state.binding(),JournalMachine.Marker.of(state.binding()))))
            throw new IOException("Unexpected initial checkpoint");
    }
    void removeRecoveryFile(int index,LifecycleGate.Terminal proof)throws IOException{
        LifecycleGate.requireCleanup(lifecycle(),proof);
        Path path=switch(index){case 0->directory.resolve("checkpoint");case 1->slot(0);case 2->slot(1);default->throw new IOException("Invalid cleanup target");};
        requireRegularOrAbsent(path);
        Files.deleteIfExists(path);
        // Sync even on retry: an earlier deletion may have returned uncertain.
        syncDirectory();
    }
    @Override public void close()throws IOException{
        try{if(lock.isValid())lock.release();}finally{lockChannel.close();}
    }
}
