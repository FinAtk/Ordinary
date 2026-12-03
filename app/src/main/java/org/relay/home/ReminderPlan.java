package org.relay.home;
import java.time.*;
import java.util.*;
/** Floating wall-clock reminder dates. Reject DST gaps/overlaps rather than silently shift. */
final class ReminderPlan {
    static final long NONE=-1L, MAX_LATE=24*60*60*1000L;
    static long when(OrganiserStore.Entry e,ZoneId zone){
        if(e.kind!=OrganiserStore.Kind.REMINDER||e.done)return NONE;
        try{return OrganiserPlan.calendarMillis(LocalDateTime.parse(e.when),zone);}
        catch(RuntimeException ex){return NONE;}
    }
    static long next(List<OrganiserStore.Entry> all,ZoneId zone,long now,long pending){
        long best=NONE;
        for(OrganiserStore.Entry e:all){long at=when(e,zone);
            if(at==NONE)continue;
            boolean eligible=at>now||(at==pending&&at<=now&&now-at<=MAX_LATE);
            if(eligible&&(best==NONE||at<best))best=at;
        }return best;
    }
    static int due(List<OrganiserStore.Entry> all,ZoneId zone,long expected,long now){
        if(expected==NONE||now<expected||now-expected>MAX_LATE)return 0;
        int count=0;for(OrganiserStore.Entry e:all){long at=when(e,zone);if(at!=NONE&&at>=expected&&at<=now)count++;}return count;
    }
    private ReminderPlan(){}
}
