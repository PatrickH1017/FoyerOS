package com.foyeros.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.registry.NotFoundException;
import com.foyeros.registry.RegistryService;
import com.foyeros.registry.Resident;
import com.foyeros.testsupport.ResidentLogins;
import com.foyeros.user.AccountService.Issued;

/**
 * What a manager can do to accounts, against the real local database; each test's changes are rolled back.
 * Building A is the building under test, building B must never be reachable from it.
 */
@SpringBootTest
@Transactional
class AccountServiceTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired private AccountService accounts;
    @Autowired private UserService users;
    @Autowired private UserRepository userRepository;
    @Autowired private BuildingRepository buildings;
    @Autowired private PasswordEncoder encoder;
    @Autowired private JdbcClient jdbc;
    @Autowired private RegistryService registry;

    private UUID buildingA;
    private UUID buildingB;
    private AppUser managerA;
    private AppUser otherManagerA;
    private AppUser managerB;

    @BeforeEach
    void createTwoBuildingsWithManagers() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        buildingB = buildings.create("Building B", "America/New_York").id();
        managerA = users.createUser(buildingA, "Mia Manager", "mia@example.com", PASSWORD, Role.MANAGER);
        otherManagerA = users.createUser(buildingA, "Omar Manager", "omar@example.com", PASSWORD, Role.MANAGER);
        managerB = users.createUser(buildingB, "Max Manager", "max@example.com", PASSWORD, Role.MANAGER);
    }

    private Issued newStaff() {
        return accounts.create(buildingA, managerA.id(), "Sid Staff", "sid@example.com", Role.STAFF);
    }

    private AppUser sid() {
        return userRepository.findByEmail("sid@example.com").orElseThrow();
    }

    // ---- Creating ---------------------------------------------------------------------------------

    @Test
    void creatingAnAccountGivesATemporaryPasswordThatMustBeChanged() {
        Issued issued = accounts.create(buildingA, managerA.id(), "  Sid Staff ", "Sid@Example.COM", Role.STAFF);

        assertThat(issued.accountName()).isEqualTo("Sid Staff");
        assertThat(issued.temporaryPassword()).matches("[A-HJ-NP-Z2-9]{4}(-[A-HJ-NP-Z2-9]{4}){3}");
        AppUser account = sid();
        assertThat(account.email()).isEqualTo("sid@example.com");
        assertThat(account.role()).isEqualTo(Role.STAFF);
        assertThat(account.active()).isTrue();
        assertThat(account.mustChangePassword()).isTrue();
        assertThat(account.passwordChangedAt()).isNull();
        assertThat(account.passwordHash()).isNotEqualTo(issued.temporaryPassword());
        assertThat(encoder.matches(issued.temporaryPassword(), account.passwordHash())).isTrue();
        UUID creator = jdbc.sql("SELECT created_by FROM app_user WHERE id = :id").param("id", account.id())
                .query(UUID.class).single();
        assertThat(creator).isEqualTo(managerA.id());
    }

    @Test
    void aHandymanAccountCanBeCreatedButManagersAndResidentsCannot() {
        assertThat(accounts.create(buildingA, managerA.id(), "Hal", "hal@example.com", Role.HANDYMAN).temporaryPassword())
                .isNotBlank();

        assertThatThrownBy(() -> accounts.create(buildingA, managerA.id(), "New Boss", "boss@example.com", Role.MANAGER))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("staff or handyman");
        assertThatThrownBy(() -> accounts.create(buildingA, managerA.id(), "Rae", "rae@example.com", Role.RESIDENT))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("staff or handyman");
        assertThatThrownBy(() -> accounts.create(buildingA, managerA.id(), "Nobody", "nobody@example.com", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void badNamesAndEmailsAreRejectedAndTheEmailMustBeNew() {
        assertThatThrownBy(() -> accounts.create(buildingA, managerA.id(), " ", "x@example.com", Role.STAFF))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("name");
        assertThatThrownBy(() -> accounts.create(buildingA, managerA.id(), "X", "not-an-email", Role.STAFF))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("email");
        newStaff();

        assertThatThrownBy(() -> accounts.create(buildingA, managerA.id(), "Other Sid", "SID@example.com", Role.STAFF))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already exists");
    }

    @Test
    void theListShowsStaffHandymenAndManagersButNotResidentsAndNoHashes() {
        newStaff();
        Resident rae = registry.addResident(buildingA, registry.addUnit(buildingA, "7R").id(), "Rae Resident",
                "rae@example.com", "", "EMAIL");
        ResidentLogins.create(users, userRepository, encoder, buildingA, rae.id(), "Rae Resident", "rae@example.com", PASSWORD);

        var list = accounts.list(buildingA);

        assertThat(list).extracting(AccountRow::name).containsExactly("Mia Manager", "Omar Manager", "Sid Staff");
        assertThat(list).extracting(AccountRow::status)
                .containsExactly(AccountStatus.ACTIVE, AccountStatus.ACTIVE, AccountStatus.MUST_CHANGE_PASSWORD);
    }

    // ---- Resetting, deactivating, reactivating ----------------------------------------------------

    @Test
    void resettingGivesANewTemporaryPasswordClearsLocksAndEndsOldSessionsByMovingTheChangeTime() {
        Issued first = newStaff();
        jdbc.sql("UPDATE app_user SET failed_login_count = 3, locked_until = now() + interval '10 minutes' WHERE id = :id")
                .param("id", sid().id()).update();

        Issued second = accounts.resetPassword(buildingA, managerA.id(), sid().id());

        assertThat(second.temporaryPassword()).isNotEqualTo(first.temporaryPassword());
        AppUser account = sid();
        assertThat(encoder.matches(second.temporaryPassword(), account.passwordHash())).isTrue();
        assertThat(encoder.matches(first.temporaryPassword(), account.passwordHash())).isFalse();
        assertThat(account.mustChangePassword()).isTrue();
        assertThat(account.passwordChangedAt()).isNotNull();
        assertThat(account.failedLoginCount()).isZero();
        assertThat(account.lockedUntil()).isNull();
    }

    @Test
    void deactivatingAndReactivatingWorkAndReactivatingStartsAgainWithANewTemporaryPassword() {
        Issued first = newStaff();
        UUID id = sid().id();

        accounts.deactivate(buildingA, managerA.id(), id);
        assertThat(sid().active()).isFalse();
        assertThat(accounts.list(buildingA)).filteredOn(row -> row.id().equals(id)).extracting(AccountRow::status)
                .containsExactly(AccountStatus.DEACTIVATED);
        assertThatThrownBy(() -> accounts.deactivate(buildingA, managerA.id(), id))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already deactivated");
        assertThatThrownBy(() -> accounts.resetPassword(buildingA, managerA.id(), id))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Reactivate");

        Issued again = accounts.reactivate(buildingA, managerA.id(), id);

        AppUser account = sid();
        assertThat(account.active()).isTrue();
        assertThat(account.mustChangePassword()).isTrue();
        assertThat(account.passwordChangedAt()).isNotNull();
        assertThat(encoder.matches(again.temporaryPassword(), account.passwordHash())).isTrue();
        assertThat(encoder.matches(first.temporaryPassword(), account.passwordHash())).isFalse();
        assertThatThrownBy(() -> accounts.reactivate(buildingA, managerA.id(), id))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already active");
    }

    @Test
    void aManagerCannotChangeTheirOwnAccountOrAnotherManagersAccount() {
        assertThatThrownBy(() -> accounts.deactivate(buildingA, managerA.id(), managerA.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("your own account");
        assertThatThrownBy(() -> accounts.resetPassword(buildingA, managerA.id(), managerA.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("your own account");
        assertThatThrownBy(() -> accounts.deactivate(buildingA, managerA.id(), otherManagerA.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("staff and handyman");
        assertThatThrownBy(() -> accounts.resetPassword(buildingA, managerA.id(), otherManagerA.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("staff and handyman");
    }

    @Test
    void anotherBuildingsManagerCannotSeeOrChangeTheseAccounts() {
        newStaff();
        UUID id = sid().id();

        assertThatThrownBy(() -> accounts.resetPassword(buildingB, managerB.id(), id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> accounts.deactivate(buildingB, managerB.id(), id)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> accounts.reactivate(buildingB, managerB.id(), id)).isInstanceOf(NotFoundException.class);
        assertThat(accounts.list(buildingB)).extracting(AccountRow::name).containsExactly("Max Manager");
        assertThat(accounts.recentActivity(buildingB)).isEmpty();
        assertThat(sid().active()).isTrue(); // untouched
    }

    // ---- Resident accounts ------------------------------------------------------------------------

    private Resident raeIn5D() {
        return registry.addResident(buildingA, registry.addUnit(buildingA, "5D").id(), "Rae Resident",
                "Rae@Example.com", "", "EMAIL");
    }

    private UUID accountOf(Resident resident) {
        return accounts.listResidentAccounts(buildingA).stream()
                .filter(row -> row.residentId().equals(resident.id())).findFirst().orElseThrow().accountId();
    }

    @Test
    void aResidentAccountIsCreatedFromTheRegistryRecordWithATemporaryPassword() {
        Resident rae = raeIn5D();

        Issued issued = accounts.createResidentAccount(buildingA, managerA.id(), rae.id());

        assertThat(issued.accountName()).isEqualTo("Rae Resident");
        assertThat(issued.temporaryPassword()).matches("[A-HJ-NP-Z2-9]{4}(-[A-HJ-NP-Z2-9]{4}){3}");
        AppUser account = userRepository.findByEmail("rae@example.com").orElseThrow();
        assertThat(account.role()).isEqualTo(Role.RESIDENT);
        assertThat(account.residentId()).isEqualTo(rae.id());
        assertThat(account.buildingId()).isEqualTo(buildingA);
        assertThat(account.mustChangePassword()).isTrue();
        assertThat(encoder.matches(issued.temporaryPassword(), account.passwordHash())).isTrue();
        assertThat(accounts.recentActivity(buildingA))
                .extracting(AccountEventRow::type, AccountEventRow::actorName, AccountEventRow::targetName)
                .containsExactly(tuple(AccountEventType.CREATED, "Mia Manager", "Rae Resident"));
    }

    @Test
    void aResidentWithoutAnEmailAddressCannotGetAnAccountYet() {
        Resident noEmail = registry.addResident(buildingA, registry.addUnit(buildingA, "5D").id(), "No Email", "", "", "NONE");

        assertThatThrownBy(() -> accounts.createResidentAccount(buildingA, managerA.id(), noEmail.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("email address");
    }

    @Test
    void aResidentWhoHasMovedOutCannotGetAnAccount() {
        Resident rae = raeIn5D();
        registry.deactivateResident(buildingA, managerA.id(), rae.id());

        assertThatThrownBy(() -> accounts.createResidentAccount(buildingA, managerA.id(), rae.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not active");
    }

    @Test
    void aResidentGetsAtMostOneAccount() {
        Resident rae = raeIn5D();
        accounts.createResidentAccount(buildingA, managerA.id(), rae.id());

        assertThatThrownBy(() -> accounts.createResidentAccount(buildingA, managerA.id(), rae.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already has an account");
    }

    @Test
    void anEmailAddressAlreadyUsedByAnotherAccountIsRefused() {
        newStaff(); // sid@example.com
        Resident twin = registry.addResident(buildingA, registry.addUnit(buildingA, "5D").id(), "Sid Twin",
                "SID@example.com", "", "EMAIL");

        assertThatThrownBy(() -> accounts.createResidentAccount(buildingA, managerA.id(), twin.id()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already has an account");
    }

    @Test
    void anotherBuildingsResidentLooksLikeItDoesNotExist() {
        Resident rae = raeIn5D();

        assertThatThrownBy(() -> accounts.createResidentAccount(buildingB, managerB.id(), rae.id()))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> accounts.createResidentAccount(buildingA, managerA.id(), UUID.randomUUID()))
                .isInstanceOf(NotFoundException.class);
        assertThat(userRepository.findByEmail("rae@example.com")).isEmpty();
    }

    @Test
    void theResidentListShowsWhoCanSignInAndCarriesNoPasswordHashes() {
        Resident rae = raeIn5D();
        Resident jane = registry.addResident(buildingA, registry.addUnit(buildingA, "6E").id(), "Jane Smith",
                "jane@example.com", "", "EMAIL");
        Resident gone = registry.addResident(buildingA, registry.addUnit(buildingA, "7R").id(), "Gone Away",
                "gone@example.com", "", "EMAIL");
        Resident goneWithNoAccount = registry.addResident(buildingA, registry.addUnit(buildingA, "8S").id(), "Left Early",
                "left@example.com", "", "EMAIL");
        accounts.createResidentAccount(buildingA, managerA.id(), rae.id());
        accounts.createResidentAccount(buildingA, managerA.id(), gone.id());
        registry.deactivateResident(buildingA, managerA.id(), gone.id());
        registry.deactivateResident(buildingA, managerA.id(), goneWithNoAccount.id());
        registry.addResident(buildingB, registry.addUnit(buildingB, "9Z").id(), "Other Building", "ob@example.com", "", "EMAIL");

        var list = accounts.listResidentAccounts(buildingA);

        // name, whether they have an account, whether it is switched on
        assertThat(list.stream().map(r -> tuple(r.residentName(), r.accountId() != null, r.active())).toList())
                .containsExactly(tuple("Gone Away", true, false), tuple("Jane Smith", false, false),
                        tuple("Rae Resident", true, true));
        assertThat(list).extracting(ResidentAccountRow::residentId).doesNotContain(goneWithNoAccount.id());
        assertThat(list.stream().filter(r -> r.residentId().equals(jane.id())).findFirst().orElseThrow().status()).isNull();
        assertThat(list.stream().filter(r -> r.residentId().equals(rae.id())).findFirst().orElseThrow().status())
                .isEqualTo(AccountStatus.MUST_CHANGE_PASSWORD);
    }

    @Test
    void aManagerCanResetDeactivateAndReactivateAResidentAccount() {
        Resident rae = raeIn5D();
        Issued first = accounts.createResidentAccount(buildingA, managerA.id(), rae.id());
        UUID id = accountOf(rae);

        Issued second = accounts.resetPassword(buildingA, managerA.id(), id);
        assertThat(second.temporaryPassword()).isNotEqualTo(first.temporaryPassword());
        accounts.deactivate(buildingA, managerA.id(), id);
        assertThat(userRepository.findById(id).orElseThrow().active()).isFalse();
        Issued third = accounts.reactivate(buildingA, managerA.id(), id);

        assertThat(third.temporaryPassword()).isNotEqualTo(second.temporaryPassword());
        assertThat(userRepository.findById(id).orElseThrow().active()).isTrue();
        assertThat(userRepository.findById(id).orElseThrow().mustChangePassword()).isTrue();
    }

    @Test
    void movingOutSwitchesOffTheSignInAndItCannotComeBackWhileTheyAreMovedOut() {
        Resident rae = raeIn5D();
        accounts.createResidentAccount(buildingA, managerA.id(), rae.id());
        UUID id = accountOf(rae);

        registry.deactivateResident(buildingA, managerA.id(), rae.id());

        assertThat(userRepository.findById(id).orElseThrow().active()).isFalse();
        assertThat(accounts.recentActivity(buildingA)).extracting(AccountEventRow::type, AccountEventRow::actorName)
                .contains(tuple(AccountEventType.DEACTIVATED, "Mia Manager"));
        assertThatThrownBy(() -> accounts.reactivate(buildingA, managerA.id(), id))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no longer active");
        assertThat(userRepository.findById(id).orElseThrow().active()).isFalse();

        registry.reactivateResident(buildingA, rae.id());
        assertThat(userRepository.findById(id).orElseThrow().active()).isFalse(); // reactivating the record is not enough
        accounts.reactivate(buildingA, managerA.id(), id);
        assertThat(userRepository.findById(id).orElseThrow().active()).isTrue();
    }

    @Test
    void movingOutAResidentWhoNeverHadAnAccountRecordsNothingInTheAccountHistory() {
        Resident rae = raeIn5D();

        registry.deactivateResident(buildingA, managerA.id(), rae.id());

        assertThat(accounts.recentActivity(buildingA)).isEmpty();
    }

    // ---- The account history ----------------------------------------------------------------------

    @Test
    void everyChangeIsRecordedWithWhoDidItNewestFirst() {
        newStaff();
        UUID id = sid().id();
        accounts.resetPassword(buildingA, managerA.id(), id);
        accounts.deactivate(buildingA, managerA.id(), id);
        accounts.reactivate(buildingA, managerA.id(), id);

        var activity = accounts.recentActivity(buildingA);

        assertThat(activity).extracting(AccountEventRow::type, AccountEventRow::actorName, AccountEventRow::targetName)
                .containsExactly(
                        tuple(AccountEventType.REACTIVATED, "Mia Manager", "Sid Staff"),
                        tuple(AccountEventType.DEACTIVATED, "Mia Manager", "Sid Staff"),
                        tuple(AccountEventType.PASSWORD_RESET, "Mia Manager", "Sid Staff"),
                        tuple(AccountEventType.CREATED, "Mia Manager", "Sid Staff"));
    }

    @Test
    void anAccountHistoryEntryCannotBeChanged() {
        newStaff();

        assertThatThrownBy(() -> jdbc.sql("UPDATE account_event SET type = 'DEACTIVATED' WHERE building_id = :b")
                .param("b", buildingA).update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("cannot be changed or deleted");
    }

    @Test
    void anAccountHistoryEntryCannotBeDeleted() {
        newStaff();

        assertThatThrownBy(() -> jdbc.sql("DELETE FROM account_event WHERE building_id = :b")
                .param("b", buildingA).update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("cannot be changed or deleted");
    }
}
