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
        if(!eligible(e,eventAlerts))return NONE;
        try{
            LocalDateTime first=LocalDateTime.parse(e.when);
            if(e.kind==OrganiserStore.Kind.REMINDER||e.kind==OrganiserStore.Kind.EVENT){
                long at=OrganiserPlan.calendarMillis(first,zone);
                return at>=lower?at:NONE;
            }
            LocalDate start=Instant.ofEpochMilli(lower).atZone(zone).toLocalDate();
            LocalDate day=start.isBefore(first.toLocalDate())?first.toLocalDate():start;
            if(e.kind==OrganiserStore.Kind.EVENT_WEEKLY){
                long days=ChronoUnit.DAYS.between(first.toLocalDate(),day);
                day=day.plusDays((7-days%7)%7);
            }
            int step=e.kind==OrganiserStore.Kind.EVENT_WEEKLY?7:1;
            // Bound the search even for unusual time-zone rules and corrupted input.
            for(int i=0;i<400;i+=step,day=day.plusDays(step)){
                if(!OrganiserPlan.occurs(e,day))continue;
                LocalDateTime local=day.atTime(first.toLocalTime());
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
        long best=NONE;
        for(OrganiserStore.Entry e:all){
            long at=occurrence(e,zone,now+1,eventAlerts);
            if(pending!=NONE&&pending<=now&&now-pending<=MAX_LATE&&occurrence(e,zone,pending,eventAlerts)==pending)at=pending;
            if(at!=NONE&&(best==NONE||at<best))best=at;
        }
        return best;
    }
    static int due(List<OrganiserStore.Entry> all,ZoneId zone,long expected,long now){
        return due(all,zone,expected,now,Collections.emptySet());
    }
    static int due(List<OrganiserStore.Entry> all,ZoneId zone,long expected,long now,Set<String> eventAlerts){
        if(expected==NONE||now<expected||now-expected>MAX_LATE)return 0;
        int count=0;
        for(OrganiserStore.Entry e:all){
            long at=occurrence(e,zone,expected,eventAlerts);
            if(at!=NONE&&at<=now)count++;
        }
        return count;
    }
    private ReminderPlan(){}
}
