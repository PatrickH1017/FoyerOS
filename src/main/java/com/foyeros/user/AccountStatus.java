package com.foyeros.user;

/** Where a person's account is. MUST_CHANGE_PASSWORD means they have not yet replaced their temporary password. */
public enum AccountStatus {
    ACTIVE,
    MUST_CHANGE_PASSWORD,
    DEACTIVATED
}
