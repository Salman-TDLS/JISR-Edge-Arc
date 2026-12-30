import Foundation

/// A Foundation-only test executable. No device, App Group or signing identity required.
@main
struct ArcChecks {
    static func main() throws {
        checkLayouts()
        checkLinks()
        try checkPersistence()
        checkScrolling()
        checkGeometry()
        print("Edge Arc checks passed: layouts, links, storage, widget privacy, scrolling and geometry.")
    }

    private static func folder(_ count: Int) -> ArcPin {
        let items = (0..<count).map { index in
            ArcPin(title: "App \(index)", symbol: "link", destination: "https://example.com/\(index)")
        }
        return ArcPin(title: "Folder", symbol: "folder.fill", destination: "", children: items)
    }

    private static func checkLayouts() {
        let sample = ArcLayout.sample
        precondition(sample.isValid && sample.pins.count == 6)
        precondition(sample.pins.contains { $0.isFolder && $0.children.count > 6 })
        precondition(ArcPin.catalog.allSatisfy { ArcLayout(pins: [$0]).isValid })
        precondition(ArcLayout(pins: []).isValid)
        precondition(!ArcLayout(pins: sample.pins + [folder(1)]).isValid)
        for count in [0, 1, 6, 20, 21] {
            precondition(ArcLayout(pins: [folder(count)]).isValid == (1...20).contains(count))
        }

        var group = folder(2)
        let item = group.children[0]
        precondition(!ArcLayout(pins: [group, item]).isValid)
        precondition(!ArcLayout(pins: [item, item]).isValid)
        group.children[1] = folder(1)
        precondition(!ArcLayout(pins: [group]).isValid)
        group = folder(1)
        group.destination = "https://example.org"
        precondition(!ArcLayout(pins: [group]).isValid)
        var blank = item
        blank.title = " \n "
        precondition(!ArcLayout(pins: [blank]).isValid)
    }

    private static func checkLinks() {
        let id = UUID()
        precondition(ArcRoute(ArcRoute.openURL) == .open)
        precondition(ArcRoute(ArcRoute.manageURL) == .manage)
        precondition(ArcRoute(ArcRoute.url(for: id)) == .pin(id))
        let target = ArcRoute.url(for: id).absoluteString
        for bad in ["jisredgearc://arc/not-a-pin", "jisredgearc://manage/\(id)",
                    "https://example.org/\(id)", target + "?url=sms:", target + "#fragment"] {
            precondition(ArcRoute(URL(string: bad)!) == nil)
        }
        for bad in ["relative", "https://", "http://example.org", "https://user:pass@example.org",
                    "file:///private", "JaVaScRiPt:alert(1)", "data:text/plain,test", "prefs:root",
                    "https://example.org/a b", "https://example.org/\n", target,
                    "https://example.org/" + String(repeating: "a", count: 4096)] {
            precondition(ArcLink.validURL(bad) == nil)
        }
        precondition(ArcLink.validURL("myapp://show/42") != nil)
        let name = "مسار + C++ & 50% #1? ✅"
        let url = ArcLink.shortcutURL("  \(name)\n")!
        precondition(ArcLink.validURL(url.absoluteString) == url)
        precondition(url.absoluteString.contains("%2B") && url.absoluteString.contains("%26"))
        precondition(ArcLink.shortcutName(url.absoluteString) == name)
        precondition(ArcLink.shortcutName(url.absoluteString + "&input=text") == nil)
        precondition(ArcLink.shortcutURL("  \n ") == nil)
    }

    private static func checkPersistence() throws {
        let files = FileManager.default
        let root = files.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? files.removeItem(at: root) }
        let widget = root.appendingPathComponent("widget.json")
        let store = ArcStore(local: root.appendingPathComponent("app/layout.json"), shared: widget)
        let initial = try store.load()
        precondition(initial.isValid && initial.pins.count == 6)

