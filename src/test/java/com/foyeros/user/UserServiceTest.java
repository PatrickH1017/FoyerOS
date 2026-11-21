package com.foyeros.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;

/** Uses the real local database. Each test's changes are rolled back. */
@SpringBootTest
@Transactional
class UserServiceTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired
    private UserService users;

    @Autowired
    private BuildingRepository buildings;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private UUID newBuilding() {
        return buildings.create("Test Building", "America/New_York").id();
    }

    @Test
    void thePasswordIsStoredOnlyAsAHash() {
        AppUser user = users.createUser(newBuilding(), "Pat Doorman", "pat@example.com", PASSWORD, Role.STAFF);

        assertThat(user.passwordHash()).isNotEqualTo(PASSWORD).startsWith("{bcrypt}");
        assertThat(passwordEncoder.matches(PASSWORD, user.passwordHash())).isTrue();
        assertThat(passwordEncoder.matches("some other password", user.passwordHash())).isFalse();
    }

    @Test
    void aNewAccountIsActiveAndUnlockedWithTheRequestedRole() {
        AppUser user = users.createUser(newBuilding(), "Pat Doorman", "pat@example.com", PASSWORD, Role.HANDYMAN);

        assertThat(user.role()).isEqualTo(Role.HANDYMAN);
        assertThat(user.active()).isTrue();
        assertThat(user.failedLoginCount()).isZero();
        assertThat(user.lockedUntil()).isNull();
        assertThat(user.buildingName()).isEqualTo("Test Building");
    }

    @Test
    void theEmailIsTrimmedAndLowerCased() {
        AppUser user = users.createUser(newBuilding(), "  Pat Doorman  ", "  Pat@Example.COM ", PASSWORD, Role.STAFF);

        assertThat(user.email()).isEqualTo("pat@example.com");
        assertThat(user.name()).isEqualTo("Pat Doorman");
    }

    @Test
    void invalidInputIsRejectedWithAReadableMessage() {
        UUID building = newBuilding();

        assertThatThrownBy(() -> users.createUser(building, " ", "pat@example.com", PASSWORD, Role.STAFF))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("name");
        assertThatThrownBy(() -> users.createUser(building, "Pat", "not-an-email", PASSWORD, Role.STAFF))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("email");
        assertThatThrownBy(() -> users.createUser(building, "Pat", "pat@example.com", "short", Role.STAFF))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("password");
    }

    @Test
    void aSecondAccountWithTheSameEmailIsRejectedEvenInDifferentCase() {
        UUID building = newBuilding();
        users.createUser(building, "Pat", "pat@example.com", PASSWORD, Role.STAFF);

        assertThatThrownBy(() -> users.createUser(building, "Other Pat", "PAT@EXAMPLE.COM", PASSWORD, Role.STAFF))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists");
    }
}
