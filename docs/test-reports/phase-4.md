# Phase 4 test report: watch (Data Layer sync, Done on watch, ongoing activity, tile)

Tested 2026-12-21 at `9315426` (diff `phase-3..HEAD`, commits `8d3d43b`, `3ab6a87`, `9315426`). Emulators, one at a time: `Pixel_10a` (API 37) for the phone, then `Wear_OS_Small_Round` (reports API 37) for the watch. No phone–watch pairing and no Google account, as instructed. The phone used the debug presets: test task at +1 min, "Re-alert 1 min". The app was closed with HOME + `am kill`.

## 1. Verdict

**Pass with issues.** Everything that can be checked without pairing works: the build, 159 unit tests, 13 instrumented tests, the phone reminder with and without the pane (no crash when no watch is reachable), and the watch app's install, permission prompt, "Nothing due" card, tile and services. The gate itself (Done on watch clears the phone within seconds) is **Manual needed**. One Major: the phone forgets which alert the watch last saw when its process dies, so the watch vibrates again on a quiet update.

## 2. Automated checks

| Command | Result |
| --- | --- |
| `./gradlew assembleDebug` | Pass |
| `./gradlew test` (forced re-run with `--rerun` on all three `testDebugUnitTest` tasks) | Pass. **159 tests**, 0 failures, 0 skipped: `:core` 139 (incl. `WatchSyncTest` 13), `:app` 16, `:wear` 4 (incl. `SimpleFutureTest` 3). Phase 3 had 142 |
| `./gradlew lint` | Pass (no errors). `:wear` has 2 warnings, both `WearRecents` (`CurrentTaskComplicationService.kt:31`, `WatchReminder.kt:63`). `:app` warnings are versions, unused resources and style; `GradleDependency` now also flags the new watch libraries (`libs.versions.toml:22-26`). `:core` has none |
| `./gradlew :app:connectedAndroidTest :core:connectedAndroidTest` (Pixel_10a) | Pass. 13/13 (app 2, core 11) |

## 3. Gate checklist

