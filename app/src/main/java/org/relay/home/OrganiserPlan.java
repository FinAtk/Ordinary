package org.relay.home;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Pure local calendar and list rules. Recurrence uses floating wall-clock time. */
final class OrganiserPlan {
    static boolean event(OrganiserStore.Kind k){return k==OrganiserStore.Kind.EVENT||k==OrganiserStore.Kind.EVENT_DAILY||k==OrganiserStore.Kind.EVENT_WEEKLY||k==OrganiserStore.Kind.EVENT_MONTHLY;}
    static boolean timed(OrganiserStore.Kind k){return event(k)||k==OrganiserStore.Kind.REMINDER;}
    static boolean checkable(OrganiserStore.Kind k){return k==OrganiserStore.Kind.TASK||k==OrganiserStore.Kind.SHOPPING||k==OrganiserStore.Kind.REMINDER;}
    static String name(OrganiserStore.Kind k){switch(k){case EVENT_DAILY:return "daily event";case EVENT_WEEKLY:return "weekly event";case EVENT_MONTHLY:return "monthly event";case SHOPPING:return "shopping item";case TASK:return "checklist item";case REMINDER:return "reminder";default:return k.name().toLowerCase(Locale.ROOT);}}
    static String rule(OrganiserStore.Kind k){switch(k){case EVENT_DAILY:return "FREQ=DAILY";case EVENT_WEEKLY:return "FREQ=WEEKLY";case EVENT_MONTHLY:return "FREQ=MONTHLY";default:return "";}}
    static boolean occurs(OrganiserStore.Entry e,LocalDate day){
        if(!timed(e.kind)||(e.kind==OrganiserStore.Kind.REMINDER&&e.done))return false;
        LocalDate first=LocalDateTime.parse(e.when).toLocalDate();if(day.isBefore(first))return false;
        switch(e.kind){case EVENT_DAILY:return true;case EVENT_WEEKLY:return ChronoUnit.DAYS.between(first,day)%7==0;case EVENT_MONTHLY:return first.getDayOfMonth()==day.getDayOfMonth();default:return day.equals(first);}
    }
    static LocalDateTime occurrence(OrganiserStore.Entry e,LocalDate day){if(!occurs(e,day))throw new IllegalArgumentException("No occurrence on this date");return day.atTime(LocalDateTime.parse(e.when).toLocalTime());}
    static List<OrganiserStore.Entry> overdue(List<OrganiserStore.Entry> all,LocalDate date){List<OrganiserStore.Entry> out=new ArrayList<>();for(OrganiserStore.Entry e:all)if(e.kind==OrganiserStore.Kind.REMINDER&&!e.done&&LocalDateTime.parse(e.when).toLocalDate().isBefore(date))out.add(e);out.sort(Comparator.comparing(e->LocalDateTime.parse(e.when)));return out;}
    static String shoppingText(List<OrganiserStore.Entry> all){StringBuilder b=new StringBuilder("Shopping list");for(OrganiserStore.Entry e:all)if(e.kind==OrganiserStore.Kind.SHOPPING&&!e.done){b.append("\n- ").append(e.title.replace('\n',' ').replace('\r',' '));if(!e.body.isBlank())b.append(" — ").append(e.body.replace('\n',' ').replace('\r',' '));if(b.length()>40000)throw new IllegalArgumentException("List is too large to share as text. Export organiser data instead.");}return b.toString();}
    /** Reject ambiguous or nonexistent local time instead of silently changing it. */
    static long calendarMillis(LocalDateTime local,ZoneId zone){List<ZoneOffset> offsets=zone.getRules().getValidOffsets(local);if(offsets.size()!=1)throw new IllegalArgumentException("This time is ambiguous or unavailable due to a clock change. Choose another time or set it in your calendar app.");return local.toInstant(offsets.get(0)).toEpochMilli();}
    private OrganiserPlan(){}
}
