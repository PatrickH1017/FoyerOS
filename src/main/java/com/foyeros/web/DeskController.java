package com.foyeros.web;

import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.foyeros.delivery.DeliveryService;
import com.foyeros.delivery.NoticeStatus;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.security.AppUserDetails;

/**
 * The Desk: every unit with something waiting, the longest-waiting first. SecurityConfig lets staff and
 * managers in. The names shown come from the staff-safe query, so there are no contact details here.
 */
@Controller
public class DeskController {

    private final DeliveryService deliveries;
    private final LookupService lookups;
    private final boolean sendingEnabled;

    public DeskController(DeliveryService deliveries, LookupService lookups,
                          @Value("${foyeros.notices.sending-enabled:false}") boolean sendingEnabled) {
        this.deliveries = deliveries;
        this.lookups = lookups;
        this.sendingEnabled = sendingEnabled;
    }

    @GetMapping("/desk")
    public String desk(@AuthenticationPrincipal AppUserDetails user,
                       @RequestParam(required = false) UUID door,
                       @RequestParam(required = false) UUID type,
                       @RequestParam(required = false) String q,
                       Model model) {
        UUID buildingId = user.getBuildingId();
        Map<NoticeStatus, Integer> notices = deliveries.noticeCounts(buildingId);
        model.addAttribute("rows", deliveries.desk(buildingId, door, type, q));
        model.addAttribute("doors", lookups.listActive(LookupKind.DOOR, buildingId));
        model.addAttribute("itemTypes", lookups.listActive(LookupKind.ITEM_TYPE, buildingId));
        model.addAttribute("door", door);
        model.addAttribute("type", type);
        model.addAttribute("q", q == null ? "" : q);
        model.addAttribute("queuedNotices", notices.get(NoticeStatus.QUEUED));
        model.addAttribute("failedNotices", notices.get(NoticeStatus.FAILED));
        model.addAttribute("sendingEnabled", sendingEnabled);
        return "desk";
    }
}
