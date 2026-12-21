# Stickler build run: Phase 2b verification through Phase 6 prep

This is a plan for one long, mostly unattended run. Work through the stages below in order. Misi will do one round of hands-on testing at the end, using the reports this run produces.

## How to run every stage

1. **Plan briefly.** Write the stage's plan as a short section in `docs/build-log.md`. No approval needed.
2. **Build in small slices.** One feature at a time, with unit tests. Run `./gradlew assembleDebug test` after each slice and commit with a clear message. Keep `main` green: never commit or push a failing build or failing tests.
3. **Test with the agent.** Run the `phase-tester` subagent for the stage's phase. It writes `docs/test-reports/phase-<N>.md`.
4. **Fix.** Fix every Blocker and Major finding, then run `phase-tester` again. Do at most two fix rounds; list anything still open as a known issue in the report.
5. **Close the stage.** Tag it (`git tag phase-<N>`), push commits and tags, and add a short handoff note to `docs/build-log.md`: what was built, what's open, and where to resume. That way the run can continue after `/clear`, `claude --continue`, or a crash.

## Rules for an unattended run

- **The spec is the source of truth.** Where it's unclear, choose the option most consistent with docs/SPEC.md, add it to the spec's decisions log marked "(Claude, pending Misi's review)", and keep going.
- **Stop and wait for Misi only for:** anything needing accounts, passwords, signing keys, payment or the Play Console; deleting user data or rewriting git history; or a spec contradiction that would change how the product behaves.
- **Never commit secrets,** keystores or `keystore.properties`.
- **Respect CLAUDE.md,** including: no reads outside the project folder, and use the built-in Edit and Write tools rather than piped scripts.
- **Save memory.** Run at most one emulator at a time and only while testing: `Pixel_10a` (Android 17, API 37), the Pixel 6 (Android 12, API 31) and `Wear_OS_Small_Round`.
- **Keep the debug screen** and its short-timer presets in debug builds; they're what testing relies on.

## Stage A: verify Phase 2b (Stickler pane)

Phase 2b is committed but hasn't been reviewed or device-tested. Run `phase-tester` for Phase 2b against its gate, on both the Android 17 and Android 12 emulators:
- With the overlay permission on and Stickler closed, the pane appears over another app when a task is due.
- Done, Missed and Snooze on the pane work and clear the notification too.
- The pane shrinks to a bubble, snaps to an edge, expands on tap, and can be dragged but not closed.
- After a restart, the pane comes back for a due task **without the app being opened**.
- With the permission off, reminders arrive as notifications exactly as in Phase 1.

Fix, re-test, tag `phase-2b`.

## Stage B: Phase 3 (escalation, Missed, review)

First, compare the spec's reminder-surfaces table with what exists. Build the in-app "Now" screen and the Android 16+ Live Update status-bar chip in this stage if they're missing.

**Slice 1: event log and escalation**
- Write ReminderEvent rows for every reminder action (Fired, Realerted, Escalated, Snoozed, Dismissed, Reposted, Done; device = Phone).
- Re-alert every `realertIntervalMin` (default 5) while a task is unresolved, on the notification and the pane. If the pane is shrunk to a bubble, expand it on each re-alert.
- After `escalateAfter` (default 3) ignored re-alerts, use the stronger pattern: long vibration plus sound, following the spec's Android 17 background-audio note.
- Add a debug preset with a 1-minute re-alert interval.

**Slice 2: Missed, handover and done late**
- Manual Missed with a 10-second Undo (MarkedMissed / Undone events; missedReason = UserMarked).
- Automatic handover: when a later task becomes due, mark any unresolved earlier task Missed (AutoMissed; NextTaskDue), including snoozed ones. Tasks due at the same time don't hand over. The plan's last task becomes Missed (PlanEnded) when the plan window ends.
- From the Today list, a Missed task can be changed to Done until local midnight (DoneLate event).

**Slice 3: end-of-day review**
- A review screen: done (on time and late) vs missed (with reason), snooze counts, and an option to roll unfinished tasks to tomorrow.

Gate: unit tests cover the full escalation ladder and the handover rule; the behaviours above work on the emulator. Tag `phase-3`.

## Stage C: Phase 4 (watch)

- Sync the current due task from phone to watch, and actions from watch to phone, over the Wearable Data Layer API.
- Watch UI: current task card with Done and Missed; vibration when a reminder fires and on each re-alert; an ongoing activity; a tile; a complication.
- Write `WatchDone` / `WatchMissed` events with device = Watch.
- Unit-test the sync layer without needing a paired device.

Gate: Done on the watch clears the phone within seconds. Pairing the phone and watch emulators may need manual steps; if so, the tester marks those items Manual needed with exact pairing instructions. Tag `phase-4`.

## Stage D: Phase 5 (onboarding and settings)

- First-run flow: what Stickler does; notifications (Android 13+); exact alarms; "Display over other apps" (strongly encouraged and skippable, unless `requireOverlayPermission` is true); optional full-screen takeover; a battery-optimisation step for manufacturers known to stop alarms (Samsung, Xiaomi and similar).
- Build the opt-in full-screen takeover here if it doesn't exist yet.
- Settings screen for the Settings table values (re-alert interval, escalate after, snooze minutes, snoozes per task, full-screen on/off).
- The debug screen stays in debug builds only.

Gate: a new install reaches a working reminder in under 2 minutes. Tag `phase-5`.

## Stage E: Phase 6 release prep (no Play Console)

Prepare everything that can be done in the repo, then stop. Don't create accounts or upload anything.
- Release build type with R8, version code and name.
- Signing config that reads a local, git-ignored `keystore.properties`. If no keystore exists, don't create one: document the exact steps for Misi.
- `docs/release/`:
  - `privacy-policy.md` (v1 collects no data)
  - `store-listing.md` (short and full description, feature list, screenshot shot list)
  - `data-safety.md` (answers for the Data safety form)
  - `play-declarations.md` (specialUse foreground-service justification, full-screen intent declaration)
  - `closed-testing-plan.md` (recruit 14–15 testers, 14 days, what testers should do)
  - `play-console-checklist.md` (every step Misi must do, in order)

Gate: `./gradlew bundleRelease` succeeds (unsigned if there's no keystore) and the release docs are complete. Tag `phase-6-prep`.

## Final deliverable

Write `docs/test-reports/MANUAL-TEST-PLAN.md`, a single checklist of everything Misi needs to test by hand, built from the "Manual tests" sections of every phase report:
- Grouped by device: Android 17 emulator, Android 12 emulator, Wear OS emulator (paired), and a real phone (needed for sound, vibration and battery behaviour).
- Each item: numbered steps, expected result, and a blank Pass/Fail box.
- Followed by: decisions made during the run that are pending Misi's review, and known issues.

Then stop and summarise the run for Misi.
