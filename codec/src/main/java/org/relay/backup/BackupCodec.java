package org.relay.backup;

import java.io.*;
import java.nio.charset.*;
import java.security.*;
import java.time.*;
import java.util.*;

/** Step 3.1 candidate. Data only; no Android or live-store access. */
public final class BackupCodec {
    public static final int DECODED_LIMIT = 10 * 1024 * 1024, ENCODED_LIMIT = 12 * 1024 * 1024;
    public static final int IDENTIFIER_LIMIT = 36;
    public static final class Invalid extends IOException {
        public final String code;
        Invalid(String code) { super(code); this.code = code; }
    }
    private static Invalid invalid(String code) { return new Invalid(code); }
    public static final class Decoded {
        public final int schema;
        public final Map<String,Object> data;
        public final boolean restorable;
        public final long organiserBytes, peopleBytes;
        private Decoded(int schema, Map<String,Object> data, boolean restorable, long organiserBytes, long peopleBytes) {
            this.schema=schema; this.data=freezeMap(data); this.restorable=restorable;
            this.organiserBytes=organiserBytes; this.peopleBytes=peopleBytes;
        }
    }
    // Read at most remaining + 1 byte, never drain an oversized stream.
    private static final class Bounded extends FilterInputStream {
        long count;
        final long limit;
        Bounded(InputStream in, long limit) { super(in); this.limit=limit; }
        private void add(int n) throws IOException { if(n>0 && (count+=n)>limit) throw invalid("ENCODED_TOO_LARGE"); }
        @Override public int read() throws IOException { int b=in.read(); if(b!=-1)add(1); return b; }
        @Override public int read(byte[] b,int off,int len) throws IOException {
            int n=in.read(b,off,(int)Math.min(len,limit-count+1)); add(n); return n;
        }
    }
    // Chunked UTF-8 payload; no full untrusted raw file or second giant UTF-16 string.
    private static final class Bytes extends OutputStream {
        final int limit; final String error; int size; final List<byte[]> chunks=new ArrayList<>();
        Bytes(int limit,String error){this.limit=limit;this.error=error;}
        @Override public void write(int b)throws IOException{
            if(size==limit)throw invalid(error);
            int at=size%8192; if(at==0)chunks.add(new byte[8192]);
            chunks.get(size/8192)[at]=(byte)b;size++;
        }
        void cp(int c)throws IOException{
            if(c<0x80)write(c);
            else if(c<0x800){write(0xc0|(c>>6));write(0x80|(c&63));}
            else if(c<0x10000){write(0xe0|(c>>12));write(0x80|((c>>6)&63));write(0x80|(c&63));}
            else{write(0xf0|(c>>18));write(0x80|((c>>12)&63));write(0x80|((c>>6)&63));write(0x80|(c&63));}
        }
        InputStream input(){
            List<InputStream> all=new ArrayList<>();
            for(int i=0;i<chunks.size();i++)all.add(new ByteArrayInputStream(chunks.get(i),0,Math.min(8192,size-i*8192)));
            return new SequenceInputStream(Collections.enumeration(all));
        }
        String digest(){
            try{MessageDigest md=MessageDigest.getInstance("SHA-256");
                for(int i=0;i<chunks.size();i++)md.update(chunks.get(i),0,Math.min(8192,size-i*8192));
                StringBuilder s=new StringBuilder(64);
                for(byte b:md.digest()){s.append(Character.forDigit((b>>4)&15,16));s.append(Character.forDigit(b&15,16));}
                return s.toString();
            }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
        }
        byte[] array(){byte[] out=new byte[size];for(int i=0;i<chunks.size();i++)System.arraycopy(chunks.get(i),0,out,i*8192,Math.min(8192,size-i*8192));return out;}
    }
    private static Reader utf8(InputStream in){
        return new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)),8192);
    }
    private interface Sink {void put(int cp)throws IOException;}
    private static final class Parser {
        final Reader in; final boolean envelope; int c, nodes;
        Parser(Reader in,boolean envelope)throws IOException{this.in=in;this.envelope=envelope;next();}
        void next()throws IOException{try{c=in.read();}catch(CharacterCodingException e){throw invalid("INVALID_UTF8");}}
        void ws()throws IOException{while(c==' '||c=='\n'||c=='\r'||c=='\t')next();}
        void take(int expected)throws IOException{if(c!=expected)throw invalid("INVALID_JSON");next();}
        Object parse()throws IOException{Object v=value(1,"");ws();if(c!=-1)throw invalid("TRAILING_DATA");return v;}
        Object value(int depth,String key)throws IOException{
            ws();if(depth>8||++nodes>40000)throw invalid("STRUCTURE_LIMIT");
            if(c=='{'){
                next();ws();Map<String,Object> m=new LinkedHashMap<>();
                if(c=='}'){next();return m;}
                while(true){
                    if(m.size()>=16)throw invalid("STRUCTURE_LIMIT");
                    String k=string(64);if(m.containsKey(k))throw invalid("DUPLICATE_KEY");
                    ws();take(':');m.put(k,value(depth+1,k));ws();
                    if(c=='}'){next();return m;}take(',');ws();
                }
            }
            if(c=='['){
                next();ws();List<Object> a=new ArrayList<>();
                int cap=("people".equals(key)||"closePeople".equals(key))?250:2000;
                if(c==']'){next();return a;}
                while(true){if(a.size()==cap)throw invalid("COUNT_LIMIT");a.add(value(depth+1,("closePeople".equals(key)||"localEventIds".equals(key))?key:""));ws();if(c==']'){next();return a;}take(',');ws();}
            }
            if(c=='"'){
                if(envelope&&depth==2&&"payload".equals(key)){
                    Bytes b=new Bytes(DECODED_LIMIT,"DECODED_TOO_LARGE");quoted(b::cp);return b;
                }
                if("id".equals(key)||"closePeople".equals(key)||"localEventIds".equals(key)){
                    StringBuilder id=new StringBuilder();quoted(cp->{if(id.length()+Character.charCount(cp)>IDENTIFIER_LIMIT)throw invalid("IDENTIFIER_TOO_LONG");id.appendCodePoint(cp);});return id.toString();
                }
                return string(50000);
            }
            if(c=='t'){literal("true");return Boolean.TRUE;}
            if(c=='f'){literal("false");return Boolean.FALSE;}
            if(c=='-'||(c>='0'&&c<='9')){
                StringBuilder n=new StringBuilder();if(c=='-'){n.append('-');next();}
                if(c=='0'){n.append('0');next();if(c>='0'&&c<='9')throw invalid("INVALID_INTEGER");}
                else{if(c<'1'||c>'9')throw invalid("INVALID_INTEGER");while(c>='0'&&c<='9'){if(n.length()>=11)throw invalid("INVALID_INTEGER");n.append((char)c);next();}}
                if(c=='.'||c=='e'||c=='E')throw invalid("INVALID_INTEGER");
                try{return Integer.valueOf(n.toString());}catch(NumberFormatException e){throw invalid("INVALID_INTEGER");}
            }
            throw invalid("INVALID_JSON");
        }
        void literal(String s)throws IOException{for(int i=0;i<s.length();i++)take(s.charAt(i));}
        String string(int cap)throws IOException{
            StringBuilder b=new StringBuilder();
            quoted(cp->{if(b.length()+Character.charCount(cp)>cap)throw invalid("STRING_LIMIT");b.appendCodePoint(cp);});
            return b.toString();
        }
        // Decode one UTF-16 unit, rejecting unescaped controls and non-JSON escapes.
        int unit()throws IOException{
            if(c<32||c=='"')throw invalid("INVALID_JSON");
            if(c!='\\'){int x=c;next();return x;}
            next();int x=c;next();
            switch(x){
                case '"':case '\\':case '/':return x;
                case 'b':return 8;case 'f':return 12;case 'n':return 10;case 'r':return 13;case 't':return 9;
                case 'u':
                    int n=0;for(int i=0;i<4;i++){
                        int d=c>='0'&&c<='9'?c-'0':c>='a'&&c<='f'?c-'a'+10:c>='A'&&c<='F'?c-'A'+10:-1;
                        if(d<0)throw invalid("INVALID_JSON");n=n*16+d;next();
                    }return n;
                default:throw invalid("INVALID_JSON");
            }
        }
        void quoted(Sink sink)throws IOException{
            take('"');
            while(c!='"'){
                int a=unit();
                if(Character.isHighSurrogate((char)a)){
                    if(c=='"'||c==-1)throw invalid("INVALID_UNICODE_LONE_SURROGATE");
                    int b=unit();if(!Character.isLowSurrogate((char)b))throw invalid("INVALID_UNICODE_LONE_SURROGATE");
                    sink.put(Character.toCodePoint((char)a,(char)b));
                }else if(Character.isLowSurrogate((char)a))throw invalid("INVALID_UNICODE_LONE_SURROGATE");
                else sink.put(a);
            }
            next();
        }
    }
    public static Decoded decode(InputStream source)throws IOException{
        Bounded b=new Bounded(Objects.requireNonNull(source),ENCODED_LIMIT);
        Map<String,Object> root=obj(new Parser(utf8(b),true).parse());
        Object version=root.get("schema");
        if(!(version instanceof Integer))throw invalid("INVALID_SCHEMA");
        int v=(Integer)version;
        if(v==1){keys(root,"schema","entries");if(b.count>DECODED_LIMIT)throw invalid("DECODED_TOO_LARGE");return validate(1,root);}
        if(v!=2)throw invalid("UNSUPPORTED_SCHEMA");
        keys(root,"format","schema","encoding","payload","sha256");
        if(!"ordinary-backup".equals(root.get("format")))throw invalid("UNSUPPORTED_FORMAT");
        if(!"plain-json-utf8".equals(root.get("encoding")))throw invalid("UNSUPPORTED_ENCODING");
        if(!(root.get("payload") instanceof Bytes))throw invalid("INVALID_TYPE");
        String digest=str(root.get("sha256"),64);
        if(!digest.matches("[0-9a-f]{64}"))throw invalid("INVALID_DIGEST");
        Bytes payload=(Bytes)root.get("payload");
        if(!payload.digest().equals(digest))throw invalid("CHECKSUM_MISMATCH");
        return validate(2,obj(new Parser(utf8(payload.input()),false).parse()));
    }
    @SuppressWarnings("unchecked") private static Map<String,Object> obj(Object o)throws Invalid{
        if(!(o instanceof Map))throw invalid("INVALID_TYPE");return (Map<String,Object>)o;
    }
    @SuppressWarnings("unchecked") private static List<Object> arr(Object o,int limit)throws Invalid{
        if(!(o instanceof List))throw invalid("INVALID_TYPE");List<Object>a=(List<Object>)o;
        if(a.size()>limit)throw invalid("COUNT_LIMIT");return a;
    }
    private static String str(Object o,int max)throws Invalid{
        if(!(o instanceof String))throw invalid("INVALID_TYPE");String s=(String)o;
        if(s.length()>max)throw invalid("STRING_LIMIT");
        for(int i=0;i<s.length();i++){char c=s.charAt(i);if(Character.isHighSurrogate(c)){if(++i==s.length()||!Character.isLowSurrogate(s.charAt(i)))throw invalid("INVALID_UNICODE_LONE_SURROGATE");}else if(Character.isLowSurrogate(c))throw invalid("INVALID_UNICODE_LONE_SURROGATE");}
        return s;
    }
    private static boolean bool(Object o)throws Invalid{if(!(o instanceof Boolean))throw invalid("INVALID_TYPE");return (Boolean)o;}
    private static void keys(Map<String,Object> m,String... k)throws Invalid{
        if(!m.keySet().equals(new HashSet<>(Arrays.asList(k))))throw invalid("INVALID_FIELDS");
    }
    public static String identifier(Object o)throws Invalid{
        if(!(o instanceof String))throw invalid("INVALID_TYPE");String s=(String)o;
        if(s.length()>IDENTIFIER_LIMIT)throw invalid("IDENTIFIER_TOO_LONG");
        str(s,IDENTIFIER_LIMIT);try{UUID.fromString(s);}catch(IllegalArgumentException e){throw invalid("INVALID_IDENTIFIER");}return s;
    }
    private static final Set<String> KINDS=new HashSet<>(Arrays.asList("NOTE","TASK","SHOPPING","PARCEL","REMINDER","EVENT","EVENT_DAILY","EVENT_WEEKLY","EVENT_MONTHLY"));
    private static final Set<String> CARRIERS=new HashSet<>(Arrays.asList("AUSTRALIA_POST","DHL","FEDEX","UPS","OTHER"));
    private static final Set<String> ROUTES=new HashSet<>(Arrays.asList("SMS","WHATSAPP","IMESSAGE"));
    private static void instant(String s)throws Invalid{
        if(!s.matches("[+-]?[0-9]{4,10}-[0-9]{2}-[0-9]{2}T(?:[01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9](?:\\.[0-9]{1,9})?Z"))throw invalid("INVALID_TIMESTAMP");
        try{Instant.parse(s);}catch(DateTimeException e){throw invalid("INVALID_TIMESTAMP");}
    }
    private static void refs(Object raw,int cap,Set<String> allowed)throws Invalid{
        Set<String> seen=new HashSet<>();for(Object o:arr(raw,cap)){String id=identifier(o);if(!seen.add(id))throw invalid("DUPLICATE_REFERENCE");if(!allowed.contains(id))throw invalid("DANGLING_REFERENCE");}
    }
    private static Decoded validate(int schema,Map<String,Object> root)throws IOException{
        if(schema==1)keys(root,"schema","entries");
        else{keys(root,"createdAt","entries","people","closePeople","alertPreferences");instant(str(root.get("createdAt"),64));}
        List<Object> entries=arr(root.get("entries"),2000);Properties organiser=new Properties();
        organiser.setProperty("schema","1");organiser.setProperty("count",Integer.toString(entries.size()));
        Set<String> ids=new HashSet<>(),events=new HashSet<>();int index=0;
        for(Object item:entries){
            Map<String,Object> e=obj(item);keys(e,"id","kind","title","body","when","carrier","done");
            String id=identifier(e.get("id"));if(!ids.add(id))throw invalid("DUPLICATE_ID");
            String kind=str(e.get("kind"),32), title=str(e.get("title"),250), body=str(e.get("body"),50000),
                   when=str(e.get("when"),64),carrier=str(e.get("carrier"),32);bool(e.get("done"));
            if(!KINDS.contains(kind)||title.trim().isEmpty())throw invalid("INVALID_ENTRY");
            boolean event=kind.startsWith("EVENT");if(event)events.add(id);
            if(event||kind.equals("REMINDER")){try{LocalDateTime.parse(when);}catch(DateTimeException ex){throw invalid("INVALID_LOCAL_TIME");}}
            else if(!when.isEmpty())throw invalid("INVALID_LOCAL_TIME");
            if(kind.equals("PARCEL")){if(!CARRIERS.contains(carrier)||body.trim().isEmpty()||body.length()>200||body.chars().anyMatch(Character::isISOControl))throw invalid("INVALID_PARCEL");}
            else if(!carrier.isEmpty())throw invalid("INVALID_CARRIER");
            for(Map.Entry<String,Object> f:e.entrySet())organiser.setProperty(index+"."+f.getKey(),f.getValue().toString());index++;
        }
        long ob=project(organiser,"RELAY organiser")+"# ordinary-store-integrity-v1\n".length()+"# ordinary-sha256=".length()+65;
        long pb=0;boolean canonicalPeople=true;
        if(schema==2){
            List<Object> people=arr(root.get("people"),250);Properties p=new Properties();p.setProperty("schema","1");p.setProperty("count",Integer.toString(people.size()));
            Set<String> personIds=new HashSet<>(),phones=new HashSet<>();int i=0;
            for(Object item:people){
                Map<String,Object> person=obj(item);keys(person,"id","name","phone","preferred");
                String id=identifier(person.get("id")),name=str(person.get("name"),120),phone=str(person.get("phone"),16),route=str(person.get("preferred"),8);
                if(!personIds.add(id)||!phones.add(phone))throw invalid("DUPLICATE_IDENTITY");
                if(name.trim().isEmpty()||name.chars().anyMatch(Character::isISOControl)||!phone.matches("\\+?[0-9]{3,15}")||!ROUTES.contains(route))throw invalid("INVALID_PERSON");
                canonicalPeople &= UUID.fromString(id).toString().equals(id);
                p.setProperty("id."+i++,id);String prefix="person."+id+".";
                p.setProperty(prefix+"name",name);p.setProperty(prefix+"phone",phone);p.setProperty(prefix+"preferred",route);
            }
            refs(root.get("closePeople"),250,personIds);Map<String,Object> prefs=obj(root.get("alertPreferences"));keys(prefs,"enabled","precise","localEventIds");
            bool(prefs.get("enabled"));bool(prefs.get("precise"));refs(prefs.get("localEventIds"),2000,events);
            pb=project(p,"RELAY correspondence");
        }
        return new Decoded(schema,root,ob<=2097152&&pb<=4194304&&canonicalPeople,ob,pb);
    }
    // Use the real Properties serializer; replace its variable timestamp comment with
    // a fixed conservative 64-byte budget. No store or temporary-file writes.
    private static long project(Properties p,String comment)throws IOException{
        class Counter extends OutputStream{
            long size,line,stamp,lines;
            public void write(int b){size++;line++;if(b=='\n'){lines++;if(lines==2)stamp=line;line=0;}}
        }
        Counter c=new Counter();p.store(c,comment);return c.size-c.stamp+64;
    }
    @SuppressWarnings("unchecked") private static Object freeze(Object o){
        if(o instanceof Map)return freezeMap((Map<String,Object>)o);
        if(o instanceof List){List<Object> a=new ArrayList<>();for(Object v:(List<?>)o)a.add(freeze(v));return Collections.unmodifiableList(a);}
        return o;
    }
    private static Map<String,Object> freezeMap(Map<String,Object> m){
        Map<String,Object> x=new LinkedHashMap<>();for(Map.Entry<String,Object>e:m.entrySet())x.put(e.getKey(),freeze(e.getValue()));return Collections.unmodifiableMap(x);
    }
    // Encode only a fully validated schema-2 snapshot; no partial destination writes.
    public static byte[] encode(Map<String,Object> payload)throws IOException{
        Decoded d=validate(2,payload);
        if(!d.restorable)throw invalid("DECODABLE_NOT_RESTORABLE");
        Bytes inner=new Bytes(DECODED_LIMIT,"DECODED_TOO_LARGE");json(inner,d.data);
        Bytes outer=new Bytes(ENCODED_LIMIT,"ENCODED_TOO_LARGE");
        ascii(outer,"{\"format\":\"ordinary-backup\",\"schema\":2,\"encoding\":\"plain-json-utf8\",\"payload\":\"");
        Reader r=utf8(inner.input());int c;
        while((c=r.read())!=-1){if(Character.isHighSurrogate((char)c)){int low=r.read();escaped(outer,Character.toCodePoint((char)c,(char)low));}else escaped(outer,c);}
        ascii(outer,"\",\"sha256\":\""+inner.digest()+"\"}");return outer.array();
    }
    private static void ascii(Bytes b,String s)throws IOException{for(int i=0;i<s.length();i++)b.write(s.charAt(i));}
    private static void escaped(Bytes b,int c)throws IOException{
        if(c=='"'||c=='\\'){b.write('\\');b.write(c);}
        else if(c<32){ascii(b,"\\u00");b.write(Character.forDigit(c>>4,16));b.write(Character.forDigit(c&15,16));}
        else b.cp(c);
    }
    private static void quote(Bytes b,String s)throws IOException{b.write('"');for(int i=0;i<s.length();){int cp=s.codePointAt(i);escaped(b,cp);i+=Character.charCount(cp);}b.write('"');}
    private static void json(Bytes b,Object o)throws IOException{
        if(o instanceof Map){b.write('{');boolean first=true;for(Map.Entry<?,?> e:((Map<?,?>)o).entrySet()){if(!first)b.write(',');first=false;quote(b,(String)e.getKey());b.write(':');json(b,e.getValue());}b.write('}');}
        else if(o instanceof List){b.write('[');boolean first=true;for(Object v:(List<?>)o){if(!first)b.write(',');first=false;json(b,v);}b.write(']');}
        else if(o instanceof String)quote(b,(String)o);
        else if(o instanceof Boolean||o instanceof Integer)ascii(b,o.toString());
        else throw invalid("INVALID_TYPE");
    }
}
