# JISR Edge Arc

## [↓ Download the Android APK](https://github.com/Salman-TDLS/JISR-Edge-Arc/raw/refs/heads/main/downloads/JISR_Edge_Arc.apk)

Android 12 or newer · Test version 0.2.0

I wanted to switch apps with one thumb without going back to the home screen. Edge Arc puts six shortcuts along a curve that opens from either side of the phone.

Swipe in from the white handle, slide to an app, and lift your thumb to open it. A short swipe leaves the arc open if you'd rather tap.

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
    <td align="center"><a href="docs/screenshots/quick-settings.png"><img src="docs/screenshots/quick-settings.png" width="240" alt="Quick settings over the wallpaper"></a></td>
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

These are the Android 15 app screens rendered with Robolectric, using sample apps and wallpaper.

## First use

Open **JISR Edge Arc**, tap **Enable Edge Arc**, and allow **Display over other apps**. In **Manage apps**, pick up to six shortcuts. You can use one slot for **All apps**.

Drag the handle up or down until it sits where your thumb naturally rests. If another edge panel gets in the way, change **Handle side** in [settings](docs/screenshots/settings.png).

## Keep the handle available

- Turn on **Start after restart** to bring the handle back after you restart and unlock your phone. If you turn off Edge Arc or press **Stop**, it stays off.
- If your phone keeps closing the panel, tap **Battery settings**. You can allow background activity there. Some phones delay startup when battery use is restricted.

## Banking apps

**Hide in banking apps** is on by default. If you open a recognized banking app from the arc, the handle disappears immediately.

Allow **Usage Access** if you also want Edge Arc to detect banking apps you open elsewhere and bring the handle back when you leave. Without that permission, reopen Edge Arc to bring the handle back after a banking shortcut.

Detection uses known banking and payment apps, including BenefitPay, NBB and BBK, plus names in several languages. It can be delayed or miss an app. Android can also block overlays on protected screens.

## A few useful gestures

- **Hold the handle** to open quick settings. Switch between Swipe and Tap, hide the labels, or change the shape of the folder's close button. Tap outside to dismiss.
- **Open All apps** and drag up or down to scroll. The little triangles work as buttons too. Each disappears when you reach that end of the list.
- **Drag a shortcut** onto another slot to reorder it. Drop it in the bin to unpin it. The app stays installed, and you can undo the change.

All apps shows the apps you can launch in your current Android profile. Folders you made on your home screen stay in your launcher.

## Privacy

Your shortcuts and preferences stay on the phone. With Usage Access, Edge Arc checks which app is open while the handle is enabled and the screen is unlocked. It never saves or sends your app activity. Edge Arc works offline and requests no internet or accessibility access. A foreground service keeps the handle available. Turn it off in the app, or allow notifications to get a **Stop** button in the notification shade.

[Build instructions and device tests](docs/development.md)
