# Domain notes: what the founder knows about working in a building

Started 2026-11-19. Tags: **[founder]** is the founder's own statement, **[inference]** is my reading, still to be confirmed with the founder.

## The incumbent software's screens
Two screenshots of the incumbent software's screens were studied on 2026-11-19. At the founder's request (2026-11-20) the screenshots and the analysis of them were deleted and are not part of this repository (the `research/` and `docs/reference/` folders stay in `.gitignore` as a safeguard). The main lessons from them (a glanceable board, color by type, a wait time, closed items reachable on a phone) are reflected in the design notes below and in `docs/design-first-slice.md`.

## What the founder told us (2026-11-19) [founder]

**Role and workload**
- The founder was a porter/doorman, working at the front door or the back door, taking deliveries for residents.
- 3-5 workers were on at a time.
- Volume swung from about 5 packages to about 50 (the founder did not say per shift or per day).
- The building was residential. The founder wrote that "they owned the" and the sentence is cut off, so I do not know what was owned. If residents owned their units it would be a condo or co-op, but that is a guess. Co-op, condo or rental and the number of units are not confirmed.
- The founder does not want the product locked to that kind of building.

**Intake (a package arrives)**
- A staff member scans the package in and stores it.
- If it is not scanned, they enter it by hand as an event: they choose the event type, who it is to be delivered to, and "more" (the other fields were not listed).

**Handoff (a resident comes)**
- Staff check the event list for the package.
- If it is on the list, they retrieve it, hand it to the resident, then close the event.
- To confirm who someone was, staff used a registry in the app: every apartment, with each resident's name, phone number and email.
- In practice staff were usually familiar with the residents. The founder said that if an ID was necessary "it was fine", which I read as asking for ID was accepted, though the wording is ambiguous.
- The founder did not mention a signature or photo at handoff, so I do not know whether either was captured.

**Storage**
- Packages sat in "a somewhat organized pile" or on unlabeled shelves.
- Staff wrote the apartment number on each package in marker (Sharpie).
- The front door and the back door had separate storage areas.
- When logging an event, staff could select whether the package came in through the front or the back door.
- The founder confirmed one door equals one storage area (2026-11-20).

**Notification**
- Residents were notified automatically.

**Losses**
- Items were "really only lost by human error."
- The kinds of human error the founder confirmed: delivering to the wrong unit, a package never logged, an event never closed, a package put in the wrong place, and a package handed to the wrong person. The founder said "exactly the human errors you listed" in reply to a list that held these five, so I read it as all five. Correct this if one does not apply.

**Buildings**
- The founder believes 1020, 1030 and 1050 are separate properties (a belief, not confirmed).

**Biggest gripe with the incumbent software**
- Closed events could not be viewed in the mobile app. To check them, staff had to sign in on the desktop.
- On the desktop, closed events were easy to reach: sign in, then choose "Closed events" in the filter to turn them on. "Turn them on" suggests closed events were hidden by default (my inference). So the gripe is that the phone app had no way to do this, not that the desktop steps were hard. The founder's message ended unclearly ("and so in"), so I took the rest as the whole answer. The filter list on the old event screen did not show a "Closed events" choice, so it may have sat under an advanced search.
- The mobile app was probably the staff app, since the founder was staff. Their earlier short reply, "The staff app sign in", was ambiguous and named no modules.
- The founder needed to look up closed events for all three reasons I offered: a resident saying a package never arrived, a check at shift change, and a manager's request. How often each came up is not known.
- This is from the founder's time in the building. I have not verified whether the incumbent's mobile app still works this way today.

**Scope of the app**
- The app was more than events. It also had maintenance requests, a calendar and "plenty of other tools a building might need."
- The founder shared a second reference image (a dated site map of the old software). They say it looks outdated but gives a decent idea of features that could be useful.
- Asked which modules they used on shift, the founder said "all of them really." So their usage does not narrow what to build first, and a priority still has to be chosen.
- Maintenance requests were entered by residents, for the handyman to check (2026-11-20).

## What this tells us [inference, to confirm]
- **The core loop has four steps:** intake (scan or manual entry), store, notify (automatic), hand off and close. This matches the package-log slice proposed earlier.
- **Notification was not the pain point.** It was automatic, and the founder did not describe it failing. A better product gains little by reinventing it, but it must not do worse, and a failed send should be visible.
- **Losses came from people, so that is where "more reliable" can help.** The software cannot remove human error but can make the confirmed errors harder: wrong unit, never logged, never closed, wrong place, wrong person at handoff. How to do that is a design question for the founder, not yet answered.
- **Several people use one list at once.** With 3-5 staff and two doors, two people can log the same package or both think a package is someone else's job. Duplicates and "who has this?" are likely, though the founder has not said they happened.
- **Volume swings from 5 to 50, so the busy day sets the speed target.** A flow that feels fine at 5 packages can fall apart at 50. The measures in `CLAUDE.md` should be tested at the high end.
- **Two gaps in the loop to ask about:**
  - "If it was on the list" implies a package can be physically present without an entry. How was that handled?
  - Storage is now answered (see "Storage"). The shelves were unlabeled, so a shelf is unlikely to have been recorded. Only the door was.
