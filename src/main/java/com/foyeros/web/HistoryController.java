package com.foyeros.web;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.foyeros.delivery.DeliveryService;
import com.foyeros.delivery.DeliveryStatus;
import com.foyeros.delivery.HistoryFilter;
import com.foyeros.security.AppUserDetails;

/**
 * Search across every delivery, open or closed. This is the page that answers "what happened to this
 * package?", and it works on a phone as well as a desk computer. Dates are days in the building's time zone.
 */
@Controller
public class HistoryController {

    private final DeliveryService deliveries;

    public HistoryController(DeliveryService deliveries) {
        this.deliveries = deliveries;
    }

    @GetMapping("/history")
    public String history(@AuthenticationPrincipal AppUserDetails user,
                          @RequestParam(required = false) String q,
                          @RequestParam(required = false) DeliveryStatus status,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                          Model model) {
        ZoneId zone = Zones.of(user.getBuildingTimeZone());
        OffsetDateTime fromTime = from == null ? null : from.atStartOfDay(zone).toOffsetDateTime();
        OffsetDateTime toTime = to == null ? null : to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        HistoryFilter filter = new HistoryFilter(q, status, fromTime, toTime);

        model.addAttribute("rows", deliveries.history(user.getBuildingId(), filter));
        model.addAttribute("statuses", DeliveryStatus.values());
        model.addAttribute("q", q == null ? "" : q);
        model.addAttribute("status", status);
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        return "history";
    }
}
