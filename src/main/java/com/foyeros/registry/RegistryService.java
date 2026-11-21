package com.foyeros.registry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.delivery.DeliveryRepository;
import com.foyeros.user.AccountEventRepository;
import com.foyeros.user.AccountEventType;
import com.foyeros.user.EmailAddress;
import com.foyeros.user.UserRepository;

/**
 * The rules for units and residents. Every method takes the building id of the person asking, and
 * every database call is limited to it, so nobody can see or change another building's registry.
 *
 * Listings are loaded for the whole building and searched in Java. That is simple and fine for
 * the few hundred units one building has; it would need changing for thousands.
 */
@Service
public class RegistryService {

    private static final int MAX_LABEL = 20;
    private static final int MAX_NAME = 200;
    private static final int MAX_PHONE = 40;
    private static final Pattern CONTROL_CHARACTERS = Pattern.compile("\\p{Cntrl}");

    private final UnitRepository units;
    private final ResidentRepository residents;
    private final DeliveryRepository deliveries;

    private final UserRepository users;
    private final AccountEventRepository accountEvents;

    public RegistryService(UnitRepository units, ResidentRepository residents, DeliveryRepository deliveries,
                           UserRepository users, AccountEventRepository accountEvents) {
        this.units = units;
        this.residents = residents;
        this.deliveries = deliveries;
        this.users = users;
        this.accountEvents = accountEvents;
    }

    // ---- What staff may see: unit labels and resident names only ---------------------------------

    /** Active units with the names of their active residents, in natural unit order. */
    public List<UnitListing> staffListing(UUID buildingId, String query) {
        Map<String, List<String>> byUnit = new LinkedHashMap<>();
        for (NameRow row : units.findActiveNameRows(buildingId)) {
            List<String> names = byUnit.computeIfAbsent(row.unitLabel(), label -> new ArrayList<>());
            if (row.residentName() != null) {
                names.add(row.residentName());
            }
        }
        String needle = normalizeQuery(query);
        return byUnit.entrySet().stream()
                .filter(entry -> needle.isEmpty()
                        || contains(entry.getKey(), needle)
                        || entry.getValue().stream().anyMatch(name -> contains(name, needle)))
                .sorted((a, b) -> NaturalOrder.INSTANCE.compare(a.getKey(), b.getKey()))
                .map(entry -> new UnitListing(entry.getKey(), List.copyOf(entry.getValue())))
                .toList();
    }

    /**
     * One active unit by its label (ignoring case) with its residents' names, or empty if there is no such
     * active unit. Names only, like the rest of the staff view.
     */
    public Optional<UnitListing> staffUnit(UUID buildingId, String label) {
        return units.findByLabel(buildingId, label == null ? "" : label.trim())
                .filter(Unit::active)
                .map(unit -> new UnitListing(unit.label(),
                        residents.findActiveChoices(buildingId, unit.id()).stream().map(ResidentChoice::fullName).toList()));
    }

    // ---- What managers may see: everything, including contact details --------------------------

    /** Every unit (active or not) with all of its residents, in natural unit order. */
    public List<UnitWithResidents> managerListing(UUID buildingId, String query) {
        Map<UUID, List<Resident>> residentsByUnit = new LinkedHashMap<>();
        for (Resident resident : residents.findAll(buildingId)) {
            residentsByUnit.computeIfAbsent(resident.unitId(), id -> new ArrayList<>()).add(resident);
        }
        String needle = normalizeQuery(query);
        return units.findAll(buildingId).stream()
                .map(unit -> new UnitWithResidents(unit, residentsByUnit.getOrDefault(unit.id(), List.of())))
                .filter(entry -> needle.isEmpty()
                        || contains(entry.unit().label(), needle)
                        || entry.residents().stream().anyMatch(r -> contains(r.fullName(), needle)))
                .sorted((a, b) -> NaturalOrder.INSTANCE.compare(a.unit().label(), b.unit().label()))
                .toList();
    }

    /** @throws NotFoundException if the unit is not in this building */
    public UnitWithResidents unitDetail(UUID buildingId, UUID unitId) {
        Unit unit = findUnit(buildingId, unitId);
        List<Resident> unitResidents = residents.findAll(buildingId).stream()
                .filter(resident -> resident.unitId().equals(unitId))
                .toList();
        return new UnitWithResidents(unit, unitResidents);
    }

    /** @throws IllegalArgumentException with a message safe to show, if the label is not acceptable */
    public Unit addUnit(UUID buildingId, String label) {
        String clean = label == null ? "" : label.trim();
        if (clean.isEmpty() || clean.length() > MAX_LABEL || CONTROL_CHARACTERS.matcher(clean).find()) {
            throw new IllegalArgumentException("A unit label is required (" + MAX_LABEL + " characters at most).");
        }
        try {
            return units.create(buildingId, clean);
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("A unit with that label already exists.", e);
        }
    }

