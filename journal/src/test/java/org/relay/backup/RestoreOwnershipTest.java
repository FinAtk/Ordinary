package org.relay.backup;

import org.relay.journal.*;
import java.time.*;
import java.util.*;
import static org.relay.backup.BackupCodecTest.*;
import static org.relay.backup.MergePlannerTest.*;

public final class RestoreOwnershipTest {
    static int checks;
    static void verify(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static void reject(Runnable task){checks++;try{task.run();throw new AssertionError("Expected rejection");}catch(IllegalArgumentException expected){}}
    static String json(MergePlanner.Entry e) {
        return "{\"id\":"+quote(e.id())+",\"kind\":"+quote(e.kind())+",\"title\":"+quote(e.title())+
            ",\"body\":"+quote(e.body())+",\"when\":"+quote(e.when())+",\"carrier\":\"\",\"done\":"+e.done()+"}";
    }
    static MergePlanner.Entry row(int id,String kind,String title,String time) {
        return new MergePlanner.Entry(uid(id),kind,title,"",time,"",false);
    }
    static JournalMachine.Binding binding(UUID tx,JournalMachine.Start start,String obligations) {
        var images=new EnumMap<JournalMachine.Target,JournalMachine.Image>(JournalMachine.Target.class);
        for(var t:JournalMachine.Target.values())images.put(t,JournalMachine.Image.absent());
        String h="0".repeat(64);
        return new JournalMachine.Binding(tx,start,h,h,h,h,obligations,images,images);
    }
    public static void main(String[] args)throws Exception {
        var old=row(1,"REMINDER","Old","2026-12-09T10:00:00");
        var localOnly=row(2,"EVENT_WEEKLY","Local only","2026-12-09T11:00:00");
        var incoming=row(3,"REMINDER","Imported past","2026-12-09T10:00:00");
        var future=row(4,"EVENT_DAILY","Imported future","2026-12-10T10:00:00");
        var snapshot=snap(List.of(old,localOnly),List.of(),Set.of());
        var source=legacyRecords(json(old),json(incoming),json(future));
        var start=JournalMachine.Start.capture(Instant.parse("2026-12-09T10:01:00Z").toEpochMilli(),ZoneOffset.UTC);
        var tx=UUID.fromString("00000000-0000-0000-0000-000000000099");
        long pending=Instant.parse("2026-12-09T10:00:00Z").toEpochMilli();
        var p=RestoreOwnership.derive(source,snapshot,Map.of(),start,tx,7,pending);
        verify(p.existing().keySet().equals(Set.of(old.id(),localOnly.id())),"All old timed rows, including unselected");
        verify(p.additions().keySet().equals(Set.of(incoming.id(),future.id())),"Only ADD rows");
        verify(p.oldGenerationMayConsider(old.id(),7),"Old ownership");
        verify(p.oldGenerationMayConsider(localOnly.id(),7),"Unselected local ownership");
        verify(!p.oldGenerationMayConsider(incoming.id(),7),"No historical replay");
        verify(!p.oldGenerationMayConsider(future.id(),7),"Future ADD not in old generation");
        verify(!p.oldGenerationMayConsider(old.id(),6),"Stale callback");
        verify(p.origin(uid(9)).isEmpty(),"Unknown origin");
        var b=binding(tx,start,p.digest());
        verify(p.matches(b,JournalMachine.Marker.of(b)),"Independent marker binding");
        verify(!p.matches(b,null),"Missing marker");
        var later=JournalMachine.Start.capture(start.epochMillis()+1,ZoneOffset.UTC);
        var changed=RestoreOwnership.derive(source,snapshot,Map.of(),later,tx,7,pending);
        verify(!changed.matches(b,JournalMachine.Marker.of(b)),"Changed start rejected");
        var changedGeneration=RestoreOwnership.derive(source,snapshot,Map.of(),start,tx,8,pending);
        verify(!changedGeneration.matches(b,JournalMachine.Marker.of(b)),"Changed generation rejected");
        var changedPending=RestoreOwnership.derive(source,snapshot,Map.of(),start,tx,7,pending+1);
        verify(!changedPending.matches(b,JournalMachine.Marker.of(b)),"Changed pending rejected");
        var absent=RestoreOwnership.derive(source,snapshot,Map.of(),start,tx,7,-1);
        verify(!absent.oldGenerationMayConsider(old.id(),7),"Absent pending");
        verify(p.digest().equals(RestoreOwnership.derive(source,snapshot,Map.of(),start,tx,7,pending).digest()),"Deterministic digest");
        var different=row(1,"REMINDER","Conflict","2026-12-08T10:00:00");
        var conflictSource=legacyRecords(json(different),json(incoming));
        reject(()->RestoreOwnership.derive(conflictSource,snapshot,Map.of(),start,tx,7,pending));
        var blocked=MergePlanner.plan(conflictSource,snapshot,Map.of(),REAL);
        var conflict=blocked.items().stream().filter(i->i.kind()==MergePlanner.Kind.CONFLICT).findFirst().orElseThrow();
        var skipped=RestoreOwnership.derive(conflictSource,snapshot,Map.of(conflict.key(),new MergePlanner.Skip(snapshot.token(),conflict)),start,tx,7,pending);
        verify(skipped.existing().get(old.id()).when().equals(old.when()),"Keep-local conflict remains old");
        verify(skipped.additions().keySet().equals(Set.of(incoming.id())),"Only accepted add");
        var noop=RestoreOwnership.derive(legacyRecords(json(old)),snapshot,Map.of(),start,tx,7,pending);
        verify(noop.additions().isEmpty()&&noop.existing().size()==2,"No-op retains old rows");
        reject(()->RestoreOwnership.derive(source,snapshot,Map.of(),start,tx,-1,pending));
        try{p.existing().clear();throw new AssertionError("Mutable projection");}catch(UnsupportedOperationException expected){checks++;}
        System.out.println("PASS restore ownership projection: "+checks+" assertions; no I/O or delivery evidence");
    }
}
