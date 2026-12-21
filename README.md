# Sfornatore

> **The name.** Italian *sfornare* means "to take something out of the oven", and the
> suffix *-tore* makes it the one who does it: *sfornatore*, the person pulling fresh loaves
> from the oven. Here the loaves are your own apps. You bake them on a build machine, and
> Sfornatore takes them out of the folder and puts them on the phone.

An Android app that installs and updates your own apps from a folder of APK files
(typically synced with [Syncthing](https://syncthing.net/) from the machine where you build them).
Build, drop the APK into the folder, and the phone offers the new version with a single tap,
with no `adb install` after every build.

<p align="center">
  <img src="docs/demo.gif" alt="Animation of the Sfornatore dashboard: stop tracking an app, undo, then update another app with one tap" width="320">
</p>

<p align="center"><em>The dashboard: apps with something to install on top, up-to-date ones below.
The ⋮ menu stops tracking an app on this device only; it moves to “Not tracked”, where “Track” brings it back.
The animation shows that, then a one-tap update (the confirmation dialog is Android's own).</em></p>

The interface is available in English and Polish and follows the system language
(on Android 13+ you can also pick it per app in the system settings).

## How it works

- Pick a folder in settings. Every **subfolder is one app**:
  `folder/<app>/<app>-<version>-<code>.apk`.
- Name, icon and package id are read from the APK with the highest `versionCode` and compared
  with what is installed on the device.
- The dashboard lists apps and their build history, with Install / Open buttons and
  "Install all". A new APK appearing in the folder triggers a notification.
- Optionally it shows sync status from the local Syncthing REST API
  (default `127.0.0.1:8384`; enter the API key in settings).

## Permissions

`MANAGE_EXTERNAL_STORAGE` (read APKs from any folder), `REQUEST_INSTALL_PACKAGES`,
`QUERY_ALL_PACKAGES` (check installed versions), `POST_NOTIFICATIONS`, `INTERNET`
(Syncthing only). No analytics, no remote servers.

## Install

Download the APK from [Releases](../../releases) (`app.sypianski.sfornatore`, debug-signed,
`minSdk` 26). Android will ask you to allow installs from unknown sources.

## Build

Android Studio, or plain Gradle (JDK 17, Android SDK 35):

```bash
./gradlew assembleSypianskiDebug      # app.sypianski.sfornatore
./gradlew assembleLegacyDebug         # cc.sypianski.sfornatore (the former app id)
```

An optional `keystore.properties` in the project root (`storeFile`, `storePassword`, `keyAlias`,
`keyPassword`) selects your own signing key; without it Gradle uses the default debug key.
Updating an installed APK only works when both files are signed with the same key.

Stack: Kotlin, Jetpack Compose (Material 3), DataStore, WorkManager.

## License

MIT, see [LICENSE](LICENSE).
