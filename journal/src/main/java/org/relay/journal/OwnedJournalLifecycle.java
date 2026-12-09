package org.relay.journal;

import java.io.IOException;
import java.util.Objects;
import static org.relay.journal.JournalMachine.*;

/** Host study: use this path for transactions with actual ownership evidence.
 * All calls require the existing cooperative exclusive writer lock. The
 * earlier raw/metadata-only adapters remain experimental fixture APIs, not
 * production entry points. No notification scheduler or terminal verifier. */
public final class OwnedJournalLifecycle {
    private final FileCheckpointStorage storage;
    private final FileJournalLifecycle lifecycle;
    public OwnedJournalLifecycle(FileCheckpointStorage storage){
        this.storage=Objects.requireNonNull(storage);this.lifecycle=new FileJournalLifecycle(storage);
    }
    public record Reopened(State state,RestoreOwnership.Projection ownership){}
    public LifecycleGate.Gate read()throws IOException{return lifecycle.read();}
    public void begin(Binding b,RestoreOwnership.Projection projection)throws IOException{
        if(projection==null||!projection.matches(b,Marker.of(b)))throw new IOException("Invalid reviewed ownership");
        lifecycle.begin(b);storage.persistPreparingOwnership(b,projection);
    }
    public void initialize(State initial,RestoreOwnership.Projection projection)throws IOException{
        LifecycleGate.requirePrepared(read(),initial);
        if(projection==null||!projection.matches(initial.binding(),Marker.of(initial.binding())))
            throw new IOException("Invalid reviewed ownership");
        storage.persistPreparingBinding(initial.binding());
        storage.persistPreparingOwnership(initial.binding(),projection);
        lifecycle.initialize(initial);
    }
    public void activate(State initial)throws IOException{
        var gate=read();LifecycleGate.requirePrepared(gate,initial);
        storage.readOwnership(gate,initial.binding());
        lifecycle.activate(initial);
    }
    public Reopened reopen()throws IOException{
        var state=lifecycle.reopenActive();
        var gate=read();
        return new Reopened(state,storage.readOwnership(gate,state.binding()));
    }
    public void advance(State expected,State next)throws IOException{
        var opened=reopen();
        if(!opened.state().equals(expected))throw new IOException("Stale state");
        var gate=read();
        lifecycle.advance(expected.binding(),new Marker(gate.transaction(),gate.bindingDigest()),expected,next);
    }
    public void beginCleanup(LifecycleGate.Terminal proof)throws IOException{
        var opened=reopen();var gate=read();
        if(!opened.state().equals(proof.state()))throw new IOException("Terminal proof mismatch");
        lifecycle.beginCleanup(opened.state().binding(),new Marker(gate.transaction(),gate.bindingDigest()),proof);
    }
    public void remove(int index,LifecycleGate.Terminal proof)throws IOException{
        var gate=read();LifecycleGate.requireCleanup(gate,proof);
        // Until the checkpoint/slots are absent, owned evidence is retained.
        if(!storage.checkpointFilesAbsent())storage.readOwnership(gate,proof.state().binding());
        lifecycle.remove(index,proof);
    }
    public void finish(LifecycleGate.Terminal proof)throws IOException{
        storage.removeOwnershipAfterCheckpoints(proof);lifecycle.finish(proof);
    }
}
