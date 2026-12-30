# Edge Arc for iPhone

The small widget opens the whole arc. The medium and large ones put individual shortcuts on the Home Screen. The medium widget curves across the screen. The large one follows the side you picked.

This first version is for iPhone running iOS 17 or later. The widget opens Edge Arc, which looks up the pin and hands it to iOS. You may see Edge Arc briefly before the destination opens. A folder opens inside Edge Arc. The handle and the background belong to that screen, so the handle never covers another app.

## Try it on a Mac

1. Open `EdgeArc.xcodeproj` from the iOS project folder in Xcode 16 or newer. Choose the **EdgeArc** scheme and an iPhone simulator.
2. Press **Run**. Open **Manage apps** to change the starter pins.
3. Go to the simulated Home Screen, touch and hold an empty area and choose **Edit → Add Widget** or **+**. Search for **Edge Arc**. Try the large widget first.

## Install on your own iPhone

The iPhone package is an IPA. An unsigned build needs a signing identity and provisioning profiles for both the app and its widget. For a first install, build from the iOS project folder in Xcode.

1. Sign in to your Apple developer account in Xcode. Use a team that supports [App Groups](https://developer.apple.com/documentation/xcode/configuring-app-groups).
2. Set a unique identifier in `Config.xcconfig`. The widget uses that identifier plus `.widget`. Both targets share the group named `group.` followed by your identifier.
3. Under **Signing & Capabilities**, choose the same team for **EdgeArc** and **EdgeArcWidget**. Leave automatic signing on. Register and select the same App Group on both targets.
4. Connect your iPhone, select it in Xcode and press **Run**. Enable Developer Mode if iOS asks. Open the app once, then add the widget as above.

For a [TestFlight](https://developer.apple.com/testflight/) invitation, the owner needs to sign and upload a build to App Store Connect. There is no public TestFlight link yet.

## What to try

- Tap the **Google** folder. The first six shortcuts appear on a second arc. Swipe up or use the triangle to see the rest, then tap the X in the folder’s place to go back.
- Tap the background to hide the panel. Tap the tab to reopen it, or pull it toward a shortcut and lift your thumb.
- In **Manage apps**, tap a pin to replace it, swipe to remove it or choose **Edit** to change the order. Add up to six pins. Each folder holds up to 20 shortcuts.
- Try switching sides and changing the folder close button. Return to the Home Screen and check the widget after iOS refreshes it.

## Open an app that isn’t listed

Make a shortcut in Apple’s **Shortcuts** app with the **Open App** action. Choose the app you want, save the shortcut and give it a name. In Edge Arc, edit a pin, choose **Shortcuts** and enter that exact name. You can also enter a trusted app link or HTTPS address. A web link may open in Safari.

The starter folder is an example. Edge Arc doesn’t read your installed app list or Home Screen folders. The app saves links and shortcut names locally. The widget reads an App Group file containing labels, symbols, IDs, layout settings and up to four preview icons per folder. It gets no destination URLs. There’s no account, analytics service or server. Links you open go to their usual destinations.

## Development

Run `bash check.sh` in the iOS project folder to exercise the Swift model, storage, route validation, folder limits and layout math. It also parses the app and extension and checks the property lists. On a Mac with Xcode and an installed iPhone simulator runtime, `bash simulator.sh` builds the app, installs it in a disposable simulator, opens a folder and the manager, and renders all three widget sizes from the shared snapshot. Look for the screenshots under `build/screens`.
