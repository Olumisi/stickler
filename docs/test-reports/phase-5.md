# Phase 5 test report: onboarding and settings

Tester: independent QA agent, 2026-12-21. Range: `phase-4..7eb6e3d` (slices `1cc1ae1`, `a764dbc`, `7792da7`). Devices: Pixel_10a emulator (API 37), Pixel_6_Pro emulator (API 31), one at a time.

## 1. Verdict

**Pass with issues.** The gate holds on the API 37 emulator: a scripted fresh-install run reached a firing reminder (pane, notification and Live Update chip) in 114 s, and every gate item below works on API 37 and API 31. There are no Blockers or Majors. There are 9 Minors, and two items need a human: the timing with a real person, and the battery step on a Samsung or Xiaomi phone.

## 2. Automated checks

| Command | Result | Counts |
| --- | --- | --- |
| `./gradlew assembleDebug` | Pass | n/a |
| `./gradlew test --rerun-tasks` | Pass | 173 tests, 0 failures, 0 skipped (core 153, app 16, wear 4). New: `OnboardingTest` (7), two full-screen tests in `EscalationTest` |
| `./gradlew lint` | Pass, 0 errors | app: 29 warnings, wear: 2 (`WearRecents`), core: 0. None is in Phase 5 code (versions, unused colours, two `PluralsCandidate`, `ObsoleteSdkInt` in Theme.kt, `LocalContextResourcesRead` in ReviewScreen.kt) |
| `./gradlew connectedAndroidTest` (Pixel_10a, API 37) | Pass | 13/13 (app 2, core 11, wear 0) |
| `./gradlew :app:assembleRelease` | Pass | Unsigned release APK built. Its permissions (aapt2): no `USE_EXACT_ALARM`, no `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` |

## 3. Gate checklist

