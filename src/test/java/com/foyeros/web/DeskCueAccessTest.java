package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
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
 * The Desk's long-wait banner over real requests, with the standard limits (24 and 72 hours). The ages are set
 * with comfortable margins, so the tests do not depend on the exact second they run. Each test's changes are
 * rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DeskCueAccessTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired private MockMvc mvc;
    @Autowired private UserService users;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;
    @Autowired private LookupService lookups;
    @Autowired private DeliveryService deliveries;
    @Autowired private JdbcClient jdbc;

    private UUID buildingA;
    private AppUser staffUser;
    private RequestPostProcessor staff;
    private UUID front;
    private UUID pkg;

    @BeforeEach
    void createABuildingWithADoorAndAnItemType() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        staffUser = users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF);
        staff = user(new AppUserDetails(staffUser));
        front = lookups.add(LookupKind.DOOR, buildingA, "Front door").id();
        pkg = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Package").id();
    }

    /** Logs a delivery for the unit (creating it if needed) and makes it arrive this many hours ago. */
    private void deliveryHoursOld(String unit, long hours) {
        if (registry.staffUnit(buildingA, unit).isEmpty()) {
            registry.addUnit(buildingA, unit);
        }
        UUID id = deliveries.log(buildingA, staffUser.id(), unit, front, pkg, null, null, null).deliveryId();
        jdbc.sql("UPDATE delivery SET received_at = :t WHERE id = :id")
                .param("t", OffsetDateTime.now().minusHours(hours)).param("id", id).update();
    }

    private String desk() throws Exception {
        return mvc.perform(get("/desk").with(staff)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void aCardGetsABannerOnlyWhenItsOldestItemHasWaitedTooLong() throws Exception {
        deliveryHoursOld("5D", 2);
        deliveryHoursOld("6E", 30);
        deliveryHoursOld("7F", 80);

        String page = desk();

        assertThat(StringUtils.countOccurrencesOf(page, "class=\"desk-card\"")).isEqualTo(1);        // 5D: nothing special
        assertThat(StringUtils.countOccurrencesOf(page, "class=\"desk-card is-long\"")).isEqualTo(1); // 6E
        assertThat(StringUtils.countOccurrencesOf(page, "class=\"desk-card is-very-long\"")).isEqualTo(1); // 7F
        assertThat(StringUtils.countOccurrencesOf(page, "class=\"desk-flag\"")).isEqualTo(2);
        assertThat(page).contains(">Long wait</div>").contains(">Very long wait</div>"); // said in words, not only color
    }

    @Test
    void theBannerFollowsTheOldestItemNotTheNewestOne() throws Exception {
        deliveryHoursOld("5D", 80);
        deliveryHoursOld("5D", 1);

        String page = desk();

        assertThat(StringUtils.countOccurrencesOf(page, "class=\"desk-card is-very-long\"")).isEqualTo(1);
        assertThat(StringUtils.countOccurrencesOf(page, "class=\"desk-flag\"")).isEqualTo(1);
    }

    @Test
    void aDeskWithNothingOldHasNoBannerAtAll() throws Exception {
        deliveryHoursOld("5D", 3);
        deliveryHoursOld("6E", 20);

        String page = desk();

        assertThat(page).doesNotContain("desk-flag").doesNotContain("is-long").doesNotContain("is-very-long");
    }

    @Test
    void theLongestWaitStillComesFirst() throws Exception {
        deliveryHoursOld("5D", 2);
        deliveryHoursOld("7F", 80);
        deliveryHoursOld("6E", 30);

        String page = desk();

        assertThat(page.indexOf(">7F<")).isLessThan(page.indexOf(">6E<"));
        assertThat(page.indexOf(">6E<")).isLessThan(page.indexOf(">5D<"));
    }
}
