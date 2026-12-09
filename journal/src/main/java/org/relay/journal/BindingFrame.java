package org.relay.journal;

import java.io.*;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import static org.relay.journal.JournalMachine.*;

/** Bounded host-study serialization of the immutable Binding, not the complete
 * reviewed inputs or an Android storage adapter. Independently read lifecycle
 * gate is mandatory; checksums detect corruption, not malicious replacement. */
public final class BindingFrame {
    private BindingFrame(){}
    public static final int MAX_BYTES=1024;
    private static final int MAGIC=0x4f524231; // ORB1
    private static final HexFormat HEX=HexFormat.of();
    private static final List<Target> TARGETS=List.of(Target.ORGANISER,Target.PEOPLE,Target.SETTINGS);
    private static void require(boolean ok,String reason)throws IOException{if(!ok)throw new IOException(reason);}
    private static byte[] sha(byte[] data){
        try{return MessageDigest.getInstance("SHA-256").digest(data);}
        catch(java.security.NoSuchAlgorithmException ex){throw new AssertionError(ex);}
    }
    private static byte[] digest(String s)throws IOException{
        require(s!=null&&s.matches("[0-9a-f]{64}"),"Invalid digest");return HEX.parseHex(s);
    }
    private static String digest(DataInputStream in)throws IOException{
        byte[] b=in.readNBytes(32);require(b.length==32,"Truncated digest");return HEX.formatHex(b);
    }
    private static void string(DataOutputStream out,String s,int cap)throws IOException{
        require(s!=null&&s.length()>0&&s.length()<=cap&&s.chars().allMatch(c->c>=33&&c<=126),"Invalid bounded text");
        out.writeByte(s.length());for(int i=0;i<s.length();i++)out.writeByte(s.charAt(i));
    }
    private static String string(DataInputStream in,int cap)throws IOException{
        int n=in.readUnsignedByte();require(n>0&&n<=cap,"Invalid text length");
        var s=new StringBuilder(n);for(int i=0;i<n;i++){int c=in.readUnsignedByte();require(c>=33&&c<=126,"Invalid text byte");s.append((char)c);}
        return s.toString();
    }
    private static void image(DataOutputStream out,Image i,Target target)throws IOException{
        // Organiser/People limits come from existing planner. Settings is
        // deliberately an experimental host-study ceiling, not approved policy.
        long limit=target==Target.ORGANISER?2097152L:4194304L;
        require(i.length()>=0&&i.length()<=limit,"Image exceeds study limit");
        out.writeByte(i.present()?1:0);out.writeLong(i.length());
        out.write(i.present()?digest(i.sha256()):new byte[32]);
    }
    private static Image image(DataInputStream in,Target target)throws IOException{
        int flag=in.readUnsignedByte();require(flag<=1,"Invalid presence flag");
        long length=in.readLong();long limit=target==Target.ORGANISER?2097152L:4194304L;
        require(length>=0&&length<=limit,"Image exceeds study limit");
        String hash=digest(in);
        if(flag==0){require(length==0&&hash.equals("0".repeat(64)),"Invalid absent image");return Image.absent();}
        return new Image(true,length,hash);
    }
    public static byte[] encode(Binding b)throws IOException{
        Objects.requireNonNull(b);require(b.start().rulesStillAgree(),"Captured zone rules differ");
        var buf=new ByteArrayOutputStream(MAX_BYTES);var out=new DataOutputStream(buf);
        out.writeInt(MAGIC);out.writeByte(1);
        out.writeLong(b.transaction().getMostSignificantBits());out.writeLong(b.transaction().getLeastSignificantBits());
        var start=b.start();out.writeLong(start.epochMillis());string(out,start.zone(),128);
        out.writeInt(start.offsetSeconds());string(out,start.local().toString(),64);
        for(String h:List.of(b.review(),b.selection(),b.choices(),b.snapshot(),b.obligations()))out.write(digest(h));
        for(Target target:TARGETS){image(out,b.before().get(target),target);image(out,b.after().get(target),target);}
        out.flush();byte[] payload=buf.toByteArray();out.write(sha(payload));out.flush();
        require(buf.size()<=MAX_BYTES,"Binding frame too large");return buf.toByteArray();
    }
    public static Binding decode(InputStream source,LifecycleGate.Gate gate)throws IOException{
        require(source!=null&&gate!=null&&gate.phase()!=LifecycleGate.Phase.IDLE,"Independent owned gate required");
        byte[] all=source.readNBytes(MAX_BYTES+1);
        require(all.length<=MAX_BYTES&&all.length>32,"Invalid binding length");
        byte[] payload=Arrays.copyOf(all,all.length-32);
        require(MessageDigest.isEqual(sha(payload),Arrays.copyOfRange(all,payload.length,all.length)),"Binding checksum");
        try{
            var in=new DataInputStream(new ByteArrayInputStream(payload));
            require(in.readInt()==MAGIC&&in.readUnsignedByte()==1,"Unknown binding version");
            UUID tx=new UUID(in.readLong(),in.readLong());long epoch=in.readLong();
            String zone=string(in,128);int offset=in.readInt();String local=string(in,64);
            var start=new Start(epoch,zone,offset,LocalDateTime.parse(local));
            require(start.rulesStillAgree(),"Captured zone rules differ");
            String review=digest(in),selection=digest(in),choices=digest(in),snapshot=digest(in),obligations=digest(in);
            var before=new EnumMap<Target,Image>(Target.class);var after=new EnumMap<Target,Image>(Target.class);
            for(Target t:TARGETS){before.put(t,image(in,t));after.put(t,image(in,t));}
            require(in.read()==-1,"Trailing binding payload");
            var binding=new Binding(tx,start,review,selection,choices,snapshot,obligations,before,after);
            require(gate.owns(binding),"Independent gate does not bind record");
            require(Arrays.equals(all,encode(binding)),"Noncanonical binding");
            return binding;
        }catch(IllegalArgumentException|DateTimeException ex){throw new IOException("Invalid binding fields",ex);}
    }
}
