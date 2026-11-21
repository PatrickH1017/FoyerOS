package com.foyeros.delivery;

/** The kinds of entry in a delivery's history. NOTICE_SENT and NOTICE_FAILED are for the email sender, which is not built yet. */
public enum EventType {
    RECEIVED,
    UNIT_CHANGED,
    MOVED,
    NOTICE_QUEUED,
    NOTICE_SKIPPED,
    NOTICE_CANCELLED,
    NOTICE_SENT,
    NOTICE_FAILED,
    HANDED_OFF,
    REOPENED,
    VOIDED
}
