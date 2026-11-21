package com.foyeros.maintenance;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupRepository;
import com.foyeros.lookup.NamedItem;
import com.foyeros.registry.NotFoundException;
import com.foyeros.registry.Resident;
import com.foyeros.registry.ResidentRepository;
import com.foyeros.registry.Unit;
import com.foyeros.registry.UnitRepository;
import com.foyeros.user.Role;

/**
 * All the rules for maintenance requests: who may file one, see one, change its status, assign it and write
 * on it. Every method takes the building id and an Actor built from the signed-in person, and every database
 * call is limited to that building.
 *
 * Who may do what:
 *   - A resident files requests for their own unit, sees only that unit's requests made since their account
 *     was created, writes notes the building staff can see, and can cancel a request nobody has started.
 *   - Staff (the desk) enter requests on a unit's behalf or for a common area, see every request, and write
 *     notes (kept internal unless they tick "show to resident").
 *   - A handyman does what staff do, and also changes the status and takes a request for themselves.
 *   - A manager does everything, including assigning any handyman or manager.
 *
 * Every change adds a line to the request's history in the same transaction, so a change can never happen
 * without being recorded. A resident is never shown who a request is assigned to or which staff member did
 * something; they see what happened, not who.
 */
@Service
public class MaintenanceService {

    private static final int MAX_TITLE = 100;
    private static final int MAX_DESCRIPTION = 2000;
    private static final int MAX_PLACE = 100;
    private static final int MAX_NOTE = 1000;
    /** A guard against one request being flooded with notes. */
    private static final int MAX_EVENTS = 200;
    private static final int LIST_LIMIT = 200;

    private final MaintenanceRepository requests;
    private final LookupRepository lookups;
    private final UnitRepository units;
    private final ResidentRepository residents;

    public MaintenanceService(MaintenanceRepository requests, LookupRepository lookups, UnitRepository units,
                              ResidentRepository residents) {
        this.requests = requests;
        this.lookups = lookups;
        this.units = units;
        this.residents = residents;
    }

    /** A request as a worker sees it, with what they can do next. */
    public record WorkerDetail(RequestRow request, List<RequestEventRow> events, List<RequestStatus> nextStatuses,
                               List<Assignee> assignees, boolean canAssign) {
    }

    /** A request as a resident sees it: no assignee, no staff names, only the history they may see. */
    public record ResidentDetail(RequestRow request, List<RequestEventRow> events, boolean canCancel) {
    }

    /** Which unit a resident may see, and from when. */
    private record Scope(UUID unitId, OffsetDateTime since) {
    }

    // ---- Filing -----------------------------------------------------------------------------------------

    /** A resident files a request for their own unit. */
    @Transactional
    public UUID createForResident(UUID buildingId, Actor actor, UUID categoryId, Urgency urgency, String title,
                                  String description, boolean okToEnter) {
        requireRole(actor, Role.RESIDENT);
        Scope scope = scopeOf(buildingId, actor);
        return create(buildingId, actor, scope.unitId(), null, actor.residentId(), categoryId, urgency, title,
                description, okToEnter, "Entered by the resident");
    }

    /**
     * Staff, a handyman or a manager enters a request. Give unitLabel for a request about a unit (matched
     * ignoring case), or leave it blank and give a place for a common area ("Lobby", "Boiler room").
     */
    @Transactional
    public UUID createOnBehalf(UUID buildingId, Actor actor, String unitLabel, String place, UUID categoryId,
                               Urgency urgency, String title, String description, boolean okToEnter) {
        requireWorker(actor);
        String cleanLabel = unitLabel == null ? "" : unitLabel.trim();
        UUID unitId = null;
        String cleanPlace = null;
        String how;
        if (!cleanLabel.isEmpty()) {
            Unit unit = units.findByLabel(buildingId, cleanLabel).filter(Unit::active)
                    .orElseThrow(() -> new IllegalArgumentException("There is no active unit with that label."));
            unitId = unit.id();
            how = "Entered by the desk for the unit";
        } else {
            cleanPlace = cleanRequired(place, MAX_PLACE, "Enter a unit, or the place in the building");
            how = "Entered by the desk for " + cleanPlace;
        }
        return create(buildingId, actor, unitId, cleanPlace, null, categoryId, urgency, title, description, okToEnter, how);
    }

