package com.foyeros.web;

import java.util.UUID;

import com.foyeros.maintenance.Urgency;

/**
 * What was typed on a "new request" form, kept as text so a mistake sends the person back with everything
 * they wrote still in the boxes. category() and urgency() give null when nothing valid was chosen; the
 * service then asks for the missing choice in plain words.
 */
public record RequestForm(String unit, String place, String categoryId, String urgency, String title,
                          String description, boolean okToEnter) {

    public static RequestForm empty() {
        return new RequestForm("", "", "", "", "", "", false);
    }

    public UUID category() {
        try {
            return categoryId == null || categoryId.isBlank() ? null : UUID.fromString(categoryId.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public Urgency urgencyLevel() {
        try {
            return urgency == null || urgency.isBlank() ? null : Urgency.valueOf(urgency.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
