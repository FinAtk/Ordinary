package org.relay.journal;

import java.io.*;
import java.security.*;
import java.time.ZoneId;
import java.util.*;
import org.relay.backup.BackupCodec;
import org.relay.backup.MergePlanner;
import org.relay.contract.RestoreContract;
import org.relay.restore.ReminderRestorePolicy;
import static org.relay.journal.JournalMachine.*;

/** Deterministic binding study. No store writes or persistent proof recovery.
 * The adapter must independently verify the raw backup digest, pre/post image
 * manifests and operational snapshot. A digest is not proof of user consent. */
public final class ReviewBinding {
    private ReviewBinding(){}
    private interface Encode{void write(DataOutputStream out)throws IOException;}
    private static String hash(String domain,Encode encoder){
        try{
            var md=MessageDigest.getInstance("SHA-256");
            try(var out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),md))){
                text(out,domain);encoder.write(out);
            }
            return HexFormat.of().formatHex(md.digest());
        }catch(IOException|NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
    // Preserve exact UTF-16 units and lengths; no writeUTF limit, normalization,
    // locale, platform encoding, record.toString or ambiguous delimiters.
    private static void text(DataOutputStream o,String s)throws IOException{
        Objects.requireNonNull(s);o.writeInt(s.length());o.writeChars(s);
    }
    private static void strings(DataOutputStream o,Collection<String> a)throws IOException{
        o.writeInt(a.size());for(String s:a)text(o,s);
    }
    private static void set(DataOutputStream o,Set<String> a)throws IOException{strings(o,new TreeSet<>(a));}
    private static void key(DataOutputStream o,MergePlanner.Key k)throws IOException{text(o,k.space().name());text(o,k.id());}
    private static void entry(DataOutputStream o,MergePlanner.Entry e)throws IOException{
        text(o,e.id());text(o,e.kind());text(o,e.title());text(o,e.body());text(o,e.when());text(o,e.carrier());o.writeBoolean(e.done());
    }
    private static void person(DataOutputStream o,MergePlanner.Person p)throws IOException{
        text(o,p.id());text(o,p.name());text(o,p.phone());text(o,p.preferred());
    }
    private static void row(DataOutputStream o,Object r)throws IOException{
        if(r==null)o.writeByte(0);
        else if(r instanceof MergePlanner.Entry e){o.writeByte(1);entry(o,e);}
        else if(r instanceof MergePlanner.Person p){o.writeByte(2);person(o,p);}
        else throw new IllegalArgumentException("Unsupported plan row");
    }
    private static void entries(DataOutputStream o,List<MergePlanner.Entry> a)throws IOException{
        o.writeInt(a.size());for(var e:a)entry(o,e);
    }
    private static void people(DataOutputStream o,List<MergePlanner.Person> a)throws IOException{
        o.writeInt(a.size());for(var p:a)person(o,p);
    }
    private static String review(MergePlanner.Plan p,String backupDigest){
        if(backupDigest==null||!backupDigest.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid source digest");
        return hash("ordinary-review-v1",o->{
            text(o,backupDigest);text(o,p.token());
            o.writeInt(p.items().size());for(var i:p.items()){
                key(o,i.key());text(o,i.kind().name());row(o,i.incoming());row(o,i.local());
                o.writeInt(i.collidingKeys().size());for(var k:i.collidingKeys())key(o,k);text(o,i.reason());
            }
            o.writeInt(p.references().size());for(var r:p.references()){
                text(o,r.type());text(o,r.id());text(o,r.disposition());text(o,r.reason());
            }
            o.writeBoolean(p.preferences().isPresent());if(p.preferences().isPresent()){
                var f=p.preferences().orElseThrow();o.writeBoolean(f.incomingEnabled());o.writeBoolean(f.incomingPrecise());
                o.writeBoolean(f.localEnabled());o.writeBoolean(f.localPrecise());
            }
            entries(o,p.projectedEntries());people(o,p.projectedPeople());var c=p.capacity();
            o.writeLong(c.beforeOrganiser());o.writeLong(c.beforePeople());o.writeInt(c.entries());o.writeInt(c.people());
            o.writeLong(c.projected().organiser());o.writeLong(c.projected().people());strings(o,c.reasons());
            strings(o,p.blockers());strings(o,p.notes());
            o.writeInt(p.selectedTimed().size());for(var r:p.selectedTimed()){
                text(o,r.id());text(o,r.kind());text(o,r.when());o.writeBoolean(r.done());text(o,r.disposition().name());
            }
            var n=p.counts();o.writeLong(n.added());o.writeLong(n.unchanged());o.writeLong(n.conflicting());o.writeLong(n.rejected());o.writeLong(n.excludedReferences());
        });
    }
    private static String selection(RestoreContract.Selection s){
        return hash("ordinary-selection-v1",o->{
            text(o,s.token());o.writeInt(s.records().size());
            for(var r:s.records()){text(o,r.id());text(o,r.kind().name());text(o,r.when());o.writeBoolean(r.done());text(o,r.disposition().name());}
        });
    }
    private static String choices(ReminderRestorePolicy.Choices c){
        return hash("ordinary-choices-v1",o->{
            o.writeBoolean(c.enabled());o.writeBoolean(c.precise());set(o,c.eventOptIns());
            o.writeBoolean(c.notificationsAllowed());o.writeBoolean(c.exactAllowed());
        });
    }
    private static String snapshot(MergePlanner.Snapshot s,ReminderRestorePolicy.Context c){
        return hash("ordinary-snapshot-v1",o->{
            text(o,s.token());o.writeBoolean(s.verified());entries(o,s.entries());people(o,s.people());
            set(o,s.closePeople());set(o,s.eventAlerts());o.writeBoolean(s.enabled());o.writeBoolean(s.precise());set(o,s.watermarks());
            o.writeInt(s.correspondence().size());for(var e:new TreeMap<>(s.correspondence()).entrySet()){text(o,e.getKey());text(o,e.getValue());}
            o.writeLong(s.organiserBytes());o.writeLong(s.peopleBytes());o.writeInt(s.timestampLineBytes());
            text(o,c.token());o.writeLong(c.restoreStartMillis());text(o,c.restoreZone().getId());
            o.writeLong(c.nowMillis());text(o,c.currentZone().getId());o.writeBoolean(c.verified());
            o.writeInt(c.marks().size());for(var e:new TreeMap<>(c.marks()).entrySet()){text(o,e.getKey());text(o,e.getValue().toString());}
            o.writeInt(c.absoluteCutoffs().size());for(var e:new TreeMap<>(c.absoluteCutoffs()).entrySet()){text(o,e.getKey());o.writeLong(e.getValue());}
            o.writeInt(c.pending().size());for(var e:new TreeMap<>(c.pending()).entrySet()){text(o,e.getKey());o.writeLong(e.getValue());}
        });
    }
    /** Read and hash the same bounded stream used by the codec. The expected
     * digest must be retained from the actual independently reviewed source.
     * Caller owns the stream; no automatic reread or reopening of its URI. */
    public static Binding captureVerifiedSource(InputStream source,String reviewedSourceDigest,
            MergePlanner.Snapshot before,Map<MergePlanner.Key,MergePlanner.Skip> skips,
            MergePlanner.Plan reviewed,ReminderRestorePolicy.Choices choices,ReminderRestorePolicy.Context context,
            JournalMachine.Start start,UUID transaction,long generation,long pendingEpoch,
            Map<Target,Image> beforeImages,Map<Target,Image> afterImages)throws IOException{
        if(reviewedSourceDigest==null||!reviewedSourceDigest.matches("[0-9a-f]{64}"))
            throw new IOException("Invalid reviewed source digest");
        Objects.requireNonNull(source);
        MessageDigest md;
        try{md=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException ex){throw new AssertionError(ex);}
        var stream=new DigestInputStream(source,md);
        var decoded=BackupCodec.decode(stream);
        if(stream.read()!=-1)throw new IOException("Incomplete source verification");
        String actual=HexFormat.of().formatHex(md.digest());
        if(!actual.equals(reviewedSourceDigest))throw new IOException("Reviewed source changed");
        return capture(decoded,actual,before,skips,reviewed,choices,context,start,transaction,generation,pendingEpoch,beforeImages,afterImages);
    }
    // Package-private for model tests using synthetic source evidence only.
    static Binding capture(BackupCodec.Decoded incoming,String verifiedSourceDigest,
            MergePlanner.Snapshot before,Map<MergePlanner.Key,MergePlanner.Skip> skips,
            MergePlanner.Plan reviewed,ReminderRestorePolicy.Choices choices,ReminderRestorePolicy.Context context,
            JournalMachine.Start start,UUID transaction,long generation,long pendingEpoch,
            Map<Target,Image> beforeImages,Map<Target,Image> afterImages){
        if(!before.verified()||!context.verified()||!before.token().equals(context.token())
            ||context.restoreStartMillis()!=start.epochMillis()||context.nowMillis()!=start.epochMillis()
            ||!context.restoreZone().equals(ZoneId.of(start.zone()))||!context.currentZone().equals(context.restoreZone())
            ||!start.rulesStillAgree())throw new IllegalArgumentException("Unverified initial context");
        var plan=MergePlanner.plan(incoming,before,skips,new MergePlanner.PropertiesEstimator());
        if(!plan.restorable()||!plan.equals(reviewed))throw new IllegalArgumentException("Reviewed plan changed");
        var selected=RestoreContract.fromPlan(plan);
        if(RestoreContract.evaluate(selected,context,choices).blocked())throw new IllegalArgumentException("Policy blocked");
        var ownership=RestoreOwnership.derive(incoming,before,skips,start,transaction,generation,pendingEpoch);
        return new Binding(transaction,start,review(plan,verifiedSourceDigest),selection(selected),choices(choices),
            snapshot(before,context),ownership.digest(),beforeImages,afterImages);
    }
    /** Reconstruct candidate only from original verified inputs, not merged live data.
     * Independent marker remains the authority; no automatic repair of mismatches. */
    public static boolean matches(Binding expected,Marker marker,Binding reconstructed){
        return expected!=null&&marker!=null&&expected.equals(reconstructed)
            &&marker.matches(expected)&&expected.start().rulesStillAgree();
    }
}
