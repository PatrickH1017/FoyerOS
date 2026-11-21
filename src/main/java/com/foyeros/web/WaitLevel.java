package com.foyeros.web;

/**
 * How long a unit's oldest item has been waiting at the desk, in three steps. The Desk draws a banner across
 * a card whose level is LONG or VERY_LONG, so a delivery that has sat too long catches the eye.
 */
public enum WaitLevel {

    NORMAL("normal", ""),
    LONG("long", "Long wait"),
    VERY_LONG("very-long", "Very long wait");

    private final String css;
    private final String label;

    WaitLevel(String css, String label) {
        this.css = css;
        this.label = label;
    }

    /** The word used in style names (is-long) and compared in pages. */
    public String css() {
        return css;
    }

    /** The plain words printed in the banner. Empty for NORMAL, which has no banner. */
    public String label() {
        return label;
    }
}
