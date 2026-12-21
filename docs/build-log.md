# Stickler build log

Running log for the unattended build run described in `docs/BUILD-RUN.md`. Each stage has a short plan and, when it closes, a handoff note. To resume after `/clear`, a crash or `claude --continue`, read the last handoff note.

Environment notes (2026-12-21):
- SDK tools aren't on PATH; use `C:/Users/iseda/AppData/Local/Android/Sdk/platform-tools/adb` and `.../emulator/emulator`.
- `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"` for CLI builds.
- AVDs: `Pixel_10a` (API 37), `Pixel_6_Pro` (the Android 12 / API 31 device), `Wear_OS_Small_Round`. Run one at a time.
- Phase 2 ended at `ae1ccbe` (no tags existed before this run).
- Misi approved (2026-12-21) these Stage C dependencies: play-services-wearable, androidx.wear.tiles + protolayout, androidx.wear.watchface complications-data-source, androidx.wear:wear-ongoing. Anything else still needs asking.

## Stage A: verify Phase 2b (Stickler pane)

**Plan**
1. Baseline: `./gradlew assembleDebug test` is green at `54bad96`.
2. Run `phase-tester` for Phase 2b (base `ae1ccbe`) on `Pixel_10a` (API 37), then `Pixel_6_Pro` (API 31), against the five gate items in BUILD-RUN Stage A.
3. Fix every Blocker and Major in small commits with tests; re-run `phase-tester` (at most two fix rounds).
4. Tag `phase-2b`, push, write the handoff note.

**Fix round 1** (report: Fail)
- Blocker: `PaneWindow` composable `Content()` resolved to `ComposeView.Content()` inside `apply` → infinite recursion, crash on every pane show. Renamed `PaneRoot()`; instrumented `PaneWindowTest` added (`fde266b`).
- Major: the service's notification *is* the task's reminder, so a service crash removed it. Kept the shared id (spec); app open (`restoreSurfaces()`) and a sticky service restart now silently re-post every Due notification; the service's notification follows the pane's current task (Minor 5). `observeDue` DAO test (Minor 4). Spec decision logged, pending Misi (`e4b07d1`).
- Not fixed (Minor 6): revoking the overlay while the pane is up isn't observed by the service; the notification stays, so the fallback holds.

**Fix round 2** (re-test 1: Fail; gates 1, 3, 4, 5 pass on both API levels)
- Blocker: a resolved task's notification was often left behind when the service stopped. The cancel straight after `STOP_FOREGROUND_DETACH` raced the detach. Now the service stops with `STOP_FOREGROUND_REMOVE` when its task isn't Due, and Done/Missed on an already-resolved task still clears its notification (`c85fc1f`).
- Minors left open: the pane covers Stickler's own screen; overlay revoke isn't observed; the pane flags are tested at policy level only; the sticky-restart path has no automated test.

**Handoff (Stage A closed, tag `phase-2b`)**
- Re-test 2: **Pass with issues**. All five gates pass on API 37 and API 31; gate 2 held in 31/31 resolve trials plus 9/9 two-task trials. Report: `docs/test-reports/phase-2b.md`.
- Open (Minor, in the report): (1) no instrumented test for the service stop/remove path; (2) the pane covers Stickler's own screen, so a tap on the app can hit the pane's Done. Pending Misi: should the pane hide while Stickler is in the foreground? It's left as is because the spec says the pane comes back when the app is opened; (3) overlay revoke isn't observed; (4) pane flags tested at policy level only; (5) after a reboot, pane and notification took ~25 s after unlock on emulators; check on a real phone.
- Resume at Stage B, slice 1 (plan above).

## Stage B: Phase 3 (escalation, Missed, review)

**Surfaces table vs code:** notification, pane and lock screen exist. Missing: the in-app **Now** screen (the notification currently opens Today) and the Android 16+ **Live Update** chip. Both are built here. The watch is Stage C and the full-screen takeover is Stage D.

