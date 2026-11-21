# FoyerOS

Operations software for staffed residential buildings. What works today: sign-in with roles, accounts the manager creates for staff, handymen and residents (with a temporary password the person must replace), the resident registry, doors, item types, carriers and maintenance categories, deliveries (log one, see the Desk, hand it over, correct mistakes) with a searchable History that works on a phone, and maintenance requests (a resident files one, the handyman works it, the resident follows it). Resident notices are recorded as "queued" but nothing sends them yet. The plan is in `docs/design-first-slice.md` and the project brief is `CLAUDE.md`.

## What you need
- **JDK 25** (the project targets Java 25; the machine has it).
- **PostgreSQL 19**, with the `foyeros` database and `foyeros_app` role from `db/setup-local.sql`, and the two user environment variables `FOYEROS_DB_USER` and `FOYEROS_DB_PASSWORD` (see `CLAUDE.md`). Without them the app and the database tests will not start.
- You do not need to install Maven. The wrapper script `mvnw.cmd` downloads the right version on first use.

## Run it (PowerShell, from this folder)
Run the tests (337 of them; most need the database):
```powershell
.\mvnw.cmd test
```
The database tests need PostgreSQL and the two variables, in a PowerShell window opened after you set them. Start the app, then open http://127.0.0.1:8080 in a browser. Stop it with Ctrl+C. Every page needs sign-in, so create the first manager (next section) first.
```powershell
.\mvnw.cmd spring-boot:run
```
The first run downloads Maven and the libraries, so it is slow. New database tables are created automatically the next time the app or the tests start.

## Create the first building and manager
Someone has to be able to sign in before anyone can create other accounts. This command asks for a building and its first manager, then exits. The password is typed at a hidden prompt, so it is never written to a file or a command line. It needs a real keyboard, so run it in a normal PowerShell window (with the database variables set), not through a script.
```powershell
.\mvnw.cmd -DskipTests package
```
```powershell
java -jar target\foyeros-0.0.1-SNAPSHOT.jar --create-manager --server.port=0
```
It asks for the building name, its time zone (for example `America/New_York`), the manager's name and email, and a password of at least 12 characters twice. If anything is rejected it says why and creates nothing. A new building starts with a default list of item types (Package, Food, Flowers, Envelope, Medication) and carriers (UPS, FedEx, USPS, DHL, Amazon, Other), and of maintenance categories (Plumbing, Electrical, Heating and cooling, Appliance, Locks and keys, Pests, Walls, paint and floors, Other). Existing buildings got the same lists when those tables were added. Running the command again creates another building with its own manager. `--server.port=0` stops it clashing with the app if that is already running.

## Try it
1. Sign in as the manager. **Manage the building** (the drop-down in the navigation bar), then **Doors**: add "Front door" and "Back door". **Item types** and **Carriers** hold the defaults and can be changed. Doors and item types each get a **color** (a new one is given a color nobody is using); change it with **Change color**. The colors show on the Desk. Each list also has an **order**: the number beside each name is its place, new entries go at the bottom, and **Move up** and **Move down** change it. Staff see the same order on the Log a delivery buttons, in the drop-downs, and for the doors and item types on every Desk card, so put the most used first.
2. **Manage registry**: add a unit (for example `5D`) and a resident or two. A resident who wants email notices needs an email address.
3. **Log a delivery**: type the unit, check the residents shown, tap the door and what it is (big colored buttons; the chosen one is filled in and ticked), pick the carrier if you like, then Save. The **Desk** now shows a card for the unit: its number in large type, a dark pill with how many items are waiting in all ("3 items"), who lives there, how long the oldest item has waited, then one colored band for each door (the door's name once, in capitals) holding a colored tag for each kind of item with its count in front ("2 Package", "1 Food"), and a **Hand over** button. When the oldest item has waited a day or more, a **Long wait** banner (orange) runs across the top of the card, and after three days **Very long wait** (red).
4. Click the unit on the Desk, tick the items, choose who picked up, and **Hand over**. The Desk empties, and **History** still finds the delivery, including from a phone.
5. Open a delivery's **Details** to see its full history, its notices, and the correction actions (move to another door, change unit, reopen, and for managers, void).
6. **Accounts** (managers): add a staff or handyman account with their name and email. A **temporary password is shown once**. Give it to the person. When they sign in with it they can only choose their own password; after that they reach the Desk. **Reset password** gives a new temporary one. **Deactivate** signs the person out on their very next click. The page also lists who did what to which account.

7. **Resident accounts** (managers, on the same **Accounts** page): every resident in the registry is listed. Press **Create account** next to a resident who has an email address. A temporary password is shown once, like the staff ones, and the resident signs in with the email on their registry record. If a resident moves out, deactivate them in **Manage registry**: their sign-in is switched off at the same moment and cannot be switched back on while they are marked as moved out.
8. **Maintenance, as a resident**: sign in as that resident (choose a password first). **Report a problem**: pick the kind, how urgent it is, a few words and optional details. The page tells them to phone the desk or 911 for a real emergency. **My requests** shows only their unit's requests made since their account was created, with what has happened (never who the request is assigned to, never internal notes, and no staff names on status changes; a note a worker chooses to share does show that worker's name). They can add a note, and cancel a request until work starts.
9. **Maintenance, as a worker**: **Maintenance** lists open requests, most urgent first and then oldest first, and filters by status, urgency, who it is assigned to, or a search. **Enter a request** lets staff file one for a unit (or for a place such as the Lobby). On a request: the handyman or manager changes the status and the manager assigns it (a handyman can only take or put back their own). Anyone who works in the building can add a note, which stays internal unless **Show this note to the resident** is ticked. **Categories** (managers) edits the kinds of problem.

