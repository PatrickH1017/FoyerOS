package com.foyeros.maintenance;

import java.util.UUID;

import com.foyeros.user.Role;

/**
 * Who is acting: their account id, their role, and for a resident the registry record that decides which
 * unit they may see. Built from the signed-in person by the web layer, never from anything typed in a form.
 */
public record Actor(UUID userId, Role role, UUID residentId) {

    /** Staff, handymen and managers: the people who work in the building. */
    public boolean isWorker() {
        return role == Role.STAFF || role == Role.HANDYMAN || role == Role.MANAGER;
    }
}
