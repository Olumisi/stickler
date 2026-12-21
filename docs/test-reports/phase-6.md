# Phase 6 (Stage E, release prep) test report

Tested 2026-12-21 at commit `922e919` against `phase-5`. Tester: independent QA agent. No keystore, `keystore.properties`, account or upload was created.

## 1. Verdict

**Pass with issues.** `bundleRelease` produces two unsigned bundles, the R8 builds run without crashes on API 37, API 31 and Wear OS, and all six release docs are present and match the code. Remaining issues are Minor fixes to the docs before anything is published.

## 2. Automated checks

| Command | Result |
|---|---|
| `./gradlew assembleDebug test lint bundleRelease` (one invocation) | BUILD SUCCESSFUL, exit 0 |
| `test` | 173 tests, 0 failures, 0 skipped: `:core` 153, `:app` 16, `:wear` 4 (debug unit tests) |
| `lint` | 0 errors. `:app` 29 warnings, `:wear` 2, `:core` 0. All are version-bump, unused-resource or style warnings, none about release or security |
| `bundleRelease` | `app/build/outputs/bundle/release/app-release.aab` (4,074,506 B), `wear/build/outputs/bundle/release/wear-release.aab` (3,269,348 B) |
| Unsigned check | `jarsigner -verify` on both: "jar is unsigned". `jar tf` shows no `META-INF/*.SF/*.RSA/*.EC` |
| R8 mapping | `BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map` is in the app bundle, so Play gets deobfuscation automatically |
| `:app:assembleRelease :wear:assembleRelease -PsignReleaseWithDebugKey` | Success. `apksigner` shows both APKs signed with the same `CN=Android Debug` cert (SHA-256 `d3407b17…03cc`) |
| `connectedAndroidTest` | Not run. No emulator was up at the start, and this phase changes no code |

## 3. Gate checklist