## What each file is and why it exists

### Build and setup
| File | What it does |
|---|---|
| `pom.xml` | The build recipe: Java version, the libraries (web server, page templates, form validation, plain SQL access, Flyway migrations, the PostgreSQL driver, security, test tools), and the plugin that makes the app runnable. |
| `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties` | The Maven wrapper. It fetches Maven 3.10.1 from the official Maven repository on first use. |
| `src/main/resources/application.properties` | Settings: the app name, listening on this computer only (`127.0.0.1`), the database connection (the login comes from environment variables), session rules, the flag saying whether notices are sent, and the two limits for the Desk's "Long wait" and "Very long wait" banners (24 and 72 hours; the app refuses to start if they make no sense). |
| `db/setup-local.sql` | One-time script, run by you as the PostgreSQL superuser. Creates the limited `foyeros_app` role and the empty `foyeros` database. It sets no password. Separate from the migrations, which build the tables. |
| `.gitignore`, `.gitattributes` | Keep build output, editor files and local secrets out of git, and keep Windows line endings on `.cmd` files. |
| `src/main/java/com/foyeros/FoyerOSApplication.java` | The entry point. |
| `src/main/resources/static/css/app.css` | The one stylesheet for every page. Colours are named values at the top, so the look can change in one place; light and dark follow the device's setting. It is a file, not styling written inside pages, because the site's security policy ignores inline styles. It is the only public file, served at exactly `/css/app.css` (the sign-in page needs it before anyone is signed in). |

### Database migrations (`src/main/resources/db/migration/`)
Flyway runs each migration once, in order. Never edit one that has run; add a new one.
| File | What it does |
|---|---|
| `V1__create_building.sql` | The `building` table. |
| `V2__create_app_user.sql` | The accounts table: salted password hash, role, lockout fields. Email is unique ignoring case. |
| `V3__create_registry.sql` | Doors (`area`), `unit` and `resident`. Links include `building_id`, so the database itself refuses to mix buildings. |
| `V4__create_deliveries.sql` | Item types and carriers (with starting lists for existing buildings), `delivery`, the append-only `delivery_event` history, and `notification`. Includes the rules that a tracking code cannot be open twice, a closed delivery must say who collected it, and history rows cannot be changed or deleted. |
| `V5__account_passwords.sql` | Adds "must change password", "password changed at" and "created by" to accounts, and the append-only `account_event` history (created, reset, changed, deactivated, reactivated). |
| `V6__create_maintenance.sql` | Maintenance categories (with a starting list for existing buildings), the link from a resident account to its registry record (a resident account must have one, no other kind may, and a record has at most one account), `maintenance_request` and the append-only `maintenance_event` history. The links include the building and the resident's unit, so the database itself refuses a request that points at another building's unit, category or person, or names a resident who does not live in that unit. |
| `V7__color_tags.sql` | A `color` for each door and item type, from a fixed palette of eight names that the database enforces (any other value is refused). Existing doors get different colors in turn, and existing item types keep the starting colors (Package blue, Food orange, Flowers pink, Envelope green, Medication purple); any other item types cycle through teal, gold and gray. |
| `V8__list_order.sql` | A `position` for every door, item type, carrier and maintenance category, so a manager can choose the order staff see. Existing entries keep a sensible order: doors in the order they were created, and the starting item types, carriers and categories in their usual order (Package first) with any others after them. Entries that share a position fall back to alphabetical order, so none is ever hidden. |

