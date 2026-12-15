# DriftAnchor ⚓

Made this for myself because I keep bouncing between apps and losing track of time, and I don't even have a PC that can run Android Studio. Putting it up here in case anyone else finds it useful.

First time using GitHub and built with AI help (which is obvious if you read the code lol), so updates will just happen whenever I feel like tinkering with it.

---

## What It Does (`v1.0.0`)

Most screen-time apps just slap a hard timer on one app at a time, which misses **app-hopping** (bouncing TikTok → Reddit → Instagram → YouTube) and usually just triggers demand avoidance or shame. DriftAnchor tries to be gentler:

* **App-Switch Loop Catch:** Notices when you hop between trigger apps (e.g. 3+ switches in 5 minutes) and pops up a calm **Pattern Pause** screen instead of a harsh lock.
* **Floating Time Pill:** A small, draggable pill (`⏱ 12m • ↻ 3`) that shifts from sage → amber → terracotta so passing time stays visible.
* **Haptic Time Pings:** Gentle double-buzz every 5–20 minutes (configurable) to break scroll trance without loud alarms.
* **Shame-Free Off-Ramps:** Gives you 3 randomized **Dopamine Menu** starters (editable), a **15-second breathing anchor**, **"5 more intentional minutes"**, or a 1-tap **Go Home** button.
* **Neutral Snapshot:** Shows today's loop-app minutes and app hops with zero streaks or guilt metrics.

---

## How to Install (Android 8.0+)

1. Go to the [**Releases**](../../releases) page and download the `.apk` file.
2. Tap the `.apk` on your phone to install (allow installing unknown apps from your browser/Files app if asked).
3. Open **DriftAnchor** and grant the 3 local permissions:
   * **Usage Access** (to see which app is open)
   * **Display Over Other Apps** (for the floating pill and pause screen)
   * **Notifications** (keeps the background service alive)
4. **Android 13–15 Sideload Note:** If Android grays out *Usage Access* as a **"Restricted setting,"** go to phone **Settings → Apps → DriftAnchor → tap `⋮` (top right) → Allow restricted settings**, then come back and toggle it on.

---

## Privacy & AI Disclosure

* **100% Offline:** No internet permission, no accounts, no analytics, and `allowBackup="false"`. Nothing leaves your phone.
* **AI Disclosure:** Built with AI coding assistance (Kotlin implementation, Android 15 adjustments, and GitHub Actions cloud build setup) and tested on a real Android device. Bug reports, security reviews, and PRs are welcome!

---

## License

Licensed under [GNU GPLv3](LICENSE).
