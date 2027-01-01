# Simple Home

A simple, easy-to-read home screen for Android. Everything is on one page that scrolls up and down, in the spirit of the One UI home screen.

- Big time, date and weather at the top
- Your apps in a grid, starting with the usual phone apps
- An All apps link that lists everything on the phone, top to bottom. Hold an app to hide it or add it to the home screen
- Folders with names and colors, on the home screen and in All apps
- Hold an app to put it in a folder, or select several at once. A lock turns holding off on the home screen
- Hold and drag an app to move it, or drop it on another app to make a folder
- Swipe down at the top of the page for notifications
- Save the whole setup to a file, and restore it on a new or reset phone
- Shortcuts from inside apps, next to the apps themselves
- People to call, with their names in large text
- Widgets, for things like a TV remote
- A number on apps with new messages or missed calls (optional)
- Settings for sizes, colors, clock, weather, page order and more, tucked away at the very bottom of the page
- Updates itself quietly

Needs Android 12 or newer.

## Install

1. Download the `.apk` file from the [latest release](https://github.com/Eli1230t2/simple-home/releases/latest) and open it.
2. Open **Simple Home** and tap **Use this as the home screen**.
3. Under **Updates**, tap **Allow this app to update itself**.

To go back to your old home screen, tap **Change home screen app** in the settings.

## How updates work

By default, the app twice a day checks this repository's latest release. A newer version is downloaded and installed while the screen is off. Android 12 and newer let an app replace itself without asking (`UPDATE_PACKAGES_WITHOUT_USER_ACTION`), and only accept an update signed with the same key. If Android does want a confirmation, nothing pops up; the settings page shows that an update is waiting.

The settings let you change how often it checks, allow updates while the screen is on, or turn automatic updates off.

## Privacy

There are no accounts, ads or tracking. The app connects to:

- `api.github.com` and GitHub's download servers, for updates
- `open-meteo.com`, for weather, using the town you type in

If you allow it, the "People to call" page lists your contacts so you can choose who to add. Contacts are never sent anywhere.

The notification count needs Android's notification access. The app counts notifications and does not read, store or send what they say.

## Build

You need JDK 17 or newer and the Android SDK (platform 36).

```
./gradlew assembleRelease
```

To sign a release, create `simple-home-signing/keystore.properties` in your user folder with `storeFile`, `storePassword` and `keyAlias`. Keep that folder out of the repository.

Each release needs a higher `versionCode` and `versionName` in `app/build.gradle`, a tag like `v1.0.1`, and the signed `.apk` attached.

## License

[MIT](LICENSE). Weather data by [Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0).
