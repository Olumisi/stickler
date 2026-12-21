# Play Console checklist

Everything Misi needs to do, in order. The repo side (release build, docs) is done at tag `phase-6-prep`. Nothing has been uploaded and no account has been created.

## A. Before the Console

1. **Choose the support email** for the listing and the privacy policy. Use a dedicated address, not a personal inbox.
2. **Publish the privacy policy.**
   1. Fill in the contact and effective date in `docs/release/privacy-policy.md`.
   2. Publish it at a public URL, for example GitHub Pages from this repo, or any static page.
3. **Decide the two Data safety points** marked "Misi to confirm" in `docs/release/data-safety.md`: watch sync, and Android backup with `allowBackup`.
4. **Review the pending spec decisions** in `docs/SPEC.md` (decisions log entries marked "pending Misi's review").
5. **Create the upload keystore.** It's created once, kept safe, and never committed.
   1. In a terminal, outside the repo or in a folder that's git-ignored, run:
      ```
      keytool -genkeypair -v -keystore stickler-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
      ```
      `keytool` is in Android Studio's JBR: `"/c/Program Files/Android/Android Studio/jbr/bin/keytool"`.
   2. Pick a strong password and store it in a password manager. Back up the `.jks` file somewhere other than this computer.
6. **Create `keystore.properties`** in the project root. `.gitignore` already excludes it, so it is never committed:
   ```
   storeFile=C:/path/to/stickler-upload.jks
   storePassword=...
   keyAlias=upload
   keyPassword=...
   ```
7. **Build the signed bundle:**
   1. Run `./gradlew bundleRelease`.
   2. The output is `app/build/outputs/bundle/release/app-release.aab` and `wear/build/outputs/bundle/release/wear-release.aab`.
   3. Without `keystore.properties` the bundles are built **unsigned** and Play won't accept them.
8. **Smoke-test the release build** on a phone: `./gradlew :app:installRelease`, which is signed with your upload key once `keystore.properties` exists.
   - Without the keystore, `./gradlew :app:installRelease -PsignReleaseWithDebugKey` installs the same minified build signed with the debug key. That is for local testing only; Play rejects it.
   - Check that the Debug button is absent, onboarding works and a reminder fires.
   - Already done on the API 37 emulator at `phase-6-prep`: the R8 build fired a reminder with the pane, and the watch app launched.

## B. Developer account

9. Create a Google Play developer account (personal), pay the one-time fee and complete identity verification. This can take days, so start early.
10. As a new personal account, you must run a closed test with 12+ testers for 14 days before production. See `closed-testing-plan.md`; start recruiting now.

## C. Create the app

11. Go to All apps → Create app. Name "Stickler: reminders that stick" (see `store-listing.md`); App; Free. Accept the declarations.
12. **Play App Signing:** accept Google-managed app signing. Your keystore becomes the *upload* key.
13. **App content:** fill in every section.
    - **Privacy policy:** the URL from step 2.
    - **App access:** "All functionality available without special access" (`play-declarations.md` → Review notes).
    - **Ads:** No ads.
    - **Content rating:** questionnaire, category Utility/Productivity, all answers No. Expect "Everyone".
    - **Target audience:** 18+ or 13+, not children.
    - **News app:** No.
    - **Data safety:** from `data-safety.md`.
    - **Government app:** No. **Financial features:** None. **Health:** None.
    - **Foreground service permissions:** special use, with the text and video from `play-declarations.md` §1. Record the video first.
    - **Full-screen intent:** `play-declarations.md` §2.
14. **Store listing:** text from `store-listing.md`, the 512 px icon, the 1024 × 500 feature graphic, and phone and Wear OS screenshots (shot list in `store-listing.md`).
    - Category Productivity and the contact email.
    - Wear OS: under "Advanced settings → Form factors", add Wear OS and upload watch screenshots. The Wear OS bundle is reviewed separately.

## D. Closed test

15. Go to Testing → Closed testing → create a track and add the testers' Google Group.
16. Upload `app-release.aab` to the phone closed-testing track. Play has separate tracks per form factor:
    - Once Wear OS is added under form factors (step 14), use the release-track selector to pick the **Wear OS** closed-testing track and upload `wear-release.aab` there.
    - Use the same tester list on both tracks.
    - Add release notes and roll out both.
17. Read the **pre-launch report** when it arrives and fix any crashes, raising `versionCode` for each new upload.
18. Send testers the opt-in link and run the 14 days (`closed-testing-plan.md`).

## E. Production

19. After 14 days with 12+ testers, go to Dashboard → **Apply for production** and answer the questions about the test.
20. Once approved, promote the tested release to Production, with a staged rollout, for example 20% first.
21. After launch, watch Android vitals and reviews.

## For every new version

- Raise `versionCode` (and `versionName`) in `app/build.gradle.kts` and `wear/build.gradle.kts`. The watch's code must differ from the phone's for the same release: phone uses odd numbers, watch even, as set up in the build files.
- `./gradlew bundleRelease`, then upload both bundles to the track.
