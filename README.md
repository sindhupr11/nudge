# Nudge

An Android app that interrupts you when you've been on an app for too long, and suggests something else to do from your own lists of routines and activities. You choose the apps and how long is too long. It can also remind you about your routines and activities during the day.

It has no internet permission, so everything stays on your phone.

**Status:** version 1.4. I made it for myself and use it on one phone running Android 16.

## Features

### Time limits

Add any app and set how many minutes at a time you want to allow. Each app has its own limit, which you can change or turn off whenever you like. Instagram is there from the start, at 30 minutes. The phone dialer, Android's settings and the home screen can't be limited.

When the time is up, a full page comes up over the app with:

- up to two routines that have a reminder today and aren't ticked yet
- up to two activities, picked at random
- buttons to open all your routines or activities, go to the home screen, or carry on with the app

It's a nudge, not a lock. If you carry on, the time keeps adding up, and the page comes back after the same time again. With a limit of 10 minutes, that's at 10, 20, 30 and so on. A break of 5 minutes or more starts the count from zero, but a shorter one, such as answering a message, doesn't.

While you're in an app with a limit, a small bubble at the top of the screen shows how long you've been on it this time and in total today. In Instagram it can also show how many reels you've seen today. Taps go through the bubble to the app.

The Limits tab shows how long you've been on each app this time, and in total today.

### Routines and activities

- **Routines** are things you do regularly, such as skincare at night. You tick them off each day. Only ones with a reminder are suggested, and only on the days they're due. One that's only for Mondays waits under **Not today** on other days.
- **Activities** are things to do instead of scrolling, such as calling a friend.
- Each has its own tab. An entry needs only a few words, and a note is optional.
- Anything can be archived and put back later, or moved to the other tab.
- Deleting or archiving can be undone for about 10 seconds.

### Reminders

- Any entry can remind you: once, every day, on some days, every few days, or every few hours between two times.
- Reminders for routines have a **Done** button, and stay quiet once they're ticked for the day.
- If the phone was off, you get one late reminder that day, not a pile of old ones.
- All reminders can be paused at once.

## Install

There's no ready-made download yet, so you build it yourself. You need:

- a phone with Android 14 or later, with USB debugging turned on
- Java 25
- the Android SDK command-line tools and `adb` (Android Studio isn't needed)

Set `ANDROID_HOME` to your SDK folder, or put `sdk.dir=/path/to/sdk` in `android/local.properties`. Then connect the phone and run:

```sh
cd android
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Then open **Limits** in the app. It takes you through the settings that time limits need, one at a time.

The release build is signed with your computer's debug key. Keep using the same computer or key, because Android won't install an update signed with a different one.

## Privacy and backups

- Nudge has no accounts, no server and no tracking.
- Android's cloud backup is turned off for it, so nothing is copied without you choosing to.
- **Export** saves everything to one file, and **Import** restores it. The file isn't encrypted, so anyone who has it can read it.
- There are no automatic backups. If you lose the phone, an exported file is the only way to get your data back, so keep one somewhere else.

| Permission | Why |
|---|---|
| Usage access | To see which app is open and for how long. This never leaves the phone. |
| Display over other apps | Android asks for this before one app can open a page over another |
| Accessibility (optional) | To count reels. Nudge is only told when something scrolls in Instagram, and doesn't ask to see what's on the screen. |
| Unrestricted battery use | So Android doesn't stop the time limits to save power |
| Notifications, exact alarms and running at startup | Reminders, and starting again after the phone restarts |

While a limit is on, Android shows a small permanent notification for Nudge.

## Known limits

- The page can take a couple of seconds to come up.
- It's been tested with Android's settings app and a very short limit, but not yet for long with Instagram itself.
- Counting reels hasn't been tested with Instagram yet, and an Instagram update could break it.
- A reel you open and leave without swiping isn't counted. Ads between reels are.
- The bubble can stay for a second or two after you leave the app.
- How much battery it uses hasn't been measured. It checks every second or two, but only while the screen is on.

## How it's built

Kotlin, Jetpack Compose and Material 3, with SQLite for storage. Everything is in [android/app/src/main/kotlin/dev/nudge/app](android/app/src/main/kotlin/dev/nudge/app):

| File | What it does |
|---|---|
| `Schedule.kt` | Works out when the next reminder is |
| `Usage.kt` | Adds up the time an app was open |
| `Watcher.kt` | Checks the open app every second or two while the screen is on |
| `Bubble.kt` | The time and reels shown on top of an app |
| `Reels.kt` | Counts reels |
| `CoverActivity.kt` | The page that comes up over an app, and what it suggests |
| `Reminder.kt` | Alarms and notifications |
| `Store.kt`, `Backup.kt` | The database, and export files |
| `Entries.kt`, `Limits.kt`, `SettingsScreen.kt` | The screens. Routines and activities share `Entries.kt`. |
| `MainActivity.kt`, `NudgeApp.kt`, `Ui.kt` | Navigation, saving, and parts the screens share |
| `Theme.kt` | The colours, taken from the icon, for light and dark mode |

The time comes from Android's own record of which apps were on screen, so nothing is lost if Nudge restarts. A backup is checked completely before it replaces anything.

Time limits don't use an accessibility service. Only the reel count does, because Android's record doesn't show swipes. It's limited to scrolling in Instagram, without access to what's on the screen (`res/xml/reels.xml`).

The app was first called Terminal. Its app ID is still `dev.terminal.app`, because Android would treat a new one as a different app.

## Tests

```sh
cd android
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest   # needs a connected, unlocked phone
```

The phone tests use a separate app called "Nudge test", so they don't touch your real data. One of them stays on Android's settings with a very short limit and checks that the page comes up.