### Sign-in and accounts
| File | What it does |
|---|---|
| `security/SecurityConfig.java` | The site-wide rules: sign-in required everywhere except the login page, who may open which section, security headers, and the password hasher. |
| `security/AppUserDetails.java`, `DbUserDetailsService.java`, `LoginAttemptListener.java` | Who is signed in (kept in the session), finding a person by email, and locking an account for 15 minutes after five wrong passwords. |
| `user/` (`Role`, `AppUser`, `PasswordPolicy`, `EmailAddress`, `LoginLimits`, `UserRepository`, `UserService`) | The four roles, one account row, the password and email rules, the lock limits (5 wrong passwords, 15 minutes), plain-SQL access, and the only place accounts are created. |
| `user/TemporaryPassword.java` | Makes the temporary passwords, like `K7QM-9XTD-RP4W-ZN3H`: 16 random characters (80 bits) with look-alike letters and digits left out. |
| `user/AccountService.java` | What a manager can do: create staff and handyman accounts, create a resident's account from their registry record, reset passwords, deactivate and reactivate. Never their own account or another manager's, and never another building's. A resident's account cannot be switched back on while the resident is marked as moved out. Each change is written to the account history. Only a hash of a temporary password is stored. |
| `user/ResidentAccountRow.java` | One line of the manager's resident list: the resident, their unit and email, and whether they have a sign-in that works. No password hash. |
| `user/PasswordService.java` | A person changing their own password. It needs the current one; wrong attempts count towards the same lock as wrong sign-ins. |
| `user/AccountRow`, `AccountStatus`, `AccountEventRow`, `AccountEventType`, `AccountEventRepository` | The manager's account list (it never carries a password hash), the three account states, and the append-only account history. |
| `security/AccountStatusChecker.java`, `AccountStatusFilter.java` | On every request from a signed-in person, ask the database whether the account still allows it. A deactivated, reset or role-changed account is signed out immediately, and a person on a temporary password can only reach the change-password page (and the one public stylesheet, which the check skips by exact path so that page is not left bare). |
| `setup/FirstManagerSetup.java`, `SetupRunner.java` | Creates a building and its first manager together (and its starting lists), and the `--create-manager` hidden-password prompts. |
| `building/` (`Building`, `BuildingRepository`) | A building and its plain-SQL access. |

