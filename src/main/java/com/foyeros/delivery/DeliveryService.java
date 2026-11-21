package com.foyeros.delivery;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupRepository;
import com.foyeros.lookup.NamedItem;
import com.foyeros.registry.NameRow;
import com.foyeros.registry.NoticeChoice;
import com.foyeros.registry.NotFoundException;
import com.foyeros.registry.Resident;
import com.foyeros.registry.ResidentChoice;
import com.foyeros.registry.ResidentRepository;
import com.foyeros.registry.Unit;
import com.foyeros.registry.UnitRepository;

/**
 * All the rules for deliveries: logging one, handing it over, and correcting mistakes. Every method takes
 * the building id (and the acting person's id) and every database call is limited to that building.
 *
 * Every action that changes a delivery also adds a line to its history, in the same transaction, so a
 * change can never happen without being recorded. If anything fails, the whole action is undone.
 */
@Service
public class DeliveryService {

    private static final int MAX_TRACKING = 64;
    private static final int MAX_NOTE = 200;
    private static final int MAX_NAME = 200;
    private static final int MAX_REASON = 200;
    private static final int HISTORY_LIMIT = 200;

    private final DeliveryRepository deliveries;
    private final EventRepository events;
    private final NotificationRepository notifications;
    private final LookupRepository lookups;
    private final UnitRepository units;
    private final ResidentRepository residents;

    public DeliveryService(DeliveryRepository deliveries, EventRepository events, NotificationRepository notifications,
                           LookupRepository lookups, UnitRepository units, ResidentRepository residents) {
        this.deliveries = deliveries;
        this.events = events;
        this.notifications = notifications;
        this.lookups = lookups;
        this.units = units;
        this.residents = residents;
    }

    /** What happened when a delivery was logged, so the page can say it plainly. */
    public record LogResult(UUID deliveryId, String unitLabel, int noticesQueued, int noticesSkipped, boolean noResidents) {
    }

    /** One unit's open deliveries and the residents who might collect them. */
    public record UnitDeliveries(UUID unitId, String unitLabel, List<ResidentChoice> residents, List<DeliveryRow> open) {
    }

    /** One delivery with its full history and notices. */
    public record DeliveryDetail(DeliveryRow delivery, List<DeliveryEventRow> events, List<NoticeRow> notices) {
    }

    private record NoticePlan(int queued, int skipped, boolean noResidents) {
    }

    // ---- Logging --------------------------------------------------------------------------------------

    /**
     * Logs a delivery for a unit, records it in the history, and queues a notice for each resident who
     * wants one.
     *
     * @param unitLabel the unit's label as typed; matched ignoring case
     * @param carrierId may be null
     * @throws IllegalArgumentException with a message safe to show, if anything is not acceptable
     */
    @Transactional
    public LogResult log(UUID buildingId, UUID userId, String unitLabel, UUID areaId, UUID itemTypeId, UUID carrierId,
                         String trackingCode, String note) {
        Unit unit = activeUnit(buildingId, unitLabel);
        requireActive(LookupKind.DOOR, buildingId, areaId, "Choose a door.");
        requireActive(LookupKind.ITEM_TYPE, buildingId, itemTypeId, "Choose what was delivered.");
        if (carrierId != null) {
            requireActive(LookupKind.CARRIER, buildingId, carrierId, "Choose a carrier from the list, or none.");
        }
        String code = cleanOptional(trackingCode, MAX_TRACKING, "The tracking code");
        String cleanNote = cleanOptional(note, MAX_NOTE, "The note");

        if (code != null) {
            deliveries.findOpenByTracking(buildingId, code).ifPresent(existing -> {
                throw new IllegalArgumentException(
                        "A delivery with that tracking code is already open for unit " + existing.unitLabel() + ".");
            });
        }
        UUID id;
        try {
            id = deliveries.insert(buildingId, unit.id(), areaId, itemTypeId, carrierId, code, cleanNote, userId);
        } catch (DuplicateKeyException e) {
            // Another person logged the same tracking code a moment ago: the database index caught it.
            throw new IllegalArgumentException("A delivery with that tracking code is already open.", e);
        }
        events.add(buildingId, id, EventType.RECEIVED, userId, null);
        NoticePlan plan = planNotices(buildingId, id, unit.id(), userId);
        return new LogResult(id, unit.label(), plan.queued(), plan.skipped(), plan.noResidents());
    }

