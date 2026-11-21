package com.foyeros.user;

import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * The one place accounts are created. It checks the input, hashes the password, and only then
 * writes to the database, so no other code ever handles or stores a plain password.
 */
@Service
public class UserService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Creates a staff, handyman or manager account with a password the person chose.
     * Resident accounts are never created here: they come from a registry record (see
     * createResidentWithTemporaryPassword).
     *
     * @throws IllegalArgumentException with a message safe to show, if the name, email or password is
     *                                  not acceptable or the email already has an account
     */
    public AppUser createUser(UUID buildingId, String name, String email, String rawPassword, Role role) {
        if (role == Role.RESIDENT) {
            throw new IllegalArgumentException("Resident accounts are created from a registry record.");
        }
        String cleanName = cleanName(name);
        String cleanEmail = EmailAddress.normalize(email);
        PasswordPolicy.requireValid(rawPassword);

        String hash = passwordEncoder.encode(rawPassword);
        try {
            return users.create(buildingId, cleanName, cleanEmail, hash, role);
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("An account with that email already exists.", e);
        }
    }

    /**
     * Creates an account for a new person, with a temporary password the person must replace at their
     * first sign-in. The caller generates the temporary password and must show it to the manager once;
     * only its hash is stored.
     *
     * @param createdBy the manager making the account
     * @throws IllegalArgumentException with a message safe to show, if the name or email is not acceptable
     *                                  or the email already has an account
     */
    public AppUser createWithTemporaryPassword(UUID buildingId, UUID createdBy, String name, String email,
                                               String temporaryPassword, Role role) {
        if (role == Role.RESIDENT) {
            throw new IllegalArgumentException("Resident accounts are created from a registry record.");
        }
        String cleanName = cleanName(name);
        String cleanEmail = EmailAddress.normalize(email);
        PasswordPolicy.requireValid(temporaryPassword);

        String hash = passwordEncoder.encode(temporaryPassword);
        try {
            return users.create(buildingId, cleanName, cleanEmail, hash, role, true, createdBy);
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("An account with that email already exists.", e);
        }
    }

    /**
     * Creates a resident's sign-in, tied to their registry record, with a temporary password they must replace.
     *
     * @throws IllegalArgumentException with a message safe to show, if the email is not acceptable, is already
     *                                  used by another account, or this resident already has an account
     */
    public AppUser createResidentWithTemporaryPassword(UUID buildingId, UUID createdBy, UUID residentId, String name,
                                                       String email, String temporaryPassword) {
        String cleanName = cleanName(name);
        String cleanEmail = EmailAddress.normalize(email);
        PasswordPolicy.requireValid(temporaryPassword);
        try {
            return users.createResidentAccount(buildingId, residentId, cleanName, cleanEmail,
                    passwordEncoder.encode(temporaryPassword), createdBy);
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException(
                    "This resident already has an account, or that email address is used by another account.", e);
        }
    }

    private static String cleanName(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.length() > 200) {
            throw new IllegalArgumentException("A name is required (200 characters at most).");
        }
        return clean;
    }
}
