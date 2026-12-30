#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
swiftc -swift-version 5 Shared/{ArcModel,ArcStore,ArcGeometry}.swift Tests/ArcChecks.swift -o "$out/check"
"$out/check"
swiftc -frontend -parse -swift-version 5 App/*.swift Shared/*.swift
swiftc -frontend -parse -swift-version 5 Widget/*.swift Shared/*.swift
for file in App/Info.plist Widget/Info.plist Shared/EdgeArc.entitlements Shared/PrivacyInfo.xcprivacy; do
    plutil -lint -- "$file"
done
