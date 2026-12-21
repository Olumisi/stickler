# Data safety form: answers

Answers for Play Console → App content → Data safety, based on the code at tag `phase-6-prep`. Re-check them if a dependency or permission changes. Two points are marked **Misi to confirm**.

## Facts the answers rest on

- **No network access:** the phone and watch apps don't declare `android.permission.INTERNET`. Check this again in the merged release manifest; see "Checks before submitting" below.
- **No analytics, crash reporting, ads or accounts:** v1 has no backend (spec: Stack).
- **Local storage only:** all data is in the app's private Room database and SharedPreferences on the phone. The watch keeps a cached copy of the current task.
- **Watch sync:** the current task (title, time, more-due count, alert time) goes phone → watch, and Done/Missed goes watch → phone, through the Wearable Data Layer (Google Play services) between the user's own paired devices.

## Section answers

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **No** |
| Is all of the user data collected by your app encrypted in transit? | Not shown when the answer above is No. If asked, answer Yes: Data Layer traffic is encrypted by Play services. |
| Do you provide a way for users to request that their data is deleted? | Not shown when nothing is collected. Data is deleted by uninstalling or clearing app storage. |

### Why "No collection" holds

Google's definition of "collected" is data transmitted off the device. Stickler itself transmits nothing:
- **Watch sync:** device-to-device sync between the user's own devices through Play services. Stickler doesn't receive the data on any server.
  - **Misi to confirm:** read Google's current Data safety help page on "data transferred off the device". If it counts Wear OS Data Layer sync as collection, declare "Personal info → Other user-generated content (task titles)" as *collected, not shared, processed ephemerally, required for watch features*.
- **Android backup:** the manifest has `allowBackup="true"`, so the database can go into the user's Google backup, which Android manages.
  - **Misi to confirm:** that Play's guidance still excludes Android backup from "collected".
  - The alternative is to set `allowBackup="false"` before release, in which case tasks aren't restored on a new phone.
  - Whichever you choose, also replace the unedited template rules in `app/src/main/res/xml/backup_rules.xml` and `data_extraction_rules.xml`. Today they back up everything by default.
  - Known gap if backup stays on: restored tasks have no alarms until the phone restarts or the app is opened, because rescheduling runs on boot and on app open.

## Security practices

- **Data encrypted in transit:** see above.
- **Independent security review:** No.
- **Committed to Play Families policy:** No (not a children's app).

## Checks before submitting

1. `./gradlew :app:processReleaseMainManifest`, then search `app/build/intermediates/merged_manifest/release/` for `INTERNET`. It must not appear. If a library adds it, revisit the answers above.
2. Do the same for `:wear`.
3. Keep `docs/release/privacy-policy.md` consistent with these answers.
