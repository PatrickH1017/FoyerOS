package com.foyeros.delivery;

import java.time.OffsetDateTime;

/**
 * What the History page can search by. Any part may be null, meaning "do not filter on this".
 * toExclusive is the first moment that is no longer included.
 */
public record HistoryFilter(String query, DeliveryStatus status, OffsetDateTime from, OffsetDateTime toExclusive) {

    public static HistoryFilter none() {
        return new HistoryFilter(null, null, null, null);
    }
}
