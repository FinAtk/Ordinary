package org.relay.restore;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Pure future-only restore decisions. No clock, alarm manager, IO or apply operation. */
public final class ReminderRestorePolicy {
    private ReminderRestorePolicy(){}
    public enum Kind { REMINDER, EVENT, EVENT_DAILY, EVENT_WEEKLY, EVENT_MONTHLY }
    public enum Selection { ADD, UNCHANGED }
    public enum Readiness { FUTURE_PRECISE, FUTURE_APPROXIMATE, COMPLETE, OPTED_OUT, DISABLED, PERMISSION_BLOCKED,
        PAST_SUPPRESSED, INVALID_LOCAL_TIME, NO_FUTURE_WITHIN_BOUND, LEGACY_LEDGER_ID, INVALID_TIME_RANGE }
    public record Timed(String id,Kind kind,String when,boolean done,Selection selection) {}
    public record Choices(boolean enabled,boolean precise,Set<String> eventOptIns,boolean notificationsAllowed,boolean exactAllowed) {
        public Choices {eventOptIns=Set.copyOf(eventOptIns);}
    }
    public record Boundary(long epochMillis,LocalDateTime local) {
        public Boundary {Objects.requireNonNull(local);}
    }
    public record Context(String token,long restoreStartMillis,ZoneId restoreZone,long nowMillis,ZoneId currentZone,
                          boolean verified,Map<String,LocalDateTime> marks,Map<String,Long> absoluteCutoffs,
                          Map<String,Long> pending) {
        public Context {
            Objects.requireNonNull(token);Objects.requireNonNull(restoreZone);Objects.requireNonNull(currentZone);
            marks=Map.copyOf(marks);absoluteCutoffs=Map.copyOf(absoluteCutoffs);pending=Map.copyOf(pending);
        }
    }
    public record Decision(Timed record,Boundary cutoff,Readiness readiness,boolean pastSuppressed,OptionalLong nextMillis) {}
    public record Counts(int selected,long pastSuppressed,long ready,long blocked) {}
    public record Result(String token,boolean blocked,List<String> blockers,List<String> notes,List<Decision> decisions,
                         Map<String,LocalDateTime> proposedMarks,Map<String,Long> proposedAbsoluteCutoffs,
                         Map<String,Long> preservedPending,Counts counts) {
        public Result {
            blockers=List.copyOf(blockers);notes=List.copyOf(notes);decisions=List.copyOf(decisions);
            proposedMarks=Collections.unmodifiableMap(new TreeMap<>(proposedMarks));
            proposedAbsoluteCutoffs=Collections.unmodifiableMap(new TreeMap<>(proposedAbsoluteCutoffs));
            preservedPending=Collections.unmodifiableMap(new TreeMap<>(preservedPending));
        }
    }
    private static boolean validId(String s){
        try{return s.length()<=36&&UUID.fromString(s)!=null;}catch(RuntimeException e){return false;}
    }
    private static boolean canonical(String id){return UUID.fromString(id).toString().equals(id);}
    private static boolean event(Kind k){return k!=Kind.REMINDER;}
    private static boolean recurring(Kind k){return k==Kind.EVENT_DAILY||k==Kind.EVENT_WEEKLY||k==Kind.EVENT_MONTHLY;}
    private static LocalDateTime max(LocalDateTime a,LocalDateTime b){return a.isAfter(b)?a:b;}
    private static OptionalLong millis(LocalDateTime t,ZoneId zone){
        List<ZoneOffset> offsets=zone.getRules().getValidOffsets(t);
        if(offsets.size()!=1)return OptionalLong.empty();
        return OptionalLong.of(t.toInstant(offsets.get(0)).toEpochMilli());
    }
    private static boolean onDate(Kind kind,LocalDate anchor,LocalDate date){
        if(date.isBefore(anchor))return false;
        return switch(kind){
            case EVENT_DAILY -> true;
            case EVENT_WEEKLY -> ChronoUnit.DAYS.between(anchor,date)%7==0;
            case EVENT_MONTHLY -> anchor.getDayOfMonth()==date.getDayOfMonth();
            default -> anchor.equals(date);
        };
    }
    private record Search(Readiness reason,boolean past,OptionalLong next){}
    private static Search search(Timed r,Boundary cutoff,Context c){
        try{
            LocalDateTime first=LocalDateTime.parse(r.when);
            long floor=Math.max(cutoff.epochMillis,c.nowMillis);
            OptionalLong at=millis(first,c.currentZone);
            boolean past=at.isPresent()&&(!first.isAfter(cutoff.local)||at.getAsLong()<=floor);
            if(!recurring(r.kind)){
                if(at.isEmpty())return new Search(Readiness.INVALID_LOCAL_TIME,false,OptionalLong.empty());
                return past?new Search(Readiness.PAST_SUPPRESSED,true,OptionalLong.empty()):new Search(null,false,at);
            }
            LocalDate date=Instant.ofEpochMilli(floor).atZone(c.currentZone).toLocalDate();
            if(date.isBefore(first.toLocalDate()))date=first.toLocalDate();
            if(date.isBefore(cutoff.local.toLocalDate()))date=cutoff.local.toLocalDate();
            // A recurring anchor can itself be invalid. Find evidence of a valid suppressed
            // occurrence rather than equating all historical dates with delivered alerts.
            if(!past&&first.toLocalDate().isBefore(date)){
                LocalDate probe=first.toLocalDate();
                for(int i=0;i<400&&probe.isBefore(date);i++,probe=probe.plusDays(1)){
                    if(!onDate(r.kind,first.toLocalDate(),probe))continue;
                    LocalDateTime local=probe.atTime(first.toLocalTime());
                    OptionalLong a=millis(local,c.currentZone);
                    if(a.isPresent()&&(!local.isAfter(cutoff.local)||a.getAsLong()<=floor)){past=true;break;}
                }
            }
            for(int i=0;i<400;i++,date=date.plusDays(1)){
                if(!onDate(r.kind,first.toLocalDate(),date))continue;
                LocalDateTime local=date.atTime(first.toLocalTime());
                OptionalLong a=millis(local,c.currentZone);
                if(a.isEmpty())continue;
                if(!local.isAfter(cutoff.local)||a.getAsLong()<=floor){past=true;continue;}
                return new Search(null,past,a);
            }
            return new Search(Readiness.NO_FUTURE_WITHIN_BOUND,past,OptionalLong.empty());
        }catch(DateTimeException|ArithmeticException e){return new Search(Readiness.INVALID_TIME_RANGE,false,OptionalLong.empty());}
    }
    public static Result evaluate(List<Timed> selected,Choices choices,Context c){
        List<Timed> records=new ArrayList<>(List.copyOf(selected));List<String> blockers=new ArrayList<>(),notes=new ArrayList<>();
        Map<String,LocalDateTime> marks=new TreeMap<>(c.marks);Map<String,Long> absolute=new TreeMap<>(c.absoluteCutoffs);
        if(!c.verified)blockers.add("OPERATIONAL_SNAPSHOT_UNVERIFIED");
        if(records.size()>2000)blockers.add("SELECTED_COUNT_LIMIT");
        Set<String> ids=new HashSet<>();
        for(Timed r:records){
            if(!validId(r.id)||r.kind==null||r.selection==null||r.when==null||!ids.add(r.id))blockers.add("INVALID_SELECTED_RECORD");
            else try{LocalDateTime.parse(r.when);}catch(DateTimeException e){blockers.add("INVALID_SELECTED_LOCAL_TIME:"+r.id);}
        }
        for(String id:c.marks.keySet())if(!validId(id))blockers.add("INVALID_WATERMARK_ID");
        for(String id:c.absoluteCutoffs.keySet())if(!validId(id))blockers.add("INVALID_CUTOFF_ID");
        for(String id:c.pending.keySet())if(!validId(id))blockers.add("INVALID_PENDING_ID");
        for(String id:choices.eventOptIns)if(!validId(id))blockers.add("INVALID_EVENT_OPT_IN_ID");
        // Policy cannot infer deleted IDs from the selected subset: report only unselected
        // evidence, never prune. Pending is passed through *unchanged*, including selected IDs.
        for(String id:new TreeSet<>(marks.keySet()))if(!ids.contains(id))notes.add("UNSELECTED_WATERMARK:"+id);
        if(!blockers.isEmpty())return new Result(c.token,true,blockers,notes,List.of(),marks,absolute,c.pending,new Counts(records.size(),0,0,0));
        LocalDateTime startLocal=LocalDateTime.ofInstant(Instant.ofEpochMilli(c.restoreStartMillis),c.restoreZone);
        records.sort(Comparator.comparing(Timed::id));List<Decision> decisions=new ArrayList<>();
        for(Timed r:records){
            LocalDateTime local=max(startLocal,marks.getOrDefault(r.id,startLocal));
            long utc=Math.max(c.restoreStartMillis,absolute.getOrDefault(r.id,c.restoreStartMillis));
            Boundary boundary=new Boundary(utc,local);marks.put(r.id,local);absolute.put(r.id,utc);
            Search s=search(r,boundary,c);Readiness reason=s.reason;
            if(!canonical(r.id)){reason=Readiness.LEGACY_LEDGER_ID;notes.add("LEGACY_LEDGER_ID:"+r.id);}
            else if(r.done)reason=Readiness.COMPLETE;
            else if(event(r.kind)&&!choices.eventOptIns.contains(r.id))reason=Readiness.OPTED_OUT;
            else if(!choices.enabled)reason=Readiness.DISABLED;
            else if(!choices.notificationsAllowed)reason=Readiness.PERMISSION_BLOCKED;
            else if(reason==null)reason=choices.precise&&choices.exactAllowed?Readiness.FUTURE_PRECISE:Readiness.FUTURE_APPROXIMATE;
            boolean ready=reason==Readiness.FUTURE_PRECISE||reason==Readiness.FUTURE_APPROXIMATE;
            decisions.add(new Decision(r,boundary,reason,s.past,ready?s.next:OptionalLong.empty()));
        }
        long ready=decisions.stream().filter(d->d.nextMillis.isPresent()).count();
        return new Result(c.token,false,List.of(),notes,decisions,marks,absolute,c.pending,
            new Counts(records.size(),decisions.stream().filter(Decision::pastSuppressed).count(),ready,records.size()-ready));
    }
}
