package org.relay.backup;
import org.relay.journal.*;
import java.io.*;
import java.time.*;
import java.util.*;
import static org.relay.backup.BackupCodecTest.*;
import static org.relay.backup.MergePlannerTest.*;

public final class OwnershipFrameTest {
    static int checks;
    static void verify(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    interface Task{void run()throws IOException;}
    static void reject(Task task)throws IOException{checks++;try{task.run();throw new AssertionError("Expected rejection");}catch(IOException expected){}}
    static InputStream stream(byte[] data){return new ByteArrayInputStream(data);}
    static JournalMachine.Binding bind(UUID tx,JournalMachine.Start start,String hash){
        var images=new EnumMap<JournalMachine.Target,JournalMachine.Image>(JournalMachine.Target.class);
        for(var t:JournalMachine.Target.values())images.put(t,JournalMachine.Image.absent());
        String h="0".repeat(64);
        return new JournalMachine.Binding(tx,start,h,h,h,h,hash,images,images);
    }
    static String digest(byte[] frame)throws Exception{
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(frame));
    }
    static String json(String id,String kind,String when){
        return "{\"id\":"+quote(id)+",\"kind\":"+quote(kind)+",\"title\":\"Test\",\"body\":\"\",\"when\":"+quote(when)+",\"carrier\":\"\",\"done\":false}";
    }
    public static void main(String[] args)throws Exception{
        String when="2026-12-09T10:00:00";
        String old=uid(1),added=uid(2),later=uid(3);
        var local=new MergePlanner.Entry(old,"REMINDER","Test","",when,"",false);
        var snapshot=snap(List.of(local),List.of(),Set.of());
        var input=legacyRecords(json(old,"REMINDER",when),json(added,"REMINDER",when),json(later,"EVENT_WEEKLY","2026-12-10T10:00:00"));
        var tx=UUID.fromString(uid(9));
        var start=JournalMachine.Start.capture(Instant.parse("2026-12-09T10:01:00Z").toEpochMilli(),ZoneOffset.UTC);
        long pending=Instant.parse("2026-12-09T10:00:00Z").toEpochMilli();
        var p=RestoreOwnership.derive(input,snapshot,Map.of(),start,tx,7,pending);
        byte[] bytes=p.encode();var binding=bind(tx,start,p.digest());var marker=JournalMachine.Marker.of(binding);
        verify(digest(bytes).equals(p.digest()),"Exact digest preimage");
        var restored=RestoreOwnership.decode(stream(bytes),binding,marker);
        verify(restored.existing().equals(p.existing())&&restored.additions().equals(p.additions()),"Exact records");
        verify(restored.oldGenerationMayConsider(old,7),"Old obligation retained");
        verify(!restored.oldGenerationMayConsider(added,7),"Historical import excluded");
        verify(!restored.oldGenerationMayConsider(later,7),"Future import excluded from old generation");
        verify(!restored.oldGenerationMayConsider(old,6),"Stale callback excluded");
        verify(Arrays.equals(bytes,restored.encode()),"Canonical round trip");
        reject(()->RestoreOwnership.decode(stream(bytes),binding,null));
        var other=bind(UUID.fromString(uid(10)),start,p.digest());
        reject(()->RestoreOwnership.decode(stream(bytes),other,JournalMachine.Marker.of(other)));
        for(int i=0;i<bytes.length;i++){
            byte[] prefix=Arrays.copyOf(bytes,i);reject(()->RestoreOwnership.decode(stream(prefix),binding,marker));
        }
        for(int i=0;i<bytes.length;i++)for(int bit=0;bit<8;bit++){
            byte[] corrupt=bytes.clone();corrupt[i]^=(byte)(1<<bit);
            reject(()->RestoreOwnership.decode(stream(corrupt),binding,marker));
        }
        byte[] extra=Arrays.copyOf(bytes,bytes.length+1);
        reject(()->RestoreOwnership.decode(stream(extra),binding,marker));
        var huge=new ByteArrayInputStream(new byte[RestoreOwnership.MAX_FRAME_BYTES+100]);
        reject(()->RestoreOwnership.decode(huge,binding,marker));
        verify(huge.available()==99,"Bounded read");
        var buf=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(buf)){
            out.writeUTF("ordinary-restore-ownership-model-v1");out.writeUTF(tx.toString());
            out.writeLong(start.epochMillis());out.writeUTF(start.zone());out.writeInt(start.offsetSeconds());
            out.writeUTF(start.local().toString());out.writeUTF(snapshot.token());out.writeLong(7);out.writeLong(pending);
            out.writeInt(2001);
        }
        byte[] badCount=buf.toByteArray();var fake=bind(tx,start,digest(badCount));
        reject(()->RestoreOwnership.decode(stream(badCount),fake,JournalMachine.Marker.of(fake)));
        buf.reset();
        try(var out=new DataOutputStream(buf)){
            out.writeUTF("ordinary-restore-ownership-model-v1");out.writeUTF(tx.toString());
            out.writeLong(start.epochMillis());out.writeUTF(start.zone());out.writeInt(start.offsetSeconds());
            out.writeUTF(start.local().toString());out.writeUTF(snapshot.token());out.writeLong(7);out.writeLong(pending);
            for(int i=0;i<2;i++){out.writeInt(1);out.writeUTF(old);out.writeUTF("REMINDER");out.writeUTF(when);out.writeBoolean(false);}
        }
        byte[] duplicate=buf.toByteArray();var dupBinding=bind(tx,start,digest(duplicate));
        reject(()->RestoreOwnership.decode(stream(duplicate),dupBinding,JournalMachine.Marker.of(dupBinding)));
        String[] rows=new String[2000];
        for(int i=0;i<rows.length;i++)rows[i]=json(uid(i+100),"EVENT_MONTHLY",when);
        var full=RestoreOwnership.derive(legacyRecords(rows),snap(List.of(),List.of(),Set.of()),Map.of(),start,tx,7,-1);
        byte[] fullBytes=full.encode();var fullBinding=bind(tx,start,full.digest());
        var fullDecoded=RestoreOwnership.decode(stream(fullBytes),fullBinding,JournalMachine.Marker.of(fullBinding));
        verify(fullDecoded.additions().size()==2000&&fullDecoded.existing().isEmpty(),"Count ceiling round trip");
        verify(fullBytes.length<=RestoreOwnership.MAX_FRAME_BYTES,"Frame ceiling");
        System.out.println("PASS persisted ownership frame: "+checks+" assertions; 2000-row fixture; no scheduler evidence");
    }
}
