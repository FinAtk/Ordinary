package org.relay.journal;

import java.time.*;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

public final class JournalMachineTest {
    private static final Set<Target> ALL=EnumSet.allOf(Target.class);
    private static final String H="a".repeat(64),J="b".repeat(64),R="c".repeat(64);
    private static final Image A=new Image(true,10,H),B=new Image(true,20,J),X=new Image(true,30,R);
    private static final Map<Target,Image> BEFORE=Map.of(Target.ORGANISER,A,Target.PEOPLE,Image.absent(),Target.SETTINGS,A),
        AFTER=Map.of(Target.ORGANISER,B,Target.PEOPLE,B,Target.SETTINGS,A);
    private static final Binding BINDING=new Binding(UUID.fromString("11111111-1111-4111-8111-111111111111"),
        Start.capture(Instant.parse("2026-12-09T00:00:00Z").toEpochMilli(),ZoneId.of("Australia/Melbourne")),H,H,H,H,H,BEFORE,AFTER);
    private static final Marker MARKER=Marker.of(BINDING);
    private static int assertions;
    static void check(boolean condition,String message){assertions++;if(!condition)throw new AssertionError(message);}
    static void rejects(Runnable fn){try{fn.run();throw new AssertionError("expected rejection");}catch(IllegalArgumentException expected){assertions++;}}
    static Evidence evidence(State s,Map<Target,Image> live,Set<Target> stages,boolean receipt,boolean cleanup,boolean alerts){
        return new Evidence(MARKER,s,false,live,stages,ALL,receipt,cleanup,alerts);
    }
    static Map<Target,Image> live(Set<Target> after){var result=new EnumMap<Target,Image>(Target.class);for(Target t:Target.values())result.put(t,(after.contains(t)?AFTER:BEFORE).get(t));return result;}
    static void next(Evidence e,Next n){Decision d=recover(e);check(d.next()==n,"expected "+n+", got "+d);check(d.equals(recover(e)),"recovery decision not deterministic");}
    public static void main(String[] args){
        next(new Evidence(null,null,true,BEFORE,Set.of(),Set.of(),false,false,false),Next.IDLE);
        next(new Evidence(null,null,false,BEFORE,Set.of(),Set.of(),false,false,false),Next.RECOVERY_REQUIRED);
        next(new Evidence(MARKER,null,false,BEFORE,ALL,ALL,false,false,false),Next.RECOVERY_REQUIRED);
        rejects(()->prepare(BINDING,MARKER,BEFORE,ALL,ALL,false));
        rejects(()->prepare(BINDING,MARKER,BEFORE,Set.of(),ALL,true));
        rejects(()->prepare(BINDING,MARKER,AFTER,ALL,ALL,true));
        State prepared=prepare(BINDING,MARKER,BEFORE,ALL,ALL,true);
        next(new Evidence(null,prepared,false,BEFORE,ALL,ALL,false,false,false),Next.RECOVERY_REQUIRED);
        next(evidence(prepared,BEFORE,ALL,false,false,false),Next.ROLLBACK);
        next(evidence(prepared,AFTER,ALL,false,false,false),Next.RECOVERY_REQUIRED);
        State applying=beginApply(prepared);
        // Every subset of actual promotions, every independently durable subset of progress.
        // Models crash before or after promotion and progress-record write; not disk I/O.
        for(int actual=0;actual<8;actual++)for(int logged=0;logged<8;logged++){
            Set<Target> done=EnumSet.noneOf(Target.class);State s=applying;
            for(Target t:Target.values())if((actual&(1<<t.ordinal()))!=0)done.add(t);
            for(Target t:Target.values())if((logged&(1<<t.ordinal()))!=0)s=promotionVerified(s,t,AFTER.get(t));
            Decision d=recover(evidence(s,live(done),ALL,false,false,false));
            check(d.next()==Next.ROLLBACK,"precommit must rollback");
            for(Target t:Target.values())check(d.targets().contains(t)==(done.contains(t)&&!BEFORE.get(t).equals(AFTER.get(t))),"wrong rollback target");
            next(evidence(beginRollback(s),live(done),ALL,false,false,false),Next.ROLLBACK);
        }
        next(evidence(applying,AFTER,Set.of(),false,false,false),Next.RECOVERY_REQUIRED);
        var corrupt=new EnumMap<Target,Image>(BEFORE);corrupt.put(Target.ORGANISER,X);
        next(evidence(applying,corrupt,ALL,false,false,false),Next.RECOVERY_REQUIRED);
        State rolled=rollbackVerified(beginRollback(applying),BEFORE);
        next(evidence(rolled,BEFORE,Set.of(),false,false,false),Next.RECONCILE_ROLLBACK);
        rejects(()->beginCleanup(rolled,false));
        State rollbackClean=beginCleanup(alertsVerified(rolled,true),false);
        next(evidence(rollbackClean,BEFORE,Set.of(),false,false,true),Next.CLEANUP);
        next(evidence(rollbackClean,BEFORE,Set.of(),false,true,true),Next.CLEAR_GATE);
        rejects(()->commit(applying,AFTER,R,true));
        State complete=applying;for(Target t:Target.values())complete=promotionVerified(complete,t,AFTER.get(t));
        State finalComplete=complete;rejects(()->commit(finalComplete,AFTER,R,false));
        State committed=commit(complete,AFTER,R,true);
        rejects(()->beginRollback(committed));
        next(evidence(committed,AFTER,Set.of(),false,false,false),Next.RECOVERY_REQUIRED);
        next(evidence(committed,BEFORE,ALL,true,false,false),Next.RECOVERY_REQUIRED);
        next(evidence(committed,AFTER,Set.of(),true,false,false),Next.REPLAN_FORWARD);
        State replanning=beginReplan(committed);rejects(()->alertsVerified(replanning,false));
        State ready=alertsVerified(replanning,true);
        next(evidence(ready,AFTER,Set.of(),true,false,false),Next.REPLAN_FORWARD);
        next(evidence(ready,AFTER,Set.of(),true,false,true),Next.CLEANUP);
        rejects(()->beginCleanup(ready,false));
        State clean=beginCleanup(ready,true);
        next(evidence(clean,AFTER,Set.of(),true,false,true),Next.CLEANUP);
        next(evidence(clean,AFTER,Set.of(),true,true,false),Next.RECOVERY_REQUIRED);
        next(evidence(clean,AFTER,Set.of(),true,true,true),Next.CLEAR_GATE);
        var changedStart=Start.capture(BINDING.start().epochMillis()+1,ZoneId.of(BINDING.start().zone()));
        var tampered=new Binding(BINDING.transaction(),changedStart,H,H,H,H,H,BEFORE,AFTER);
        check(!tampered.digest().equals(BINDING.digest()),"immutable tuple changed without digest change");
        State altered=new State(tampered,1,Phase.PREPARED,Outcome.UNDECIDED,Set.of(),"",false);
        next(evidence(altered,BEFORE,ALL,false,false,false),Next.RECOVERY_REQUIRED);
        rejects(()->new Start(BINDING.start().epochMillis(),BINDING.start().zone(),0,BINDING.start().local()));
        System.out.println("PASS JVM journal decision model: "+assertions+" assertions, 64 promotion/progress combinations; no I/O or scheduler evidence");
    }
}
