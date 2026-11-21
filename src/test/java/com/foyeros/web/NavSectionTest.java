package com.foyeros.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Which link of the navigation bar each address belongs to (no server, no database). */
class NavSectionTest {

    @ParameterizedTest
    @CsvSource({
            "/desk,                          desk",
            "/deliveries/new,                log",
            "/deliveries/unit/123,           desk",
            "/deliveries/123,                desk",
            "/history,                       history",
            "/maintenance,                   maintenance",
            "/maintenance/123,               maintenance",
            "/maintenance/new,               enter",
            "/registry,                      registry",
            "/my/requests,                   mine",
            "/my/requests/123,               mine",
            "/my/requests/new,               report",
            "/manager/overview,              manage-overview",
            "/manager/registry,              manage-registry",
            "/manager/units/123,             manage-registry",
            "/manager/residents/123/edit,    manage-registry",
            "/manager/lists/doors,           manage-doors",
            "/manager/lists/item-types,      manage-item-types",
            "/manager/lists/carriers,        manage-carriers",
            "/manager/lists/categories,      manage-categories",
            "/manager/accounts,              manage-accounts",
            "/password,                      password"
    })
    void everyPageBelongsToTheLinkPeopleWouldExpect(String path, String section) {
        assertThat(NavSection.of(path)).isEqualTo(section);
    }

    @ParameterizedTest
    @CsvSource({
            "/maintenance2",
            "/desks",
            "/historyx",
            "/passwords",
            "/manager2/lists/doors",
            "/login",
            "/"
    })
    void aLookAlikeAddressBelongsToNothing(String path) {
        assertThat(NavSection.of(path)).isEmpty();
    }

    @Test
    void aMissingAddressBelongsToNothing() {
        assertThat(NavSection.of(null)).isEmpty();
        assertThat(NavSection.of("")).isEmpty();
    }

    @Test
    void theNewPagePrecedesItsParentSoLogADeliveryIsNotTheDesk() {
        // "/deliveries/new" is below "/deliveries" (the Desk's pages) but is its own link; the same for the two "new" request pages.
        assertThat(NavSection.of("/deliveries/new")).isNotEqualTo(NavSection.of("/deliveries/5"));
        assertThat(NavSection.of("/maintenance/new")).isNotEqualTo(NavSection.of("/maintenance/5"));
        assertThat(NavSection.of("/my/requests/new")).isNotEqualTo(NavSection.of("/my/requests/5"));
    }
}
