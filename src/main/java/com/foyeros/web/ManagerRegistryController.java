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

import com.foyeros.registry.RegistryService;
import com.foyeros.registry.Resident;
import com.foyeros.registry.Unit;
import com.foyeros.security.AppUserDetails;

/**
 * Managing units and residents. Everything here is under /manager, which SecurityConfig limits to
 * managers. Every call passes the signed-in manager's building id, so another building's records
 * are never reachable, even by guessing an id (they get a 404).
 *
 * After a change the page redirects (so a browser refresh cannot repeat the change) and shows a
 * message from the session for that one page view.
 */
@Controller
@RequestMapping("/manager")
public class ManagerRegistryController {

    private final RegistryService registry;

    public ManagerRegistryController(RegistryService registry) {
        this.registry = registry;
    }

    @GetMapping("/registry")
    public String list(@AuthenticationPrincipal AppUserDetails user,
                       @RequestParam(required = false) String q, Model model) {
        model.addAttribute("units", registry.managerListing(user.getBuildingId(), q));
        model.addAttribute("q", q == null ? "" : q);
        return "manager/registry";
    }

    @PostMapping("/units")
    public String addUnit(@AuthenticationPrincipal AppUserDetails user,
                          @RequestParam(defaultValue = "") String label, RedirectAttributes redirect) {
        try {
            Unit unit = registry.addUnit(user.getBuildingId(), label);
            redirect.addFlashAttribute("message", "Unit added. Now add its residents.");
            return "redirect:/manager/units/" + unit.id();
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/manager/registry";
        }
    }

    @GetMapping("/units/{unitId}")
    public String unit(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID unitId, Model model) {
        model.addAttribute("detail", registry.unitDetail(user.getBuildingId(), unitId));
        return "manager/unit";
    }

    @PostMapping("/units/{unitId}/deactivate")
    public String deactivateUnit(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID unitId,
                                 RedirectAttributes redirect) {
        try {
            registry.deactivateUnit(user.getBuildingId(), unitId);
            redirect.addFlashAttribute("message", "Unit deactivated.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/units/" + unitId;
    }

    @PostMapping("/units/{unitId}/reactivate")
    public String reactivateUnit(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID unitId,
                                 RedirectAttributes redirect) {
        registry.reactivateUnit(user.getBuildingId(), unitId);
        redirect.addFlashAttribute("message", "Unit reactivated.");
        return "redirect:/manager/units/" + unitId;
    }

    @PostMapping("/units/{unitId}/residents")
    public String addResident(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID unitId,
                              @RequestParam(defaultValue = "") String fullName,
                              @RequestParam(defaultValue = "") String email,
                              @RequestParam(defaultValue = "") String phone,
                              @RequestParam(defaultValue = "EMAIL") String noticeChoice,
                              RedirectAttributes redirect) {
        try {
            registry.addResident(user.getBuildingId(), unitId, fullName, email, phone, noticeChoice);
            redirect.addFlashAttribute("message", "Resident added.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            redirect.addFlashAttribute("form", new ResidentForm(fullName, email, phone, noticeChoice));
        }
        return "redirect:/manager/units/" + unitId;
    }

    @GetMapping("/residents/{residentId}/edit")
    public String editResident(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID residentId,
                               Model model) {
        model.addAttribute("resident", registry.residentDetail(user.getBuildingId(), residentId));
        return "manager/resident-edit";
    }

    @PostMapping("/residents/{residentId}")
    public String updateResident(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID residentId,
                                 @RequestParam(defaultValue = "") String fullName,
                                 @RequestParam(defaultValue = "") String email,
                                 @RequestParam(defaultValue = "") String phone,
                                 @RequestParam(defaultValue = "EMAIL") String noticeChoice,
                                 RedirectAttributes redirect) {
        Resident existing = registry.residentDetail(user.getBuildingId(), residentId);
        try {
            registry.updateResident(user.getBuildingId(), residentId, fullName, email, phone, noticeChoice);
            redirect.addFlashAttribute("message", "Resident updated.");
            return "redirect:/manager/units/" + existing.unitId();
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/manager/residents/" + residentId + "/edit";
        }
    }

    @PostMapping("/residents/{residentId}/deactivate")
    public String deactivateResident(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID residentId,
                                     RedirectAttributes redirect) {
        Resident resident = registry.deactivateResident(user.getBuildingId(), user.getId(), residentId);
        redirect.addFlashAttribute("message", "Resident deactivated.");
        return "redirect:/manager/units/" + resident.unitId();
    }

    @PostMapping("/residents/{residentId}/reactivate")
    public String reactivateResident(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID residentId,
                                     RedirectAttributes redirect) {
        Resident existing = registry.residentDetail(user.getBuildingId(), residentId);
        try {
            registry.reactivateResident(user.getBuildingId(), residentId);
            redirect.addFlashAttribute("message", "Resident reactivated.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/manager/units/" + existing.unitId();
    }
}
