package com.foyeros.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.registry.NotFoundException;
import com.foyeros.registry.RegistryService;
import com.foyeros.registry.Resident;
import com.foyeros.testsupport.ResidentLogins;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserRepository;
import com.foyeros.user.UserService;

/**
 * The maintenance rules against the real local database: who may file, see, change, assign and write on a
 * request, that residents see only their own unit and never staff names or internal notes, and that one
 * building can never reach another's requests. Each test's changes are rolled back.
 *
 * Building A is the building under test. Building B exists only to prove it cannot be reached from A.
 * Inside one test the database clock stands still (now() is the start of the transaction), so tests that
 * depend on "older" or "newer" set created_at by hand.
 */
@SpringBootTest
@Transactional
class MaintenanceServiceTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired private MaintenanceService maintenance;
    @Autowired private MaintenanceRepository requests;
    @Autowired private UserService users;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder encoder;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;
    @Autowired private LookupService lookups;
    @Autowired private JdbcClient jdbc;

    private UUID buildingA;
    private UUID buildingB;
    private UUID plumbing;
    private UUID electrical;
    private UUID categoryB;
    private UUID unit5D;
    private UUID unit6E;
    private Resident raeRecord;

    private Actor manager;
    private Actor staff;
    private Actor handyman;
    private Actor otherHandyman;
    private Actor rae;      // resident of 5D
    private Actor ron;      // resident of 6E
    private Actor managerB;
    private Actor bob;      // resident of building B

    private AppUser handymanUser;
    private AppUser otherHandymanUser;

    private static Actor actor(AppUser user) {
        return new Actor(user.id(), user.role(), user.residentId());
    }

    private Actor resident(UUID building, UUID unit, String name, String email) {
        Resident record = registry.addResident(building, unit, name, email, "", "EMAIL");
        return actor(ResidentLogins.create(users, userRepository, encoder, building, record.id(), name, email, PASSWORD));
    }

    @BeforeEach
    void createTwoBuildingsWithPeople() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
        plumbing = lookups.add(LookupKind.MAINTENANCE_CATEGORY, buildingA, "Plumbing").id();
        electrical = lookups.add(LookupKind.MAINTENANCE_CATEGORY, buildingA, "Electrical").id();
        categoryB = lookups.add(LookupKind.MAINTENANCE_CATEGORY, buildingB, "Plumbing").id();

        manager = actor(users.createUser(buildingA, "Mia Manager", "mia@example.com", PASSWORD, Role.MANAGER));
        staff = actor(users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF));
        handymanUser = users.createUser(buildingA, "Hal Handyman", "hal@example.com", PASSWORD, Role.HANDYMAN);
        handyman = actor(handymanUser);
        otherHandymanUser = users.createUser(buildingA, "Hank Handyman", "hank@example.com", PASSWORD, Role.HANDYMAN);
        otherHandyman = actor(otherHandymanUser);
        managerB = actor(users.createUser(buildingB, "Max Manager", "max@example.com", PASSWORD, Role.MANAGER));

        unit5D = registry.addUnit(buildingA, "5D").id();
        unit6E = registry.addUnit(buildingA, "6E").id();
        raeRecord = registry.addResident(buildingA, unit5D, "Rae Resident", "rae@example.com", "", "EMAIL");
        rae = actor(ResidentLogins.create(users, userRepository, encoder, buildingA, raeRecord.id(),
                "Rae Resident", "rae@example.com", PASSWORD));
        ron = resident(buildingA, unit6E, "Ron Resident", "ron@example.com");
        UUID unitB = registry.addUnit(buildingB, "9Z").id();
        bob = resident(buildingB, unitB, "Bob Other", "bob@example.com");
    }

    // ---- Helpers ----------------------------------------------------------------------------------

    private UUID raeFiles(String title) {
        return maintenance.createForResident(buildingA, rae, plumbing, Urgency.NORMAL, title, null, false);
    }

    private UUID staffEnters(String unit, String title, Urgency urgency) {
        return maintenance.createOnBehalf(buildingA, staff, unit, "", plumbing, urgency, title, null, false);
    }

    private void makeOlder(UUID id, String interval) {
        jdbc.sql("UPDATE maintenance_request SET created_at = now() - CAST(:i AS interval) WHERE id = :id")
                .param("i", interval).param("id", id).update();
    }

    private RequestRow row(UUID id) {
        return maintenance.detail(buildingA, manager, id).request();
    }

    private List<String> eventTexts(UUID id) {
        return maintenance.detail(buildingA, manager, id).events().stream().map(RequestEventRow::details).toList();
    }

    // ---- Filing -----------------------------------------------------------------------------------

    @Test
    void aResidentFilesARequestForTheirOwnUnitAndItIsRecorded() {
        UUID id = maintenance.createForResident(buildingA, rae, plumbing, Urgency.URGENT, "  Leaking tap ", " Drips all night ", true);

        RequestRow request = row(id);
        assertThat(request.unitLabel()).isEqualTo("5D");
        assertThat(request.title()).isEqualTo("Leaking tap");
        assertThat(request.description()).isEqualTo("Drips all night");
        assertThat(request.urgency()).isEqualTo(Urgency.URGENT);
        assertThat(request.status()).isEqualTo(RequestStatus.NEW);
        assertThat(request.okToEnter()).isTrue();
        assertThat(request.requestedByName()).isEqualTo("Rae Resident");
        assertThat(request.createdByName()).isEqualTo("Rae Resident");
        assertThat(request.assignedToId()).isNull();
        assertThat(eventTexts(id)).containsExactly("Entered by the resident, urgency urgent");
    }

    @Test
    void staffEnterARequestForAUnitIgnoringCaseOrForAPlaceInTheBuilding() {
        UUID forUnit = maintenance.createOnBehalf(buildingA, staff, " 5d ", "ignored", plumbing, Urgency.LOW, "Dripping", null, false);
        UUID forPlace = maintenance.createOnBehalf(buildingA, handyman, "", " Lobby ", electrical, Urgency.NORMAL, "Dead bulb", null, false);

        assertThat(row(forUnit).unitLabel()).isEqualTo("5D");
        assertThat(row(forUnit).place()).isNull();
        assertThat(row(forUnit).requestedByName()).isNull(); // tied to the unit, not to one resident
        assertThat(row(forPlace).unitId()).isNull();
        assertThat(row(forPlace).place()).isEqualTo("Lobby");
        assertThat(row(forPlace).location()).isEqualTo("Lobby");
        assertThat(eventTexts(forUnit)).containsExactly("Entered by the desk for the unit, urgency low");
        assertThat(eventTexts(forPlace)).containsExactly("Entered by the desk for Lobby, urgency normal");
    }

    @Test
    void aRequestNeedsAUnitOrAPlace() {
        assertThatThrownBy(() -> maintenance.createOnBehalf(buildingA, staff, " ", " ", plumbing, Urgency.LOW, "x", null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("unit, or the place");
        assertThatThrownBy(() -> maintenance.createOnBehalf(buildingA, staff, "", "x".repeat(101), plumbing, Urgency.LOW, "x", null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("100 characters");
    }

    @Test
    void aUnitMustBeAnActiveOneInThisBuilding() {
        UUID empty = registry.addUnit(buildingA, "7Z").id();
        registry.deactivateUnit(buildingA, empty);

        assertThatThrownBy(() -> maintenance.createOnBehalf(buildingA, staff, "7Z", "", plumbing, Urgency.LOW, "x", null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no active unit");
        assertThatThrownBy(() -> maintenance.createOnBehalf(buildingA, staff, "9Z", "", plumbing, Urgency.LOW, "x", null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no active unit"); // building B's unit
    }

    @Test
    void urgencyAndTitleAndCategoryAreRequiredAndLengthsAreLimited() {
        assertThatThrownBy(() -> maintenance.createForResident(buildingA, rae, plumbing, null, "x", null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("how urgent");
        assertThatThrownBy(() -> maintenance.createForResident(buildingA, rae, plumbing, Urgency.LOW, " ", null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("few words");
        assertThatThrownBy(() -> maintenance.createForResident(buildingA, rae, plumbing, Urgency.LOW, "x".repeat(101), null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("100 characters");
        assertThatThrownBy(() -> maintenance.createForResident(buildingA, rae, plumbing, Urgency.LOW, "x", "y".repeat(2001), false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("2000 characters");
        assertThatThrownBy(() -> maintenance.createForResident(buildingA, rae, null, Urgency.LOW, "x", null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("kind of problem");
    }

    @Test
    void aCategoryMustBeActiveAndFromThisBuilding() {
        lookups.setActive(LookupKind.MAINTENANCE_CATEGORY, buildingA, electrical, false);

        assertThatThrownBy(() -> maintenance.createForResident(buildingA, rae, electrical, Urgency.LOW, "x", null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("kind of problem");
        assertThatThrownBy(() -> maintenance.createForResident(buildingA, rae, categoryB, Urgency.LOW, "x", null, false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("kind of problem");
    }

    @Test
    void onlyAResidentFilesAsAResidentAndOnlyWorkersEnterOnBehalf() {
        assertThatThrownBy(() -> maintenance.createForResident(buildingA, staff, plumbing, Urgency.LOW, "x", null, false))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> maintenance.createForResident(buildingA, manager, plumbing, Urgency.LOW, "x", null, false))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> maintenance.createOnBehalf(buildingA, rae, "5D", "", plumbing, Urgency.LOW, "x", null, false))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aResidentWhoHasMovedOutCannotFileOrSee() {
        UUID id = raeFiles("Before moving out");
        registry.deactivateResident(buildingA, manager.userId(), raeRecord.id());

        assertThatThrownBy(() -> raeFiles("After moving out")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> maintenance.listForResident(buildingA, rae)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> maintenance.detailForResident(buildingA, rae, id)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void aResidentActorFromAnotherBuildingCannotFileHere() {
        assertThatThrownBy(() -> maintenance.createForResident(buildingA, bob, plumbing, Urgency.LOW, "x", null, false))
                .isInstanceOf(NotFoundException.class);
    }

    // ---- What a resident sees ---------------------------------------------------------------------

    @Test
    void aResidentSeesOnlyTheirOwnUnitsRequests() {
        UUID mine = raeFiles("Mine");
        UUID byTheDesk = staffEnters("5D", "Entered by the desk", Urgency.LOW);
        UUID neighbours = maintenance.createForResident(buildingA, ron, plumbing, Urgency.NORMAL, "Neighbour's", null, false);
        UUID lobby = maintenance.createOnBehalf(buildingA, staff, "", "Lobby", plumbing, Urgency.LOW, "Lobby light", null, false);
        UUID otherBuilding = maintenance.createForResident(buildingB, bob, categoryB, Urgency.LOW, "Other building", null, false);

        assertThat(maintenance.listForResident(buildingA, rae)).extracting(RequestRow::id)
                .containsExactlyInAnyOrder(mine, byTheDesk);
        assertThat(maintenance.listForResident(buildingA, ron)).extracting(RequestRow::id).containsExactly(neighbours);

        for (UUID hidden : List.of(neighbours, lobby, otherBuilding, UUID.randomUUID())) {
            assertThatThrownBy(() -> maintenance.detailForResident(buildingA, rae, hidden)).isInstanceOf(NotFoundException.class);
            assertThatThrownBy(() -> maintenance.commentAsResident(buildingA, rae, hidden, "hi")).isInstanceOf(NotFoundException.class);
            assertThatThrownBy(() -> maintenance.cancelOwn(buildingA, rae, hidden)).isInstanceOf(NotFoundException.class);
        }
    }

    @Test
    void aResidentDoesNotSeeRequestsMadeBeforeTheirAccountExisted() {
        UUID previousTenants = staffEnters("5D", "Previous tenant's problem", Urgency.LOW);
        makeOlder(previousTenants, "2 days");
        UUID mine = raeFiles("Mine");

        assertThat(maintenance.listForResident(buildingA, rae)).extracting(RequestRow::id).containsExactly(mine);
        assertThatThrownBy(() -> maintenance.detailForResident(buildingA, rae, previousTenants)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> maintenance.commentAsResident(buildingA, rae, previousTenants, "hi")).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> maintenance.cancelOwn(buildingA, rae, previousTenants)).isInstanceOf(NotFoundException.class);
        assertThat(maintenance.list(buildingA, staff, RequestFilter.open())).extracting(RequestRow::id)
                .contains(previousTenants); // the building's own staff still see it
    }

    @Test
    void aResidentNeverSeesWhoAHandlerIsOrInternalNotes() {
        UUID id = staffEnters("5D", "Cracked tile", Urgency.NORMAL);
        maintenance.assign(buildingA, manager, id, handymanUser.id());
        maintenance.commentAsWorker(buildingA, staff, id, "Resident is a grump, call ahead", false);
        maintenance.commentAsWorker(buildingA, handyman, id, "Coming at 3pm", true);
        maintenance.changeStatus(buildingA, handyman, id, RequestStatus.IN_PROGRESS);
        maintenance.commentAsResident(buildingA, rae, id, "Thank you");

        MaintenanceService.ResidentDetail detail = maintenance.detailForResident(buildingA, rae, id);

        assertThat(detail.request().assignedToId()).isNull();
        assertThat(detail.request().assignedToName()).isNull();
        assertThat(detail.request().createdByName()).isNull();
        assertThat(detail.events()).extracting(RequestEventRow::details)
                .containsExactly("Entered by the desk for the unit, urgency normal", "Coming at 3pm",
                        "New to in progress", "Thank you");
        assertThat(detail.events()).filteredOn(e -> e.type() != MaintenanceEventType.COMMENT)
                .allSatisfy(e -> assertThat(e.userName()).isNull()); // what happened, not who did it
        assertThat(detail.events()).filteredOn(e -> e.type() == MaintenanceEventType.COMMENT)
                .extracting(RequestEventRow::userName).containsExactly("Hal Handyman", "Rae Resident");
        assertThat(detail.events()).extracting(RequestEventRow::details)
                .noneMatch(text -> text.contains("grump") || text.contains("Assigned"));
        assertThat(maintenance.listForResident(buildingA, rae).get(0).assignedToName()).isNull();
    }

    // ---- What workers see -------------------------------------------------------------------------

    @Test
    void theOpenListPutsTheMostUrgentFirstThenTheOldest() {
        UUID normalOld = staffEnters("5D", "Normal, old", Urgency.NORMAL);
        UUID urgentNewer = staffEnters("5D", "Urgent, newer", Urgency.URGENT);
        UUID normalNewer = staffEnters("5D", "Normal, newer", Urgency.NORMAL);
        UUID emergency = staffEnters("5D", "Emergency", Urgency.EMERGENCY);
        UUID low = staffEnters("5D", "Low", Urgency.LOW);
        makeOlder(normalOld, "5 hours");
        makeOlder(urgentNewer, "1 hour");
        makeOlder(normalNewer, "2 hours");
        makeOlder(emergency, "30 minutes");
        makeOlder(low, "9 hours");

        assertThat(maintenance.list(buildingA, staff, RequestFilter.open())).extracting(RequestRow::id)
                .containsExactly(emergency, urgentNewer, normalOld, normalNewer, low);
        assertThat(maintenance.list(buildingA, staff, new RequestFilter(null, null, null, null))).extracting(RequestRow::id)
                .containsExactly(emergency, urgentNewer, normalNewer, normalOld, low); // any other view: newest first
    }

    @Test
    void theListCanBeNarrowedByStatusUrgencyAssigneeAndSearchText() {
        UUID leak = maintenance.createOnBehalf(buildingA, staff, "5D", "", plumbing, Urgency.URGENT, "Leaking tap", "in the kitchen", false);
        UUID bulb = maintenance.createOnBehalf(buildingA, staff, "", "Lobby", electrical, Urgency.LOW, "Dead bulb", null, false);
        UUID done = staffEnters("6E", "Squeaky door", Urgency.LOW);
        maintenance.changeStatus(buildingA, handyman, done, RequestStatus.DONE);
        maintenance.assign(buildingA, manager, leak, handymanUser.id());

        assertThat(ids(new RequestFilter(RequestFilter.OPEN, null, null, null))).containsExactlyInAnyOrder(leak, bulb);
        assertThat(ids(new RequestFilter(Set.of(RequestStatus.DONE), null, null, null))).containsExactly(done);
        assertThat(ids(new RequestFilter(null, Urgency.URGENT, null, null))).containsExactly(leak);
        assertThat(ids(new RequestFilter(null, null, handymanUser.id(), null))).containsExactly(leak);
        assertThat(ids(new RequestFilter(null, null, null, "kitchen"))).containsExactly(leak);   // in the details
        assertThat(ids(new RequestFilter(null, null, null, "lobby"))).containsExactly(bulb);     // the place
        assertThat(ids(new RequestFilter(null, null, null, "5d"))).containsExactly(leak);        // the unit
        assertThat(ids(new RequestFilter(null, null, null, "electrical"))).containsExactly(bulb); // the category
        assertThat(ids(new RequestFilter(null, null, null, "rae"))).isEmpty();                   // nobody filed as Rae
    }

    @Test
    void aSearchTreatsPercentAndUnderscoreAsPlainCharacters() {
        staffEnters("5D", "Leaking tap", Urgency.LOW);

        assertThat(ids(new RequestFilter(null, null, null, "%"))).isEmpty();
        assertThat(ids(new RequestFilter(null, null, null, "L_aking"))).isEmpty();
        assertThat(ids(new RequestFilter(null, null, null, "Leaking"))).hasSize(1);
    }

    private List<UUID> ids(RequestFilter filter) {
        return maintenance.list(buildingA, manager, filter).stream().map(RequestRow::id).toList();
    }

    @Test
    void workersOfOneBuildingNeverSeeAnotherBuildingsRequests() {
        UUID inA = raeFiles("In A");
        UUID inB = maintenance.createForResident(buildingB, bob, categoryB, Urgency.LOW, "In B", null, false);

        assertThat(maintenance.list(buildingA, manager, new RequestFilter(null, null, null, null)))
                .extracting(RequestRow::id).containsExactly(inA);
        assertThat(maintenance.list(buildingB, managerB, new RequestFilter(null, null, null, null)))
                .extracting(RequestRow::id).containsExactly(inB);
        assertThatThrownBy(() -> maintenance.detail(buildingA, manager, inB)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> maintenance.detail(buildingB, managerB, inA)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> maintenance.changeStatus(buildingB, managerB, inA, RequestStatus.DONE))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> maintenance.commentAsWorker(buildingB, managerB, inA, "hi", true))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> maintenance.assign(buildingB, managerB, inA, managerB.userId()))
                .isInstanceOf(NotFoundException.class);
        assertThat(row(inA).status()).isEqualTo(RequestStatus.NEW); // nothing was changed
    }

    @Test
    void aResidentCannotUseTheWorkersViews() {
        UUID id = raeFiles("Mine");

        assertThatThrownBy(() -> maintenance.list(buildingA, rae, RequestFilter.open())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> maintenance.detail(buildingA, rae, id)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> maintenance.commentAsWorker(buildingA, rae, id, "hi", true)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void whatEachRoleCanDoIsOfferedOnTheDetailPage() {
        UUID id = raeFiles("Mine");

        MaintenanceService.WorkerDetail asManager = maintenance.detail(buildingA, manager, id);
        MaintenanceService.WorkerDetail asHandyman = maintenance.detail(buildingA, handyman, id);
        MaintenanceService.WorkerDetail asStaff = maintenance.detail(buildingA, staff, id);

        assertThat(asManager.nextStatuses()).containsExactly(RequestStatus.IN_PROGRESS, RequestStatus.DONE, RequestStatus.CANCELLED);
        assertThat(asManager.assignees()).extracting(Assignee::name).containsExactly("Hal Handyman", "Hank Handyman", "Mia Manager");
        assertThat(asManager.canAssign()).isTrue();
        assertThat(asHandyman.nextStatuses()).isNotEmpty();
        assertThat(asHandyman.assignees()).extracting(Assignee::id).containsExactly(handyman.userId()); // only themselves
        assertThat(asStaff.nextStatuses()).isEmpty();
        assertThat(asStaff.assignees()).isEmpty();
        assertThat(asStaff.canAssign()).isFalse();
    }

    // ---- Status -----------------------------------------------------------------------------------

    @Test
    void aHandymanOrManagerMovesARequestThroughItsStatusesAndEveryChangeIsRecorded() {
        UUID id = raeFiles("Leak");

        maintenance.changeStatus(buildingA, handyman, id, RequestStatus.IN_PROGRESS);
        assertThat(row(id).status()).isEqualTo(RequestStatus.IN_PROGRESS);
        assertThat(row(id).completedAt()).isNull();

        maintenance.changeStatus(buildingA, manager, id, RequestStatus.DONE);
        assertThat(row(id).status()).isEqualTo(RequestStatus.DONE);
        assertThat(row(id).completedAt()).isNotNull();

        maintenance.changeStatus(buildingA, handyman, id, RequestStatus.IN_PROGRESS); // the fix did not hold
        assertThat(row(id).completedAt()).isNull();

        assertThat(eventTexts(id)).containsExactly("Entered by the resident, urgency normal", "New to in progress",
                "In progress to done", "Done to in progress");
        assertThat(maintenance.detail(buildingA, manager, id).events())
                .filteredOn(e -> e.type() == MaintenanceEventType.STATUS_CHANGED).extracting(RequestEventRow::userName)
                .containsExactly("Hal Handyman", "Mia Manager", "Hal Handyman");
    }

    @Test
    void impossibleStatusChangesAreRefusedAndACancelledRequestStaysCancelled() {
        UUID id = raeFiles("Leak");
        maintenance.changeStatus(buildingA, handyman, id, RequestStatus.DONE);

        assertThatThrownBy(() -> maintenance.changeStatus(buildingA, handyman, id, RequestStatus.NEW))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cannot be changed");
        assertThatThrownBy(() -> maintenance.changeStatus(buildingA, handyman, id, RequestStatus.CANCELLED))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> maintenance.changeStatus(buildingA, handyman, id, RequestStatus.DONE))
                .isInstanceOf(IllegalArgumentException.class);

        UUID other = raeFiles("Other");
        maintenance.changeStatus(buildingA, manager, other, RequestStatus.CANCELLED);
        for (RequestStatus next : RequestStatus.values()) {
            assertThatThrownBy(() -> maintenance.changeStatus(buildingA, manager, other, next))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(row(other).status()).isEqualTo(RequestStatus.CANCELLED);
    }

    @Test
    void staffAndResidentsCannotChangeAStatus() {
        UUID id = raeFiles("Leak");

        assertThatThrownBy(() -> maintenance.changeStatus(buildingA, staff, id, RequestStatus.DONE)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> maintenance.changeStatus(buildingA, rae, id, RequestStatus.CANCELLED)).isInstanceOf(AccessDeniedException.class);
        assertThat(row(id).status()).isEqualTo(RequestStatus.NEW);
    }

    @Test
    void aStatusChangeOnlyActsIfNobodyElseChangedTheRequestFirst() {
        UUID id = raeFiles("Leak");

        assertThat(requests.updateStatus(buildingA, id, RequestStatus.NEW, RequestStatus.IN_PROGRESS)).isEqualTo(1);
        // A second person, who still saw it as New, tries the same: the database change does nothing.
        assertThat(requests.updateStatus(buildingA, id, RequestStatus.NEW, RequestStatus.DONE)).isZero();
        assertThat(row(id).status()).isEqualTo(RequestStatus.IN_PROGRESS);
    }

    @Test
    void aResidentCancelsTheirOwnRequestOnlyBeforeWorkStarts() {
        UUID cancellable = raeFiles("Changed my mind");
        UUID started = raeFiles("Already started");
        maintenance.changeStatus(buildingA, handyman, started, RequestStatus.IN_PROGRESS);

        maintenance.cancelOwn(buildingA, rae, cancellable);

        assertThat(row(cancellable).status()).isEqualTo(RequestStatus.CANCELLED);
        assertThat(eventTexts(cancellable)).last().isEqualTo("New to cancelled by the resident");
        assertThatThrownBy(() -> maintenance.cancelOwn(buildingA, rae, started))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("phone the desk");
        assertThat(row(started).status()).isEqualTo(RequestStatus.IN_PROGRESS);
        assertThatThrownBy(() -> maintenance.cancelOwn(buildingA, staff, cancellable)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> maintenance.cancelOwn(buildingA, ron, raeFiles("Rae's"))).isInstanceOf(NotFoundException.class);
    }

    // ---- Assigning --------------------------------------------------------------------------------

    @Test
    void aManagerAssignsAnyActiveHandymanOrManagerAndCanUnassign() {
        UUID id = raeFiles("Leak");

        maintenance.assign(buildingA, manager, id, handymanUser.id());
        assertThat(row(id).assignedToName()).isEqualTo("Hal Handyman");
        maintenance.assign(buildingA, manager, id, manager.userId());
        assertThat(row(id).assignedToName()).isEqualTo("Mia Manager");
        maintenance.assign(buildingA, manager, id, null);
        assertThat(row(id).assignedToId()).isNull();

        assertThat(eventTexts(id)).containsExactly("Entered by the resident, urgency normal", "Assigned to Hal Handyman",
                "Assigned to Mia Manager", "Unassigned from Mia Manager");
    }

    @Test
    void aHandymanCanOnlyTakeARequestForThemselvesOrPutBackTheirOwn() {
        UUID id = raeFiles("Leak");

        assertThatThrownBy(() -> maintenance.assign(buildingA, handyman, id, otherHandymanUser.id()))
                .isInstanceOf(AccessDeniedException.class);
        maintenance.assign(buildingA, handyman, id, handymanUser.id());
        assertThat(row(id).assignedToId()).isEqualTo(handymanUser.id());

        assertThatThrownBy(() -> maintenance.assign(buildingA, otherHandyman, id, null)).isInstanceOf(AccessDeniedException.class);
        assertThat(row(id).assignedToId()).isEqualTo(handymanUser.id());
        maintenance.assign(buildingA, handyman, id, null);
        assertThat(row(id).assignedToId()).isNull();
    }

    @Test
    void staffAndResidentsCannotAssign() {
        UUID id = raeFiles("Leak");

        assertThatThrownBy(() -> maintenance.assign(buildingA, staff, id, handymanUser.id())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> maintenance.assign(buildingA, rae, id, handymanUser.id())).isInstanceOf(AccessDeniedException.class);
        assertThat(row(id).assignedToId()).isNull();
    }

    @Test
    void onlyAnActiveHandymanOrManagerOfThisBuildingCanBeAssigned() {
        UUID id = raeFiles("Leak");
        users.createUser(buildingA, "Dee Deactivated", "dee@example.com", PASSWORD, Role.HANDYMAN);
        UUID dee = userRepository.findByEmail("dee@example.com").orElseThrow().id();
        userRepository.deactivate(buildingA, dee);

        for (UUID notAllowed : List.of(staff.userId(), rae.userId(), managerB.userId(), dee, UUID.randomUUID())) {
            assertThatThrownBy(() -> maintenance.assign(buildingA, manager, id, notAllowed))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("active handyman or manager");
        }
        assertThat(row(id).assignedToId()).isNull();
    }

    @Test
    void aRequestCanOnlyBeAssignedWhileOpenAndNotTwiceToTheSamePerson() {
        UUID id = raeFiles("Leak");
        maintenance.assign(buildingA, manager, id, handymanUser.id());

        assertThatThrownBy(() -> maintenance.assign(buildingA, manager, id, handymanUser.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already assigned");
        maintenance.changeStatus(buildingA, handyman, id, RequestStatus.DONE);
        assertThatThrownBy(() -> maintenance.assign(buildingA, manager, id, otherHandymanUser.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("still open");
        assertThatThrownBy(() -> maintenance.assign(buildingA, manager, raeFiles("Unassigned one"), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Nobody is assigned");
    }

    // ---- Notes ------------------------------------------------------------------------------------

    @Test
    void aWorkersNoteIsInternalUnlessMadeVisibleToTheResident() {
        UUID id = raeFiles("Leak");

        maintenance.commentAsWorker(buildingA, staff, id, "  Internal remark ", false);
        maintenance.commentAsWorker(buildingA, handyman, id, "Visible remark", true);

        List<RequestEventRow> events = maintenance.detail(buildingA, manager, id).events();
        assertThat(events).filteredOn(e -> e.type() == MaintenanceEventType.COMMENT)
                .extracting(RequestEventRow::details, RequestEventRow::residentVisible)
                .containsExactly(tuple("Internal remark", false), tuple("Visible remark", true));
        assertThat(maintenance.detailForResident(buildingA, rae, id).events()).extracting(RequestEventRow::details)
                .contains("Visible remark").doesNotContain("Internal remark");
    }

    @Test
    void aNoteNeedsTextAndAReasonableLength() {
        UUID id = raeFiles("Leak");

        assertThatThrownBy(() -> maintenance.commentAsWorker(buildingA, staff, id, "  ", false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Write a note");
        assertThatThrownBy(() -> maintenance.commentAsWorker(buildingA, staff, id, "x".repeat(1001), false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("1000 characters");
        assertThatThrownBy(() -> maintenance.commentAsResident(buildingA, rae, id, ""))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Write a note");
    }

    @Test
    void aResidentsNoteIsVisibleToTheStaffAndCannotBeAddedToACancelledRequest() {
        UUID id = raeFiles("Leak");
        maintenance.commentAsResident(buildingA, rae, id, "It is getting worse");

        assertThat(maintenance.detail(buildingA, staff, id).events()).filteredOn(e -> e.type() == MaintenanceEventType.COMMENT)
                .extracting(RequestEventRow::userName, RequestEventRow::details, RequestEventRow::residentVisible)
                .containsExactly(tuple("Rae Resident", "It is getting worse", true));

        maintenance.cancelOwn(buildingA, rae, id);
        assertThatThrownBy(() -> maintenance.commentAsResident(buildingA, rae, id, "More"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("cancelled");
    }

    @Test
    void aStaffMemberCannotWriteAsAResidentAndAResidentCannotWriteAsAWorker() {
        UUID id = raeFiles("Leak");

        assertThatThrownBy(() -> maintenance.commentAsResident(buildingA, staff, id, "hi")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> maintenance.commentAsResident(buildingA, manager, id, "hi")).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aSingleRequestCannotBeFloodedWithNotes() {
        UUID id = raeFiles("Leak"); // one history entry already

        for (int i = 0; i < 199; i++) {
            maintenance.commentAsResident(buildingA, rae, id, "note " + i);
        }

        assertThatThrownBy(() -> maintenance.commentAsResident(buildingA, rae, id, "one too many"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("too many notes");
        assertThatThrownBy(() -> maintenance.commentAsWorker(buildingA, staff, id, "one too many", false))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("too many notes");
    }
}