    /**
     * Decides, for each active resident of the unit, whether to queue an email notice or skip it, and
     * records the reason either way, so staff can always see who will and will not be told.
     */
    private NoticePlan planNotices(UUID buildingId, UUID deliveryId, UUID unitId, UUID userId) {
        List<Resident> unitResidents = residents.findActiveInUnit(buildingId, unitId);
        if (unitResidents.isEmpty()) {
            events.add(buildingId, deliveryId, EventType.NOTICE_SKIPPED, userId,
                    "No residents are listed for this unit, so nobody will be told.");
            return new NoticePlan(0, 0, true);
        }
        int queued = 0;
        int skipped = 0;
        for (Resident resident : unitResidents) {
            if (resident.noticeChoice() == NoticeChoice.EMAIL && resident.email() != null) {
                notifications.add(buildingId, deliveryId, resident.id(), NoticeStatus.QUEUED, "Email");
                events.add(buildingId, deliveryId, EventType.NOTICE_QUEUED, userId, resident.fullName());
                queued++;
            } else {
                String reason = resident.noticeChoice() == NoticeChoice.NONE ? "chose no notices" : "has no email address";
                notifications.add(buildingId, deliveryId, resident.id(), NoticeStatus.SKIPPED, reason);
                events.add(buildingId, deliveryId, EventType.NOTICE_SKIPPED, userId, resident.fullName() + " " + reason);
                skipped++;
            }
        }
        return new NoticePlan(queued, skipped, false);
    }

    // ---- Handing over ---------------------------------------------------------------------------------

    /**
     * Closes the ticked deliveries for a unit as collected. Either residentId (a resident of that unit) or
     * pickedUpName (someone else) must be given. If any item is no longer open (another person may have
     * just handed it over), nothing is changed and the person is told.
     *
     * @return how many deliveries were handed over
     */
    @Transactional
    public int handOff(UUID buildingId, UUID userId, UUID unitId, List<UUID> deliveryIds, UUID residentId,
                       String pickedUpName, boolean idChecked) {
        if (deliveryIds == null || deliveryIds.isEmpty()) {
            throw new IllegalArgumentException("Tick at least one item to hand over.");
        }
        UUID pickerId = null;
        String typedName = null;
        String who;
        if (residentId != null) {
            Resident resident = residents.findById(buildingId, residentId)
                    .filter(Resident::active)
                    .filter(r -> r.unitId().equals(unitId))
                    .orElseThrow(() -> new IllegalArgumentException("Choose who picked up."));
            pickerId = resident.id();
            who = resident.fullName();
        } else {
            typedName = pickedUpName == null ? "" : pickedUpName.trim();
            if (typedName.isEmpty() || typedName.length() > MAX_NAME) {
                throw new IllegalArgumentException(
                        "Enter the name of the person who picked up (" + MAX_NAME + " characters at most).");
            }
            who = typedName + " (someone else)";
        }
        String details = "Picked up by " + who + (idChecked ? ", ID checked" : "");

        int handedOver = 0;
        for (UUID id : new LinkedHashSet<>(deliveryIds)) {
            DeliveryRow row = findRow(buildingId, id);
            if (!row.unitId().equals(unitId)) {
                throw new IllegalArgumentException("Those items are not all for the same unit.");
            }
            if (deliveries.close(buildingId, id, userId, pickerId, typedName, idChecked) == 0) {
                throw new IllegalArgumentException(
                        "An item was already handed over or is no longer waiting. Check the Desk and try again.");
            }
            events.add(buildingId, id, EventType.HANDED_OFF, userId, details);
            cancelQueuedNotices(buildingId, id, userId, "the delivery was handed over first");
            handedOver++;
        }
        return handedOver;
    }

