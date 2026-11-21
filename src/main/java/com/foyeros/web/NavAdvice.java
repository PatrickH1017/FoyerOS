package com.foyeros.web;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.foyeros.security.AppUserDetails;
import com.foyeros.user.Role;

/**
 * Adds the navigation details to every page's data, so each controller does not have to. The bar only
 * decides which links to show and which one to mark. Whether someone may open a page is decided by SecurityConfig.
 */
@ControllerAdvice
class NavAdvice {

    @ModelAttribute("nav")
    NavInfo nav(@AuthenticationPrincipal AppUserDetails user, HttpServletRequest request) {
        if (user == null) {
            return null; // not signed in, for example on the login page
        }
        Role role = user.getRole();
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return new NavInfo(user.getName(), user.getBuildingName(),
                role == Role.MANAGER,
                role == Role.STAFF || role == Role.MANAGER,
                role != Role.RESIDENT,
                role == Role.RESIDENT,
                Zones.of(user.getBuildingTimeZone()),
                NavSection.of(path));
    }
}