    private UUID create(UUID buildingId, Actor actor, UUID unitId, String place, UUID requestedByResidentId,
                        UUID categoryId, Urgency urgency, String title, String description, boolean okToEnter,
                        String how) {
        requireActiveCategory(buildingId, categoryId);
        if (urgency == null) {
            throw new IllegalArgumentException("Choose how urgent it is.");
        }
        String cleanTitle = cleanRequired(title, MAX_TITLE, "Describe the problem in a few words");
        String cleanDescription = cleanOptional(description, MAX_DESCRIPTION, "The details");
        UUID id = requests.insert(buildingId, unitId, place, categoryId, urgency, cleanTitle, cleanDescription,
                okToEnter, requestedByResidentId, actor.userId());
        requests.addEvent(buildingId, id, MaintenanceEventType.CREATED, actor.userId(),
                how + ", urgency " + urgency.label().toLowerCase(), true);
        return id;
    }

    // ---- Looking (workers) ------------------------------------------------------------------------------

    /** Every request that matches, for staff, handymen and managers. */
    @Transactional(readOnly = true)
    public List<RequestRow> list(UUID buildingId, Actor actor, RequestFilter filter) {
        requireWorker(actor);
        return requests.search(buildingId, filter, LIST_LIMIT);
    }

    /** @throws NotFoundException if the request is not in this building */
    @Transactional(readOnly = true)
    public WorkerDetail detail(UUID buildingId, Actor actor, UUID requestId) {
        requireWorker(actor);
        RequestRow row = findRow(buildingId, requestId);
        List<RequestStatus> next = canChangeStatus(actor)
                ? Arrays.stream(RequestStatus.values()).filter(s -> row.status().canMoveTo(s)).toList()
                : List.of();
        boolean canAssign = actor.role() == Role.MANAGER || actor.role() == Role.HANDYMAN;
        return new WorkerDetail(row, requests.events(buildingId, requestId, false), next,
                canAssign ? assignableBy(buildingId, actor) : List.of(), canAssign);
    }

    // ---- Looking (residents) ----------------------------------------------------------------------------

    /** The requests for the resident's own unit, made since their account was created. */
    @Transactional(readOnly = true)
    public List<RequestRow> listForResident(UUID buildingId, Actor actor) {
        requireRole(actor, Role.RESIDENT);
        Scope scope = scopeOf(buildingId, actor);
        return requests.forUnit(buildingId, scope.unitId(), scope.since()).stream().map(MaintenanceService::forResident).toList();
    }

    /**
     * @throws NotFoundException if the request is not in the resident's unit, is older than their account, or
     *                           is in another building. These all look the same to the resident.
     */
    @Transactional(readOnly = true)
    public ResidentDetail detailForResident(UUID buildingId, Actor actor, UUID requestId) {
        requireRole(actor, Role.RESIDENT);
        RequestRow row = residentRow(buildingId, actor, requestId);
        List<RequestEventRow> events = requests.events(buildingId, requestId, true).stream()
                .map(e -> e.type() == MaintenanceEventType.COMMENT ? e
                        : new RequestEventRow(e.seq(), e.type(), e.at(), null, e.details(), e.residentVisible()))
                .toList();
        return new ResidentDetail(forResident(row), events, row.status() == RequestStatus.NEW);
    }

    // ---- Changing ---------------------------------------------------------------------------------------

    /** A handyman or manager moves a request to a new status. */
    @Transactional
    public void changeStatus(UUID buildingId, Actor actor, UUID requestId, RequestStatus to) {
        if (!canChangeStatus(actor)) {
            throw new AccessDeniedException("Only a handyman or manager can change a request's status.");
        }
        RequestRow row = findRow(buildingId, requestId);
        applyStatus(buildingId, actor, row, to, "");
    }

