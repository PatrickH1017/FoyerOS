package com.foyeros.web;

import java.util.Map;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.foyeros.delivery.DeliveryService;
import com.foyeros.delivery.DeskRow;
import com.foyeros.delivery.NoticeStatus;
import com.foyeros.report.OverviewService;
import com.foyeros.security.AppUserDetails;

/**
 * The manager's Overview: what is waiting now, how the last two weeks went, and how fast items are handed over.
 * SecurityConfig lets only managers reach anything under /manager. Everything shown is a count or a duration;
 * no resident's name or contact detail appears.
 */
@Controller
public class ManagerOverviewController {

    private final OverviewService overviews;
    private final DeliveryService deliveries;
    private final WaitCue waitCue;

    public ManagerOverviewController(OverviewService overviews, DeliveryService deliveries, WaitCue waitCue) {
        this.overviews = overviews;
        this.deliveries = deliveries;
        this.waitCue = waitCue;
    }

    @GetMapping("/manager/overview")
    public String overview(@AuthenticationPrincipal AppUserDetails user, Model model) {
        UUID buildingId = user.getBuildingId();
        model.addAttribute("overview", overviews.overview(buildingId, Zones.of(user.getBuildingTimeZone())));

        // The same limits the Desk uses for its "Long wait" banners, so the two always agree.
        int longWait = 0;
        int veryLongWait = 0;
        for (DeskRow row : deliveries.desk(buildingId, null, null, null)) {
            WaitLevel level = waitCue.level(row.oldestReceivedAt());
            if (level == WaitLevel.VERY_LONG) {
                veryLongWait++;
            } else if (level == WaitLevel.LONG) {
                longWait++;
            }
        }
        model.addAttribute("unitsWithLongWait", longWait + veryLongWait);
        model.addAttribute("unitsWithVeryLongWait", veryLongWait);

        Map<NoticeStatus, Integer> notices = deliveries.noticeCounts(buildingId);
        model.addAttribute("queuedNotices", notices.get(NoticeStatus.QUEUED));
        model.addAttribute("failedNotices", notices.get(NoticeStatus.FAILED));
        return "manager/overview";
    }
}
