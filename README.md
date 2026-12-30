# JISR Edge Arc

I wanted to switch apps with one thumb without going back to the home screen. Edge Arc puts six shortcuts along a curve that opens from either side of your Android phone.

Swipe in from the small white handle, slide to an app, and lift your thumb to open it. A short swipe leaves the arc open if you'd rather tap.

## Screenshots

| Pinned apps | All apps | Quick settings |
| :---: | :---: | :---: |
| [![Six shortcuts on the right edge](docs/screenshots/arc.png)](docs/screenshots/arc.png) | [![An open folder with a second arc of apps and scrolling controls](docs/screenshots/all-apps.png)](docs/screenshots/all-apps.png) | [![Quick settings with the opening gesture and folder button controls](docs/screenshots/quick-settings.png)](docs/screenshots/quick-settings.png) |

<details>
<summary>Setup, app picker and handle placement</summary>

| First launch | Manage apps | Settings |
| :---: | :---: | :---: |
| [![First launch with the three basic gestures](docs/screenshots/welcome.png)](docs/screenshots/welcome.png) | [![App picker with six pins and a searchable list](docs/screenshots/manage-apps.png)](docs/screenshots/manage-apps.png) | [![Settings with a preview of the handle position](docs/screenshots/settings.png)](docs/screenshots/settings.png) |

</details>

The screenshots show the app's native views rendered with Robolectric on Android 15, using sample apps and a test wallpaper.

## Get started

Edge Arc runs on **Android 12 and newer**. This is an early test build.

1. Open **JISR Edge Arc** and tap **Enable Edge Arc**.
2. Allow **Display over other apps** so the handle can stay visible while you're using another app.
3. Go to **Manage apps** and pick your shortcuts. You can pin up to six, including **All apps**.

Drag the handle up or down until it sits where your thumb naturally rests. If another edge panel gets in the way, switch sides in [settings](docs/screenshots/settings.png).

## A few useful gestures

- **Hold the handle** to open quick settings. Switch between Swipe and Tap, hide the labels, or change the shape of the folder's close button. Tap outside to dismiss.
- **Open All apps** and drag up or down to scroll. The little triangles work as buttons too. Each disappears when you reach that end of the list.
- **Drag a shortcut** onto another slot to reorder it. Drop it in the bin to unpin it. The app stays installed, and you can undo the change.

All apps follows the launchable apps in your current Android profile. Edge Arc can't import folders from your home screen.

## Build and test

Open the project in Android Studio with JDK 17, Android SDK Platform 36 and Build Tools 36.0.0. You can also run the following from the project root.

```sh
./gradlew testDebugUnitTest assembleDebug
```

On Windows, use `gradlew.bat` in place of `./gradlew`. The debug APK lands in `app/build/outputs/apk/debug/`.

The tests cover the arc layout, gestures, settings and shortcut management. The overlay still needs testing on a physical phone. See the [development notes](docs/development.md) for the device checklist and an offline build option.

## Privacy

Your shortcuts and preferences stay on the phone. Edge Arc works offline and requests no internet or accessibility access. A foreground service keeps the handle available. Turn it off in the app, or allow notifications to get a **Stop** button in the notification shade.
