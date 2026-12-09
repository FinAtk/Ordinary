package org.relay.contract;

import org.relay.backup.MergePlanner;
import org.relay.restore.ReminderRestorePolicy;
import java.util.List;
import java.util.Objects;

/**
 * Canonical pure-Java handoff between the existing planner and policy.
 * Compatibility adapters preserve both legacy APIs and their algorithms.
 * This is a selection, not durable authorisation, a journal, or an apply operation.
 */
public final class RestoreContract {
    private RestoreContract() {}

    public enum Kind { REMINDER, EVENT, EVENT_DAILY, EVENT_WEEKLY, EVENT_MONTHLY }
    public enum Disposition { ADD, UNCHANGED }

    public record Timed(String id, Kind kind, String when, boolean done, Disposition disposition) {}

    public static final class Selection {
        private final String token;
        private final List<Timed> records;

        private Selection(String token, List<Timed> records) {
            this.token = Objects.requireNonNull(token);
            this.records = List.copyOf(records);
        }

        public String token() { return token; }
        public List<Timed> records() { return records; }
    }

    /** Preserve exact ID, order, time text, completion and disposition; no inference. */
    public static Selection fromPlan(MergePlanner.Plan plan) {
        Objects.requireNonNull(plan);
        if (!plan.restorable()) throw new IllegalArgumentException("Unreviewed/stale plan");
        return new Selection(plan.token(), plan.selectedTimed().stream()
            .map(t -> new Timed(t.id(), Kind.valueOf(t.kind()), t.when(), t.done(),
                                Disposition.valueOf(t.disposition().name())))
            .toList());
    }

    /** Same token and explicitly reviewed choices; the policy retains all decision logic. */
    public static ReminderRestorePolicy.Result evaluate(Selection selection,
            ReminderRestorePolicy.Context context, ReminderRestorePolicy.Choices choices) {
        Objects.requireNonNull(selection);
        Objects.requireNonNull(context);
        Objects.requireNonNull(choices);
        if (!selection.token().equals(context.token()))
            throw new IllegalArgumentException("Unreviewed/stale plan");
        var records = selection.records().stream()
            .map(t -> new ReminderRestorePolicy.Timed(t.id(),
                ReminderRestorePolicy.Kind.valueOf(t.kind().name()), t.when(), t.done(),
                ReminderRestorePolicy.Selection.valueOf(t.disposition().name())))
            .toList();
        return ReminderRestorePolicy.evaluate(records, choices, context);
    }
}
