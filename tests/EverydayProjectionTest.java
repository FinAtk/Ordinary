package org.relay.home;

import java.time.*;

public final class EverydayProjectionTest {
    private static int count;
    private static void check(boolean ok,String name){count++;if(!ok)throw new AssertionError(name);}
    private static boolean earlier(String local,String now,ZoneId zone){return EverydayProjection.earlierReminder(LocalDateTime.parse(local),Instant.parse(now),zone);}
    public static void main(String[] args){
        ZoneId mel=ZoneId.of("Australia/Melbourne"), utc=ZoneOffset.UTC;
        String now="2026-12-15T11:26:00Z";
        check(earlier("2026-12-14T23:59",now,mel),"previous local date");
        check(earlier("2026-12-15T08:00",now,mel),"earlier today");
        check(earlier("2026-12-15T22:26",now,mel),"exact time");
        check(!earlier("2026-12-15T22:27",now,mel),"later today");
        check(!earlier("2026-12-16T00:01",now,mel),"future local day");
        check(!earlier("2026-12-15T22:26:01",now,mel),"future second");
        check(earlier("2026-12-15T22:25:59",now,mel),"past second");
        check(!earlier("2026-12-15T22:26",now,utc),"zone difference");
        check(earlier("2026-12-15T11:26",now,utc),"UTC equality");
        check(earlier("2026-12-15T23:59","2026-12-15T13:00:00Z",mel),"local midnight");
        check(!earlier("2026-10-04T02:30","2026-10-04T02:00:00Z",mel),"DST gap today remains on agenda");
        check(!earlier("2026-04-05T02:30","2026-04-05T02:00:00Z",mel),"DST overlap today remains on agenda");
        check(earlier("2026-04-05T03:30","2026-04-05T02:00:00Z",mel),"unambiguous after DST overlap");
        check(earlier("2026-10-04T02:30","2026-10-05T02:00:00Z",mel),"past date remains reviewable even when ambiguous");
        check(!earlier("2026-12-15T22:26","2026-12-15T11:25:00Z",mel),"clock rollback recomputed");
        check(EverydayProjection.hasDraft(true,null),"saved draft");
        check(!EverydayProjection.hasDraft(false,null),"no saved draft");
        check(EverydayProjection.hasDraft(false,true),"pending new draft");
        check(EverydayProjection.hasDraft(true,true),"pending edit");
        check(!EverydayProjection.hasDraft(true,false),"pending clear hides saved draft");
        check(!EverydayProjection.hasDraft(false,false),"pending empty draft");
        System.out.println("EverydayProjection: "+count+" assertions passed");
    }
}