| Gate item | How tested | Result | Evidence |
| --- | --- | --- | --- |
| New install reaches a working reminder in under 2 min (API 37) | `adb uninstall`, `adb install`, then a scripted run of every step: grant notifications, exact alarms and overlay in the system screens, skip full screen, "Remind me in 1 minute", Finish, Home. The script polls `dumpsys notification` | Pass (emulator, scripted). Human timing: Manual needed | Timeline: +4 s launched, +54 s practice scheduled, **+114 s reminder posted** and pane service running (`phase-5-gate-timed-run-fired.png`). A first, slower hand-driven run fired the pane, notification and chip (`phase-5-practice-fired.png`). The alarm was exact (`exactAllowReason=permission`) |
| Onboarding opens on fresh install; steps for Pixel (API 37) | uiautomator dump | Pass | "Step 1 of 6": Welcome, Notifications, Exact alarms, Overlay, Full screen, Try it. No battery step on a Google device (`phase-5-welcome.png`) |
| Notifications step: grant | In-app button, then system dialog "Allow" | Pass | Shows "✓ Allowed", button changes to Next (`phase-5-notifications-allowed.png`) |
| Exact alarms step: grant | Button opens "Alarms & reminders" for Stickler; toggle on; Back | Pass | Shows "✓ Allowed" on return |
| Overlay step: grant | Button opens the "Display over other apps" app list (platform behaviour); pick Stickler; toggle; Back ×2 | Pass | Shows "✓ Allowed"; the step text says to choose Stickler in the list (`phase-5-overlay-step.png`) |
| Full-screen step: grant (API 37) | FSI denied with `appops`, then "Turn on full-screen alerts" | Pass | Opens "Full-screen notifications" for Stickler (`phase-5-fullscreen-system-screen.png`); "✓ Allowed" after toggling |
| Every step skippable (`requireOverlayPermission = false`) | "Skip for now" on all four permission steps, then Try it | Pass | Reached Step 6 and Today |
| Overlay can't be skipped when `requireOverlayPermission = true` | Code review and unit test only (the flag is a compile-time constant) | Pass (unit test) | `OnboardingTest.overlayCantBeSkipped_whenRequired_untilGranted`; `canContinue` disables the button, `OnboardingScreen.kt:250` |
| Back | In-app Back on step 3, system Back on steps 2 and 1 | Pass | 3 → 2 → 1; system Back on step 1 leaves the app |
| Granted steps left out | Fresh install with `pm grant POST_NOTIFICATIONS` and `appops` exact alarm and overlay allowed before first launch | Pass | "Step 1 of 3": Welcome, Full screen, Try it (`phase-5-granted-steps-left-out.png`) |
| Onboarding doesn't come back | Relaunch; `am kill` (pid confirmed gone) then relaunch | Pass | Today shown both times; `shared_prefs/onboarding.xml` has `done=true` |
| Everything skipped: app still works | Skip all steps, deny the prompt, then grant only `POST_NOTIFICATIONS` (exact alarms and overlay still denied) | Pass | Today shows the exact-alarm and notification warning banners (`phase-5-skipped-all-banners.png`). The practice task fired on an inexact alarm (window 45 s) as a notification with Done, Missed and Snooze, and no pane (`phase-5-fallback-shade.png`) |
| API 31: onboarding steps | Fresh install on Pixel_6_Pro | Pass | "Step 1 of 4": Welcome, Overlay, Full screen, Try it. No notifications step (on by default), no exact-alarm step (granted pre-14) (`phase-5-api31-welcome.png`) |
| API 31: full screen granted at install | "Turn on full-screen alerts" | Pass | No system screen opened; "✓ Allowed" straight away |
| API 31: practice task fires, no crash | Try it, lock the phone, wait | Pass | Exact alarm 17:56:05; takeover over the lock screen (`phase-5-api31-takeover-lockscreen.png`); Done closed it and cleared the notification; `logcat -b crash` empty |
| API 31: notifications step when notifications are off | Not reproduced (no adb way to switch a pre-13 app's notifications off) | Manual needed | Covered by `OnboardingTest.android12_withNotificationsOn_skipsTheNotificationsStep` and the input mapping in `PermissionChecker.onboardingInput` |
| Takeover: setting on, FSI allowed, phone locked (API 37) | Swipe lock enabled (`locksettings set-disabled false`), 1-min debug task, power off | Pass (3 of 3) | Screen woke; `TakeoverActivity` resumed over the keyguard with Done, Missed, Snooze and "Open today's plan" (`phase-5-takeover-lockscreen.png`). Also launched on a re-alert |
| Takeover closes when resolved | Snooze, Missed and Done from the takeover | Pass | Each closed it; keyguard still showing; Missed left the "Marked missed / Undo" notification (`phase-5-takeover-missed-undo.png`) |
| Takeover: setting off | Switch off in Settings, locked fire | Pass | Screen stayed asleep, no activity launched, `fullscreenIntent=null`; normal lock-screen notification (`phase-5-lockscreen-setting-off.png`) |
| Takeover: setting on, permission denied | `appops set --uid … USE_FULL_SCREEN_INTENT deny`, locked fire | Pass | Screen stayed asleep, no takeover, notification posted. Settings shows the "permission needed / Open settings" row, which opens the right screen (`phase-5-settings-fullscreen-permission-needed.png`) |
| Quiet updates don't launch the takeover | Unit test; on device, killed the process (`run-as kill -9`) while locked with a task due, setting on and FSI allowed | Pass | Sticky service restarted (new pid), notification silently re-posted, screen stayed asleep, no takeover. The next re-alert (an alert) did launch it. Unit test: `fullScreen_whenEnabled_requestedOnFireAndRealert_butNotOnQuietUpdates` |
| Settings: defaults | Open Settings | Pass | 5 min, 3, 10 min, 2, full screen off (`phase-5-settings-screen.png`) |
| Settings: re-alert interval used by engine | Set to 1 min; fire | Pass | `dumpsys alarm`: REALERT at fire time + 60 s (17:33:16 → 17:34:16) |
| Settings: snooze length used by engine | Set to 5 min; Snooze from the takeover | Pass | TASK_DUE at snooze time + 5 min (17:33:37 → 17:38:37) |
| Settings: snoozes per task hides Snooze | Set to 1; after one snooze, snooze end | Pass | Notification `actions=2`; takeover shows only Done and Missed (`phase-5-takeover-no-snooze-at-limit.png`) |
| Settings: values persist | `am kill`, reopen Settings | Pass | 1 min, 5 min, 1 kept; the "−" button is disabled at the lowest choice |
| Settings: permission rows open the right screens | Full-screen row (API 37), battery row (API 31) | Pass | `Settings$HighPowerApplicationsActivity` (battery list); "Full-screen notifications" for Stickler. The notification, exact-alarm and overlay rows use the same helpers as the onboarding steps, which were verified |
| Debug screen absent from release | Code review and release APK | Pass (UI) | Button and route both gated on `BuildConfig.DEBUG` (`MainActivity.kt:80,97`). The classes still ship: 30 `com/isedalabs/stickler/debug/` references in the unminified release dex (Minor 8) |
| Battery step on Samsung or Xiaomi | Not possible on a Pixel emulator | Manual needed | Unit tests cover the maker list and the exempt case |

## 4. Findings

No Blockers. No Majors.

**Minor**

1. **The full-screen intent is dropped from the live notification once the pane service takes it over.** `AndroidReminderPane.kt:31` and `SticklerPaneService.kt:119,132` build the service's notification without `fullScreen`. So with the overlay allowed, the posted reminder ends up with `fullscreenIntent=null` milliseconds after the engine posted it with one. In all 4 locked trials (3 on API 37, 1 on API 31) the takeover still launched, because SystemUI acts on the engine's post. It's a race, though, and an OEM SystemUI might handle the update first. Spec: the takeover opens from the reminder's full-screen intent on alerts. Suggest passing the same flag through `build()` (only-alert-once updates don't re-launch it). Check on a real phone (manual test 4).
2. **The Today screen asks for notifications right after the user skipped that step.** `PermissionSection.kt:50-53` runs the system prompt on first composition whenever notifications are off. Onboarding then hands over to Today, and the dialog appears at once (`phase-5-skipped-all-today.png`). The Phase 5 decision says every step can be skipped. This also uses up the second of the two prompts Android allows.
3. **Onboarding progress is lost on process death.** `OnboardingViewModel.kt:56` keeps the index in a plain `MutableStateFlow`. After `am kill` on step 3 it restarted at "Step 1 of 6". Steps already granted drop out, so the impact is small. A `SavedStateHandle` would keep the step.
4. **"Turn on full-screen alerts" leaves the setting on if the user backs out of the system screen.** `OnboardingScreen.kt:121` writes `fullScreenEnabled = true` before the permission is granted. Back in onboarding, the step still offers "Skip for now", which suggests nothing changed. Settings does show "permission needed", so nothing breaks.
5. **Boot, app update and exact-alarm grant re-alert a due task, and now also launch the takeover.** In `ReminderEngine.kt:292-293`, `rescheduleAll()` calls `show(task)` non-silently, so with full screen on, an app update or granting exact alarms while a task is due wakes the screen with the takeover. The Phase 3 decision makes re-alerts restart after a reboot, so boot is defensible. An app update isn't an alert, though. Misi should decide.
6. **The battery row reads "Battery unrestricted: denied" on every Pixel.** `SettingsScreen.kt:117` shows the row on all makers, while onboarding leaves the step out on Pixels on purpose. The red-flag wording invites a change the spec only recommends for Samsung and Xiaomi. Consider showing it only when `Onboarding.needsBatteryStep` is true, or using softer wording.
7. **Stickler isn't in the battery list at first on AOSP and Pixel.** `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` opens filtered to "Not optimized" (`phase-5-api31-battery-list.png`), so the user has to switch to "All apps" first. The step text (`strings.xml:162`) doesn't say so. Samsung's and Xiaomi's screens differ, so check the text on them (manual test 2).
8. **Debug code ships in the release APK.** The UI is gated, but the release build has no R8, so the `debug` package classes are included and `DebugViewModel` is created and refreshed in `onResume` (`MainActivity.kt:49`, line ~116). Not reachable by users. Worth handling with minification in Phase 6.
9. **The takeover's in-app Undo bar never shows.** `TakeoverActivity.kt:43` finishes as soon as nothing is due, so the `MissedUndoHost` it hosts is gone before Undo can appear. The 10 s Undo is still offered on the lock-screen notification (verified), which meets the spec.

Checked and fine:
- `setFullScreenIntent` is used only when `canUseFullScreenIntent()` is true on 34+ (`AndroidReminderNotifier.kt:96`).
- The overlay is still checked with `Settings.canDrawOverlays()` before the pane.
- No `USE_EXACT_ALARM` and no `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; the battery step uses the list intent.
- The takeover opens only through the notification's full-screen `PendingIntent`. There's no `startActivity` from a receiver or alarm, and `openApp()` starts from a foreground activity.
- Settings choices sit inside the `sanitized()` ranges.
- Times stay UTC (`Instant`), and are converted only for display.
- The pane flags stay in `:core` (`PaneConfig`), and `canSkip` is tested for both values of `requireOverlayPermission`.
- The existing notification path and fallback behaved as before on both API levels.

## 5. Manual tests for Misi

Use the debug build. In Settings, set "Remind again every" to 1 minute so you don't wait long.

1. **Gate timing (real phone, real person).** Uninstall Stickler, install the debug build, start a stopwatch and open the app. Go through each step as a new user would: allow notifications, alarms and "Display over other apps", skip full screen, then tap "Remind me in 1 minute" and Finish. Go to the home screen.
   - Expected: the pane and notification "Practice task: tap Done" appear within 2 minutes of opening the app. Write down the time.
   - The practice task is due one minute after you tap the button, so you need to reach the last step within about 60 s. If you can't, the gate is at risk. Consider a shorter practice delay, or counting the gate from the tap.
2. **Battery step (Samsung or Xiaomi phone).** On a fresh install, expect a "Keep reminders running" step just before "Try it now". Tap "Open battery settings".
   - Expected: a battery-optimisation list opens, and you can find Stickler and set it to "Don't optimise" or "Unrestricted". Check whether the list's wording matches the step text.
   - Reinstall after exempting Stickler. Expected: the battery step no longer appears.
3. **Android 12 with notifications off (Android 12 phone or emulator).** Install, then turn Stickler's notifications off in system settings before opening it. Open Stickler.
   - Expected: the onboarding includes "Allow notifications", and its button opens Stickler's notification settings.
4. **Lock-screen takeover on a real phone (Android 14+).** Allow "Display over other apps". In Settings, turn on Full-screen alerts and allow "Full-screen notifications" when the system screen opens. Add a task 2 minutes ahead, lock the phone (with a PIN) and wait.
   - Expected: the screen turns on and the takeover shows the task with Done, Missed and Snooze over the lock screen. Repeat 5 times, because Minor 1 is a race.
   - Tap Snooze. Expected: it closes and the phone stays locked. At the next alert it appears again.
   - Tap Done. Expected: it closes and the notification clears.
5. **Takeover while the phone is in use.** With full screen on, have a task fire while you're using another app.
   - Expected: a heads-up notification and the pane, not a full-screen takeover.
6. **Takeover off.** Turn Full-screen alerts off and repeat step 4.
   - Expected: no takeover, only the normal lock-screen notification with sound.
7. **Settings in real use.** Set snooze length to 15 minutes and snoozes per task to 0. Let a task fire.
   - Expected: no Snooze button on the notification, pane or takeover.
   - Set snoozes per task back to 2. On the next task, Snooze should push it by 15 minutes (check the notification time).
8. **Release build.** Install a release build (Phase 6).
   - Expected: the Today screen has Review and Settings but no Debug button.

## 6. Notes

- The emulator granted `USE_FULL_SCREEN_INTENT` by default to the sideloaded API 37 build. On a Play install it's normally denied for non-alarm apps, so on real phones expect the step to open the system screen.
- uiautomator matching by text hits "Practice task: tap Done" before the Done button. Two of my taps landed on the title, and I repeated them on the button. Those stray taps don't show any app bug.
- Emulator state: the lock screen is disabled again on both, and both were shut down. The API 37 emulator has the app installed with onboarding done, settings at their defaults (fresh install from the scripted run) and the scripted run's practice task still Due (unresolved). Clear app data before manual testing there. The API 31 emulator has the app installed and onboarded.
- `docs/release/` was already untracked in the working tree before this run. I didn't touch it.
- `phase-5-after-done-now.png` is an incidental capture of the debug screen and isn't evidence for any item.
