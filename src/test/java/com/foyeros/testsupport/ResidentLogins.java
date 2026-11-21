package com.foyeros.testsupport;

import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;

import com.foyeros.user.AppUser;
import com.foyeros.user.TemporaryPassword;
import com.foyeros.user.UserRepository;
import com.foyeros.user.UserService;

/**
 * Test help: makes a resident's sign-in the way the product does (from a registry record, through a temporary
 * password), then lets the person choose a password so they are not stuck on the "choose a new password"
 * screen. The account that comes back is freshly read from the database, so its password-change time matches
 * what the per-request account check expects.
 */
public final class ResidentLogins {

    private ResidentLogins() {
    }

    public static AppUser create(UserService users, UserRepository repository, PasswordEncoder encoder,
                                 UUID buildingId, UUID residentId, String name, String email, String chosenPassword) {
        AppUser created = users.createResidentWithTemporaryPassword(
                buildingId, null, residentId, name, email, TemporaryPassword.generate());
        repository.changePassword(created.id(), encoder.encode(chosenPassword));
        return repository.findById(created.id()).orElseThrow();
    }
}
