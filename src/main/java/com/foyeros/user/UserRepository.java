package com.foyeros.user;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reads and writes app_user with plain SQL.
 *
 * Looking a person up by email or id is deliberately not limited to one building, because sign-in
 * happens before we know which building someone belongs to. Anything that lists or edits users
 * for a manager adds "building_id = :buildingId", and the update methods that managers use only touch
 * staff and handyman accounts.
 */
@Repository
public class UserRepository {

    private static final String SELECT_USER = """
            SELECT u.id, u.building_id, b.name AS building_name, b.time_zone AS building_time_zone,
                   u.name, u.email, u.password_hash,
                   u.role, u.active, u.failed_login_count, u.locked_until,
                   u.must_change_password, u.password_changed_at, u.resident_id
            FROM app_user u
            JOIN building b ON b.id = u.building_id
            """;

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<AppUser> findByEmail(String email) {
        return jdbc.sql(SELECT_USER + " WHERE lower(u.email) = lower(:email)")
                .param("email", email)
                .query(AppUser.class)
                .optional();
    }

    public Optional<AppUser> findById(UUID id) {
        return jdbc.sql(SELECT_USER + " WHERE u.id = :id")
                .param("id", id)
                .query(AppUser.class)
                .optional();
    }

    /** The email must already be trimmed and lower-case, and the password already hashed. */
    public AppUser create(UUID buildingId, String name, String email, String passwordHash, Role role) {
        return create(buildingId, name, email, passwordHash, role, false, null);
    }