| Gate item | How tested | Result | Evidence |
|---|---|---|---|
| Release build type with R8 | Build diff; `mapping.txt` shows renamed classes; APK `pkgFlags` has no DEBUGGABLE | Pass | `app/build/outputs/mapping/release/mapping.txt`; `dumpsys package` |
| Version code/name | `aapt2 dump badging` and merged manifests | Pass | phone `versionCode=1`, watch `2`, both `1.0.0`, same `com.isedalabs.stickler` |
| Signing reads git-ignored `keystore.properties`, none created | Code review; `git check-ignore -v` | Pass | `.gitignore:30-32` match `keystore.properties`, `*.jks`, `*.keystore`. No such files on disk or tracked |
| Nothing secret tracked | `git ls-files` and `git grep` for passwords and emails | Pass | Only placeholders `storePassword=...` in the checklist |
| `bundleRelease` succeeds, unsigned | See section 2 | Pass | jarsigner output |
| Merged release manifests: no INTERNET / USE_EXACT_ALARM / REQUEST_IGNORE_BATTERY_OPTIMIZATIONS | grep `merged_manifest/release` for both apps | Pass | Phone: POST_NOTIFICATIONS, SCHEDULE_EXACT_ALARM, RECEIVE_BOOT_COMPLETED, POST_PROMOTED_NOTIFICATIONS, USE_FULL_SCREEN_INTENT, SYSTEM_ALERT_WINDOW, FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE, DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION. Watch: POST_NOTIFICATIONS, RECEIVE_BOOT_COMPLETED, DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION |
| R8 build: onboarding (API 37) | Clean install of the release build, then all 6 steps (notifications dialog, exact-alarm and overlay settings screens, full screen, practice task). Battery step correctly absent on a Pixel | Pass | `phase-6-release-today.png`, `phase-6-release-home.png` |
| R8: reminder fires with pane and notification after `am kill` | Exact alarm (`exactAllowReason=permission`); after it fired: notification with Done/Missed/Snooze, `SticklerPaneService` foreground `specialUse`, overlay window, Live Update chip | Pass | `phase-6-release-fired.png`; dumpsys notification/services |
| R8: Snooze from notification | Tapped Snooze. Notification and service cleared; TASK_DUE re-armed +10 min; row shows "Snoozed" | Pass | `phase-6-release-snoozed.png`; dumpsys alarm |
| R8: Settings, re-alert 1 min | Settings → "Remind again every" set to 1 minute. REALERT alarms then fired at 18:32 and re-armed for 18:33 | Pass | `phase-6-release-settings.png`; dumpsys alarm |
| R8: full-screen takeover | Screen locked before the 18:30 task. On fire, the screen woke and `TakeoverActivity` was top-resumed with Done/Missed/Snooze | Pass | `phase-6-release-takeover.png` |
| R8: Missed from notification and handover | Missed from the shade. Notification and pane cleared. The earlier snoozed task shows "Missed: next task came due" | Pass | `phase-6-release-after-missed.png` |
| R8: Done from notification | Done from the shade. 0 notifications, 0 services, row shows "Done" | Pass | dumpsys |
| R8: Review screen | "Done 0 · Done late 0 · Missed 2 · Snoozes 1", plus the roll-to-tomorrow button | Pass | `phase-6-release-review.png` |
| R8: boot receiver | `adb reboot`. `SystemEventsReceiver` started the process and TASK_DUE was re-registered for 18:45 | Pass | logcat "Start proc … for broadcast SystemEventsReceiver"; dumpsys alarm |
| Debug button absent | UI dump of the home screen on API 37 and API 31: only Review and Settings | Pass | `phase-6-release-home.png` |
| No R8 crashes (phone) | `logcat` grep for FATAL EXCEPTION, ClassNotFound, NoClassDefFound, NoSuchMethod across the whole session | Pass | None from the app. Only the expected `WatchSync` "Wearable.API is not available" warning |
| R8 on API 31 (Pixel_6_Pro) | Clean install. 4-step onboarding (no notification or exact-alarm steps, which is right for API 31). Practice task fired with pane, notification and foreground service. Done on the pane cleared everything | Pass | `phase-6-release-api31-fired.png` |
| Watch R8 build launches | `:wear:installRelease -PsignReleaseWithDebugKey` on Wear_OS_Small_Round (API 37), versionCode 2. App shows "Stickler / Nothing due" | Pass | `phase-6-wear-release-app.png` |
| Watch tile service | Added through `DEBUG_SURFACE add-tile`, swiped to it: renders "Nothing due". One sysui "Failure binding … Timed out" on the first cold bind; it rendered again on revisit with no new error | Pass | `phase-6-wear-release-tile-qa.png`, `phase-6-wear-release-tile-qa2.png` |
| Watch complication service | `set-complication` failed: the emulator's default face is a Watch Face Format face, and the debug command needs a different package. R8 kept the class name (mapping) | Manual needed | `mapping.txt`: `CurrentTaskComplicationService -> CurrentTaskComplicationService` |
| Phone ↔ watch Data Layer with both R8 builds | Needs pairing | Manual needed | Same signing cert and applicationId confirmed by `apksigner` |
| Release docs complete | All 6 files present, each reviewed against the brief (section 4) | Pass with issues | `docs/release/*.md` |
| Checklist keystore steps work with the build files | Code review: `rootProject.file(storeFile)` accepts an absolute path like `C:/path/...` or a path relative to the root; the property names match the template | Pass (by review) | `app/build.gradle.kts:14-16, 35-44`. Not run, because no keystore was allowed |

## 4. Findings

No Blockers. No Majors.

**Minor**

1. `docs/release/privacy-policy.md:3` and `:52`: internal notes ("Draft for Misi's review; publish it at … GitHub Pages page of this file", "Misi to fill in") sit inside the text meant to be published as-is. Publishing the file unchanged would put the owner's name and draft notes on the public policy. Move these notes into a separate comment block or the checklist, leaving only `[placeholders]`.
2. `docs/release/privacy-policy.md`: the policy doesn't name the developer or app entity. Play's User Data policy expects the policy to identify the developer as listed on Play, plus a privacy contact. Add a `[Developer name as shown on Google Play]` placeholder next to the contact email.
3. `docs/release/play-console-checklist.md:47` (step 16): it says to upload `wear-release.aab` "to the same release so the Wear OS form factor gets it". Play now uses dedicated Wear OS form-factor tracks (the Wear OS bundle goes to the Wear OS closed-testing or production track and is reviewed separately), which step 14 half-acknowledges. Misi should check Play's current "Form factors → Wear OS" track guidance before uploading; the step should say which track.
4. `docs/release/data-safety.md:26` / `app/src/main/AndroidManifest.xml:21-23`: `allowBackup="true"` and `data_extraction_rules.xml`/`backup_rules.xml` are still the unedited template files (TODO comments, no includes or excludes). This is already flagged "Misi to confirm", but the decision should also cover restore: a restored database arrives with no alarms scheduled until a boot or app launch. Either set an explicit policy or keep backup off for v1.
5. `docs/release/*.md` refer to the tag `phase-6-prep`, which doesn't exist yet (`git tag` ends at `phase-5`). Create the tag as the brief requires, or the references point nowhere.
6. Wear emulator (observation, not reproducible): the first cold bind of `CurrentTaskTileService` timed out once in sysui (`ConnectionBinder: Failure binding … Timed out`). It worked on the next visit. Probably emulator load; watch for it in the pre-launch report.

