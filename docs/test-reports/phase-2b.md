# Phase 2b test report: Stickler pane

Tested 2026-12-21 at `c85fc1f` (fix diff `e4b07d1..HEAD`, phase diff `ae1ccbe..HEAD`) on `Pixel_10a` (API 37) and `Pixel_6_Pro` (API 31, `ro.build.version.sdk` = 31).

## 1. Verdict

**Pass with issues.** Blocker 1 is fixed. Across 31 trials on both API levels, a resolved task's notification was cleared every time, and a still-due task's notification stayed every time (9 trials). Gates 1, 3, 4 and 5 still pass, and the kill/restart and app-open checks do too. The issues left are four Minors carried over from the last round, plus one new Minor: the fix has no instrumented test.

*Re-test round 2 (the final round), at commit `c85fc1f`.*

## 2. Automated checks

| Command | Result | Counts |
|---|---|---|
| `./gradlew assembleDebug` | Pass | - |
| `./gradlew test` | Pass | 89 tests, 0 failures (`:core` 72, including the 2 new `ReminderEngineTest` cases; `:app` 16; `:wear` 1) |
| `./gradlew lint` | Pass (0 errors) | `:app` has the same 22 warnings as the last round (GradleDependency 6, UnusedResources 7, NewerVersionAvailable 4, AndroidGradlePluginVersion 2, ObsoleteSdkInt 1, PluralsCandidate 1, RedundantLabel 1). `:core` and `:wear`: "No issues found." |
| `:app:connectedAndroidTest :core:connectedAndroidTest` on API 37 | Pass | `:app` 2, `:core` 9, 0 failures, 0 skipped |
| `:app:connectedAndroidTest :core:connectedAndroidTest` on API 31 | Pass | `:app` 2, `:core` 9, 0 failures, 0 skipped ("Pixel_6_Pro(AVD) - 12") |

## 3. Gate checklist

Each trial ran the same way. A Debug "1 min" task was created, then HOME, Clock opened, and `am kill` run (`pidof` was empty). After the task became due, the action was tapped: pane buttons by coordinates, notification buttons through the expanded shade. Then `dumpsys notification` was read at +1.5 s and +5.5 s, along with the FGS state (`dumpsys activity services`) and the overlay window (`dumpsys window`). Statuses were checked on the Debug screen's stored-task list at the end of each API level.

