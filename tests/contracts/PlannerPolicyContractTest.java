package org.relay.contract;
import org.relay.backup.BackupCodec;
import org.relay.backup.MergePlanner;
import org.relay.restore.ReminderRestorePolicy;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

public final class PlannerPolicyContractTest {
    static final String A="00000000-0000-0000-0000-000000000001",
        B="00000000-0000-0000-0000-000000000002",
        C="00000000-0000-0000-0000-000000000003",
        D="00000000-0000-0000-0000-000000000004",
        E="00000000-0000-0000-0000-000000000005",
        F="00000000-0000-0000-0000-000000000006";
    static final ZoneId UTC=ZoneId.of("UTC");
    static final long START=ms("2026-12-04T12:00:00Z");
    static long ms(String s){return Instant.parse(s).toEpochMilli();}
    static void check(boolean b,String what){if(!b)throw new AssertionError(what);}
    static MergePlanner.Entry entry(String id,String kind,String title,String when){
        return new MergePlanner.Entry(id,kind,title,"",when,"",false);
    }
    static Map<String,Object> row(MergePlanner.Entry e){
        return Map.of("id",e.id(),"kind",e.kind(),"title",e.title(),"body",e.body(),"when",e.when(),"carrier",e.carrier(),"done",e.done());
    }
    static BackupCodec.Decoded backup(List<MergePlanner.Entry> entries)throws Exception{
        Map<String,Object> payload=Map.of("createdAt","2026-12-01T00:00:00Z","entries",entries.stream().map(PlannerPolicyContractTest::row).toList(),
            "people",List.of(),"closePeople",List.of(),"alertPreferences",Map.of("enabled",true,"precise",true,"localEventIds",List.of(B,C,E)));
        return BackupCodec.decode(new ByteArrayInputStream(BackupCodec.encode(payload)));
    }
    // TEST-ONLY bridge, no fabricated Timed inputs. Until one canonical shared DTO is
    // authorised, verify the two actual public contracts at their pinned revisions.
    static ReminderRestorePolicy.Result evaluate(MergePlanner.Plan plan,ReminderRestorePolicy.Context context,ReminderRestorePolicy.Choices choices){
        if(!plan.restorable()||!plan.token().equals(context.token()))throw new IllegalArgumentException("Unreviewed/stale plan");
        var selection=plan.selectedTimed().stream().map(t->new ReminderRestorePolicy.Timed(t.id(),
            ReminderRestorePolicy.Kind.valueOf(t.kind()),t.when(),t.done(),
            ReminderRestorePolicy.Selection.valueOf(t.disposition().name()))).toList();
        return ReminderRestorePolicy.evaluate(selection,choices,context);
    }
    static ReminderRestorePolicy.Decision find(ReminderRestorePolicy.Result r,String id){
        return r.decisions().stream().filter(d->d.record().id().equals(id)).findFirst().orElseThrow();
    }
    static void mustReject(Runnable r){try{r.run();throw new AssertionError("Expected rejection");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args)throws Exception{
        var original=entry(C,"EVENT","Local kept","2026-12-10T12:00:00");
        var identical=entry(D,"REMINDER","Identical","2026-12-09T12:00:00");
        var restored=entry(A,"REMINDER","Reintroduced","2026-12-05T12:00:00");
        var recurrence=entry(B,"EVENT_DAILY","Daily","2026-12-03T12:00:00");
        var rejected=entry(C,"EVENT","Incoming differs","2026-12-05T12:00:00");
        var backup=backup(List.of(restored,recurrence,rejected,identical));
        var snapshot=new MergePlanner.Snapshot("joint",true,List.of(original,identical),List.of(),Set.of(),Set.of(),false,false,
            Set.of(A,B),Map.of("schema","1","count","0"),0,0,30);
        var estimator=new MergePlanner.PropertiesEstimator();
        var initial=MergePlanner.plan(backup,snapshot,Map.of(),estimator);
        check(!initial.restorable()&&initial.selectedTimed().isEmpty(),"blocked plans never expose scheduling selection");
        var conflict=initial.items().stream().filter(i->i.kind()==MergePlanner.Kind.CONFLICT).findFirst().orElseThrow();
        var forged=new MergePlanner.Item(conflict.key(),conflict.kind(),original,original,conflict.collidingKeys(),conflict.reason());
        check(!MergePlanner.plan(backup,snapshot,Map.of(conflict.key(),new MergePlanner.Skip(snapshot.token(),forged)),estimator).restorable(),"forged resolution rejected");
        var plan=MergePlanner.plan(backup,snapshot,Map.of(conflict.key(),new MergePlanner.Skip(snapshot.token(),conflict)),estimator);
        check(plan.restorable()&&plan.counts().added()==2&&plan.counts().unchanged()==1&&plan.counts().rejected()==1,"real plan counts");
        check(plan.projectedEntries().contains(original)&&!plan.projectedEntries().contains(rejected)&&snapshot.entries().equals(List.of(original,identical)),"skip cannot overwrite local");
        check(plan.notes().contains("LEFTOVER_WATERMARK:"+A)&&plan.notes().contains("LEFTOVER_WATERMARK:"+B),"leftover marks identified");
        check(plan.references().stream().anyMatch(r->r.id().equals(E)&&r.disposition().equals("EXCLUDED")),"unresolved reference excluded");
        check(plan.preferences().orElseThrow().incomingEnabled()&&!plan.preferences().orElseThrow().localEnabled(),"alert proposals remain distinct");
        // Reviewed B only: do not activate incoming preference proposals automatically.
        var choices=new ReminderRestorePolicy.Choices(true,true,Set.of(B),true,true);
        var marks=Map.of(A,LocalDateTime.parse("2026-12-06T12:00:00"),B,LocalDateTime.parse("2026-12-06T12:00:00"));
        var absolute=Map.of(A,ms("2026-12-07T12:00:00Z"),B,ms("2026-12-07T12:00:00Z"));
        var pending=Map.of(C,START-1000,F,START+123456);
        var ctx=new ReminderRestorePolicy.Context("joint",START,UTC,START,UTC,true,marks,absolute,pending);
        mustReject(()->evaluate(initial,ctx,choices));
        mustReject(()->evaluate(plan,new ReminderRestorePolicy.Context("other",START,UTC,START,UTC,true,marks,absolute,pending),choices));
        var result=evaluate(plan,ctx,choices);
        check(!result.blocked()&&result.decisions().size()==3,"real selected output consumed; skip excluded");
        var a=find(result,A);var b=find(result,B);var d=find(result,D);
        check(a.readiness()==ReminderRestorePolicy.Readiness.PAST_SUPPRESSED&&a.nextMillis().isEmpty(),"restored ID with leftover mark suppressed");
        check(a.cutoff().local().equals(marks.get(A))&&a.cutoff().epochMillis()==absolute.get(A),"neither boundary lowered");
        check(b.nextMillis().orElseThrow()==ms("2026-12-08T12:00:00Z")&&b.pastSuppressed(),"recurrence strictly after both boundaries");
        check(d.record().selection()==ReminderRestorePolicy.Selection.UNCHANGED&&d.nextMillis().isPresent(),"unchanged record included");
        check(result.preservedPending().equals(pending),"unrelated pending unchanged");
        var later=new ReminderRestorePolicy.Context("joint",START,UTC,START+5000,UTC,true,result.proposedMarks(),result.proposedAbsoluteCutoffs(),pending);
        var repeat=evaluate(plan,later,choices);
        for(var before:result.decisions())check(before.cutoff().equals(find(repeat,before.record().id()).cutoff()),"fixed cutoff under later evaluation");
        try{result.proposedAbsoluteCutoffs().put(A,0L);throw new AssertionError("mutable cutoff");}catch(UnsupportedOperationException expected){}
        check(evaluate(plan,ctx,new ReminderRestorePolicy.Choices(false,false,Set.of(),true,true)).counts().ready()==0,"proposals not automatically enabled");
        System.out.println("PASS real planner to policy: no overwrite, blocked/stale rejection, leftover watermark, immutable fixed-start cutoff, strict recurrence, pending preservation");
    }
}
