# JISR Edge Arc

| Android 12+ · 0.8.0 | iPhone · iOS 17+ · 0.1.0 |
| --- | --- |
| **[Download Android APK](https://github.com/Salman-TDLS/JISR-Edge-Arc/raw/refs/heads/main/downloads/JISR_Edge_Arc.apk)** | **[Download iOS Xcode project](https://github.com/Salman-TDLS/JISR-Edge-Arc/raw/refs/heads/main/downloads/JISR_Edge_Arc_Xcode.zip)** |
| Open the APK and tap **Install**. This test build needs a fresh install. | Open on a Mac. iPhone installation requires Apple signing. |

I wanted to put my six most-used shortcuts within reach of one thumb. On Android, I pull them out from the side of the screen. On iPhone, I tap a Home Screen widget.

## iPhone

The small widget opens the arc. Medium and large widgets let you tap a shortcut directly. Tapping a folder opens a second arc inside the app. Swipe up or down to see more shortcuts, then tap the X to go back.

**The iPhone build is for testing.** This ZIP contains the app and widget source. It won’t install from Safari. The [iPhone setup guide](docs/iphone.md) covers running it in Xcode, signing it for your phone and adding the widget. There’s no TestFlight invite yet.

## Android

Swipe in from the slate gray tab at the edge of your screen, slide to an app, and lift your thumb to open it. A short swipe leaves the arc open if you'd rather tap. The touch area extends above, below and beside the tab, so you don’t have to hit it exactly.

### Screenshots

<table>
  <tr>
    <th width="33%" align="center">Pinned apps</th>
    <th width="33%" align="center">All apps</th>
    <th width="33%" align="center">Handle settings</th>
  </tr>
  <tr>
    <td align="center"><a href="docs/screenshots/arc.png"><img src="docs/screenshots/arc.png" width="240" alt="Six shortcuts on the right edge"></a></td>
    <td align="center"><a href="docs/screenshots/all-apps.png"><img src="docs/screenshots/all-apps.png" width="240" alt="An open folder with both scroll arrows visible"></a></td>
    <td align="center"><a href="docs/screenshots/quick-settings.png"><img src="docs/screenshots/quick-settings.png" width="240" alt="Settings opened by holding the handle"></a></td>
  </tr>
  <tr>
    <th align="center">First launch</th>
    <th align="center">Manage apps</th>
    <th align="center">App settings</th>
  </tr>
  <tr>
    <td align="center"><a href="docs/screenshots/welcome.png"><img src="docs/screenshots/welcome.png" width="240" alt="The three gestures shown on first launch"></a></td>
    <td align="center"><a href="docs/screenshots/manage-apps.png"><img src="docs/screenshots/manage-apps.png" width="240" alt="Six pins and a searchable app list"></a></td>
    <td align="center"><a href="docs/screenshots/settings.png"><img src="docs/screenshots/settings.png" width="240" alt="Appearance preview and background blur slider"></a></td>
  </tr>
</table>

These Android 15 screens were rendered with Robolectric using sample apps. The top row shows the overlay on a sample wallpaper with system blur turned off.

### First use

Open **JISR Edge Arc**, tap **Enable Edge Arc**, and allow **Display over other apps**. In **Manage apps**, pick up to six shortcuts. You can use one slot for **All apps**.

Drag the handle up or down until it sits where your thumb naturally rests. Hold the handle and tap **Handle side** to switch between **Left** and **Right**. The same switch is in [settings](docs/screenshots/settings.png).

The tab stretches as you pull. It slides out of sight while you search in Edge Arc or type with the on-screen keyboard, then slides back when you finish.

**Coming from 0.7.2 or earlier?** This test APK uses a different signing key. Android requires you to uninstall the old Edge Arc first, which clears its settings, pins and folders. Make a note of those before switching.

### Add Edge Arc to Quick Settings

Open the app, tap **Add to Quick Settings** under **Manage apps**, then confirm **Add**. On Android 12, open the Quick Settings panel, tap the pencil or **Edit** and drag **Edge Arc** into place.

Tap the tile to turn the handle on or off. Hold the tile to open settings. Removing the tile leaves the handle as you set it.

### Folders

In **Manage apps**, tap **New folder**, name it, and select apps in the order you want them to appear. Tap **Save** to pin it. If all six slots are full, tap the shortcut you want to replace.

Edge Arc can suggest **Google**, **Ad blockers** and **Social media** when it finds matching apps. Tap **+** to pin a suggestion or **Edit** to change its name and contents. Once you save an edit, you control which apps belong to that folder.

These folders live in Edge Arc. They don’t sync with Samsung One UI Home. Removing a folder from the arc leaves it in **Manage apps**, where you can pin it again.

### Keep the handle available

- Locking the screen hides the handle. After you unlock, it checks again until the lock screen clears. The usual keyboard and banking protections still apply.
- Turn on **Start after restart** to bring the handle back after you restart and unlock your phone. If you switch it off from the tile or the app, it stays off.
- If your phone keeps closing the panel, tap **Battery settings**. You can allow background activity there. Some phones delay startup when battery use is restricted.

### Banking apps

If you open your bank from the Home screen, **turn off the Edge Arc tile first**. Turn it back on when you’re done.

**Stop for banking apps** is on by default. If you tap a recognized banking app in the arc, Edge Arc removes its window and stops its service before opening the app. It stays off until you switch it back on. The list includes ila, BenefitPay, NBB and BBK.

Optional **Usage Access** lets Edge Arc stop when it detects a banking app opened elsewhere. Android reports that an app has already opened. Your bank may run its checks first, and some apps may go undetected.

If a bank still blocks access, open [Privacy](docs/screenshots/privacy.png) and tap **Stop and review overlay permission**. Turn off **Appear on top** for JISR Edge Arc in Android settings. Edge Arc doesn’t use an Accessibility service. Leave your Accessibility settings alone. If the warning continues, contact the bank.

### Background blur

In [Appearance](docs/screenshots/settings.png), drag **Background blur** from Off to 100%. Start at 50%. The small landscape previews the effect. Open the arc over an ordinary app to check how the real background looks.

Android controls whether apps can blur other windows. If blur is unavailable, Appearance shows a note and remembers your choice. Power saving can switch blur off. The panel leaves the background clear when blur is off. Edge Arc never takes a screenshot.

### A few useful gestures

- **Hold the handle** to open quick settings. With touch feedback on, you’ll feel a tick when the arc opens and a stronger one when you hold the handle. Switch between Swipe and Tap, hide the labels, or change the shape of the folder's close button. Tap outside to dismiss.
- **Open a folder** and drag up or down to scroll. The little triangles work as buttons too. Each disappears when you reach that end of the list. Tap the X or press Back to fold the apps back into the main arc.
- **Drag a shortcut** up or down. The other icons slide out of the way as you move. Lift your thumb when the gap is where you want it.
- **Unpin a shortcut** by dragging it to within about 2 cm of the bin. Once the lid opens and the icon floats above it, let go. You can pull away to cancel or tap **Undo** afterward. The app stays installed.

**All apps** always shows the apps you can launch in your current Android profile.

### What you’ll see on your phone

Edge Arc no longer asks for notification access. On Android 13 and newer the handle runs without a card in the notification drawer by default. Android can still list it under **Active apps**.

If you still see a card, open **Handle notification settings** under **Startup and battery** and turn off notifications for Edge Arc. This shortcut appears only when notifications are enabled, including on Android 12.

### Privacy

Your shortcuts, folders and preferences stay on the phone. Edge Arc uses the vibration permission for touch feedback. With Usage Access, Edge Arc checks which app is open while the handle is enabled and the screen is unlocked. It never saves or sends your app activity. Edge Arc works offline and requests no internet or accessibility access. A foreground service keeps the handle available. You can turn it off in the app at any time.

[Build instructions and device tests](docs/development.md)
