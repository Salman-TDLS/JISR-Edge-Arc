# Development notes

The app uses Kotlin and Android Views. The minimum SDK is 31 and the target SDK is 36. The Gradle wrapper uses Gradle 8.13, Android Gradle Plugin 8.11.1 and Kotlin 2.1.21.

## Build from source

Open the project in Android Studio with JDK 17, Android SDK Platform 36 and Build Tools 36.0.0. From the project root, run the following command.

```sh
./gradlew testDebugUnitTest assembleDebug
```

On Windows, use `gradlew.bat` in place of `./gradlew`. The debug APK lands in `app/build/outputs/apk/debug/`. The overlay still needs testing on a physical phone.

## Where to look

- [ArcActivity](../app/src/main/java/com/jisrstudio/edgearc/ArcActivity.kt) handles setup and permissions. [PinEditor](../app/src/main/java/com/jisrstudio/edgearc/PinEditor.kt) manages shortcut selection and replacement.
- [ArcService](../app/src/main/java/com/jisrstudio/edgearc/ArcService.kt) keeps one overlay window alive. [ArcView](../app/src/main/java/com/jisrstudio/edgearc/ArcView.kt) handles touches as the window grows from the handle to the full panel.
- [ArcGeometry](../app/src/main/java/com/jisrstudio/edgearc/ArcGeometry.kt) calculates icon positions, scrolling limits and the drop zone above the bin.
- [FolderStore](../app/src/main/java/com/jisrstudio/edgearc/FolderStore.kt) saves ordered app IDs and dismissed suggestions. [FolderEditor](../app/src/main/java/com/jisrstudio/edgearc/FolderEditor.kt) keeps a draft until Save. Only launchable apps appear in a folder, even when another folder is pinned.
- [DragSlots](../app/src/main/java/com/jisrstudio/edgearc/DragSlots.kt) moves a gap between fixed slots. The other icons animate along the arc. Only the final drop changes the saved order.
- [PanelWindow](../app/src/main/java/com/jisrstudio/edgearc/PanelWindow.kt) sets the handle hit area and requests 105 px of blur behind the expanded overlay. The service rechecks blur availability when opening and listens for changes. If blur is disabled, an opaque gradient covers the app below.
- [PanelHaptics](../app/src/main/java/com/jisrstudio/edgearc/PanelHaptics.kt) uses a low tick, tick or light click depending on motor support. A hold is slightly stronger. The fallback pulses last 9 ms and 15 ms. Both respect Android’s touch feedback settings.
- [AppCatalog](../app/src/main/java/com/jisrstudio/edgearc/AppCatalog.kt) loads labels and icons off the main thread. [Store](../app/src/main/java/com/jisrstudio/edgearc/Store.kt) saves the pin order and settings in private preferences.
- [BootReceiver](../app/src/main/java/com/jisrstudio/edgearc/BootReceiver.kt) checks the last activation, boot count, overlay access and explicit stops before restoring the foreground service.
- [Protection](../app/src/main/java/com/jisrstudio/edgearc/Protection.kt) hides the overlay directly for banking shortcuts. With Usage Access, it checks recent activity resume events off the UI thread every half second while the screen is unlocked and Edge Arc settings are closed. The first query looks back up to 15 minutes. Subsequent queries overlap briefly to handle delayed events. The only saved visibility state is whether to keep the handle paused for this boot. No app name or event history is saved.
- [BankApps](../app/src/main/java/com/jisrstudio/edgearc/BankApps.kt) recognizes packages and localized names. A match only controls visibility. It does not verify the identity or safety of the app.

## Testing

Run `./gradlew testDebugUnitTest`. The [geometry tests](../app/src/test/java/com/jisrstudio/edgearc/ArcGeometryTest.kt) run on the JVM. The [interaction tests](../app/src/test/java/com/jisrstudio/edgearc/InteractionTest.kt) use Robolectric with Android 12 and 15. The 20-app list used to test scrolling exists only in the test suite. Boot and protection tests cover explicit stops, missing permissions, stale events, bank recognition and restoring the handle.

### On a phone

- [ ] Decline overlay access, edit the pins, then enable the handle. Check both the notification Stop action and the switch in the app.
- [ ] Launch an app from the arc while another app is open. Try a short pull, a continuous swipe and Tap mode.
- [ ] Hold the handle, switch sides in quick settings and dismiss the panel. Check the handle changes sides, keeps its height and stays still during the 430 ms opening animation.
- [ ] Create a folder, select apps across two searches and pin it. Repeat with a full arc and cancel slot replacement. Confirm the folder is still available. Edit a suggested folder, then unpin it and restart. Verify it keeps its saved contents.
- [ ] Test both edges with gesture navigation. Rotate the phone, lock it, and unlock it. Check that only one handle comes back.
- [ ] Check for a light pulse when tapping or swiping to open and a stronger pulse when holding the handle for quick settings. A single hold should only buzz once. Repeat with touch feedback off.
- [ ] Drag a pin straight down, pause between icons, then reverse. Repeat after holding it still until its menu opens. Check that the gap tracks your thumb, cancel with Back, then try a drop and undo it.
- [ ] Move a pin to about 2 cm above the bin. Check the space above the open lid, pull away and release. Then remove the pin and undo the change. Try this with the handle at its lowest position.
- [ ] Open the arc over text and toggle Battery Saver. Check that the shortcuts stay sharp and that broad shapes remain visible through the blur. Look for the opaque background if Android disables blur. Close the panel and check that the app underneath is clear again.
- [ ] With the panel open, receive a heads-up notification. Tap it, swipe another away and pull down the notification shade. Check the system controls respond and the handle stays available afterward.
- [ ] On a new install, check both rounded app dialogs. On Android 13 or later, allow or decline the system notification prompt. Re-enable the handle and verify that Edge Arc does not repeat the prompt.
- [ ] Scroll to both ends of All apps. Try the triangles, a flick and a direction change. Check that scrolling never launches an app.
- [ ] Try larger text, Arabic layout and reduced motion. Check that the handle stays on the same physical edge.
- [ ] Reboot with **Start after restart** on, then off. Confirm the panel comes back only after unlock and only if previously enabled. Repeat after pressing **Stop** and after revoking overlay access.
- [ ] Open **Battery settings** and check that returning refreshes the status. Try both an unrestricted and a restricted phone.
- [ ] Leave Usage Access off. Open a recognized bank shortcut and confirm that the panel stays hidden until Edge Arc is reopened. Verify a failed launch restores the handle.
- [ ] Grant Usage Access and switch between a banking app, the home screen and a regular app. Try the same with the arc expanded, then lock and unlock the phone. Revoke access and verify monitoring stops.
- [ ] Check the bank detection delay in full screen and split screen. Android can resume multiple activities at once, so the latest event may not describe every app on screen.

Android can hide overlay windows on protected screens. Robolectric tests cover the requested window flags, fallback pixels and vibration calls. The system blur and physical feel of the motor need a device check.

## Offline build

If you already have the Android SDK, JDK 17, the Kotlin 2.1.21 compiler and `zip`, you can build a test APK without downloading Gradle dependencies. Set `ANDROID_HOME` and `KOTLIN_HOME` to your local installations and run the script from the project root.

```sh
bash tools/assemble-local.sh
```

The script writes `build/JISR_Edge_Arc.apk` and keeps the test key in your Android user directory. Keep signing keys out of Git. Switching to a build signed with a different key requires uninstalling the old one first, which clears its settings.
