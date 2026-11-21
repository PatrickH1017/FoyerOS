package com.foyeros.registry;

import java.util.List;

/** One row of the staff registry page: a unit and the names of its active residents. */
public record UnitListing(String unitLabel, List<String> residentNames) {
}
