# Launcher

A minimal, text-only Android launcher: the time, what's next on your calendar, your apps as a list, and a column of quick launch icons.

It's a personal fork of [Olauncher](https://github.com/tanujnotes/Olauncher) v6.11.5 by tanujnotes and keeps Olauncher's features (gestures, hidden apps, renaming, private space, double tap to lock). Added here:

- **Calendar.** What's on now, next and tomorrow, with times, a countdown and the location. Tap an event to open it, or long press to choose which calendars count. Declined and cancelled events are left out.
- **Folders.** Long press an app in the app list → **Folder**. Folders sit in the list among the apps and open in place. Long press a home screen slot to put a folder there. Search always finds every app, in a folder or not.
- **Quick launch icons.** One next to each app. Long press to pick the app, change the icon or remove it. Settings has the number to show (0–8).
- Poppins, a solid background (can be switched off for a wallpaper), and no rating, sharing or upgrade prompts.

It installs next to the original Olauncher and needs Android 8 or newer.

## Using it

| Do this | To |
| --- | --- |
| Swipe up | See all apps, and search |
| Swipe down | Open notifications |
| Swipe left / right | Open an app you choose (camera / phone at first) |
| Long press an empty area | Open settings |
| Long press an app, icon or event | Change it |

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

Raise `versionCode` in `app/build.gradle` for each version you install.

## License

GPL-3.0, like Olauncher; see [LICENSE](LICENSE). Icons are from [Lucide](https://lucide.dev) (ISC) and the font is Poppins (OFL); see [licenses](licenses).
