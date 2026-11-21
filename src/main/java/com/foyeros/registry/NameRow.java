package com.foyeros.registry;

/**
 * What staff are allowed to see: a unit label and a resident's name. It deliberately has no email or
 * phone field, and the query behind it never selects those columns, so a staff page cannot show
 * contact details even by mistake. residentName is null for a unit with no active residents.
 */
public record NameRow(String unitLabel, String residentName) {
}
