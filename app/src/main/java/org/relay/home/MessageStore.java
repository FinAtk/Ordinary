package org.relay.home;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Local correspondence directory. A handoff is NOT a sent or delivered message. */
final class MessageStore {
    enum Route { SMS, WHATSAPP, IMESSAGE }
    enum Capability { EXTERNAL_COMPOSER, DRAFT_ONLY }
    static Capability capability(Route r) { return r == Route.IMESSAGE ? Capability.DRAFT_ONLY : Capability.EXTERNAL_COMPOSER; }
    static final int MAX_BODY=12000, MAX_CONTACTS=250, MAX_HANDOFFS=30;
    static final long MAX_BYTES=4*1024*1024;
    // Schema 1 writes at most 2 + 250 * (1 + 3 + 6 + 1 + 30) = 10,252 fields.
    // Allow additional legacy fields without permitting unbounded table amplification.
    static final int MAX_FIELDS=16_384;
    private static final class LoadProperties extends Properties {
        private boolean loading;
        @Override public synchronized void load(InputStream in)throws IOException{
            loading=true;
            try{super.load(in);}finally{loading=false;}
        }
        @Override public synchronized Object put(Object key,Object value){
            if(loading&&size()>=MAX_FIELDS&&!containsKey(key))throw new IllegalArgumentException("Too many correspondence fields");
            return super.put(key,value);
        }
    }
    private static String[] handoffFields(String value){
        int first=value.indexOf(',');
        if(first<0)throw new IllegalArgumentException("Invalid history");
        int second=value.indexOf(',',first+1);
        if(second<0||value.indexOf(',',second+1)>=0)throw new IllegalArgumentException("Invalid history");
        return new String[]{value.substring(0,first),value.substring(first+1,second),value.substring(second+1)};
    }
    static final class Person {
        final String id,name,phone; final Route preferred;
        Person(String id,String name,String phone,Route preferred){this.id=id;this.name=name;this.phone=phone;this.preferred=preferred;}
    }
    static final class Draft {
        final String body,attachment; // Attachment ID in verified local library; not a path or URI.
        Draft(String body,String attachment){this.body=body;this.attachment=attachment;}
        boolean empty(){return body.trim().isEmpty()&&attachment.isEmpty();}
    }
    static final class Handoff {
        final Route route; final long at; final boolean attachment;
        Handoff(Route route,long at,boolean attachment){this.route=route;this.at=at;this.attachment=attachment;}
    }
    private final File file;
    MessageStore(File file){this.file=file;}
    private static String uuid(String s){if(s==null||!UUID.fromString(s).toString().equals(s))throw new IllegalArgumentException("Invalid ID");return s;}
    static String phone(String s){String t=s.trim();if(!t.matches("\\+?[0-9 ()-]{3,40}"))throw new IllegalArgumentException("Enter a phone number, including country code when needed.");t=t.replaceAll("[ ()-]","");if(!t.matches("\\+?[0-9]{3,15}"))throw new IllegalArgumentException("Enter a valid phone number format.");return t;}
    private static void validate(Person p){uuid(p.id);if(p.name.trim().isEmpty()||p.name.length()>120||p.name.chars().anyMatch(Character::isISOControl)||!phone(p.phone).equals(p.phone)||p.preferred==null)throw new IllegalArgumentException("Enter a name and a valid phone number.");}
    private static void validate(Draft d){if(d.body.length()>MAX_BODY)throw new IllegalArgumentException("Draft exceeds 12,000 characters.");if(!d.attachment.isEmpty())uuid(d.attachment);}
    private static String base(String id){return "person."+uuid(id)+".";}
    private static String dk(String id,Route r){return base(id)+"draft."+r.name()+".";}
    private static String required(Properties p,String k){String s=p.getProperty(k);if(s==null)throw new IllegalArgumentException("Missing field");return s;}
    private static List<Person> people(Properties p){int n=Integer.parseInt(required(p,"count"));if(n<0||n>MAX_CONTACTS)throw new IllegalArgumentException("Invalid count");List<Person> all=new ArrayList<>();Set<String> ids=new HashSet<>();Set<String> phones=new HashSet<>();for(int i=0;i<n;i++){String id=required(p,"id."+i),b=base(id);Person x=new Person(id,required(p,b+"name"),required(p,b+"phone"),Route.valueOf(required(p,b+"preferred")));validate(x);if(!ids.add(id)||!phones.add(x.phone))throw new IllegalArgumentException("Duplicate identity");all.add(x);}return all;}
    private static Draft draft(Properties p,String id,Route r){String k=dk(id,r);Draft d=new Draft(p.getProperty(k+"body",""),p.getProperty(k+"attachment",""));validate(d);return d;}
    private static List<Handoff> handoffs(Properties p,String id){String k=base(id)+"handoff.";int n=Integer.parseInt(p.getProperty(k+"count","0"));if(n<0||n>MAX_HANDOFFS)throw new IllegalArgumentException("Invalid history");List<Handoff> h=new ArrayList<>();for(int i=0;i<n;i++){String[] a=handoffFields(required(p,k+i));if(!a[2].equals("true")&&!a[2].equals("false"))throw new IllegalArgumentException("Invalid history");Route r=Route.valueOf(a[0]);long at=Long.parseLong(a[1]);if(at<0||capability(r)==Capability.DRAFT_ONLY)throw new IllegalArgumentException("Invalid handoff");h.add(new Handoff(r,at,Boolean.parseBoolean(a[2])));}return h;}
    private static Person find(Properties p,String id){for(Person a:people(p))if(a.id.equals(id))return a;throw new IllegalArgumentException("Person unavailable.");}
    private Properties read()throws IOException{Properties p=new LoadProperties();if(!file.exists()){p.setProperty("schema","1");p.setProperty("count","0");return p;}if(file.length()>MAX_BYTES)throw new IOException("Local correspondence limit exceeded; data retained.");try(InputStream in=new BoundedInput(new FileInputStream(file),MAX_BYTES)){p.load(in);if(!"1".equals(required(p,"schema")))throw new IllegalArgumentException("Unknown format");for(Person a:people(p)){for(Route r:Route.values())draft(p,a.id,r);handoffs(p,a.id);}return p;}catch(RuntimeException e){throw new IOException("Correspondence data could not be read; existing file retained.",e);}}
    private void write(Properties p)throws IOException{if(p.size()>MAX_FIELDS)throw new IOException("Local correspondence field limit reached; previous data retained.");File parent=file.getAbsoluteFile().getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Storage unavailable.");File tmp=File.createTempFile("messages-",".tmp",parent);try{try(FileOutputStream out=new FileOutputStream(tmp)){p.store(out,"RELAY correspondence");out.getFD().sync();}if(tmp.length()>MAX_BYTES)throw new IOException("Local correspondence limit reached; previous data retained.");Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(tmp.toPath());}}
    /** Transient directory summary: retains no draft text, attachment IDs or history. */
    static final class DirectorySnapshot {
        private final List<Person> people;
        private final Map<String,Integer> draftMasks;
        private DirectorySnapshot(List<Person> people,Map<String,Integer> masks){
            this.people=Collections.unmodifiableList(new ArrayList<>(people));
            this.draftMasks=Collections.unmodifiableMap(new HashMap<>(masks));
        }
        List<Person> people(){return people;}
        boolean hasDraft(String id,Route route){
            Integer mask=draftMasks.get(id);
            if(mask==null)throw new IllegalArgumentException("Person unavailable.");
            return (mask&(1<<route.ordinal()))!=0;
        }
    }
    synchronized DirectorySnapshot directorySnapshot()throws IOException{
        Properties p=read();
        List<Person> all=people(p);
        Map<String,Integer> masks=new HashMap<>();
        for(Person person:all){
            int mask=0;
            for(Route route:Route.values())if(!draft(p,person.id,route).empty())mask|=1<<route.ordinal();
            masks.put(person.id,mask);
        }
        all.sort(Comparator.comparing((Person person)->person.name,String.CASE_INSENSITIVE_ORDER).thenComparing(person->person.id));
        return new DirectorySnapshot(all,masks);
    }
    synchronized List<Person> list()throws IOException{List<Person> all=people(read());all.sort(Comparator.comparing((Person p)->p.name,String.CASE_INSENSITIVE_ORDER).thenComparing(p->p.id));return all;}
    synchronized Person get(String id)throws IOException{return find(read(),id);}
    synchronized Person add(String name,String number,Route preferred)throws IOException{Properties p=read();List<Person> all=people(p);Person a=new Person(UUID.randomUUID().toString(),name.trim(),phone(number),preferred);validate(a);for(Person b:all)if(b.phone.equals(a.phone))throw new IllegalArgumentException("This number is already saved.");if(all.size()>=MAX_CONTACTS)throw new IOException("Directory limit reached.");String k=base(a.id);p.setProperty("id."+all.size(),a.id);p.setProperty("count",String.valueOf(all.size()+1));p.setProperty(k+"name",a.name);p.setProperty(k+"phone",a.phone);p.setProperty(k+"preferred",a.preferred.name());write(p);return a;}
    synchronized void prefer(String id,Route r)throws IOException{Properties p=read();find(p,id);p.setProperty(base(id)+"preferred",r.name());write(p);}
    synchronized Draft getDraft(String id,Route r)throws IOException{Properties p=read();find(p,id);return draft(p,id,r);}
    synchronized void saveDraft(String id,Route r,Draft d)throws IOException{validate(d);Properties p=read();find(p,id);String k=dk(id,r);p.setProperty(k+"body",d.body);p.setProperty(k+"attachment",d.attachment);write(p);}
    synchronized void recordHandoff(String id,Route r,long at,boolean attachment)throws IOException{Properties p=read();find(p,id);if(capability(r)==Capability.DRAFT_ONLY||at<0||draft(p,id,r).empty())throw new IllegalArgumentException("No available handoff.");List<Handoff> h=handoffs(p,id);h.add(0,new Handoff(r,at,attachment));if(h.size()>MAX_HANDOFFS)h.remove(h.size()-1);String k=base(id)+"handoff.";p.setProperty(k+"count",String.valueOf(h.size()));for(int i=0;i<h.size();i++){Handoff x=h.get(i);p.setProperty(k+i,x.route.name()+","+x.at+","+x.attachment);}write(p);}
    synchronized List<Handoff> history(String id)throws IOException{Properties p=read();find(p,id);return handoffs(p,id);}
    synchronized void remove(String id)throws IOException{Properties p=read();find(p,id);List<Person> all=people(p);all.removeIf(a->a.id.equals(id));p.stringPropertyNames().stream().filter(k->k.startsWith(base(id))||k.startsWith("id.")).forEach(p::remove);p.setProperty("count",String.valueOf(all.size()));for(int i=0;i<all.size();i++)p.setProperty("id."+i,all.get(i).id);write(p);}
}
