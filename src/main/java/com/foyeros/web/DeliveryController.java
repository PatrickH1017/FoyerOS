package com.foyeros.web;

import java.util.List;
import java.util.Optional;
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

import com.foyeros.delivery.DeliveryService;
import com.foyeros.delivery.DeliveryService.LogResult;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.lookup.NamedItem;
import com.foyeros.registry.RegistryService;
import com.foyeros.registry.UnitListing;
import com.foyeros.security.AppUserDetails;

/**
 * Logging deliveries, handing them over, and correcting them. SecurityConfig lets staff and managers in.
 *
 * Logging takes two steps so the person sees who lives in the unit before saving (decision D4): first pick
 * the unit, then fill in the rest. After every change the page redirects, so a browser refresh cannot repeat
 * it, and a one-time message is shown on the next page.
 */
@Controller
public class DeliveryController {

    private static final String LAST_DOOR = "lastDoorId";

    private final DeliveryService deliveries;
    private final RegistryService registry;
    private final LookupService lookups;
    private final FormTokens formTokens;

    public DeliveryController(DeliveryService deliveries, RegistryService registry, LookupService lookups,
                              FormTokens formTokens) {
        this.deliveries = deliveries;
        this.registry = registry;
        this.lookups = lookups;
        this.formTokens = formTokens;
    }

    // ---- Logging --------------------------------------------------------------------------------------

    @GetMapping("/deliveries/new")
    public String newDelivery(@AuthenticationPrincipal AppUserDetails user,
                              @RequestParam(required = false) String q,
                              @RequestParam(required = false) String unit,
                              HttpSession session, RedirectAttributes redirect, Model model) {
        UUID buildingId = user.getBuildingId();

        if (unit != null && !unit.isBlank()) {
            Optional<UnitListing> found = registry.staffUnit(buildingId, unit);
            if (found.isPresent()) {
                var doors = lookups.listActive(LookupKind.DOOR, buildingId);
                model.addAttribute("step", "details");
                model.addAttribute("unitLabel", found.get().unitLabel());
                model.addAttribute("residentNames", found.get().residentNames());
                model.addAttribute("doors", doors);
                model.addAttribute("itemTypes", lookups.listActive(LookupKind.ITEM_TYPE, buildingId));
                model.addAttribute("carriers", lookups.listActive(LookupKind.CARRIER, buildingId));
                model.addAttribute("defaultDoor", defaultDoor(session, doors));
                model.addAttribute("formToken", formTokens.issue(session));
                return "deliveries/new";
            }
            model.addAttribute("error", "There is no active unit with that label.");
        }

        if (q != null && !q.isBlank()) {
            List<UnitListing> matches = registry.staffListing(buildingId, q);
            Optional<UnitListing> exact = matches.stream()
                    .filter(match -> match.unitLabel().equalsIgnoreCase(q.trim()))
                    .findFirst();
            if (exact.isPresent()) { // typed an exact unit: go straight to the details
                redirect.addAttribute("unit", exact.get().unitLabel());
                return "redirect:/deliveries/new";
            }
            model.addAttribute("matches", matches);
        }
        model.addAttribute("step", "search");
        model.addAttribute("q", q == null ? "" : q);
        // Suggestions as the person types: every active unit with who lives there (names only, like the rest of
        // what staff see). The browser filters the list itself, so no script is needed.
        model.addAttribute("suggestions", registry.staffListing(buildingId, null));
        return "deliveries/new";
    }

    @PostMapping("/deliveries")
    public String log(@AuthenticationPrincipal AppUserDetails user, HttpSession session,
                      @RequestParam(defaultValue = "") String unit,
                      @RequestParam(required = false) UUID areaId,
                      @RequestParam(required = false) UUID itemTypeId,
                      @RequestParam(required = false) UUID carrierId,
                      @RequestParam(defaultValue = "") String trackingCode,
                      @RequestParam(defaultValue = "") String note,
                      @RequestParam(defaultValue = "") String formToken,
                      RedirectAttributes redirect) {
        if (!formTokens.consume(session, formToken)) {
            redirect.addFlashAttribute("error",
                    "That form was already submitted. Check the Desk before logging it again.");
            return "redirect:/desk";
        }
        try {
            LogResult result = deliveries.log(user.getBuildingId(), user.getId(), unit, areaId, itemTypeId,
                    carrierId, trackingCode, note);
            session.setAttribute(LAST_DOOR, areaId); // the next delivery starts at the same door
            redirect.addFlashAttribute("message", logMessage(result));
            redirect.addFlashAttribute("lastUnit", result.unitLabel());
            return "redirect:/deliveries/new";
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            redirect.addAttribute("unit", unit);
            return "redirect:/deliveries/new";
        }
    }

