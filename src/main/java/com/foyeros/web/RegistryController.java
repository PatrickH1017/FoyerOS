package com.foyeros.web;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.foyeros.registry.RegistryService;
import com.foyeros.security.AppUserDetails;

/**
 * The registry as staff see it: units and resident names, nothing else. SecurityConfig lets staff,
 * handymen and managers in. The data comes from RegistryService.staffListing, which never loads
 * contact details, so this page cannot show them.
 */
@Controller
public class RegistryController {

    private final RegistryService registry;

    public RegistryController(RegistryService registry) {
        this.registry = registry;
    }

    @GetMapping("/registry")
    public String registry(@AuthenticationPrincipal AppUserDetails user,
                           @RequestParam(required = false) String q, Model model) {
        model.addAttribute("units", registry.staffListing(user.getBuildingId(), q));
        model.addAttribute("q", q == null ? "" : q);
        return "registry/list"; // templates/registry/list.html
    }
}
