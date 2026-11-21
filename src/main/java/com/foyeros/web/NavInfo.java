package com.foyeros.web;

import java.time.ZoneId;

/**
 * What the navigation bar and the time display need to know about the signed-in person.
 *
 * @param manager    true for managers
 * @param deliveries true for the roles that handle deliveries (staff and managers)
 * @param worker     true for everyone who works in the building (staff, handymen, managers), not residents
 * @param resident   true for residents, who see only their own requests
 * @param current    the link of the bar the page belongs to (see NavSection), so the bar can mark it
 */
public record NavInfo(String userName, String buildingName, boolean manager, boolean deliveries, boolean worker,
                      boolean resident, ZoneId zone, String current) {
}
