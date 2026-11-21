package com.foyeros.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.foyeros.security.AppUserDetails;
import com.foyeros.user.Role;

/**
 * Adds the navigation details to every page's data, so each controller does not have to. The bar only
 * decides which links to show. Whether someone may open a page is decided by SecurityConfig.
 */
@ControllerAdvice
class NavAdvice {

    @ModelAttribute("nav")
    NavInfo nav(@AuthenticationPrincipal AppUserDetails user) {
        if (user == null) {
            return null; // not signed in, for example on the login page
        }
        Role role = user.getRole();
        return new NavInfo(user.getName(), user.getBuildingName(),
                role == Role.MANAGER,
                role == Role.STAFF || role == Role.MANAGER,
                role != Role.RESIDENT,
                role == Role.RESIDENT,
                Zones.of(user.getBuildingTimeZone()));
    }
}
