package com.foyeros.web;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.lookup.TagColor;
import com.foyeros.security.AppUserDetails;

/**
 * Managing doors, item types and carriers. One controller serves all three, chosen by the word in the
 * address (/manager/lists/doors). Limited to managers by SecurityConfig, like everything under /manager.
 */
@Controller
@RequestMapping("/manager/lists/{slug}")
public class ManagerListsController {

    private final LookupService lookups;

    public ManagerListsController(LookupService lookups) {
        this.lookups = lookups;
    }

    @GetMapping
    public String list(@AuthenticationPrincipal AppUserDetails user, @PathVariable String slug, Model model) {
        LookupKind kind = LookupKind.fromSlug(slug);
        model.addAttribute("kind", kind);
        model.addAttribute("items", lookups.list(kind, user.getBuildingId()));
        model.addAttribute("palette", TagColor.values());
        return "manager/lists";
    }

    @PostMapping
    public String add(@AuthenticationPrincipal AppUserDetails user, @PathVariable String slug,
                      @RequestParam(defaultValue = "") String name, RedirectAttributes redirect) {
        LookupKind kind = LookupKind.fromSlug(slug);
        try {
            lookups.add(kind, user.getBuildingId(), name);
            redirect.addFlashAttribute("message", "Added.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/lists/" + kind.slug();
    }

    @PostMapping("/{id}/rename")
    public String rename(@AuthenticationPrincipal AppUserDetails user, @PathVariable String slug,
                         @PathVariable UUID id, @RequestParam(defaultValue = "") String name,
                         RedirectAttributes redirect) {
        LookupKind kind = LookupKind.fromSlug(slug);
        try {
            lookups.rename(kind, user.getBuildingId(), id, name);
            redirect.addFlashAttribute("message", "Renamed.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/lists/" + kind.slug();
    }

    /** Doors and item types only; for the other lists this is a 404, because their page has no such control. */
    @PostMapping("/{id}/color")
    public String color(@AuthenticationPrincipal AppUserDetails user, @PathVariable String slug,
                        @PathVariable UUID id, @RequestParam(defaultValue = "") String color,
                        RedirectAttributes redirect) {
        LookupKind kind = LookupKind.fromSlug(slug);
        try {
            lookups.setColor(kind, user.getBuildingId(), id, color);
            redirect.addFlashAttribute("message", "Color changed.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/lists/" + kind.slug();
    }

    /** Moves one entry up or down the list staff see. Works for all four lists. */
    @PostMapping("/{id}/move")
    public String move(@AuthenticationPrincipal AppUserDetails user, @PathVariable String slug,
                       @PathVariable UUID id, @RequestParam(defaultValue = "") String direction,
                       RedirectAttributes redirect) {
        LookupKind kind = LookupKind.fromSlug(slug);
        try {
            lookups.move(kind, user.getBuildingId(), id, direction);
            redirect.addFlashAttribute("message", "Moved.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/lists/" + kind.slug();
    }

    @PostMapping("/{id}/deactivate")
    public String deactivate(@AuthenticationPrincipal AppUserDetails user, @PathVariable String slug,
                             @PathVariable UUID id, RedirectAttributes redirect) {
        LookupKind kind = LookupKind.fromSlug(slug);
        lookups.setActive(kind, user.getBuildingId(), id, false);
        redirect.addFlashAttribute("message", "Deactivated.");
        return "redirect:/manager/lists/" + kind.slug();
    }

    @PostMapping("/{id}/reactivate")
    public String reactivate(@AuthenticationPrincipal AppUserDetails user, @PathVariable String slug,
                             @PathVariable UUID id, RedirectAttributes redirect) {
        LookupKind kind = LookupKind.fromSlug(slug);
        lookups.setActive(kind, user.getBuildingId(), id, true);
        redirect.addFlashAttribute("message", "Reactivated.");
        return "redirect:/manager/lists/" + kind.slug();
    }
}
