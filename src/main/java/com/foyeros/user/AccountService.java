package com.foyeros.user;

import java.util.List;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.registry.NotFoundException;
import com.foyeros.registry.Resident;
import com.foyeros.registry.ResidentRepository;

/**
 * What a manager can do to the building's accounts: create staff, handyman and resident accounts, reset
 * passwords, deactivate and reactivate. Every method takes the manager's building id, so another building's
 * accounts are unreachable, and every change is written to the account history in the same transaction.
 *
 * Each time a temporary password is made it is returned once, for the manager to pass on, and only its hash
 * is stored. A manager can never read it again; if it is lost they reset the password.
 */
@Service
public class AccountService {

    /** A temporary password, to be shown to the manager once. */
    public record Issued(String accountName, String temporaryPassword) {
    }

    private final UserRepository users;
    private final UserService userService;
    private final ResidentRepository residents;
    private final AccountEventRepository events;
    private final PasswordEncoder passwordEncoder;

    public AccountService(UserRepository users, UserService userService, ResidentRepository residents,
                          AccountEventRepository events, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.userService = userService;
        this.residents = residents;
        this.events = events;
        this.passwordEncoder = passwordEncoder;
    }

    public List<AccountRow> list(UUID buildingId) {
        return users.findAccounts(buildingId);
    }

    /** Residents who are active or already have a sign-in, with their account status. */
    public List<ResidentAccountRow> listResidentAccounts(UUID buildingId) {
        return users.findResidentAccounts(buildingId);
    }

    /** The newest account events first, at most 30. */
    public List<AccountEventRow> recentActivity(UUID buildingId) {
        return events.findRecent(buildingId, 30);
    }

    /**
     * Creates a staff or handyman account with a generated temporary password.
     * Managers are not created here (that stays with the setup command), and neither are residents
     * (see createResidentAccount).
     *
     * @throws IllegalArgumentException with a message safe to show, if anything is not acceptable
     */
    @Transactional
    public Issued create(UUID buildingId, UUID managerId, String name, String email, Role role) {
        if (role != Role.STAFF && role != Role.HANDYMAN) {
            throw new IllegalArgumentException("Choose staff or handyman.");
        }
        String temporary = TemporaryPassword.generate();
        AppUser account = userService.createWithTemporaryPassword(buildingId, managerId, name, email, temporary, role);
        events.add(buildingId, account.id(), AccountEventType.CREATED, managerId);
        return new Issued(account.name(), temporary);
    }

    /**
     * Creates a resident's sign-in from their registry record, using the email address on that record, with a
     * generated temporary password. The account is tied to the record, which decides which unit's requests the
     * resident may see.
     *
     * @throws NotFoundException        if the resident is not in this building
     * @throws IllegalArgumentException with a message safe to show, if the resident cannot have an account yet
     */
    @Transactional
    public Issued createResidentAccount(UUID buildingId, UUID managerId, UUID residentId) {
        Resident resident = residents.findById(buildingId, residentId)
                .orElseThrow(() -> new NotFoundException("No such resident"));
        if (!resident.active()) {
            throw new IllegalArgumentException("This resident is not active.");
        }
        if (resident.email() == null) {
            throw new IllegalArgumentException("Add an email address to this resident first. They sign in with it.");
        }
        String temporary = TemporaryPassword.generate();
        AppUser account = userService.createResidentWithTemporaryPassword(
                buildingId, managerId, resident.id(), resident.fullName(), resident.email(), temporary);
        events.add(buildingId, account.id(), AccountEventType.CREATED, managerId);
        return new Issued(account.name(), temporary);
    }

    /** Gives an active account a new temporary password. The person's current sessions end and they must choose a new password. */
    @Transactional
    public Issued resetPassword(UUID buildingId, UUID managerId, UUID userId) {
        AppUser target = manageable(buildingId, managerId, userId);
        if (!target.active()) {
            throw new IllegalArgumentException("This account is deactivated. Reactivate it instead.");
        }
        String temporary = TemporaryPassword.generate();
        users.resetPassword(buildingId, userId, passwordEncoder.encode(temporary));
        events.add(buildingId, userId, AccountEventType.PASSWORD_RESET, managerId);
        return new Issued(target.name(), temporary);
    }

    /** Switches an account off. It takes effect on the person's very next click, even if they are signed in. */
    @Transactional
    public void deactivate(UUID buildingId, UUID managerId, UUID userId) {
        AppUser target = manageable(buildingId, managerId, userId);
        if (!target.active()) {
            throw new IllegalArgumentException("This account is already deactivated.");
        }
        users.deactivate(buildingId, userId);
        events.add(buildingId, userId, AccountEventType.DEACTIVATED, managerId);
    }

    /** Switches an account back on with a fresh temporary password, so nothing from before carries over. */
    @Transactional
    public Issued reactivate(UUID buildingId, UUID managerId, UUID userId) {
        AppUser target = manageable(buildingId, managerId, userId);
        if (target.active()) {
            throw new IllegalArgumentException("This account is already active.");
        }
        if (target.role() == Role.RESIDENT
                && residents.findById(buildingId, target.residentId()).filter(Resident::active).isEmpty()) {
            throw new IllegalArgumentException("This resident is no longer active. Reactivate them in the registry first.");
        }
        String temporary = TemporaryPassword.generate();
        users.reactivate(buildingId, userId, passwordEncoder.encode(temporary));
        events.add(buildingId, userId, AccountEventType.REACTIVATED, managerId);
        return new Issued(target.name(), temporary);
    }

    /**
     * The account a manager is allowed to change: in their building, a staff, handyman or resident account,
     * and not their own. Another building's account looks like it does not exist.
     */
    private AppUser manageable(UUID buildingId, UUID managerId, UUID userId) {
        AppUser target = users.findById(userId)
                .filter(user -> user.buildingId().equals(buildingId))
                .orElseThrow(() -> new NotFoundException("No such account"));
        if (target.id().equals(managerId)) {
            throw new IllegalArgumentException("You cannot change your own account here. Use Change password.");
        }
        if (target.role() == Role.MANAGER) {
            throw new IllegalArgumentException("Only staff and handyman accounts, and resident accounts, can be changed here.");
        }
        return target;
    }
}