    /**
     * @param mustChangePassword true when the hash is a temporary password the person must replace
     * @param createdBy          the manager who made the account, or null
     */
    public AppUser create(UUID buildingId, String name, String email, String passwordHash, Role role,
                          boolean mustChangePassword, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO app_user (id, building_id, name, email, password_hash, role, must_change_password, created_by)
                VALUES (:id, :buildingId, :name, :email, :passwordHash, :role, :mustChangePassword, :createdBy)
                """)
                .param("id", id)
                .param("buildingId", buildingId)
                .param("name", name)
                .param("email", email)
                .param("passwordHash", passwordHash)
                .param("role", role.name())
                .param("mustChangePassword", mustChangePassword)
                .param("createdBy", createdBy)
                .update();
        return findById(id).orElseThrow();
    }

    /** The building's staff, handymen and managers for the manager's account list. No password hashes. */
    public List<AccountRow> findAccounts(UUID buildingId) {
        return jdbc.sql("""
                SELECT u.id, u.name, u.email, u.role, u.active, u.must_change_password, u.last_login_at
                FROM app_user u
                WHERE u.building_id = :buildingId AND u.role <> 'RESIDENT'
                ORDER BY lower(u.name)
                """)
                .param("buildingId", buildingId)
                .query(AccountRow.class)
                .list();
    }

    /** A resident's account, tied to their registry record. Same rules as create: the password is a hashed temporary one. */
    public AppUser createResidentAccount(UUID buildingId, UUID residentId, String name, String email,
                                         String temporaryPasswordHash, UUID createdBy) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO app_user (id, building_id, name, email, password_hash, role, must_change_password,
                                      created_by, resident_id)
                VALUES (:id, :buildingId, :name, :email, :passwordHash, 'RESIDENT', true, :createdBy, :residentId)
                """)
                .param("id", id)
                .param("buildingId", buildingId)
                .param("name", name)
                .param("email", email)
                .param("passwordHash", temporaryPasswordHash)
                .param("createdBy", createdBy)
                .param("residentId", residentId)
                .update();
        return findById(id).orElseThrow();
    }

    /** Every resident who is active or already has an account, with whether they can sign in. No password hashes. */
    public List<ResidentAccountRow> findResidentAccounts(UUID buildingId) {
        return jdbc.sql("""
                SELECT r.id AS resident_id, r.full_name AS resident_name, un.label AS unit_label, r.email,
                       a.id AS account_id, COALESCE(a.active, false) AS active,
                       COALESCE(a.must_change_password, false) AS must_change_password
                FROM resident r
                JOIN unit un ON un.id = r.unit_id AND un.building_id = r.building_id
                LEFT JOIN app_user a ON a.resident_id = r.id AND a.building_id = r.building_id
                WHERE r.building_id = :buildingId AND (r.active OR a.id IS NOT NULL)
                ORDER BY lower(r.full_name)
                """)
                .param("buildingId", buildingId)
                .query(ResidentAccountRow.class)
                .list();
    }

    /**
     * Switches off the sign-in of a resident who has moved out (their registry record was deactivated).
     * Returns the account's id if there was an active one, so the change can be recorded.
     */
    public Optional<UUID> deactivateResidentAccount(UUID buildingId, UUID residentId) {
        return jdbc.sql("""
                UPDATE app_user SET active = false
                WHERE building_id = :buildingId AND resident_id = :residentId AND active
                RETURNING id
                """)
                .param("buildingId", buildingId)
                .param("residentId", residentId)
                .query(UUID.class)
                .optional();
    }

    /**
     * The person chooses their own password: stores it, clears the "must change" marker, notes when it
     * changed, and clears any lock. Only ever called for the signed-in person's own account.
     */
    public void changePassword(UUID userId, String passwordHash) {
        jdbc.sql("""
                UPDATE app_user
                SET password_hash = :passwordHash, must_change_password = false, password_changed_at = now(),
                    failed_login_count = 0, locked_until = NULL
                WHERE id = :id
                """)
                .param("passwordHash", passwordHash)
                .param("id", userId)
                .update();
    }

    /**
     * A manager resets a staff or handyman account to a new temporary password. The person must change it,
     * any lock is cleared, and because password_changed_at moves, their existing sessions end. Returns 0 if
     * there is no such active staff or handyman account in the building.
     */
    public int resetPassword(UUID buildingId, UUID userId, String temporaryPasswordHash) {
        return jdbc.sql("""
                UPDATE app_user
                SET password_hash = :passwordHash, must_change_password = true, password_changed_at = now(),
                    failed_login_count = 0, locked_until = NULL
                WHERE building_id = :buildingId AND id = :id AND role IN ('STAFF', 'HANDYMAN', 'RESIDENT') AND active
                """)
                .param("passwordHash", temporaryPasswordHash)
                .param("buildingId", buildingId)
                .param("id", userId)
                .update();
    }

    /** Switches a staff or handyman account off. Returns 0 if there is no such active account in the building. */
    public int deactivate(UUID buildingId, UUID userId) {
        return jdbc.sql("""
                UPDATE app_user SET active = false
                WHERE building_id = :buildingId AND id = :id AND role IN ('STAFF', 'HANDYMAN', 'RESIDENT') AND active
                """)
                .param("buildingId", buildingId)
                .param("id", userId)
                .update();
    }

    /**
     * Switches a deactivated staff or handyman account back on with a new temporary password, so they must
     * choose a fresh one. Returns 0 if there is no such deactivated account in the building.
     */
    public int reactivate(UUID buildingId, UUID userId, String temporaryPasswordHash) {
        return jdbc.sql("""
                UPDATE app_user
                SET active = true, password_hash = :passwordHash, must_change_password = true,
                    password_changed_at = now(), failed_login_count = 0, locked_until = NULL
                WHERE building_id = :buildingId AND id = :id AND role IN ('STAFF', 'HANDYMAN', 'RESIDENT') AND NOT active
                """)
                .param("passwordHash", temporaryPasswordHash)
                .param("buildingId", buildingId)
                .param("id", userId)
                .update();
    }

    /**
     * Counts one wrong password. When the count reaches maxFailures the account is locked for lockFor
     * and the count starts again from zero. One UPDATE statement does both, so two simultaneous wrong
     * guesses cannot both slip past the limit.
     */
    public void recordFailedLogin(UUID userId, int maxFailures, Duration lockFor) {
        jdbc.sql("""
                UPDATE app_user
                SET failed_login_count = CASE WHEN failed_login_count + 1 >= :maxFailures
                                              THEN 0 ELSE failed_login_count + 1 END,
                    locked_until = CASE WHEN failed_login_count + 1 >= :maxFailures
                                        THEN now() + make_interval(secs => CAST(:lockSeconds AS double precision))
                                        ELSE locked_until END
                WHERE id = :id
                """)
                .param("id", userId)
                .param("maxFailures", maxFailures)
                .param("lockSeconds", lockFor.toSeconds())
                .update();
    }

    public void recordSuccessfulLogin(UUID userId) {
        jdbc.sql("""
                UPDATE app_user
                SET failed_login_count = 0, locked_until = NULL, last_login_at = now()
                WHERE id = :id
                """)
                .param("id", userId)
                .update();
    }
}