**Notes on things checked and found correct**
- No `USE_EXACT_ALARM`, no `INTERNET`, no `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` in either merged release manifest.
- `-PsignReleaseWithDebugKey` is opt-in and global (`-P` applies to both modules), so both test APKs share one key. Without the flag and without `keystore.properties`, release is unsigned and can't be uploaded by accident. Debug builds are unchanged and `assembleDebug` passes.
- Both modules read the same root `keystore.properties`, so the real release will share one upload key, and with Play App Signing one app-signing key for the shared applicationId. That is what the Data Layer needs.
- Docs match the code:
  - The FGS subtype text matches the manifest and spec decision 2026-10-16/17 word for word.
  - The permission lists in `privacy-policy.md` and `play-declarations.md` match the merged manifests.
  - `requireOverlayPermission = false` (`PaneConfig.kt:14`) supports "optional".
  - The store-listing claims check out against the code: Undo, handover, the tile Done button, watch vibration, escalate-after default of 3, and snoozes default 2.
  - The app name is 30 characters and the short description 73. The full description is about 1.7k characters, under the 4,000 limit.
- Personal data: no emails and no real names other than the owner's project nickname, which also appears in internal headings. Finding 1 covers the one doc that gets published.

## 5. Manual tests for Misi

1. **Signed release on a real phone (after creating the keystore per checklist A5–A6).**
   1. Run `./gradlew bundleRelease`, then `jarsigner -verify -verbose app/build/outputs/bundle/release/app-release.aab`. Expected: "jar verified", signer is your upload key, not "Android Debug".
   2. Do the same for `wear-release.aab`. Expected: the same certificate as the phone bundle.
   3. Run `./gradlew :app:installRelease` on a real Android 14+ phone after uninstalling any debug build (the signatures differ, so the install fails otherwise).
   4. Go through onboarding, add a task 2 minutes ahead, and lock the phone. Expected: notification sound and vibration, the takeover if you turned it on, and the pane after unlocking. No crash.
   5. Restart the phone with a task planned later today. Expected: it still fires.
2. **Pairing with release builds.** Install the release phone app and `./gradlew :wear:installRelease` on a paired watch (or paired emulators). Add a task 1 minute ahead. Expected: the watch vibrates and shows the card. Tap Done on the watch; the phone notification and pane clear. Repeat with the tile's Done.
3. **Complication.** On the watch, long-press the face → Edit → Complications → pick Stickler. Expected: it shows the due task or nothing, and doesn't crash.
4. **Full-screen permission as Play installs it.** After installing from the closed track on Android 14+, check that Settings → Full-screen alerts sends you to the system screen. A Play install doesn't get `USE_FULL_SCREEN_INTENT` by default the way the sideloaded emulator build did. Expected: without the grant, the reminder is a normal notification.
5. **Play pre-launch report** (after the first closed-track upload):
   1. Open Release → Testing → Pre-launch report.
   2. Expected: 0 crashes and 0 ANRs, and no "policy" warnings for SYSTEM_ALERT_WINDOW or the FGS type.
   3. Check the R8 stack traces are deobfuscated (the mapping file is in the bundle).
6. **Policy status page:** after upload, confirm the Foreground service (specialUse) and Full-screen intent declarations show as accepted. Confirm the video link plays.
7. **Data safety:** decide the two "Misi to confirm" points before submitting. Re-check that the merged manifests have no INTERNET if any dependency changes.

## 6. Notes

- This phase's gate as written in the spec (12+ testers for 14 days, production access) is outside the repo and can't be tested. Only the BUILD-RUN Stage E gate (bundle plus docs) was in scope.
- Emulator runs: the earlier debug install was uninstalled on Pixel_10a, Pixel_6_Pro and the Wear AVD before installing the release builds, so emulator app data from earlier phases is gone. All three emulators were shut down.
- Screenshots added in this run are in `docs/test-reports/screens/phase-6-*`: `release-today`, `release-home`, `release-fired`, `release-snoozed`, `release-settings`, `release-takeover`, `release-unlocked`, `release-after-missed`, `release-review`, `release-api31-fired`, `wear-release-app`, `wear-release-tile-qa`, `wear-release-tile-qa2`, `wear-release-face`. The builder's `phase-6-release-minified-fired.png` and `phase-6-wear-release-tile.png` were not used as evidence.
- `test` ran debug unit tests only (`testDebugUnitTest`); no release unit-test variant ran. That's fine for this phase.
