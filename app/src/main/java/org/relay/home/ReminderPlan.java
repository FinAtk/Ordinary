package org.relay.home;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
/** Local records only. Wall-clock recurrence skips invalid/ambiguous DST occurrences. */
final class ReminderPlan {
    static final long NONE=-1L, MAX_LATE=24*60*60*1000L;
    enum Mode { OFF, BLOCKED, APPROXIMATE, PRECISE }
    static Mode mode(boolean enabled,boolean notifications,boolean preciseRequested,boolean exactAllowed){
        if(!enabled)return Mode.OFF;
        if(!notifications)return Mode.BLOCKED;
        return preciseRequested&&exactAllowed?Mode.PRECISE:Mode.APPROXIMATE;
    }
    static long when(OrganiserStore.Entry e,ZoneId zone){
        if(e.kind!=OrganiserStore.Kind.REMINDER||e.done)return NONE;
        try{return OrganiserPlan.calendarMillis(LocalDateTime.parse(e.when),zone);}
        catch(RuntimeException ex){return NONE;}
    }
    static boolean eligible(OrganiserStore.Entry e,Set<String> eventAlerts){
        return !e.done&&(e.kind==OrganiserStore.Kind.REMINDER||(OrganiserPlan.event(e.kind)&&eventAlerts.contains(e.id)));
    }
    /** First valid occurrence at or after lower. Never infer alerts from provider events. */
    static long occurrence(OrganiserStore.Entry e,ZoneId zone,long lower,Set<String> eventAlerts){
        return occurrence(e,zone,lower,eventAlerts,null);
    }
    private static long occurrence(OrganiserStore.Entry e,ZoneId zone,long lower,Set<String> eventAlerts,LocalDateTime delivered){
        if(!eligible(e,eventAlerts))return NONE;
        try{
            LocalDateTime first=LocalDateTime.parse(e.when);
            if(e.kind==OrganiserStore.Kind.REMINDER||e.kind==OrganiserStore.Kind.EVENT){
                long at=OrganiserPlan.calendarMillis(first,zone);
                return at>=lower&&(delivered==null||first.isAfter(delivered))?at:NONE;
            }
            LocalDate start=Instant.ofEpochMilli(lower).atZone(zone).toLocalDate();
            LocalDate day=start.isBefore(first.toLocalDate())?first.toLocalDate():start;
            if(delivered!=null&&day.isBefore(delivered.toLocalDate()))day=delivered.toLocalDate();
            if(e.kind==OrganiserStore.Kind.EVENT_WEEKLY){
                long days=ChronoUnit.DAYS.between(first.toLocalDate(),day);
                day=day.plusDays((7-days%7)%7);
            }
            int step=e.kind==OrganiserStore.Kind.EVENT_WEEKLY?7:1;
            // Bound the search even for unusual time-zone rules and corrupted input.
            for(int i=0;i<400;i+=step,day=day.plusDays(step)){
                if(!OrganiserPlan.occurs(e,day))continue;
                LocalDateTime local=day.atTime(first.toLocalTime());
                if(delivered!=null&&!local.isAfter(delivered))continue;
                if(zone.getRules().getValidOffsets(local).size()!=1)continue;
                long at=OrganiserPlan.calendarMillis(local,zone);
                if(at>=lower)return at;
            }
        }catch(RuntimeException ex){return NONE;}
        return NONE;
    }
    static long next(List<OrganiserStore.Entry> all,ZoneId zone,long now,long pending){
        return next(all,zone,now,pending,Collections.emptySet());
    }
    static long next(List<OrganiserStore.Entry> all,ZoneId zone,long now,long pending,Set<String> eventAlerts){
        return next(all,zone,now,pending,eventAlerts,Collections.emptyMap());
    }
    static long next(List<OrganiserStore.Entry> all,ZoneId zone,long now,long pending,Set<String> eventAlerts,Map<String,LocalDateTime> marks){
        long best=NONE;
        for(OrganiserStore.Entry e:all){
            LocalDateTime mark=marks.get(e.id);
            long at=occurrence(e,zone,now+1,eventAlerts,mark);
            if(pending!=NONE&&pending<=now&&now-pending<=MAX_LATE&&occurrence(e,zone,pending,eventAlerts,mark)==pending)at=pending;
            if(at!=NONE&&(best==NONE||at<best))best=at;
        }
        return best;
    }
    static int due(List<OrganiserStore.Entry> all,ZoneId zone,long expected,long now){
        return due(all,zone,expected,now,Collections.emptySet());
    }
    static int due(List<OrganiserStore.Entry> all,ZoneId zone,long expected,long now,Set<String> eventAlerts){
        return dueOccurrences(all,zone,expected,now,eventAlerts,Collections.emptyMap()).size();
    }
    /** Coalesce late occurrences per record, marking through the last due local time. */
    static Map<String,LocalDateTime> dueOccurrences(List<OrganiserStore.Entry> all,ZoneId zone,long expected,long now,Set<String> eventAlerts,Map<String,LocalDateTime> marks){
        Map<String,LocalDateTime> due=new TreeMap<>();
        if(expected==NONE||now<expected||now-expected>MAX_LATE)return due;
        for(OrganiserStore.Entry e:all){
            LocalDateTime mark=marks.get(e.id);
            long at=occurrence(e,zone,expected,eventAlerts,mark);
            // A 24h interval can contain two daily occurrences at a DST transition.
            for(int i=0;i<3&&at!=NONE&&at<=now;i++){
                LocalDateTime local=Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime();
                due.put(e.id,local);
                at=occurrence(e,zone,at+1,eventAlerts,local);
            }
        }
        return due;
    }
    /** Durable, compact high-water marks. Retain only existing timed record IDs.
     * Earlier times for an already-delivered ID are suppressed; use a new record
     * for an intentionally earlier appointment. No clock-based pruning. */
    static final class Ledger {
        private static final int LIMIT=20000;
        static Map<String,LocalDateTime> decode(String raw){
            Map<String,LocalDateTime> map=new TreeMap<>();
            if(raw.isEmpty())return map;
            if(raw.length()>2000000)throw new IllegalArgumentException("Alert ledger too large");
            for(String line:raw.split("\\n",-1)){
                String[] parts=line.split("\\|",-1);
                if(parts.length!=2||!UUID.fromString(parts[0]).toString().equals(parts[0])||map.put(parts[0],LocalDateTime.parse(parts[1]))!=null||map.size()>LIMIT)
                    throw new IllegalArgumentException("Invalid alert ledger");
            }
            return map;
        }
        static String encode(Map<String,LocalDateTime> marks){
            if(marks.size()>LIMIT)throw new IllegalArgumentException("Alert ledger full");
            StringJoiner out=new StringJoiner("\n");
            for(Map.Entry<String,LocalDateTime> e:new TreeMap<>(marks).entrySet())out.add(e.getKey()+"|"+e.getValue());
            return out.toString();
        }
        static Map<String,LocalDateTime> advance(Map<String,LocalDateTime> before,Map<String,LocalDateTime> due){
            Map<String,LocalDateTime> result=new TreeMap<>(before);
            due.forEach((id,at)->result.merge(id,at,(a,b)->a.isAfter(b)?a:b));
            return result;
        }
        /** Prune by successfully read record membership, not age, completion or alert opt-in. */
        static Map<String,LocalDateTime> pruneVerified(Map<String,LocalDateTime> before,OrganiserStore.Snapshot snapshot){
            return snapshot.verified?retainExisting(before,snapshot.entries):new TreeMap<>(before);
        }
        static Map<String,LocalDateTime> retainExisting(Map<String,LocalDateTime> before,List<OrganiserStore.Entry> records){
            Map<String,LocalDateTime> result=new TreeMap<>();
            for(OrganiserStore.Entry e:records){
                if(OrganiserPlan.timed(e.kind)&&before.containsKey(e.id))result.put(e.id,before.get(e.id));
            }
            return result;
        }
        static boolean suppressesEdit(OrganiserStore.Entry original,OrganiserStore.Entry edited,LocalDateTime mark){
            if(original==null||mark==null||!original.id.equals(edited.id)||!OrganiserPlan.timed(edited.kind))return false;
            LocalDateTime before=LocalDateTime.parse(original.when),after=LocalDateTime.parse(edited.when);
            return !before.equals(after)&&!after.isAfter(mark);
        }
        static String newReminderProblem(OrganiserStore.Entry edited,ZoneId zone,long now){
            LocalDateTime local;
            try{local=LocalDateTime.parse(edited.when);}catch(RuntimeException ex){return "Enter a valid local date and time.";}
            int offsets=zone.getRules().getValidOffsets(local).size();
            if(offsets==0)return "This time does not exist because the clocks move forward. Choose another local time.";
            if(offsets>1)return "This time occurs twice because the clocks move back. Choose an unambiguous local time.";
            if(OrganiserPlan.calendarMillis(local,zone)<=now)return "Choose a future local time for the new reminder.";
            return "";
        }
        static OrganiserStore.Entry newReminder(OrganiserStore.Entry edited,ZoneId zone,long now){
            String problem=newReminderProblem(edited,zone,now);
            if(!problem.isEmpty())throw new IllegalArgumentException(problem);
            return OrganiserStore.create(OrganiserStore.Kind.REMINDER,edited.title,edited.body,edited.when,"");
        }
        static boolean stillEligible(OrganiserStore.Entry e,LocalDateTime occurrence,Set<String> eventAlerts){
            if(!eligible(e,eventAlerts))return false;
            try{return OrganiserPlan.occurs(e,occurrence.toLocalDate())&&OrganiserPlan.occurrence(e,occurrence.toLocalDate()).equals(occurrence);}
            catch(RuntimeException ex){return false;}
        }
    }
    private ReminderPlan(){}
}
