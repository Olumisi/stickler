# Stickler manual test plan

One round of hands-on testing for Misi, built from the "Manual tests" sections of every phase report (`phase-2b.md` to `phase-6.md`) at tag `phase-6-prep`. Items the tester could already confirm on an emulator aren't repeated. Expected results describe the behaviour after this run's fixes, so a few items expect something different from what the original report observed.

Each item names its source report (for example *[P4 §5.1]*). Mark each item Pass or Fail and add a note if it fails. The pending decisions and known issues are at the end.

## Before you start

- **Build:** the debug build unless an item says otherwise: `./gradlew :app:installDebug`. The watch needs `./gradlew :wear:installDebug` on the watch, with the same build type on both so the signing keys match.
- **Fresh state:** emulators from this run have leftover data. Clear it first: `adb shell pm clear com.isedalabs.stickler`, or uninstall.
- **Quicker re-alerts:** Settings → "Remind again every" → 1 minute, or the Debug screen → "Re-alert 1 min". Set it back to 5 afterwards.
- **Test tasks:** Debug → "Schedule test task in: 1 min" (debug builds only). Quick add on Today works on any build.
- **Overlays:** Android hides overlays over system Settings. Test the pane over another app, such as Clock or Chrome.

---

## A. Android 17 emulator (Pixel_10a, API 37)

### A1. Plan end at midnight *[P3 §5.2]*
1. Set the emulator clock to 23:50 (Settings → System → Date & time, turn off automatic time).
2. Quick-add a task for 23:55 and let it fire. Don't answer it.
3. Wait until after 00:00.

**Expected:** at 00:00 the task becomes "Missed: day ended" and its notification and pane go away. Review for that day lists it under "at day end".

☐ Pass ☐ Fail. Notes:

### A2. Done-late deadline *[P3 §5.3]*
1. After A1, open Today and step the date back to the previous day.

**Expected:** the task missed at day end offers no "Mark done" button.

☐ Pass ☐ Fail. Notes:

### A3. Two Missed in a row, Undo window *[P3 §5.5]*
1. Quick-add two tasks for the same minute.
2. When they are due, tap Missed on the Now screen for the first task, then for the second.
3. Watch the Undo bar.

**Expected:** each Missed replaces the bar right away (fixed after Phase 3). The second bar disappears 10 s after the second tap, and Undo works within those 10 s.

☐ Pass ☐ Fail. Notes:

### A4. Revoke "Display over other apps" in system Settings *[P2b §5.3]*
1. Let a task fire so the pane is up.
2. Open Settings → Apps → Stickler → Display over other apps and turn it off. Go back to another app.

**Expected:** the card goes away (or is gone the next time it would be shown), the notification stays, and Stickler doesn't crash. If the card stays until the next re-alert, note it: that's known Minor P2b-3.

☐ Pass ☐ Fail. Notes:

### A5. One sound per alert *[P2b §5.5]*
1. Let a task fire; listen.
2. Open the Stickler app while the task is due.
3. Run `adb shell am crash com.isedalabs.stickler` and wait for the service to restart.

**Expected:** one sound and vibration at the fire. Opening the app, and the restart, re-post silently with no second sound.

☐ Pass ☐ Fail. Notes:

### A6. Live Update chip *[P3 §5.7]*
1. Let a task fire.

**Expected:** a status-bar chip shows the start of the task title while it's due, and disappears after Done. If the system declines the chip, nothing else is affected.

☐ Pass ☐ Fail. Notes:

### A7. Full-screen takeover while the phone is in use *[P5 §5.5]*
1. In Settings, turn on Full-screen alerts and allow "Full-screen notifications" if the system screen opens.
2. Use another app (unlocked) and let a task fire.

**Expected:** a heads-up notification and the pane, not a full-screen takeover.

☐ Pass ☐ Fail. Notes:

