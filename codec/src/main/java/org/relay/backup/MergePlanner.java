package org.relay.backup;

import java.io.*;
import java.time.LocalDateTime;
import java.util.*;

/** Pure candidate planner. No live store, scheduling, clock or apply operations. */
public final class MergePlanner {
    private MergePlanner(){}
    public static final long ORGANISER_CAP=2097152, PEOPLE_CAP=4194304;
    public enum Space { ORGANISER, PEOPLE }
    public enum Kind { ADD, UNCHANGED, CONFLICT, REJECTED }
    public record Key(Space space,String id) implements Comparable<Key> {
        public int compareTo(Key o){int n=space.compareTo(o.space);return n!=0?n:id.compareTo(o.id);}
    }
    public record Entry(String id,String kind,String title,String body,String when,String carrier,boolean done) {}
    public record Person(String id,String name,String phone,String preferred) {}
    public record Snapshot(String token,boolean verified,List<Entry> entries,List<Person> people,
                           Set<String> closePeople,Set<String> eventAlerts,boolean enabled,boolean precise,
                           Set<String> watermarks,Map<String,String> correspondence,long organiserBytes,long peopleBytes,
                           int timestampLineBytes) {
        public Snapshot {
            Objects.requireNonNull(token);
            entries=List.copyOf(entries);people=List.copyOf(people);
            closePeople=Set.copyOf(closePeople);eventAlerts=Set.copyOf(eventAlerts);
            watermarks=Set.copyOf(watermarks);correspondence=Map.copyOf(correspondence);
        }
    }
    public record Item(Key key,Kind kind,Object incoming,Object local,List<Key> collidingKeys,String reason) {
        public Item {collidingKeys=List.copyOf(collidingKeys);}
    }
    // Only explicit keep-local/skip incoming, tied to the reviewed conflict and snapshot.
    public record Skip(String token,Item conflict) {}
    public record Reference(String type,String id,String disposition,String reason) {}
    public record Preferences(boolean incomingEnabled,boolean incomingPrecise,boolean localEnabled,boolean localPrecise) {}
    public record Size(long organiser,long people) {}
    public interface SizeEstimator {
        Size estimate(List<Entry> entries,List<Person> people,Snapshot destination) throws IOException;
    }
    public record Capacity(long beforeOrganiser,long beforePeople,int entries,int people,Size projected,List<String> reasons) {
        public Capacity {reasons=List.copyOf(reasons);}
    }
    public record Counts(long added,long unchanged,long conflicting,long rejected,long excludedReferences) {}
    public record Timed(String id,String kind,String when,boolean done,Kind disposition) {}
    public record Plan(String token,List<Item> items,List<Reference> references,Optional<Preferences> preferences,
                       List<Entry> projectedEntries,List<Person> projectedPeople,Capacity capacity,
                       List<String> blockers,List<String> notes,List<Timed> selectedTimed,Counts counts) {
        public Plan {
            items=List.copyOf(items);references=List.copyOf(references);
            projectedEntries=List.copyOf(projectedEntries);projectedPeople=List.copyOf(projectedPeople);
            blockers=List.copyOf(blockers);notes=List.copyOf(notes);selectedTimed=List.copyOf(selectedTimed);
        }
        public boolean restorable(){return blockers.isEmpty()&&capacity.reasons().isEmpty();}
    }
    private static final Set<String> KINDS=Set.of("NOTE","TASK","SHOPPING","PARCEL","REMINDER","EVENT","EVENT_DAILY","EVENT_WEEKLY","EVENT_MONTHLY");
    private static final Set<String> CARRIERS=Set.of("AUSTRALIA_POST","DHL","FEDEX","UPS","OTHER");
    private static boolean event(String k){return k.startsWith("EVENT");}
    private static boolean timed(String k){return event(k)||k.equals("REMINDER");}
    private static boolean id(String id,boolean canonical){
        try {BackupCodec.identifier(id);return !canonical||UUID.fromString(id).toString().equals(id);}
        catch(BackupCodec.Invalid|RuntimeException e){return false;}
    }
    private static boolean entryValid(Entry e){
        try {
            if(!id(e.id,false)||!KINDS.contains(e.kind)||e.title.trim().isEmpty()||e.title.length()>250||e.body.length()>50000)return false;
            if(timed(e.kind))LocalDateTime.parse(e.when);else if(!e.when.isEmpty())return false;
            return e.kind.equals("PARCEL")?CARRIERS.contains(e.carrier)&&!e.body.trim().isEmpty()&&e.body.length()<=200&&e.body.chars().noneMatch(Character::isISOControl):e.carrier.isEmpty();
        }catch(RuntimeException x){return false;}
    }
    private static boolean personValid(Person p){
        try{return id(p.id,true)&&!p.name.trim().isEmpty()&&p.name.length()<=120&&p.name.chars().noneMatch(Character::isISOControl)
              &&p.phone.matches("\\+?[0-9]{3,15}")&&Set.of("SMS","WHATSAPP","IMESSAGE").contains(p.preferred);}
        catch(RuntimeException x){return false;}
    }
    @SuppressWarnings("unchecked") private static Map<String,Object> obj(Object o){return (Map<String,Object>)o;}
    @SuppressWarnings("unchecked") private static List<Object> list(Object o){return (List<Object>)o;}
    private static String str(Map<String,Object> o,String k){return (String)o.get(k);}
    private static Entry entry(Object o){var m=obj(o);return new Entry(str(m,"id"),str(m,"kind"),str(m,"title"),str(m,"body"),str(m,"when"),str(m,"carrier"),(Boolean)m.get("done"));}
    private static Person person(Object o){var m=obj(o);return new Person(str(m,"id"),str(m,"name"),str(m,"phone"),str(m,"preferred"));}
    private static void checkRefIds(Set<String> refs,String what,List<String> blockers){
        for(String s:new TreeSet<>(refs))if(!id(s,false))blockers.add("INVALID_DESTINATION_"+what+":"+s);
    }
    private static void noteAlias(String id,Set<String> ids,Set<String> notes,Space space){
        if(!id(id,false))return;
        UUID u=UUID.fromString(id);
        for(String other:ids)if(!id.equals(other)&&id(other,false)&&u.equals(UUID.fromString(other)))
            notes.add("NEAR_ID:"+space+":"+(id.compareTo(other)<0?id+":"+other:other+":"+id));
    }
    private static void resolve(Item conflict,Snapshot d,Map<Key,Skip> skips,Set<Key> used,List<Item> items,List<String> blockers){
        Skip s=skips.get(conflict.key);
        if(s!=null&&s.token.equals(d.token)&&s.conflict.equals(conflict)){
            used.add(conflict.key);items.add(new Item(conflict.key,Kind.REJECTED,conflict.incoming,conflict.local,conflict.collidingKeys,"KEEP_LOCAL"));
        }else{
            items.add(conflict);blockers.add("UNRESOLVED_CONFLICT:"+conflict.key);
        }
    }
    public static Plan plan(BackupCodec.Decoded backup,Snapshot d,Map<Key,Skip> resolutions,SizeEstimator estimator){
        Objects.requireNonNull(backup);Objects.requireNonNull(d);Objects.requireNonNull(estimator);
        Map<Key,Skip> skips=Map.copyOf(resolutions);
        Set<Key> used=new HashSet<>();Set<String> notes=new TreeSet<>();
        List<String> blockers=new ArrayList<>(),capacityReasons=new ArrayList<>();
        List<Item> items=new ArrayList<>();List<Reference> refs=new ArrayList<>();
        List<Entry> entries=new ArrayList<>(d.entries);List<Person> people=new ArrayList<>(d.people);
        Map<String,Entry> byEntry=new LinkedHashMap<>();Map<String,Person> byPerson=new LinkedHashMap<>(),byPhone=new HashMap<>();
        if(!d.verified)blockers.add("DESTINATION_NOT_VERIFIED");
        for(Entry e:d.entries)if(!entryValid(e)||byEntry.putIfAbsent(e.id,e)!=null)blockers.add("INVALID_DESTINATION_ENTRY:"+e.id);
        for(Person p:d.people)if(!personValid(p)||byPerson.putIfAbsent(p.id,p)!=null||byPhone.putIfAbsent(p.phone,p)!=null)blockers.add("INVALID_DESTINATION_PERSON:"+p.id);
        checkRefIds(d.closePeople,"CLOSE_REFERENCE",blockers);checkRefIds(d.eventAlerts,"EVENT_REFERENCE",blockers);checkRefIds(d.watermarks,"WATERMARK",blockers);
        for(String w:new TreeSet<>(d.watermarks))if(!byEntry.containsKey(w))notes.add("LEFTOVER_WATERMARK:"+w);
        // The codec already validated incoming IDs and field shape. Destination invariants are separate.
        for(Object raw:list(backup.data.get("entries"))){
            Entry e=entry(raw);Key k=new Key(Space.ORGANISER,e.id);Entry old=byEntry.get(e.id);
            noteAlias(e.id,byEntry.keySet(),notes,Space.ORGANISER);
            if(d.watermarks.contains(e.id))notes.add("EXISTING_WATERMARK:"+e.id);
            if(!entryValid(e)){items.add(new Item(k,Kind.REJECTED,e,old,List.of(),"DESTINATION_ENTRY_RULE"));blockers.add("INVALID_INCOMING_ENTRY:"+k);}
            else if(old==null){entries.add(e);byEntry.put(e.id,e);items.add(new Item(k,Kind.ADD,e,null,List.of(),""));}
            else if(old.equals(e))items.add(new Item(k,Kind.UNCHANGED,e,old,List.of(),""));
            else resolve(new Item(k,Kind.CONFLICT,e,old,List.of(k),"DIFFERENT_CONTENT"),d,skips,used,items,blockers);
        }
        Optional<Preferences> prefs=Optional.empty();
        if(backup.schema==2){
            for(Object raw:list(backup.data.get("people"))){
                Person p=person(raw);Key k=new Key(Space.PEOPLE,p.id);Person old=byPerson.get(p.id),phone=byPhone.get(p.phone);
                noteAlias(p.id,byPerson.keySet(),notes,Space.PEOPLE);
                boolean duplicate=phone!=null&&!phone.id.equals(p.id);
                if(duplicate)notes.add("DUPLICATE_PHONE_IDENTITY:"+p.id+":"+phone.id);
                if(!personValid(p)){items.add(new Item(k,Kind.REJECTED,p,old,List.of(),"DESTINATION_PERSON_RULE"));blockers.add("INVALID_INCOMING_PERSON:"+k);continue;}
                List<Key> collisions=new ArrayList<>();
                if(old!=null&&!old.equals(p))collisions.add(k);
                if(duplicate)collisions.add(new Key(Space.PEOPLE,phone.id));
                if(!collisions.isEmpty())resolve(new Item(k,Kind.CONFLICT,p,old,collisions,duplicate?"UNIQUE_PHONE_CONSTRAINT":"DIFFERENT_CONTENT"),d,skips,used,items,blockers);
                else if(old!=null)items.add(new Item(k,Kind.UNCHANGED,p,old,List.of(),""));
                else{people.add(p);byPerson.put(p.id,p);byPhone.put(p.phone,p);items.add(new Item(k,Kind.ADD,p,null,List.of(),""));}
            }
            for(Object raw:list(backup.data.get("closePeople"))){
                String id=(String)raw;boolean ok=byPerson.containsKey(id);
                refs.add(new Reference("CLOSE_PERSON",id,!ok?"EXCLUDED":d.closePeople.contains(id)?"ALREADY_LOCAL":"PROPOSAL",ok?"":"UNRESOLVED"));
            }
            Map<String,Object> p=obj(backup.data.get("alertPreferences"));
            for(Object raw:list(p.get("localEventIds"))){
                String id=(String)raw;Entry e=byEntry.get(id);boolean ok=e!=null&&event(e.kind);
                refs.add(new Reference("EVENT_ALERT",id,!ok?"EXCLUDED":d.eventAlerts.contains(id)?"ALREADY_LOCAL":"PROPOSAL",ok?"":e==null?"UNRESOLVED":"WRONG_KIND"));
            }
            prefs=Optional.of(new Preferences((Boolean)p.get("enabled"),(Boolean)p.get("precise"),d.enabled,d.precise));
        }
        for(Key k:new TreeSet<>(skips.keySet()))if(!used.contains(k))blockers.add("STALE_OR_UNKNOWN_RESOLUTION:"+k);
        if(entries.size()>2000)capacityReasons.add("ORGANISER_COUNT");
        if(people.size()>250)capacityReasons.add("PEOPLE_COUNT");
        if(d.organiserBytes<0||d.peopleBytes<0||d.organiserBytes>ORGANISER_CAP||d.peopleBytes>PEOPLE_CAP)capacityReasons.add("DESTINATION_SIZE_INVALID");
        Size size=new Size(-1,-1);
        if(capacityReasons.isEmpty()&&d.verified){
            try{size=Objects.requireNonNull(estimator.estimate(List.copyOf(entries),List.copyOf(people),d));
                if(size.organiser<0||size.people<0)capacityReasons.add("SIZE_UNKNOWN");
                if(size.organiser>ORGANISER_CAP)capacityReasons.add("ORGANISER_BYTES");
                if(size.people>PEOPLE_CAP)capacityReasons.add("PEOPLE_BYTES");
            }catch(IOException|RuntimeException ex){capacityReasons.add("SIZE_ESTIMATOR_FAILED");}
        }else if(!d.verified)capacityReasons.add("SIZE_UNKNOWN");
        items.sort(Comparator.comparing(Item::key));refs.sort(Comparator.comparing(Reference::type).thenComparing(Reference::id));
        Counts counts=new Counts(count(items,Kind.ADD),count(items,Kind.UNCHANGED),count(items,Kind.CONFLICT),count(items,Kind.REJECTED),
                refs.stream().filter(r->r.disposition.equals("EXCLUDED")).count());
        List<Timed> selected=new ArrayList<>();
        if(blockers.isEmpty()&&capacityReasons.isEmpty())for(Item item:items)
            if((item.kind==Kind.ADD||item.kind==Kind.UNCHANGED)&&item.incoming instanceof Entry e&&timed(e.kind))
                selected.add(new Timed(e.id,e.kind,e.when,e.done,item.kind));
        return new Plan(d.token,items,refs,prefs,entries,people,new Capacity(d.organiserBytes,d.peopleBytes,entries.size(),people.size(),size,capacityReasons),blockers,new ArrayList<>(notes),selected,counts);
    }
    private static long count(List<Item> items,Kind kind){return items.stream().filter(i->i.kind==kind).count();}

