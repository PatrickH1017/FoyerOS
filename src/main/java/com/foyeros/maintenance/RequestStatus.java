package com.foyeros.maintenance;

/** Where a maintenance request is. A cancelled request cannot be revived; a done one can be reopened if the fix did not hold. */
public enum RequestStatus {
    NEW("New"),
    IN_PROGRESS("In progress"),
    DONE("Done"),
    CANCELLED("Cancelled");

    private final String label;

    RequestStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Still needs attention. */
    public boolean isOpen() {
        return this == NEW || this == IN_PROGRESS;
    }

    /** Which changes of status are allowed. */
    public boolean canMoveTo(RequestStatus next) {
        return switch (this) {
            case NEW -> next == IN_PROGRESS || next == DONE || next == CANCELLED;
            case IN_PROGRESS -> next == NEW || next == DONE || next == CANCELLED;
            case DONE -> next == IN_PROGRESS;
            case CANCELLED -> false;
        };
    }
}
