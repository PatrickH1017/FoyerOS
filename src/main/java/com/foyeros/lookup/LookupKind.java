package com.foyeros.lookup;

import java.util.Arrays;
import java.util.List;

import com.foyeros.registry.NotFoundException;

/**
 * The lists a building defines for itself. They all work the same way (a name, active or not), so one set of
 * code handles them. Doors and item types also carry a color. The table names here are fixed text written in
 * this file, never typed by a person, which is why they are safe to put into SQL.
 *
 * @param slug       the word used in the page address, for example /manager/lists/doors
 * @param title      the page heading
 * @param table      the database table
 * @param singular   the word used in messages ("A door with that name already exists.")
 * @param colorOrder the colors a new entry is given, in turn, taking the first one not yet used in the
 *                   building; empty for a list that has no colors
 */
public enum LookupKind {

    // The first two doors (most buildings have a front and a back door) get teal and gold, which none of the
    // starting item types uses. Past that a door may share a color with an item type; a door's tag is
    // outlined and an item type's is solid, so they still look different.
    DOOR("doors", "Doors", "area", "door",
            List.of(TagColor.TEAL, TagColor.GOLD, TagColor.GREEN, TagColor.PURPLE, TagColor.BLUE, TagColor.ORANGE,
                    TagColor.PINK, TagColor.GRAY)),
    ITEM_TYPE("item-types", "Item types", "item_type", "item type",
            List.of(TagColor.BLUE, TagColor.ORANGE, TagColor.PINK, TagColor.GREEN, TagColor.PURPLE, TagColor.TEAL,
                    TagColor.GOLD, TagColor.GRAY)),
    CARRIER("carriers", "Carriers", "carrier", "carrier", List.of()),
    MAINTENANCE_CATEGORY("categories", "Maintenance categories", "maintenance_category", "category", List.of());

    private final String slug;
    private final String title;
    private final String table;
    private final String singular;
    private final List<TagColor> colorOrder;

    LookupKind(String slug, String title, String table, String singular, List<TagColor> colorOrder) {
        this.slug = slug;
        this.title = title;
        this.table = table;
        this.singular = singular;
        this.colorOrder = colorOrder;
    }

    public String slug() {
        return slug;
    }

    public String title() {
        return title;
    }

    public String table() {
        return table;
    }

    public String singular() {
        return singular;
    }

    /** True for doors and item types, which carry a color. */
    public boolean hasColor() {
        return !colorOrder.isEmpty();
    }

    public List<TagColor> colorOrder() {
        return colorOrder;
    }

    /** @throws NotFoundException if the address names a list that does not exist */
    public static LookupKind fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(kind -> kind.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("No such list"));
    }
}