    /** A unit that still has active residents cannot be deactivated: deactivate the residents first. */
    @Transactional
    public Unit deactivateUnit(UUID buildingId, UUID unitId) {
        findUnit(buildingId, unitId);
        if (residents.countActiveInUnit(buildingId, unitId) > 0) {
            throw new IllegalArgumentException("This unit still has active residents. Deactivate them first.");
        }
        if (deliveries.countOpenInUnit(buildingId, unitId) > 0) {
            throw new IllegalArgumentException("This unit still has deliveries waiting. Hand them over or void them first.");
        }
        units.setActive(buildingId, unitId, false);
        return findUnit(buildingId, unitId);
    }

    public Unit reactivateUnit(UUID buildingId, UUID unitId) {
        findUnit(buildingId, unitId);
        units.setActive(buildingId, unitId, true);
        return findUnit(buildingId, unitId);
    }

    public Resident residentDetail(UUID buildingId, UUID residentId) {
        return findResident(buildingId, residentId);
    }

    /**
     * @param noticeChoice "EMAIL" or "NONE"
     * @throws IllegalArgumentException with a message safe to show, if anything is not acceptable
     * @throws NotFoundException        if the unit is not in this building
     */
    public Resident addResident(UUID buildingId, UUID unitId, String fullName, String email, String phone,
                                String noticeChoice) {
        Unit unit = findUnit(buildingId, unitId);
        if (!unit.active()) {
            throw new IllegalArgumentException("That unit is not active. Reactivate it first.");
        }
        CleanResident clean = clean(fullName, email, phone, noticeChoice);
        return residents.create(buildingId, unitId, clean.fullName(), clean.email(), clean.phone(), clean.choice());
    }

    public Resident updateResident(UUID buildingId, UUID residentId, String fullName, String email, String phone,
                                   String noticeChoice) {
        findResident(buildingId, residentId);
        CleanResident clean = clean(fullName, email, phone, noticeChoice);
        residents.update(buildingId, residentId, clean.fullName(), clean.email(), clean.phone(), clean.choice());
        return findResident(buildingId, residentId);
    }

    /**
     * Marks a resident as moved out. If they have a sign-in account it is switched off too, in the same
     * transaction, so a person who has moved out cannot keep using the system. (The check on every request
     * then signs them out immediately.) Reactivating the resident later does NOT bring the account back:
     * the manager must reactivate it, which gives a fresh temporary password.
     *
     * @param actorId the manager doing it, recorded in the account history
     */
    @Transactional
    public Resident deactivateResident(UUID buildingId, UUID actorId, UUID residentId) {
        findResident(buildingId, residentId);
        residents.setActive(buildingId, residentId, false);
        users.deactivateResidentAccount(buildingId, residentId)
                .ifPresent(accountId -> accountEvents.add(buildingId, accountId, AccountEventType.DEACTIVATED, actorId));
        return findResident(buildingId, residentId);
    }

    /** A resident cannot be reactivated into a unit that is itself inactive. */
    @Transactional
    public Resident reactivateResident(UUID buildingId, UUID residentId) {
        Resident resident = findResident(buildingId, residentId);
        if (!findUnit(buildingId, resident.unitId()).active()) {
            throw new IllegalArgumentException("Reactivate the unit first.");
        }
        residents.setActive(buildingId, residentId, true);
        return findResident(buildingId, residentId);
    }

    // ---- Helpers ----------------------------------------------------------------------------------

    private Unit findUnit(UUID buildingId, UUID unitId) {
        return units.findById(buildingId, unitId).orElseThrow(() -> new NotFoundException("No such unit"));
    }

    private Resident findResident(UUID buildingId, UUID residentId) {
        return residents.findById(buildingId, residentId).orElseThrow(() -> new NotFoundException("No such resident"));
    }

    private record CleanResident(String fullName, String email, String phone, NoticeChoice choice) {
    }

    private static CleanResident clean(String fullName, String email, String phone, String noticeChoice) {
        String name = fullName == null ? "" : fullName.trim();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw new IllegalArgumentException("A name is required (" + MAX_NAME + " characters at most).");
        }
        String cleanEmail = EmailAddress.normalizeOptional(email);
        String cleanPhone = phone == null || phone.isBlank() ? null : phone.trim();
        if (cleanPhone != null && cleanPhone.length() > MAX_PHONE) {
            throw new IllegalArgumentException("The phone number is too long (" + MAX_PHONE + " characters at most).");
        }
        NoticeChoice choice;
        try {
            choice = NoticeChoice.valueOf(noticeChoice == null ? "" : noticeChoice.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Choose how this resident is notified.", e);
        }
        if (choice == NoticeChoice.EMAIL && cleanEmail == null) {
            throw new IllegalArgumentException("A resident who gets email notices needs an email address.");
        }
        return new CleanResident(name, cleanEmail, cleanPhone, choice);
    }

    private static String normalizeQuery(String query) {
        return query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean contains(String text, String lowerCaseNeedle) {
        return text.toLowerCase(Locale.ROOT).contains(lowerCaseNeedle);
    }
}
