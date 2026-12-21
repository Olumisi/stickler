# Stickler — Android Spec

Sep 25, 2026 · @Misi

## Overview

Stickler keeps a planned task in front of you from its scheduled time until you mark it done. Reminders that fire once and vanish are easy to swipe away; this one persists on the phone and the watch.

- **Problem:** Good intentions planned ahead get forgotten once the day gets busy.
- **Target user (v1):** One person with an Android phone and, optionally, a Wear OS watch.
- **Core promise:** A task that is due stays visible and keeps nudging until you tap Done or Missed, or the next task becomes due.
- **Platform order:** Android phone + Wear OS first; iPhone + Apple Watch later.

## MVP scope

Version 1 is a single-user, offline app: plan a day, get persistent reminders, mark tasks done.

| In scope (v1) | Out of scope (later) |
| --- | --- |
| Create a task list for a time window (e.g. today) | Recurring tasks and templates |
| Set a time (and optional duration) per task | Accounts, login, cloud sync |
| Persistent reminder at each task's time | iPhone and Apple Watch |
| Floating Stickler pane over other apps, shrinkable to a bubble | Sharing tasks with family |
| Escalating nudges until Done or Missed | Streaks, analytics, AI suggestions |
| Limited, visible snooze | Calendar import |
| Wear OS: see current task, tap Done or Missed | Location-based reminders |
| End-of-day review: done vs missed, with snooze counts | |

## User stories and core flows

Six flows cover v1: plan, fire, escalate, resolve, hand over, review.

1. **Plan the day.** As a user, I add tasks with a title and time for a period (default: today), so my intentions are captured ahead.
   - Quick add: title + time picker; optional note and duration.
   - Reorder or edit any task before its time.
