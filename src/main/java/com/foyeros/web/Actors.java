package com.foyeros.web;

import com.foyeros.maintenance.Actor;
import com.foyeros.security.AppUserDetails;

/**
 * Builds the maintenance Actor from the signed-in person. The id, role and linked resident come from the
 * server-side session, never from anything the browser sends in a form.
 */
final class Actors {

    private Actors() {
    }

    static Actor of(AppUserDetails user) {
        return new Actor(user.getId(), user.getRole(), user.getResidentId());
    }
}
