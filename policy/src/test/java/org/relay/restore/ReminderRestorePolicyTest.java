package org.relay.restore;
import java.time.*;
import java.util.*;
import static org.relay.restore.ReminderRestorePolicy.*;

public final class ReminderRestorePolicyTest {
    static final ZoneId UTC=ZoneId.of("UTC"), MEL=ZoneId.of("Australia/Melbourne");
    static final String A="00000000-0000-0000-0000-000000000001",B="00000000-0000-0000-0000-000000000002",C="00000000-0000-0000-0000-000000000003";
    static final long START=ms("2026-12-04T12:00:00Z");
    static long ms(String s){return Instant.parse(s).toEpochMilli();}
    static void check(boolean x,String msg){if(!x)throw new AssertionError(msg);}
    static Timed t(String id,Kind k,String when,boolean done){return new Timed(id,k,when,done,Selection.ADD);}
    static Choices on(Set<String> events){return new Choices(true,true,events,true,true);}
    static Context ctx(long start,ZoneId startZone,long now,ZoneId current,Map<String,LocalDateTime> marks,Map<String,Long> absolute,Map<String,Long> pending){
        return new Context("review",start,startZone,now,current,true,marks,absolute,pending);
    }
    static Context utc(){return ctx(START,UTC,START,UTC,Map.of(),Map.of(),Map.of(B,START-1000,C,START+99999));}
    static Decision one(Timed r,Choices ch,Context c){return evaluate(List.of(r),ch,c).decisions().get(0);}
    public static void main(String[] args){
        var ch=on(Set.of(A));var c=utc();
        for(String s:List.of("2026-12-04T11:59:59.999","2026-12-04T12:00:00","2026-12-04T12:00:00.000999999"))
            check(one(t(A,Kind.REMINDER,s,false),ch,c).readiness()==Readiness.PAST_SUPPRESSED,"strict ms floor");
        check(one(t(A,Kind.REMINDER,"2026-12-04T12:00:00.001",false),ch,c).nextMillis().getAsLong()==START+1,"first representable ms");
        Context later=ctx(START,UTC,START+1000,UTC,Map.of(),Map.of(),c.pending());
        var fixed=one(t(A,Kind.REMINDER,"2026-12-04T12:00:00.500",false),ch,later);
        check(fixed.cutoff().epochMillis()==START&&fixed.readiness()==Readiness.PAST_SUPPRESSED,"start cutoff fixed, now separate");
        Context rollback=ctx(START-10000,UTC,START-20000,UTC,Map.of(A,LocalDateTime.parse("2026-12-04T12:01")),Map.of(A,START+3000),c.pending());
        var higher=one(t(A,Kind.REMINDER,"2026-12-04T12:00:30",false),ch,rollback);
        check(higher.cutoff().epochMillis()==START+3000&&higher.cutoff().local().equals(LocalDateTime.parse("2026-12-04T12:01"))&&higher.pastSuppressed(),"both maxima and rollback");
        Context zone=ctx(START,MEL,START,UTC,Map.of(),Map.of(),Map.of());
        check(one(t(A,Kind.REMINDER,"2026-12-04T20:00",false),ch,zone).pastSuppressed(),"wall cutoff independent of UTC");
        Context reverse=ctx(START,UTC,START,MEL,Map.of(),Map.of(),Map.of());
        check(one(t(A,Kind.REMINDER,"2026-12-04T13:00",false),ch,reverse).pastSuppressed(),"absolute cutoff independent of wall");
        var daily=one(t(A,Kind.EVENT_DAILY,"2026-12-03T12:00",false),ch,c);
        check(daily.pastSuppressed()&&daily.nextMillis().getAsLong()==ms("2026-12-05T12:00:00Z"),"daily no replay");
        check(one(t(A,Kind.EVENT_WEEKLY,"2026-11-27T12:00",false),ch,c).nextMillis().getAsLong()==ms("2026-12-11T12:00:00Z"),"weekly anchor");
        Context jan=ctx(ms("2027-01-31T12:00:00Z"),UTC,ms("2027-01-31T12:00:00Z"),UTC,Map.of(),Map.of(),Map.of());
        check(one(t(A,Kind.EVENT_MONTHLY,"2026-12-31T12:00",false),ch,jan).nextMillis().getAsLong()==ms("2027-03-31T12:00:00Z"),"monthly skip");
        Context spring=ctx(ms("2026-10-03T00:00:00Z"),MEL,ms("2026-10-03T00:00:00Z"),MEL,Map.of(),Map.of(),Map.of());
        check(one(t(A,Kind.REMINDER,"2026-10-04T02:30",false),ch,spring).readiness()==Readiness.INVALID_LOCAL_TIME,"gap");
        check(one(t(A,Kind.EVENT_DAILY,"2026-10-04T02:30",false),ch,spring).nextMillis().getAsLong()==ms("2026-10-04T15:30:00Z"),"gap recurrence skips");
        Context autumn=ctx(ms("2027-04-02T00:00:00Z"),MEL,ms("2027-04-02T00:00:00Z"),MEL,Map.of(),Map.of(),Map.of());
        check(one(t(A,Kind.REMINDER,"2027-04-04T02:30",false),ch,autumn).readiness()==Readiness.INVALID_LOCAL_TIME,"overlap");
        check(one(t(A,Kind.EVENT_DAILY,"2027-04-04T02:30",false),ch,autumn).nextMillis().getAsLong()==ms("2027-04-04T16:30:00Z"),"overlap recurring skips");
        var future=t(A,Kind.REMINDER,"2026-12-05T12:00",false);
        check(one(future,new Choices(true,true,Set.of(),true,false),c).readiness()==Readiness.FUTURE_APPROXIMATE,"precise permission fallback");
        check(one(future,new Choices(true,false,Set.of(),false,false),c).readiness()==Readiness.PERMISSION_BLOCKED,"notification denied");
        check(one(future,new Choices(false,false,Set.of(),true,true),c).readiness()==Readiness.DISABLED,"disabled");
        check(one(t(A,Kind.EVENT,"2026-12-05T12:00",false),on(Set.of()),c).readiness()==Readiness.OPTED_OUT,"event opt-in");
        check(one(t(A,Kind.REMINDER,"2026-12-05T12:00",true),ch,c).readiness()==Readiness.COMPLETE,"completed");
        check(one(t("1-1-1-1-1",Kind.REMINDER,"2026-12-05T12:00",false),ch,c).readiness()==Readiness.LEGACY_LEDGER_ID,"legacy blocked without rewriting");
        var unchanged=new Timed(A,Kind.REMINDER,future.when(),false,Selection.UNCHANGED);
        var result=evaluate(List.of(unchanged),ch,c);
        check(result.preservedPending().equals(c.pending()),"unrelated past and future pending preserved exactly");
        check(result.equals(evaluate(List.of(unchanged),ch,c)),"determinism");
        check(result.counts().ready()==1&&result.counts().selected()==result.decisions().size(),"counts");
        try{result.preservedPending().clear();throw new AssertionError("mutable pending");}catch(UnsupportedOperationException expected){}
        Context bad=new Context("bad",START,UTC,START,UTC,false,Map.of(),Map.of(),c.pending());
        check(evaluate(List.of(future),ch,bad).blocked(),"unverified");
        check(evaluate(List.of(future,future),ch,c).blocked(),"duplicate");
        check(evaluate(List.of(t(A+"0",Kind.REMINDER,future.when(),false)),ch,c).blocked(),"ID ceiling");
        System.out.println("PASS fixed-start cutoff, millisecond boundary, zone changes, recurrence, DST, choices, immutable pending preservation");
    }
}