### A8. Full-screen alerts off *[P5 §5.6]*
1. Turn Full-screen alerts off in Settings.
2. Lock the screen and let a task fire.

**Expected:** no takeover, only the normal lock-screen notification with sound.

☐ Pass ☐ Fail. Notes:

### A9. Snooze settings in real use *[P5 §5.7]*
1. In Settings, set Snooze length to 15 minutes and Snoozes per task to None. Let a task fire.
2. Check the notification, pane and Now screen.
3. Set Snoozes per task back to 2. On the next task tap Snooze.

**Expected:** step 2 shows no Snooze anywhere. After step 3 the reminder comes back 15 minutes later.

☐ Pass ☐ Fail. Notes:

### A10. Release build has no debug screen *[P5 §5.8]*
1. Uninstall the debug build, then run `./gradlew :app:installRelease -PsignReleaseWithDebugKey`. That signs a local test build with the debug key.
2. Finish onboarding and open Today.

**Expected:** Review and Settings are in the top bar, with no Debug. A reminder still fires.

☐ Pass ☐ Fail. Notes:

---

## B. Android 12 emulator (Pixel_6_Pro, API 31)

### B1. Onboarding with notifications off *[P5 §5.3]*
1. Install Stickler and, before opening it, turn its notifications off in system settings.
2. Open Stickler.

**Expected:** onboarding includes "Allow notifications", and its button opens Stickler's notification settings. With notifications on from the start, that step isn't shown at all.

☐ Pass ☐ Fail. Notes:

### B2. Lock-screen notification and pane after unlock *[P2b §5.2, P3 §5.4]*
1. Set a PIN. Let a task fire with the pane up, then lock the phone.
2. Check the lock screen, then tap Missed there.
3. Unlock.

**Expected:** the lock screen shows the Stickler reminder at the top, with no card, and Done/Missed work from it. Missed shows the "Marked missed · Undo" notification. Before step 2, unlocking brings the card back.

☐ Pass ☐ Fail. Notes:

---

## C. Wear OS emulator paired with a phone emulator

**Setup (needs a Google account, Misi only):**
1. Android Studio Device Manager → Pair Wearable. This needs the Wear OS app and a Google account on the phone emulator.
2. Install the debug builds on both. On the phone, grant notifications, exact alarms and "Display over other apps".
3. On the watch, open Stickler once and tap Allow.
4. On the phone, set Debug → "Re-alert 1 min".

### C1. Gate: Done on the watch clears the phone *[P4 §5.1]*
1. On the phone, Debug → "1 min", then go Home.

**Expected on the watch within about 2 s:**
- one short vibration;
- an ongoing notification "Test task / Due now" with Done and Missed;
- the ongoing-activity icon on the watch face.

2. Tap Done on the watch notification.

**Expected within about 5 s:**
- the phone's notification and pane are gone, and Today shows Done;
- the watch notification is gone, and the card and tile show "Nothing due".

☐ Pass ☐ Fail. Notes:

### C2. Done from the watch card and the tile *[P4 §5.2]*
1. Repeat C1, tapping Done in the watch app.
2. Repeat C1 with a new task, tapping Done on the tile.

**Expected:** same as C1 each time.

☐ Pass ☐ Fail. Notes:

### C3. Missed on the watch, Undo on the phone *[P4 §5.3, §5.7]*
1. Repeat C1 and tap Missed on the watch.
2. Tap Undo on the phone within 10 s.

**Expected:** the phone clears and shows "Marked missed · Undo". The watch shows no copy of that Undo notification. After Undo the task is back on both, and the watch doesn't vibrate for it.

☐ Pass ☐ Fail. Notes:

### C4. Re-alerts and escalation on the watch *[P4 §5.4]*
1. Leave a task due for 5 minutes.

**Expected:** the watch vibrates once a minute. From the 4th re-alert the vibration is a long triple pulse. There's never any sound from the watch.

☐ Pass ☐ Fail. Notes:

### C5. No double vibration after the phone app is killed (M1 fix) *[P4 §5.5, round 1 §1]*
1. With a task due, run `adb shell am kill com.isedalabs.stickler` on the phone (app in the background). If the process survives, use `adb shell am crash com.isedalabs.stickler`.
2. Open Stickler on the phone, rename the task, and swipe the notification if there's no pane.

**Expected:** no watch vibration at any point. The next re-alert vibrates once.

☐ Pass ☐ Fail. Notes:

### C6. Phone unreachable *[P4 §5.6]*
1. With a task due, disconnect the watch from the phone (airplane mode on the watch, or disconnect the pairing).
2. Tap Done on the watch.
3. Reconnect and tap Done again.

**Expected:** step 2 shows "Couldn't reach your phone…" and the reminder stays. After step 3 it clears on both.

☐ Pass ☐ Fail. Notes:

### C7. "+N more due" and same-time handover *[P4 §5.8, round 1 §3]*
1. On the phone, quick-add two tasks for the same minute.
2. When they fire, check the watch, then tap Done on the watch.

**Expected:** the watch shows the later task with "+1 more due". After Done it shows the other task.

Note for decision R1 below: does the watch vibrate when the second task appears?

☐ Pass ☐ Fail. Vibrated? ☐ Yes ☐ No. Notes:

### C8. Watch reboot *[P4 §5.9, round 1 §2]*
1. With a task due, reboot the watch.

**Expected:** within about 10 s of boot the ongoing reminder and ongoing activity are back, with no vibration (fixed after Phase 4).

☐ Pass ☐ Fail. Notes:

### C9. Complication *[P4 §5.10, P6 §5.3]*
1. Long-press the watch face → Edit → Complications → choose "Stickler task".
2. Fire a task, then resolve it.

**Expected:** "Clear" when nothing is due, the task title when one is due. It updates within seconds, and tapping it opens the app.

☐ Pass ☐ Fail. Notes:

### C10. Watch notifications denied *[P4 §5.11]*
1. Clear the watch app's data, open it and tap "Don't allow".
2. Fire a task on the phone.

**Expected:** no watch notification, but the card and tile show the task, and the phone works normally.

☐ Pass ☐ Fail. Notes:

### C11. Release builds paired *[P6 §5.2]*
1. On both devices, install release builds with the same key: `:app:installRelease` and `:wear:installRelease`, each with `-PsignReleaseWithDebugKey`, or with the real upload key once it exists.
2. Repeat C1, and C2's tile step.

**Expected:** same as C1 and C2. Different signing keys would break sync, so both must use the same key.

☐ Pass ☐ Fail. Notes:

---

## D. Real phone (and real watch)

### D1. Done from both surfaces, 10 times *[P2b §5.1]*
1. Ten times: Debug → "1 min", go Home, open another app, wait for the pane.
2. Tap Done: 5 times on the pane, 5 times on the notification.

**Expected:** every time, the card and the notification disappear together, and the shade shows no Stickler notification.

☐ Pass ☐ Fail. Notes:

### D2. Pane over apps, boot and battery managers *[P2b §5.4, §6]*
1. Let a task fire over another app.
2. Shrink the card to a bubble. Wait for a re-alert.
3. Plan a task for later today and restart the phone.

**Expected:** the card appears over the app, and the bubble expands on the re-alert. After the restart, the reminder still fires on time (on Samsung/Xiaomi, check after the battery step in D5). Note how long after unlock a due reminder comes back (about 25 s on emulators).

☐ Pass ☐ Fail. Notes:

### D3. Escalation sound *[P3 §5.1]*
1. Debug → "Re-alert 1 min" → "1 min". Lock the phone and leave it. Try once in silent/vibrate mode.

**Expected:** the normal notification sound at the task time and for the next 3 minutes. From the 4th minute, the alarm sound with three long vibrations, also in silent/vibrate mode. The sound isn't cut short when the pane appears.

