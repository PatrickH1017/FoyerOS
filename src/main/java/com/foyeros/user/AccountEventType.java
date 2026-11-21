package com.foyeros.user;

/** The kinds of entry in the account history. */
public enum AccountEventType {
    CREATED,
    PASSWORD_RESET,
    PASSWORD_CHANGED,
    DEACTIVATED,
    REACTIVATED
}
