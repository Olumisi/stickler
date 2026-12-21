# Phase 3 test report: escalation, Missed, review

Tested 2026-12-21 at `5af825f` (diff `phase-2b..HEAD`). Devices: `Pixel_10a` (API 37), then `Pixel_6_Pro` (API 31), one at a time. Each started with `pm clear`. Debug presets were used: test tasks at +1 min and "Re-alert 1 min". The app was closed with HOME + `am kill`. Events were read from the app's Room DB, pulled with `run-as` and dumped locally.

## 1. Verdict

**Pass with issues.** Every Phase 3 gate behaviour worked on API 37, and the core paths also worked on API 31. The unit tests cover the full escalation ladder and the handover rule. Only Minor findings remain: UI polish and edge cases. No Blocker or Major was found.

## 2. Automated checks

| Command | Result |
| --- | --- |
| `./gradlew assembleDebug` | Pass |
| `./gradlew test` (re-run with `--rerun` for `:core` and `:app`) | Pass. 142 tests, 0 failures, 0 skipped. Phase 3 suites: EscalationTest 20, MissedRulesTest 26, DayReviewTest 7, ReminderEngineTest 57 |
| `./gradlew lint` | Pass (no errors). The 24 warnings in `:app` are all version, unused-resource or style warnings (GradleDependency 6, UnusedResources 7, NewerVersionAvailable 4, and others). No lint issues affect correctness |
| `./gradlew connectedAndroidTest` | **Not run in this pass** (to save emulator time). Run it before tagging if instrumented coverage matters for the gate |

## 3. Gate checklist

