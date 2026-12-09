package org.relay.journal;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

/** Experimental two-slot protocol. Storage durability and single-writer
 * ownership are adapter contracts, not established by this JVM model. */
public final class CheckpointStore {
    private CheckpointStore() {}
    public static final int CHECKPOINT_BYTES=94;
    private static final int PAYLOAD_BYTES=62;
    private static final int MAGIC=0x4f524331; // ORC1
    private static final HexFormat HEX=HexFormat.of();
    private static byte[] sha(byte[] b) {
        try{return MessageDigest.getInstance("SHA-256").digest(b);}
        catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    private static void require(boolean ok,String message)throws IOException {
        if(!ok)throw new IOException(message);
    }
    /** Reads must distinguish missing from valid bytes. Writes must establish
     * durable bytes AND namespace before returning. No non-atomic checkpoint
     * replacement fallback. Caller must hold exclusive transaction ownership
     * across read/advance; no concurrent writers or unrelated cleanup. */
    public interface Storage {
        InputStream readCheckpoint()throws IOException;
        InputStream readSlot(int slot)throws IOException;
        void writeInactiveSlotDurably(int slot,byte[] frame)throws IOException;
        void replaceCheckpointDurably(byte[] checkpoint)throws IOException;
    }
    private static int outcome(Outcome o){return switch(o){
        case UNDECIDED->0;case ROLLED_BACK->1;case COMMITTED->2;
    };}
    private static Outcome outcome(int o)throws IOException{return switch(o){
        case 0->Outcome.UNDECIDED;case 1->Outcome.ROLLED_BACK;case 2->Outcome.COMMITTED;
        default->throw new IOException("Unknown checkpoint outcome");
    };}
    public static byte[] encode(JournalFrame.Checkpoint c) {
        try {
            var buf=new ByteArrayOutputStream(CHECKPOINT_BYTES);
            var out=new DataOutputStream(buf);
            out.writeInt(MAGIC);out.writeByte(1);
            out.writeLong(c.transaction().getMostSignificantBits());
            out.writeLong(c.transaction().getLeastSignificantBits());
            out.writeLong(c.sequence());out.writeByte(outcome(c.outcome()));
            out.write(HEX.parseHex(c.frameDigest()));out.flush();
            byte[] body=buf.toByteArray();
            if(body.length!=PAYLOAD_BYTES)throw new AssertionError("Checkpoint size");
            out.write(sha(body));out.flush();return buf.toByteArray();
        }catch(IOException e){throw new AssertionError(e);}
    }
    public static JournalFrame.Checkpoint decode(InputStream source)throws IOException {
        require(source!=null,"Checkpoint missing");
        byte[] all=source.readNBytes(CHECKPOINT_BYTES);
        require(all.length==CHECKPOINT_BYTES&&source.read()==-1,"Checkpoint length");
        byte[] body=Arrays.copyOf(all,PAYLOAD_BYTES);
        require(MessageDigest.isEqual(sha(body),Arrays.copyOfRange(all,PAYLOAD_BYTES,CHECKPOINT_BYTES)),"Checkpoint checksum");
        var in=new DataInputStream(new ByteArrayInputStream(body));
        require(in.readInt()==MAGIC&&in.readUnsignedByte()==1,"Checkpoint version");
        UUID tx=new UUID(in.readLong(),in.readLong());
        long seq=in.readLong();require(seq>=1,"Checkpoint sequence");
        Outcome outcome=outcome(in.readUnsignedByte());
        String digest=HEX.formatHex(in.readNBytes(32));
        require(in.read()==-1,"Trailing checkpoint payload");
        return new JournalFrame.Checkpoint(tx,seq,outcome,digest);
    }
    private static int slot(long seq){return (int)(seq&1L);}
    /** Never scan both slots for the highest sequence or fall back to old state
     * when the committed checkpoint is invalid. Missing is not proof of absence. */
    public static State read(Storage storage,Binding binding,Marker marker)throws IOException {
        JournalFrame.Checkpoint checkpoint;
        try(InputStream in=storage.readCheckpoint()){checkpoint=decode(in);}
        try(InputStream in=storage.readSlot(slot(checkpoint.sequence()))){
            return JournalFrame.decode(in,binding,marker,checkpoint);
        }
    }
    /** Caller must supply a state produced by the reviewed decision machine.
     * This layer validates sequence, identity and irreversible outcome, not the
     * evidence authorising a transition. On any failure, reread; never assume
     * commit failed just because the final durability acknowledgement failed. */
    public static void advance(Storage storage,Binding binding,Marker marker,
                               State expected,State next)throws IOException {
        State current=read(storage,binding,marker);
        require(current.equals(expected),"Stale expected state");
        require(current.sequence()!=Long.MAX_VALUE&&next.sequence()==current.sequence()+1,"Nonconsecutive sequence");
        require(next.binding().equals(current.binding()),"Binding changed");
        if(current.outcome()!=Outcome.UNDECIDED)
            require(next.outcome()==current.outcome(),"Irreversible outcome changed");
        if(current.outcome()==Outcome.COMMITTED)
            require(next.receiptDigest().equals(current.receiptDigest()),"Receipt changed");
        byte[] frame=JournalFrame.encode(next);
        storage.writeInactiveSlotDurably(slot(next.sequence()),frame);
        // Read-back is a consistency check, not proof of power-loss durability.
        var candidate=JournalFrame.checkpointFor(next);
        try(InputStream in=storage.readSlot(slot(next.sequence()))){
            require(next.equals(JournalFrame.decode(in,binding,marker,candidate)),"Slot read-back mismatch");
        }
        storage.replaceCheckpointDurably(encode(candidate));
        require(next.equals(read(storage,binding,marker)),"Checkpoint read-back mismatch");
    }
}