| # | Gate item | How tested | API 37 | API 31 | Evidence |
|---|---|---|---|---|---|
| 1 | With overlay on and Stickler closed, the pane appears over another app when a task is due | Overlay `allow`, Clock in the foreground, wait for the alarm | **Pass** | **Pass** | The card shows the title, "Due now", Done, Missed, Snooze and Shrink. There is one notification, as the FGS notification (`FOREGROUND_SERVICE` on 37, `flags=0x62` on 31). The FGS start was allowed (`SYSTEM_ALERT_WINDOW_PERMISSION` on 31). `phase-2b-api37-pane-over-clock.png`, `phase-2b-api31-pane-over-clock.png` |
| 2 | Done, Missed and Snooze on the pane work and clear the notification too | 17 trials on API 37 and 14 on API 31 that resolved the last due task. 5 and 4 trials resolved one of two due tasks. Actions mixed pane and notification, one and two tasks due, a snoozed task coming back due, and runs after a crash restart, a reboot and an app-open restore (see below) | **Pass** | **Pass** | **Last task resolved:** API 37 17/17 and API 31 14/14 had no Stickler notification at +1.5 s or at +5.5 s, with no FGS and no overlay window left. **Still-due task:** 5/5 and 4/4 kept the other task's notification, which became the FGS notification while the pane switched to it. The stored statuses match every action. `phase-2b-api37-after-last-resolved.png`, `phase-2b-api37-statuses.png`, `phase-2b-api31-statuses.png`, `phase-2b-api37-shade-with-pane.png`, `phase-2b-api31-shade-with-pane.png` |
| 3 | The pane shrinks to a bubble, snaps to an edge, expands on tap, and can be dragged but not closed | Shrink tap, `input swipe` drags, a tap on the bubble, frames from `dumpsys window` | **Pass** | **Pass** | API 37: the bubble `[901,445][1080,624]` snaps right. A drag snaps it left to `[0,1191]`. A drag past the bottom-right clamps it to `[901,2182][1080,2361]`. A tap expands it to `[260,1897][1080,2361]`, still on screen. The card dragged off the top-left clamps to `[0,146]`. API 31: the bubble is 238 px, snaps right and then left (`[0,1363]`), clamps to `[1202,2714][1440,2952]`, expands to `[348,2336][1440,2952]`, and the card clamps to `[0,169]`. There is no close control, and the notification stays the whole time. `phase-2b-api37-bubble.png`, `-bubble-dragged-left.png`, `-expanded-after-tap.png`, `phase-2b-api31-bubble.png`, `-bubble-dragged-left.png`, `-expanded-after-tap.png`, `-card-dragged.png` |
| 4 | After a reboot, the pane comes back for a due task without the app being opened | A Due task with the pane up, then `adb reboot`, unlock, and the app not opened | **Pass** | **Pass** | `Background started FGS: Allowed … code:BOOT_COMPLETED` (37) and `code:SYSTEM_ALERT_WINDOW_PERMISSION … BOOT_COMPLETED` (31). The notification and the pane came back about 26 to 27 s after unlock. Resolving the task afterwards cleared it (counted in gate 2). `phase-2b-api37-after-reboot.png`, `phase-2b-api31-after-reboot.png` |
| 5 | With overlay off, reminders arrive as notifications exactly as in Phase 1 | Overlay `deny` (then waited 20 s), two tasks scheduled, app closed | **Pass** | **Pass** | There were no service and no pane window, and 2 notifications with 3 actions each (37: `ONGOING_EVENT`; 31: `flags=0x2`). On API 37, a swipe set a `REPOST` alarm for +58 s, and the notification was back at +65 s. On API 31, Done from the notification cleared it. `phase-2b-api37-fallback-shade.png`, `phase-2b-api31-fallback-shade.png` |
| - | The pane returns when the app is opened | Two tasks became due with the overlay denied. Then overlay `allow`, and the app was opened | **Pass** | **Pass** | The pane shows the later task with "+1 more task due". Both notifications are present, and the later one is the FGS notification. Back over Clock, Missed then Done on the pane cleared each in turn. `phase-2b-api37-pane-restored-on-app-open.png`, `phase-2b-api31-pane-restored-on-app-open.png` |
| - | With two due, the other task takes over | Two 1-min tasks, then Done on the pane | **Pass** | **Pass** | The remaining task's notification becomes the FGS notification, and the pane shows it. `phase-2b-api37-two-due.png`, `-done-other-takes-over.png`, `-snoozed-returns-two-due.png`, `phase-2b-api31-two-due.png`, `-done-other-takes-over.png` |
| - | The process dies with the pane up | API 37: `run-as … kill -9`. API 31: `am crash` | **Pass** | **Pass** | "Scheduling restart of crashed service … in ~1000ms". There were 0 notifications at +0.5 s, and the notification and the pane were back by +4.5 s with no crash dialog. A later Done cleared everything. `phase-2b-api37-after-kill-restart.png`, `phase-2b-api31-after-crash-restart.png` |

## 4. Findings

### Blocker

None.

### Major

None.

### Minor

1. **The fix has no instrumented test.** `SticklerPaneService.kt:166-186` (`stopAndClean` / `stop(removeNotification)`) is covered only by device trials. The `:core` tests cover the second-Done cancel (`ReminderEngineTest.doneOrMissed_onAlreadyResolvedTask_stillClearsLeftoverNotification`). The instrumented test suggested last round would guard against the race coming back: resolve the last due task with the service running, then assert `NotificationManager.activeNotifications` is empty.
2. **The pane covers Stickler's own screen** (carried over). This happened again here: on API 37, the Debug screen's "1 min" tap landed on the pane's Done and resolved task #12. Its notification cleared correctly. This needs a spec decision: hide the card, or start it as the bubble, while Stickler is in the foreground.
3. **Revoking the overlay while the pane is up isn't observed** (carried over, not re-tested). `SticklerPaneService.kt:97-104` runs only on a database change. The notification stays, so the fallback holds.
4. **The pane flags are tested at policy level only** (carried over). `allowShrinkToBubble = false` and `requireOverlayPermission = true` weren't exercised in the UI.
5. **The service's restart and hand-over paths have no automated test** (carried over). These are `SticklerPaneService.kt:64,83` and `:118-127`. Both passed on the devices.

