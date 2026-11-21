package com.foyeros.setup;

import java.io.Console;
import java.util.Arrays;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * Runs only when the app is started with the option --create-manager. It asks questions at the
 * keyboard, creates a building and its first manager, and then exits instead of staying up as a web
 * server. The password is typed at a hidden prompt, so it never appears in a file, a command line,
 * a shell history or a log.
 *
 * Run it from a normal PowerShell window (see README.md), because it needs a real keyboard.
 */
@Component
class SetupRunner implements ApplicationRunner {

    private final FirstManagerSetup setup;
    private final ConfigurableApplicationContext context;

    SetupRunner(FirstManagerSetup setup, ConfigurableApplicationContext context) {
        this.setup = setup;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!args.containsOption("create-manager")) {
            return; // an ordinary start: do nothing
        }
        int exitCode = askAndCreate();
        System.exit(SpringApplication.exit(context, () -> exitCode));
    }

    private int askAndCreate() {
        Console console = System.console();
        if (console == null) {
            System.err.println("This command needs a keyboard. Run it from a PowerShell window.");
            return 1;
        }
        char[] password = null;
        char[] repeat = null;
        try {
            console.printf("Create a building and its first manager.%n");
            String buildingName = console.readLine("Building name: ");
            String timeZone = console.readLine("Building time zone (for example America/New_York): ");
            String managerName = console.readLine("Manager's full name: ");
            String managerEmail = console.readLine("Manager's email (used to sign in): ");
            password = console.readPassword("Password (at least 12 characters, hidden): ");
            repeat = console.readPassword("Repeat the password: ");
            if (password == null || repeat == null || !Arrays.equals(password, repeat)) {
                console.printf("The two passwords do not match. Nothing was created.%n");
                return 1;
            }
            setup.createBuildingWithManager(buildingName, timeZone, managerName, managerEmail, new String(password));
            console.printf("Done. %s can now sign in with %s.%n", managerName, managerEmail);
            return 0;
        } catch (RuntimeException e) {
            // Validation problems (bad email, short password, unknown time zone, duplicate email) have
            // readable messages. Nothing is saved when this happens.
            console.printf("Nothing was created: %s%n", e.getMessage());
            return 1;
        } finally {
            if (password != null) {
                Arrays.fill(password, ' ');
            }
            if (repeat != null) {
                Arrays.fill(repeat, ' ');
            }
        }
    }
}