| Gate item | How tested | Result | Evidence |
| --- | --- | --- | --- |
| **Gate: Done on watch clears the phone within seconds** | Needs a paired phone and watch | **Manual needed** | Code path reviewed: watch `PhoneActions.send` → `/stickler/action` message → phone `WatchMessageService` → `WatchActionHandler` → `engine.onDone(id, Device.Watch)` → `cancelReminders` → phone notification and pane cleared, data item deleted. Engine side covered by `doneFromWatch_resolvesEverywhere_andLogsDeviceWatch` |
| Sync codec: round trip; malformed, other version, garbage rejected | Unit tests | Pass | `WatchSyncTest`: `state_roundTrips`, `decode_rejectsMissingFieldsAndOtherVersions`, `decodeAction_rejectsGarbage`, `malformedMessage_isIgnored` |
| Watch Done/Missed log device = Watch; Missed offers Undo on the phone; stale action harmless | Unit tests | Pass | `doneFromWatch_…`, `missedFromWatch_marksMissed_logsDeviceWatch_andOffersUndoOnThePhone`, `staleWatchAction_forResolvedTask_isHarmless` |
| Engine calls the watch on every alert and every clear or quiet change | Code review plus unit tests | Pass | `ReminderEngine.kt:415-425` (alert on fire, re-alert, escalation, repost; refresh on silent update). `cancelReminders` (`:394-398`) refreshes for Done, Missed, auto-Missed, plan end and delete. Snooze `:225`, Undo `:158`, app open `:269`. Tests `watchAlerts_onFireAndEveryRealert_withEscalation`, `watchRefreshes_…` |
| Phone: urgent put, delete when nothing due | Code review | Pass | `DataLayerReminderWatch.kt:85-88` delete, `:104` `setUrgent()` |
| Phone: never vibrates the watch twice for the same alert | Code review | **Fail (Major M1)** | The last alert is kept only in memory (`DataLayerReminderWatch.kt:53-54`) |
| Phone regression: test task fires with the app closed, pane shown, Done clears it | Pixel_10a, overlay allowed | Pass | `phase-4-phone-pane-fired.png`. Notification `id=1 flags=ONGOING_EVENT|ONLY_ALERT_ONCE|NO_CLEAR|FOREGROUND_SERVICE|PROMOTED_ONGOING`. After pane Done: no Stickler notifications, no pending Stickler alarms, task `Done` (`phase-4-phone-after-done.png`) |
| Phone regression: notification fallback with the overlay denied | `appops … SYSTEM_ALERT_WINDOW deny`, 1-min task, app killed | Pass | Notification `id=2 flags=ONGOING_EVENT|PROMOTED_ONGOING` (no service) with Done, Missed and Snooze. It re-alerted after 60 s. Done from the shade cleared it (`phase-4-phone-notification-fallback.png`) |
| No crash from the Data Layer with no watch or companion app | logcat on Pixel_10a | Pass | 0 `FATAL EXCEPTION`. Each sync logs `W WatchSync: Couldn't sync with the watch … ApiException: 17: API_UNAVAILABLE` (`MISSING_COMPANION_APP`), which is caught |
| Watch: install and launch | `:wear:installDebug`, `monkey` | Pass | `MainActivity` resumed |
| Watch: notification permission request appears | First launch | Pass | `phase-4-watch-permission-prompt.png`. After Allow: `POST_NOTIFICATIONS: granted=true` |
| Watch: card shows "Nothing due" | Screenshot plus UI dump | Pass | `phase-4-watch-card-nothing-due.png` ("Stickler", "Nothing due") |
| Watch: channels vibrate only | `dumpsys notification` | Pass | `watch_reminders`: importance 4, `mSound=null`, vibration `[0,400]`. `watch_reminders_urgent`: `mSound=null`, `[0,1000,400,1000,400,1000]` |
| Watch: tile can be added and renders | `DEBUG_SURFACE add-tile`, `DEBUG_SYSUI show-tile` | Pass | `Index=[0]`. `phase-4-watch-tile-nothing-due.png`. Tapping the tile started `MainActivity` (logcat `START … wear.presentation.MainActivity` from sysui). It also rendered after `am kill` (`phase-4-watch-tile-cold.png`, possibly cached) |
| Watch: complication provider listed | `dumpsys package` | Pass | `CurrentTaskComplicationService` with `ACTION_COMPLICATION_UPDATE_REQUEST`, permission `BIND_COMPLICATION_PROVIDER`. Tile service has `BIND_TILE_PROVIDER`. `PhoneDataService` is registered for `DATA_CHANGED` |
| Watch: complication renders on a watch face | `DEBUG_SURFACE set-complication` | Manual needed | Failed: "Watch face package is not installed" (emulator default face is declarative) |
| Watch: no crashes | `logcat -b crash` | Pass | Only `android.hardware.uwb-service` (emulator system HAL) aborts. Nothing from the app |
| Watch: due card, ongoing notification and activity, vibration, tile with Done, Missed, phone unreachable path | Need data from a paired phone | Manual needed | Code reviewed, see Findings |

## 4. Findings

### Blocker
None.

### Major

**M1. After the phone's process dies, a quiet update vibrates the watch again.** `app/src/main/java/com/isedalabs/stickler/watch/DataLayerReminderWatch.kt:53-54, 92-99`, with `wear/.../sync/PhoneDataService.kt:49-54`.
- `lastAlert` and `lastEscalated` live only in memory. The watch decides whether to vibrate from the key `taskId@alertAt`.
- Android often kills the phone process between alarms. After that, any quiet `refresh()` republishes the task with `alertAt = scheduledAt`. Quiet refreshes come from opening the app (`restoreSurfaces`), Undo, a silent title edit, or snoozing or resolving another task.
- `alertAt = scheduledAt` never matches the key of the last real alert (that one was `clock.instant()` at alert time). So the watch treats it as a new alert and vibrates. `escalated` also falls back to false.
- In practice, opening Stickler on the phone while a task is due can buzz the watch.
- Spec (decision 2026-12-21, and the ReminderWatch contract): the watch vibrates on each fire and re-alert, and quiet changes don't vibrate.
- Suggested fix: derive `alertAt` and `escalated` from the event log (the last Fired, Realerted, Escalated or Reposted event since the task last fired), or persist them. Add a unit test that covers a new process.

