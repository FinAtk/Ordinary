package org.relay.home;
import java.time.*;
/** CalendarContract represents all-day dates at UTC midnight; timed events use instants. */
record DayWindow(LocalDate date, ZoneId zone) {
    long start(boolean allDay){return date.atStartOfDay(allDay?ZoneOffset.UTC:zone).toInstant().toEpochMilli();}
    long end(boolean allDay){return date.plusDays(1).atStartOfDay(allDay?ZoneOffset.UTC:zone).toInstant().toEpochMilli();}
    long queryStart(){return Math.min(start(true),start(false));}
    long queryEnd(){return Math.max(end(true),end(false));}
    boolean includes(long begin,long finish,boolean allDay){return begin<end(allDay)&&(finish>start(allDay)||(begin==finish&&begin>=start(allDay)));}
}
