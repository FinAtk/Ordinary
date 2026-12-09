package org.relay.journal;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;

/** Isolated JVM model. No persistence, clock reads, scheduler calls or app wiring. */
public final class JournalMachine {
    private JournalMachine() {}
    public enum Target { ORGANISER, PEOPLE, SETTINGS }
    public enum Phase { PREPARED, APPLYING, ROLLING_BACK, ROLLED_BACK, COMMITTED, REPLANNING, CLEANUP }
    public enum Outcome { UNDECIDED, ROLLED_BACK, COMMITTED }
    public enum Next { IDLE, ROLLBACK, RECONCILE_ROLLBACK, REPLAN_FORWARD, CLEANUP, CLEAR_GATE, RECOVERY_REQUIRED }
    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalArgumentException(reason);
    }
    private static String hex(String value) {
        require(value != null && value.matches("[0-9a-f]{64}"), "Invalid digest");
        return value;
    }
    public record Image(boolean present, long length, String sha256) {
        public Image {
            if (present) { require(length >= 0, "Invalid length"); hex(sha256); }
            else require(length == 0 && "".equals(sha256), "Invalid absence image");
        }
        public static Image absent() { return new Image(false, 0, ""); }
    }
    public record Start(long epochMillis, String zone, int offsetSeconds, LocalDateTime local) {
        public Start {
            Objects.requireNonNull(local); ZoneId.of(zone);
            var offset=ZoneOffset.ofTotalSeconds(offsetSeconds);
            require(LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis),offset).equals(local), "Inconsistent start");
        }
        public static Start capture(long epoch, ZoneId zone) {
            var z=Instant.ofEpochMilli(epoch).atZone(zone);
            return new Start(epoch,zone.getId(),z.getOffset().getTotalSeconds(),z.toLocalDateTime());
        }
        public boolean rulesStillAgree() {
            return ZoneId.of(zone).getRules().getOffset(Instant.ofEpochMilli(epochMillis)).getTotalSeconds()==offsetSeconds;
        }
    }
    private static Map<Target,Image> manifest(Map<Target,Image> input) {
        var result=Map.copyOf(input);
        require(result.keySet().equals(EnumSet.allOf(Target.class)), "Incomplete manifest");
        return result;
    }
    /** Digests are supplied by a separately verified review adapter. This model
     * does not implement selection encoding or prove the input came from a real plan. */
    public record Binding(UUID transaction, Start start, String review, String selection,
                          String choices, String snapshot, String obligations,
                          Map<Target,Image> before, Map<Target,Image> after) {
        public Binding {
            Objects.requireNonNull(transaction); Objects.requireNonNull(start);
            hex(review);hex(selection);hex(choices);hex(snapshot);hex(obligations);
            before=manifest(before);after=manifest(after);
        }
        public String digest() {
            try {
                var bytes=new ByteArrayOutputStream();
                try(var out=new DataOutputStream(bytes)) {
                    out.writeUTF("ordinary-j1-model-v1");out.writeUTF(transaction.toString());
                    out.writeLong(start.epochMillis());out.writeUTF(start.zone());
                    out.writeInt(start.offsetSeconds());out.writeUTF(start.local().toString());
                    for(String h:List.of(review,selection,choices,snapshot,obligations))out.writeUTF(h);
                    for(Target t:Target.values()) {out.writeUTF(t.name());write(out,before.get(t));write(out,after.get(t));}
                }
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
            } catch(Exception e) {throw new IllegalStateException(e);}
        }
        private static void write(DataOutputStream out,Image i)throws IOException {
            out.writeBoolean(i.present());out.writeLong(i.length());out.writeUTF(i.sha256());
        }
    }
    /** Independent durable marker assumed; actual durability protocol is outside 3.4a. */
    public record Marker(UUID transaction, String bindingDigest) {
        public Marker {Objects.requireNonNull(transaction);hex(bindingDigest);}
        public static Marker of(Binding b) {return new Marker(b.transaction(),b.digest());}
        boolean matches(Binding b) {return transaction.equals(b.transaction())&&bindingDigest.equals(b.digest());}
    }
    public record State(Binding binding, long sequence, Phase phase, Outcome outcome,
                        Set<Target> promoted, String receiptDigest, boolean alertsSafe) {
        public State {
            Objects.requireNonNull(binding);Objects.requireNonNull(phase);Objects.requireNonNull(outcome);
            promoted=Set.copyOf(promoted);require(sequence>=1,"Invalid sequence");
            Objects.requireNonNull(receiptDigest);
            if(outcome==Outcome.COMMITTED)hex(receiptDigest);else require(receiptDigest.isEmpty(),"Unexpected receipt");
            require(switch(phase) {
                case PREPARED,APPLYING,ROLLING_BACK -> outcome==Outcome.UNDECIDED;
                case ROLLED_BACK -> outcome==Outcome.ROLLED_BACK;
                case COMMITTED,REPLANNING -> outcome==Outcome.COMMITTED;
                case CLEANUP -> outcome!=Outcome.UNDECIDED&&alertsSafe;
            },"Phase/outcome mismatch");
            require(!alertsSafe||phase==Phase.ROLLED_BACK||phase==Phase.REPLANNING||phase==Phase.CLEANUP,"Unexpected alert disposition");
            require(phase!=Phase.PREPARED||promoted.isEmpty(),"Premature promotion");
            require(outcome!=Outcome.COMMITTED||promoted.equals(EnumSet.allOf(Target.class)),"Unverified commit promotion");
            require(phase!=Phase.ROLLED_BACK||promoted.isEmpty(),"Rollback incomplete");
        }
    }
    /** Evidence is independently read/verified by a future adapter. Missing does
     * not mean empty: uncertain ownership, stage or live bytes fail closed. */
    public record Evidence(Marker marker, State state, boolean provenNoTransaction,
                           Map<Target,Image> live, Set<Target> verifiedBeforeStages,
                           Set<Target> verifiedAfterStages, boolean receiptVerified,
                           boolean cleanupVerified, boolean alertObligationsVerified) {
        public Evidence {
            live=manifest(live);verifiedBeforeStages=Set.copyOf(verifiedBeforeStages);
            verifiedAfterStages=Set.copyOf(verifiedAfterStages);
        }
    }
    public record Decision(Next next, Set<Target> targets, String reason) {
        public Decision {targets=Set.copyOf(targets);}
    }
    private static Decision decide(Next next,String reason,Set<Target> targets) {return new Decision(next,targets,reason);}
    private static Decision blocked(String reason) {return decide(Next.RECOVERY_REQUIRED,reason,Set.of());}
    private static boolean matches(Marker marker, State s) {return marker!=null&&s!=null&&marker.matches(s.binding());}
    public static State prepare(Binding b, Marker marker, Map<Target,Image> live,
                                Set<Target> beforeStages, Set<Target> afterStages, boolean safe) {
        require(marker!=null&&marker.matches(b)&&safe&&b.start().rulesStillAgree(),"Preflight ownership or alert safety unverified");
        require(b.before().equals(manifest(live)),"Stale live data");
        require(beforeStages.containsAll(TargetSet())&&afterStages.containsAll(TargetSet()),"Unverified staged images");
        return new State(b,1,Phase.PREPARED,Outcome.UNDECIDED,Set.of(),"",false);
    }
    private static Set<Target> TargetSet(){return EnumSet.allOf(Target.class);}
    private static State advance(State s, Phase phase, Outcome outcome, Set<Target> promoted, String receipt, boolean safe) {
        return new State(s.binding(),Math.addExact(s.sequence(),1),phase,outcome,promoted,receipt,safe);
    }
    public static State beginApply(State s) {
        require(s.phase()==Phase.PREPARED,"Apply phase");
        return advance(s,Phase.APPLYING,s.outcome(),s.promoted(),"",false);
    }
    public static State promotionVerified(State s,Target target,Image actual) {
        require(s.phase()==Phase.APPLYING&&s.binding().after().get(target).equals(actual),"Promotion not verified");
        if(s.promoted().contains(target))return s;
        var done=EnumSet.noneOf(Target.class);done.addAll(s.promoted());done.add(target);
        return advance(s,s.phase(),s.outcome(),done,"",false);
    }
    public static State commit(State s,Map<Target,Image> live,String receiptDigest,boolean alertOwnershipVerified) {
        require(s.phase()==Phase.APPLYING&&s.promoted().equals(TargetSet())&&s.binding().after().equals(manifest(live))&&alertOwnershipVerified,"Commit not verified");
        return advance(s,Phase.COMMITTED,Outcome.COMMITTED,s.promoted(),hex(receiptDigest),false);
    }
    public static State beginRollback(State s) {
        require(s.outcome()==Outcome.UNDECIDED,"Irreversible outcome");
        if(s.phase()==Phase.ROLLING_BACK)return s;
        require(s.phase()==Phase.PREPARED||s.phase()==Phase.APPLYING,"Rollback phase");
        return advance(s,Phase.ROLLING_BACK,s.outcome(),s.promoted(),"",false);
    }
    public static State rollbackVerified(State s,Map<Target,Image> live) {
        require(s.phase()==Phase.ROLLING_BACK&&s.binding().before().equals(manifest(live)),"Rollback data not verified");
        return advance(s,Phase.ROLLED_BACK,Outcome.ROLLED_BACK,Set.of(),"",false);
    }
    public static State beginReplan(State s) {
        require(s.outcome()==Outcome.COMMITTED&&s.phase()==Phase.COMMITTED,"Forward-only phase");
        return advance(s,Phase.REPLANNING,s.outcome(),s.promoted(),s.receiptDigest(),false);
    }
    public static State alertsVerified(State s, boolean proof) {
        require(proof&&(s.phase()==Phase.ROLLED_BACK||s.phase()==Phase.REPLANNING),"Alert obligations not verified");
        if(s.alertsSafe())return s;
        return advance(s,s.phase(),s.outcome(),s.promoted(),s.receiptDigest(),true);
    }
    public static State beginCleanup(State s,boolean receiptVerified) {
        require(s.alertsSafe()&&(s.phase()==Phase.ROLLED_BACK||(s.phase()==Phase.REPLANNING&&receiptVerified)),"Cleanup not authorised");
        return advance(s,Phase.CLEANUP,s.outcome(),s.promoted(),s.receiptDigest(),true);
    }
    public static Decision recover(Evidence e) {
        State s=e.state();Marker marker=e.marker();
        if(s==null&&marker==null)return e.provenNoTransaction()?decide(Next.IDLE,"proven no transaction",Set.of()):blocked("ambiguous absence");
        if(!matches(marker,s)||e.provenNoTransaction())return blocked("ownership mismatch");
        Binding b=s.binding();
        // A tzdb change must never cause implicit recomputation of the fixed start.
        if(!b.start().rulesStillAgree())return blocked("captured zone rules differ");
        if(s.outcome()==Outcome.UNDECIDED) {
            var targets=EnumSet.noneOf(Target.class);
            for(Target t:Target.values()) {
                Image live=e.live().get(t);
                if(live.equals(b.before().get(t)))continue;
                if(s.phase()==Phase.PREPARED||!live.equals(b.after().get(t)))return blocked("unexpected live image");
                if(!e.verifiedBeforeStages().contains(t))return blocked("missing rollback stage");
                targets.add(t);
            }
            return decide(Next.ROLLBACK,"precommit: restore exact before images",targets);
        }
        Map<Target,Image> expected=s.outcome()==Outcome.COMMITTED?b.after():b.before();
        if(!e.live().equals(expected))return blocked("terminal live images inconsistent");
        if(s.outcome()==Outcome.COMMITTED&&!e.receiptVerified())return blocked("commit receipt unverified");
        if(s.phase()==Phase.CLEANUP) {
            if(!e.alertObligationsVerified())return blocked("terminal alert evidence unverified");
            return decide(e.cleanupVerified()?Next.CLEAR_GATE:Next.CLEANUP,"terminal cleanup",Set.of());
        }
        if(s.alertsSafe()&&e.alertObligationsVerified())return decide(Next.CLEANUP,"terminal obligations verified",Set.of());
        return decide(s.outcome()==Outcome.COMMITTED?Next.REPLAN_FORWARD:Next.RECONCILE_ROLLBACK,"preserve existing local obligations; no operational-state rewind",Set.of());
    }
}
