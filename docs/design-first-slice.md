# First slice design (draft for the founder's review)

Drafted 2026-11-20. **Nothing here is decided until the founder says so.** What the founder told us is in `docs/domain-notes.md`. Everything below is my proposal. Where a choice belongs to the founder it is listed in section 7 with my recommendation. Nothing in this design is tested yet. Decided so far (2026-11-20): D1, D3, D6 and D7 in section 7, plus the fact that one door equals one storage area.

## 1. What the first slice covers
**In:**
- **Deliveries:** anything dropped off at the desk for a resident (packages, food, flowers, envelopes, medication). Log it, notify the resident by email (or not, if the resident chose no notice), hand it off, close it.
- **Resident registry:** each unit and the residents who live in it.
- **History:** every delivery, closed ones included, searchable from a phone.
- **Maintenance requests:** residents file them, the handyman checks them, and staff and managers can follow and update them (decision D7).
- **Sign-in** for staff, the handyman, managers and residents. Residents see only their own unit's maintenance requests.

**Out, for later:** residents seeing their deliveries, text messages (the founder said "not for now"), offline mode, photos (the founder wants them eventually, so the design must not block them), calendar, reservations, announcements, key tracking, inventory and equipment, reports beyond simple lists, native phone apps, integrations.

**Who uses it:** staff (the people on shift), the handyman, managers and residents. The founder calls the manager role the "resident manager". Whether off-site property managers also need access is not known. Residents get delivery notices by email and sign in only to file and follow their own maintenance requests (D7).

## 2. How the design speaks to the five errors
This is my reading of how each error could be made harder. It reduces them, it does not remove them, and none of it is tested.

| Error the founder confirmed | What the design does about it |
|---|---|
| Wrong unit | After a unit is chosen, the residents who live there are shown, so a mismatch is easier to notice. A later unit change is recorded in the history. |
| Never logged | Cannot be prevented by software. The design makes logging fast, so skipping it is less tempting: scan or type, then "log another" with the door remembered. |
| Never closed | Every open item shows how long it has waited. Handoff closes all of a unit's open items in one step. |
| Wrong place | Each delivery records which storage area it is in. Moving it to the other area is recorded. The founder chose area only (D3), so where a package sits inside an area is still not recorded. This error is only partly addressed. |
| Wrong person | Handoff shows who the delivery is for and records who picked it up, with an "ID checked" tick. It cannot stop a careless handoff, but it leaves a record. |

## 3. Data model
**Rules that apply to every table**
- **One building per row.** Every row carries a building id and every query filters by it. A "property" is a building row, so one system can serve several properties without mixing their data.
- **History is append-only.** Changes are recorded as events that are never edited or deleted. The current status is also stored on the delivery so lists stay fast.
- **Nothing is hard-deleted.** Records are marked void or inactive. (Resident data and retention need a policy later.)
- **Times** are stored in UTC and shown in the building's time zone.
- **Ids** are UUIDs. This keeps the door open for creating records on a device later (offline), without building offline now.

| Table | What it holds | Why it exists |
|---|---|---|
| `building` | name, time zone | The tenant. Keeps buildings separate. |
| `area` | building, name ("Front door", "Back door") | One door and its storage space. The founder said each door had its own storage and staff chose the door when logging. The founder confirmed that one door equals one storage area. |
| `unit` | building, label ("5D", unique per building) | Where residents live. |
| `resident` | building, unit, full name, email, phone, notice choice (email or none), active | The registry. Only what the job needs: name, email, phone. |
| `user` | building, name, email, password hash, role (resident, staff, handyman or manager), resident record (only for residents), active | Everyone who signs in. A resident's sign-in is linked to their registry record, which is how the system knows which unit's requests they may see. |
| `item_type` | building, name, active | What was dropped off. The building defines the list. |
| `carrier` | building, name (UPS, FedEx, USPS, DHL, Amazon, Other), active | Who delivered it. Kept apart from the item type so staff pick two simple things instead of one long list. |
| `delivery` | building, unit, area, item type, carrier (optional), tracking code (optional), note (optional), status (open, closed, void), received at/by, closed at/by, picked up by resident or by name, ID checked | One thing held at the desk. |
| `delivery_event` | delivery, type, time, user (empty for the system), details | The history: received, unit changed, moved, notified, notice failed, handed off, reopened, voided, note. |
| `notification` | building, delivery, resident, channel (email for now), status (queued, sent, failed, or skipped when the resident chose no notice), attempts, last error, times | One notice per resident. A failure is visible, never silent. |
| `maintenance_category` | building, name | The building's own list of request types. |
| `maintenance_request` | building, unit (empty for a common area), place (text), category, title, description, urgency level, status (new, in progress, done, cancelled), reported by resident (optional, since a common-area issue may not belong to one resident), created by (the resident, or the staff member who entered it for them), assigned to, times | One repair or service request. |
| `maintenance_event` | request, type, time, user, details | Its history: created, status changed, assigned, comment, reopened. |

