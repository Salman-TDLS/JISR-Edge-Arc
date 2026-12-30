# JISR Edge Arc

## [↓ Download the Android APK](https://github.com/Salman-TDLS/JISR-Edge-Arc/raw/refs/heads/main/downloads/JISR_Edge_Arc.apk)

Android 12 or newer · Test version 0.5.0

I wanted to switch apps with one thumb without going back to the home screen. Edge Arc puts six shortcuts along a curve that opens from either side of the phone.

Swipe in from the white handle, slide to an app, and lift your thumb to open it. A short swipe leaves the arc open if you'd rather tap. You can start a little above, below or beside the white line.

## Screenshots

<table>
  <tr>
    <th width="33%" align="center">Pinned apps</th>
    <th width="33%" align="center">All apps</th>
    <th width="33%" align="center">Quick settings</th>
  </tr>
  <tr>
    <td align="center"><a href="docs/screenshots/arc.png"><img src="docs/screenshots/arc.png" width="240" alt="Six shortcuts on the right edge"></a></td>
    <td align="center"><a href="docs/screenshots/all-apps.png"><img src="docs/screenshots/all-apps.png" width="240" alt="An open folder with both scroll arrows visible"></a></td>
    <td align="center"><a href="docs/screenshots/quick-settings.png"><img src="docs/screenshots/quick-settings.png" width="240" alt="Quick settings over the opaque green background"></a></td>
  </tr>
  <tr>
    <th align="center">First launch</th>
    <th align="center">Manage apps</th>
    <th align="center">Appearance</th>
  </tr>
  <tr>
    <td align="center"><a href="docs/screenshots/welcome.png"><img src="docs/screenshots/welcome.png" width="240" alt="The three gestures shown on first launch"></a></td>
    <td align="center"><a href="docs/screenshots/manage-apps.png"><img src="docs/screenshots/manage-apps.png" width="240" alt="Six pins and a searchable app list"></a></td>
    <td align="center"><a href="docs/screenshots/settings.png"><img src="docs/screenshots/settings.png" width="240" alt="The arc preview beside the three Appearance switches"></a></td>
  </tr>
</table>

These Android 15 screens were rendered with Robolectric using sample apps. The top row shows the background you’ll see when Android turns off blur.

## First use

Open **JISR Edge Arc**, tap **Enable Edge Arc**, and allow **Display over other apps**. In **Manage apps**, pick up to six shortcuts. You can use one slot for **All apps**.

Drag the handle up or down until it sits where your thumb naturally rests. Hold the handle and tap **Handle side** to switch between **Left** and **Right**. The same switch is in [settings](docs/screenshots/settings.png).

If you already have an earlier build from this page, open the APK and tap **Update**. Your shortcuts and settings carry over.

## Folders

In **Manage apps**, tap **New folder**, name it, and select apps in the order you want them to appear. Tap **Save** to pin it. If all six slots are full, tap the shortcut you want to replace.

Edge Arc can suggest **Google**, **Ad blockers** and **Social media** when it finds matching apps. Tap **+** to pin a suggestion or **Edit** to change its name and contents. Once you save an edit, you control which apps belong to that folder.

These folders live in Edge Arc. They don’t sync with Samsung One UI Home. Removing a folder from the arc leaves it in **Manage apps**, where you can pin it again.

## Keep the handle available

- Turn on **Start after restart** to bring the handle back after you restart and unlock your phone. If you turn off Edge Arc or press **Stop**, it stays off.
- If your phone keeps closing the panel, tap **Battery settings**. You can allow background activity there. Some phones delay startup when battery use is restricted.

## Banking apps

**Hide in banking apps** is on by default. If you open a recognized banking app from the arc, the handle disappears immediately.

Allow **Usage Access** if you also want Edge Arc to detect banking apps you open elsewhere and bring the handle back when you leave. Without that permission, reopen Edge Arc to bring the handle back after a banking shortcut.

Detection uses known banking and payment apps, including BenefitPay, NBB and BBK, plus names in several languages. It can be delayed or miss an app. Android can also block overlays on protected screens.

## A few useful gestures

- **Hold the handle** to open quick settings. With touch feedback on, you’ll feel a light tick when the arc opens and a slightly stronger one when you hold the handle. Switch between Swipe and Tap, hide the labels, or change the shape of the folder's close button. Tap outside to dismiss.
- **Open a folder** and drag up or down to scroll. The little triangles work as buttons too. Each disappears when you reach that end of the list.
- **Drag a shortcut** up or down. The other icons slide out of the way as you move. Lift your thumb when the gap is where you want it.
- **Unpin a shortcut** by dragging it to within about 2 cm of the bin. Once the lid opens and the icon floats above it, let go. You can pull away to cancel or tap **Undo** afterward. The app stays installed.

**All apps** always shows the apps you can launch in your current Android profile.

## What you’ll see on your phone

Edge Arc asks Android to blur the app behind the panel. If your phone doesn’t support blur or turns it off to save power, a soft green background covers the screen behind the shortcuts. Edge Arc never takes a screenshot.

The **Stop** button comes with the service notification. On Android 13 and newer, your phone may ask once for permission to show notifications. You can still use Edge Arc if you decline. To change your choice later, open the app’s notification settings on your phone.

## Privacy

Your shortcuts, folders and preferences stay on the phone. Edge Arc uses the vibration permission for touch feedback. With Usage Access, Edge Arc checks which app is open while the handle is enabled and the screen is unlocked. It never saves or sends your app activity. Edge Arc works offline and requests no internet or accessibility access. A foreground service keeps the handle available. You can turn it off in the app at any time.

[Build instructions and device tests](docs/development.md)
