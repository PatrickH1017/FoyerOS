package com.foyeros.web;

import java.util.Set;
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
import com.foyeros.maintenance.RequestFilter;
import com.foyeros.maintenance.RequestStatus;
import com.foyeros.maintenance.Urgency;
import com.foyeros.security.AppUserDetails;

/**
 * Maintenance requests as the building's workers see them: staff, handymen and managers (SecurityConfig lets
 * exactly those roles in). Who may do each action is decided again in MaintenanceService, so a button that is
 * hidden here is still refused there. After every change the page redirects, so a browser refresh cannot
 * repeat it.
 */
@Controller
public class MaintenanceController {

    private final MaintenanceService maintenance;
    private final LookupService lookups;
    private final FormTokens formTokens;

    public MaintenanceController(MaintenanceService maintenance, LookupService lookups, FormTokens formTokens) {
        this.maintenance = maintenance;
        this.lookups = lookups;
        this.formTokens = formTokens;
    }

    // ---- The list -------------------------------------------------------------------------------------

    @GetMapping("/maintenance")
    public String list(@AuthenticationPrincipal AppUserDetails user,
                       @RequestParam(defaultValue = "open") String status,
                       @RequestParam(defaultValue = "") String urgency,
                       @RequestParam(defaultValue = "") String assigned,
                       @RequestParam(defaultValue = "") String q,
                       Model model) {
        boolean mine = "me".equals(assigned);
        RequestFilter filter = new RequestFilter(statuses(status), parseUrgency(urgency), mine ? user.getId() : null, q);
        model.addAttribute("requests", maintenance.list(user.getBuildingId(), Actors.of(user), filter));
        model.addAttribute("status", status);
        model.addAttribute("urgency", urgency);
        model.addAttribute("assigned", assigned);
        model.addAttribute("q", q);
        model.addAttribute("statuses", RequestStatus.values());
        model.addAttribute("urgencies", Urgency.values());
        return "maintenance/list";
    }

    /** "open" (the default) is New and In progress; "all" is every status; or one status by name. */
    private static Set<RequestStatus> statuses(String status) {
        if ("all".equals(status)) {
            return null;
        }
        try {
            return Set.of(RequestStatus.valueOf(status));
        } catch (IllegalArgumentException e) {
            return RequestFilter.OPEN;
        }
    }

    private static Urgency parseUrgency(String urgency) {
        try {
            return urgency.isBlank() ? null : Urgency.valueOf(urgency);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ---- Entering a request ---------------------------------------------------------------------------

    @GetMapping("/maintenance/new")
    public String newRequest(@AuthenticationPrincipal AppUserDetails user, HttpSession session, Model model) {
        if (!model.containsAttribute("form")) { // a form sent back after a mistake keeps what was typed
            model.addAttribute("form", RequestForm.empty());
        }
        model.addAttribute("categories", lookups.listActive(LookupKind.MAINTENANCE_CATEGORY, user.getBuildingId()));
        model.addAttribute("urgencies", Urgency.values());
        model.addAttribute("formToken", formTokens.issue(session));
        return "maintenance/new";
    }

    @PostMapping("/maintenance")
    public String create(@AuthenticationPrincipal AppUserDetails user, HttpSession session,
                         @RequestParam(defaultValue = "") String unit,
                         @RequestParam(defaultValue = "") String place,
                         @RequestParam(defaultValue = "") String categoryId,
                         @RequestParam(defaultValue = "") String urgency,
                         @RequestParam(defaultValue = "") String title,
                         @RequestParam(defaultValue = "") String description,
                         @RequestParam(defaultValue = "false") boolean okToEnter,
                         @RequestParam(defaultValue = "") String formToken,
                         RedirectAttributes redirect) {
        RequestForm form = new RequestForm(unit, place, categoryId, urgency, title, description, okToEnter);
        if (!formTokens.consume(session, formToken)) {
            redirect.addFlashAttribute("error", "That form was already submitted. Check the list before entering it again.");
            return "redirect:/maintenance";
        }
        try {
            UUID id = maintenance.createOnBehalf(user.getBuildingId(), Actors.of(user), form.unit(), form.place(),
                    form.category(), form.urgencyLevel(), form.title(), form.description(), form.okToEnter());
            redirect.addFlashAttribute("message", "Request entered.");
            return "redirect:/maintenance/" + id;
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            redirect.addFlashAttribute("form", form);
            return "redirect:/maintenance/new";
        }
    }

    // ---- One request ----------------------------------------------------------------------------------

    @GetMapping("/maintenance/{id}")
    public String detail(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id, Model model) {
        model.addAttribute("detail", maintenance.detail(user.getBuildingId(), Actors.of(user), id));
        return "maintenance/detail";
    }

    @PostMapping("/maintenance/{id}/status")
    public String changeStatus(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                               @RequestParam(defaultValue = "") String status, RedirectAttributes redirect) {
        try {
            maintenance.changeStatus(user.getBuildingId(), Actors.of(user), id, parseStatus(status));
            redirect.addFlashAttribute("message", "Status changed.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/maintenance/" + id;
    }

    /** An empty "assignee" means unassign. */
    @PostMapping("/maintenance/{id}/assign")
    public String assign(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                         @RequestParam(defaultValue = "") String assignee, RedirectAttributes redirect) {
        try {
            UUID assigneeId = assignee.isBlank() ? null : parseId(assignee);
            maintenance.assign(user.getBuildingId(), Actors.of(user), id, assigneeId);
            redirect.addFlashAttribute("message", assigneeId == null ? "Unassigned." : "Assigned.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/maintenance/" + id;
    }

    @PostMapping("/maintenance/{id}/comment")
    public String comment(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                          @RequestParam(defaultValue = "") String text,
                          @RequestParam(defaultValue = "false") boolean visibleToResident,
                          RedirectAttributes redirect) {
        try {
            maintenance.commentAsWorker(user.getBuildingId(), Actors.of(user), id, text, visibleToResident);
            redirect.addFlashAttribute("message", visibleToResident ? "Note added. The resident can see it." : "Note added.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/maintenance/" + id;
    }

    private static RequestStatus parseStatus(String value) {
        try {
            return RequestStatus.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Choose a status.", e);
        }
    }

    private static UUID parseId(String value) {
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Choose an active handyman or manager.", e);
        }
    }
}
