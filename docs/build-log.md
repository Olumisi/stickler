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
