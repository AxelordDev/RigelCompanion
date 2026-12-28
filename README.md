# Rigel

Rigel is an original, Spanish-language Android companion with an elegant, old-world aesthetic. Its first version includes a draggable floating character, a private on-device notes page, and scheduled reminders and alarms. The launcher icon uses `app/src/main/res/drawable/icono.png`.

## Build

Open this project in Android Studio and sync the Gradle project, or run `./gradlew :app:assembleDebug`. It targets Android 8.0 (API 26) and newer.

## Floating companion

From the app, tap **Invitar a Rigel a flotar** and allow the Android “Display over other apps” permission. Tap the floating portrait to reveal shortcuts for adding a note, alarm, or reminder. Drag the portrait to move it, or drag it to **Soltar para cerrar** to dismiss it. The portrait uses `app/src/main/res/drawable/rigel1.png`.

## Local data and alerts

Notes, scheduled events, and birthdays are stored on the device and excluded from Android backup. The home screen shows a short note preview; open a note or the notebook to edit and organize notes in their own screen. Notes support bold and italic formatting, and selected notes can be grouped into named folders. The birthday calendar highlights saved birthdays, and each birthday sends an annual notification at 9:00 a.m. on the preceding day. Birthday photos are selected from the device. Notifications are used for reminders, alarms, and birthdays; Android may ask for notification permission. Alarms use Android's exact-alarm permission, while reminders may be delivered a little later to save power. Scheduled events and birthday notifications are restored after a device restart.

## App updates

On startup, Rigel checks the latest public GitHub Release. It offers to download and install an update when the release tag is a newer `vMAJOR.MINOR.PATCH` version and the release includes an asset named `rigelcompanion.apk`. Android still asks you to approve the installation. The updater is included starting in version `0.1.1`; install that build once using your current method, then future releases can be installed from the in-app prompt.

To publish the first updater-enabled release, build the debug APK in the same Codespace and create a GitHub Release with the matching tag and APK asset:

```sh
./gradlew :app:assembleDebug
gh release create v0.1.1 app/build/outputs/apk/debug/app-debug.apk#rigelcompanion.apk \
  --title "Rigel 0.1.1" --notes "Añade actualizaciones desde la app"
```

For each later release, increment `versionCode` and `versionName` in `app/build.gradle.kts`, then build and publish a release whose `vMAJOR.MINOR.PATCH` tag matches the new version. The updater looks for an asset whose actual filename is `rigelcompanion.apk`; GitHub CLI's `#label` syntax changes only the display label, not that filename:

```sh
./gradlew :app:assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/debug/rigelcompanion.apk
gh release create v0.1.2 app/build/outputs/apk/debug/rigelcompanion.apk \
  --title "Rigel 0.1.2" --notes "Actualización de Rigel"
```

Keep the Codespace's debug signing key (`~/.android/debug.keystore`) safe and persistent. Android accepts an in-place update only when its signature matches the installed app; losing or regenerating this key means users must uninstall and reinstall, which deletes local app data.