### Registry (units and residents)
| File | What it does |
|---|---|
| `registry/` records (`Unit`, `Resident`, `NoticeChoice`, `UnitWithResidents`) | Plain holders. `Resident` has contact details, and only managers see it whole. |
| `registry/NameRow.java`, `UnitListing.java`, `ResidentChoice.java` | What staff may see: names, never email or phone. Their queries never select those columns. |
| `registry/UnitRepository.java`, `ResidentRepository.java` | Plain SQL. Every query includes `building_id = :buildingId`. |
| `registry/RegistryService.java` | The rules: cleaning input, unique labels, what can be deactivated (not while residents or deliveries are active), and who sees what. Deactivating a resident also switches off their sign-in, in the same transaction, and records it. |
| `registry/NotFoundException.java`, `NaturalOrder.java` | Becomes a 404 (another building's record looks missing), and sorts "2B" before "10A". |

### Lists (doors, item types, carriers, maintenance categories)
| File | What it does |
|---|---|
| `lookup/` (`LookupKind`, `NamedItem`, `LookupRepository`, `LookupService`) | One set of code for the four lists a building defines. Names are unique per building ignoring case, and entries are deactivated, never deleted. Also the starting lists. Doors and item types also have a color: `LookupService` gives a new one the first color in its list's order that nobody in the building is using, and lets a manager change it. Every entry has a position: new ones go last, `move` shifts one up or down a place (and renumbers the list 1, 2, 3 so the order is always written down), and every list a page shows comes back in that order. |
| `lookup/TagColor.java` | The fixed palette (blue, teal, green, gold, orange, pink, purple, gray). Red is left out on purpose, because red means an error or an emergency in this app. Each name needs a style in the stylesheet and a place in the database rule; `TagColorTest` checks all three agree. |
| `common/SqlLike.java` | Builds a safe "contains" search, so a typed `%` or `_` is an ordinary character. Used by the delivery History and the maintenance list. |

### Maintenance requests (`maintenance/`)
| File | What it does |
|---|---|
| `RequestStatus`, `Urgency`, `MaintenanceEventType` | The statuses (New, In progress, Done, Cancelled, with the allowed moves: a cancelled request stays cancelled, a done one can be reopened), the four urgency levels (Low, Normal, Urgent, Emergency; the names are a proposal), and the kinds of history entry. |
| `Actor.java` | Who is acting: account id, role, and for a resident the registry record. Built from the signed-in session, never from a form. |
| `RequestRow`, `RequestEventRow`, `Assignee`, `RequestFilter` | What the pages show and what the list can be narrowed by. Names only, no email or phone. |
| `MaintenanceRepository.java` | Plain SQL, every query limited to one building. Status changes only act on a request in the status the caller expects. The open list is ordered most urgent first, then oldest first. |
| `MaintenanceService.java` | All the rules, and the one place they are decided: a resident files for their own unit only and sees only that unit's requests made since their account was created; staff, handymen and managers enter requests (for a unit or a place), see all, and add notes (internal unless ticked); the handyman and manager change status; the manager assigns anyone, a handyman only themselves; a resident cancels only before work starts. A resident is never shown who a request is assigned to, which staff member changed its status, or internal notes (a note a worker chooses to share does show the author's name). Every change writes its history entry in the same transaction. A request is limited to 200 history entries so it cannot be flooded. |

### Deliveries (`delivery/`)
| File | What it does |
|---|---|
| `DeliveryStatus`, `EventType`, `NoticeStatus` | The states a delivery, a history entry and a notice can be in. |
| `DeliveryRow`, `DeliveryEventRow`, `NoticeRow`, `DeskAggregate`, `DeskItem`, `DeskDoor`, `DeskRow`, `HistoryFilter` | What the pages show, with names already looked up. None holds an email or phone. A delivery carries its door's and item type's colors. A `DeskItem` is one kind of thing waiting for a unit (item type, door, count), a `DeskRow` lists them, the one waiting longest first, and its `doors()` groups them by door (a `DeskDoor`) so the Desk prints each door once with its items beneath it. |
| `DeliveryRepository.java` | Plain SQL. The status-changing updates only act on a delivery in the expected status, so two people acting at once cannot overwrite each other. |
| `EventRepository.java`, `NotificationRepository.java` | History (add and read only) and notices. |
| `DeliveryService.java` | All the rules: logging, deciding who gets a notice, hand-over, reopen, void, move, change unit, the Desk and History queries. Every action also writes its history entry in the same transaction. |

