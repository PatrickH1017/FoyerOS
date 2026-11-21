package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.foyeros.delivery.DeliveryService;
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
 * The colors of doors and item types over real requests: who may change them, what the manager's list page
 * and the Desk show, and that one building's manager cannot touch another building's. Each test's changes
 * are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ColorAccessTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired private MockMvc mvc;
    @Autowired private UserService users;
    @Autowired private UserRepository userRepository;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;
    @Autowired private LookupService lookups;
    @Autowired private DeliveryService deliveries;
    @Autowired private PasswordEncoder encoder;

    private UUID buildingA;
    private AppUser staffUserA;
    private NamedItem front;   // teal, the first door
    private NamedItem back;    // gold, the second door
    private NamedItem pkg;     // blue, the first item type
    private NamedItem carrier;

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
        staffUserA = users.createUser(buildingA, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF);
        staffA = as(staffUserA);
        handymanA = as(users.createUser(buildingA, "Hal Handyman", "hal@example.com", PASSWORD, Role.HANDYMAN));
        var rae = registry.addResident(buildingA, registry.addUnit(buildingA, "7R").id(), "Rae Resident",
                "rae@example.com", "", "EMAIL");
        residentA = as(ResidentLogins.create(users, userRepository, encoder, buildingA, rae.id(),
                "Rae Resident", "rae@example.com", PASSWORD));
        managerB = as(users.createUser(buildingB, "Max Manager", "max@example.com", PASSWORD, Role.MANAGER));

        front = lookups.add(LookupKind.DOOR, buildingA, "Front door");
        back = lookups.add(LookupKind.DOOR, buildingA, "Back door");
        pkg = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Package");
        carrier = lookups.add(LookupKind.CARRIER, buildingA, "UPS");
    }

    private String colorOf(LookupKind kind, UUID id) {
        return lookups.list(kind, buildingA).stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow().color();
    }

    // ---- Changing a color --------------------------------------------------------------------------------

    @Test
    void aManagerCanChangeADoorsColorAndTheListPageShowsIt() throws Exception {
        mvc.perform(post("/manager/lists/doors/" + front.id() + "/color").param("color", "PURPLE").with(csrf()).with(managerA))
                .andExpect(redirectedUrl("/manager/lists/doors"))
                .andExpect(flash().attribute("message", "Color changed."));

        assertThat(colorOf(LookupKind.DOOR, front.id())).isEqualTo("PURPLE");
        mvc.perform(get("/manager/lists/doors").with(managerA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("tag-purple")))
                .andExpect(content().string(containsString("Change color")));
    }

    @Test
    void onlyManagersCanChangeAColor() throws Exception {
        for (RequestPostProcessor notManager : new RequestPostProcessor[] {staffA, handymanA, residentA}) {
            mvc.perform(post("/manager/lists/doors/" + front.id() + "/color").param("color", "PURPLE")
                    .with(csrf()).with(notManager)).andExpect(status().isForbidden());
        }
        assertThat(colorOf(LookupKind.DOOR, front.id())).isEqualTo("TEAL");
    }

    @Test
    void aColorChangeWithoutTheSecurityTokenIsRejected() throws Exception {
        mvc.perform(post("/manager/lists/doors/" + front.id() + "/color").param("color", "PURPLE").with(managerA))
                .andExpect(status().isForbidden());
        assertThat(colorOf(LookupKind.DOOR, front.id())).isEqualTo("TEAL");
    }

    @Test
    void aColorOutsideThePaletteIsRefusedWithAMessageAndNothingChanges() throws Exception {
        mvc.perform(post("/manager/lists/doors/" + front.id() + "/color").param("color", "red").with(csrf()).with(managerA))
                .andExpect(redirectedUrl("/manager/lists/doors"))
                .andExpect(flash().attribute("error", "Choose a color from the list."));

        assertThat(colorOf(LookupKind.DOOR, front.id())).isEqualTo("TEAL");
    }

    @Test
    void carriersHaveNoColorControlAndRefuseOne() throws Exception {
        mvc.perform(get("/manager/lists/carriers").with(managerA))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Change color"))));
        mvc.perform(post("/manager/lists/carriers/" + carrier.id() + "/color").param("color", "BLUE").with(csrf()).with(managerA))
                .andExpect(status().isNotFound());
    }

    @Test
    void anotherBuildingsManagerCannotChangeThisBuildingsColor() throws Exception {
        mvc.perform(post("/manager/lists/doors/" + front.id() + "/color").param("color", "PURPLE").with(csrf()).with(managerB))
                .andExpect(status().isNotFound());

        assertThat(colorOf(LookupKind.DOOR, front.id())).isEqualTo("TEAL");
    }

    // ---- What the pages show ------------------------------------------------------------------------------

    @Test
    void theDeskShowsColoredTagsWithTheNamesAndAHandOverButton() throws Exception {
        NamedItem odd = lookups.add(LookupKind.ITEM_TYPE, buildingA, "<i>Odd</i>");
        var unit = registry.addUnit(buildingA, "5D");
        registry.addResident(buildingA, unit.id(), "Jane Smith", "", "", "NONE");
        deliveries.log(buildingA, staffUserA.id(), "5D", front.id(), pkg.id(), null, null, null);
        deliveries.log(buildingA, staffUserA.id(), "5D", front.id(), pkg.id(), null, null, null);
        deliveries.log(buildingA, staffUserA.id(), "5D", back.id(), odd.id(), null, null, null);

        mvc.perform(get("/desk").with(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("class=\"tag tag-blue\"")))     // Package: the first item type
                .andExpect(content().string(containsString("class=\"where tag-teal\"")))   // Front door: the first door
                .andExpect(content().string(containsString("class=\"where tag-gold\"")))   // Back door: the second door
                .andExpect(content().string(containsString("Front door")))
                .andExpect(content().string(containsString("Back door")))
                .andExpect(content().string(containsString("class=\"num\">2</span>")))       // two packages: the count comes first
                .andExpect(content().string(containsString("class=\"desk-count-number\">3</span>"))) // three items waiting in all
                .andExpect(content().string(containsString("class=\"door-row tag-teal\"")))  // one colored band per door
                .andExpect(content().string(containsString(">Hand over</a>")))             // the words on the button
                .andExpect(content().string(containsString("aria-label=\"Hand over to unit 5D\"")))
                .andExpect(content().string(containsString("&lt;i&gt;Odd&lt;/i&gt;")))    // a name with HTML shows as text
                .andExpect(content().string(not(containsString("<i>Odd</i>"))));
    }

    @Test
    void aUnitWithSeveralItemsShowsTheTotalAndEachDoorOnlyOnce() throws Exception {
        NamedItem food = lookups.add(LookupKind.ITEM_TYPE, buildingA, "Food");
        registry.addUnit(buildingA, "5D");
        registry.addUnit(buildingA, "6E");
        deliveries.log(buildingA, staffUserA.id(), "5D", front.id(), pkg.id(), null, null, null);
        deliveries.log(buildingA, staffUserA.id(), "5D", front.id(), pkg.id(), null, null, null);
        deliveries.log(buildingA, staffUserA.id(), "5D", front.id(), food.id(), null, null, null);
        deliveries.log(buildingA, staffUserA.id(), "5D", back.id(), pkg.id(), null, null, null);
        deliveries.log(buildingA, staffUserA.id(), "6E", back.id(), pkg.id(), null, null, null);

        String page = mvc.perform(get("/desk").with(staffA)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 5D has four items at two doors: the front door's band appears once (holding "2 Package" and "1 Food"),
        // not once per item, and the four are totalled.
        assertThat(StringUtils.countOccurrencesOf(page, "class=\"door-row tag-teal\"")).isEqualTo(1);
        assertThat(StringUtils.countOccurrencesOf(page, "class=\"door-row tag-gold\"")).isEqualTo(2); // 5D and 6E
        assertThat(page).contains("class=\"desk-count-number\">4</span>").contains("<span>items</span>");
        assertThat(page).contains("class=\"desk-count-number\">1</span>").contains("<span>item</span>");
        assertThat(StringUtils.countOccurrencesOf(page, "class=\"num\"")).isEqualTo(4); // 2 Package, 1 Food, 1 Package, 1 Package
    }

    @Test
    void everyDeskCardHasAnAddItemButtonThatOpensTheLogFormForThatUnit() throws Exception {
        registry.addUnit(buildingA, "5D");
        registry.addUnit(buildingA, "6E");
        registry.addUnit(buildingA, "A&B"); // a label with a character that must be encoded in the link
        deliveries.log(buildingA, staffUserA.id(), "5D", front.id(), pkg.id(), null, null, null);
        deliveries.log(buildingA, staffUserA.id(), "6E", front.id(), pkg.id(), null, null, null);
        deliveries.log(buildingA, staffUserA.id(), "A&B", front.id(), pkg.id(), null, null, null);

        String page = mvc.perform(get("/desk").with(staffA)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // One button per card, each to the log form for its own unit, with the words on the button.
        assertThat(StringUtils.countOccurrencesOf(page, ">Add item</a>")).isEqualTo(3);
        assertThat(page).contains("href=\"/deliveries/new?unit=5D\"")
                .contains("href=\"/deliveries/new?unit=6E\"")
                .contains("href=\"/deliveries/new?unit=A%26B\"")
                .contains("aria-label=\"Add item for unit 5D\"");

        // And that address goes straight to the details step (door and what it is), with the unit already chosen.
        mvc.perform(get("/deliveries/new").param("unit", "A&B").with(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"itemTypeId\"")));
    }

    @Test
    void aDeskWithNothingWaitingHasNoAddItemButton() throws Exception {
        registry.addUnit(buildingA, "5D");

        mvc.perform(get("/desk").with(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Nothing is waiting.")))
                .andExpect(content().string(not(containsString("Add item"))));
    }

    @Test
    void theHandOverPageStillOffersAddItemForThatUnit() throws Exception {
        var unit = registry.addUnit(buildingA, "5D");
        deliveries.log(buildingA, staffUserA.id(), "5D", front.id(), pkg.id(), null, null, null);

        mvc.perform(get("/deliveries/unit/" + unit.id()).with(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/deliveries/new?unit=5D\"")))
                .andExpect(content().string(containsString(">Add item</a>")));
    }

    @Test
    void theLogFormOffersBigColoredButtonsForTheDoorAndWhatWasDelivered() throws Exception {
        registry.addUnit(buildingA, "5D");

        mvc.perform(get("/deliveries/new").param("unit", "5D").with(staffA))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"areaId\"")))
                .andExpect(content().string(containsString("name=\"itemTypeId\"")))
                .andExpect(content().string(containsString("type=\"radio\"")))
                .andExpect(content().string(containsString("class=\"choice tag-teal\"")))
                .andExpect(content().string(containsString("class=\"choice tag-gold\"")))
                .andExpect(content().string(containsString("class=\"choice tag-blue\"")))
                .andExpect(content().string(not(containsString("<select name=\"areaId\""))));
    }

    @Test
    void choosingTheButtonsStillLogsTheDeliveryAtThatDoorAsTheItemType() throws Exception {
        registry.addUnit(buildingA, "5D");
        var form = mvc.perform(get("/deliveries/new").param("unit", "5D").with(staffA)).andReturn();
        var session = (org.springframework.mock.web.MockHttpSession) form.getRequest().getSession(false);
        String token = (String) form.getModelAndView().getModel().get("formToken");

        mvc.perform(post("/deliveries").session(session).with(csrf()).with(staffA)
                        .param("unit", "5D").param("areaId", back.id().toString())
                        .param("itemTypeId", pkg.id().toString()).param("formToken", token))
                .andExpect(redirectedUrl("/deliveries/new"));

        var row = deliveries.desk(buildingA, null, null, null).get(0);
        assertThat(row.items()).extracting(item -> item.areaName() + "/" + item.itemTypeName()).containsExactly("Back door/Package");
    }
}
