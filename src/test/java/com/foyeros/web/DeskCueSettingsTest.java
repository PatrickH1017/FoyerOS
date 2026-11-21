package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.foyeros.building.BuildingRepository;
import com.foyeros.delivery.DeliveryService;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.registry.RegistryService;
import com.foyeros.security.AppUserDetails;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserService;

/**
 * The long-wait limits are settings: with 1 and 2 hours in place of 24 and 72, the same Desk marks much younger
 * items. This starts the whole application with those settings, so it proves the settings really reach the page.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {"foyeros.desk.long-wait-hours=1", "foyeros.desk.very-long-wait-hours=2"})
class DeskCueSettingsTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserService users;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;
    @Autowired private LookupService lookups;
    @Autowired private DeliveryService deliveries;
    @Autowired private JdbcClient jdbc;

    @Test
    void theLimitsComeFromTheSettings() throws Exception {
        UUID building = buildings.create("Building A", "America/New_York").id();
        AppUser staff = users.createUser(building, "Sid Staff", "sid@example.com", "correct horse battery", Role.STAFF);
        UUID front = lookups.add(LookupKind.DOOR, building, "Front door").id();
        UUID pkg = lookups.add(LookupKind.ITEM_TYPE, building, "Package").id();
        for (String unit : new String[] {"5D", "6E", "7F"}) {
            registry.addUnit(building, unit);
        }
        minutesOld(deliveries.log(building, staff.id(), "5D", front, pkg, null, null, null).deliveryId(), 20);   // under 1 h
        minutesOld(deliveries.log(building, staff.id(), "6E", front, pkg, null, null, null).deliveryId(), 90);   // 1 h or more
        minutesOld(deliveries.log(building, staff.id(), "7F", front, pkg, null, null, null).deliveryId(), 180);  // 2 h or more

        String page = mvc.perform(get("/desk").with(user(new AppUserDetails(staff)))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(StringUtils.countOccurrencesOf(page, "class=\"desk-card is-long\"")).isEqualTo(1);
        assertThat(StringUtils.countOccurrencesOf(page, "class=\"desk-card is-very-long\"")).isEqualTo(1);
        assertThat(StringUtils.countOccurrencesOf(page, "class=\"desk-card\"")).isEqualTo(1);
    }

    private void minutesOld(UUID deliveryId, long minutes) {
        jdbc.sql("UPDATE delivery SET received_at = :t WHERE id = :id")
                .param("t", OffsetDateTime.now().minusMinutes(minutes)).param("id", deliveryId).update();
    }
}
