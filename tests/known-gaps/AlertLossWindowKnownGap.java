package org.relay.home;
import java.time.*;
import java.util.*;
import java.nio.file.*;

/** NON-GATING known-gap counterexample; real pure planner, source-order witness.
 * Not an Android callback, reboot, alarm registration or notification test. */
public final class AlertLossWindowKnownGap {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError("Counterexample not established: "+why);}
    static void order(String body,String... terms){
        int pos=0;
        for(String term:terms){int found=body.indexOf(term,pos);check(found>=0,"source order: "+term);pos=found+term.length();}
    }
    public static void main(String[] args)throws Exception{
        String root="app/src/main/java/org/relay/home/";
        String alerts=Files.readString(Path.of(root+"ReminderAlerts.java"));
        String receiver=Files.readString(Path.of(root+"ReminderReceiver.java"));
        String home=Files.readString(Path.of(root+"HomeActivity.java"));
        String reset=alerts.substring(alerts.indexOf("static void reconcile("),alerts.indexOf("static void fire("));
        String cancel=alerts.substring(alerts.indexOf("private static void cancel(Context"),alerts.indexOf("private static void stage("));
        order(reset,"recover(c,all,enabled,now)","if(reset)cancel(c,false)","long pending=p.getLong(PENDING","if(pending!=ReminderPlan.NONE&&pending<=now)","stage(c,all,enabled,pending,now)","ReminderPlan.next(all,ZoneId.systemDefault(),now,ReminderPlan.NONE");
        check(cancel.contains("remove(PENDING)")&&cancel.contains("putLong(TOKEN"),"reset erases pending and advances generation");
        order(receiver,"ACTION_BOOT_COMPLETED","ReminderAlerts.reconcile(c,true)");
        check(receiver.contains("ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")&&receiver.contains("if(ReminderAlerts.exactAllowed(c))ReminderAlerts.reconcile(c,true)"),"exact permission callback resets");
        check(home.contains("private void refreshOrganiser(){ReminderAlerts.reconcile(this,false);render(page);}")&&home.contains("ReminderAlerts.setEventAlert(this,e.id,true)){ReminderAlerts.reconcile(this,true)"),"normal edit vs opt-in call sites");
        order(reset,"commit(p.edit().putLong(PENDING,at).putLong(TOKEN,token)","cancelScheduled(c,a,previous)","Math.max(System.currentTimeMillis()+1000L,at)","a.setExactAndAllowWhileIdle");
        check(alerts.contains("if(token!=p.getLong(TOKEN,-1))return;"),"stale callback rejected");
        order(alerts.substring(alerts.indexOf("static void afterRestore(")),"clearOutbox(p.edit())","cancel(c,false)","reconcile(c,true)");
        ZoneId zone=ZoneOffset.UTC;
        var due=OrganiserStore.create(OrganiserStore.Kind.REMINDER,"Existing eligible one-shot","","2026-12-08T12:00","");
        var later=OrganiserStore.create(OrganiserStore.Kind.REMINDER,"Later unrelated","","2026-12-08T13:00","");
        var rows=List.of(due,later);long at=ReminderPlan.when(due,zone),next=ReminderPlan.when(later,zone),now=at+250;
        check(ReminderPlan.next(rows,zone,at-1,ReminderPlan.NONE)==at,"prior schedule");
        check(ReminderPlan.dueOccurrences(rows,zone,at,now,Set.of(),Map.of()).containsKey(due.id),"ordinary non-reset can stage pending due");
        check(ReminderPlan.dueOccurrences(rows,zone,ReminderPlan.NONE,now,Set.of(),Map.of()).isEmpty(),"reset removes due opportunity");
        check(ReminderPlan.next(rows,zone,now,ReminderPlan.NONE)==next,"future-only selection skips due");
        check(ReminderPlan.next(List.of(due),zone,now,ReminderPlan.NONE)==ReminderPlan.NONE,"no other alarm recovers one-shot");
        var reserved=ReminderPlan.dueOccurrences(rows,zone,at,now,Set.of(),Map.of());
        var marks=ReminderPlan.Ledger.advance(Map.of(),reserved);
        check(ReminderPlan.Ledger.stillEligible(due,reserved.get(due.id),Set.of()),"unposted due batch was legitimate");
        check(ReminderPlan.dueOccurrences(rows,zone,at,now,Set.of(),marks).isEmpty(),"afterRestore clears batch but mark suppresses restaging");
        // If reset=false captures now just before at and registration occurs
        // after at, it chooses at, but the actual trigger is later by design.
        check(ReminderPlan.next(rows,zone,at-1,ReminderPlan.NONE)==at,"near-boundary replan");
        long registrationNow=at+100;
        check(Math.max(registrationNow+1000,at)-at==1100,"source formula produces 1100ms delay in this example");
        System.out.println("KNOWN GAP REPRODUCED (pure planner + checked source ordering): reset discards due expected timestamp; future-only selection loses unchanged one-shot. Restore outbox discard plus retained mark suppresses re-staging. Near-due replacement trigger can delay; stale-token/register gap identified from source only.");
        System.out.println("NOT Android runtime reproduction; no actual callbacks, boot, notifications or kill timing tested.");
    }
}