        var group = folder(20)
        group.children[0].destination = "https://example.com/?key=private-token"
        let action = ArcPin(title: "Morning", symbol: "sun.max",
                            destination: ArcLink.shortcutURL("private-action")!.absoluteString)
        var layout = ArcLayout(pins: [action, group])
        let changed = try store.save(layout)
        let repeated = try store.save(layout)
        precondition(changed && !repeated)
        let data = try Data(contentsOf: widget)
        let snapshot = try JSONDecoder().decode(ArcLayout.self, from: data)
        precondition(snapshot.pins.map(\.id) == layout.pins.map(\.id))
        precondition(snapshot.pins[1].isFolder && !snapshot.pins[0].isFolder)
        precondition(snapshot.pins[1].children.map(\.id) == group.children.prefix(4).map(\.id))
        let json = String(decoding: data, as: UTF8.self)
        precondition(!json.contains("private-token") && !json.contains("private-action"))

        // A widget tap must still identify the same pin after reordering, never a replacement.
        let oldURL = ArcRoute.url(for: action.id)
        layout.pins.reverse()
        layout.left = true
        layout.showNames = false
        layout.circleClose = false
        let updated = try store.save(layout)
        let loaded = try store.load()
        precondition(updated && loaded == layout)
        guard case let .pin(id) = ArcRoute(oldURL) else { preconditionFailure("Lost pin route") }
        precondition(loaded.pins.first { $0.id == id } == action)
        layout.pins[1] = ArcPin.catalog[0]
        try store.save(layout)
        let replacement = try store.load()
        precondition(!replacement.pins.contains { $0.id == id })

        let invalid = ArcLayout(pins: [group, group])
        do {
            try store.save(invalid)
            preconditionFailure("Invalid edit was accepted")
        } catch {}
        let unchanged = try store.load()
        precondition(unchanged == replacement)
        try JSONEncoder().encode(invalid).write(to: store.local)
        do {
            _ = try store.load()
            preconditionFailure("Invalid saved layout was accepted")
        } catch {}

        let localOnly = ArcStore(local: store.local, shared: nil)
        let refreshed = try localOnly.save(initial)
        let restored = try localOnly.load()
        precondition(!refreshed && restored == initial)
    }

    private static func checkScrolling() {
        for count in 0...20 {
            let end = max(0, count - 6)
            precondition(ArcGeometry.offset(0, moving: -6, count: count) == 0)
            precondition(ArcGeometry.offset(0, moving: 100, count: count) == end)
            precondition(ArcGeometry.offset(end, moving: 1, count: count) == end)
            var offset = 0
            for step in 1...20 {
                offset = ArcGeometry.offset(offset, moving: 1, count: count)
                precondition(offset == min(step, end))
            }
            for _ in 0..<end { offset = ArcGeometry.offset(offset, moving: -1, count: count) }
            precondition(offset == 0)
        }
    }

    private static func checkGeometry() {
        for size in [CGSize(width: 320, height: 500), CGSize(width: 390, height: 760),
                     CGSize(width: 430, height: 850)] {
            let left = ArcGeometry(size: size, left: true)
            let right = ArcGeometry(size: size, left: false)
            func mirrored(_ a: CGPoint, _ b: CGPoint) {
                precondition(abs(a.x + b.x - size.width) < 0.001 && a.y == b.y)
                precondition(CGRect(origin: .zero, size: size).contains(a))
                precondition(CGRect(origin: .zero, size: size).contains(b))
            }
            for count in 1...6 {
                for i in 0..<count {
                    let a = left.center(i, count: count)
                    let b = right.center(i, count: count)
                    mirrored(a, b)
                    precondition(left.nearest(a, count: count) == i && right.nearest(b, count: count) == i)
                    let outer = left.center(i, count: count, outer: true)
                    mirrored(outer, right.center(i, count: count, outer: true))
                    precondition(outer.x - a.x >= left.icon && outer.y == a.y)
                }
            }
            for before in [true, false] {
                let arrow = left.arrow(before: before)
                mirrored(arrow, right.arrow(before: before))
                let end = left.center(before ? 0 : 5, count: 6, outer: true)
                precondition(before ? arrow.y < end.y : arrow.y > end.y)
            }
            precondition(right.nearest(CGPoint(x: size.width + 1, y: size.height / 2), count: 1) == nil)
            precondition(left.nearest(.zero, count: 0) == nil)
        }
    }
}
