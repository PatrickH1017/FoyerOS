package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.foyeros.building.BuildingRepository;
import com.foyeros.lookup.LookupKind;
import com.foyeros.lookup.LookupService;
import com.foyeros.lookup.NamedItem;
import com.foyeros.registry.RegistryService;
import com.foyeros.security.AppUserDetails;
import com.foyeros.testsupport.ResidentLogins;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserRepository;
import com.foyeros.user.UserService;

/**
 * The manager's list order over real requests: who may change it, what the manager's page offers, and that
 * staff then see the same order on the Log a delivery screen. Each test's changes are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ListOrderAccessTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired private MockMvc mvc;
    @Autowired private UserService users;
    @Autowired private UserRepository userRepository;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;
    @Autowired private LookupService lookups;
    @Autowired private PasswordEncoder encoder;

    private UUID buildingA;
    private NamedItem front;
    private NamedItem back;
    private NamedItem side;

    private RequestPostProcessor managerA;
    private RequestPostProcessor staffA;
    private RequestPostProcessor handymanA;
    private RequestPostProcessor residentA;
    private RequestPostProcessor managerB;

    private static RequestPostProcessor as(AppUser person) {
        return user(new AppUserDetails(person));
    }

    @BeforeEach
    void createTwoBuildings() {
        buildingA = buildings.create("Building A", "America/New_York").id();
        UUID buildingB = buildings.create("Building B", "America/New_York").id();
        managerA = as(users.createUser(buildingA, "Mia Manager", "mia@example.com", PASSWORD, Role.MANAGER));
        staffA = as(users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF));
        handymanA = as(users.createUser(buildingA, "Hal Handyman", "hal@example.com", PASSWORD, Role.HANDYMAN));
        var rae = registry.addResident(buildingA, registry.addUnit(buildingA, "7R").id(), "Rae Resident",
                "rae@example.com", "", "EMAIL");
        residentA = as(ResidentLogins.create(users, userRepository, encoder, buildingA, rae.id(),
                "Rae Resident", "rae@example.com", PASSWORD));
        managerB = as(users.createUser(buildingB, "Max Manager", "max@example.com", PASSWORD, Role.MANAGER));

        front = lookups.add(LookupKind.DOOR, buildingA, "Front door");
        back = lookups.add(LookupKind.DOOR, buildingA, "Back door");
        side = lookups.add(LookupKind.DOOR, buildingA, "Side door");
        registry.addUnit(buildingA, "5D");
    }

    private List<String> doorNames() {
        return lookups.list(LookupKind.DOOR, buildingA).stream().map(NamedItem::name).toList();
    }

    private String page(String url, RequestPostProcessor person) throws Exception {
        return mvc.perform(get(url).with(person)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    // ---- Who may change the order --------------------------------------------------------------------

    @Test
    void aManagerCanMoveAnEntryUpAndTheListShowsTheNewOrder() throws Exception {
        mvc.perform(post("/manager/lists/doors/" + side.id() + "/move").param("direction", "up").with(csrf()).with(managerA))
                .andExpect(redirectedUrl("/manager/lists/doors"))
                .andExpect(flash().attribute("message", "Moved."));

        assertThat(doorNames()).containsExactly("Front door", "Side door", "Back door");
        String list = page("/manager/lists/doors", managerA);
        assertThat(list.indexOf("Side door")).isLessThan(list.indexOf("Back door"));
    }

    @Test
    void onlyManagersCanChangeTheOrderAndNotWithoutTheSecurityToken() throws Exception {
        for (RequestPostProcessor notManager : new RequestPostProcessor[] {staffA, handymanA, residentA}) {
            mvc.perform(post("/manager/lists/doors/" + back.id() + "/move").param("direction", "up")
                    .with(csrf()).with(notManager)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/manager/lists/doors/" + back.id() + "/move").param("direction", "up").with(managerA))
                .andExpect(status().isForbidden());

        assertThat(doorNames()).containsExactly("Front door", "Back door", "Side door");
    }

    @Test
    void anotherBuildingsManagerCannotChangeThisBuildingsOrder() throws Exception {
        mvc.perform(post("/manager/lists/doors/" + back.id() + "/move").param("direction", "up").with(csrf()).with(managerB))
                .andExpect(status().isNotFound());

        assertThat(doorNames()).containsExactly("Front door", "Back door", "Side door");
    }

    @Test
    void aBadDirectionIsRefusedWithAMessage() throws Exception {
        mvc.perform(post("/manager/lists/doors/" + back.id() + "/move").param("direction", "sideways").with(csrf()).with(managerA))
                .andExpect(redirectedUrl("/manager/lists/doors"))
                .andExpect(flash().attribute("error", "Choose up or down."));

        assertThat(doorNames()).containsExactly("Front door", "Back door", "Side door");
    }

    // ---- What the pages show --------------------------------------------------------------------------

    @Test
    void theManagersPageOffersMoveUpExceptOnTheFirstAndMoveDownExceptOnTheLast() throws Exception {
        String list = page("/manager/lists/doors", managerA);

        assertThat(StringUtils.countOccurrencesOf(list, ">Move up</button>")).isEqualTo(2);   // Back door and Side door
        assertThat(StringUtils.countOccurrencesOf(list, ">Move down</button>")).isEqualTo(2); // Front door and Back door
        assertThat(list).doesNotContain("Move Front door up").doesNotContain("Move Side door down");
        assertThat(list).contains("Move Back door up").contains("Move Back door down");
    }

    @Test
    void theOrderIsAvailableForEveryListNotOnlyDoors() throws Exception {
        lookups.add(LookupKind.CARRIER, buildingA, "UPS");
        lookups.add(LookupKind.CARRIER, buildingA, "FedEx");

        String carriers = page("/manager/lists/carriers", managerA);

        assertThat(carriers).contains(">Move up</button>").contains(">Move down</button>");
    }

    @Test
    void staffSeeTheDoorsOnTheLogFormInTheManagersOrder() throws Exception {
        mvc.perform(post("/manager/lists/doors/" + side.id() + "/move").param("direction", "up").with(csrf()).with(managerA));
        mvc.perform(post("/manager/lists/doors/" + side.id() + "/move").param("direction", "up").with(csrf()).with(managerA));

        String form = page("/deliveries/new?unit=5D", staffA);

        assertThat(doorNames()).containsExactly("Side door", "Front door", "Back door");
        assertThat(form.indexOf("Side door")).isLessThan(form.indexOf("Front door"));
        assertThat(form.indexOf("Front door")).isLessThan(form.indexOf("Back door"));
    }
}
