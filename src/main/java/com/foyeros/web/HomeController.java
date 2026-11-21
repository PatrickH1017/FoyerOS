package com.foyeros.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import com.foyeros.security.AppUserDetails;

/**
 * "/" sends each signed-in person to the page their job starts at. It has no page of its own.
 *   - staff and managers handle deliveries, so they start at the Desk;
 *   - a handyman starts at the maintenance requests;
 *   - a resident starts at their own requests.
 */
@Controller
public class HomeController {

    @GetMapping("/")
    public String home(@AuthenticationPrincipal AppUserDetails user) {
        return switch (user.getRole()) {
            case STAFF, MANAGER -> "redirect:/desk";
            case HANDYMAN -> "redirect:/maintenance";
            case RESIDENT -> "redirect:/my/requests";
        };
    }
}
