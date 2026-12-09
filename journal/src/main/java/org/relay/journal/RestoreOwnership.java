package org.relay.journal;

import org.relay.backup.BackupCodec;
import org.relay.backup.MergePlanner;
import org.relay.contract.RestoreContract;
import java.io.*;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

/** Pure J1 ownership projection, not a scheduler, parser or durable proof adapter. */
public final class RestoreOwnership {
    private RestoreOwnership() {}
    private static final int MAX_ROWS=2000;
    public enum Origin { EXISTING, ADD }
    public record Timed(String id, RestoreContract.Kind kind, String when, boolean done) {
        public Timed {
            if(id==null || id.length()>36 || !UUID.fromString(id).toString().equals(id))
                throw new IllegalArgumentException("Unsupported timed ID");
            Objects.requireNonNull(kind);
            if(when==null || when.length()>64) throw new IllegalArgumentException("Invalid timed value");
            LocalDateTime.parse(when);
        }
    }
    private static void require(boolean ok,String message) {
        if(!ok) throw new IllegalArgumentException(message);
    }
    private static Map<String,Timed> timed(List<MergePlanner.Entry> rows) {
        require(rows.size()<=MAX_ROWS,"Record limit");
        var seen=new HashSet<String>();
        var result=new TreeMap<String,Timed>();
        for(var row:rows) {
            require(seen.add(row.id()),"Duplicate record ID");
            if(row.kind().equals("REMINDER")||row.kind().startsWith("EVENT")) {
                var t=new Timed(row.id(),RestoreContract.Kind.valueOf(row.kind()),row.when(),row.done());
                result.put(t.id(),t);
            }
        }
        return Collections.unmodifiableMap(result);
    }
    public static final class Projection {
        private final UUID transaction;
        private final JournalMachine.Start start;
        private final String snapshotToken;
        private final long generation, pendingEpoch;
        private final Map<String,Timed> existing, additions;
        private Projection(UUID transaction,JournalMachine.Start start,String snapshotToken,
                           long generation,long pendingEpoch,Map<String,Timed> existing,Map<String,Timed> additions) {
            this.transaction=Objects.requireNonNull(transaction);
            this.start=Objects.requireNonNull(start);
            this.snapshotToken=Objects.requireNonNull(snapshotToken);
            require(snapshotToken.length()<=1024&&!snapshotToken.isEmpty(),"Snapshot token limit");
            require(generation>=0 && pendingEpoch>=-1,"Invalid alarm generation");
            this.generation=generation;this.pendingEpoch=pendingEpoch;
            this.existing=Collections.unmodifiableMap(new TreeMap<>(existing));
            this.additions=Collections.unmodifiableMap(new TreeMap<>(additions));
        }
        public Map<String,Timed> existing(){return existing;}
        public Map<String,Timed> additions(){return additions;}
        public Optional<Origin> origin(String id) {
            if(existing.containsKey(id))return Optional.of(Origin.EXISTING);
            if(additions.containsKey(id))return Optional.of(Origin.ADD);
            return Optional.empty();
        }
        /** Membership only. Eligibility, recurrence, expiry, watermark and delivery
         * are deliberately NOT inferred by this method. */
        public boolean oldGenerationMayConsider(String id,long callbackGeneration) {
            return pendingEpoch!=-1 && callbackGeneration==generation && existing.containsKey(id);
        }
        public String digest() {
            try {
                var bytes=new ByteArrayOutputStream();
                try(var out=new DataOutputStream(bytes)) {
                    out.writeUTF("ordinary-restore-ownership-model-v1");
                    out.writeUTF(transaction.toString());out.writeLong(start.epochMillis());
                    out.writeUTF(start.zone());out.writeInt(start.offsetSeconds());out.writeUTF(start.local().toString());
                    out.writeUTF(snapshotToken);out.writeLong(generation);out.writeLong(pendingEpoch);
                    for(var map:List.of(existing,additions)) {
                        out.writeInt(map.size());
                        for(var row:map.values()) {
                            out.writeUTF(row.id());out.writeUTF(row.kind().name());
                            out.writeUTF(row.when());out.writeBoolean(row.done());
                        }
                    }
                }
                return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
            } catch(Exception ex){throw new IllegalStateException(ex);}
        }
        /** Independent marker is an adapter assumption, not proof of fsync. */
        public boolean matches(JournalMachine.Binding binding,JournalMachine.Marker marker) {
            return binding!=null && marker!=null && transaction.equals(binding.transaction())
                && start.equals(binding.start()) && digest().equals(binding.obligations())
                && marker.equals(JournalMachine.Marker.of(binding)) && start.rulesStillAgree();
        }
    }
    /** Recompute the real planner under the caller's verified snapshot. Full
     * reviewed plan/choices and exact byte digests must still be independently
     * bound by a future coordinator. No arbitrary caller-supplied Selection. */
    public static Projection derive(BackupCodec.Decoded incoming,MergePlanner.Snapshot snapshot,
            Map<MergePlanner.Key,MergePlanner.Skip> skips,JournalMachine.Start start,UUID transaction,
            long generation,long pendingEpoch) {
        require(snapshot.verified() && start.rulesStillAgree(),"Unverified pre-import snapshot/start");
        var plan=MergePlanner.plan(incoming,snapshot,skips,new MergePlanner.PropertiesEstimator());
        var selection=RestoreContract.fromPlan(plan);
        require(selection.token().equals(snapshot.token()),"Stale selection");
        var old=timed(snapshot.entries());
        var after=timed(plan.projectedEntries());
        for(var row:old.values())require(row.equals(after.get(row.id())),"Existing timed record changed");
        var added=new TreeMap<String,Timed>();
        var selected=new HashSet<String>();
        for(var row:selection.records()) {
            require(selected.add(row.id()),"Duplicate selection");
            var t=new Timed(row.id(),row.kind(),row.when(),row.done());
            require(t.equals(after.get(t.id())),"Projection mismatch");
            if(row.disposition()==RestoreContract.Disposition.ADD) {
                require(!old.containsKey(t.id()),"ADD already exists");
                added.put(t.id(),t);
            } else require(t.equals(old.get(t.id())),"UNCHANGED missing or changed");
        }
        require(old.size()+added.size()==after.size(),"Unclassified timed record");
        return new Projection(transaction,start,snapshot.token(),generation,pendingEpoch,old,added);
    }
}
