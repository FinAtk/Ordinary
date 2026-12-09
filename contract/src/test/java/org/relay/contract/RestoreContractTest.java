package org.relay.contract;

import org.relay.backup.MergePlanner;
import org.relay.restore.ReminderRestorePolicy;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import static org.relay.contract.PlannerPolicyContractTest.*;

/** Additional parity checks; original planner, policy and joint tests remain unchanged. */
public final class RestoreContractTest {
    private static void equal(MergePlanner.Plan plan, ReminderRestorePolicy.Context ctx,
                              ReminderRestorePolicy.Choices choices) {
        var canonical = RestoreContract.fromPlan(plan);
        var expected = PlannerPolicyContractTest.evaluate(plan, ctx, choices);
        var actual = RestoreContract.evaluate(canonical, ctx, choices);
        check(expected.equals(actual), "complete legacy result parity");
        check(canonical.token().equals(plan.token()), "exact token");
        check(canonical.records().size() == plan.selectedTimed().size(), "no dropped records");
        for (int i = 0; i < canonical.records().size(); i++) {
            var a = canonical.records().get(i);
            var b = plan.selectedTimed().get(i);
            check(a.id().equals(b.id()) && a.kind().name().equals(b.kind())
                  && a.when().equals(b.when()) && a.done() == b.done()
                  && a.disposition().name().equals(b.disposition().name()), "exact mapping/order");
        }
        try { canonical.records().clear(); throw new AssertionError("mutable selection"); }
        catch (UnsupportedOperationException expectedException) {}
    }

    public static void main(String[] args) throws Exception {
        var one = entry(A, "REMINDER", "Reminder", "2026-12-05T12:00:00.001");
        var day = entry(B, "EVENT_DAILY", "Daily", "2026-12-03T12:00:00");
        var kept = entry(C, "EVENT", "Local kept", "2026-12-10T12:00:00");
        var week = entry(D, "EVENT_WEEKLY", "Weekly", "2026-12-03T12:00:00");
        var month = entry(E, "EVENT_MONTHLY", "Monthly", "2026-12-31T12:00:00");
        var incoming = entry(C, "EVENT", "Incoming differs", "2026-12-05T12:00:00");
        var done = new MergePlanner.Entry(F, "EVENT", "Completed", "", "2026-12-09T12:00:00", "", true);
        var decoded = backup(List.of(one, day, incoming, week, month, done));
        var snapshot = new MergePlanner.Snapshot("joint", true, List.of(kept, week), List.of(),
            Set.of(), Set.of(), false, false, Set.of(A, B), Map.of("schema","1","count","0"), 0, 0, 30);
        var estimator = new MergePlanner.PropertiesEstimator();
        var blocked = MergePlanner.plan(decoded, snapshot, Map.of(), estimator);
        check(!blocked.restorable(), "conflict must block");
        mustReject(() -> RestoreContract.fromPlan(blocked));
        var conflict = blocked.items().stream().filter(i -> i.kind() == MergePlanner.Kind.CONFLICT)
            .findFirst().orElseThrow();
        var plan = MergePlanner.plan(decoded, snapshot,
            Map.of(conflict.key(), new MergePlanner.Skip(snapshot.token(), conflict)), estimator);
        check(plan.restorable(), "reviewed skip resolves conflict");
        var selection = RestoreContract.fromPlan(plan);
        check(selection.records().size() == 5, "five selected records");
        check(selection.records().stream().map(RestoreContract.Timed::kind).collect(java.util.stream.Collectors.toSet())
              .equals(EnumSet.allOf(RestoreContract.Kind.class)), "every timed kind");
        check(selection.records().stream().noneMatch(t -> t.id().equals(C)), "skipped conflict absent");
        check(selection.records().stream().anyMatch(t -> t.id().equals(D)
              && t.disposition() == RestoreContract.Disposition.UNCHANGED), "unchanged selection");
        var marks = Map.of(A, LocalDateTime.parse("2026-12-06T12:00:00"));
        var absolute = Map.of(A, ms("2026-12-07T12:00:00Z"));
        var pending = Map.of(C, START-1000, F, START+123456);
        var ctx = new ReminderRestorePolicy.Context("joint", START, UTC, START, UTC, true, marks, absolute, pending);
        var later = new ReminderRestorePolicy.Context("joint", START, UTC, START+5000,
            ZoneId.of("Australia/Melbourne"), true, marks, absolute, pending);
        var unverified = new ReminderRestorePolicy.Context("joint", START, UTC, START, UTC, false, marks, absolute, pending);
        var stale = new ReminderRestorePolicy.Context("other", START, UTC, START, UTC, true, marks, absolute, pending);
        var choices = new ReminderRestorePolicy.Choices(true, true, Set.of(B,D,E,F), true, true);
        mustReject(() -> RestoreContract.evaluate(selection, stale, choices));
        for (var context : List.of(ctx, later, unverified))
            for (var choice : List.of(choices,
                new ReminderRestorePolicy.Choices(true,true,Set.of(B),true,false),
                new ReminderRestorePolicy.Choices(true,true,Set.of(B),false,true),
                new ReminderRestorePolicy.Choices(false,false,Set.of(),true,true)))
                equal(plan, context, choice);
        var empty = MergePlanner.plan(backup(List.of()), snapshot, Map.of(), estimator);
        check(empty.restorable() && RestoreContract.fromPlan(empty).records().isEmpty(), "empty selection");
        equal(empty, ctx, choices);
        System.out.println("PASS canonical selection parity: all timed kinds, ADD/UNCHANGED, blocked/stale rejection, exact mapping, immutable list, complete policy result equality");
    }
}