### Pages (`web/` and `src/main/resources/templates/`)
| File | What it does |
|---|---|
| `DeskController`, `DeliveryController`, `HistoryController` | The Desk, logging and hand-over and corrections, and History. Staff and managers only. |
| `ManagerDeliveryController`, `ManagerListsController`, `ManagerRegistryController`, `ManagerAccountsController` | Manager-only: voiding, the lists (including changing a door's or item type's color, and moving an entry up or down), units and residents, and accounts. The temporary password is held in the session only for the one page view right after the action. |
| `PasswordController` | The change-password page, for anyone signed in. After a change the session ends and the person signs in again with the new password. |
| `MaintenanceController`, `ResidentRequestsController` | The workers' maintenance pages (`/maintenance`, staff, handymen and managers) and the resident's own (`/my/requests`, residents only). A resident never sends a unit or resident id; the service works it out from their account. After every change the page redirects, so a refresh cannot repeat it. |
| `RegistryController`, `HomeController`, `LoginController` | The names-only registry, "/" (it has no page: staff and managers go to the Desk, a handyman to the maintenance list, a resident to their requests), and the sign-in form. |
| `NavAdvice`, `NavInfo`, `Actors`, `RequestForm`, `Zones`, `Display`, `FormTokens`, `ResidentForm` | The navigation bar's details, building the maintenance Actor from the session, a request form kept after a mistake, time zones, times shown in the building's zone ("3 h 20 min"), one-time form tokens that stop a double-click filing two, and a kept form after a rejected save. |
| `WaitCue`, `WaitLevel` | Decide how long is too long for a delivery on the Desk. A unit whose oldest item has waited 24 hours or more gets a "Long wait" banner across its card, and 72 hours or more "Very long wait" (the limits are settings in `application.properties`, the same for every building for now). The banner says it in words as well as color. |
| `templates/` `desk`, `history`, `login`, `deliveries/` (`new`, `unit`, `detail`), `maintenance/` (`list`, `new`, `detail`), `my/` (`requests`, `new`, `detail`), `password`, `registry/list`, `manager/` (`registry`, `unit`, `resident-edit`, `lists`, `accounts`), `fragments/nav`, `fragments/tags` | The pages. `fragments/tags` draws the two colored tags (a solid one for what a delivery is, an outlined one for its door) in one place, so every page shows them the same way. On the Desk the solid tag has its count in a small circle in front of the name ("2 Package"); elsewhere it shows the name alone. Everything typed is escaped. Each links the stylesheet; none has styles or scripts written inside it. The navigation bar keeps the building-setup links in a "Manage the building" drop-down so it stays short on a phone. Urgency and status show as coloured labels with their words, so colour is never the only signal. |

