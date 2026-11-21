package com.foyeros.web;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.foyeros.delivery.DeliveryService;
import com.foyeros.security.AppUserDetails;

/** Voiding a delivery that was entered by mistake. It is under /manager, so only managers can reach it. */
@Controller
public class ManagerDeliveryController {

    private final DeliveryService deliveries;

    public ManagerDeliveryController(DeliveryService deliveries) {
        this.deliveries = deliveries;
    }

    @PostMapping("/manager/deliveries/{id}/void")
    public String voidDelivery(@AuthenticationPrincipal AppUserDetails user, @PathVariable UUID id,
                               @RequestParam(defaultValue = "") String reason, RedirectAttributes redirect) {
        try {
            deliveries.voidDelivery(user.getBuildingId(), user.getId(), id, reason);
            redirect.addFlashAttribute("message", "Voided.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/deliveries/" + id;
    }
}