    /** A resident cancels their own request, but only while nobody has started on it. */
    @Transactional
    public void cancelOwn(UUID buildingId, Actor actor, UUID requestId) {
        requireRole(actor, Role.RESIDENT);
        RequestRow row = residentRow(buildingId, actor, requestId);
        if (row.status() != RequestStatus.NEW) {
            throw new IllegalArgumentException(
                    "Work has started on this request, so it cannot be cancelled here. Please phone the desk.");
        }
        applyStatus(buildingId, actor, row, RequestStatus.CANCELLED, " by the resident");
    }

    private void applyStatus(UUID buildingId, Actor actor, RequestRow row, RequestStatus to, String suffix) {
        if (!row.status().canMoveTo(to)) {
            throw new IllegalArgumentException(
                    "A request that is " + row.status().label().toLowerCase() + " cannot be changed to " + to.label().toLowerCase() + ".");
        }
        if (requests.updateStatus(buildingId, row.id(), row.status(), to) == 0) {
            throw new IllegalArgumentException("Someone else just changed this request. Reload the page and look again.");
        }
        requests.addEvent(buildingId, row.id(), MaintenanceEventType.STATUS_CHANGED, actor.userId(),
                row.status().label() + " to " + to.label().toLowerCase() + suffix, true);
    }

    /**
     * Assigns a request, or unassigns it when assigneeId is null. A manager may assign any active handyman or
     * manager. A handyman may only take a request for themselves or put back one that is theirs.
     */
    @Transactional
    public void assign(UUID buildingId, Actor actor, UUID requestId, UUID assigneeId) {
        if (actor.role() != Role.MANAGER && actor.role() != Role.HANDYMAN) {
            throw new AccessDeniedException("Only a handyman or manager can assign a request.");
        }
        RequestRow row = findRow(buildingId, requestId);
        if (!row.status().isOpen()) {
            throw new IllegalArgumentException("Only a request that is still open can be assigned.");
        }
        String details;
        if (assigneeId == null) {
            if (actor.role() == Role.HANDYMAN && !actor.userId().equals(row.assignedToId())) {
                throw new AccessDeniedException("A handyman can only unassign a request that is theirs.");
            }
            if (row.assignedToId() == null) {
                throw new IllegalArgumentException("Nobody is assigned to this request.");
            }
            details = "Unassigned from " + row.assignedToName();
        } else {
            if (actor.role() == Role.HANDYMAN && !actor.userId().equals(assigneeId)) {
                throw new AccessDeniedException("A handyman can only assign a request to themselves.");
            }
            Assignee assignee = requests.assignees(buildingId).stream()
                    .filter(a -> a.id().equals(assigneeId))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Choose an active handyman or manager."));
            if (assignee.id().equals(row.assignedToId())) {
                throw new IllegalArgumentException("It is already assigned to " + assignee.name() + ".");
            }
            details = "Assigned to " + assignee.name();
        }
        if (requests.assign(buildingId, requestId, assigneeId) == 0) {
            throw new NotFoundException("No such request");
        }
        requests.addEvent(buildingId, requestId, MaintenanceEventType.ASSIGNED, actor.userId(), details, false);
    }

    // ---- Notes ------------------------------------------------------------------------------------------

    /**
     * A worker adds a note. It stays internal unless visibleToResident is true.
     */
    @Transactional
    public void commentAsWorker(UUID buildingId, Actor actor, UUID requestId, String text, boolean visibleToResident) {
        requireWorker(actor);
        RequestRow row = findRow(buildingId, requestId);
        addNote(buildingId, actor, row.id(), text, visibleToResident);
    }

    /** A resident adds a note to a request in their own unit. The building staff can see it. */
    @Transactional
    public void commentAsResident(UUID buildingId, Actor actor, UUID requestId, String text) {
        requireRole(actor, Role.RESIDENT);
        RequestRow row = residentRow(buildingId, actor, requestId);
        if (row.status() == RequestStatus.CANCELLED) {
            throw new IllegalArgumentException("This request was cancelled. Please file a new one.");
        }
        addNote(buildingId, actor, row.id(), text, true);
    }