### Tests (`src/test/java/com/foyeros/`, 337 in all)
| File | What it checks |
|---|---|
| `web/ListOrderAccessTest` (7) | Over real requests: only managers move entries (and not without the security token), another building's manager cannot, a bad direction is refused with a message, the page offers Move up except on the first and Move down except on the last (for every list, not only doors), and staff then see the doors on the Log a delivery form in the manager's order. |
| `web/DeskCueAccessTest` (4) | Over real requests, with the standard limits: a card gets a "Long wait" or "Very long wait" banner (in words) only when its oldest item has waited long enough, the banner follows the oldest item and not the newest, a Desk with nothing old has no banner, and the longest wait still comes first. |
| `web/DeskCueSettingsTest` (1) | Starts the whole app with limits of 1 and 2 hours instead of 24 and 72, to prove the limits really are settings that reach the page. |
| `web/WaitCueTest` (7) | No database. Exactly where "long" and "very long" begin (a limit counts as reached), a negative or missing wait is normal, the limits are settings, equal limits let the stronger level win, and nonsense limits are refused so the app will not start with them. |
| `web/ColorAccessTest` (10) | Over real requests: only managers change a color (and not without the security token), a color outside the palette is refused with a message, carriers and categories have no color control, another building's manager cannot touch this building's colors, the Desk shows the colored tags with their names, the count in front of each, the total for the unit and a Hand over button (a name containing HTML is shown as text), a unit with several items shows each door once and the right total ("4 items", "1 item"), the Log a delivery form offers colored buttons, and tapping them still logs the delivery at that door as that item type. |
| `delivery/DeskRowTest` (3) | No database. A Desk row groups its items by door: items at one door share one group, the door with the longest-waiting item comes first, nothing is lost or double counted, and a row with no items has no doors. |
| `lookup/TagColorTest` (8) | No database. The palette's names agree in all three places they live: the code, the database's CHECK rule in V7 and the stylesheet (light and dark). Every list with colors hands out the whole palette, red is not in it, and parsing accepts a palette name in any case and nothing else. |
| `lookup/ColorDatabaseRulesTest` (6) | The database's own rule, using raw SQL: a door or item type cannot hold a color outside the palette, a lowercase one, an empty one, or one slipped in by an update. |
| `web/StylesheetTest` (3) | No database. The stylesheet loads before anyone is signed in, only that one file is public (not the folder), and the security policy still allows only this site's own styles and never inline ones. |
| `web/TemplateHygieneTest` (5) | No server, no database. No page has an inline style, script or event handler (the browser would ignore them), every whole page links the stylesheet, and the stylesheet loads nothing from another site. It also checks it is looking at the real folder, so it cannot pass by accident. |
| `web/AccountAccessTest` (15) | Over real requests: only managers use the account screen, the temporary password is shown once, a person on it can only change it (and still gets the stylesheet, so that page is not bare), choosing a password ends the old session, and deactivating or resetting someone ends their live session on their next click. |
| `user/AccountServiceTest` (21), `user/PasswordServiceTest` (5) | The account rules, including resident accounts (created from a registry record, one per record, never for someone who has moved out, switched off when they move out and not switchable back on while moved out), building isolation, the account history (which cannot be changed or deleted), password changes, and lockout from wrong current passwords. |
| `maintenance/MaintenanceServiceTest` (33) | The maintenance rules: who may file, see, change status, assign and write notes; a resident sees only their own unit and only requests made since their account existed; internal notes, assignees and staff names never reach a resident; list order; search; the note cap; and that another building's requests cannot be reached. |
| `maintenance/MaintenanceDatabaseRulesTest` (19) | The database's own safeguards for maintenance and resident accounts, using raw SQL: buildings cannot be mixed, a resident must live in the request's unit, impossible states, history that cannot be changed or deleted, and the one-account-per-record rule. |
| `web/MaintenanceAccessTest` (31) | Over real requests: who may open which page, where each role starts, what the navigation shows, escaping, the forms (including double-submit and a resident trying to choose another unit), the resident sign-in lifecycle, and that moving out ends a live session on the next click. |
| `testsupport/ResidentLogins` | Not a test: a helper that makes a resident's sign-in the way the product does, for tests that need one. |
| `user/TemporaryPasswordTest` (5) | The temporary password's format, alphabet and uniqueness. No database needed. |
| `delivery/DeliveryServiceTest` (24) | The delivery rules, the Desk (including what is waiting, where, and in which colors, following the same filters as the counts, and laid out in the manager's list order), History, notice handling, and building isolation (including the Desk-items query on its own). |
| `delivery/DeliveryDatabaseRulesTest` (9) | The database's own safeguards, using raw SQL: buildings cannot be mixed, duplicate open tracking codes, impossible states, and history that cannot be changed or deleted. |
| `delivery/DeliveryRepositoryTest` (3), `web/DisplayTest` (4), `registry/NaturalOrderTest` (4), `user/PasswordPolicyTest` (4) | Pure Java checks, no database. |
| `web/DeliveryAccessTest` (21) | Who may do what with deliveries over real requests, what each page shows (never an email or phone), double-submit protection, and building isolation. |
| `web/RegistryAccessTest` (13), `registry/RegistryServiceTest` (14) | The same for the registry. |
| `lookup/LookupServiceTest` (26) | The lists, their order and their colors. Order: new entries go last, the starting lists are in their usual order (Package first), an entry moves up or down one place (and the first cannot go up nor the last down), every list can be reordered, positions are renumbered 1, 2, 3, tied positions stay alphabetical, a bad direction is refused, another building's entry cannot be moved (checked on the query itself too). Colors: new entries get different colors in turn, the first unused one even after a change, the colors start again once all eight are taken, a color can only be changed to a palette name, carriers and categories have none, another building's entry cannot be changed, and the starting item types have distinct colors. |
| `security/LoginIntegrationTest` (15) | Real sign-in: wrong passwords, lockout, expiry, deactivated accounts, security tokens, sign-out, escaping, headers. |
| `user/UserServiceTest` (5), `setup/FirstManagerSetupTest` (3), `building/BuildingRepositoryTest` (4), `web/HomeControllerTest` (4), `FoyerOSApplicationTests` (1) | Accounts, first-manager setup (including the starting lists), buildings, where "/" sends each role, and that the whole app starts. |

## Not here yet
Sending the notices (it needs an email provider to be chosen, and it will also be needed to tell a resident when their request changes), a "forgot my password" page for people to use themselves (it needs email, so for now a manager resets it), importing the registry from a CSV file, photos on maintenance requests, barcode scanning, a friendly error page (a sign-in form that has gone stale shows a plain 403 page), and a faster type-ahead for the unit. The styling is a first pass: wide tables still scroll or squeeze on a phone, the long-wait limits (24 and 72 hours) are my guess and the same for every building, a manager cannot set them from a page yet, and the current page is not marked in the navigation bar. Commits happen when you ask.
