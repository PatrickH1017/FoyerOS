package com.foyeros.registry;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Plain-SQL access to residents, including contact details, for manager use only. Every query is
 * limited to one building with "building_id = :buildingId".
 */
@Repository
public class ResidentRepository {

    private static final String COLUMNS =
            "id, building_id, unit_id, full_name, email, phone, notice_choice, active";

    private final JdbcClient jdbc;

    public ResidentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Every resident in the building, active or not, in name order. */
    public List<Resident> findAll(UUID buildingId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM resident WHERE building_id = :buildingId ORDER BY lower(full_name)")
                .param("buildingId", buildingId)
                .query(Resident.class)
                .list();
    }

    public Optional<Resident> findById(UUID buildingId, UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM resident WHERE building_id = :buildingId AND id = :id")
                .param("buildingId", buildingId)
                .param("id", id)
                .query(Resident.class)
                .optional();
    }

    /** The values must already be cleaned by RegistryService. */
    public Resident create(UUID buildingId, UUID unitId, String fullName, String email, String phone,
                           NoticeChoice noticeChoice) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO resident (id, building_id, unit_id, full_name, email, phone, notice_choice)
                VALUES (:id, :buildingId, :unitId, :fullName, :email, :phone, :noticeChoice)
                """)
                .param("id", id)
                .param("buildingId", buildingId)
                .param("unitId", unitId)
                .param("fullName", fullName)
                .param("email", email)
                .param("phone", phone)
                .param("noticeChoice", noticeChoice.name())
                .update();
        return findById(buildingId, id).orElseThrow();
    }

    /** Returns how many rows changed: 0 means no such resident in this building. */
    public int update(UUID buildingId, UUID id, String fullName, String email, String phone,
                      NoticeChoice noticeChoice) {
        return jdbc.sql("""
                UPDATE resident
                SET full_name = :fullName, email = :email, phone = :phone, notice_choice = :noticeChoice
                WHERE building_id = :buildingId AND id = :id
                """)
                .param("fullName", fullName)
                .param("email", email)
                .param("phone", phone)
                .param("noticeChoice", noticeChoice.name())
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    public int setActive(UUID buildingId, UUID id, boolean active) {
        return jdbc.sql("UPDATE resident SET active = :active WHERE building_id = :buildingId AND id = :id")
                .param("active", active)
                .param("buildingId", buildingId)
                .param("id", id)
                .update();
    }

    /**
     * The unit's active residents WITH contact details. Used only inside services (to decide who gets a
     * notice); no staff page may be given this.
     */
    public List<Resident> findActiveInUnit(UUID buildingId, UUID unitId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM resident WHERE building_id = :buildingId AND unit_id = :unitId AND active ORDER BY lower(full_name)")
                .param("buildingId", buildingId)
                .param("unitId", unitId)
                .query(Resident.class)
                .list();
    }

    /** The unit's active residents as staff may see them: an id and a name, never contact details. */
    public List<ResidentChoice> findActiveChoices(UUID buildingId, UUID unitId) {
        return jdbc.sql("SELECT id, full_name FROM resident WHERE building_id = :buildingId AND unit_id = :unitId AND active ORDER BY lower(full_name)")
                .param("buildingId", buildingId)
                .param("unitId", unitId)
                .query(ResidentChoice.class)
                .list();
    }

    public int countActiveInUnit(UUID buildingId, UUID unitId) {
        return jdbc.sql("SELECT count(*) FROM resident WHERE building_id = :buildingId AND unit_id = :unitId AND active")
                .param("buildingId", buildingId)
                .param("unitId", unitId)
                .query(Integer.class)
                .single();
    }
}