### Minor

1. **After the watch reboots or the app updates, the watch reminder is lost until the next phone change.** `wear/src/main/AndroidManifest.xml` has no `BOOT_COMPLETED` or `MY_PACKAGE_REPLACED` receiver. Notifications don't survive a reboot, and the data item hasn't changed, so `PhoneDataService` isn't called. The ongoing notification and ongoing activity come back only at the next re-alert (default 5 min). The card and tile still work, because they read the Data Layer cache.
2. **A race can clear the next task's notification on the watch.** `WatchActionReceiver.kt:42-50` (`WatchActions.perform`) and `MainActivity.kt:80`. After a successful send, the watch clears its single notification (id 1) and `MainActivity` sets the store to null. If the phone's update for the next due task (`moreDue > 0`, same-time tasks) arrives first, those calls wipe the new task's notification and card. The phone republishes identical data, so no new `onDataChanged` arrives; it comes back at the next re-alert. The same happens if the message reaches the phone node but the phone app fails to handle it (`sendMessage` success means delivered, not applied).
3. **A swipe re-post on the phone, and Undo after a watch Missed, vibrate the watch.** `ReminderEngine.kt:241` → `show()` → `watch.alert`. Undo: `DataLayerReminderWatch.kt:86` clears `lastAlert`, so the restored task gets a new key. The spec decision names only fire and re-alert. Confirm with Misi, or make repost and Undo quiet.
4. **A re-alert for a due task that isn't the current one doesn't vibrate the watch.** `DataLayerReminderWatch.kt:98-99` (same-time tasks, where each re-alerts separately). This is probably acceptable; note it in the spec.
5. **The publisher's alert/quiet logic and the watch's `isNewAlert` dedupe have no tests.** `WatchSyncTest` covers the codec and the engine's calls to a fake only. The rule that decides watch vibrations lives in `:app` and `:wear`, where it isn't covered. CLAUDE.md requires reminder behaviour to be unit-tested.
6. **The phone logs noisily with no watch.** `DataLayerReminderWatch.kt:63` logs a full `ApiException 17` stack trace at W on every engine call when the Wear OS app isn't installed (seen on Pixel_10a). Harmless. Consider checking API availability once.
7. **The phone's Undo notification may be bridged to the watch.** `AndroidReminderNotifier.kt:110-120` builds the "Marked missed · Undo" notification without `setOngoing` or `setLocalOnly(true)`. Wear OS may bridge it, which puts an Undo on the watch, against the decision "Undo is offered on the phone". Check manually (step 7 below).
8. **Tile Done can block for up to 20 s.** `CurrentTaskTileService.kt:39-49`: `onTileRequest` waits up to 10 s for capability plus 10 s per node send, and the tile host may time out first. A quicker optimistic render would be safer.
9. **Lint `WearRecents` (×2).** The open-app intents use `FLAG_ACTIVITY_NEW_TASK` without the Wear recents pattern. `GradleDependency` reports newer versions of the new watch libraries.

### Reviewed and found correct
- No `USE_EXACT_ALARM`, and no new permissions on the phone (merged manifest checked).
- Phone notification posting is unchanged. Watch calls are queued on their own IO coroutine and errors are caught, so the fallback can't be broken by the Data Layer (confirmed on device).
- `WatchMessageService` is exported for `MESSAGE_RECEIVED` with `pathPrefix=/stickler/action`. `runBlocking` runs on the listener's background thread.
- The watch checks `POST_NOTIFICATIONS` before notifying (`WatchReminder.kt:56`), catches `SecurityException`, and re-applies the state when permission is granted later.
- Watch notification actions use explicit, immutable PendingIntents with per-task data URIs, and the receiver isn't exported.
- The phone-unreachable path keeps the reminder and shows a toast (`WatchActions.perform`).
- Capability resources (`stickler_phone`, `stickler_watch`) use `tools:keep`. Times cross the link as UTC epoch millis and are formatted in the local zone only for display.

