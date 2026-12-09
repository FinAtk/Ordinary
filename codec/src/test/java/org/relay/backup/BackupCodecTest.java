package org.relay.backup;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.lang.management.ManagementFactory;

/** Hand-authored schema-2 vectors or encoder-produced round trips, never historical. */
public final class BackupCodecTest {
    static final String ID="00000000-0000-0000-0000-000000000001";
    static final String EMPTY="{\"createdAt\":\"2026-12-04T00:00:00Z\",\"entries\":[],\"people\":[],\"closePeople\":[],\"alertPreferences\":{\"enabled\":false,\"precise\":false,\"localEventIds\":[]}}";
    static final String LEGACY="{\"schema\":1,\"entries\":[]}";
    static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static BackupCodec.Decoded read(String s)throws IOException{return BackupCodec.decode(new ByteArrayInputStream(bytes(s)));}
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    interface Task{void run()throws Exception;}
    static void rejects(String code,Task t)throws Exception{
        try{t.run();throw new AssertionError("Expected "+code);}catch(BackupCodec.Invalid e){check(code.equals(e.code),"Expected "+code+", got "+e.code);}
    }
    static String quote(String s){return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"";}
    static String hex(byte[] hash){StringBuilder s=new StringBuilder();for(byte b:hash)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    static String envelope(String payload)throws Exception{return envelopeWith(payload,hex(MessageDigest.getInstance("SHA-256").digest(bytes(payload))));}
    static String envelopeWith(String p,String digest){return "{\"format\":\"ordinary-backup\",\"schema\":2,\"encoding\":\"plain-json-utf8\",\"payload\":"+quote(p)+",\"sha256\":\""+digest+"\"}";}
    static String entry(String id,String body){return "{\"id\":"+quote(id)+",\"kind\":\"NOTE\",\"title\":\"Note\",\"body\":"+quote(body)+",\"when\":\"\",\"carrier\":\"\",\"done\":false}";}
    static String legacy(String entries){return "{\"schema\":1,\"entries\":["+entries+"]}";}
    static void ordinary()throws Exception{
        check(read(LEGACY).schema==1,"legacy");check(!read(LEGACY).data.containsKey("people"),"legacy absence");
        BackupCodec.Decoded d=read(envelope(EMPTY));check(d.schema==2&&d.restorable,"schema2");
        check(BackupCodec.decode(new ByteArrayInputStream(BackupCodec.encode(d.data))).data.equals(d.data),"round trip");
        check(read(envelope(" "+EMPTY+" ")).data.equals(d.data),"checksum original whitespace");
        String e=envelope(EMPTY);check(read(e.replace("plain-json-utf8","plain-json-utf8")).data.equals(d.data),"exact envelope");
        rejects("CHECKSUM_MISMATCH",()->read(envelopeWith("not json","0".repeat(64))));
        rejects("INVALID_JSON",()->read(envelope("not json")));
        rejects("INVALID_DIGEST",()->read(envelopeWith(EMPTY,"A".repeat(64))));
        rejects("UNSUPPORTED_SCHEMA",()->read("{\"schema\":3}"));
        rejects("UNSUPPORTED_ENCODING",()->read(e.replace("plain-json-utf8","base64")));
        rejects("UNSUPPORTED_FORMAT",()->read(e.replace("ordinary-backup","other")));
        rejects("DUPLICATE_KEY",()->read("{\"schema\":1,\"schema\":1,\"entries\":[]}"));
        rejects("DUPLICATE_KEY",()->read(envelope(EMPTY.replace("\"enabled\":false","\"enabled\":false,\"enabled\":true"))));
        rejects("TRAILING_DATA",()->read(LEGACY+"x"));
        rejects("INVALID_JSON",()->read(LEGACY.substring(0,LEGACY.length()-1)));
        rejects("INVALID_FIELDS",()->read(LEGACY.replace("\"entries\"","\"wrong\"")));
        rejects("INVALID_TYPE",()->read("{\"schema\":1,\"entries\":{}}"));
        rejects("INVALID_SCHEMA",()->read("{\"schema\":\"1\",\"entries\":[]}"));
        for(String n:List.of("1.0","1e0","2147483648","01"))
            rejects("INVALID_INTEGER",()->read("{\"schema\":"+n+",\"entries\":[]}"));
        for(String n:List.of("NaN","Infinity","null"))
            rejects("INVALID_JSON",()->read("{\"schema\":"+n+",\"entries\":[]}"));
        rejects("INVALID_UTF8",()->BackupCodec.decode(new ByteArrayInputStream(new byte[]{(byte)0xc0,(byte)0xaf})));
        rejects("INVALID_UTF8",()->BackupCodec.decode(new ByteArrayInputStream(new byte[]{(byte)0xe2,(byte)0x82})));
        rejects("INVALID_UTF8",()->BackupCodec.decode(new ByteArrayInputStream(new byte[]{(byte)0xed,(byte)0xa0,(byte)0x80})));
        rejects("INVALID_JSON",()->read("\ufeff"+LEGACY));
        for(String u:List.of("\\ud800","\\udc00","\\udc00\\ud800","\\ud800a"))
            rejects("INVALID_UNICODE_LONE_SURROGATE",()->read(legacy(entry(ID,"x").replace("\"x\"","\""+u+"\""))));
        check(read(legacy(entry(ID,"a😀b"))).restorable,"valid surrogate pair");
        check(read(legacy(entry(ID,"a".repeat(49998)+"😀"))).restorable,"UTF16 pair boundary");
        rejects("STRING_LIMIT",()->read(legacy(entry(ID,"a".repeat(49999)+"😀"))));
        rejects("DUPLICATE_ID",()->read(legacy(entry(ID,"a")+","+entry(ID,"b"))));
        rejects("IDENTIFIER_TOO_LONG",()->read(legacy(entry(ID+"0","x"))));
        rejects("IDENTIFIER_TOO_LONG",()->read(legacy(entry("a".repeat(50001),"x"))));
        rejects("INVALID_IDENTIFIER",()->read(legacy(entry("bad","x"))));
        check(read(legacy(entry("1-1-1-1-1","x"))).restorable,"preserve accepted noncanonical organiser identity");
        rejects("IDENTIFIER_TOO_LONG",()->read(envelope(EMPTY.replace("\"closePeople\":[]","\"closePeople\":[\""+ID+"0\"]"))));
        rejects("IDENTIFIER_TOO_LONG",()->read(envelope(EMPTY.replace("\"localEventIds\":[]","\"localEventIds\":[\""+ID+"0\"]"))));
        read(envelope(EMPTY.replace("\"closePeople\":[]","\"closePeople\":[\""+ID+"\"]"))); // Resolution belongs to the merge planner.
        read(envelope(EMPTY.replace("\"localEventIds\":[]","\"localEventIds\":[\""+ID+"\"]"))); // Resolution belongs to the merge planner.
        for(String t:List.of("2026-02-30T00:00:00Z","2026-12-04T24:00:00Z","2026-12-04T23:59:60Z","2026-12-04T00:00:00+00:00"))
            rejects("INVALID_TIMESTAMP",()->read(envelope(EMPTY.replace("2026-12-04T00:00:00Z",t))));
        check(read(envelope(EMPTY.replace("2026-12-04T00:00:00Z","+1000000000-12-31T23:59:59Z"))).restorable,"extended instant");
        String event=entry(ID,"x").replace("\"NOTE\"","\"EVENT\"").replace("\"when\":\"\"","\"when\":\"+999999999-12-31T23:59:59.123456789\"");
        check(read(legacy(event)).restorable,"extended local date");
        rejects("INVALID_LOCAL_TIME",()->read(legacy(event.replace("+999999999-12-31","2026-02-30"))));
        String many=String.join(",",Collections.nCopies(2001,"{}"));
        rejects("COUNT_LIMIT",()->read(legacy(many)));
        rejects("STRUCTURE_LIMIT",()->read("{\"schema\":1,\"entries\":"+ "[".repeat(9)+"0"+"]".repeat(9)+"}"));
        // Schema 2 hand-authored, including escaped outer spelling of identical inner text.
        String esc=e.replace("\\\"createdAt\\\"","\\u0022createdAt\\u0022");
        check(!esc.equals(e)&&read(esc).data.equals(d.data),"same digest after outer unescape");
        String person="{\"id\":\""+ID+"\",\"name\":\"Test\",\"phone\":\"+61400000000\",\"preferred\":\"SMS\"}";
        String p=EMPTY.replace("\"people\":[]","\"people\":["+person+"]").replace("\"closePeople\":[]","\"closePeople\":[\""+ID+"\"]");
        check(read(envelope(p)).restorable,"People reference");
        rejects("DUPLICATE_REFERENCE",()->read(envelope(p.replace("\"closePeople\":[\""+ID+"\"]","\"closePeople\":[\""+ID+"\",\""+ID+"\"]"))));
        rejects("DUPLICATE_IDENTITY",()->read(envelope(p.replace(person,person+","+person))));
        rejects("IDENTIFIER_TOO_LONG",()->read(envelope(p.replace("\"id\":\""+ID+"\"","\"id\":\""+ID+"0\""))));
        // Capacity boundary against conservative timestamp and integrity framing.
        List<String> records=new ArrayList<>();
        for(int i=0;i<41;i++)records.add(entry(String.format(Locale.ROOT,"00000000-0000-0000-0000-%012d",i+1),"a".repeat(50000)));
        String lastId="00000000-0000-0000-0000-000000000042";records.add(entry(lastId,""));
        long base=read(legacy(String.join(",",records))).organiserBytes;
        int remaining=(int)(2097152-base);check(remaining>0&&remaining<50000,"capacity setup "+remaining);
        records.set(41,entry(lastId,"a".repeat(remaining)));
        BackupCodec.Decoded exact=read(legacy(String.join(",",records)));
        check(exact.organiserBytes==2097152&&exact.restorable,"capacity inclusive");
        records.set(41,entry(lastId,"a".repeat(remaining+1)));
        BackupCodec.Decoded extra=read(legacy(String.join(",",records)));
        check(extra.organiserBytes==2097153&&!extra.restorable,"capacity classification");
        // Verify Properties escaping changes projection (one quote is one byte; non-ASCII six).
        check(read(legacy(entry(ID,"é"))).organiserBytes-read(legacy(entry(ID,"a"))).organiserBytes==5,"Properties Unicode escape projection");
        System.out.println("PASS hand-authored malformed, identity, capacity, Unicode and encoder round-trip checks");
    }
    static final class Padded extends InputStream{
        final byte[] head,tail;final long padding;long pos,readCount;int readsAfterExcess;
        Padded(String head,long padding,String tail){this.head=bytes(head);this.padding=padding;this.tail=bytes(tail);}
        long size(){return head.length+padding+tail.length;}
        @Override public int read(){if(pos>=size())return -1;int b=pos<head.length?head[(int)pos]&255:pos<head.length+padding?' ':tail[(int)(pos-head.length-padding)]&255;pos++;readCount++;return b;}
        @Override public int read(byte[] b,int off,int len){
            if(pos>=size())return -1;int n=(int)Math.min(len,size()-pos);
            for(int i=0;i<n;i++)b[off+i]=(byte)read();return n;
        }
    }
    static Padded payloadAt(int size)throws Exception{
        long spaces=size-bytes(EMPTY).length;MessageDigest md=MessageDigest.getInstance("SHA-256");byte[] block=new byte[8192];Arrays.fill(block,(byte)' ');
        for(long n=spaces;n>0;n-=Math.min(n,block.length))md.update(block,0,(int)Math.min(n,block.length));md.update(bytes(EMPTY));
        return new Padded("{\"format\":\"ordinary-backup\",\"schema\":2,\"encoding\":\"plain-json-utf8\",\"payload\":\"",spaces,
            quote(EMPTY).substring(1)+",\"sha256\":\""+hex(md.digest())+"\"}");
    }
    static void memory()throws Exception{
        long start=System.nanoTime();
        String empty=envelope(EMPTY);
        for(int delta=-1;delta<=1;delta++){
            Padded p=new Padded(empty,BackupCodec.ENCODED_LIMIT+delta-bytes(empty).length,"");
            if(delta<=0)check(BackupCodec.decode(p).restorable,"encoded inclusive");
            else{rejects("ENCODED_TOO_LARGE",()->BackupCodec.decode(p));check(p.readCount==BackupCodec.ENCODED_LIMIT+1L,"exact first excess");}
        }
        for(int delta=-1;delta<=1;delta++){
            Padded p=payloadAt(BackupCodec.DECODED_LIMIT+delta);
            if(delta<=0)check(BackupCodec.decode(p).restorable,"decoded inclusive");
            else rejects("DECODED_TOO_LARGE",()->BackupCodec.decode(p));
        }
        Padded hostile=new Padded(empty,BackupCodec.ENCODED_LIMIT*4L,"");
        rejects("ENCODED_TOO_LARGE",()->BackupCodec.decode(hostile));
        check(hostile.readCount==BackupCodec.ENCODED_LIMIT+1L,"oversized stream not drained");
        long peak=ManagementFactory.getMemoryPoolMXBeans().stream().filter(p->p.getType()==java.lang.management.MemoryType.HEAP)
            .mapToLong(p->p.getPeakUsage().getUsed()).sum();
        System.out.printf(Locale.ROOT,"PASS memory boundaries; summed heap pool peaks=%d bytes; elapsed=%.3fs; maxHeap=%d%n",peak,(System.nanoTime()-start)/1e9,Runtime.getRuntime().maxMemory());
    }
    public static void main(String[] args)throws Exception{
        if(args.length==1&&args[0].equals("memory"))memory();else ordinary();
    }
}
