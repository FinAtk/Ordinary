package org.relay.home;

import java.time.*;
import java.util.List;

/** Presentation only. Never changes a record, alert obligation or provider state. */
final class EverydayProjection {
    /** Earlier dates retain their existing review behaviour. For today's records,
     * don't guess an instant for an ambiguous or nonexistent wall-clock time. */
    static boolean earlierReminder(LocalDateTime scheduled, Instant now, ZoneId zone) {
        LocalDate today=now.atZone(zone).toLocalDate();
        if(scheduled.toLocalDate().isBefore(today))return true;
        if(!scheduled.toLocalDate().equals(today))return false;
        List<ZoneOffset> offsets=zone.getRules().getValidOffsets(scheduled);
        return offsets.size()==1&&!scheduled.toInstant(offsets.get(0)).isAfter(now);
    }

    /** Unsaved in-memory draft changes take precedence over the disk snapshot,
     * including an explicitly emptied draft. Null means no pending change. */
    static boolean hasDraft(boolean saved, Boolean pending) {
        return pending==null?saved:pending;
    }
    private EverydayProjection(){}
}
