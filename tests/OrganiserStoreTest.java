package org.relay.home;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

public class OrganiserStoreTest {
    static int count=0;
    static void check(boolean yes,String name){if(!yes)throw new AssertionError(name);System.out.println("PASS "+(++count)+" "+name);}
    static void fails(Runnable r,String name){boolean failed=false;try{r.run();}catch(IllegalArgumentException ex){failed=true;}check(failed,name);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("relay-organiser-test");try{
        File file=dir.resolve("entries.properties").toFile();OrganiserStore s=new OrganiserStore(file);check(s.list().isEmpty(),"empty database");
        OrganiserStore.Entry note=OrganiserStore.create(OrganiserStore.Kind.NOTE,"Camera notes","Line 1\nLine 2 — café 🎞","","");s.put(note);check(s.list().size()==1,"create note");check(new OrganiserStore(file).find(note.id).body.equals(note.body),"Unicode and multiline restart persistence");
        OrganiserStore.Entry task=OrganiserStore.create(OrganiserStore.Kind.TASK,"Charge camera","","","");s.put(task);s.put(task.completed(true));check(s.find(task.id).done,"complete task");s.put(task.completed(false));check(!s.find(task.id).done,"reopen task");check(s.list().size()==2,"updates do not duplicate");
        OrganiserStore.Entry late=OrganiserStore.create(OrganiserStore.Kind.EVENT,"Later","","2026-12-02T15:00","");OrganiserStore.Entry early=OrganiserStore.create(OrganiserStore.Kind.EVENT,"Earlier","","2026-12-02T09:00","");OrganiserStore.Entry next=OrganiserStore.create(OrganiserStore.Kind.EVENT,"Tomorrow","","2026-12-03T10:00","");s.put(late);s.put(early);s.put(next);List<OrganiserStore.Entry> agenda=OrganiserStore.agenda(s.list(),LocalDate.of(2026,12,2));check(agenda.size()==2,"agenda filters local date");check(agenda.get(0).id.equals(early.id),"agenda chronological order");
        fails(()->OrganiserStore.validate(OrganiserStore.create(OrganiserStore.Kind.EVENT,"Invalid","","2026-02-30T09:00","")),"invalid date rejected");fails(()->OrganiserStore.validate(OrganiserStore.create(OrganiserStore.Kind.NOTE," ","","","")),"blank title rejected");fails(()->OrganiserStore.validate(OrganiserStore.create(OrganiserStore.Kind.NOTE,"Too long","x".repeat(50001),"","")),"size limit");
        OrganiserStore.Entry parcel=OrganiserStore.create(OrganiserStore.Kind.PARCEL,"Parcel","A& B/123","","AUSTRALIA_POST");s.put(parcel);check(OrganiserStore.trackingUrl(parcel).contains("A%26+B%2F123"),"tracking value URL encoded");s.put(parcel.completed(true));check(s.find(parcel.id).done,"manual received status");check(OrganiserStore.trackingUrl(OrganiserStore.create(OrganiserStore.Kind.PARCEL,"Other","ABC","","OTHER")).isEmpty(),"unknown carrier has no invented URL");fails(()->OrganiserStore.validate(OrganiserStore.create(OrganiserStore.Kind.PARCEL,"Blank"," ","","DHL")),"empty tracking rejected");
        String json=s.exportJson();check(json.contains("Line 1\\u000aLine 2")&&json.contains("\\ud83c\\udf9e"),"JSON escaped controls and Unicode pair");check(json.contains("\"done\":true"),"JSON contains status");s.remove(task.id);check(s.find(task.id)==null&&s.find(note.id)!=null,"selective removal");
        byte[] before=Files.readAllBytes(file.toPath());try{s.put(OrganiserStore.create(OrganiserStore.Kind.NOTE,"","","",""));throw new AssertionError();}catch(IllegalArgumentException expected){}check(Arrays.equals(before,Files.readAllBytes(file.toPath())),"rejected edit preserves bytes");
        Files.writeString(file.toPath(),"schema=99\ncount=0\n");byte[] damaged=Files.readAllBytes(file.toPath());boolean refused=false;try{s.put(note);}catch(IOException e){refused=true;}check(refused&&Arrays.equals(damaged,Files.readAllBytes(file.toPath())),"unknown schema retained; write refused");
        Files.writeString(file.toPath(),"schema=1\ncount=0\ncorrupt=\\uXYZQ\n");boolean corrupt=false;try{s.list();}catch(IOException e){corrupt=true;}check(corrupt,"malformed properties reported as read error");
        Files.write(file.toPath(),before);check(s.find(note.id)!=null,"saved snapshot readable again");
        OrganiserStore.Entry restored=OrganiserStore.create(OrganiserStore.Kind.NOTE,"Recovered","Safe copy","","");
        check(s.merge(List.of(note,restored))==1&&s.find(restored.id)!=null,"restore adds missing and skips identical");
        check(s.merge(List.of(note,restored))==0,"repeat restore is idempotent");
        byte[] beforeMerge=Files.readAllBytes(file.toPath());OrganiserStore.Entry conflict=new OrganiserStore.Entry(note.id,note.kind,"Different",note.body,note.when,note.carrier,note.done);
        boolean rejected=false;try{s.merge(List.of(task,conflict));}catch(IOException e){rejected=true;}check(rejected&&s.find(task.id)==null&&Arrays.equals(beforeMerge,Files.readAllBytes(file.toPath())),"conflicting backup rejected atomically");
        rejected=false;try{s.merge(List.of(task,task));}catch(IOException e){rejected=true;}check(rejected&&Arrays.equals(beforeMerge,Files.readAllBytes(file.toPath())),"duplicate backup IDs rejected");
        check(new OrganiserStore(file).find(restored.id)!=null,"restored data persists");
        check(s.merge(List.of(early))==0,"existing identical timed row remains no-op");
        for(OrganiserStore.Kind kind:OrganiserStore.Kind.values())if(OrganiserPlan.timed(kind)){
            for(boolean done:new boolean[]{false,true}){
                var timed=OrganiserStore.create(kind,"Imported timed","","2099-12-02T10:00","").completed(done);
                var extra=OrganiserStore.create(OrganiserStore.Kind.NOTE,"Mixed non-timed","","","");
                byte[] original=Files.readAllBytes(file.toPath());
                boolean blocked=false;try{s.merge(List.of(extra,timed));}catch(OrganiserStore.TimedImportUnavailable expected){blocked=true;}
                check(blocked&&s.find(extra.id)==null&&s.find(timed.id)==null&&Arrays.equals(original,Files.readAllBytes(file.toPath())),"mixed timed import refused atomically: "+kind+" done="+done);
            }
        }
        System.out.println("Organiser tests: "+count+" passed");
        }finally{try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
    }
}
