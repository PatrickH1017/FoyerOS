package com.foyeros.web;

/**
 * Works out which link of the navigation bar the person is "on", from the address of the page. The bar marks
 * that link so nobody has to wonder where they are. The names returned here are what nav.html compares against.
 * Pages that belong to a link count as that link: a unit's hand-over page is part of the Desk, a request's
 * page is part of Maintenance, and every setup page of a manager is part of the "Manage" drop-down.
 */
final class NavSection {

    private NavSection() {
    }

    /** The name of the link the page belongs to, or an empty string if it belongs to none (for example the sign-in page). */
    static String of(String path) {
        if (path == null) {
            return "";
        }
        if (is(path, "/deliveries/new")) {
            return "log";
        }
        if (is(path, "/deliveries") || is(path, "/desk")) {
            return "desk";
        }
        if (is(path, "/history")) {
            return "history";
        }
        if (is(path, "/maintenance/new")) {
            return "enter";
        }
        if (is(path, "/maintenance")) {
            return "maintenance";
        }
        if (is(path, "/registry")) {
            return "registry";
        }
        if (is(path, "/my/requests/new")) {
            return "report";
        }
        if (is(path, "/my/requests")) {
            return "mine";
        }
        if (is(path, "/manager/overview")) {
            return "manage-overview";
        }
        if (is(path, "/manager/lists/doors")) {
            return "manage-doors";
        }
        if (is(path, "/manager/lists/item-types")) {
            return "manage-item-types";
        }
        if (is(path, "/manager/lists/carriers")) {
            return "manage-carriers";
        }
        if (is(path, "/manager/lists/categories")) {
            return "manage-categories";
        }
        if (is(path, "/manager/accounts")) {
            return "manage-accounts";
        }
        if (is(path, "/manager")) {
            return "manage-registry"; // the registry, units and residents
        }
        if (is(path, "/password")) {
            return "password";
        }
        return "";
    }

    /** True if the path is this address or anything below it ("/maintenance" matches "/maintenance/12" but not "/maintenance2"). */
    private static boolean is(String path, String base) {
        return path.equals(base) || path.startsWith(base + "/");
    }
}
