package org.relay.home;
import java.time.*;
import java.util.*;
public class ReminderPlanTest {
    static int count;static void check(boolean v){if(!v)throw new AssertionError("Reminder/clock case "+count);count++;}
    static OrganiserStore.Entry e(String t,boolean done){return OrganiserStore.create(OrganiserStore.Kind.REMINDER,"Test","",t,"").completed(done);}
    public static void main(String[] args)throws Exception{
        ZoneId z=ZoneId.of("Australia/Melbourne");long now=Instant.parse("2026-12-03T00:00:00Z").toEpochMilli();
        var a=e("2026-12-03T11:01",false);var b=e("2026-12-03T11:02",false);var old=e("2026-12-03T10:00",false);
        long first=now+60000L;var all=List.of(b,old,a,e("2026-12-03T11:00",true));
        check(ReminderPlan.next(all,z,now,-1)==first);
        check(ReminderPlan.next(all,z,first+1000,first)==first);
        check(ReminderPlan.next(all,z,first+1000,-1)==now+120000L);
        check(ReminderPlan.due(all,z,first,now)==0);
        check(ReminderPlan.due(all,z,first,now+120000L)==2);
        check(ReminderPlan.due(all,z,first,first+ReminderPlan.MAX_LATE+1)==0);
        check(ReminderPlan.next(List.of(a.completed(true)),z,now,-1)==-1);
        check(ReminderPlan.when(e("2026-10-04T02:30",false),z)==-1);
        check(ReminderPlan.when(e("2026-04-05T02:30",false),z)==-1);
        check(ReminderPlan.next(List.of(old),z,now,-1)==-1);
        check(ReminderPlan.mode(false,true,true,true)==ReminderPlan.Mode.OFF);
        check(ReminderPlan.mode(true,false,true,true)==ReminderPlan.Mode.BLOCKED);
        check(ReminderPlan.mode(true,true,true,false)==ReminderPlan.Mode.APPROXIMATE);
        check(ReminderPlan.mode(true,true,false,true)==ReminderPlan.Mode.APPROXIMATE);
        check(ReminderPlan.mode(true,true,true,true)==ReminderPlan.Mode.PRECISE);
        var daily=OrganiserStore.create(OrganiserStore.Kind.EVENT_DAILY,"Daily","","2026-10-03T02:30","");
        var weekly=OrganiserStore.create(OrganiserStore.Kind.EVENT_WEEKLY,"Weekly","","2026-09-27T02:30","");
        var monthly=OrganiserStore.create(OrganiserStore.Kind.EVENT_MONTHLY,"Monthly","","2026-01-31T09:00","");
        var once=OrganiserStore.create(OrganiserStore.Kind.EVENT,"Once","","2026-12-03T11:02","");
        long beforeGap=Instant.parse("2026-10-03T17:00:00Z").toEpochMilli();
        check(ReminderPlan.next(List.of(daily),z,beforeGap,-1)==-1);
        long afterGap=LocalDateTime.parse("2026-10-05T02:30").atZone(z).toInstant().toEpochMilli();
        check(ReminderPlan.next(List.of(daily),z,beforeGap,-1,Set.of(daily.id))==afterGap);
        check(ReminderPlan.next(List.of(daily),z,afterGap,-1,Set.of(daily.id))==LocalDateTime.parse("2026-10-06T02:30").atZone(z).toInstant().toEpochMilli());
        check(ReminderPlan.next(List.of(weekly),z,beforeGap,-1,Set.of(weekly.id))==LocalDateTime.parse("2026-10-11T02:30").atZone(z).toInstant().toEpochMilli());
        check(ReminderPlan.next(List.of(monthly),z,Instant.parse("2026-02-01T00:00:00Z").toEpochMilli(),-1,Set.of(monthly.id))==LocalDateTime.parse("2026-03-31T09:00").atZone(z).toInstant().toEpochMilli());
        check(ReminderPlan.next(List.of(once),z,now,-1,Set.of(once.id))==now+120000);
        check(ReminderPlan.next(List.of(once),z,now+120000,-1,Set.of(once.id))==-1);
        check(ReminderPlan.next(List.of(daily),z,afterGap+1000,afterGap,Set.of(daily.id))==afterGap);
        check(ReminderPlan.due(List.of(daily),z,afterGap,afterGap+1000,Set.of(daily.id))==1);
        check(ReminderPlan.due(List.of(daily),z,afterGap,afterGap+1000,Set.of())==0);
        check(ReminderPlan.next(List.of(daily.completed(true)),z,beforeGap,-1,Set.of(daily.id))==-1);
        check(ReminderPlan.next(List.of(a),z,first+1000,-1,Set.of())==-1);
        // An occurrence is identified by record UUID and local wall-clock time.
        var delivered=ReminderPlan.dueOccurrences(all,z,first,first,Set.of(),Map.of());
        check(delivered.size()==1&&delivered.get(a.id).equals(LocalDateTime.parse(a.when)));
        var marks=ReminderPlan.Ledger.advance(Map.of(),delivered);
        var persisted=ReminderPlan.Ledger.decode(ReminderPlan.Ledger.encode(marks));
        check(persisted.equals(marks));
        check(ReminderPlan.next(all,z,now,-1,Set.of(),persisted)==now+120000);
        check(ReminderPlan.dueOccurrences(all,z,first,first,Set.of(),persisted).isEmpty());
        // Time-zone changes must not reissue the same floating local occurrence.
        ZoneId perth=ZoneId.of("Australia/Perth");
        long perthFirst=OrganiserPlan.calendarMillis(LocalDateTime.parse(a.when),perth);
        check(ReminderPlan.next(List.of(a),perth,perthFirst-60000,-1,Set.of(),persisted)==-1);
        var dailyMarks=ReminderPlan.dueOccurrences(List.of(daily),z,afterGap,afterGap,Set.of(daily.id),Map.of());
        check(ReminderPlan.next(List.of(daily),z,beforeGap,-1,Set.of(daily.id),dailyMarks)==LocalDateTime.parse("2026-10-06T02:30").atZone(z).toInstant().toEpochMilli());
        check(ReminderPlan.dueOccurrences(List.of(daily),z,afterGap,afterGap,Set.of(daily.id),dailyMarks).isEmpty());
        check(ReminderPlan.Ledger.advance(dailyMarks,Map.of(daily.id,LocalDateTime.parse("2026-10-03T02:30"))).equals(dailyMarks));
        check(ReminderPlan.Ledger.stillEligible(a,delivered.get(a.id),Set.of()));
        check(!ReminderPlan.Ledger.stillEligible(a.completed(true),delivered.get(a.id),Set.of()));
        check(!ReminderPlan.Ledger.stillEligible(daily,dailyMarks.get(daily.id),Set.of()));
        check(ReminderPlan.Ledger.stillEligible(daily,dailyMarks.get(daily.id),Set.of(daily.id)));
        var rescheduled=new OrganiserStore.Entry(a.id,a.kind,a.title,a.body,"2026-12-03T11:03","",false);
        check(!ReminderPlan.Ledger.stillEligible(rescheduled,delivered.get(a.id),Set.of()));
        check(ReminderPlan.next(List.of(rescheduled),z,now,-1,Set.of(),persisted)==now+180000);
        check(ReminderPlan.Ledger.decode("").isEmpty());
        boolean invalid=false;try{ReminderPlan.Ledger.decode("not-an-id|2026-12-03T11:01");}catch(RuntimeException expected){invalid=true;}check(invalid);
        invalid=false;try{String encoded=ReminderPlan.Ledger.encode(marks);ReminderPlan.Ledger.decode(encoded+"\n"+encoded);}catch(RuntimeException expected){invalid=true;}check(invalid);
        // Editing a delivered record earlier needs an explicit choice.
        var earlier=new OrganiserStore.Entry(rescheduled.id,rescheduled.kind,rescheduled.title,rescheduled.body,a.when,"",false);
        check(ReminderPlan.Ledger.suppressesEdit(rescheduled,earlier,marks.get(a.id)));
        check(!ReminderPlan.Ledger.suppressesEdit(a,a,marks.get(a.id)));
        check(!ReminderPlan.Ledger.suppressesEdit(a,rescheduled,marks.get(a.id)));
        check(!ReminderPlan.Ledger.suppressesEdit(a,rescheduled,null));
        var fresh=ReminderPlan.Ledger.newReminder(earlier,z,now);
        check(!fresh.id.equals(a.id)&&fresh.kind==OrganiserStore.Kind.REMINDER&&!fresh.done&&fresh.when.equals(earlier.when)&&fresh.title.equals(earlier.title)&&fresh.body.equals(earlier.body));
        check(ReminderPlan.next(List.of(fresh),z,now,-1,Set.of(),marks)==first);
        // The exact creation helper used by the confirmation button rejects
        // ambiguous or nonexistent local times, even if they are in the future.
        long beforeTransitions=Instant.parse("2026-01-01T00:00:00Z").toEpochMilli();
        var gap=e("2026-10-04T02:30",false);
        var overlap=e("2026-04-05T02:30",false);
        check(ReminderPlan.Ledger.newReminderProblem(gap,z,beforeTransitions).contains("does not exist"));
        check(ReminderPlan.Ledger.newReminderProblem(overlap,z,beforeTransitions).contains("occurs twice"));
        for(var invalidTime:List.of(gap,overlap,old)){
            boolean rejected=false;
            try{ReminderPlan.Ledger.newReminder(invalidTime,z,invalidTime==old?now:beforeTransitions);}
            catch(IllegalArgumentException expected){rejected=true;}
            check(rejected);
        }
        var validAfterGap=e("2026-10-04T03:30",false);
        check(ReminderPlan.Ledger.newReminder(validAfterGap,z,beforeTransitions).when.equals(validAfterGap.when));
        // Delete durably, then prune from a successfully reopened store snapshot.
        var directory=java.nio.file.Files.createTempDirectory("ordinary-ledger-test");
        try{
            var file=directory.resolve("entries.properties").toFile();
            var store=new OrganiserStore(file);
            store.put(a);store.put(daily);
            var combined=ReminderPlan.Ledger.advance(marks,dailyMarks);
            check(ReminderPlan.Ledger.retainExisting(combined,store.list()).equals(combined));
            store.put(a.completed(true));
            check(ReminderPlan.Ledger.retainExisting(combined,store.list()).equals(combined));
            store.remove(a.id);
            var pruned=ReminderPlan.Ledger.pruneVerified(combined,new OrganiserStore(file).snapshot());
            check(!pruned.containsKey(a.id)&&pruned.containsKey(daily.id));
            check(ReminderPlan.Ledger.decode(ReminderPlan.Ledger.encode(pruned)).equals(pruned));
            store.put(fresh);
            check(ReminderPlan.next(new OrganiserStore(file).list(),z,now,-1,Set.of(),pruned)==first);
            // A complete empty snapshot is authoritative, a missing file or
            // legacy count=0 is not. Failed reads must never produce a pruning input.
            byte[] validBytes=java.nio.file.Files.readAllBytes(file.toPath());
            check(store.snapshot().verified);
            var prior=new TreeMap<>(combined);
            java.nio.file.Files.write(file.toPath(),Arrays.copyOf(validBytes,validBytes.length-12));
            boolean failed=false;
            try{ReminderPlan.Ledger.pruneVerified(prior,store.snapshot());}
            catch(java.io.IOException expected){failed=true;}
            check(failed&&prior.equals(combined));
            String damaged=new String(validBytes,java.nio.charset.StandardCharsets.ISO_8859_1).replace("count=2","count=0");
            check(!damaged.equals(new String(validBytes,java.nio.charset.StandardCharsets.ISO_8859_1)));
            java.nio.file.Files.write(file.toPath(),damaged.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
            failed=false;
            try{ReminderPlan.Ledger.pruneVerified(prior,store.snapshot());}
            catch(java.io.IOException expected){failed=true;}
            check(failed&&prior.equals(combined));
            java.nio.file.Files.writeString(file.toPath(),"schema=1\ncount=0\n0.id="+a.id+"\n");
            failed=false;
            try{ReminderPlan.Ledger.pruneVerified(prior,store.snapshot());}
            catch(java.io.IOException expected){failed=true;}
            check(failed&&prior.equals(combined));
            java.nio.file.Files.writeString(file.toPath(),"schema=1\ncount=0\n");
            check(!store.snapshot().verified&&ReminderPlan.Ledger.pruneVerified(prior,store.snapshot()).equals(prior));
            java.nio.file.Files.delete(file.toPath());
            check(!store.snapshot().verified&&ReminderPlan.Ledger.pruneVerified(prior,store.snapshot()).equals(prior));
            java.nio.file.Files.write(file.toPath(),validBytes);
            store.remove(daily.id);store.remove(fresh.id);
            check(store.snapshot().verified&&store.snapshot().entries.isEmpty());
            check(ReminderPlan.Ledger.pruneVerified(prior,store.snapshot()).isEmpty());
        }finally{
            try(var paths=java.nio.file.Files.walk(directory)){
                for(var temporary:paths.sorted(java.util.Comparator.reverseOrder()).toList())java.nio.file.Files.deleteIfExists(temporary);
            }
        }
        StopwatchState s=new StopwatchState();check(!s.running());s.toggle(100);check(s.running()&&s.elapsed(2300)==2200);s.toggle(2300);check(!s.running()&&s.elapsed(5000)==2200);s.toggle(5000);check(s.elapsed(5900)==3100);s.reset();check(!s.running()&&s.elapsed(6000)==0);check(StopwatchState.format(3661234).equals("01:01:01.2"));
        System.out.println("Reminder and stopwatch checks: "+count);
    }
}