**Plan**
- *Slice 1, event log + escalation.* `ReminderEventLog` interface in `:core` (Room impl, fake for tests). The engine logs Fired, Realerted, Escalated, Snoozed, Dismissed, Reposted, Done (device Phone). New `AlarmKind.Realert` scheduled `realertIntervalMin` after firing and after each re-alert. The re-alert count since the last fire is read from the event log; once it reaches `escalateAfter`, re-alerts are Escalated and use a second channel `reminders_urgent` (sound + long vibration; sound comes from the channel, per the Android 17 background-audio note). Re-alerts re-show the pane with `expand = true`, so a bubble expands. Snooze uses `settings.snoozeMin`. `SettingsRepository.update`, plus a debug preset that sets a 1-minute re-alert interval.
- *Slice 2, Missed, handover, done late.* Manual Missed logs MarkedMissed and posts a 10-second "Undo" notification (`setTimeoutAfter`); the in-app Missed shows a snackbar. `undoMissed` restores Due if within 10 s (Undone). Handover: when task B becomes Due, every active task scheduled strictly earlier than B (Due, Snoozed, or Scheduled whose time has passed) → Missed/NextTaskDue + AutoMissed; tasks due at the same time don't hand over. Plan end: a `PlanEnd` alarm at the plan's `endDate` for each task with a plan; if still active → Missed/PlanEnded. Done late: Missed → Done from Today until the plan's end (local midnight), logged DoneLate; `missedReason` is kept so the review can show it as late.
- *Slice 3, review + Now + Live Update.* A review screen for a day: done on time, done late, missed with reason, snooze counts, and "Roll unfinished to tomorrow" (copies Missed tasks into tomorrow's plan at the same local time). The Now screen is the home screen while a task is due, and the notification tap opens it (large Done, Missed, Snooze). Live Update: on API 36+, `setRequestPromotedOngoing(true)` + short critical text, `POST_PROMOTED_NOTIFICATIONS` in the manifest; a bonus surface only.

**Built** (all with unit tests, `assembleDebug test` green after each):
- Slice 1 `0d6aefd`: event log; `Realert` alarm; ladder escalates after `escalateAfter` via the urgent channel; re-alerts expand the bubble; snooze length from settings; debug "Re-alert 1/5 min" presets. Found and fixed along the way: the pane service re-promoted with a *silent* copy, which stops a ringing alert. It now re-posts the engine's notification only-alert-once.
- Slice 2 `32bf277`: Missed with a 10 s Undo (notification + in-app bar), handover, `PlanEnd` alarm, done late from Today.
- Slice 3 `5af825f`: `DayReview` + Review screen + roll to tomorrow; Now screen as home while due; Live Update request (smoke on API 37: `PROMOTED_ONGOING` granted); debug screen only in debug builds.
- Process slip: one test-file edit was done with `sed` instead of Edit (CLAUDE.md rule). The content was correct; Edit/Write only from then on.

**Handoff (Stage B closed, tag `phase-3`)**
- Test: **Pass with issues**, no Blocker or Major (`docs/test-reports/phase-3.md`). 142 unit tests; all gate behaviours seen on API 37, core paths on API 31.
- Fixed the cheap Minors before tagging: in-app Undo bars no longer queue (`collectLatest`), and Undo is offered only when Missed really marked the task; done-late review rows show why the task was missed; the roll button hides after rolling; the roll duplicate check covers resolved copies (`TaskDao.getBetween`). Instrumented tests 13/13 on API 37.
- Open (Minor): the pane covers Stickler's own screens (pending Misi, from Phase 2b); same-time tasks each re-alert separately; a stray Done seen once on API 31 (likely an emulator click; manual check listed).
- Emulators: the tester left re-alert at 1 min; `connectedAndroidTest` reinstalled the app on API 37 (data cleared). On API 31, clear data before manual testing.
- Resume at Stage C (plan above).

## Stage C: Phase 4 (watch), plan

- *Design.* The phone stays the source of truth. A new `ReminderWatch` interface in `:core` (like `ReminderPane`) is called by the engine on every alert (fire, re-alert, escalation, repost) and on every clear. The `:app` implementation writes one Data Layer item, `/stickler/current`, holding the current due task (id, title, time, more-due count, alert sequence, escalated), or deletes it when nothing is due. The watch's `WearableListenerService` reacts to changes: it posts its own ongoing notification (vibration comes from its channel, so each alert vibrates), with an `OngoingActivity`, and asks the tile and complication to refresh. Watch Done/Missed go to the phone as a `MessageClient` message `/stickler/action` with `done:<id>` or `missed:<id>`; the phone's listener calls the engine with `Device.Watch`.
- *Events.* BUILD-RUN says "WatchDone / WatchMissed". The spec's event types are Done and MarkedMissed with a `device` column, so watch actions log `Done` / `MarkedMissed` with device = Watch. This is logged as a decision.
- *Bridging.* The phone reminder is an ongoing notification, and Wear OS doesn't bridge ongoing notifications, so the watch shows only its own card. No double notification.
- *Testable core.* `WatchSync` codec (state ⇄ key/value map, action ⇄ string) and `WatchActionHandler` (action → engine) live in `:core` with unit tests; no paired device needed.
- *Watch UI.* Compose for Wear: a card with the title, due-since, Done and Missed; a "Nothing due" state. Tile (protolayout): title plus a Done button that opens the app. Complication: SHORT_TEXT with the task title.
- *Dependencies (approved 2026-12-21):* play-services-wearable, wear tiles + protolayout, watchface complications-data-source, wear-ongoing. `Tasks.await` (from play-services) is used on a background dispatcher instead of adding kotlinx-coroutines-play-services.

**Built**
- Slice 1 `8d3d43b`: `WatchSync` codec, `WatchActionHandler`, the `ReminderWatch` hook in the engine (alert on fire/re-alert/repost, refresh on every clear or quiet change), and `WatchSyncTest` (13 tests). Phone side: `DataLayerReminderWatch` (urgent put, or delete when nothing is due; serial queue that re-reads the database) and `WatchMessageService`.
- Slice 2 `3ab6a87`: the watch app. `PhoneDataService` vibrates only for a new `alertAt` (remembered across restarts). `WatchReminder` is an ongoing notification plus `OngoingActivity`, with vibration-only channels. Card, tile (Done as a load action) and SHORT_TEXT complication. `concurrent-futures` isn't on the compile classpath, so a small `SimpleFuture` (with tests) is used instead of adding a dependency.
- The tile's Done goes straight to the phone, not "opens the app" as first planned: the tile re-requests with the clicked id.
- Spec decision logged `9315426`. Pairing needs two emulators, the Wear OS companion app and a Google account, so the end-to-end gate is "Manual needed".

**Test round 1** (`docs/test-reports/phase-4.md`): Pass with issues, 1 Major, 9 Minors. Fixes:
- M1: the phone kept the watch's last alert time in memory, so after the app was killed a quiet update made the watch vibrate again. Now `WatchSync.stateFor` takes the alert time from the event log (latest Fired/Realerted/Escalated), and the engine logs before it shows. Tests cover quiet changes, re-alerts, escalation, Undo and snooze end.
- This also fixes Minor 3: swipe re-posts and Undo no longer vibrate the watch.
- Minor 1: a boot/update receiver on the watch restores the reminder quietly from the cached item.
- Minor 2: after a watch action, the watch clears only if it still shows that task.
- Minor 5: tests added.
- Minor 6: the "no watch" error is logged in full once, then at debug level.
- Minor 7: the phone's Undo notification is local-only.
- Left as known issues: Minor 4 (same-time tasks: re-alerts of the task not shown don't vibrate the watch), Minor 8 (tile Done can wait up to 20 s when the phone is unreachable) and Minor 9 (lint warnings: newer library versions and WearRecents).

**Handoff (Stage C closed, tag `phase-4`)**
- Re-test round 1: **Pass with issues**. M1 and Minors 1, 2, 3, 6 and 7 are fixed. Minor 5 is partly fixed: the watch-side duplicate check `isNewAlert` has no unit test. 164 unit tests pass and lint has no errors.
- Gate: **Manual needed**. Pairing needs the Wear OS companion app and a Google account, so steps are in the report's manual section.
- Open for Misi: R1. With two tasks due at the same time, resolving the one on the watch vibrates the watch for the other. Should that handover vibrate? Decide this together with Minor 4.
- Behaviour note: after a phone reboot, a still-due task re-alerts on the phone but the watch stays quiet until the next re-alert.
- Not tested: the minimum Wear OS 4 (API 33), because the emulator image is API 37.
- Resume at Stage D (plan below).

## Stage D: Phase 5 (onboarding and settings), plan

- *First run.* A one-time flow; a "done" flag in SharedPreferences, so no DB migration. Steps, each skippable unless noted:
  1. What Stickler does.
  2. Notifications: 13+ runtime request; on 12 the step is shown only if the user has turned notifications off.
  3. Exact alarms: `canScheduleExactAlarms()`, opening `ACTION_REQUEST_SCHEDULE_EXACT_ALARM`.
  4. "Display over other apps": strongly encouraged; can't be skipped only when `requireOverlayPermission` is on.
  5. Full-screen takeover: optional, off by default; turning it on sets the setting and, on 14+, opens `ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT` when not granted.
  6. Battery: shown on Samsung/Xiaomi-type makers when the app isn't exempt; opens the battery-optimisation list (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`), with no `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` permission, so there's no Play policy question.
  7. "Try it": schedules the 1-minute test task, which is the path to a working reminder in under 2 minutes.
- *Testable core.* `OnboardingSteps` (which steps to show, for SDK level, permission state, manufacturer and flags) in `:core` with unit tests.
- *Full-screen takeover.* `USE_FULL_SCREEN_INTENT` in the manifest (Play declaration in Stage E). A `TakeoverActivity` shows over the lock screen (`setShowWhenLocked` and `setTurnScreenOn`), with Done, Missed and Snooze through the engine. The engine passes `fullScreen = settings.fullScreenEnabled` to the notifier on alerts only (never on silent re-posts). The notifier adds `setFullScreenIntent` only when `canUseFullScreenIntent()` is true (34+); on 12–13 the permission is granted at install. Unit tests cover the engine side.
- *Settings screen.* Re-alert interval, escalate after, snooze minutes, snoozes per task, full-screen on/off. Values are clamped by `Settings.sanitized()`, and the screen also has the permission rows. The top bar gets a Settings entry. The debug screen stays debug-only.

**Built**
- Slice 1 `1cc1ae1`: `Onboarding` step rules in `:core` (7 tests). The engine requests full screen on alerts only, when the setting is on (2 tests). `TakeoverActivity` reuses the Now screen over the lock screen. `USE_FULL_SCREEN_INTENT` declared.
- Slice 2 `a764dbc`: Settings screen (steppers over fixed choices, the full-screen switch, permission rows including battery) and `SystemSettings` helpers.
- Slice 3 `7792da7`: onboarding flow, run once and stored in a preference; spec decision logged.
- Smoke on API 37: a fresh install opens onboarding (6 steps on a Pixel, no battery step). Notifications, exact alarms and overlay were granted from the steps. "Remind me in 1 minute" fired on time with the pane and Live Update chip; Done cleared it; no crashes.
- Found while smoke-testing: the overlay settings intent opens the whole app list on Android 11+, not Stickler's own page (platform behaviour). The step text now says to choose Stickler in the list.

**Test** (`docs/test-reports/phase-5.md`): **Pass with issues**, no Blocker or Major. The gate (fresh install to firing reminder) took 114 s in a scripted run on API 37. API 31 also passes. Fixed Minors:
- 1: the pane service's copy of the notification now keeps the full-screen intent (`ReminderPane.show(fullScreen)`, with a test). Checked on API 37: the live notification has `fullscreenIntent`, the takeover showed over the lock screen, and Done cleared it.
- 2: Today no longer pops the notification prompt right after the user skipped it.
- 4: the full-screen step turns the setting on only once Android allows it.
- 6: the battery row shows only on makers that need it.
- 7: the battery step says to switch the list to all apps.
- 8, partly: the debug view model is no longer created in release builds.

Known issues:
- 3: onboarding restarts at step 1 if the process dies mid-flow.
- 5: a still-due task re-alerted after boot, an app update or exact-alarm grant launches the takeover. Pending Misi: should an app update do that?
- 8, remaining: debug classes ship in the release build until R8 (Stage E).
- 9: the takeover closes before its in-app Undo bar shows; Undo stays on the notification.

No re-test round: there were no Blockers or Majors.

**Handoff (Stage D closed, tag `phase-5`)**
- Needs a person: the 2-minute gate timed by a real user (they must reach the last step in about 60 s); the battery step on Samsung or Xiaomi; the lock-screen takeover on a real Android 14+ phone.
- Resume at Stage E. The release docs are already drafted in `docs/release/`; build config is next.

## Stage E: Phase 6 release prep (no Play Console)

**Plan:** R8 and version codes in both apps; signing from a git-ignored `keystore.properties` (no keystore created); the six docs in `docs/release/`; gate `bundleRelease`.

**Built**
- *Release build:* R8 (`optimization.enable = true`) in `:app` and `:wear`.
  - Versions: phone `versionCode 1`, watch `2` (odd/even, same application ID), both `1.0.0`.
  - Signing: both read the same root `keystore.properties`; without it, release is unsigned.
  - `-PsignReleaseWithDebugKey` signs a local test build with the debug key. It's opt-in and only for emulators.
  - `.gitignore` now covers `keystore.properties`, `*.jks` and `*.keystore`. There's no keystore in the repo.
- *Gate:* `./gradlew bundleRelease` succeeds and produces `app-release.aab` (4.1 MB) and `wear-release.aab` (3.3 MB), both unsigned.
- *Merged release manifests:* no `INTERNET`, `USE_EXACT_ALARM` or `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
- *R8 smoke:*
  - On API 37: onboarding, then the practice reminder fired with the pane and service. Done cleared it. No Debug button, no crash. The no-watch warning was logged as expected.
  - On the Wear emulator: the minified watch app launched and the tile was added, with no app crash.
- *Docs:* privacy policy, store listing, Data safety answers, Play declarations, closed-testing plan and Play Console checklist. Two Data safety points are marked "Misi to confirm": watch sync, and Android backup with `allowBackup`.

**Test** (`docs/test-reports/phase-6.md`): **Pass with issues**, no Blocker or Major.
- The R8 builds ran without crashes on API 37, API 31 and Wear OS. On API 37 that covered the reminder, pane, takeover, re-alerts, handover, Review and reboot.
- Doc fixes:
  - The privacy policy's internal notes moved into an HTML comment, and placeholders added for the developer name and contact.
  - Checklist step 16 now uses the separate Wear OS track.
  - The Data safety backup point also covers the template backup rules and the gap where restored tasks have no alarms until boot or app open.
- Left open: one tile load timed out once on the emulator (worked on the next visit). The complication and paired sync need a person.

**Handoff (Stage E closed, tag `phase-6-prep`)**
- Done in the repo: everything in Stage E. Not done, by design: the keystore, the Play account, uploads.
- Next: `docs/test-reports/MANUAL-TEST-PLAN.md`, then the run summary for Misi.
