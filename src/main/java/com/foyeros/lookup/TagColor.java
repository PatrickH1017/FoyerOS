package com.foyeros.lookup;

import java.util.Arrays;

/**
 * The fixed palette a manager picks from for a door or an item type. The names are stored in the database
 * (where a CHECK rule allows only these) and each one has a matching style in static/css/app.css, which a
 * test checks. A color is a help for the eye, never the only signal: the name is always printed too.
 *
 * Red is left out on purpose: in this app red means an error or an emergency.
 */
public enum TagColor {

    BLUE("Blue"),
    TEAL("Teal"),
    GREEN("Green"),
    GOLD("Gold"),
    ORANGE("Orange"),
    PINK("Pink"),
    PURPLE("Purple"),
    GRAY("Gray");

    private final String label;

    TagColor(String label) {
        this.label = label;
    }

    /** The word shown to people, for example "Blue". */
    public String label() {
        return label;
    }

    /** The stored value, for example "BLUE". Pages use it to build the style name (tag-blue). */
    public String value() {
        return name();
    }

    /** @throws IllegalArgumentException with a message safe to show, if the text is not one of the palette's names */
    public static TagColor parse(String text) {
        String wanted = text == null ? "" : text.trim();
        return Arrays.stream(values())
                .filter(color -> color.name().equalsIgnoreCase(wanted))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Choose a color from the list."));
    }
}
