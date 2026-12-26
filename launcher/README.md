# Inkling

A minimal, text-only Android launcher: the time, what's next on your calendar, your apps as a list, a column of quick launch icons, and a page of widgets one swipe away.

It's a personal fork of [Olauncher](https://github.com/tanujnotes/Olauncher) v6.11.5 by tanujnotes and keeps Olauncher's features (gestures, hidden apps, renaming, private space, double tap to lock). Added here:

- **Calendar.** What's on now, next and tomorrow, with times, a countdown and the location. Tap an event to open it, or long press to choose which calendars count. Declined and cancelled events are left out. A **Join** button shows next to a video call from ten minutes before it starts.
- **Folders.** Long press an app in the app list → **Folder**. Folders sit in the list among the apps and open in place. Long press a home screen slot to put a folder there. Search always finds every app, in a folder or not.
- **Quick launch icons.** One next to each app. Long press to pick the app, remove it, or change the icon to any of the 2,200 in the library. Settings has the number to show (0–8).
- **Widgets.** Swipe right for a scrolling page of them. Long press one to change its height or width, move it or remove it. Switch the page off in settings to open an app with that swipe instead.
- **Fonts.** Settings → *Font* lists Google Fonts, each name in its own font. The one you pick is downloaded once and kept on the phone.
- **Pause before opening.** Chosen apps wait five seconds and say how long you've used them today (needs screen time access).
- **Time limits.** Per app, a daily limit, a limit at a time, or both. Needs usage access and accessibility access; without the latter, only daily limits work, and only when an app is opened from Inkling.
  - *Per day:* the app closes when its time is up, with five more minutes once a day.
  - *At a time:* a message over the app offers to close it, go on for a minute, or ignore the limit until the next visit. Leaving for less than five minutes doesn't start a new visit.
- **Distracting apps time.** Optional second line under the screen time: today's total for the apps that pause or have a limit.
- **Notification dots.** A dot after the names of chosen apps when something is waiting. Needs notification access; only which app a notification is from is looked at, never what it says.
- **Search.** The app list also does sums (`15% of 80`), finds contacts to call or text, and offers a web search.
- **Quick note.** Double tap or swipe left (Settings → *Gestures*), or use the notes icon, to write something down and send it to an app you choose. Unsent text is kept.
- **Backup.** Settings → *Backup* saves the setup to a file and restores it. Widgets, calendar choices and permissions aren't included. On a new phone, install your apps first.
- Poppins to start with, a solid black background (can be switched off for a wallpaper), and no rating, sharing or upgrade prompts.

It installs next to the original Olauncher and needs Android 8 or newer.

## Using it

| Do this | To |
| --- | --- |
| Swipe up | See all apps, and search |
| Swipe down | Open notifications |
| Swipe right | See your widgets (swipe left to go back) |
| Double tap an empty area | Write a quick note (or lock the phone) |
| Swipe left | Open an app you choose (camera at first) |
| Long press an empty area | Open settings |
| Long press an app, icon, event or widget | Change it, or remove it (except events) |
| Long press an app or icon, then drag it up or down | Move it |

## Building

Needs JDK 17+ and the Android SDK (platform 36).

```sh
./gradlew testDebugUnitTest   # SCREENSHOT_DIR=/some/dir also saves pictures of each screen
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

Android only updates an installed app when the new version is signed with **the same key**. Set these to sign with yours; without them the build uses a throwaway debug key:

- `LAUNCHER_KEYSTORE`: path to the keystore. The key's alias must be `launcher`.
- `LAUNCHER_KEYSTORE_PASSWORD`

GitHub Actions builds an APK for every change here (Actions → *Build launcher* → Artifacts). For those builds to install over each other, add two repository secrets: `LAUNCHER_KEYSTORE_BASE64` (the output of `base64 -w0 launcher.jks`) and `LAUNCHER_KEYSTORE_PASSWORD`. Never commit the keystore itself.

`app/src/main/assets/google_fonts.txt` lists the fonts as `name|normal weight|bold weight`. It was made from the data in the [google-font-metadata](https://www.npmjs.com/package/google-font-metadata) package, leaving out barcode, icon and other fonts that are no use for names.

Raise `versionCode` in `app/build.gradle` for each version you install.

## License

GPL-3.0, like Olauncher; see [LICENSE](LICENSE). Icons are from [Lucide](https://lucide.dev) (ISC) and the built-in font is Poppins (OFL); see [licenses](licenses).