☐ Pass ☐ Fail. Notes:

### D4. Gate: new install to a working reminder in under 2 minutes *[P5 §5.1]*
1. Uninstall Stickler and install the debug build. Start a stopwatch and open the app.
2. Go through onboarding as a new user would: allow notifications, alarms and "Display over other apps" (pick Stickler in the list); skip full screen.
3. Tap "Remind me in 1 minute", tap Finish, and go Home.

**Expected:** the pane and notification "Practice task: tap Done" appear within 2 minutes of opening the app. You need to reach the last step within about 60 s. Write down the time:

☐ Pass ☐ Fail. Time: ____. Notes:

### D5. Battery step on Samsung or Xiaomi *[P5 §5.2]*
1. On a fresh install, go through onboarding.
2. At "Keep reminders running", tap "Open battery settings", then find Stickler and set it to "Don't optimise"/"Unrestricted".
3. Uninstall, reinstall and start onboarding again.

**Expected:** the step appears just before "Try it now". The list opens, Stickler can be found (switch to all apps if needed), and the wording matches. After step 3 the step no longer appears.

☐ Pass ☐ Fail. Phone model: ____. Notes:

### D6. Lock-screen takeover (Android 14+) *[P5 §5.4]*
1. Allow "Display over other apps". In Settings, turn on Full-screen alerts and allow "Full-screen notifications" on the system screen.
2. Add a task 2 minutes ahead, lock the phone with a PIN and wait. Repeat 5 times.
3. On one run tap Snooze; on another tap Done.

**Expected:** the screen turns on and the takeover shows the task with Done, Missed and Snooze over the lock screen, 5 out of 5 times. Snooze closes it with the phone still locked, and it appears again at the next alert. Done closes it and clears the notification.

☐ Pass ☐ Fail. Notes:

### D7. Stray Done on Android 12 *[P3 §5.6]*
1. During normal use on an Android 12 phone, if you have one, watch for a task becoming Done without a tap.

**Expected:** never happens. If it does, note the time and what was on screen.

☐ Pass ☐ Fail ☐ N/A. Notes:

### D8. Real watch *[P4 §5.12]*
1. Repeat C1 on a real watch.

**Expected:** the vibration is clearly felt. The ongoing activity shows on the face and in recents (Samsung One UI Watch may differ).

☐ Pass ☐ Fail. Watch model: ____. Notes:

### D9. Signed release on a real phone *[P6 §5.1]*
After creating the keystore (`docs/release/play-console-checklist.md` A5–A6):
1. Run `./gradlew bundleRelease`, then `jarsigner -verify -verbose` on both `.aab` files.
2. Uninstall the debug build, then run `./gradlew :app:installRelease`.
3. Onboard, add a task 2 minutes ahead and lock the phone.
4. Restart the phone with a task planned later today.

**Expected:**
- Both bundles show "jar verified" with your upload key (not "Android Debug"), and the same certificate on both.
- Sound and vibration, the takeover if it's on, and the pane after unlocking. No crash.
- The restarted phone still fires the later task.

☐ Pass ☐ Fail. Notes:

### D10. After the first Play upload *[P6 §5.4–5.7]*
1. Install from the closed track on Android 14+. Settings → Full-screen alerts.
2. Open Release → Testing → Pre-launch report.
3. Open Policy status.