    /** Exact property keys and Properties.store escaping; timestamp line size is a
     * snapshot-provided serializer profile, not a wall-clock dependency. Apply must
     * remeasure actual framed output. Full correspondence properties preserve drafts/history. */
    public static final class PropertiesEstimator implements SizeEstimator {
        @Override public Size estimate(List<Entry> entries,List<Person> people,Snapshot d)throws IOException{
            if(d.timestampLineBytes<=0||d.timestampLineBytes>256)throw new IOException("Unknown timestamp profile");
            Properties o=new Properties();o.setProperty("schema","1");o.setProperty("count",Integer.toString(entries.size()));
            for(int i=0;i<entries.size();i++){Entry e=entries.get(i);String k=i+".";
                o.setProperty(k+"id",e.id);o.setProperty(k+"kind",e.kind);o.setProperty(k+"title",e.title);
                o.setProperty(k+"body",e.body);o.setProperty(k+"when",e.when);o.setProperty(k+"carrier",e.carrier);o.setProperty(k+"done",Boolean.toString(e.done));}
            Properties p=new Properties();p.putAll(d.correspondence);
            // Require full coherent snapshot; do not guess missing local draft/history overhead.
            if(!"1".equals(p.getProperty("schema"))||!Integer.toString(d.people.size()).equals(p.getProperty("count")))throw new IOException("Missing correspondence snapshot");
            for(int i=0;i<d.people.size();i++){Person x=d.people.get(i);String k="person."+x.id+".";
                if(!x.id.equals(p.getProperty("id."+i))||!x.name.equals(p.getProperty(k+"name"))||!x.phone.equals(p.getProperty(k+"phone"))||!x.preferred.equals(p.getProperty(k+"preferred")))throw new IOException("Incoherent correspondence snapshot");}
            p.setProperty("count",Integer.toString(people.size()));
            for(int i=d.people.size();i<people.size();i++){Person x=people.get(i);String k="person."+x.id+".";
                p.setProperty("id."+i,x.id);p.setProperty(k+"name",x.name);p.setProperty(k+"phone",x.phone);p.setProperty(k+"preferred",x.preferred);}
            long framing="# ordinary-store-integrity-v1\n".length()+"# ordinary-sha256=".length()+65;
            return new Size(serialized(o,"RELAY organiser",d.timestampLineBytes)+framing,serialized(p,"RELAY correspondence",d.timestampLineBytes));
        }
        private static long serialized(Properties p,String label,int stamp)throws IOException{
            class Counter extends OutputStream {
                long bytes,line,second;int lines;
                @Override public void write(int b){bytes++;line++;if(b=='\n'){if(++lines==2)second=line;line=0;}}
            }
            Counter c=new Counter();p.store(c,label);
            return Math.addExact(Math.subtractExact(c.bytes,c.second),stamp);
        }
    }
}
