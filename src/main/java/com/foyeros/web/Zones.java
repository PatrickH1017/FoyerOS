package com.foyeros.web;

import java.time.ZoneId;
import java.time.ZoneOffset;

/** Turns a building's time zone name into a ZoneId that can never fail. */
final class Zones {

    private Zones() {
    }

    /** An unknown or missing name gives UTC, because a bad setting must never break a page. */
    static ZoneId of(String name) {
        try {
            return ZoneId.of(name);
        } catch (RuntimeException e) {
            return ZoneOffset.UTC;
        }
    }
}
