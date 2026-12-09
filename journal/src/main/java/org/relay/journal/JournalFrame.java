package org.relay.journal;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

/** Experimental fixed-size state frame. No file creation, durable checkpoint
 * protocol, binding parser, scheduler calls or app integration. */
public final class JournalFrame {
    private JournalFrame() {}
    public static final int FRAME_BYTES=130;
    private static final int PAYLOAD_BYTES=98;
    private static final int MAGIC=0x4f524a31; // ORJ1
    private static final HexFormat HEX=HexFormat.of();
    private static byte[] sha(byte[] bytes) {
        try{return MessageDigest.getInstance("SHA-256").digest(bytes);}
        catch(java.security.NoSuchAlgorithmException ex){throw new AssertionError(ex);}
    }
    private static void require(boolean b,String reason)throws IOException {
        if(!b)throw new IOException(reason);
    }
    private static byte[] digestBytes(String value) {
        if(value==null||!value.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid digest");
        return HEX.parseHex(value);
    }
    // Version 1 codes are explicit, never derived from enum order.
    private static int phase(Phase p){return switch(p){
        case PREPARED->1;case APPLYING->2;case ROLLING_BACK->3;case ROLLED_BACK->4;
        case COMMITTED->5;case REPLANNING->6;case CLEANUP->7;
    };}
    private static Phase phase(int p)throws IOException{return switch(p){
        case 1->Phase.PREPARED;case 2->Phase.APPLYING;case 3->Phase.ROLLING_BACK;
        case 4->Phase.ROLLED_BACK;case 5->Phase.COMMITTED;case 6->Phase.REPLANNING;
        case 7->Phase.CLEANUP;default->throw new IOException("Unknown phase");
    };}
    private static int outcome(Outcome o){return switch(o){
        case UNDECIDED->0;case ROLLED_BACK->1;case COMMITTED->2;
    };}
    private static Outcome outcome(int o)throws IOException{return switch(o){
        case 0->Outcome.UNDECIDED;case 1->Outcome.ROLLED_BACK;
        case 2->Outcome.COMMITTED;default->throw new IOException("Unknown outcome");
    };}
    private static int bit(Target t){return switch(t){
        case ORGANISER->1;case PEOPLE->2;case SETTINGS->4;
    };}
    /** Expected checkpoint MUST come from independent verified evidence. A
     * checkpoint manufactured from the candidate frame is not verification. */
    public record Checkpoint(UUID transaction,long sequence,Outcome outcome,String frameDigest) {
        public Checkpoint {
            Objects.requireNonNull(transaction);Objects.requireNonNull(outcome);
            if(sequence<1)throw new IllegalArgumentException("Invalid checkpoint sequence");
            digestBytes(frameDigest);
        }
    }
    public static Checkpoint checkpointFor(State s) {
        return new Checkpoint(s.binding().transaction(),s.sequence(),s.outcome(),HEX.formatHex(sha(encode(s))));
    }
    public static byte[] encode(State s) {
        try {
            var buf=new ByteArrayOutputStream(FRAME_BYTES);
            var out=new DataOutputStream(buf);
            out.writeInt(MAGIC);out.writeByte(1);
            UUID tx=s.binding().transaction();
            out.writeLong(tx.getMostSignificantBits());out.writeLong(tx.getLeastSignificantBits());
            out.write(digestBytes(s.binding().digest()));out.writeLong(s.sequence());
            out.writeByte(phase(s.phase()));out.writeByte(outcome(s.outcome()));
            int mask=0;for(Target t:s.promoted())mask|=bit(t);out.writeByte(mask);
            boolean receipt=!s.receiptDigest().isEmpty();
            out.writeByte(receipt?1:0);
            out.write(receipt?digestBytes(s.receiptDigest()):new byte[32]);
            out.writeByte(s.alertsSafe()?1:0);out.flush();
            byte[] payload=buf.toByteArray();
            if(payload.length!=PAYLOAD_BYTES)throw new AssertionError("Frame size");
            out.write(sha(payload));out.flush();
            return buf.toByteArray();
        }catch(IOException ex){throw new AssertionError(ex);}
    }
    /** Read at most FRAME_BYTES+1, reject truncation/trailing data. Caller
     * independently verifies binding and marker, checkpoint freshness and
     * storage provenance. This cannot establish the authenticity of those inputs. */
    public static State decode(InputStream source,Binding binding,Marker marker,Checkpoint checkpoint)throws IOException {
        require(source!=null&&binding!=null&&marker!=null&&checkpoint!=null,"Missing recovery evidence");
        require(marker.equals(Marker.of(binding))&&binding.start().rulesStillAgree(),"Binding mismatch");
        byte[] frame=source.readNBytes(FRAME_BYTES);
        require(frame.length==FRAME_BYTES&&source.read()==-1,"Invalid frame length");
        byte[] payload=Arrays.copyOf(frame,PAYLOAD_BYTES);
        require(MessageDigest.isEqual(sha(payload),Arrays.copyOfRange(frame,PAYLOAD_BYTES,FRAME_BYTES)),"Invalid frame checksum");
        require(MessageDigest.isEqual(sha(frame),digestBytes(checkpoint.frameDigest())),"Checkpoint frame mismatch");
        var in=new DataInputStream(new ByteArrayInputStream(payload));
        require(in.readInt()==MAGIC&&in.readUnsignedByte()==1,"Unknown frame version");
        UUID tx=new UUID(in.readLong(),in.readLong());
        require(tx.equals(binding.transaction())&&tx.equals(checkpoint.transaction()),"Transaction mismatch");
        require(MessageDigest.isEqual(in.readNBytes(32),digestBytes(binding.digest())),"Immutable binding mismatch");
        long seq=in.readLong();
        require(seq>=1&&seq==checkpoint.sequence(),"Checkpoint sequence mismatch");
        Phase p=phase(in.readUnsignedByte());Outcome o=outcome(in.readUnsignedByte());
        require(o==checkpoint.outcome(),"Checkpoint outcome mismatch");
        int mask=in.readUnsignedByte();
        require((mask&~7)==0,"Unknown promotion bit");
        var promoted=EnumSet.noneOf(Target.class);
        for(Target t:Target.values())if((mask&bit(t))!=0)promoted.add(t);
        int flag=in.readUnsignedByte();
        require(flag==0||flag==1,"Invalid receipt flag");
        byte[] receipt=in.readNBytes(32);
        require(flag==1||Arrays.equals(receipt,new byte[32]),"Noncanonical absent receipt");
        int safe=in.readUnsignedByte();
        require(safe==0||safe==1,"Invalid alert flag");
        require(in.read()==-1,"Unexpected payload");
        try {
            var state=new State(binding,seq,p,o,promoted,flag==1?HEX.formatHex(receipt):"",safe==1);
            require(Arrays.equals(frame,encode(state)),"Noncanonical frame");
            return state;
        }catch(IllegalArgumentException ex){throw new IOException("Invalid journal state",ex);}
    }
}
