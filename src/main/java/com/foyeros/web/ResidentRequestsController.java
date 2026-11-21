package com.foyeros.web;

import java.util.UUID;

import jakarta.servlet.http.HttpSession;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.maintenance.MaintenanceService;
import com.foyeros.maintenance.Urgency;
import com.foyeros.security.AppUserDetails;

/**
 * A resident's own maintenance requests, under /my (SecurityConfig lets only residents in). A resident never
 * sends a unit or a resident id: the service works out which unit they may see from their account. A request
 * outside their unit gives a 404, the same as one that does not exist.
 */
@Controller
public class ResidentRequestsController {

    private final MaintenanceService maintenance;
    private final LookupService lookups;
    private final FormTokens formTokens;

    public ResidentRequestsController(MaintenanceService maintenance, LookupService lookups, FormTokens formTokens) {
        this.maintenance = maintenance;
        this.lookups = lookups;
        this.formTokens = formTokens;
    }

    @GetMapping("/my/requests")
    public String list(@AuthenticationPrincipal AppUserDetails user, Model model) {
        model.addAttribute("requests", maintenance.listForResident(user.getBuildingId(), Actors.of(user)));
        return "my/requests";
    }

    @GetMapping("/my/requests/new")
    public String newRequest(@AuthenticationPrincipal AppUserDetails user, HttpSession session, Model model) {
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", RequestForm.empty());
        }
        model.addAttribute("categories", lookups.listActive(LookupKind.MAINTENANCE_CATEGORY, user.getBuildingId()));
        model.addAttribute("urgencies", Urgency.values());
        model.addAttribute("formToken", formTokens.issue(session));
        return "my/new";
    }

    @PostMapping("/my/requests")
    public String create(@AuthenticationPrincipal AppUserDetails user, HttpSession session,
                         @RequestParam(defaultValue = "") String categoryId,
                         @RequestParam(defaultValue = "") String urgency,
                         @RequestParam(defaultValue = "") String title,
                         @RequestParam(defaultValue = "") String description,
                         @RequestParam(defaultValue = "false") boolean okToEnter,
                         @RequestParam(defaultValue = "") String formToken,
                         RedirectAttributes redirect) {
        RequestForm form = new RequestForm("", "", categoryId, urgency, title, description, okToEnter);
        if (!formTokens.consume(session, formToken)) {
            redirect.addFlashAttribute("error", "That form was already sent. Check your requests before sending it again.");
            return "redirect:/my/requests";
        }
        try {
            UUID id = maintenance.createForResident(user.getBuildingId(), Actors.of(user), form.category(),
                    form.urgencyLevel(), form.title(), form.description(), form.okToEnter());
            redirect.addFlashAttribute("message", "Your request was sent.");
            return "redirect:/my/requests/" + id;
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            redirect.addFlashAttribute("form", form);
            return "redirect:/my/requests/new";
        }
    }

    @GetMapping("/my/requests/{id}")
    public String detail(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id, Model model) {
        model.addAttribute("detail", maintenance.detailForResident(user.getBuildingId(), Actors.of(user), id));
        return "my/detail";
    }

    @PostMapping("/my/requests/{id}/comment")
    public String comment(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                          @RequestParam(defaultValue = "") String text, RedirectAttributes redirect) {
        try {
            maintenance.commentAsResident(user.getBuildingId(), Actors.of(user), id, text);
            redirect.addFlashAttribute("message", "Note added.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/my/requests/" + id;
    }

    @PostMapping("/my/requests/{id}/cancel")
    public String cancel(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                         RedirectAttributes redirect) {
        try {
            maintenance.cancelOwn(user.getBuildingId(), Actors.of(user), id);
            redirect.addFlashAttribute("message", "Your request was cancelled.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/my/requests/" + id;
    }
}