    // ---- Corrections ----------------------------------------------------------------------------------

    /** Puts a handed-over delivery back on the Desk, for example when it was closed by mistake. */
    @Transactional
    public void reopen(UUID buildingId, UUID userId, UUID deliveryId) {
        DeliveryRow row = findRow(buildingId, deliveryId);
        if (deliveries.reopen(buildingId, deliveryId) == 0) {
            throw new IllegalArgumentException("Only a delivery that was handed over can be reopened.");
        }
        events.add(buildingId, deliveryId, EventType.REOPENED, userId,
                row.pickedUpName() == null ? null : "It had been handed over to " + row.pickedUpName());
    }

    /**
     * Marks a delivery that was entered by mistake as void. A reason is required. The caller must be a
     * manager (SecurityConfig enforces that for the page that calls this).
     */
    @Transactional
    public void voidDelivery(UUID buildingId, UUID userId, UUID deliveryId, String reason) {
        String clean = reason == null ? "" : reason.trim();
        if (clean.isEmpty() || clean.length() > MAX_REASON) {
            throw new IllegalArgumentException("Give a reason (" + MAX_REASON + " characters at most).");
        }
        findRow(buildingId, deliveryId);
        if (deliveries.voidOpen(buildingId, deliveryId) == 0) {
            throw new IllegalArgumentException("Only a delivery that is still waiting can be voided.");
        }
        events.add(buildingId, deliveryId, EventType.VOIDED, userId, clean);
        cancelQueuedNotices(buildingId, deliveryId, userId, "the delivery was voided");
    }

    /** Moves a waiting delivery to a different door. */
    @Transactional
    public void move(UUID buildingId, UUID userId, UUID deliveryId, UUID areaId) {
        DeliveryRow row = findRow(buildingId, deliveryId);
        NamedItem door = lookups.findById(LookupKind.DOOR, buildingId, areaId)
                .filter(NamedItem::active)
                .orElseThrow(() -> new IllegalArgumentException("Choose a door."));
        if (door.name().equalsIgnoreCase(row.areaName())) {
            throw new IllegalArgumentException("It is already at that door.");
        }
        if (deliveries.moveOpen(buildingId, deliveryId, areaId) == 0) {
            throw new IllegalArgumentException("Only a delivery that is still waiting can be moved.");
        }
        events.add(buildingId, deliveryId, EventType.MOVED, userId, row.areaName() + " to " + door.name());
    }

    /**
     * Changes the unit of a waiting delivery (it was logged for the wrong one). Notices to the wrong unit's
     * residents that have not been sent are cancelled, and notices for the right unit are queued.
     */
    @Transactional
    public void changeUnit(UUID buildingId, UUID userId, UUID deliveryId, String newUnitLabel) {
        DeliveryRow row = findRow(buildingId, deliveryId);
        Unit target = activeUnit(buildingId, newUnitLabel);
        if (target.id().equals(row.unitId())) {
            throw new IllegalArgumentException("It is already for that unit.");
        }
        if (deliveries.changeUnitOpen(buildingId, deliveryId, target.id()) == 0) {
            throw new IllegalArgumentException("Only a delivery that is still waiting can change unit.");
        }
        events.add(buildingId, deliveryId, EventType.UNIT_CHANGED, userId, row.unitLabel() + " to " + target.label());
        cancelQueuedNotices(buildingId, deliveryId, userId, "the delivery was moved to unit " + target.label());
        planNotices(buildingId, deliveryId, target.id(), userId);
    }

    private void cancelQueuedNotices(UUID buildingId, UUID deliveryId, UUID userId, String reason) {
        int cancelled = notifications.cancelQueued(buildingId, deliveryId, "Cancelled: " + reason);
        if (cancelled > 0) {
            events.add(buildingId, deliveryId, EventType.NOTICE_CANCELLED, userId,
                    cancelled + (cancelled == 1 ? " notice" : " notices") + " not sent because " + reason);
        }
    }

    // ---- Looking things up ----------------------------------------------------------------------------

