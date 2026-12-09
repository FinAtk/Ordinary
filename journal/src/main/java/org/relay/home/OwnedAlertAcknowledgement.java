package org.relay.home;

import java.io.IOException;
import java.time.*;
import java.util.*;
import org.relay.journal.*;
import static org.relay.home.OwnedAlertReservation.*;

/** Host study of the existing notification submission/acknowledgement contract.
 * Service and atomic state adapters are assumptions; no Android integration.
 * All calls require common exclusive ownership and verified operational reads. */
final class OwnedAlertAcknowledgement {
    enum Active { MATCH, ABSENT, OTHER }
    interface Notices {
        Active inspect(UUID batch)throws IOException;
        // Returning means submission accepted by adapter, not seen by user.
        void submit(UUID batch,int eligibleCount)throws IOException;
    }
    enum Status { NO_OUTBOX, DEFERRED, ACTIVE_ACKNOWLEDGED, SUBMITTED_ACKNOWLEDGED,
        EXPIRED, NO_ELIGIBLE, OTHER_ACTIVE }
    record Result(Status status,Alarm observed){}
    private OwnedAlertAcknowledgement(){}
    static Result recover(AtomicAlarm store,Notices notices,
            JournalMachine.Binding binding,JournalMachine.Marker marker,
            RestoreOwnership.Projection ownership,OrganiserStore.Snapshot live,
            long now,ZoneId zone,boolean enabled,boolean allowed,Set<String> optIns)throws IOException{
        Alarm before=store.read();
        // Reuse the actual timed membership verifier. A stale generation
        // result is expected after a reservation; it is not delivery evidence.
        OwnedReminderPlan.oldGeneration(binding,marker,ownership,live,ownership.generation(),
            before.generation(),before.pending(),now,zone,enabled,allowed,optIns,before.marks());
        if(before.outbox().isEmpty())return new Result(Status.NO_OUTBOX,before);
        Batch batch=before.outbox().orElseThrow();
        for(String id:batch.occurrences().keySet())
            if(!ownership.existing().containsKey(id))throw new IOException("Unowned reserved occurrence");
        // Fail closed when permissions or service evidence are unavailable.
        if(!enabled||!allowed)return new Result(Status.DEFERRED,before);
        Active active=Objects.requireNonNull(notices.inspect(batch.id()));
        if(active==Active.MATCH)return acknowledge(store,before,Status.ACTIVE_ACKNOWLEDGED);
        int count=0;
        for(var entry:live.entries){
            var occurrence=batch.occurrences().get(entry.id);
            if(occurrence!=null&&ReminderPlan.Ledger.stillEligible(entry,occurrence,optIns))count++;
        }
        // Preserve existing 24h expiration and eligibility semantics. A
        // discarded batch is not evidence of user-visible delivery.
        if(count==0)return acknowledge(store,before,Status.NO_ELIGIBLE);
        if(now>=batch.created()&&now-batch.created()>ReminderPlan.MAX_LATE)
            return acknowledge(store,before,Status.EXPIRED);
        if(active==Active.OTHER)return new Result(Status.OTHER_ACTIVE,before);
        // ABSENT cannot distinguish never submitted from already dismissed.
        // Retain the existing retry policy; exactly-once user-visible delivery
        // is impossible to establish from this observation alone.
        notices.submit(batch.id(),count);
        return acknowledge(store,before,Status.SUBMITTED_ACKNOWLEDGED);
    }
    private static Result acknowledge(AtomicAlarm store,Alarm before,Status reason)throws IOException{
        var next=new Alarm(before.generation(),before.pending(),before.marks(),Optional.empty());
        store.replace(before,next);
        if(!store.read().equals(next))throw new IOException("Acknowledgement read-back mismatch");
        return new Result(reason,next);
    }
}
