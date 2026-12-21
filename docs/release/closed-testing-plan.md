# Closed testing plan

Play's rule for new personal developer accounts: before applying for production access, run a **closed test with at least 12 testers who stay opted in for 14 days in a row**. Recruit 14–15 so the test survives a few dropping out (spec: Release).

## Recruiting (start now)

- **Who:** people with an Android phone running Android 12 or later. Aim for at least 3 Samsung, 2 Xiaomi/Redmi/POCO and 2 Pixel, plus at least 2 people with a Wear OS watch.
- **Where:** friends and family, a local meetup or study group, and a relevant subreddit or Discord ("Android testers wanted").
- **What to send:**
  - A short explanation.
  - A Google Group to join: easiest, because the closed track can use the group as its tester list.
  - The opt-in link from the Play Console.
- **Collect:** each tester's Google account email (that is how Play adds them), phone model and Android version, and whether they have a watch. Keep this list private and out of the repo.

## Setup (Misi, in the Play Console)

1. Create a Google Group, for example `stickler-testers`, with membership by invitation.
2. Go to Testing → Closed testing → Create track and add the group as testers.
3. Upload the signed bundle (see `play-console-checklist.md`), roll it out to the closed track, and copy the opt-in link.
4. Send testers the opt-in link and the Play Store link. Each must opt in *and* install.

## The 14 days

Day 0 is when the 12th tester opts in. The 14 days count from then and have to be continuous: someone opting out restarts nothing, but the count of active testers must stay at 12 or more.

What testers should do. Send this as a message, and repeat a short version on days 3, 7 and 11:

> Thanks for testing Stickler! Please:
> 1. Install it from the Play link and go through the first-run steps. Allow notifications and "Alarms & reminders". Try "Display over other apps" too.
> 2. On at least 5 of the 14 days, plan 2–4 real tasks for the day.
> 3. When a reminder appears, try each button at least once over the two weeks: Done, Missed (and Undo), Snooze. Also try ignoring one for 15+ minutes to hear it get louder.
> 4. Once, swipe the notification away and check that it comes back.
> 5. Once, restart your phone with a task planned later that day, and check that it still reminds you.
> 6. Open the Review at the end of a day.
> 7. If you have a Wear OS watch: install Stickler on the watch, and tap Done there once.
> 8. Tell us what was annoying, confusing or broken: reply to this message, or use "Send feedback" on the Play listing. Screenshots help. Tell us your phone model.

## What Misi watches

- **Play Console → Quality → Android vitals:** crashes and ANRs, by device.
- **Pre-launch report** (runs automatically on upload): crashes, accessibility and screenshots on Google's test devices.
- **Tester feedback:** the Play testing feedback and direct replies. Keep a simple list with device, problem and status.
- **Known risk areas to ask about:**
  - Late or missing reminders on Samsung and Xiaomi, where the battery step matters.
  - The floating card over specific apps.
  - The watch staying in sync.

Ship fixes to the closed track as new versions (bump `versionCode`). An update doesn't reset the 14 days.

## Exit criteria

- At least 12 testers opted in and active for 14 continuous days.
- No open Blocker or Major issue: crashes, reminders not firing, Done not clearing.
- Then apply for production access. Play asks how the test went, what changed from feedback, and how the app is ready. Keep notes during the test so these are easy to answer.