    private void addNote(UUID buildingId, Actor actor, UUID requestId, String text, boolean visible) {
        String clean = cleanRequired(text, MAX_NOTE, "Write a note");
        if (requests.events(buildingId, requestId, false).size() >= MAX_EVENTS) {
            throw new IllegalArgumentException("This request has too many notes. Please phone the desk.");
        }
        requests.addEvent(buildingId, requestId, MaintenanceEventType.COMMENT, actor.userId(), clean, visible);
    }

    // ---- Helpers ----------------------------------------------------------------------------------------

    private static boolean canChangeStatus(Actor actor) {
        return actor.role() == Role.HANDYMAN || actor.role() == Role.MANAGER;
    }

    private List<Assignee> assignableBy(UUID buildingId, Actor actor) {
        List<Assignee> all = requests.assignees(buildingId);
        return actor.role() == Role.MANAGER
                ? all
                : all.stream().filter(a -> a.id().equals(actor.userId())).toList();
    }

    private RequestRow findRow(UUID buildingId, UUID requestId) {
        return requests.findRow(buildingId, requestId).orElseThrow(() -> new NotFoundException("No such request"));
    }

    /**
     * The request, only if the resident is allowed to see it: in their unit and made since their account was
     * created. Anything else, including another building's request, is "not found".
     */
    private RequestRow residentRow(UUID buildingId, Actor actor, UUID requestId) {
        Scope scope = scopeOf(buildingId, actor);
        RequestRow row = findRow(buildingId, requestId);
        if (row.unitId() == null || !row.unitId().equals(scope.unitId()) || row.createdAt().isBefore(scope.since())) {
            throw new NotFoundException("No such request");
        }
        return row;
    }

    /**
     * Works out which unit this resident may see. The unit comes from the registry record, never from the
     * request. A resident who has been deactivated (moved out) sees nothing.
     */
    private Scope scopeOf(UUID buildingId, Actor actor) {
        if (actor.residentId() == null) {
            throw new AccessDeniedException("This account is not linked to a resident.");
        }
        Resident resident = residents.findById(buildingId, actor.residentId())
                .filter(Resident::active)
                .orElseThrow(() -> new NotFoundException("No such resident"));
        OffsetDateTime since = requests.accountCreatedAt(buildingId, actor.userId())
                .orElseThrow(() -> new NotFoundException("No such account"));
        return new Scope(resident.unitId(), since);
    }

    /** What a resident is shown: no assignee, no staff name. */
    private static RequestRow forResident(RequestRow r) {
        return new RequestRow(r.id(), r.unitId(), r.unitLabel(), r.place(), r.categoryName(), r.urgency(), r.title(),
                r.description(), r.okToEnter(), r.status(), r.createdAt(), r.completedAt(), r.requestedByName(), null,
                null, null);
    }

    private void requireActiveCategory(UUID buildingId, UUID categoryId) {
        if (categoryId == null
                || lookups.findById(LookupKind.MAINTENANCE_CATEGORY, buildingId, categoryId).filter(NamedItem::active).isEmpty()) {
            throw new IllegalArgumentException("Choose what kind of problem it is.");
        }
    }

    private static void requireWorker(Actor actor) {
        if (!actor.isWorker()) {
            throw new AccessDeniedException("Only the building's staff can do that.");
        }
    }

    private static void requireRole(Actor actor, Role role) {
        if (actor.role() != role) {
            throw new AccessDeniedException("That is not available to your account.");
        }
    }

    private static String cleanRequired(String value, int max, String message) {
        String clean = value == null ? "" : value.trim();
        if (clean.isEmpty() || clean.length() > max) {
            throw new IllegalArgumentException(message + " (" + max + " characters at most).");
        }
        return clean;
    }

    private static String cleanOptional(String value, int max, String what) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String clean = value.trim();
        if (clean.length() > max) {
            throw new IllegalArgumentException(what + " are too long (" + max + " characters at most).");
        }
        return clean;
    }
}
