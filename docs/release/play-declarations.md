# Play Console declarations

Stickler uses three permissions that need a declaration or a policy check in the Play Console (App content, and the Policy status page after the first upload). The wording below can be pasted in.

## 1. Foreground service: `FOREGROUND_SERVICE_SPECIAL_USE`

Where: **App content → Foreground service permissions**. Pick "Special use".

- **Manifest subtype** (already in `app/src/main/AndroidManifest.xml`, `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`):
  > Shows the user's due task as a floating card over other apps until they mark it Done, Missed or Snooze; the user turned this on by granting Display over other apps.
- **Description for the form:**
  > Stickler is a task reminder that keeps the user's current task in front of them until they act on it. When a task the user planned becomes due, a small floating card with the task and Done, Missed and Snooze buttons is shown over other apps. A foreground service is needed to keep that card on screen while the task is due. It starts only when the user's own exact alarm fires and only if the user has granted "Display over other apps", and it stops as soon as the task is resolved. The service's notification is the task reminder itself. None of the other foreground service types match an on-screen reminder card.
- **User impact if the service is stopped or deferred:** the card disappears and the user is left with the notification only, so a due task is easy to miss. That is the problem the app exists to solve.
- **Video:** Play asks for a short video link (an unlisted YouTube video is fine). Record on a real phone:
  1. Add a task 1 minute ahead.
  2. Go to another app.
  3. Show the card appearing at the task time, shrinking to a bubble and expanding on a re-alert.
  4. Tap Done; the card and notification go away.

  Keep it under a minute.

## 2. Full-screen intent: `USE_FULL_SCREEN_INTENT`

Where: **App content → Full-screen intent**. Since Android 14, Play grants this permission by default only to calling and alarm apps.

- **Declaration:** Stickler is *not* an alarm clock or calling app. Choose the option saying the app's core functionality doesn't need the permission by default, so users grant it themselves. That matches spec decision 2026-09-25: "Don't declare as an alarm app on Play in v1".
- **Description:**
  > Optional and off by default. If the user turns on "Full-screen alerts" in Stickler's settings, a due task the user scheduled is shown over the lock screen with Done, Missed and Snooze, like an alarm. On Android 14 and later Stickler checks canUseFullScreenIntent() and sends the user to the system setting to allow it; without it the reminder is a normal notification.
- **In-app behaviour backing this:** the takeover is opened only by the reminder's full-screen intent, never from the background directly. It's never used for quiet updates.

## 3. Display over other apps: `SYSTEM_ALERT_WINDOW`

There's no separate form. Play policy expects the app to send users to the system settings screen, which Stickler does from onboarding and Settings. The overlay is optional: without it the reminder stays a notification (`requireOverlayPermission = false`). Mention it in the store listing and the review notes:

> Stickler can show the due task as a floating card over other apps. This needs "Display over other apps", which users grant in system settings from Stickler's onboarding. It's optional; without it reminders are notifications.

## Other permissions (no declaration needed)

| Permission | Why |
|---|---|
| `SCHEDULE_EXACT_ALARM` | Exact reminder times. User-granted from Android 14; Stickler checks `canScheduleExactAlarms()` and falls back to inexact alarms with a warning. Stickler does **not** use `USE_EXACT_ALARM`, which Play limits to alarm and calendar apps. |
| `POST_NOTIFICATIONS` | Reminders (runtime permission on 13+). |
| `POST_PROMOTED_NOTIFICATIONS` | The Android 16+ Live Update chip for the due task. |
| `RECEIVE_BOOT_COMPLETED` | Reschedules reminders after a restart, on phone and watch. |
| `FOREGROUND_SERVICE` | Base permission for the special-use service above. |

Stickler doesn't request `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. The battery step only opens the system's battery-optimisation list.

## Review notes (App access)

Stickler has no login, so choose "All functionality is available without special access". Optionally add:

> To see a reminder quickly: on first run, finish onboarding and tap "Remind me in 1 minute".
