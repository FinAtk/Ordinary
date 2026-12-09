package org.relay.home;

import java.io.IOException;
import java.time.*;
import java.util.*;
import org.relay.journal.*;

/** Host-only atomic reservation contract, not Android persistence. The caller
 * must hold the common lock across verified live/preference reads and the
 * alarm-state compare-and-replace. Never cancel alarms or submit notices here. */
final class OwnedAlertReservation {
    record Batch(UUID id,long created,Map<String,LocalDateTime> occurrences){
        Batch{
            Objects.requireNonNull(id);occurrences=checked(occurrences);
            if(occurrences.isEmpty()||created<0)throw new IllegalArgumentException("Invalid batch");
        }
    }
    record Alarm(long generation,long pending,Map<String,LocalDateTime> marks,Optional<Batch> outbox){
        Alarm{
            if(generation<0||pending<ReminderPlan.NONE)throw new IllegalArgumentException("Invalid alarm");
            marks=checked(marks);Objects.requireNonNull(outbox);
            if(outbox.isPresent())for(var e:outbox.get().occurrences().entrySet()){
                var mark=marks.get(e.getKey());
                if(mark==null||mark.isBefore(e.getValue()))throw new IllegalArgumentException("Unreserved outbox");
            }
        }
    }
    private static Map<String,LocalDateTime> checked(Map<String,LocalDateTime> map){
        var immutable=Map.copyOf(map);
        // Reuse the real application ledger limits and canonical ID validation.
        if(!ReminderPlan.Ledger.decode(ReminderPlan.Ledger.encode(immutable)).equals(immutable))
            throw new IllegalArgumentException("Invalid ledger");
        return immutable;
    }
    interface AtomicAlarm {
        Alarm read()throws IOException;
        // Must be one durable state replacement under exclusive ownership.
        // Throwing is an uncertain result: caller must reread before any retry.
        void replace(Alarm expected,Alarm next)throws IOException;
    }
    enum Status { RESERVED, RECOVER_EXISTING_OUTBOX, STALE, DEFER, NO_DUE }
    record Result(Status status,Alarm observed){}
    private OwnedAlertReservation(){}
    static Result reserve(AtomicAlarm storage,JournalMachine.Binding binding,JournalMachine.Marker marker,
            RestoreOwnership.Projection ownership,OrganiserStore.Snapshot live,long callback,long now,ZoneId zone,
            boolean enabled,boolean allowed,Set<String> optIns,UUID batchId)throws IOException{
        var before=storage.read();
        // Verify owned planner inputs even when recovering a preexisting outbox.
        var decision=OwnedReminderPlan.oldGeneration(binding,marker,ownership,live,callback,
            before.generation(),before.pending(),now,zone,enabled,allowed,optIns,before.marks());
        if(before.outbox().isPresent()){
            // Never erase/replace an existing reservation, even on a stale callback.
            for(String id:before.outbox().orElseThrow().occurrences().keySet())
                if(!ownership.existing().containsKey(id))throw new IOException("Unowned reserved occurrence");
            return new Result(Status.RECOVER_EXISTING_OUTBOX,before);
        }
        if(decision.decision()==OwnedReminderPlan.Decision.STALE)return new Result(Status.STALE,before);
        if(decision.decision()==OwnedReminderPlan.Decision.NO_PENDING||
                decision.decision()==OwnedReminderPlan.Decision.NO_ELIGIBLE)
            return new Result(Status.NO_DUE,before);
        if(decision.decision()!=OwnedReminderPlan.Decision.RESERVATION_REQUIRED)
            return new Result(Status.DEFER,before);
        if(before.generation()==Long.MAX_VALUE||batchId==null||now<0)
            throw new IOException("Invalid reservation identity");
        var next=new Alarm(before.generation()+1,ReminderPlan.NONE,
            ReminderPlan.Ledger.advance(before.marks(),decision.due()),
            Optional.of(new Batch(batchId,now,decision.due())));
        storage.replace(before,next);
        if(!storage.read().equals(next))throw new IOException("Reservation read-back mismatch");
        return new Result(Status.RESERVED,next);
    }
}