**Expected:**
- Full-screen alerts sends you to the system screen (Play installs don't get the permission by default). Without the grant, reminders are normal notifications.
- The pre-launch report shows 0 crashes and 0 ANRs, has no policy warnings for `SYSTEM_ALERT_WINDOW` or the foreground-service type, and shows deobfuscated stack traces.
- The special-use foreground service and full-screen intent declarations are accepted, and the video link plays.

☐ Pass ☐ Fail. Notes:

---

## Pending decisions for Misi

Spec decisions-log entries marked "(Claude, pending Misi's review)", all dated 2026-12-21, in `docs/SPEC.md`:
1. **Phase 2b test fixes:** one shared notification id for the pane and task; silent re-post on service restart and app open.
2. **Phase 3 escalation:** re-alerts are counted since the last fire, so a snooze restarts the ladder. Escalated alerts use the alarm sound on the alarm stream. The Snooze button no longer says "10 min".
3. **Phase 3 Missed rules:** the handover covers late Scheduled tasks; plan end is an alarm; Undo is a 10 s quiet notification, refused once a later task is due; done late keeps the missed reason.
4. **Phase 4 watch:** only the current task is synced; the watch posts its own notification; Snooze is phone-only; watch actions log device = Watch; Undo is on the phone.
5. **Phase 5 onboarding:** the step list and rules, battery via the system list, run-once onboarding (existing installs see it once), takeover rules, and the settings' fixed choices.

Open questions raised by the tests:

6. **The pane covers Stickler's own screens** (Phase 2b and 3). Should the card hide, or start as the bubble, while Stickler is in the foreground? It currently sits over the Now screen and Debug buttons.
7. **Same-time tasks on the watch:**
   - R1: should resolving one task vibrate the watch for the other?
   - Phase 4 Minor 4: re-alerts of the task not shown don't vibrate the watch.
   - Phase 3 Minor 7: every same-time task re-alerts on the phone each interval.

   Decide these together.
8. **Takeover after boot or app update** (Phase 5 Minor 5). A task still due when the phone restarts, the app updates or exact alarms are granted alerts again, and that launches the takeover. Should an app update do that?
9. **Practice-task delay vs the 2-minute gate** (Phase 5). Today it's 1 minute after the tap. Shorten it, or count the gate from the tap?
10. **Data safety:**
    - Does Wear OS Data Layer sync count as "collection"?
    - Keep `allowBackup="true"` (and write real backup rules), or turn backup off? See `docs/release/data-safety.md`.
11. **Release details:**
    - The support email and developer name for the privacy policy and listing.
    - A final app icon.
    - The app name "Stickler: reminders that stick".
    - Which watch to test on (spec open question).

## Known issues (left open, all Minor)

| Phase | Issue |
|---|---|
| 2b | The pane service's stop/restart/hand-over paths have no instrumented test (covered by device trials). |
| 2b | Revoking the overlay while the pane is up isn't noticed until the next database change. The notification stays, so the fallback holds. |
| 2b | The pane flags `allowShrinkToBubble=false` and `requireOverlayPermission=true` are tested at policy level only, not in the UI. |
| 2b/3 | The pane covers Stickler's own screens (decision 6). |
| 3 | Every same-time due task re-alerts each interval (decision 7). |
| 3 | One unexplained Done on the API 31 emulator, not reproduced; likely a scripted tap (D7). |
| 4 | Same-time tasks: re-alerts of the task not shown don't vibrate the watch; resolving the shown one vibrates for the other (R1; decision 7). |
| 4 | Tile Done can wait up to 20 s when the phone is unreachable. |
| 4 | The watch's duplicate-vibration check (`isNewAlert`) has no unit test. |
| 4 | After a phone reboot, a still-due task re-alerts on the phone, but the watch stays quiet until the next re-alert. |
| 4 | Not tested on the minimum Wear OS 4 (API 33); the emulator image is API 37. |
| 4/6 | Lint warnings: newer versions of the watch libraries; WearRecents. |
| 5 | Onboarding restarts at step 1 if the process dies mid-flow. |
| 5 | Takeover on boot or app update re-alerts (decision 8). |
| 5 | The takeover closes before its in-app Undo bar shows; Undo stays on the lock-screen notification. |
| 6 | One tile load timed out once on the emulator and worked on the next visit. |
| 6 | Restored backups have no alarms until a reboot or app open (decision 10). |