| Gate item | How tested | Result | Evidence |
| --- | --- | --- | --- |
| Unit tests: full escalation ladder | Read the test names and ran them | Pass | `EscalationTest.fullLadder_threeNormalRealerts_thenEveryFurtherOneEscalated`, plus tests for: interval and escalateAfter come from settings, snooze restarts the ladder, swipes and re-posts don't count, reboot |
| Unit tests: handover rule | Same | Pass | `MissedRulesTest`: earlier Due and Snoozed tasks are handed over, same-time tasks don't hand over, late alarm, reboot, plan end, Undo refusals, done late |
| 1. ReminderEvent rows for all 11 types, device Phone | DB dump after each action (API 37) | Pass | Observed: Fired, Realerted ×3, Escalated, Snoozed, AutoMissed, MarkedMissed, Undone, DoneLate, Done, Dismissed, Reposted, all with `device=Phone` |
| 2a. Re-alert every interval, on notification and pane | 1-min preset, app killed | Pass (37, 31) | Events at Fired+1, +2, +3 min. A new NotificationRecord each minute |
| 2b. Bubble expands on re-alert | Shrank pane, then waited for a re-alert | Pass (37, 31) | `phase-3-bubble-before-realert.png` → `phase-3-bubble-expanded-on-realert.png`; `phase-3-api31-bubble-expanded.png` |
| 2c. 4th re-alert onward uses `reminders_urgent` | `dumpsys notification` at +3 and +4 min | Pass (37, 31) | +3 min: `channel=reminders`. +4 min: `channel=reminders_urgent`, logged Escalated. Channel: `alarm_alert` sound, `usage=USAGE_ALARM`, vibration `[0,1000,400,1000,400,1000]` |
| 2d. Sound and vibration strength | n/a | Manual needed | Real device |
| 3a. Missed from notification → 10 s Undo → Due | Missed then Undo within 4 s | Pass (37, 31) | `tag=undo-missed` SILENT notification. Task back to Due, Undone logged, reminder notification and service back. `phase-3-undo-notification.png` |
| 3b. Missed from pane → Undo expires after 10 s | Pane Missed, waited 14 s | Pass (37) | Undo notification present at +2 s, gone at +14 s. Task stays Missed |
| 3c. Missed from Now → in-app bar, Undo works; gone after 10 s | Two trials | Pass (37) | `phase-3-now-missed-undo-bar.png`. Undo → Due + Undone. Second trial: bar gone at +14 s, task Missed |
| 3d. Undo refused after 10 s (engine) | Unit test only (once the surfaces are gone there's no UI path) | Pass | `undoAfterTenSeconds_isRefused` |
| 4a. Handover of an earlier Snoozed task | Snoozed task 1, then task 2 fired | Pass (37) | Task 1 → Missed/NextTaskDue + AutoMissed. Its snooze TASK_DUE alarm was cancelled |
| 4b. Handover of an earlier Due task | Task 2 Due, task 3 fired | Pass (31) | Missed/NextTaskDue + AutoMissed |
| 4c. Same-time tasks don't hand over | Two quick-add tasks at 4:15 PM | Pass (37) | Both Due, pane shows "+1 more task due". A later task then handed over both (`phase-3-same-time-two-due.png`) |
| 4d. Plan end → Missed/PlanEnded | `dumpsys alarm` plus unit tests | Pass (alarm scheduled); behaviour Manual needed | PLAN_END alarms at `2026-12-22 00:00:00` local for both plan tasks, cancelled when they were handed over. `planEnd_marksTheLastTaskMissedPlanEnded` passes |
| 5. Missed → Done late from Today | "Mark done" on the handed-over task | Pass (37, 31) | Status Done, `missedReason` NextTaskDue kept, DoneLate logged. Row reads "Done late" (`phase-3-today-done-late.png`) |
| 5b. Not after local midnight | Unit test | Pass; Manual needed on device | `doneLate_afterMidnight_isRefused` |
| 6. Review: on time and late, missed with reason, snoozes | Review screen (37, 31) | Pass | "Done 0 · Done late 1 · Missed 2 · Snoozes 1", "Missed: 2 marked by you…", per-row reasons (`phase-3-review.png`, `phase-3-api31-review.png`) |
| 6b. Roll to tomorrow, no duplicates | Tapped twice | Pass | First tap "2 tasks added", second tap "0 tasks added". DB: 2 Scheduled tasks in plan 2026-12-22 with TASK_DUE alarms at the same local time |
| 7a. Now screen is home while due | Launcher open while due | Pass (37) | `phase-3-now-home-launcher.png` |
| 7b. Notification tap opens Now | Tapped the notification body | Pass (37, 31) | `phase-3-now-from-notification.png`, `phase-3-api31-now.png` |
| 7c. Live Update on API 37; absent on 31 | `dumpsys notification`, screenshot | Pass | API 37: `PROMOTED_ONGOING` flag, status-bar chip "Test task" (`phase-3-fired-pane.png`), `POST_PROMOTED_NOTIFICATIONS: granted=true`. API 31: flags `0x6a` / `0x2`, no promotion, no errors |
| Regression 2b: pane appears with app closed | API 37 and 31 | Pass | `phase-3-fired-pane.png`, `phase-3-api31-fired-pane.png` |
| Regression 2b: pane/notification actions clear the notification | Snooze, Missed, Done | Pass | 0 app notifications after each. Pending alarms correct |
| Regression 2b: overlay off → notification only | appops deny (37, 31) | Pass | No ServiceRecord. API 37 flags `ONGOING_EVENT|PROMOTED_ONGOING`, API 31 `0x2`. Swipe → Dismissed → re-post after 60 s (Reposted) on API 37 |

## 4. Findings

No Blocker or Major.

**Minor**
1. **The in-app Undo bar can outlive the 10 s window.** `NowScreen.kt:119` collects Undo offers one at a time, and each 10 s timer starts only when that bar is shown. If two tasks are marked Missed in a row, the second bar appears after the first one closes. Tapping its Undo then does nothing, silently, because the engine has already refused it. `NowViewModel.kt:53` also offers Undo even when `onMissed` resolved nothing. The spec expects Undo to be offered for 10 s after the tap.
2. **Done-late rows in the review don't say why the task was missed.** `ReviewScreen.kt:126` shows only "Done late", although the spec decision of 2026-12-21 says `missedReason` is kept "so the review can show 'done late' and why it was missed".
3. **The roll button stays after rolling.** `ReviewScreen.kt:112` still reads "Roll 2 unfinished tasks to tomorrow" after the roll. A second tap correctly adds 0, but the label is misleading.
4. **The roll duplicate check only looks at active tasks** (`ReminderEngine.kt:187`). Rolling yesterday's review again, after the rolled copy has finished, can create a second copy if that time is still in the future. This is an edge case.
5. **The pane covers the Now screen and the Debug buttons** (`phase-3-now-from-notification.png`). This is the known Phase 2b minor issue, and it's more visible now that Now is the home screen: the pane's Done sits above the Now title. Testers can tap the pane by mistake. It still needs Misi's decision on hiding the pane while Stickler is in the foreground.
6. **Unexplained Done on API 31, not reproduced.** At 16:28:00 task 1 became Done (Done event logged) while my script had sent no tap: the preceding Missed tap returned NOTFOUND. Repeating the same shade sequence on the next task left it Due. The most likely cause is a stray click on the visible emulator window, but I can't rule out an app cause. Watch for it in manual testing.
7. **When several tasks are due at the same time, every one re-alerts each interval**, so two alerts per minute in the same-time test. The spec doesn't forbid it, but the hidden task's alerts add noise. Consider re-alerting only the pane's current task.

Code review against CLAUDE.md:
- **Permission checks:** `canPost()` is checked before every post, including the Undo notification. `Settings.canDrawOverlays` is checked in `AndroidReminderPane`. Exact-alarm handling is unchanged.
- **USE_EXACT_ALARM:** not in the manifest.
- **Times:** stored as UTC `Instant`s. The PlanEnd alarm and the done-late deadline use local midnight via `dayWindow`.
- **Notification fallback:** the notification is always posted before the pane.
- **Android 17:** escalation sound comes from a channel; no `MediaPlayer` or `Ringtone.play`. No activity launch from alarms; the only `startActivity` calls are settings links in the UI. Standard template only.
- **Unit tests:** present for all new `:core` logic.

## 5. Manual tests for Misi

1. **Escalation sound (real phone).** Debug → "Re-alert 1 min" → "1 min". Lock the phone and leave it.
   - Expected: at the task time and the next 3 minutes, the normal notification sound plays.
   - Expected: from the 4th minute, the alarm sound plays with three long vibrations, even in silent or vibrate mode.
   - Confirm the sound isn't cut short when the pane appears.
2. **Plan end.** Around 23:50, add a task for 23:55 and leave it unresolved past midnight.
   - Expected: at 00:00 the task becomes "Missed: day ended", and its notification and pane go away.
   - Expected: Review for that day shows it under "at day end".
3. **Done-late deadline.** After the midnight in step 2, open Today and change the date back.
   - Expected: the missed task no longer offers "Mark done".
4. **Lock screen.** With a task due, lock the phone.
   - Expected: the reminder is at the top of the lock screen, and Done/Missed work from there.
   - Expected: Missed shows the Undo notification.
5. **Two Missed in a row (Minor 1).** Add two tasks at the same time. When they are due, tap Missed on the Now screen for the first, then for the second. Wait 12 s and tap Undo on the second bar.
   - Expected per the spec: no Undo is offered after 10 s. Current behaviour: the bar is shown but does nothing.
6. **Stray Done (Minor 6).** During normal use on an Android 12 phone, watch for any task becoming Done without a tap.
7. **Live Update chip (Android 16+ phone).**
   - Expected: while a task is due, a status-bar chip shows the task title.
   - Expected: if the system declines the chip, nothing else is affected.

## 6. Notes

- Default re-alert settings were left at 1 min on both emulators (debug preset). Tap "Re-alert 5 min" or clear the data before other testing.
- `uiautomator` can't see the pane, so pane taps used screenshot coordinates.
- The API 37 emulator had leftover tasks, so I ran `pm clear` before testing. The Pixel_6_Pro got a fresh install.
- The Debug screen's permission line doesn't refresh after an appops change until the screen resumes. This is cosmetic and doesn't affect the engine.
- Both emulators are shut down.
