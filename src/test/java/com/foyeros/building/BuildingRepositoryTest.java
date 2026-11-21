package com.foyeros.building;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DateTimeException;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

/**
 * Talks to the real local PostgreSQL database (the one set up by db/setup-local.sql), so it needs
 * the FOYEROS_DB_USER and FOYEROS_DB_PASSWORD environment variables.
 * @Transactional makes Spring roll back every test's changes, so the database stays clean.
 */
@SpringBootTest
@Transactional
class BuildingRepositoryTest {

    @Autowired
    private BuildingRepository buildings;

    @Test
    void aCreatedBuildingCanBeReadBack() {
        Building created = buildings.create("Test Building", "America/New_York");

        Building found = buildings.findById(created.id()).orElseThrow();

        assertThat(found.name()).isEqualTo("Test Building");
        assertThat(found.timeZone()).isEqualTo("America/New_York");
        assertThat(found.createdAt()).isNotNull();
    }

    @Test
    void anUnknownIdFindsNothing() {
        assertThat(buildings.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    void anInvalidTimeZoneIsRejected() {
        assertThatThrownBy(() -> buildings.create("Test Building", "Not/AZone"))
                .isInstanceOf(DateTimeException.class);
    }

    @Test
    void aBlankNameIsRejectedByTheDatabase() {
        assertThatThrownBy(() -> buildings.create("   ", "America/New_York"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
