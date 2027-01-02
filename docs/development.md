# Development notes

The app uses Kotlin and Android Views. The minimum SDK is 31 and the target SDK is 36. The Gradle wrapper uses Gradle 8.13, Android Gradle Plugin 8.11.1 and Kotlin 2.1.21.

## Build from source

Open the project in Android Studio with JDK 17, Android SDK Platform 36 and Build Tools 36.0.0. From the project root, run the following command.

```sh
./gradlew testDebugUnitTest assembleDebug
```

On Windows, use `gradlew.bat` in place of `./gradlew`. The debug APK lands in `app/build/outputs/apk/debug/`. The overlay still needs testing on a physical phone.

### Android v1.0.0 on GitHub

Version code 16 uses the same app logic as v0.8.4. The launcher now shows **JISR Edge Arc** and the tile shows **Edge Arc**. The GitHub build keeps the package ID `com.jisrstudio.edgearc.preview082` and the original preview signing certificate for in-place upgrades from v0.8.2 through v0.8.4. The distributed APK is non-debuggable. Its certificate is for the existing direct-download channel and carries the original Android Debug name.

Run `./gradlew :app:assembleGithub` to produce an unsigned APK for this package. The standard debug and release variants use `com.jisrstudio.edgearc`. For the signed GitHub APK, the maintainer sets `EDGE_ARC_KEYSTORE` to the existing keystore path and supplies `EDGE_ARC_STORE_PASS` via the environment, then runs `bash tools/assemble-local.sh --github`. That command writes `build/JISR_Edge_Arc_1.0.0.apk`. It requires an existing key. Keep the keystore and its password outside the repository.

