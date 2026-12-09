package org.relay.home;

import java.time.*;
import java.util.*;
import java.io.IOException;
import org.relay.journal.*;

/** Isolated host study using the unmodified application reminder planner.
 * The caller must supply a verified live snapshot and current operational
 * preferences/ledger under the eventual common transaction lock. This is
 * a candidate reservation only: never mutate marks, cancel or notify here. */
final class OwnedReminderPlan {
    enum Decision { STALE, NO_PENDING, EARLY, EXPIRED, DISABLED, RESERVATION_REQUIRED, NO_ELIGIBLE }
    record Result(Decision decision,Map<String,LocalDateTime> due){
        Result{due=Map.copyOf(due);}
    }
    private static boolean same(OrganiserStore.Entry e,RestoreOwnership.Timed t){
        return e!=null&&e.id.equals(t.id())&&e.kind.name().equals(t.kind().name())
            &&e.when.equals(t.when())&&e.done==t.done();
    }
    static Result oldGeneration(JournalMachine.Binding binding,JournalMachine.Marker marker,
            RestoreOwnership.Projection ownership,OrganiserStore.Snapshot live,
            long callbackGeneration,long liveGeneration,long livePending,long now,ZoneId zone,
            boolean enabled,boolean allowed,Set<String> optIns,Map<String,LocalDateTime> marks)throws IOException{
        if(ownership==null||!ownership.matches(binding,marker)||!live.verified
                ||!zone.getId().equals(ownership.start().zone()))
            throw new IOException("Unverified ownership, live store or time zone");
        // Old records must remain exactly the same in every partial additive
        // state. Newly added timed records may be absent before promotion.
        var existing=new ArrayList<OrganiserStore.Entry>();var seen=new HashSet<String>();
        for(var row:live.entries){
            if(!seen.add(row.id))throw new IOException("Duplicate live ID");
            var old=ownership.existing().get(row.id);
            var added=ownership.additions().get(row.id);
            if(old!=null){if(!same(row,old))throw new IOException("Existing obligation changed");existing.add(row);}
            else if(added!=null){if(!same(row,added))throw new IOException("Imported record changed");}
            else if(OrganiserPlan.timed(row.kind))throw new IOException("Unclassified timed record");
        }
        if(existing.size()!=ownership.existing().size())throw new IOException("Existing obligation missing");
        if(callbackGeneration!=liveGeneration||liveGeneration!=ownership.generation())
            return new Result(Decision.STALE,Map.of());
        if(livePending!=ownership.pendingEpoch())throw new IOException("Pending alarm changed without generation change");
        if(livePending==ReminderPlan.NONE)return new Result(Decision.NO_PENDING,Map.of());
        if(!enabled||!allowed)return new Result(Decision.DISABLED,Map.of());
        if(now<livePending)return new Result(Decision.EARLY,Map.of());
        if(now-livePending>ReminderPlan.MAX_LATE)return new Result(Decision.EXPIRED,Map.of());
        var due=ReminderPlan.dueOccurrences(existing,zone,livePending,now,optIns,marks);
        return new Result(due.isEmpty()?Decision.NO_ELIGIBLE:Decision.RESERVATION_REQUIRED,due);
    }
}
