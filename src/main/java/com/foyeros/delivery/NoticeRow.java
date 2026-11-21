package com.foyeros.delivery;

/** One notice to one resident, for the delivery detail page. It shows the name, never the email address. */
public record NoticeRow(String residentName, NoticeStatus status, String detail) {
}
