package com.foyeros.setup;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.foyeros.building.Building;
import com.foyeros.building.BuildingRepository;
import com.foyeros.lookup.LookupService;
import com.foyeros.user.AppUser;
import com.foyeros.user.Role;
import com.foyeros.user.UserService;

/**
 * Creates a building together with its first manager. Someone has to be able to sign in before anyone
 * can create other accounts, so this is how a new building starts. It is separate from the command-line
 * prompts (SetupRunner) so it can be tested without a keyboard.
 */
@Service
public class FirstManagerSetup {

    private final BuildingRepository buildings;
    private final UserService users;
    private final LookupService lookups;

    public FirstManagerSetup(BuildingRepository buildings, UserService users, LookupService lookups) {
        this.buildings = buildings;
        this.users = users;
        this.lookups = lookups;
    }

    /**
     * Both rows are saved together or not at all: if the manager's details are rejected, no building
     * is left behind.
     */
    @Transactional
    public AppUser createBuildingWithManager(String buildingName, String timeZone,
                                             String managerName, String managerEmail, String managerPassword) {
        Building building = buildings.create(buildingName, timeZone);
        AppUser manager = users.createUser(building.id(), managerName, managerEmail, managerPassword, Role.MANAGER);
        lookups.seedDefaults(building.id()); // starting item types and carriers; the manager adds the doors
        return manager;
    }
}