2. **Reminder fires.** At the task's time, a floating Stickler pane appears over whatever I'm using (or a persistent notification if the pane isn't allowed), and the watch vibrates.
   - The reminder cannot be swiped away; only Done, Missed or Snooze clears it.
3. **Escalation.** If I don't act, nudges repeat and get stronger.
   - Repeat interval and max intensity are user settings.
4. **Resolve.** I tap Done, or Missed if I can't achieve it (phone, lock screen, or watch), and the reminder clears everywhere.
   - Snooze pushes it by a set amount, up to a limit, and counts against the task.
   - If I tap Missed by mistake, I can undo it for 10 seconds.
5. **Hand over.** If I haven't resolved a task by the time the next task is due, the earlier task is marked Missed automatically and the new task's reminder takes over.
6. **Review.** At day's end I see what was done (including done late) and missed (and whether I marked it or it was handed over), plus how often I snoozed, and can roll unfinished tasks to tomorrow.

## Reminder behaviour design

A due task stays present on every surface, and a swipe-away comes back, until Done. Android no longer lets apps make a notification truly unswipeable, so persistence is built from the Stickler pane, re-posting and escalation rather than a lock.

| Surface | What the user sees | How it persists |
| --- | --- | --- |
| Stickler pane (primary) | Floating card over any app: task title, time since due, Done, Missed and Snooze; draggable; can shrink to a small bubble at the screen edge (tap to expand) | Stays until the task is resolved; cannot be closed, only shrunk. Needs "Display over other apps"; hosted by a foreground service. Not shown on the lock screen |
| Phone notification | Task title, time since due, Done, Missed and Snooze buttons | Ongoing notification; if swiped away, it is re-posted after 60 s |
| Lock screen | Same notification, top of list | Ongoing notifications cannot be swiped while the phone is locked |
| Status bar chip (Android 16+) | Short task label | Requested as a Live Update; the system may decline (see constraints) |
| In-app "Now" screen | Full-screen current task with a large Done button and a Missed option | Opens on notification tap; the app's home screen when a task is due |
| Watch | Vibration, task card with Done and Missed | Wear OS ongoing activity plus a tile; ongoing notifications stay non-dismissible on the watch |
| Full-screen takeover | Alarm-style screen over the lock screen | Opt-in only, if the user grants the full-screen permission |

**Escalation ladder (defaults, user-adjustable):**

1. At the task time: notification plus one watch vibration.
2. Every 5 minutes while unresolved: re-alert on phone and watch.
3. After 3 ignored re-alerts: stronger pattern (sound plus long vibration; sound via the notification channel or alarm-stream audio, per the Android 17 notes).
4. The task stays active until Done or Missed, or until the next task becomes due; then it is marked Missed automatically and the next task's reminder takes over. The plan's last task stays active until the plan window ends, then is marked Missed.

**Snooze rules:** 10 minutes per snooze; one app-wide setting sets how many snoozes each task gets (default 2, user-adjustable in Settings); no daily cap. Every snooze is logged and shown in the review. If the next task becomes due while this one is snoozed, the handover rule applies and it is marked Missed.

**Missed rules:** Tapping Missed clears the reminder everywhere, shows a 10-second Undo, and records the reason: marked by the user, handed over when the next task became due, or plan window ended. Tasks due at the same time don't hand over to each other; only a later task triggers the handover. If you finish a missed task afterwards, you can change it to Done from the Today list until the end of that day (local midnight); the review shows it as done late.

**Stickler pane rules:** The pane is the main reminder surface when the user has allowed "Display over other apps"; the notification is always posted too and is the only surface when the permission is missing or the phone is locked. Two behaviours are switchable config flags in `:core`, so either decision can be reversed with a one-line change plus tests:

| Flag | v1 value | Alternative |
| --- | --- | --- |
| `allowShrinkToBubble` | `true`: the user can shrink the pane to a bubble | `false`: the pane stays full size until resolved |
| `requireOverlayPermission` | `false`: onboarding strongly encourages the permission; without it, Stickler falls back to notifications | `true`: the app can't be used until the permission is granted |

How the pane works (Phase 2b): it shows one task, the latest-due unresolved one, with a "+N more due" count when several are due. The service's notification is that task's own reminder notification (same id), so there's never a second notification. The service follows the Due tasks in the database; when it stops, it leaves the notification of any still-due task in place. The pane's Done, Missed and Snooze send the notification's own action intents. Tapping the pane body does nothing (no activity launches from the overlay). The pane comes back after a reboot or app update, when the notification is re-posted, when the system restarts the killed service, and whenever the app is opened. Because the service's notification is the task's own, a crash or kill of the service removes it; so when the service is restarted, and whenever the app is opened, every Due task's notification is re-posted silently first.

**Known limitation:** starting the pane's service needs a system exemption: an exact alarm firing, boot, a notification action, the app in the foreground or, on Android 12–14, the overlay permission itself. On Android 15+ with exact alarms denied, an inexact alarm gives none, so that reminder is notification-only until the app is opened.

## Android platform constraints and permissions

Four Android rules shape the design; the app supports Android 12+ (minSdk 31), targets the latest SDK, and uses newer features where the device has them.

| Area | Current rule | Design response |
| --- | --- | --- |
| Exact alarms | `SCHEDULE_EXACT_ALARM` is denied by default on fresh installs from Android 14; the user must grant it. `USE_EXACT_ALARM` is auto-granted but Play allows it only for alarm-clock and calendar-type apps. ([Android docs](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms)) | Request `SCHEDULE_EXACT_ALARM` in onboarding; check `canScheduleExactAlarms()`; fall back to inexact alarms with a warning banner. |
| Swipeable notifications | From Android 14, users can dismiss notifications marked ongoing, except on the lock screen; call and media notifications are exempt. ([Android docs](https://developer.android.com/about/versions/14/behavior-changes-all)) | Re-post on dismissal (delete intent) until Done. |
| Full-screen alerts | `USE_FULL_SCREEN_INTENT` is granted by default only to calling and alarm apps; Play requires a declaration. ([Android docs](https://developer.android.com/about/versions/14/behavior-changes-14), [Play policy](https://support.google.com/googleplay/android-developer/answer/13392821)) | Takeover is opt-in: check `canUseFullScreenIntent()` and send the user to the settings screen to allow it. |
| Drawing over other apps | `SYSTEM_ALERT_WINDOW` ("Display over other apps") is a special permission granted only in system settings; Play policy says to direct users there ([Play policy](https://support.google.com/googleplay/android-developer/answer/16909972)). Keeping the pane up while the app is in the background needs a foreground service; starting one from the background is allowed when an exact alarm fires, and on Android 15+ the overlay exemption also requires a visible overlay window ([Android docs](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)). | Onboarding explains the pane and opens the settings screen. The pane is hosted by a `specialUse` foreground service, whose use case Google reviews at submission ([service types](https://developer.android.com/develop/background-work/services/fgs/service-types)). The reminder notification doubles as the service notification. |
| Live Updates (Android 16+) | Promoted ongoing notifications need `POST_PROMOTED_NOTIFICATIONS` and a standard or progress-style template; they target ongoing activities, not simple reminders. ([Android Police](https://www.androidpolice.com/android-16-qpr-1-full-live-updates-support/)) | Request promotion for an active task; treat it as a bonus, never the only surface. |

Other permissions: `POST_NOTIFICATIONS` (Android 13+ runtime prompt) and `RECEIVE_BOOT_COMPLETED` (re-schedule alarms after restart). "Display over other apps" (`SYSTEM_ALERT_WINDOW`) is used for the Stickler pane (decided 2026-10-16; see the drawing-over-apps row above).

**Behaviour by Android version:** the code branches on `Build.VERSION.SDK_INT`, so older phones get the strongest persistence they allow and newer phones get the newer surfaces.

| Android version | Persistence behaviour | Extra features used |
| --- | --- | --- |
| 12 (API 31) | Ongoing notifications can't be swiped away; exact-alarm access requested at onboarding | Base experience |
| 13 (API 33) | Same, plus runtime `POST_NOTIFICATIONS` prompt | Notification permission flow |
| 14–15 (API 34–35) | Ongoing notifications swipeable when unlocked, so re-post on dismissal; full-screen alerts need user grant | `canUseFullScreenIntent()` check, full-screen settings link |
| 16+ (API 36) | As 14, plus promoted ongoing notification request | Live Update status bar chip |

**Android 17 (API 37) notes**, from the Phase 0 review of Google's behavior-change pages:

- **Background audio:** audio started from the background fails silently. Escalation sound must come from the notification channel, or from alarm-stream audio only when `canScheduleExactAlarms()` is true. Test channel sounds on a real device in Phase 3.
- **Background activity launches:** the Now screen and full-screen takeover open only from a notification tap or a full-screen intent, never directly from an alarm.
- **Notification images:** use standard notification templates only; oversized custom images can crash the app.
- **Memory limits:** alarm receivers stay lightweight; the scheduled alarm plus the database are the source of truth.
- **Large screens:** no locked orientation or size; the Now screen must work on tablets and foldables.
- **Foreground services:** the Stickler pane is hosted by a `specialUse` foreground service (Phase 2b). Re-checked 2026-10-17: Google's Android 17 behavior-change pages (all apps, and apps targeting 17) list no foreground-service, overlay or consent-dialog changes, so the earlier third-party report of a consent dialog isn't confirmed. The only related change is background-activity-launch hardening for `IntentSender`; the pane never launches an activity. Re-check when Android 17 QPRs ship.

## Architecture and tech stack

Native Kotlin in one Android Studio project with three modules; no backend in v1. The phone is the source of truth and the watch mirrors it.

| Layer | Choice | Why |
| --- | --- | --- |
| Language / UI (phone) | Kotlin + Jetpack Compose | Google's standard; best Claude Code support |
| UI (watch) | Compose for Wear OS, Tiles, complications | Required for native watch surfaces |
| Local storage | Room (SQLite) | Structured tasks and event history, offline |
| Scheduling | `AlarmManager` exact alarms + boot receiver | Fires on time even when the app is closed |
| Reminders | `NotificationCompat` with Done/Missed/Snooze actions | One reminder engine for phone and watch |
| Stickler pane | Overlay window (`TYPE_APPLICATION_OVERLAY`) in Compose, hosted by a `specialUse` foreground service | Floats over other apps; survives while the app is closed |
| Phone-to-watch sync | Wearable Data Layer API | Built-in, no server needed |
| Architecture pattern | MVVM + repository, Hilt for dependency injection | Testable, conventional |
| Tests | JUnit, Compose UI tests, Robolectric for alarm logic | Reminder timing must be test-covered |

**Modules:** `:core` (task model, Room, reminder engine), `:app` (phone UI), `:wear` (watch UI, tile, complication; minimum Wear OS 4 / API 33; same application ID as the phone app, required for Data Layer sync).

**Later (v2) on Azure:** sign-in with Microsoft Entra External ID, an API on Azure Functions or App Service, Azure SQL or Cosmos DB for sync across devices, and Azure Notification Hubs if server-driven reminders are needed.

## Data model

Four tables cover v1: the plan, its tasks, an event log that drives escalation and the daily review, and settings.

| Entity | Key fields | Notes |
| --- | --- | --- |
| `Plan` | id, title, startDate, endDate, createdAt | A time window, usually one day |
| `Task` | id, planId, title, note, scheduledAt, durationMin?, status, snoozeCount, missedReason?, completedAt?, remindAt? | status: Scheduled, Due, Snoozed, Done, Missed; missedReason: UserMarked, NextTaskDue, PlanEnded; remindAt: when the next alarm fires (task time or snooze end), used to restore alarms after a reboot |
| `ReminderEvent` | id, taskId, type, at, device | type: Fired, Realerted, Escalated, Snoozed, Dismissed, Reposted, Done, MarkedMissed, AutoMissed, Undone, DoneLate; device: Phone or Watch |
| `Settings` | realertIntervalMin, escalateAfter, snoozeMin, maxSnoozes, fullScreenEnabled | Single row; defaults 5, 3, 10, 2, off. The pane flags (`allowShrinkToBubble`, `requireOverlayPermission`) are app config, not user settings |

Store times in UTC with the device time zone applied at display, so travel and daylight-saving changes don't shift reminders.

## Build plan with Claude

Build the riskiest part first: prove the reminder engine works on a real phone before any polished UI. Each phase ends with a gate you test on a device.

| Phase | Goal | Gate to move on |
| --- | --- | --- |
| 0. Setup | Android Studio, Claude Code, GitHub repo, 3-module project, CLAUDE.md | Empty app runs on phone and watch emulator |
| 1. Reminder spike | Exact alarm fires a notification with Done; re-post on swipe | Works with the app closed and after a reboot |
| 2. Planning | Room database, add/edit tasks, today list | Tasks survive restart; alarms reschedule on edit |
| 2b. Stickler pane | Overlay pane with Done/Missed/Snooze, shrink to bubble, foreground service, notification fallback, the two config flags | Pane appears with the app closed and after a restart, on Android 12 and 17; shrinking works; with the permission off, the notification fallback works |
| 3. Escalation | Re-alerts, snooze limits, Missed (manual and automatic handover), event log, end-of-day review | Unit tests cover the full escalation ladder and the handover rule |
| 4. Watch | Data Layer sync, Done on watch, ongoing activity, tile | Done on watch clears the phone within seconds |
| 5. Onboarding | Permission flow (including "Display over other apps"), settings, optional full-screen mode | New install reaches a working reminder in under 2 minutes |
| 6. Release | Closed testing track, store listing, privacy policy, Data safety form, content rating, full-screen permission declaration | 12+ testers opted in and active for 14 continuous days; production access approved |

**How to work with Claude at each step:**

1. **Spec (this doc).** It is the source of truth; update it when decisions change.
2. **Mockups.** Ask Claude for designs of the Today, Now, and watch screens before building UI; the frontend-design skill helps with visual direction.
3. **CLAUDE.md.** At the repo root: stack, module layout, build and test commands, the escalation rules, and "never remove a permission check".
4. **Plan mode per feature.** Claude proposes a plan for one phase item; you review it, then it codes.
5. **Small slices.** One feature, run the tests, try on your phone, commit. Never "build the whole app" in one prompt.
6. **Review.** Ask a subagent to review each finished phase against this spec.
7. **Reusable skills.** Once a workflow repeats (e.g. "add a setting end-to-end"), turn it into a skill with skill-creator.

Play release is planned from day one: target API 37 (Android 17; Play requires at least API 36 for new apps from 31 August 2026), build signed app bundles with Play App Signing, and keep v1 free of data collection so the Data safety form stays simple. Start recruiting 14–15 testers during Phase 4 so closed testing can begin as soon as Phase 5 ends. ([target API rules](https://support.google.com/googleplay/android-developer/answer/11926878))

Test on your own phone from Phase 1. Some manufacturers (notably Samsung and Xiaomi) stop background alarms aggressively, so onboarding may need a "disable battery optimization" step.

## Open questions and decisions log

**Decisions made**

| Date | Decision |
| --- | --- |
| 2026-09-25 | Working name: Stickler (previously Stay-On-Task) |
| 2026-09-25 | Start with Android phone + Wear OS; iPhone later |
| 2026-09-25 | v1 is single-user and offline; Azure sync in v2 |
| 2026-09-25 | Persistence via re-posting and escalation; full-screen takeover is opt-in |
| 2026-09-25 | Minimum Android 12 (API 31); use Android 14+ and 16+ features where available |
| 2026-09-25 | Don't declare as an alarm app on Play in v1: use user-granted exact alarms and full-screen permission; revisit if a per-task "ring like an alarm" feature is added |
| 2026-09-25 | Snoozes per task set by one app-wide setting (default 2, user-adjustable); no daily snooze cap |
| 2026-09-25 | Plan for Google Play release from the start; compile and target SDK 37 (Android 17) |
| 2026-09-25 | Publish from a personal Play developer account (no registered company yet); requires the 12-tester, 14-day closed test |
| 2026-09-26 | Users can mark a task Missed; an unresolved task is marked Missed automatically when the next task becomes due (replaces "never auto-clears") |
| 2026-09-26 | A missed task can be changed to Done until the end of that day (local midnight); it is recorded as done late |
| 2026-09-27 | Phase 0 complete. Watch app minimum is Wear OS 4 (API 33) and shares the phone app's application ID |
| 2026-09-27 | Phase 1: `Task.remindAt` added for snooze and boot rescheduling; `Task.planId` nullable until `Plan` lands in Phase 2; snooze limit uses a default of 2 until the Settings table exists; reminder logic in `:core`, Android receivers and notifications in `:app` (keeps them out of the watch app) |
| 2026-10-16 | Phase 2: a plan is one local day, stored as a UTC window and created when the first task for that day is added; `Task.planId` stays nullable only for debug test tasks. Database v1→v2 has a real migration, covered by a MigrationTestHelper test |
| 2026-10-16 | Editing rules: before its time, a task's title and time can be edited and the task can be deleted. Once due or snoozed, only the title can change; the time is locked so editing can't bypass the snooze limit, and the task can't be deleted. Done and Missed tasks are read-only. New tasks and new times must be in the future |
| 2026-10-16 | Phase 2: quick add is for today only. The snooze limit is now read from the Settings table (default 2); the other settings take effect in Phase 3, and `ReminderEvent` rows start being written in Phase 3 |
| 2026-10-16 | Phase 2 review fixes: the reminder engine serialises every state change (alarms, notification actions and the UI can arrive at once). "Before its time" means Scheduled *and* the task time hasn't passed, so a late inexact alarm doesn't keep the time editable. A title-only edit of a due task updates its notification silently. Done/Missed on a task that no longer exists still clears its notification |
| 2026-10-16 | Add the floating Stickler pane over other apps as the main reminder surface (reverses "avoid display over other apps in v1"); build it as Phase 2b, after Phase 2 |
| 2026-10-16 | The pane can shrink to a bubble (config flag `allowShrinkToBubble`, switchable) |
| 2026-10-16 | Overlay permission is encouraged, not required; notifications are the fallback (config flag `requireOverlayPermission`, switchable) |
| 2026-10-17 | Phase 2b: the pane shows the latest-due task only; its foreground service reuses that task's notification and is driven by the database; if the service can't start, the reminder stays notification-only. A temporary debug button opens "Display over other apps" until Phase 5 onboarding |
| 2026-10-17 | `specialUse` justification (manifest `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`, reuse for the Play submission): "Shows the user's due task as a floating card over other apps until they mark it Done, Missed or Snooze; the user turned this on by granting Display over other apps." |
| 2026-12-21 | Phase 2b test fixes (Claude, pending Misi's review): keep one shared notification id for the pane's service and the task (no second notification). To keep the fallback alive when the service dies, the restarted service and app open silently re-post every Due task's notification. When the pane switches to a newer due task, the service's notification moves to that task and the older task's notification is re-posted |
| 2026-12-21 | Phase 3 escalation (Claude, pending Misi's review): re-alerts are counted from the event log since the task last fired (first fire or end of a snooze), so a snooze restarts the ladder; swipes and re-posts don't count. Escalated re-alerts use a second channel, "Ignored reminders", whose sound is the default alarm sound on the alarm stream (heard in silent mode) plus three 1-second vibrations; the user can change it in system settings. Re-alerts restart from boot time after a reboot. The notification's Snooze button no longer says "10 min", because snooze length is a setting |
| 2026-12-21 | Phase 3 Missed rules (Claude, pending Misi's review): the handover also covers an earlier Scheduled task whose alarm is merely late (its time has passed), and a late alarm for a task that a later due task has already replaced marks it Missed without showing it. Plan end is an alarm at the plan's end for each fired task; debug tasks without a plan never plan-end. Undo is a quiet "Marked missed · Undo" notification that times out after 10 s; Undo is refused once a later task has become due. Done late keeps the missed reason, so the review can show "done late" and why it was missed |
| 2026-12-21 | Pane service and sound (Claude): the service re-posts the engine's own notification only-alert-once, never a silent copy, because a silent update stops the alert's sound and vibration |
| 2026-12-21 | Phase 4 watch (Claude, pending Misi's review): the phone publishes only the current due task (the one the pane shows, with a "+N more due" count) as a Data Layer item; the watch shows it and doesn't list others. Phone notifications that are ongoing aren't bridged by Wear OS, so the watch app posts its own ongoing notification with Done and Missed, shown as an ongoing activity; it vibrates on each fire and re-alert (stronger once escalated), with no sound. Snooze stays phone-only on the watch. Done/Missed from the watch log the normal Done/MarkedMissed events with device = Watch, and Undo is offered on the phone. If the phone can't be reached, the watch keeps the reminder and says so. The tile shows the task with Done; the complication shows its title |
| 2026-12-21 | Phase 5 onboarding (Claude, pending Misi's review): the steps are what Stickler does, notifications, exact alarms, "Display over other apps", full screen (optional, off unless the user turns it on), battery (on Samsung, Xiaomi and similar makers only, when not already exempt), and a practice task due in one minute, added to today's plan. Steps already granted are left out. Every step can be skipped except the overlay when `requireOverlayPermission` is on. The battery step opens the system battery-optimisation list, so the app doesn't declare `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (restricted on Play). Onboarding runs once (a preference), and existing installs see it once after updating. Full-screen takeover: the Now screen over the lock screen, opened only by the reminder's full-screen intent on alerts, never on quiet updates, and only when the setting is on and Android allows it. Settings offer fixed choices: re-alert 1–30 min, louder after 0–10 ignored re-alerts, snooze 5–30 min, 0–5 snoozes per task |

**Open questions**

- [ ] Which watch to test on (deferred; no watch yet). Leading option: a Samsung Galaxy Watch, as the most common and most customized Wear OS watch. Use the Wear OS emulator until then.