To verify the [v1.0.0 APK](https://github.com/Salman-TDLS/JISR-Edge-Arc/tree/android/v1.0.0/downloads), run these commands from the repository root on that branch with Android Build Tools on your path.

```sh
apksigner verify --print-certs downloads/JISR_Edge_Arc.apk
sha256sum downloads/JISR_Edge_Arc.apk
```

| SHA-256 | Expected value for v1.0.0 |
| --- | --- |
| Signing certificate | `e6756f5b35cf94d4ab4172e6011acda06fdd8c7e42acf2358d3fe0b1f852fda3` |
| APK | `7aa9713c93016f8ebe6585db074b84e29e3f0218fce7e24e66ced47a33429f21` |

## Where to look

- [ArcActivity](../app/src/main/java/com/jisrstudio/edgearc/ArcActivity.kt) handles setup and permissions. [PinEditor](../app/src/main/java/com/jisrstudio/edgearc/PinEditor.kt) manages shortcut selection and replacement.
- [ArcTileService](../app/src/main/java/com/jisrstudio/edgearc/ArcTileService.kt) toggles the handle from Android Quick Settings. System UI binds it while listening. [TilePlacement](../app/src/main/java/com/jisrstudio/edgearc/TilePlacement.kt) requests placement only on a tap and falls back to manual steps on Android 12.
- [ArcService](../app/src/main/java/com/jisrstudio/edgearc/ArcService.kt) keeps one overlay window alive. It supplies the required foreground notification on the existing low-importance channel. The app does not request notification permission. [ArcView](../app/src/main/java/com/jisrstudio/edgearc/ArcView.kt) handles touches as the window grows from the handle to the full panel.
- [ArcGeometry](../app/src/main/java/com/jisrstudio/edgearc/ArcGeometry.kt) calculates icon positions, scrolling limits and the drop zone above the bin.
- [FolderStore](../app/src/main/java/com/jisrstudio/edgearc/FolderStore.kt) saves ordered app IDs and dismissed suggestions. [FolderEditor](../app/src/main/java/com/jisrstudio/edgearc/FolderEditor.kt) keeps a draft until Save. Only launchable apps appear in a folder, even when another folder is pinned.
- [DragSlots](../app/src/main/java/com/jisrstudio/edgearc/DragSlots.kt) moves a gap between fixed slots. The other icons animate along the arc. Only the final drop changes the saved order.
- [HandleMotion](../app/src/main/java/com/jisrstudio/edgearc/HandleMotion.kt) stretches a 5 × 80 dp tab from the edge without moving the 34 × 116 dp touch target. Search retracts the tab over 220 ms and restores it over 280 ms. [HandleSearch](../app/src/main/java/com/jisrstudio/edgearc/HandleSearch.kt) combines keyboard visibility with focus in Edge Arc’s own search fields.
- [PanelWindow](../app/src/main/java/com/jisrstudio/edgearc/PanelWindow.kt) uses one transparent overlay for the tab and full panel. Its peak radius matches the former 100% setting, scaled to the short edge and capped at 150 px. Store discards the retired slider and method preferences during an upgrade.
- [SamsungBlur](../app/src/main/java/com/jisrstudio/edgearc/SamsungBlur.kt) tries One UI’s optional `SemBlurInfo` window mode on an attached, noninteractive view behind the shortcuts. This path can work independently of the Android cross-window blur availability signal. It checks for a background on the view, which confirms that the request installed a drawable. Only a visual check can confirm the result on a given phone. The firmware can restrict or change this interface. See the [keyboard example](https://github.com/lucf15/BlurKeyboardSample) for context.
- Other devices and rejected or ignored One UI requests use Android’s `FLAG_BLUR_BEHIND` and `setBlurBehindRadius`. Neither path needs screenshots. Power saving pauses blur, and the Samsung path also checks the system blur and reduced transparency preferences when readable.
- [BlurMotion](../app/src/main/java/com/jisrstudio/edgearc/BlurMotion.kt) starts the radius at zero and eases it up over the same 430 ms as the shortcut slide. The backdrop has its own animator so it also works when a long press hides the icons and opens quick settings. With animations disabled, blur reaches full strength immediately.
- Outside taps freeze the current blur strength, fade the scene or quick settings over 170 ms and reduce that radius to zero before shrinking the window. The tab remains available after dismissal. Locks, banking, shutdown and interruption cancel pending dismissal immediately.
- [HandleUnlock](../app/src/main/java/com/jisrstudio/edgearc/HandleUnlock.kt) tracks screen broadcasts and the default display. It rechecks the keyguard with bounded delays while waking, cancels retries when the display sleeps, and never restarts a stopped service. The window refreshes insets when it returns.
- [PanelHaptics](../app/src/main/java/com/jisrstudio/edgearc/PanelHaptics.kt) uses a low tick, tick or light click depending on motor support. Opening uses the hold strength from 0.6.0. A hold now gives a stronger tick. The fallback pulses last 21 ms and 28 ms. Both respect Android’s touch feedback settings.
- [AppCatalog](../app/src/main/java/com/jisrstudio/edgearc/AppCatalog.kt) loads labels and icons off the main thread. [Store](../app/src/main/java/com/jisrstudio/edgearc/Store.kt) saves the pin order and settings in private preferences.
- [BootReceiver](../app/src/main/java/com/jisrstudio/edgearc/BootReceiver.kt) checks the last activation, boot count, overlay access and explicit stops before restoring the foreground service.
- [IlaShortcut](../app/src/main/java/com/jisrstudio/edgearc/IlaShortcut.kt) keeps the private launch route available to previously pinned shortcuts on same-package upgrades. Privacy no longer offers to pin an ila shortcut.
- [Protection](../app/src/main/java/com/jisrstudio/edgearc/Protection.kt) checks recent resume events every 350 ms with optional Usage Access. During banking the existing foreground service stays alive without an overlay window. A manual stop cancels pending checks. If permission is absent, direct bank launches still stop the handle and require manual reactivation.
- [BankReturn](../app/src/main/java/com/jisrstudio/edgearc/BankReturn.kt) waits for the expected bank to resume, all observed banking activities to stop, and a stable launcher or ordinary app to resume. A paused activity alone is insufficient. The service remembers a pause across a same-boot restart without saving app names or event history.
- [BankApps](../app/src/main/java/com/jisrstudio/edgearc/BankApps.kt) recognizes packages and localized names. A match triggers banking mode. It does not verify the identity or safety of the app.

## Testing

Run `./gradlew testDebugUnitTest`. The [geometry tests](../app/src/test/java/com/jisrstudio/edgearc/ArcGeometryTest.kt) run on the JVM. The [interaction tests](../app/src/test/java/com/jisrstudio/edgearc/InteractionTest.kt) use Robolectric with Android 12 and 15. The 20-app list used to test scrolling exists only in the test suite. Boot and protection tests cover explicit stops, missing permissions, stale events, bank recognition and restoring the handle.

### On a phone

- [ ] Decline overlay access, edit the pins, then enable the handle. Use the tile and the app switch in turn. Check that they agree.
- [ ] On Android 13 or later, tap **Add to Quick Settings**. Decline once and confirm that the button stays available. Accept and check that it disappears. Remove the tile and check that the button returns and the handle stays as it was.
- [ ] On Android 12, add the tile with the Quick Settings editor. Use **Handle notification settings** to turn off the card. Confirm the tile still works.
- [ ] Hold the tile to open settings. Tap it while locked and check that it waits for unlock. Revoke overlay access and tap the tile again to check that it opens setup without starting the overlay.
- [ ] Upgrade v0.8.2, v0.8.3 and v0.8.4 in place to v1.0.0 with notifications previously allowed. Check that pins, folders and the handle position survive. Verify the launcher and Quick Settings tile lose the version suffix and the tile still works.
- [ ] Launch an app from the arc while another app is open. Try a short pull, a continuous swipe and Tap mode.
- [ ] Hold the handle, switch sides in quick settings and dismiss the panel. Check the handle changes sides, keeps its height and responds to your touch independently of the 430 ms opening animation.
- [ ] Check the handle hides while searching in Manage apps and the folder editor. In another app, bring up the keyboard and dismiss it. Check that the tab slides both ways and releases taps and back gestures as soon as it starts to hide. Open and close search quickly to reverse the slide midway.
- [ ] Tap a folder, then the X or Back. Open it again partway through closing. Check the icons move smoothly both ways and remain selectable. Repeat with animation duration scale off.
- [ ] Create a folder, select apps across two searches and pin it. Repeat with a full arc and cancel slot replacement. Confirm the folder is still available. Edit a suggested folder, then unpin it and restart. Verify it keeps its saved contents.
- [ ] Test both edges with gesture navigation. Rotate the phone, lock it, and unlock it. Repeat using biometrics and PIN with the keyboard open and closed. Dismiss the keyboard and check that one usable handle returns without opening Edge Arc.
- [ ] Check for a distinct pulse when tapping or swiping to open and a stronger pulse when holding the handle for quick settings. A single hold should only buzz once. Repeat with touch feedback off.
- [ ] Drag a pin straight down, pause between icons, then reverse. Repeat after holding it still until its menu opens. Check that the gap tracks your thumb, cancel with Back, then try a drop and undo it.
- [ ] Move a pin to about 2 cm above the bin. Check the space above the open lid, pull away and release. Then remove the pin and undo the change. Try this with the handle at its lowest position.
- [ ] Update from 0.8.2 with the old slider off. Check that pins and handle position survive and Appearance has no blur controls. Open the arc over a page of text and a moving video. Confirm the live background softens across the window while the icons stay sharp. Test on a Galaxy and on a phone using standard Android blur. On a Galaxy, `adb logcat -s EdgeArcBlur` identifies the request path.
- [ ] Try power saving, reduced transparency and normal operation. Look for leftover blur after a tap outside, a lock, opening a bank and reattaching the overlay. The collapsed handle should leave the rest of the screen untouched.
- [ ] Tap, swipe and hold to open over a page of small text. Check that the first frame is clear and that the final blur matches 0.8.3. Dismiss halfway through opening and check that the blur never jumps to full strength. Lock and unlock during entry, then reopen. Repeat with power saving on and off.
- [ ] Tap outside the panel, an open folder and quick settings. Confirm the content fades out once, including when tapped during entry. With window animations disabled, dismissal should be immediate. Reopen and confirm full opacity.
- [ ] With the panel open, receive a heads-up notification. Tap it, swipe another away and pull down the notification shade. Check the system controls respond and the handle stays available afterward.
- [ ] On a new install, check the rounded app dialogs. Check that enabling the handle never asks for notification permission. On Android 13 and later, check that the drawer stays clear and Android still lists the running service under Active apps.
- [ ] Scroll to both ends of All apps. Try the triangles, a flick and a direction change. Check that scrolling never launches an app.
- [ ] Try larger text, Arabic layout and reduced motion. Check that the handle stays on the same physical edge.
- [ ] Reboot with **Start after restart** on, then off. Confirm the panel comes back only after unlock and only if previously enabled. Repeat after turning the tile off, after stopping the app in Android’s Active apps list and after revoking overlay access.
- [ ] Open **Battery settings** and check that returning refreshes the status. Try both an unrestricted and a restricted phone.
- [ ] Leave Usage Access off. Use a test app with a banking label. Tap it in the arc and verify the overlay window and foreground service are gone before the activity launches. A failed launch must also leave the service off.
- [ ] Grant Usage Access and open the test app from Home. Check that the window is removed after detection. Pause it with a system prompt and repeat with lock and unlock. The handle should return only after the bank stops and Home or another ordinary app is in front.
- [ ] Verify that Privacy has no ila pinning option. Check that launching ila from the arc removes the window before launch. Test Back, Home and a second banking app. Turn the tile off while the bank is open and confirm it stays off after leaving.
- [ ] On an in-place upgrade with an existing shortcut, check that an unavailable bank never redirects to a different app. Verify that revoking Usage Access during the pause leaves the handle off.
- [ ] Tap **Stop and review overlay permission**. Leave permission on and return, then repeat with it off. In both cases the handle should remain off.
- [ ] Check the bank detection delay in full screen and split screen. Android can resume multiple activities at once, so the latest event may not describe every app on screen.

Android can hide overlay windows on protected screens. Robolectric tests cover the requested window flags, transparency, the lock-screen state transitions and vibration calls. The system blur and physical feel of the motor need a device check.

## Offline build

If you already have the Android SDK, JDK 17, the Kotlin 2.1.21 compiler and `zip`, you can build a test APK without downloading Gradle dependencies. Set `ANDROID_HOME` and `KOTLIN_HOME` to your local installations and run the script from the project root.

```sh
bash tools/assemble-local.sh
```

The script writes `build/JISR_Edge_Arc.apk` and keeps the test key in your Android user directory. Keep signing keys out of Git. Switching to a build signed with a different key requires uninstalling the old one first, which clears its settings.
