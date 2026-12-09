package org.relay.journal;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

/** Host-study lifecycle anchor. Independent binding and terminal evidence must
 * be verified by the future coordinator. This is not installation provenance. */
public final class LifecycleGate {
    private LifecycleGate(){}
    public static final int BYTES=167, BODY=135;
    private static final int MAGIC=0x4f524731; // ORG1
    private static final String ZERO="0".repeat(64);
    private static final UUID NO_TX=new UUID(0,0);
    private static final HexFormat HEX=HexFormat.of();
    public enum Phase { IDLE, PREPARING, ACTIVE, CLEANING }
    private static void require(boolean ok,String why)throws IOException{if(!ok)throw new IOException(why);}
    private static String digest(String h){
        if(h==null||!h.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid digest");
        return h;
    }
    private static byte[] sha(byte[] data){
        try{return MessageDigest.getInstance("SHA-256").digest(data);}
        catch(java.security.NoSuchAlgorithmException ex){throw new AssertionError(ex);}
    }
    public record Gate(long revision,Phase phase,UUID transaction,String bindingDigest,
                       long terminalSequence,Outcome outcome,String terminalFrame,String terminalEvidence) {
        public Gate {
            Objects.requireNonNull(phase);Objects.requireNonNull(transaction);Objects.requireNonNull(outcome);
            digest(bindingDigest);digest(terminalFrame);digest(terminalEvidence);
            if(revision<1)throw new IllegalArgumentException("Invalid gate revision");
            boolean idle=phase==Phase.IDLE, cleaning=phase==Phase.CLEANING;
            if(idle!=transaction.equals(NO_TX)||idle!=bindingDigest.equals(ZERO))
                throw new IllegalArgumentException("Invalid gate owner");
            if(cleaning){
                if(terminalSequence<1||outcome==Outcome.UNDECIDED||terminalFrame.equals(ZERO)||terminalEvidence.equals(ZERO))
                    throw new IllegalArgumentException("Missing terminal evidence");
            }else if(terminalSequence!=0||outcome!=Outcome.UNDECIDED||!terminalFrame.equals(ZERO)||!terminalEvidence.equals(ZERO))
                throw new IllegalArgumentException("Unexpected terminal fields");
        }
        /** Fixture/verified provisioning only. Never infer this from missing files. */
        public static Gate provisionedIdle(){return idle(1);}
        boolean owns(Binding b){return transaction.equals(b.transaction())&&bindingDigest.equals(b.digest());}
    }
    private static Gate idle(long revision){
        return new Gate(revision,Phase.IDLE,NO_TX,ZERO,0,Outcome.UNDECIDED,ZERO,ZERO);
    }
    private static long next(Gate g)throws IOException{
        require(g.revision()!=Long.MAX_VALUE,"Gate revision exhausted");return g.revision()+1;
    }
    /** Evidence digest is supplied independently by reviewed receipt/alert and
     * stage-cleanup adapters. This model does not generate or verify those proofs. */
    public record Terminal(State state,String independentEvidenceDigest) {
        public Terminal {
            Objects.requireNonNull(state);digest(independentEvidenceDigest);
            if(state.phase()!=JournalMachine.Phase.CLEANUP||!state.alertsSafe()
                ||state.outcome()==Outcome.UNDECIDED||independentEvidenceDigest.equals(ZERO))
                throw new IllegalArgumentException("Terminal proof required");
        }
    }
    public static Gate begin(Gate g,Binding b,boolean verifiedArtifactsAbsent)throws IOException{
        require(g.phase()==Phase.IDLE&&verifiedArtifactsAbsent&&b.start().rulesStillAgree(),"Cannot begin restore");
        return new Gate(next(g),Phase.PREPARING,b.transaction(),b.digest(),0,Outcome.UNDECIDED,ZERO,ZERO);
    }
    public static void requirePrepared(Gate g,State initial)throws IOException{
        require(g.phase()==Phase.PREPARING&&g.owns(initial.binding())
            &&initial.phase()==JournalMachine.Phase.PREPARED&&initial.sequence()==1
            &&initial.outcome()==Outcome.UNDECIDED,"Initial state not owned");
    }
    public static Gate activate(Gate g,State initial,State verifiedPersisted)throws IOException{
        requirePrepared(g,initial);
        require(initial.equals(verifiedPersisted),"Initial state not verified");
        return new Gate(next(g),Phase.ACTIVE,g.transaction(),g.bindingDigest(),0,Outcome.UNDECIDED,ZERO,ZERO);
    }
    public static Gate beginCleanup(Gate g,State current,Terminal proof)throws IOException{
        require(g.phase()==Phase.ACTIVE&&g.owns(current.binding())&&current.equals(proof.state()),"Terminal state not verified");
        var c=JournalFrame.checkpointFor(current);
        return new Gate(next(g),Phase.CLEANING,g.transaction(),g.bindingDigest(),c.sequence(),c.outcome(),
            c.frameDigest(),proof.independentEvidenceDigest());
    }
    public static void requireCleanup(Gate g,Terminal proof)throws IOException{
        State s=proof.state();var c=JournalFrame.checkpointFor(s);
        require(g.phase()==Phase.CLEANING&&g.owns(s.binding())&&g.terminalSequence()==c.sequence()
            &&g.outcome()==c.outcome()&&g.terminalFrame().equals(c.frameDigest())
            &&g.terminalEvidence().equals(proof.independentEvidenceDigest()),"Cleanup evidence changed");
    }
    public static Gate finish(Gate g,Terminal proof,boolean verifiedArtifactsAbsent)throws IOException{
        requireCleanup(g,proof);require(verifiedArtifactsAbsent,"Recovery files remain");
        return idle(next(g));
    }
    private static int phase(Phase p){return switch(p){case IDLE->1;case PREPARING->2;case ACTIVE->3;case CLEANING->4;};}
    private static Phase phase(int p)throws IOException{return switch(p){case 1->Phase.IDLE;case 2->Phase.PREPARING;case 3->Phase.ACTIVE;case 4->Phase.CLEANING;default->throw new IOException("Unknown gate phase");};}
    private static int outcome(Outcome o){return switch(o){case UNDECIDED->0;case ROLLED_BACK->1;case COMMITTED->2;};}
    private static Outcome outcome(int o)throws IOException{return switch(o){case 0->Outcome.UNDECIDED;case 1->Outcome.ROLLED_BACK;case 2->Outcome.COMMITTED;default->throw new IOException("Unknown gate outcome");};}
    public static byte[] encode(Gate g){
        try{
            var bytes=new ByteArrayOutputStream(BYTES);var out=new DataOutputStream(bytes);
            out.writeInt(MAGIC);out.writeByte(1);out.writeLong(g.revision());out.writeByte(phase(g.phase()));
            out.writeLong(g.transaction().getMostSignificantBits());out.writeLong(g.transaction().getLeastSignificantBits());
            out.write(HEX.parseHex(g.bindingDigest()));out.writeLong(g.terminalSequence());out.writeByte(outcome(g.outcome()));
            out.write(HEX.parseHex(g.terminalFrame()));out.write(HEX.parseHex(g.terminalEvidence()));out.flush();
            byte[] body=bytes.toByteArray();if(body.length!=BODY)throw new AssertionError("Gate body");
            out.write(sha(body));out.flush();return bytes.toByteArray();
        }catch(IOException ex){throw new AssertionError(ex);}
    }
    public static Gate decode(InputStream source)throws IOException{
        require(source!=null,"Missing lifecycle gate");
        byte[] all=source.readNBytes(BYTES);
        require(all.length==BYTES&&source.read()==-1,"Invalid gate length");
        byte[] body=Arrays.copyOf(all,BODY);
        require(MessageDigest.isEqual(sha(body),Arrays.copyOfRange(all,BODY,BYTES)),"Gate checksum");
        var in=new DataInputStream(new ByteArrayInputStream(body));
        require(in.readInt()==MAGIC&&in.readUnsignedByte()==1,"Gate version");
        try {
            long rev=in.readLong();Phase p=phase(in.readUnsignedByte());UUID tx=new UUID(in.readLong(),in.readLong());
            String binding=HEX.formatHex(in.readNBytes(32));long seq=in.readLong();Outcome o=outcome(in.readUnsignedByte());
            String frame=HEX.formatHex(in.readNBytes(32));String proof=HEX.formatHex(in.readNBytes(32));
            require(in.read()==-1,"Unexpected gate payload");
            return new Gate(rev,p,tx,binding,seq,o,frame,proof);
        }catch(IllegalArgumentException ex){throw new IOException("Invalid lifecycle state",ex);}
    }
}