### Resolved since the last round

- Blocker 1 (a resolved task's notification left behind): fixed by `STOP_FOREGROUND_REMOVE` when the foreground task isn't Due (`SticklerPaneService.kt:176-181`), and by `resolveLocked` cancelling even for an already-resolved task (`ReminderEngine.kt:188-192`). The bug was 6/15 before. Now 0/31 trials left a notification behind, and 0/9 still-due notifications were lost.

### Code review: passes

- There is no `USE_EXACT_ALARM`. The permission checks are intact: `canDrawOverlays` in `render()` (`:100`), and `ForegroundServiceStartNotAllowedException` caught in `promote()`.
- `DETACH` is still used whenever the old foreground task is Due, so the fallback notification is never removed for a due task. `previousDue` is read before `stop()` (the comment explains why).
- Done/Missed on a resolved task only cancels. It doesn't change the status (`missedThenDone_doesNotChangeAResolvedTask`).
- Android 17 rules: the pane launches no activity, plays no background audio, and uses the standard notification template. The FGS type branches on `SDK_INT >= 34`. Times stay as `Instant` (UTC).

## 5. Manual tests for Misi

1. **Real phone, Done from both surfaces.** Do this 10 times: Debug → "1 min", Home, open another app, wait for the pane, then tap Done (5 times on the pane, 5 times on the notification). *Expected:* every time, the card and the notification disappear together, and the shade shows no Stickler notification.
2. **Lock screen notification.** Set a PIN, let a task become Due with the pane up, then lock the phone. *Expected:* the lock screen shows the Stickler notification, with no card, and after unlocking the card is back. (Round 1 confirmed the pane hides while locked: `phase-2b-api37-lockscreen.png`, `-after-unlock.png`. The emulator lock screen didn't show the notification card.)
3. **Revoke in Settings.** With the pane up, turn off Settings → Apps → Stickler → Display over other apps. *Expected:* the card goes away, the notification stays, and Stickler doesn't crash. (Round 1 tested this only with `appops`: `phase-2b-api37-overlay-revoked-while-up.png`.)
4. **Real phone, pane over apps.** Repeat gates 1, 3 and 4 on your own phone, especially a Samsung or Xiaomi one if available, because battery managers can block the boot start.
5. **Sound.** A task becoming Due alerts once. A sticky restart or opening the app re-posts silently, with no second sound or vibration.

## 6. Notes

- **After a reboot, there is a gap of about 25 s before the reminder comes back.** Both the notification and the pane return when `BOOT_COMPLETED` arrives, about 25 s after unlock on both emulators. Round 1 noted the notification back "right away", so this may just be emulator timing. Worth watching on a real phone.
- **Settings hides overlays.** That's a system rule (`phase-2b-api37-settings-hides-overlay.png`, from round 1). Test over Clock or another app.
- **Killing the app.** `am kill` doesn't kill the process while the FGS runs. Use `run-as com.isedalabs.stickler kill -9 <pid>` (API 37) or `am crash com.isedalabs.stickler` (API 31).
- **API 37 autogroup summary.** With two Stickler notifications, the system adds an autogroup summary (`id=0`, `AUTOGROUP_SUMMARY`). It sometimes stays briefly with one child, and it went away when that child was cleared. It's system-owned, not the app's.
- **API 31 shade.** A system "Set a screen lock" notification can collapse Stickler's notification, so its buttons appear only after you expand it.
- **Screenshots.** Every `phase-2b-*` file is from this run, except four kept from round 1 and labelled above: `api37-lockscreen`, `api37-after-unlock`, `api37-settings-hides-overlay` and `api37-overlay-revoked-while-up`. The round 1 leftover-notification screenshots were deleted, because they show the fixed bug.
- **Emulators.** Both emulators were shut down (`adb devices` is empty). No source, build or spec files were changed.
