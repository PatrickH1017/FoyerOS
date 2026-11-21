package com.foyeros.lookup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.registry.NotFoundException;

/**
 * The rules for doors, item types, carriers and maintenance categories: names are trimmed, 1 to 60
 * characters, and unique within a building ignoring case. Entries are deactivated, never deleted, so old
 * deliveries can still point at them.
 *
 * Doors and item types also have a color from a fixed palette (TagColor). A new one is given the first color
 * of its list's order that the building is not using yet, so the Desk's colors differ without anyone having
 * to choose; the manager can change any of them.
 */
@Service
public class LookupService {

    private static final int MAX_NAME = 60;

    /** The starting lists for a new building. Managers can change them afterwards. */
    public static final List<String> DEFAULT_ITEM_TYPES =
            List.of("Package", "Food", "Flowers", "Envelope", "Medication");
    /** The starting item types' colors (the same ones the V7 migration gave existing buildings). */
    public static final Map<String, TagColor> DEFAULT_ITEM_TYPE_COLORS = Map.of(
            "Package", TagColor.BLUE,
            "Food", TagColor.ORANGE,
            "Flowers", TagColor.PINK,
            "Envelope", TagColor.GREEN,
            "Medication", TagColor.PURPLE);
    public static final List<String> DEFAULT_CARRIERS =
            List.of("UPS", "FedEx", "USPS", "DHL", "Amazon", "Other");

    public static final List<String> DEFAULT_CATEGORIES =
            List.of("Plumbing", "Electrical", "Heating and cooling", "Appliance", "Locks and keys", "Pests",
                    "Walls, paint and floors", "Other");

    private final LookupRepository lookups;

    public LookupService(LookupRepository lookups) {
        this.lookups = lookups;
    }

    /** Every entry, active or not, for the manager's page. */
    public List<NamedItem> list(LookupKind kind, UUID buildingId) {
        return lookups.findAll(kind, buildingId);
    }

    /** Only the entries that can be chosen on a new delivery. */
    public List<NamedItem> listActive(LookupKind kind, UUID buildingId) {
        return lookups.findAll(kind, buildingId).stream().filter(NamedItem::active).toList();
    }

    /** @throws IllegalArgumentException with a message safe to show, if the name is not acceptable */
    public NamedItem add(LookupKind kind, UUID buildingId, String name) {
        String clean = cleanName(kind, name);
        try {
            return lookups.create(kind, buildingId, clean, nextColor(kind, buildingId));
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException(duplicateMessage(kind), e);
        }
    }

    /** @throws NotFoundException if the entry is not in this building */
    public NamedItem rename(LookupKind kind, UUID buildingId, UUID id, String name) {
        String clean = cleanName(kind, name);
        int changed;
        try {
            changed = lookups.rename(kind, buildingId, id, clean);
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException(duplicateMessage(kind), e);
        }
        if (changed == 0) {
            throw new NotFoundException("No such " + kind.singular());
        }
        return lookups.findById(kind, buildingId, id).orElseThrow();
    }

    /**
     * Changes a door's or item type's color.
     *
     * @throws IllegalArgumentException with a message safe to show, if the color is not in the palette
     * @throws NotFoundException        if the list has no colors, or the entry is not in this building
     */
    public NamedItem setColor(LookupKind kind, UUID buildingId, UUID id, String color) {
        if (!kind.hasColor()) {
            throw new NotFoundException("No such list");
        }
        TagColor chosen = TagColor.parse(color);
        if (lookups.setColor(kind, buildingId, id, chosen) == 0) {
            throw new NotFoundException("No such " + kind.singular());
        }
        return lookups.findById(kind, buildingId, id).orElseThrow();
    }

    /**
     * Moves an entry one place up or down the building's list. Staff see the list in this order everywhere: the
     * buttons on Log a delivery, the drop-downs, and the doors and item types on the Desk. Moving the first entry
     * up or the last one down changes nothing. Afterwards every entry is numbered 1, 2, 3 and so on, so the order
     * is always written down explicitly, even where older positions were tied.
     *
     * @param direction "up" or "down"
     * @throws IllegalArgumentException with a message safe to show, if the direction is neither
     * @throws NotFoundException        if the entry is not in this building
     */
    @Transactional
    public void move(LookupKind kind, UUID buildingId, UUID id, String direction) {
        String wanted = direction == null ? "" : direction.trim().toLowerCase(Locale.ROOT);
        int step = switch (wanted) {
            case "up" -> -1;
            case "down" -> 1;
            default -> throw new IllegalArgumentException("Choose up or down.");
        };
        List<NamedItem> order = new ArrayList<>(lookups.findAll(kind, buildingId));
        int from = -1;
        for (int i = 0; i < order.size(); i++) {
            if (order.get(i).id().equals(id)) {
                from = i;
            }
        }
        if (from < 0) {
            throw new NotFoundException("No such " + kind.singular());
        }
        int to = from + step;
        if (to >= 0 && to < order.size()) {
            Collections.swap(order, from, to);
        }
        for (int i = 0; i < order.size(); i++) {
            lookups.setPosition(kind, buildingId, order.get(i).id(), i + 1);
        }
    }

    /** @throws NotFoundException if the entry is not in this building */
    public NamedItem setActive(LookupKind kind, UUID buildingId, UUID id, boolean active) {
        if (lookups.setActive(kind, buildingId, id, active) == 0) {
            throw new NotFoundException("No such " + kind.singular());
        }
        return lookups.findById(kind, buildingId, id).orElseThrow();
    }

    /** Adds the starting item types, carriers and maintenance categories to a new building. Doors are left for the manager. */
    public void seedDefaults(UUID buildingId) {
        DEFAULT_ITEM_TYPES.forEach(name -> lookups.create(LookupKind.ITEM_TYPE, buildingId, name,
                DEFAULT_ITEM_TYPE_COLORS.get(name)));
        DEFAULT_CARRIERS.forEach(name -> lookups.create(LookupKind.CARRIER, buildingId, name, null));
        DEFAULT_CATEGORIES.forEach(name -> lookups.create(LookupKind.MAINTENANCE_CATEGORY, buildingId, name, null));
    }

    /**
     * The color a new entry gets: the first in the list's order that no entry in this building (active or
     * not) uses yet, or, once every color is taken, the next one round the order again. Null for a list that
     * has no colors.
     */
    private TagColor nextColor(LookupKind kind, UUID buildingId) {
        if (!kind.hasColor()) {
            return null;
        }
        List<NamedItem> existing = lookups.findAll(kind, buildingId);
        Set<String> used = new HashSet<>();
        existing.forEach(item -> used.add(item.color()));
        return kind.colorOrder().stream()
                .filter(color -> !used.contains(color.value()))
                .findFirst()
                .orElse(kind.colorOrder().get(existing.size() % kind.colorOrder().size()));
    }

    private static String cleanName(LookupKind kind, String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.length() > MAX_NAME) {
            throw new IllegalArgumentException(
                    "A " + kind.singular() + " name is required (" + MAX_NAME + " characters at most).");
        }
        return clean;
    }

    private static String duplicateMessage(LookupKind kind) {
        return "A " + kind.singular() + " with that name already exists.";
    }
}