    private static String logMessage(LogResult result) {
        StringBuilder text = new StringBuilder("Logged for unit " + result.unitLabel() + ". ");
        if (result.noResidents()) {
            text.append("No residents are listed for this unit, so nobody will be told.");
        } else {
            text.append("Notices queued: ").append(result.noticesQueued());
            if (result.noticesSkipped() > 0) {
                text.append(", skipped: ").append(result.noticesSkipped()).append(" (see the delivery)");
            }
            text.append('.');
        }
        return text.toString();
    }

    /** The door used last time, or the only door if there is just one. */
    private static UUID defaultDoor(HttpSession session, List<NamedItem> doors) {
        Object last = session.getAttribute(LAST_DOOR);
        if (last instanceof UUID id && doors.stream().anyMatch(door -> door.id().equals(id))) {
            return id;
        }
        return doors.size() == 1 ? doors.get(0).id() : null;
    }

    // ---- Handing over ---------------------------------------------------------------------------------

    @GetMapping("/deliveries/unit/{unitId}")
    public String unit(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID unitId, Model model) {
        model.addAttribute("detail", deliveries.unitDeliveries(user.getBuildingId(), unitId));
        return "deliveries/unit";
    }

    @PostMapping("/deliveries/unit/{unitId}/handoff")
    public String handOff(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID unitId,
                          @RequestParam(required = false) List<UUID> deliveryId,
                          @RequestParam(defaultValue = "") String picker,
                          @RequestParam(defaultValue = "") String otherName,
                          @RequestParam(defaultValue = "false") boolean idChecked,
                          RedirectAttributes redirect) {
        try {
            UUID residentId = parsePicker(picker);
            int count = deliveries.handOff(user.getBuildingId(), user.getId(), unitId, deliveryId, residentId,
                    otherName, idChecked);
            redirect.addFlashAttribute("message", "Handed over " + count + (count == 1 ? " item." : " items."));
            return "redirect:/desk";
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return "redirect:/deliveries/unit/" + unitId;
        }
    }

    /** "OTHER" means someone else collected it (a name is typed in); otherwise the value is a resident's id. */
    private static UUID parsePicker(String picker) {
        if (picker.isBlank()) {
            throw new IllegalArgumentException("Choose who picked up.");
        }
        if ("OTHER".equals(picker)) {
            return null;
        }
        try {
            return UUID.fromString(picker);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Choose who picked up.", e);
        }
    }

    // ---- One delivery ---------------------------------------------------------------------------------

    @GetMapping("/deliveries/{id}")
    public String detail(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id, Model model) {
        model.addAttribute("detail", deliveries.detail(user.getBuildingId(), id));
        model.addAttribute("doors", lookups.listActive(LookupKind.DOOR, user.getBuildingId()));
        return "deliveries/detail";
    }

    @PostMapping("/deliveries/{id}/move")
    public String move(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                       @RequestParam(required = false) UUID areaId, RedirectAttributes redirect) {
        try {
            deliveries.move(user.getBuildingId(), user.getId(), id, areaId);
            redirect.addFlashAttribute("message", "Moved.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/deliveries/" + id;
    }

    @PostMapping("/deliveries/{id}/change-unit")
    public String changeUnit(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                             @RequestParam(defaultValue = "") String unit, RedirectAttributes redirect) {
        try {
            deliveries.changeUnit(user.getBuildingId(), user.getId(), id, unit);
            redirect.addFlashAttribute("message", "Unit changed. Notices that had not been sent were cancelled.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/deliveries/" + id;
    }

    @PostMapping("/deliveries/{id}/reopen")
    public String reopen(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                         RedirectAttributes redirect) {
        try {
            deliveries.reopen(user.getBuildingId(), user.getId(), id);
            redirect.addFlashAttribute("message", "Reopened. It is back on the Desk.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/deliveries/" + id;
    }
}