- **The record and the physical package were linked only by handwriting.** The unit was written on the package in marker and typed into the list. A wrong or unreadable unit, a missing entry and a package in the wrong place are all failures of that link, which is where the five errors meet. Whether to replace handwriting (for example with a label printed at intake, or a storage spot recorded) is a design decision for the founder. I have not proposed a solution.
- **Finding a package at pickup meant searching a pile.** That gets slower on a 50-package day.
- **The door is a real distinction in the work,** because storage was separate for each door. A new design would need to keep it.
- **Closed events are the history, and the old mobile app hid it.** A package's record after handoff is how you answer "did this go out, and to whom?" Not seeing it on a phone meant signing in on a desktop to answer that. On the desktop it took a sign-in and one filter change, so the cost was switching devices, not a long process. This fits the goal in `CLAUDE.md` that every item has a history from arrival to handoff. Why staff needed closed events, and how often, is not yet known.
- **Staff mobility may matter.** The work moves between two doors and two storage areas, so a phone is plausibly the device staff have in hand. That is a guess until the founder says who carried a phone and what for.
- **Closed-event history does three jobs:** settling a resident's claim that a package never arrived, checking what went out at shift change, and answering a manager's request. Each needs a quick answer to "what happened to this item, and when?" That gives the goal of a history from arrival to handoff a concrete shape.
- **The package log needs the resident registry.** Automatic notification means the system must know who lives in each unit and how to reach them (name, phone, email). So even a package-only first slice includes a unit and resident list. That list is also what staff used to confirm identity.
- **The registry is the most sensitive data in the product.** It holds a name, phone number and email for every resident. Who can see it, and whether staff phones can, is a security question. It fits the guardrail in `CLAUDE.md` to collect only what the job needs.
- **Identity at handoff leaned on familiarity.** Staff knew the residents, with a registry lookup and an ID check when needed. That sits next to "handed to the wrong person" being one of the five errors. How often it happened is not yet known.
- **Scope is a real decision.** The incumbent software covers far more than packages. A product that only logs packages may not replace it for a manager choosing a platform. Starting with the front desk and the registry, and adding other modules later, is one option. That choice is the founder's.
- **Scanning raises an integration question:** what the scanner reads (the carrier barcode?) and what it fills in on the event.
- **"Reliable" is still undefined.** The founder has named no outage, slowness or failed send, only human error. Do not assume uptime is the pain point until asked.

## What the founder said after seeing the first working version (2026-11-20) [founder]
- **The idea is good and the plain look was "very primitive".** After the first styling pass: "it looks good."
- **The Desk must make two things stand out at once: which type of package it is, and where it belongs.** They said the incumbent software is strongly color coded so it catches the user's eye right away, and this app needs the same effect. The Desk at that point showed only a unit, names, a count and a wait, with no type or door at all.
- **Goal: simple enough that someone who is not from the age of tech can use it.** Many front desk staff are not comfortable with software, so every feature should be obvious at a glance and take few taps. I took this as a product principle, not just a Desk request (see "Product goals" in `CLAUDE.md`).
- **Not a copy.** We take the lesson (color helps the eye find the right thing fast), not the incumbent's actual colors or layout; see the "reference, not copy" principle. The palette and tags are our own design (`docs/design-first-slice.md`).
- **After the color-coded Desk (2026-11-20): "it looks good", but "it is currently hard to tell that there are multiple packages per apartment, it just looks like more and more symbols being thrown there".** The first version showed a small "x2" beside a tag and repeated the door beside every item. The count has to be unmistakable for someone glancing at it. I changed it to a large "3 items" pill per unit, one colored band per door (the door named once), and the number first in each tag ("2 Package"). The founder has not yet seen that version.
- **To ask about the long-wait banner (built 2026-11-20):** how long does a package normally sit in your building, and when does it become a problem (a day, three days, a week)? I guessed 24 and 72 hours. Is it the same for food, medication or flowers (which may need to move faster)?
- **To ask about the Overview (built 2026-11-20):** which numbers would a manager or board actually look at (I guessed what is waiting, how long, arrivals and hand-overs per day, how fast, open requests)? Is 14 days the right window? Should anyone besides the manager (a head of staff, a board member) see it? Did the founder's building ever need a report, and what was in it?
- **Still to ask:** which colors the founder's building would pick for which item types and doors, whether "where it belongs" meant the storage door (what I built) or something else as well, and whether a long wait should stand out in color too.

## Still open (answers go here)
1. Finish the sentence "they owned the ...", and roughly how many units did the building have? Was the 5-to-50 swing per shift or per day?
2. Exact steps and time for scan-in versus manual entry. Which fields were required in manual entry, and what was the most annoying part?
3. (Answered: see "Losses" above.) Which of the five errors happened most often, and what was the cost?
4. (Answered: see "Storage" above.)
5. (Partly answered: registry lookup, familiarity, ID when needed.) Was a signature or photo ever captured at handoff?
6. What did the colours mean to staff, and did people memorize them? Did anyone use the old software's print option, and for what?
7. What happened at shift change? What stayed open too long or got dropped?
8. Did the system ever go down, run slowly, or fail to send a notification, and what did staff do then?
9. Who chose the software, who paid, and what would it take to switch?
10. Could you observe or test a prototype in a real building?
11. (Answered: the founder used all of them.) Which would you want first in a replacement, and which did the manager or board use that you did not?
12. (Answered: all three reasons; see "Biggest gripe".) How often did each come up? Who carried a phone on shift?
