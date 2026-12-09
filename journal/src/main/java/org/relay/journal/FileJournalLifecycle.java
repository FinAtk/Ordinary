package org.relay.journal;

import java.io.IOException;
import static org.relay.journal.JournalMachine.*;

/** Host-only lifecycle coordinator for already independently provisioned roots.
 * Callers supply a verified Binding and externally verified terminal proof.
 * Existing unrestricted host adapter is not a production API. */
public final class FileJournalLifecycle {
    private final FileCheckpointStorage storage;
    public FileJournalLifecycle(FileCheckpointStorage storage){this.storage=java.util.Objects.requireNonNull(storage);}
    public LifecycleGate.Gate read()throws IOException{
        var g=storage.lifecycle();
        if(g.phase()==LifecycleGate.Phase.IDLE&&!storage.recoveryFilesAbsent())
            throw new IOException("Idle gate conflicts with recovery files");
        return g;
    }
    public void begin(Binding b)throws IOException{
        var g=read();storage.replaceLifecycle(g,LifecycleGate.begin(g,b,storage.recoveryFilesAbsent()));
        storage.persistPreparingBinding(b);
    }
    public void initialize(State state)throws IOException{
        LifecycleGate.requirePrepared(read(),state);
        storage.persistPreparingBinding(state.binding());
        storage.initializePrepared(state);
    }
    public void activate(State state)throws IOException{
        var g=read();LifecycleGate.requirePrepared(g,state);
        if(!storage.readBinding(g).equals(state.binding()))throw new IOException("Binding not persisted");
        var observed=CheckpointStore.read(storage,state.binding(),new Marker(g.transaction(),g.bindingDigest()));
        storage.replaceLifecycle(g,LifecycleGate.activate(g,state,observed));
    }
    private void requireActive(Binding b)throws IOException{
        var g=read();
        if(g.phase()!=LifecycleGate.Phase.ACTIVE||!g.owns(b)||!storage.readBinding(g).equals(b))
            throw new IOException("Active owner required");
    }
    public State reopenActive()throws IOException{
        var g=read();
        if(g.phase()!=LifecycleGate.Phase.ACTIVE)throw new IOException("Active owner required");
        var b=storage.readBinding(g);
        return CheckpointStore.read(storage,b,new Marker(g.transaction(),g.bindingDigest()));
    }
    public State activeState(Binding b,Marker marker)throws IOException{
        requireActive(b);return CheckpointStore.read(storage,b,marker);
    }
    public void advance(Binding b,Marker marker,State expected,State next)throws IOException{
        requireActive(b);CheckpointStore.advance(storage,b,marker,expected,next);
    }
    public void beginCleanup(Binding b,Marker marker,LifecycleGate.Terminal proof)throws IOException{
        var state=activeState(b,marker);var g=read();
        storage.replaceLifecycle(g,LifecycleGate.beginCleanup(g,state,proof));
    }
    public void remove(int index,LifecycleGate.Terminal proof)throws IOException{storage.removeRecoveryFile(index,proof);}
    public void finish(LifecycleGate.Terminal proof)throws IOException{
        var g=read();
        LifecycleGate.requireCleanup(g,proof);
        storage.removeBindingLast(proof);
        storage.replaceLifecycle(g,LifecycleGate.finish(g,proof,storage.recoveryFilesAbsent()));
    }
}
