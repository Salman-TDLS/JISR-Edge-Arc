# JISR Edge Arc

I built Edge Arc so I could open my favorite apps with one thumb without going back to the Home screen. On Android, swipe in from either edge. On iPhone, tap a widget.

| Android 12+ &nbsp;·&nbsp; v1.0.0 | iPhone with iOS 17+ &nbsp;·&nbsp; v0.1.0 |
| --- | --- |
| **[Download the Android APK](https://github.com/Salman-TDLS/JISR-Edge-Arc/raw/refs/heads/main/downloads/JISR_Edge_Arc.apk)** · 2.69 MB | **[Download the iPhone Xcode project](https://github.com/Salman-TDLS/JISR-Edge-Arc/raw/refs/heads/main/downloads/JISR_Edge_Arc_Xcode.zip)** |
| Open the APK and tap **Install** or **Update**. | You’ll need a Mac and Xcode to [install the widget](docs/iphone.md). |

**Coming from Android v0.8.2, v0.8.3 or v0.8.4?** Install the APK over your existing copy to keep your pins, folders and settings. The app now appears as **JISR Edge Arc** and the Quick Settings tile as **Edge Arc**. If you have v0.8.1 or earlier, turn off the old handle first. Those versions install separately.

## Android at a glance

[Watch the arc open and scroll through a folder](docs/screenshots/motion.webp) · [See the welcome screen](docs/screenshots/welcome.png)

<table>
  <tr>
    <th width="33%">Pinned apps</th>
    <th width="33%">Inside All apps</th>
    <th width="33%">Hold the handle</th>
  </tr>
  <tr>
    <td align="center"><a href="docs/screenshots/arc.png"><img width="240" src="docs/screenshots/arc.png" alt="Six shortcuts along the right edge over a blurred Home screen"></a></td>
    <td align="center"><a href="docs/screenshots/all-apps.png"><img width="240" src="docs/screenshots/all-apps.png" alt="A second arc with six apps, two scroll arrows and an X in the folder’s place"></a></td>
    <td align="center"><a href="docs/screenshots/quick-settings.png"><img width="240" src="docs/screenshots/quick-settings.png" alt="Quick controls for the opening gesture, folder button, side, arc and labels"></a></td>
  </tr>
  <tr>
    <th>Manage apps</th>
    <th>Appearance</th>
    <th>Battery and privacy</th>
  </tr>
  <tr>
    <td align="center"><a href="docs/screenshots/manage-apps.png"><img width="240" src="docs/screenshots/manage-apps.png" alt="Six pinned shortcuts, folders and a searchable list of apps"></a></td>
    <td align="center"><a href="docs/screenshots/settings.png"><img width="240" src="docs/screenshots/settings.png" alt="Edge Arc settings with a preview beside the panel, line and app name switches"></a></td>
    <td align="center"><a href="docs/screenshots/privacy.png"><img width="240" src="docs/screenshots/privacy.png" alt="Startup, battery settings, Banking mode and optional Usage Access"></a></td>
  </tr>
</table>

These previews and the animation are illustrations of the v1.0.0 layout with sample apps. Icons and background blur vary by phone.

## Set up Edge Arc

1. Open **JISR Edge Arc** and tap **Enable Edge Arc**. Allow **Display over other apps**. Samsung calls this **Appear on top**.
2. In **Manage apps**, pin up to six apps or folders. Pin **All apps** if you want every app within reach.
3. Drag the gray handle up or down to a comfortable spot. Hold it to change **Handle side**, switch between **Swipe** and **Tap**, or hide the panel, line or app names.

Swipe in, slide to an icon and lift your thumb to launch it. A short swipe leaves the arc open so you can tap an icon. Tap outside to dismiss it.

On supported phones, the app underneath gradually blurs as the arc opens and comes back into focus as it closes. Edge Arc uses live window blur on Samsung and Android. Power saving or system settings can limit the effect. You don’t need to supply a wallpaper or grant screen recording access.

### Arrange your shortcuts

- **Move a shortcut** by dragging it along the arc. The other icons move aside as you go.
- **Remove a shortcut** by dragging it near the bin. Let go when the lid opens. You can tap **Undo**, and the app stays installed.
- **Make a folder** in **Manage apps → New folder**. Pick apps in the order you want, then tap **Save**. If the arc is full, choose which shortcut to replace.
- **Browse a folder** by swiping up or down or tapping the small triangles. Up to six apps appear at once. Tap the X to return to the main arc. Choose **Circle** or **Square** for the close button.

Edge Arc suggests folders such as Google, Ad blockers and Social media based on installed apps. You can edit these or create your own. Folders stay in Edge Arc and don’t sync with One UI Home. Unpinning a folder leaves it in **Manage apps**.

### Keep the handle handy

Tap **Add to Quick Settings** in the app. On Android 12, edit your Quick Settings panel and drag **Edge Arc** into place. Tap the tile to toggle the handle or hold it to open settings.

The handle hides while you type or lock the phone. Turn on **Start after restart** to bring it back after you restart and unlock. If your phone keeps stopping it, open **Battery settings** and allow background activity. Switching the handle off yourself keeps it off.

### Banking and privacy

**Banking mode** removes the overlay before opening a recognized banking app from the arc. Optional **Usage Access** lets Edge Arc detect a bank you open from Home and restore the handle when you leave. Detection from Home can take a moment. Without Usage Access, launching a bank from the arc leaves the handle off until you tap the tile or enable it again.

Some banks block apps with overlay permission even when the handle is hidden. If that happens, use **Privacy → Stop and review overlay permission** to turn off **Appear on top** for Edge Arc.

Your shortcuts and settings stay on your phone. Edge Arc checks the foreground app locally for Banking mode and never stores or sends your app history. It requests no internet access and uses no Accessibility service. Vibration provides touch feedback. A foreground service keeps the handle available. Android may show it under **Active apps** or in the notification shade. If a notification appears, look for **Handle notification settings** under **Startup and battery**.

## iPhone widget

The small widget opens the arc inside Edge Arc. The medium and large widgets also let you tap individual shortcuts. Tap a folder to open a second arc, swipe to scroll and tap the X to go back.

The iPhone download contains the app and widget source for testing. It requires Apple signing in Xcode. There’s no TestFlight build yet.

[iPhone setup](docs/iphone.md) · [Android build instructions and device tests](docs/development.md)
