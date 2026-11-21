package com.foyeros.lookup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;

/**
 * The database's own rule about colors, using raw SQL that goes around the application code: a door or item
 * type can only ever hold a color from the palette. A failed statement ends the test's transaction, so each
 * test makes only one.
 */
@SpringBootTest
@Transactional
class ColorDatabaseRulesTest {

    @Autowired private JdbcClient jdbc;
    @Autowired private BuildingRepository buildings;

    private UUID building;

    @BeforeEach
    void createABuilding() {
        building = buildings.create("Building A", "America/New_York").id();
    }

    private void insert(String table, String color) {
        jdbc.sql("INSERT INTO " + table + " (id, building_id, name, color) VALUES (:id, :b, 'X', :color)")
                .param("id", UUID.randomUUID()).param("b", building).param("color", color).update();
    }

    @Test
    void aDoorCannotHoldAColorOutsideThePalette() {
        assertThatThrownBy(() -> insert("area", "RED")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void anItemTypeCannotHoldAColorOutsideThePalette() {
        assertThatThrownBy(() -> insert("item_type", "RED")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theColorNamesAreExactSoALowercaseOneIsRefused() {
        assertThatThrownBy(() -> insert("area", "blue")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aColorCannotBeLeftEmpty() {
        assertThatThrownBy(() -> insert("item_type", null)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void anUpdateCannotSneakAnInvalidColorIn() {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO area (id, building_id, name, color) VALUES (:id, :b, 'Front', 'TEAL')")
                .param("id", id).param("b", building).update();

        assertThatThrownBy(() -> jdbc.sql("UPDATE area SET color = 'MAGENTA' WHERE id = :id").param("id", id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void everyPaletteColorIsAccepted() {
        for (TagColor color : TagColor.values()) {
            insert("area", color.value());
            jdbc.sql("DELETE FROM area WHERE building_id = :b").param("b", building).update();
        }
        assertThat(jdbc.sql("SELECT count(*) FROM area WHERE building_id = :b").param("b", building).query(Integer.class).single()).isZero();
    }
}