## 5. Manual tests for Misi

Setup for paired emulators (Android Studio Device Manager → "Pair Wearable"; needs the Wear OS app and a Google account on the phone emulator), or for a real phone and watch:
- Install with `./gradlew :app:installDebug` on the phone and `./gradlew :wear:installDebug` on the watch. Use the same debug build on both, so the signing keys match.
- On the phone, grant notifications, exact alarms and "Display over other apps". On the watch, open Stickler once and tap Allow.
- On the phone: Debug → "Re-alert 1 min".

1. **Gate: Done on watch.** On the phone, Debug → "1 min", then HOME. Wait for the fire.
   - Expected on the watch within ~2 s: one short vibration, an ongoing notification "Test task / Due now" with Done and Missed, and the ongoing-activity icon on the watch face.
   - Tap Done on the watch notification. Expected within ~5 s: the phone notification and pane are gone, and Today shows the task Done. The watch notification is gone, and the card and tile show "Nothing due".
2. **Done from the card and from the tile.** Repeat step 1, but tap Done in the watch app, then (with a new task) on the tile. Same expected result.
3. **Missed on the watch.** Repeat step 1 and tap Missed on the watch. Expected: the phone clears and shows "Marked missed · Undo" for 10 s. Tap Undo on the phone. The task comes back on the phone and the watch.
4. **Re-alerts and escalation.** Leave a task due for 5 min. Expected: the watch vibrates once a minute; from the 4th re-alert, a long triple vibration; never any sound.
5. **M1 check.** With a task due, run `adb shell am kill com.isedalabs.stickler` on the phone (app in background), then open Stickler on the phone. Expected per spec: no watch vibration. A vibration confirms M1.
6. **Phone unreachable.** With a task due, turn on airplane mode or Bluetooth off on the watch (on emulators, disconnect the pairing). Tap Done on the watch. Expected: the toast "Couldn't reach your phone…", and the reminder stays. Reconnect and tap Done again: it clears on both.
7. **Bridging.** In steps 1-3, check that no second (bridged) Stickler notification appears on the watch, especially the phone's "Marked missed · Undo".
8. **"+N more due".** On the phone, add two quick-add tasks for the same minute. Expected: the watch shows the later one with "+1 more due". Done on the watch then shows the other.
9. **Watch reboot.** With a task due, reboot the watch. Expected per spec: the ongoing reminder is back soon after boot. Today it returns only at the next re-alert (Minor 1).
10. **Complication.** Long-press the watch face → Edit → Complications → "Stickler task". Expected: "Clear" when nothing is due, and the task title when one is due. It updates within seconds of a change, and a tap opens the app.
11. **Notification permission denied on the watch.** Clear the watch app's data, open it and tap Don't allow. Fire a task. Expected: no watch notification, but the card and tile still show the task, and the phone works normally.
12. **Real watch only.** Vibration strength, and whether the ongoing activity shows on the face and in recents (Samsung One UI Watch may differ).

## 6. Notes
- `docs/build-log.md` has uncommitted changes (+20 lines) that I didn't make, presumably the builder's Stage C handoff in progress. The log on disk at test start had no Stage C handoff note.
- The Wear emulator image reports API 37, so the watch wasn't tested on Wear OS 4 (API 33), the minimum.
- `am kill` on the phone didn't always end the process (the same pid was seen afterwards), so the process-death path in M1 was found by code review, not reproduced.
- Both emulators were shut down at the end. The phone emulator has re-alert at 1 min, and its overlay permission is set back to allow.
- Screenshots: `docs/test-reports/screens/phase-4-phone-pane-fired.png`, `phase-4-phone-after-done.png`, `phase-4-phone-notification-fallback.png`, `phase-4-watch-permission-prompt.png`, `phase-4-watch-card-nothing-due.png`, `phase-4-watch-tile-nothing-due.png`, `phase-4-watch-tile-cold.png`.

## Re-test round 1

