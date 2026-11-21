package com.foyeros.maintenance;

import java.util.Set;
import java.util.UUID;

/**
 * What the request list can be narrowed by. Any part may be null, meaning "do not filter on this".
 * statuses null means every status.
 */
public record RequestFilter(Set<RequestStatus> statuses, Urgency urgency, UUID assignedTo, String query) {

    public static final Set<RequestStatus> OPEN = Set.of(RequestStatus.NEW, RequestStatus.IN_PROGRESS);

    /** The default view: everything that still needs attention. */
    public static RequestFilter open() {
        return new RequestFilter(OPEN, null, null, null);
    }
}
