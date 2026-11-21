package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.BuildingRepository;
import com.foyeros.registry.RegistryService;
import com.foyeros.security.AppUserDetails;
import com.foyeros.testsupport.ResidentLogins;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserRepository;
import com.foyeros.user.UserService;

/**
 * The navigation bar marks the page you are on (aria-current), and the manager's "Manage the building" drop-down
 * opens by itself on a setup page. Checked on the rendered pages, for each kind of person. Each test's changes
 * are rolled back.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class NavMarkerAccessTest {

    private static final String PASSWORD = "correct horse battery";
    private static final Pattern MARKED_LINK = Pattern.compile("aria-current=\"page\"[^>]*>([^<]+)</a>");

    @Autowired private MockMvc mvc;
    @Autowired private UserService users;
    @Autowired private UserRepository userRepository;
    @Autowired private BuildingRepository buildings;
    @Autowired private RegistryService registry;
    @Autowired private PasswordEncoder encoder;

    private RequestPostProcessor manager;
    private RequestPostProcessor staff;
    private RequestPostProcessor handyman;
    private RequestPostProcessor resident;

    private static RequestPostProcessor as(AppUser person) {
        return user(new AppUserDetails(person));
    }

    @BeforeEach
    void createPeople() {
        UUID building = buildings.create("Building A", "America/New_York").id();
        manager = as(users.createUser(building, "Mia Manager", "mia@example.com", PASSWORD, Role.MANAGER));
        staff = as(users.createUser(building, "Sid Staff", "sid@example.com", PASSWORD, Role.STAFF));
        handyman = as(users.createUser(building, "Hal Handyman", "hal@example.com", PASSWORD, Role.HANDYMAN));
        var rae = registry.addResident(building, registry.addUnit(building, "7R").id(), "Rae Resident",
                "rae@example.com", "", "EMAIL");
        resident = as(ResidentLogins.create(users, userRepository, encoder, building, rae.id(),
                "Rae Resident", "rae@example.com", PASSWORD));
    }

    private String page(String path, RequestPostProcessor who) throws Exception {
        return mvc.perform(get(path).with(who)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** The words of every link the page marks as the current one. */
    private static List<String> marked(String page) {
        List<String> names = new ArrayList<>();
        Matcher matcher = MARKED_LINK.matcher(page);
        while (matcher.find()) {
            names.add(matcher.group(1).trim());
        }
        return names;
    }

    @Test
    void staffSeeExactlyOneLinkMarkedAndItIsTheirPage() throws Exception {
        assertThat(marked(page("/desk", staff))).containsExactly("Desk");
        assertThat(marked(page("/deliveries/new", staff))).containsExactly("Log a delivery");
        assertThat(marked(page("/history", staff))).containsExactly("History");
        assertThat(marked(page("/registry", staff))).containsExactly("Registry");
        assertThat(marked(page("/maintenance", staff))).containsExactly("Maintenance");
        assertThat(marked(page("/maintenance/new", staff))).containsExactly("Enter a request");
        assertThat(marked(page("/password", staff))).containsExactly("Change password");
    }

    @Test
    void aHandymanSeesTheirOwnPageMarked() throws Exception {
        assertThat(marked(page("/maintenance", handyman))).containsExactly("Maintenance");
        assertThat(marked(page("/maintenance/new", handyman))).containsExactly("Enter a request");
    }

    @Test
    void aResidentSeesTheirOwnPageMarked() throws Exception {
        assertThat(marked(page("/my/requests", resident))).containsExactly("My requests");
        assertThat(marked(page("/my/requests/new", resident))).containsExactly("Report a problem");
    }

    @Test
    void theMarkIsOnTheLinkNotJustSomewhereOnThePage() throws Exception {
        String page = page("/desk", staff);

        assertThat(page).contains("href=\"/desk\" aria-current=\"page\">Desk</a>");
        assertThat(page).doesNotContain("href=\"/history\" aria-current");
    }

    @Test
    void aManagersSetupPagesMarkTheirOwnLinkAndOpenTheDropDown() throws Exception {
        String overview = page("/manager/overview", manager);
        assertThat(marked(overview)).containsExactly("Overview");
        assertThat(overview).contains("<details open=\"open\">");

        assertThat(marked(page("/manager/registry", manager))).containsExactly("Manage registry");
        assertThat(marked(page("/manager/lists/doors", manager))).containsExactly("Doors");
        assertThat(marked(page("/manager/lists/item-types", manager))).containsExactly("Item types");
        assertThat(marked(page("/manager/lists/carriers", manager))).containsExactly("Carriers");
        assertThat(marked(page("/manager/lists/categories", manager))).containsExactly("Categories");
        assertThat(marked(page("/manager/accounts", manager))).containsExactly("Accounts");
    }

    @Test
    void theDropDownStaysClosedOnTheManagersOrdinaryPages() throws Exception {
        String desk = page("/desk", manager);

        assertThat(marked(desk)).containsExactly("Desk");
        assertThat(desk).contains("<summary>Manage the building</summary>").doesNotContain("<details open");
    }

    @Test
    void everyManagerLinkIsStillThereIncludingTheNewOverview() throws Exception {
        String desk = page("/desk", manager);

        assertThat(desk).contains("href=\"/manager/overview\"").contains("href=\"/manager/registry\"")
                .contains("href=\"/manager/lists/doors\"").contains("href=\"/manager/accounts\"");
    }

    @Test
    void peopleWhoAreNotManagersAreNeverShownTheManagerLinks() throws Exception {
        for (RequestPostProcessor person : List.of(staff, handyman)) {
            String page = page("/maintenance", person);
            assertThat(page).doesNotContain("/manager/").doesNotContain("Manage the building");
        }
        assertThat(page("/my/requests", resident)).doesNotContain("/manager/");
    }
}