Re-tested 2026-12-21 at `148e163` ("Phase 4: test round 1 fixes"), against `git show 148e163` and build-log "Test round 1". Watch emulator `Wear_OS_Small_Round` (API 37) only; the phone emulator wasn't started (see Notes below).

### Verdict
**Pass with issues.** M1 is fixed: the watch's alert time now comes only from the event log, the new tests show it stays put for quiet changes and moves on each re-alert and snooze end, and the reorder can't affect the phone's surfaces or escalation counting. Minors 1, 2, 3, 5, 6 and 7 are fixed (Minor 5 partly). Minors 4, 8 and 9 stay as known issues, plus one new Minor (R1, from before this round).

### Automated checks

| Command | Result |
| --- | --- |
| `./gradlew assembleDebug test lint` | BUILD SUCCESSFUL |
| Unit tests, forced re-run (`--rerun` on `:core`, `:app`, `:wear` `testDebugUnitTest`) | Pass. **164 tests**, 0 failures, 0 skipped: `:core` 144 (`WatchSyncTest` 18, including the 5 new `stateFor_*` tests), `:app` 16, `:wear` 4 |
| Lint | No errors. `:wear` 2 warnings (`WearRecents`, Minor 9), `:app` 29 warnings (versions, unused resources, style; same kinds as round 0), `:core` none |
| `connectedAndroidTest` | Not run. No phone emulator, and the phone-side change is only the Undo `setLocalOnly` and the publisher |

### Items

| Item | How tested | Result | Evidence |
| --- | --- | --- | --- |
| **M1** Quiet updates don't vibrate the watch after a phone process restart | Code review plus new unit tests | **Pass** | `DataLayerReminderWatch.kt` keeps no alert state in memory (only `loggedUnavailable`). `publish()` (`:73-80`) reads due tasks and `events.forTask(current.id)` from Room and calls `WatchSync.stateFor` (`WatchSync.kt:62-76`): `alertAt` = latest Fired/Realerted/Escalated, else `scheduledAt`, and `escalated` = latest is Escalated. Because the inputs are all in the DB, a new process publishes the same `taskId@alertAt` key, so the watch's `isNewAlert` (`PhoneDataService.kt:49-54`, which is in prefs and survives a delete) stays quiet |
| M1 quiet paths | `stateFor_alertTimeIsTheFire_andStaysPutForQuietChanges` (`WatchSyncTest.kt:154`) | Pass | `restoreSurfaces`, title edit, swipe (`onDismissed`) plus `onRepost`, 1 min+ later: same `alertAt`, new title. `stateFor_undoAfterMissedOnTheWatch_doesNotVibrateAgain` (`:192`): same `alertAt` after Missed (Watch) plus Undo. The tests call the pure `stateFor` on the DB state, which is the same thing a restarted process does |
| M1 re-alert, escalation, snooze end change it | `:173`, `:203` | Pass | Each `onRealert` gives a later `alertAt`. With `escalateAfter = 1`, the 2nd re-alert gives `escalated = true`. Snooze then `onTaskDue` logs a new Fired, so a later `alertAt` |
| M1 no harm to phone surfaces or ordering | Code review of `ReminderEngine.kt:250-258, 316-321` | Pass | Only `log(...)` moved before `show(...)`. `escalated` is still computed from `events.forTask(...)` **before** the log (`:254`), so `realertsSinceLastFire` counts the same as before, and the existing escalation tests still pass. `realertsSinceLastFire` reads Fired by position, and the Fired event is still logged after the status update and before `scheduleRealert`. `notifier.show` and `pane.show` don't read the event log (only `ReviewViewModel` and the publisher do), so the order can't change what the phone shows. The fallback rule is intact: `show()` still always calls `notifier.show` first (`:416-425`). The only new failure mode: a Room write error in `log` now stops `show` too, where before it came after. Very unlikely, not raised as a finding |
| Minor 1 Watch reboot/update restores the reminder | Code review plus watch emulator | **Pass** (restore with a cached task: Manual needed) | New `WatchBootReceiver.kt` loads the cached item and shows it with `alert = false`, then updates surfaces; `goAsync` with `finish()` in `finally`. Manifest adds `RECEIVE_BOOT_COMPLETED`. On the watch: `dumpsys package` lists `.wear.reminder.WatchBootReceiver` for `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`, `RECEIVE_BOOT_COMPLETED: granted=true`. After `adb reboot`, `dumpsys activity broadcasts history` shows `BOOT_COMPLETED` `DELIVERED … terminal +858ms` to `WatchBootReceiver`. `logcat -b crash`: nothing from the app |
| Minor 2 Clear only if the watch still shows that task | Code review | Pass | `WatchActionReceiver.kt:47-55` clears the store, the notification and the surfaces only when `shown == null \|\| shown.taskId == action.taskId`. `MainActivity.kt:80` no longer clears the store itself. The tile (`CurrentTaskTileService.kt:46-48`) renders the store's state after the action. The "delivered, not applied" sub-case is still open (low impact) |
| Minor 3 Swipe re-post and Undo are quiet on the watch | Code review plus test `:154`, `:192` | Pass | Re-post and Undo log `Reposted` and `Undone`, which aren't in `ALERT_EVENTS`, so `alertAt` stays the same. This matches the spec decision (vibrate on fire and re-alert only) |
| Minor 5 Tests for the alert/quiet rule | `WatchSyncTest` | Partly fixed | The rule is now in `:core` (`stateFor`) and has 5 tests driven by real engine runs. The watch's `isNewAlert` dedupe (`PhoneDataService.kt:49-54`) is still untested; it's a small key comparison |
| Minor 6 Log the no-watch error once | Code review | Pass | `DataLayerReminderWatch.kt:55-56`: W with the stack trace once, then D. Not checked on the phone |
| Minor 7 Undo notification is phone-only | Code review | Pass | `AndroidReminderNotifier.kt:121` `setLocalOnly(true)`. Bridging needs a pairing to see (manual step 7) |
| Minor 4, 8, 9 | Build log | Known issues | Unchanged, as stated |
| Watch app still launches | `:wear:installDebug`, `am start` | Pass | `topResumedActivity … wear.presentation.MainActivity`. `docs/test-reports/screens/phase-4-retest-watch-launch.png` ("Stickler / Nothing due") |

