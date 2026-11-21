package com.foyeros.registry;

import java.util.List;

/** One row of the manager registry page: a unit and all of its residents, with contact details. */
public record UnitWithResidents(Unit unit, List<Resident> residents) {
}