**How they connect:** a building has areas, units, users, item types, carriers and categories. A unit has residents. A delivery belongs to one unit and one area. A delivery has many events and many notifications. A maintenance request belongs to a unit or a place, and has many events.

**Later:** when texts are added, the resident record gains a consent field and `notification` gains a text channel. I expect little else to change.

**Unverified:** whether a scanned label gives a usable tracking number, and whether the carrier can be worked out from it. Tracking code and carrier stay optional until it is tested on real labels.

## 4. Screens (phone first; the same app runs on the desk computer)
A bottom bar on the phone with Desk, Log, History, Maintenance and More. This is a proposal, not a drawing.

1. **Sign in.** Email and password.
2. **Desk (home).** Open deliveries as a list grouped by unit, with the unit that has waited longest at the top (D5). Each row shows the unit, its residents, how many items are open, and how long the oldest has waited. Tapping a row opens that unit's items and the hand-off (my addition). Filter by door and item type. Search by unit or name. A banner appears if any resident notice failed.
3. **Log a delivery.** Door (remembered from last time), then unit (type a few characters, residents shown), then item type, then carrier, then save. Scanning fills the tracking code. A warning appears if the same tracking code is already open. After saving it shows "Notice sent to …" or "Notice failed, tap to retry", and stays ready for the next one. A small counter handles several items for one unit.
4. **Hand off.** Pick a unit, see its open items (all ticked), choose who picked up (residents of that unit, or "someone else" and a name), tick "ID checked" if it applies, then confirm. This closes the ticked items together.
5. **Delivery detail.** Status, unit, residents, storage area, and the full timeline. Works for closed items. Actions: hand off, move, change unit, reopen, void.
6. **History.** Search open and closed deliveries by unit, resident name, tracking code and date. Closed items are included by default and labelled. This is the phone fix for the founder's biggest gripe.
7. **Maintenance (handyman, staff, managers).** A list (filters: assigned to me, status, urgency), a new-request form (staff can fill it in on a resident's behalf, and the history records who entered it), and a detail page with a timeline, status change, assignment and comments.
8. **Registry.** Units and residents. Managers add, edit and deactivate, create resident sign-in accounts, and can import a list from a CSV file. Staff see names and units only (D6). *(Built 2026-11-20: managers add, edit and deactivate units and residents; staff see names and units only; managers create resident sign-in accounts from a registry record, on the Accounts page. CSV import is not built yet.)*
9. **Settings (managers).** Doors, item types, carriers, maintenance categories, users.
10. **Resident screens.** *(Built 2026-11-20 with a temporary password instead of an emailed invite; see below.)* Sign in through an emailed invite, sent when the resident manager creates the account. The resident sets their own password. A "My requests" list, a new-request form (the unit is filled in automatically; a category, an urgency level and a description), a detail page showing the status and comments, and a notification setting (email or none). A resident sees only their own unit's requests and nothing else in the system. My proposal: the request form tells residents to phone the desk for an emergency, since a form may not be read in time.

**Built 2026-11-20 (deliveries), where it differs from this draft:**
- Staff and managers handle deliveries; handymen and residents cannot see them.
- A duplicate open tracking code is **blocked** with a message pointing at the existing delivery, not just warned. A database rule backs this up, and the code can be reused once the first delivery is handed over.
- Logging is two steps (unit, then details) so the residents of the unit are shown before saving (D4). Type-ahead, barcode scanning and big tap-friendly buttons are for the interaction polish pass.
- Item types and carriers are manager-editable lists, with starting defaults.
- Notices are recorded as queued, skipped (with the reason) or cancelled, and the Desk says when email sending is not set up. Actual sending waits for an email provider.
- Changing a delivery's unit cancels the wrong unit's unsent notices and queues the right unit's.
- Each delivery's history can only be added to: the database refuses changes and deletions.
- A unit with deliveries waiting cannot be deactivated.

**Built 2026-11-20 (accounts), a change from this draft:** the draft planned resident accounts created by invitation by email. For staff and handymen the founder decided the manager ("the boss") creates the account directly, and chose a system-generated temporary password over the manager picking one. The manager sees it once, the person must choose their own at first sign-in, and deactivating or resetting an account signs the person out on their next click. Every account action is recorded in an append-only history. Resident accounts were built the same way (see the next section); invitations can be added once email exists.

**Built 2026-11-20 (maintenance requests and resident accounts), where it differs from this draft:**
- **Resident accounts** are created by the manager from a registry record, using the email on that record, with the same one-time temporary password the person must replace at first sign-in. The account is tied to the record (the database requires it, and allows one account per record). That record's unit is the only thing a resident can see. Deactivating a resident in the registry switches off their sign-in in the same transaction and records it; the account cannot be switched back on while the resident is marked as moved out; the per-request check signs them out on their next click.
- **A resident sees only requests for their unit made since their account was created.** I added this so a new tenant who is given an account for a re-let unit does not read the previous tenant's requests. A second resident in a unit who gets an account later will not see requests from before it; the first can tell them.
- **A resident never sees who a request is assigned to, which staff member changed its status, or internal notes.** They see what happened, not who did it. The one exception: a note a worker deliberately shares shows the author's name, because a message from "someone" is odd. Whether that is right is for the founder to say. A resident can add notes and can cancel a request only while it is New.
- **Who may do what:** residents file for their own unit; staff, handymen and managers enter requests for a unit or for a place such as the Lobby (the request is tied to the unit, not to a single resident); the handyman and manager change the status; staff cannot (my default: the desk reports and follows up, the handyman decides when work starts and ends); the manager assigns any active handyman or manager, a handyman can only take a request for themselves or put back their own.
- **Statuses:** New, In progress, Done, Cancelled. A done request can be reopened (the fix did not hold); a cancelled one cannot. Urgency is required; the four level names are still my proposal.
- **Notes** from workers are internal unless "Show this note to the resident" is ticked (my default). A request is limited to 200 history entries so it cannot be flooded.
- **Categories** are a manager-edited list, with a starting list (Plumbing, Electrical, Heating and cooling, Appliance, Locks and keys, Pests, Walls, paint and floors, Other).
- **"OK to enter if nobody is home"** is a yes/no on each request. It is my proposal, not something the founder has said their building used.
- **The history can only grow:** the database refuses changes and deletions of maintenance history. The database also refuses a request that points at another building's unit, category or person, or that names a resident who does not live in the request's unit.
- **Not built:** photos, notices to the resident when the status changes (email is a placeholder), an emergency path beyond the page telling the resident to phone the desk or 911, and a way for a resident to change their unit.

### Built 2026-11-20 (look and feel, a first pass)
Every choice here is mine, made after the founder saw the plain pages and asked for styling; the founder can change any of it. It is not a brand: no name treatment, logo or icons yet.
- **Plain and calm, phone first.** System fonts at 17 px, a blue for the main action, red only for errors and emergencies, amber for the one-time temporary password, green for "saved". It follows the device's light or dark setting. Colours are named values in one place at the top of `static/css/app.css`.
- **Urgency and status are labelled badges** (Emergency in solid red, Urgent in solid orange). The words are always shown, so colour is never the only signal.
- **Tap size.** The main buttons are at least 44 px tall and full-width on a phone. The navigation pills and the buttons inside table rows are smaller (about 38 px) on purpose, so the bar stays short; that trade-off is mine.
- **The navigation bar** shows the person's own links as pills ("Log a delivery" is emphasised for staff, "Report a problem" for residents). The manager's six setup links sit in a "Manage the building" drop-down (a plain HTML element, no script). The links and who sees them are unchanged; the server still decides who may open what.
- **Hard to undo looks different:** Deactivate, Void and Cancel buttons are red outlines.
- **Wide tables:** a table with five or more columns scrolls sideways inside itself on a phone and the page never does. Emails and tracking codes may break anywhere; ordinary words never split.
- **Not done:** marking the current page in the navigation bar, a cue on the Desk for a delivery that has waited too long (the D5 trial list), tables that turn into stacked cards on a phone, a friendly error page, a name or logo, and icons. (The current-page marker, the long-wait cue and the friendly error page were built later the same day; see below.)

### Built 2026-11-20 (a color-coded Desk)
The founder's direction: the Desk must make "which type of package it is and where it belongs" stand out at once, color coded so it catches the eye, and the whole app must be simple enough for someone who is not comfortable with technology. These are my choices for it; the founder can change any.
- **Two tags on every delivery:** a solid colored tag for **what** it is (the item type) and an outlined colored tag for **where** it is (the door). Solid versus outlined, as well as the printed name, tells them apart, so two entries sharing a color are still distinguishable and color is never the only signal.
- **The colors belong to the building's own doors and item types,** because each building defines those lists. A manager can change any color. A new entry gets the first color nobody is using. The palette is fixed at eight (blue, teal, green, gold, orange, pink, purple, gray) so the page can always draw it; there is no red, because red means an error or an emergency.
- **The Desk is a list of cards, not a table.** Each card has the unit in large type, a dark pill with the total ("3 items"), who lives there, how long the oldest item has waited, the items, and a plain **Hand over** button. A card is still one unit, oldest wait first (decision D5, still a trial).
- **How the items are laid out (changed after the founder said several packages for one apartment looked like "more and more symbols").** The items are grouped by door: one colored band per door, with the door's name printed once at the start of the band, and inside it a tag for each kind of item with its count first in a small circle ("2 Package", "1 Food"). Every tag has a number, even when it is 1, so the pattern is always the same and the numbers add up to the pill. The pill is dark on purpose, not one of the palette's colors, so it is never mistaken for a door or an item type.
- **Logging uses big colored buttons** for the door and what it was, instead of drop-down lists: one tap each, the chosen one filled in and ticked, and the same colors staff will then see on the Desk.
- **The same two tags appear** on the hand-over page, a delivery's page and History.
- **What I read into the request:** "where it belongs" as the storage door (the founder's building kept front-door and back-door packages apart). If they meant something more, such as the unit's floor, that is still to ask.
- **Not done:** a swatch picker instead of a drop-down of color names. (A cue for a long wait and a manager-chosen list order came next; see below.)

### Built 2026-11-20 (list order and a long-wait banner)
The founder asked for "Desk cue and list order", which were the two gaps I had listed after the color work. My choices, which the founder can change:
- **The manager chooses the order of every list** (doors, item types, carriers, maintenance categories) with **Move up** and **Move down** buttons, not drag and drop: they work without any script and are easy to find. The number beside each name is its place. New entries go at the bottom. Staff see that order on the Log a delivery buttons, in the drop-downs, and on the Desk.
- **Existing buildings were given a sensible order:** doors in the order they were created, and the starting item types, carriers and categories in their usual order (Package first) with anything else after. Before this the lists were alphabetical, which put Package, the most common item type, last of five.
- **The Desk lays out doors and item types in the list order on every card,** so a card always reads the same way ("Front door" band first, "Package" first inside it). This replaced "the door with the longest-waiting item first" inside a card. The cards themselves are still ordered longest wait first, which is what the banner below supports.
- **A long-wait banner across the top of a card.** When the unit's oldest item has waited 24 hours or more, an orange **Long wait** banner runs across the top of the card and the card gets a thick orange edge; at 72 hours or more it is a red **Very long wait**. The words are always printed, so color is never the only signal. The two limits are settings (`foyeros.desk.long-wait-hours` and `foyeros.desk.very-long-wait-hours`), the same for every building for now. **24 and 72 hours are my guess**; I do not know how long a package normally sits in the founder's building, and that is the first thing to ask.
- **The banner follows the oldest item,** so a unit with one old package and several new ones still shows it, which is the point: something is overdue there.
- **Not done:** setting the limits per building from a page; reordering by dragging; moving an entry more than one place at a time.

### Built 2026-11-20 (an Overview for managers, and four small helps)
The founder asked for something they could review rather than steer. I picked four things that make the product easier to trust and to use; every choice is mine and the founder can change any.
- **An Overview page for managers** (the first link in "Manage the building"). It answers "how are we doing?" at a glance: what is waiting now and for how long, how many units have a long wait (same limits as the Desk banners), where it is waiting (by door and by item type, in the same colors and order), what arrived and was handed over each of the last 14 days, how fast items were handed over, and how many maintenance requests are open at each urgency. It shows counts and times only, never a resident's name or contact detail, so it can be shown to a board or opened on a shared screen. Days are the building's own days. "Typical" is the median, so one very old package does not distort it; the average and the longest are printed beside it. Managers only for now (a question for the founder: should a head of staff see it too?). Not built: choosing a date range, downloading, or anything per person (who handed over the most), which would be about staff rather than the building and needs the founder's say.
- **A plain page when something fails.** An expired sign-in form, a wrong link or a fault on our side shows a short explanation in words, a note that nothing was changed where that is true, and a button back to the start page. It never shows the address that failed, a database message or an exception name, which would only confuse people and could help an attacker.
- **The navigation bar marks the page you are on,** a dark pill in the stylesheet and "current page" for screen readers. The manager's drop-down opens by itself on a setup page, so a manager can see where they are. Look-alike addresses never match.
- **Suggestions in the unit box on Log a delivery.** As staff type, the browser offers matching units with who lives there, so a wrong unit is easier to spot before saving and the unit label need not be remembered exactly. It uses the browser's own suggestion list rather than a script (the site's policy blocks inline scripts, and one fewer script is one fewer thing to break). Names only; never another building's units.

### Built 2026-11-21 (a second look pass: desktop space and a professional header)
The founder said the desktop version wasted screen space, and then that the pill-shaped navigation looked too much like a phone app for software used in corporate settings and by high-income residents. My choices; the founder can change any of them.
- **Use the screen.** The content column grows from about 960 px to about 1,300 px, with side margins that grow with the screen; a phone still uses the whole width. Sentences stay a readable length (about 46 rem); tables, cards and two-column areas use the full width.
- **The Desk fills the screen.** Cards sit in as many columns as fit (up to three on a big monitor, one on a phone), so about nine are visible instead of three. Each card chooses its layout from its own width, so it works as one of three columns and as a wide row alone. Phone layout unchanged.
- **Two columns where a page has two natural halves:** the Overview (the numbers and the where-it-waits on top, the 14 days beside how-fast and open requests), Log a delivery (the choices left, the details right, so the whole form is on screen), the hand-over page (waiting items left, who collected right), and the delivery, maintenance and resident request pages (facts and history left, actions and notes right). Everything stacks into one column on a phone.
- **Tables and forms:** History is one line per delivery on a wide screen; the names-only Registry is a grid of unit tiles; a box and its button, or several short fields, share a line; a row of buttons (the status changes) sits side by side. A page title can carry its main button beside it.
- **A professional header on a wide screen.** A dark navy bar carries the name, who is signed in and Sign out. Below it a row of plain text tabs has a line under the current page (replacing the dark pill), with the one main action as a solid button at the right end and, for managers, "Manage the building" as a tab that opens a second row of smaller tabs. Corners are softer-square (less rounded) throughout. On a phone the links stay as larger rounded buttons, because they are easier to tap; the founder chose to keep it that way (2026-11-21).
- **Not done:** a colour theme chosen with the founder (the navy is my choice), a logo or wordmark, stacked-card tables on a phone, and a look at it on a real large monitor and a real phone (I checked a 1,440 px and a 900 px window, a 375 px window by measurement and one screenshot, and dark mode on the Overview).

### Built 2026-11-21 (an Add item button on every Desk card)
The founder pointed out that adding another item for a unit that already has some meant tapping Hand over and then "Log another" on the hand-over page. They asked for an add button at the top right of each Desk card, keeping the one on the hand-over page. I agreed. My choices; the founder can change any of them.
- **One tap.** Each Desk card has an outlined **Add item** button at its top right. It opens Log a delivery at the details step (door, what it is, carrier) with the unit already chosen, so nobody types the unit again. It is the same address the hand-over page's button already used (`/deliveries/new?unit=...`), so there is no new server logic and the permissions are unchanged (staff and managers).
- **Hand over stays the main button.** It is still the big solid one. Add item is outlined and the same height (at least 44 px), so the card still reads "Hand over" first and thirty cards do not become thirty loud buttons.
- **Where it sits.** On a phone the unit is on the left and the names sit on the right with Add item right under them, in the room beside the unit's count and wait (so long names are never squeezed). On a card about 25 rem wide or more it moves up beside the names at the top right. On a wide card it is above Hand over, the same width, at the right end. The tab order follows the screen, top to bottom.
- **Wording.** "Add item" on the Desk card, and the hand-over page's "Log another for this unit" is now "Add item" too. The "Log another for this unit" link that appears after saving a delivery is unchanged.
- **After saving** you land on Log a delivery, ready for the next one, as before (not back on the Desk).
- **Not done:** a look at it on a real phone, and what it feels like with many cards.

## 5. Security (the first priority)
- Passwords are stored as salted bcrypt hashes, never in plain text, and need at least 12 characters. Five wrong passwords in a row lock the account for 15 minutes. The sign-in form gives one generic failure message, so it cannot be used to find out which emails have accounts. *(Built 2026-11-20.)*
- Sessions use cookies that scripts cannot read (HttpOnly) and that are not sent on cross-site posts (SameSite=Lax), with CSRF protection and a new session id at every sign-in. A person stays signed in until 8 hours of inactivity. The Secure flag and HTTPS-only come with deployment and are not set yet. *(Built 2026-11-20, except Secure/HTTPS.)*
- Roles are enforced on the server for every action. Hiding a button is not security.
- Every query is scoped to the user's building. Tests will try to read another building's data and must fail.
- The registry is the most sensitive data. Phone numbers and emails are visible to managers only (D6, decided).
- Resident emails and notices contain the least possible: no item type, no names of other residents, nothing in URLs or logs that identifies a resident.
- **Resident accounts (added by D7) are the largest new security surface,** because residents are the most numerous and least trained users. Accounts are created only by the resident manager. *(Built 2026-11-20 with a one-time temporary password the manager sees and the resident must replace at first sign-in, instead of the emailed invitation described here. Until the resident changes it, the manager could sign in as them; the forced change, the one-time display and the account history are the mitigations.)* Nobody can sign up on their own. Password reset goes through the manager until email exists. A resident can reach only their own unit's requests, enforced on the server and covered by tests that try to read another unit's request. Residents never see the registry, deliveries, other units or staff details. A wrong email in the registry would send an invite to the wrong person, so the manager must check addresses during setup.
- **Text messages are out for now.** If added later they would send a resident's phone number to an outside text-message provider, need the resident's own opt-in, and a STOP reply would have to switch texts off. As I understand it, US carriers require businesses that send texts to register, which can take time. I have not checked the current requirements and this is not legal advice.
- Backups are encrypted, and a restore is tested before anyone relies on them.

## 6. What can be measured from this design
- The history already holds mistake signals: voids, reopens, unit changes, moves and failed notices, counted per shift.
- Seconds per delivery would need the Log screen to record when it opened. I would add that only if the founder wants that measure.
- "Findable" can be tested directly: how many taps from a phone to an item's full history.

## 7. Decisions for the founder
Each had my recommendation. All seven are now decided (2026-11-20). Where the founder chose differently from my recommendation, it says so.

- **D1. Staff logins. DECIDED 2026-11-20: individual logins.** A shared login would make "who closed this?" unanswerable. How a shared desk computer switches users quickly is a later design question.
- **D2. Resident notices. DECIDED 2026-11-20: each resident chooses email or no notice. Texting is out for now.** The founder first chose email, text, both or none, then removed texting the same day. That matches my original recommendation of email only for now. A resident who chose no notice shows on the delivery as "no notice, by choice", so it is not mistaken for a failure. The wording of notices was not decided. My default is generic wording (see the smaller choices).
- **D3. Storage detail. DECIDED 2026-11-20: storage area only.** No shelf or spot and no printed labels for now, so the `spot` table is dropped. Where a package sits inside an area is still not recorded, so within an area it stays a pile. The design does not address that.
- **D4. Show resident names. DECIDED 2026-11-20: yes,** at intake and handoff, listing every resident of the unit, because a unit can have several.
- **D5. Desk layout. DECIDED 2026-11-20, as a trial: a list grouped by unit, sorted oldest first.** This is my original recommendation. The founder first chose a flat list in the order logged with filters for grouping, then switched to this one. Each row shows the unit, its residents, how many items are open, and how long they have waited. I read "sorted oldest first" as the unit whose oldest open item has waited longest at the top, and "how long they've waited" as the wait of that oldest item. The tile board is not used. Because this is a trial it may change after real use, and since the screens are server-side templates, changing the layout later should be cheap.
- **D6. Who sees resident contact details. DECIDED 2026-11-20:** the resident manager can see phone number and email. Workers see only the name, plus the unit it belongs to, which they need to log a delivery. There is no "reveal on request" for staff. **Consequence to confirm:** if a notice fails because an email is wrong, staff see the resident's name and the failure but not the address, so they would have to tell the manager to fix it. I read your answer as a design choice. If it also describes how the old building software worked, that is not recorded.
- **D7. Maintenance in the first version. DECIDED 2026-11-20: residents enter their own requests and the handyman checks them.** This replaces my recommendation, which was staff-entered requests. The cost is real: resident accounts are now in the first slice, with the security work in section 5, and there is a new handyman role. Settled inside D7 on 2026-11-20: the resident manager creates resident accounts; photos are wanted eventually but stay out of the first build; urgency levels are required; staff can enter a request on a resident's behalf. Still open: what the urgency levels are called. My proposal is Low, Normal, Urgent and Emergency. I have not seen how your building named them.

**Smaller choices I defaulted (change any):** UUID ids; one building per user account; CSV import for the registry; staff can reopen a delivery but only managers can void one, and both are recorded; times shown in the building's time zone; notices use generic wording such as "A delivery is waiting at the front desk", with no item type or carrier; email is on by default; registry rules (built 2026-11-20): unit labels are free text up to 20 characters, unique per building ignoring case; units, residents and doors are deactivated, never deleted; a unit with active residents cannot be deactivated; a resident needs an email only if they choose email notices; the database itself refuses a resident whose building differs from their unit's; listings load the whole building and are searched in Java.

## 8. Facts still missing from the founder
1. (Answered: individual logins, D1.) Did the old system also give each person their own login?
2. (Decided in D6: staff see names only.) Did staff ever need to contact a resident themselves, and how often?
3. What happened at shift change? What stayed open or got dropped?
4. Did the system ever go down, run slowly or fail to send a notice?
5. What did maintenance requests look like (categories, "OK to enter", urgency), and who filed them?
6. How many units did the building have, and how many staff per shift were maintenance rather than front desk?
7. How long did scan-in and manual entry take, and which fields were required?
8. Could you observe or test a prototype in a real building?
9. What did the handyman do after checking a request (fix it, order parts, call a vendor)? Did he use the old building software himself?
10. Did doormen or porters also deal with maintenance requests, for example taking them by phone or in person?
11. What were the urgency levels called, and did requests carry an "OK to enter if not home" choice?
12. (Decided in D7: the resident manager creates accounts.) Did that match how the old building software worked?
13. Could residents in your building choose how they were notified, and by which channels?