    /**
     * The Desk: units with open deliveries, longest-waiting first, with the names of who lives there.
     * Names come from the staff-safe query, so no contact details are involved.
     *
     * @param areaId     only this door, or null for all
     * @param itemTypeId only this item type, or null for all
     * @param query      narrows to units whose label or a resident's name contains this text
     */
    @Transactional(readOnly = true)
    public List<DeskRow> desk(UUID buildingId, UUID areaId, UUID itemTypeId, String query) {
        Map<String, List<String>> namesByUnit = new HashMap<>();
        for (NameRow row : units.findActiveNameRows(buildingId)) {
            List<String> names = namesByUnit.computeIfAbsent(row.unitLabel(), label -> new ArrayList<>());
            if (row.residentName() != null) {
                names.add(row.residentName());
            }
        }
        Map<UUID, List<DeskItem>> itemsByUnit = new HashMap<>();
        for (DeskItem item : deliveries.deskItems(buildingId, areaId, itemTypeId)) {
            itemsByUnit.computeIfAbsent(item.unitId(), id -> new ArrayList<>()).add(item);
        }
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return deliveries.desk(buildingId, areaId, itemTypeId).stream()
                .map(a -> new DeskRow(a.unitId(), a.unitLabel(), namesByUnit.getOrDefault(a.unitLabel(), List.of()),
                        a.openCount(), a.oldestReceivedAt(), itemsByUnit.getOrDefault(a.unitId(), List.of())))
                .filter(row -> needle.isEmpty()
                        || row.unitLabel().toLowerCase(Locale.ROOT).contains(needle)
                        || row.residentNames().stream().anyMatch(n -> n.toLowerCase(Locale.ROOT).contains(needle)))
                .toList();
    }

    /** @throws NotFoundException if the unit is not in this building */
    @Transactional(readOnly = true)
    public UnitDeliveries unitDeliveries(UUID buildingId, UUID unitId) {
        Unit unit = units.findById(buildingId, unitId).orElseThrow(() -> new NotFoundException("No such unit"));
        return new UnitDeliveries(unit.id(), unit.label(), residents.findActiveChoices(buildingId, unitId),
                deliveries.findOpenForUnit(buildingId, unitId));
    }

    /** @throws NotFoundException if the delivery is not in this building */
    @Transactional(readOnly = true)
    public DeliveryDetail detail(UUID buildingId, UUID deliveryId) {
        DeliveryRow row = findRow(buildingId, deliveryId);
        return new DeliveryDetail(row, events.findForDelivery(buildingId, deliveryId),
                notifications.findForDelivery(buildingId, deliveryId));
    }

    /** Every delivery that matches, open or closed, newest first (at most 200). */
    @Transactional(readOnly = true)
    public List<DeliveryRow> history(UUID buildingId, HistoryFilter filter) {
        return deliveries.history(buildingId, filter, HISTORY_LIMIT);
    }

    public Map<NoticeStatus, Integer> noticeCounts(UUID buildingId) {
        return notifications.countByStatus(buildingId);
    }

    // ---- Helpers --------------------------------------------------------------------------------------

    private DeliveryRow findRow(UUID buildingId, UUID deliveryId) {
        return deliveries.findRow(buildingId, deliveryId).orElseThrow(() -> new NotFoundException("No such delivery"));
    }

    private Unit activeUnit(UUID buildingId, String label) {
        String clean = label == null ? "" : label.trim();
        return units.findByLabel(buildingId, clean)
                .filter(Unit::active)
                .orElseThrow(() -> new IllegalArgumentException("There is no active unit with that label."));
    }

    private void requireActive(LookupKind kind, UUID buildingId, UUID id, String message) {
        if (id == null || lookups.findById(kind, buildingId, id).filter(NamedItem::active).isEmpty()) {
            throw new IllegalArgumentException(message);
        }
    }

    private static String cleanOptional(String value, int max, String what) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String clean = value.trim();
        if (clean.length() > max) {
            throw new IllegalArgumentException(what + " is too long (" + max + " characters at most).");
        }
        return clean;
    }
}