### New finding

**R1 (Minor, pre-existing, not a regression).** When two tasks are due at the same time and the one the watch shows is resolved, the watch vibrates for the other. `PhoneDataService.kt:51`: the key `taskId@alertAt` changes from B to A, so `isNewAlert` returns true, even though A's alert already happened. The round 0 code did the same. Spec line 62 says one vibration at the task time and on re-alerts. Decide whether a handover between same-time tasks should buzz (arguably useful), and write it in the spec next to Minor 4.

### Observation (no change needed)
- After a **phone** reboot, `rescheduleAll` re-shows a Due task with `show(task)` (`ReminderEngine.kt:293`). That alerts on the phone, but nothing is logged, so the watch now stays quiet where it used to vibrate. This fits "quiet unless fire or re-alert", and the next re-alert vibrates the watch as normal.

### Manual tests for Misi (round 1 additions)
1. **M1** (round 0 step 5): with a task due on paired devices, `adb shell am kill com.isedalabs.stickler` on the phone, then open Stickler on the phone, rename the task, and swipe its notification (if the fallback is in use). Expected: no watch vibration at any point. The next re-alert vibrates once.
2. **Watch reboot** (round 0 step 9): with a task due, reboot the watch. Expected: within about 10 s of boot, the ongoing reminder and ongoing activity are back, with no vibration.
3. **Same-time handover** (R1): two quick-add tasks for the same minute, then Done on the watch. Note whether the watch vibrates when the second task appears, and decide whether that's wanted.

### Notes
- The watch emulator was started with `-no-snapshot-save`, rebooted once, and shut down at the end (`adb devices` empty). The Pixel_10a emulator wasn't started: the phone-side changes are the publisher (covered by unit tests) and one builder flag on the Undo notification. Neither touches the notification or pane paths, which round 0 verified on the device.
- Full re-run test results are in `core/build/test-results/testDebugUnitTest/` (timestamp 17:03, this run).
