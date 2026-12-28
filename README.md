# Rigel

Rigel is an original, Spanish-language Android companion with an elegant, old-world aesthetic. Its first version includes a draggable floating character, a private on-device notes page, and scheduled reminders and alarms. The launcher icon uses `app/src/main/res/drawable/icono.png`.

## Build

Open this project in Android Studio and sync the Gradle project, or run `./gradlew :app:assembleDebug`. It targets Android 8.0 (API 26) and newer.

## Floating companion

From the app, tap **Invitar a Rigel a flotar** and allow the Android “Display over other apps” permission. Tap the floating portrait to reveal shortcuts for adding a note, alarm, or reminder. Drag the portrait to move it, or drag it to **Soltar para cerrar** to dismiss it. The portrait uses `app/src/main/res/drawable/rigel1.png`.

## Local data and alerts

Notes, scheduled events, and birthdays are stored on the device and excluded from Android backup. The home screen shows a short note preview; open a note or the notebook to edit and organize notes in their own screen. Notes support bold and italic formatting, and selected notes can be grouped into named folders. The birthday calendar highlights saved birthdays, and each birthday sends an annual notification at 9:00 a.m. on the preceding day. Birthday photos are selected from the device. Notifications are used for reminders, alarms, and birthdays; Android may ask for notification permission. Alarms use Android's exact-alarm permission, while reminders may be delivered a little later to save power. Scheduled events and birthday notifications are restored after a device restart.
