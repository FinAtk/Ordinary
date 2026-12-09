package org.relay.home;

import java.io.IOException;
import java.time.*;
import java.util.*;
import org.relay.journal.*;
import org.relay.restore.ReminderRestorePolicy;
import org.relay.home.OwnedAlertReservation.Alarm;

/** Host-only handover proposal. No scheduling, mark writes or terminal proof.
 * Must run under common ownership with verified, current alarm/settings inputs.
 * Never replace an unresolved old alarm or suppress a crossing occurrence. */
final class OwnedFuturePlan {
    enum Status { READY, PENDING_OLD_ALARM, RESERVED_OUTBOX, OLD_CROSSING,
        IMPORT_CROSSING, WINDOW_UNVERIFIED, DISABLED }
    record Result(Status status,long next,Map<String,LocalDateTime> localBoundaries,
                  Map<String,Long> absoluteBoundaries){
        Result{localBoundaries=Map.copyOf(localBoundaries);absoluteBoundaries=Map.copyOf(absoluteBoundaries);}
    }
    private static Result blocked(Status status){return new Result(status,ReminderPlan.NONE,Map.of(),Map.of());}
    private static long min(long a,long b){return a==ReminderPlan.NONE?b:b==ReminderPlan.NONE?a:Math.min(a,b);}
    private OwnedFuturePlan(){}
    static Result propose(JournalMachine.Binding b,JournalMachine.Marker marker,
            RestoreOwnership.Projection owner,OrganiserStore.Snapshot live,Alarm alarm,
            long now,ZoneId zone,boolean enabled,boolean allowed,Set<String> optIns,
            Map<String,Long> priorAbsolute)throws IOException{
        if(now<0||now==Long.MAX_VALUE||owner.start().epochMillis()<0||
                owner.start().epochMillis()==Long.MAX_VALUE)throw new IOException("Unsupported time range");
        // Verifies every old row and all present added rows, gate digest and zone.
        OwnedReminderPlan.oldGeneration(b,marker,owner,live,owner.generation(),
            alarm.generation(),alarm.pending(),now,zone,enabled,allowed,optIns,alarm.marks());
        var present=new HashSet<String>();
        for(var e:live.entries)present.add(e.id);
        if(!present.containsAll(owner.additions().keySet()))throw new IOException("Incomplete promotion");
        var absolute=Map.copyOf(priorAbsolute);
        for(var e:absolute.entrySet()){
            try{if(!UUID.fromString(e.getKey()).toString().equals(e.getKey())||e.getValue()<0||e.getValue()==Long.MAX_VALUE)
                throw new IOException("Invalid prior cutoff");}
            catch(IllegalArgumentException ex){throw new IOException("Invalid cutoff ID",ex);}
        }
        if(alarm.outbox().isPresent())return blocked(Status.RESERVED_OUTBOX);
        if(alarm.pending()!=ReminderPlan.NONE)return blocked(Status.PENDING_OLD_ALARM);
        if(!enabled||!allowed)return blocked(Status.DISABLED);
        long start=owner.start().epochMillis(),oldLower=start;
        if(owner.pendingEpoch()!=ReminderPlan.NONE)oldLower=Math.min(oldLower,owner.pendingEpoch());
        // Existing planner coalesces only within 24h; do not conclude no due
        // from a longer interval or consume pending on an ambiguous result.
        if(now>=oldLower&&now-oldLower>ReminderPlan.MAX_LATE)return blocked(Status.WINDOW_UNVERIFIED);
        var boundaries=new TreeMap<String,LocalDateTime>(alarm.marks());
        var utc=new TreeMap<String,Long>(absolute);
        var selected=new ArrayList<ReminderRestorePolicy.Timed>();
        for(var t:owner.additions().values())selected.add(new ReminderRestorePolicy.Timed(t.id(),
            ReminderRestorePolicy.Kind.valueOf(t.kind().name()),t.when(),t.done(),ReminderRestorePolicy.Selection.ADD));
        var context=new ReminderRestorePolicy.Context(owner.snapshotToken(),start,zone,now,zone,true,
            alarm.marks(),absolute,Map.of());
        var choices=new ReminderRestorePolicy.Choices(enabled,false,optIns,allowed,false);
        var policy=ReminderRestorePolicy.evaluate(selected,choices,context);
        if(policy.blocked())throw new IOException("Future-only policy blocked");
        long next=ReminderPlan.NONE;
        for(var e:live.entries){
            if(owner.existing().containsKey(e.id)){
                long floor=absolute.getOrDefault(e.id,-1L);
                long lower=Math.max(oldLower,floor+1);
                if(lower<=now&&!ReminderPlan.dueOccurrences(List.of(e),zone,lower,now,optIns,alarm.marks()).isEmpty())
                    return blocked(Status.OLD_CROSSING);
                next=min(next,ReminderPlan.next(List.of(e),zone,Math.max(now,floor),ReminderPlan.NONE,optIns,alarm.marks()));
            }else if(owner.additions().containsKey(e.id)){
                // A crossed post-start imported occurrence is not historical.
                // Defer for a separate owned reservation; do not move its cutoff.
                long floor=policy.proposedAbsoluteCutoffs().get(e.id);
                long lower=floor+1;
                if(lower<=now&&!ReminderPlan.dueOccurrences(List.of(e),zone,lower,now,optIns,policy.proposedMarks()).isEmpty())
                    return blocked(Status.IMPORT_CROSSING);
                boundaries.put(e.id,policy.proposedMarks().get(e.id));
                utc.put(e.id,floor);
            }
        }
        for(var d:policy.decisions())if(d.nextMillis().isPresent())next=min(next,d.nextMillis().getAsLong());
        // These are proposed suppression boundaries, NOT delivered occurrences.
        // Absolute cutoffs must be retained by the eventual runtime scheduler.
        return new Result(Status.READY,next,boundaries,utc);
    }
}
