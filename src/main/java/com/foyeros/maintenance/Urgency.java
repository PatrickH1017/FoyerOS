package com.foyeros.maintenance;

/**
 * How soon a request needs attention. These four names are a proposal, not yet confirmed against how the
 * founder's building named them.
 */
public enum Urgency {
    LOW("Low"),
    NORMAL("Normal"),
    URGENT("Urgent"),
    EMERGENCY("Emergency");

    private final String label;

    Urgency(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
