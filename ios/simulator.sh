#!/usr/bin/env bash
# A fresh Simulator only. No device signing assets, developer accounts or existing data.
set -euo pipefail
cd "$(dirname "$0")"
build="$PWD/build"
mkdir -p "$build/screens"
device="$(xcrun simctl list devices available -j | python3 -c '
import json,sys
devices = json.load(sys.stdin)["devices"]
print(next(d["udid"] for runtime in reversed(sorted(devices)) if "iOS" in runtime
           for d in devices[runtime] if d["name"].startswith("iPhone") and d["isAvailable"]))')"
# Clone the selected device so this check never uses or replaces a personal install.
device="$(xcrun simctl clone "$device" "Edge Arc test $$")"
trap 'xcrun simctl shutdown "$device" || true; xcrun simctl delete "$device" || true' EXIT
xcrun simctl erase "$device"
xcrun simctl boot "$device"
xcodebuild -quiet -project EdgeArc.xcodeproj -scheme EdgeArc -configuration Debug \
    -destination "platform=iOS Simulator,id=$device" -derivedDataPath "$build" build
app="$build/Build/Products/Debug-iphonesimulator/EdgeArc.app"
test -x "$app/PlugIns/EdgeArcWidget.appex/EdgeArcWidget"
bundle="$(plutil -extract CFBundleIdentifier raw -o - "$app/Info.plist")"
xcrun simctl bootstatus "$device" -b
xcrun simctl install "$device" "$app"
xcrun simctl launch "$device" "$bundle"
sleep 5
xcrun simctl io "$device" screenshot "$build/screens/arc.png"
sandbox="$(xcrun simctl get_app_container "$device" "$bundle" data)"
folder=$(python3 - "$sandbox/Library/Application Support/layout.json" <<'PY'
import json,sys
pins = json.load(open(sys.argv[1]))["pins"]
assert len(pins) == 6
print(next(pin["id"] for pin in pins if len(pin["children"]) > 6))
PY
)
xcrun simctl openurl "$device" "jisredgearc://arc/$folder"
sleep 2
xcrun simctl io "$device" screenshot "$build/screens/folder.png"
xcrun simctl openurl "$device" "jisredgearc://manage"
sleep 2
xcrun simctl io "$device" screenshot "$build/screens/settings.png"
ditto -c -k --keepParent "$app" "$build/EdgeArc-Simulator.zip"
