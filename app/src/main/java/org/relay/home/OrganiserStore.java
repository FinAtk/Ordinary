package org.relay.home;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Small local organiser. Atomic replacement; no network or Android dependency. */
final class OrganiserStore {
    enum Kind { NOTE, TASK, EVENT, PARCEL, SHOPPING, REMINDER, EVENT_DAILY, EVENT_WEEKLY, EVENT_MONTHLY }
    enum Carrier { AUSTRALIA_POST, DHL, FEDEX, UPS, OTHER }
    static final class Entry {
        final String id, title, body, when, carrier; final Kind kind; final boolean done;
        Entry(String id,Kind kind,String title,String body,String when,String carrier,boolean done){
            this.id=id;this.kind=kind;this.title=title;this.body=body;this.when=when;this.carrier=carrier;this.done=done;
        }
        Entry completed(boolean value){return new Entry(id,kind,title,body,when,carrier,value);}
    }
    private final File file;
    private static final int MAX=2000;
    private static final long MAX_BYTES=2*1024*1024;
    OrganiserStore(File file){this.file=file;}
    static Entry create(Kind kind,String title,String body,String when,String carrier){return new Entry(UUID.randomUUID().toString(),kind,title,body,when,carrier,false);}
    static void validate(Entry e){
        UUID.fromString(e.id);
        if(e.title.trim().isEmpty()||e.title.length()>250||e.body.length()>50000)throw new IllegalArgumentException("Enter a title (up to 250 characters) and a shorter description.");
        if(OrganiserPlan.timed(e.kind)){try{LocalDateTime.parse(e.when);}catch(DateTimeParseException ex){throw new IllegalArgumentException("Use a valid date and time, for example 2026-12-02T14:30.");}}
        else if(!e.when.isEmpty())throw new IllegalArgumentException("Unexpected date.");
        if(e.kind==Kind.PARCEL){Carrier.valueOf(e.carrier);if(e.body.trim().isEmpty()||e.body.length()>200||e.body.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Enter a tracking number, up to 200 characters.");}
        else if(!e.carrier.isEmpty())throw new IllegalArgumentException("Unexpected carrier.");
    }
    // Schema 1 stays readable by previous builds. New writes add comment-only
    // integrity framing, allowing pruning only from a complete committed file.
    private static final String HEADER="# ordinary-store-integrity-v1\n", FOOTER="# ordinary-sha256=";
    static final class Snapshot {
        final List<Entry> entries; final boolean verified;
        private Snapshot(List<Entry> entries,boolean verified){this.entries=Collections.unmodifiableList(entries);this.verified=verified;}
    }
    private static String digest(byte[] data){
        try{
            byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder out=new StringBuilder(64);
            for(byte b:hash)out.append(String.format(Locale.ROOT,"%02x",b&255));
            return out.toString();
        }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    private static final class StrictProperties extends Properties {
        @Override public synchronized Object put(Object key,Object value){
            if(containsKey(key))throw new IllegalArgumentException("Duplicate property");
            return super.put(key,value);
        }
    }
    synchronized List<Entry> list() throws IOException {return new ArrayList<>(snapshot().entries);}
    synchronized Snapshot snapshot() throws IOException {
        ArrayList<Entry> out=new ArrayList<>();
        // A genuinely new installation has no file. Absence is not proof that
        // previously delivered IDs were deleted, so never prune from it.
        if(Files.notExists(file.toPath()))return new Snapshot(out,false);
        if(file.length()>MAX_BYTES)throw new IOException("Organiser storage limit exceeded; saved data retained");
        byte[] raw;
        try(InputStream in=new FileInputStream(file);ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){if(bytes.size()+n>MAX_BYTES)throw new IOException("Organiser storage limit exceeded");bytes.write(buf,0,n);}
            raw=bytes.toByteArray();
        }
        String framed=new String(raw,java.nio.charset.StandardCharsets.ISO_8859_1);
        boolean verified=false;
        if(framed.startsWith(HEADER)){
            int footer=framed.lastIndexOf(FOOTER);
            if(footer<HEADER.length()||!framed.substring(footer).matches("# ordinary-sha256=[0-9a-f]{64}\\n"))
                throw new IOException("Incomplete organiser snapshot; saved data retained");
            byte[] payload=Arrays.copyOf(raw,footer);
            if(!digest(payload).equals(framed.substring(footer+FOOTER.length(),framed.length()-1)))
                throw new IOException("Organiser integrity check failed; saved data retained");
            verified=true;
        }else if(framed.contains(FOOTER))throw new IOException("Missing organiser integrity header");
        Properties p=new StrictProperties();
        try(InputStream in=new ByteArrayInputStream(raw)){p.load(in);}catch(IllegalArgumentException ex){throw new IOException("Organiser data cannot be read; existing file retained",ex);}
        try{if(!"1".equals(p.getProperty("schema")))throw new IllegalArgumentException("Unknown format");int count=Integer.parseInt(p.getProperty("count"));if(count<0||count>MAX)throw new IllegalArgumentException("Invalid count");if(p.size()!=2+7*count)throw new IllegalArgumentException("Unexpected or missing record fields");Set<String> ids=new HashSet<>();for(int i=0;i<count;i++){String k=i+".";String done=p.getProperty(k+"done");if(!"true".equals(done)&&!"false".equals(done))throw new IllegalArgumentException("Invalid status");Entry e=new Entry(p.getProperty(k+"id"),Kind.valueOf(p.getProperty(k+"kind")),p.getProperty(k+"title"),p.getProperty(k+"body"),p.getProperty(k+"when"),p.getProperty(k+"carrier"),Boolean.parseBoolean(done));validate(e);if(!ids.add(e.id))throw new IllegalArgumentException("Duplicate ID");out.add(e);}}
        catch(RuntimeException ex){throw new IOException("Organiser data cannot be read; existing file retained",ex);}return new Snapshot(out,verified);
    }
    synchronized Entry find(String id)throws IOException{for(Entry e:list())if(e.id.equals(id))return e;return null;}
    synchronized void put(Entry e)throws IOException{validate(e);List<Entry> all=list();for(int i=0;i<all.size();i++)if(all.get(i).id.equals(e.id)){all.set(i,e);write(all);return;}if(all.size()>=MAX)throw new IOException("Local organiser limit reached");all.add(e);write(all);}
    synchronized void remove(String id)throws IOException{List<Entry> all=list();if(all.removeIf(e->e.id.equals(id)))write(all);}
    /** Add missing entries, never overwrite a different local entry. All-or-nothing. */
    static final class TimedImportUnavailable extends IOException {
        TimedImportUnavailable(){super("New timed items cannot be imported yet.");}
    }
    synchronized int merge(List<Entry> incoming)throws IOException{
        if(incoming.size()>MAX)throw new IOException("Too many entries in backup");
        List<Entry> all=list();Map<String,Entry> existing=new HashMap<>();for(Entry e:all)existing.put(e.id,e);
        Set<String> ids=new HashSet<>();int added=0;
        for(Entry e:incoming){validate(e);if(!ids.add(e.id))throw new IOException("Duplicate ID in backup");Entry old=existing.get(e.id);
            if(old!=null){if(old.kind!=e.kind||!old.title.equals(e.title)||!old.body.equals(e.body)||!old.when.equals(e.when)||!old.carrier.equals(e.carrier)||old.done!=e.done)throw new IOException("Backup conflicts with an existing entry; nothing imported");}
            else {if(OrganiserPlan.timed(e.kind))throw new TimedImportUnavailable();all.add(e);added++;}
        }
        if(all.size()>MAX)throw new IOException("Local organiser limit reached");if(added>0)write(all);return added;
    }
    private void write(List<Entry> all)throws IOException{
        File parent=file.getAbsoluteFile().getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Storage unavailable");File temp=File.createTempFile("organiser-", ".tmp",parent);
        try{Properties p=new Properties();p.setProperty("schema","1");p.setProperty("count",String.valueOf(all.size()));for(int i=0;i<all.size();i++){Entry e=all.get(i);String k=i+".";p.setProperty(k+"id",e.id);p.setProperty(k+"kind",e.kind.name());p.setProperty(k+"title",e.title);p.setProperty(k+"body",e.body);p.setProperty(k+"when",e.when);p.setProperty(k+"carrier",e.carrier);p.setProperty(k+"done",String.valueOf(e.done));}ByteArrayOutputStream payload=new ByteArrayOutputStream();
            payload.write(HEADER.getBytes(java.nio.charset.StandardCharsets.US_ASCII));p.store(payload,"RELAY organiser");
            byte[] bytes=payload.toByteArray();
            try(FileOutputStream stream=new FileOutputStream(temp)){stream.write(bytes);stream.write((FOOTER+digest(bytes)+"\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));stream.getFD().sync();}if(temp.length()>MAX_BYTES)throw new IOException("Local organiser storage limit reached");Files.move(temp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(temp.toPath());}
    }
    static List<Entry> agenda(List<Entry> all,LocalDate date){ArrayList<Entry> out=new ArrayList<>();for(Entry e:all)if(OrganiserPlan.occurs(e,date))out.add(e);out.sort(Comparator.comparing(e->LocalDateTime.parse(e.when).toLocalTime()));return out;}
    static String trackingUrl(Entry e){if(e.kind!=Kind.PARCEL)throw new IllegalArgumentException();String n;try{n=java.net.URLEncoder.encode(e.body.trim(),"UTF-8");}catch(java.io.UnsupportedEncodingException impossible){throw new AssertionError(impossible);}switch(Carrier.valueOf(e.carrier)){case AUSTRALIA_POST:return "https://auspost.com.au/mypost/track/#/details/"+n;case DHL:return "https://www.dhl.com/au-en/home/tracking.html?tracking-id="+n;case FEDEX:return "https://www.fedex.com/fedextrack/?trknbr="+n;case UPS:return "https://www.ups.com/track?tracknum="+n;default:return "";}}
    private static String quote(String s){StringBuilder b=new StringBuilder("\"");for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c=='\\'||c=='\"')b.append('\\').append(c);else if(c<32||Character.isSurrogate(c))b.append(String.format(Locale.ROOT,"\\u%04x",(int)c));else b.append(c);}return b.append('"').toString();}
    synchronized String exportJson()throws IOException{StringBuilder b=new StringBuilder("{\"schema\":1,\"entries\":[");boolean first=true;for(Entry e:list()){if(!first)b.append(',');first=false;b.append("{\"id\":").append(quote(e.id)).append(",\"kind\":").append(quote(e.kind.name())).append(",\"title\":").append(quote(e.title)).append(",\"body\":").append(quote(e.body)).append(",\"when\":").append(quote(e.when)).append(",\"carrier\":").append(quote(e.carrier)).append(",\"done\":").append(e.done).append('}');}return b.append("]}\n").toString();}
}
