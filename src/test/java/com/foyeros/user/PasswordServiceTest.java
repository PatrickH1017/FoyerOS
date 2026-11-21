package com.foyeros.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.user.AccountService.Issued;

/** A person changing their own password, against the real local database; each test's changes are rolled back. */
@SpringBootTest
@Transactional
class PasswordServiceTest {

    private static final String NEW_PASSWORD = "a brand new passphrase";

    @Autowired private PasswordService passwords;
    @Autowired private AccountService accounts;
    @Autowired private UserService users;
    @Autowired private UserRepository userRepository;
    @Autowired private AccountEventRepository events;
    @Autowired private BuildingRepository buildings;
    @Autowired private PasswordEncoder encoder;
    @Autowired private JdbcClient jdbc;

    private UUID buildingId;
    private UUID staffId;
    private String temporary;

    @BeforeEach
    void createAStaffMemberOnATemporaryPassword() {
        buildingId = buildings.create("Test Building", "America/New_York").id();
        UUID managerId = users.createUser(buildingId, "Mia Manager", "mia@example.com", "correct horse battery", Role.MANAGER).id();
        Issued issued = accounts.create(buildingId, managerId, "Sid Staff", "sid@example.com", Role.STAFF);
        temporary = issued.temporaryPassword();
        staffId = userRepository.findByEmail("sid@example.com").orElseThrow().id();
    }

    private AppUser sid() {
        return userRepository.findById(staffId).orElseThrow();
    }

    @Test
    void choosingANewPasswordReplacesTheTemporaryOneAndClearsTheMarker() {
        assertThat(passwords.mustChange(staffId)).isTrue();

        passwords.change(staffId, temporary, NEW_PASSWORD, NEW_PASSWORD);

        AppUser account = sid();
        assertThat(passwords.mustChange(staffId)).isFalse();
        assertThat(account.passwordChangedAt()).isNotNull();
        assertThat(encoder.matches(NEW_PASSWORD, account.passwordHash())).isTrue();
        assertThat(encoder.matches(temporary, account.passwordHash())).isFalse();
        assertThat(events.findRecent(buildingId, 5)).extracting(AccountEventRow::type, AccountEventRow::actorName)
                .contains(org.assertj.core.api.Assertions.tuple(AccountEventType.PASSWORD_CHANGED, "Sid Staff"));
    }

    @Test
    void aWrongCurrentPasswordIsRefusedAndCountsTowardsTheLock() {
        assertThatThrownBy(() -> passwords.change(staffId, "not my password", NEW_PASSWORD, NEW_PASSWORD))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not right");

        assertThat(sid().failedLoginCount()).isEqualTo(1); // the failed attempt was kept, not rolled back
        assertThat(passwords.mustChange(staffId)).isTrue();
    }

    @Test
    void fiveWrongCurrentPasswordsLockTheAccountEvenAgainstTheRightOne() {
        for (int i = 0; i < LoginLimits.MAX_FAILED_ATTEMPTS; i++) {
            assertThatThrownBy(() -> passwords.change(staffId, "wrong wrong wrong", NEW_PASSWORD, NEW_PASSWORD))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        assertThat(sid().lockedUntil()).isNotNull();
        assertThatThrownBy(() -> passwords.change(staffId, temporary, NEW_PASSWORD, NEW_PASSWORD))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Too many wrong passwords");
        assertThat(passwords.mustChange(staffId)).isTrue();
    }

    @Test
    void theNewPasswordMustMatchItsRepeatFollowTheRulesAndDifferFromTheCurrentOne() {
        assertThatThrownBy(() -> passwords.change(staffId, temporary, NEW_PASSWORD, "something else entirely"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("do not match");
        assertThatThrownBy(() -> passwords.change(staffId, temporary, "short", "short"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at least 12");
        assertThatThrownBy(() -> passwords.change(staffId, temporary, temporary, temporary))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("different");

        assertThat(encoder.matches(temporary, sid().passwordHash())).isTrue(); // nothing changed
        assertThat(passwords.mustChange(staffId)).isTrue();
    }

    @Test
    void anUnknownPersonIsToldToSignInAgain() {
        assertThatThrownBy(() -> passwords.change(UUID.randomUUID(), temporary, NEW_PASSWORD, NEW_PASSWORD))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("sign in again");
    }
}
