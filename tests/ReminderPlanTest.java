package org.relay.home;
import java.time.*;
import java.util.*;
public class ReminderPlanTest {
    static int count;static void check(boolean v){if(!v)throw new AssertionError("Reminder/clock case "+count);count++;}
    static OrganiserStore.Entry e(String t,boolean done){return OrganiserStore.create(OrganiserStore.Kind.REMINDER,"Test","",t,"").completed(done);}
    public static void main(String[] args){
        ZoneId z=ZoneId.of("Australia/Melbourne");long now=Instant.parse("2026-12-03T00:00:00Z").toEpochMilli();
        var a=e("2026-12-03T11:01",false);var b=e("2026-12-03T11:02",false);var old=e("2026-12-03T10:00",false);
        long first=now+60000L;var all=List.of(b,old,a,e("2026-12-03T11:00",true));
        check(ReminderPlan.next(all,z,now,-1)==first);
        check(ReminderPlan.next(all,z,first+1000,first)==first);
        check(ReminderPlan.next(all,z,first+1000,-1)==now+120000L);
        check(ReminderPlan.due(all,z,first,now)==0);
        check(ReminderPlan.due(all,z,first,now+120000L)==2);
        check(ReminderPlan.due(all,z,first,first+ReminderPlan.MAX_LATE+1)==0);
        check(ReminderPlan.next(List.of(a.completed(true)),z,now,-1)==-1);
        check(ReminderPlan.when(e("2026-10-04T02:30",false),z)==-1);
        check(ReminderPlan.when(e("2026-04-05T02:30",false),z)==-1);
        check(ReminderPlan.next(List.of(old),z,now,-1)==-1);
        StopwatchState s=new StopwatchState();check(!s.running());s.toggle(100);check(s.running()&&s.elapsed(2300)==2200);s.toggle(2300);check(!s.running()&&s.elapsed(5000)==2200);s.toggle(5000);check(s.elapsed(5900)==3100);s.reset();check(!s.running()&&s.elapsed(6000)==0);check(StopwatchState.format(3661234).equals("01:01:01.2"));
        System.out.println("Reminder and stopwatch checks: "+count);
    }
}
