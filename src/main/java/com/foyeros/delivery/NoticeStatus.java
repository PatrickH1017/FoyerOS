package com.foyeros.delivery;

/** What has happened to one notice. Until the email sender exists, notices stay QUEUED. */
public enum NoticeStatus {
    QUEUED,
    SENT,
    FAILED,
    SKIPPED,
    CANCELLED
}
