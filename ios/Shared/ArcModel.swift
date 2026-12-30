import Foundation

struct ArcPin: Identifiable, Equatable, Codable {
    var id: UUID
    var title: String
    var symbol: String
    var destination: String
    var children: [ArcPin]

    var isFolder: Bool { destination.isEmpty }

    init(id: UUID = UUID(), title: String, symbol: String, destination: String, children: [ArcPin] = []) {
        self.id = id
        self.title = title
        self.symbol = symbol
        self.destination = destination
        self.children = children
    }

    // Resolve universal links on the phone. If the app isn't installed, iOS can use the site.
    static var catalog: [ArcPin] {
        [
            .init(title: "Messages", symbol: "message.fill", destination: "sms:"),
            .init(title: "Maps", symbol: "map.fill", destination: "https://maps.apple.com/"),
            .init(title: "Mail", symbol: "envelope.fill", destination: "mailto:"),
            .init(title: "Music", symbol: "music.note", destination: "https://music.apple.com/"),
            .init(title: "Shortcuts", symbol: "square.stack.3d.up.fill", destination: "shortcuts://"),
            .init(title: "Search", symbol: "magnifyingglass", destination: "https://www.google.com/"),
            .init(title: "YouTube", symbol: "play.rectangle.fill", destination: "https://www.youtube.com/"),
            .init(title: "Drive", symbol: "externaldrive.fill", destination: "https://drive.google.com/"),
            .init(title: "Gmail", symbol: "envelope.open.fill", destination: "https://mail.google.com/"),
            .init(title: "Calendar", symbol: "calendar", destination: "https://calendar.google.com/"),
            .init(title: "Translate", symbol: "character.bubble.fill", destination: "https://translate.google.com/"),
            .init(title: "Photos", symbol: "photo.fill", destination: "https://photos.google.com/"),
            .init(title: "Docs", symbol: "doc.text.fill", destination: "https://docs.google.com/"),
            .init(title: "GitHub", symbol: "chevron.left.forwardslash.chevron.right", destination: "https://github.com/"),
            .init(title: "Spotify", symbol: "headphones", destination: "https://open.spotify.com/"),
            .init(title: "Instagram", symbol: "camera.fill", destination: "https://www.instagram.com/"),
            .init(title: "Reddit", symbol: "text.bubble.fill", destination: "https://www.reddit.com/"),
            .init(title: "LinkedIn", symbol: "briefcase.fill", destination: "https://www.linkedin.com/")
        ]
    }
}

struct ArcLayout: Equatable, Codable {
    var pins: [ArcPin]
    var left = false
    var showNames = true
    var circleClose = true

    static var sample: ArcLayout {
        let items = ArcPin.catalog
        let google = ArcPin(title: "Google", symbol: "folder.fill", destination: "",
                            children: Array(items[5...12]))
        return ArcLayout(pins: [items[0], items[4], google, items[3], items[1], items[2]])
    }

    var isValid: Bool {
        guard pins.count <= 6 else { return false }
        var seen = Set<UUID>()
        func check(_ pin: ArcPin, allowFolder: Bool) -> Bool {
            guard seen.insert(pin.id).inserted, !pin.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                  !pin.symbol.isEmpty else { return false }
            if pin.isFolder {
                return allowFolder && (1...20).contains(pin.children.count)
                    && pin.children.allSatisfy { check($0, allowFolder: false) }
            }
            return pin.children.isEmpty && ArcLink.validURL(pin.destination) != nil
        }
        return pins.allSatisfy { check($0, allowFolder: true) }
    }

    // Widgets need labels and previews, never user URLs or shortcut arguments.
    var widgetSnapshot: ArcLayout {
        var snapshot = self
        snapshot.pins = pins.map { source in
            var pin = source
            if !pin.isFolder { pin.destination = "hidden" }
            pin.children = pin.children.prefix(4).map {
                ArcPin(id: $0.id, title: $0.title, symbol: $0.symbol, destination: "hidden")
            }
            return pin
        }
        return snapshot
    }
}

enum ArcLink {
    static func validURL(_ candidate: String) -> URL? {
        guard candidate.utf8.count <= 4096, !candidate.contains(where: { $0.isWhitespace }),
              candidate.rangeOfCharacter(from: .controlCharacters) == nil,
              let parts = URLComponents(string: candidate), let scheme = parts.scheme?.lowercased(),
              !["http", "javascript", "data", "file", "blob", "about", "vbscript", "prefs",
                "app-prefs", "x-apple.systempreferences", ArcRoute.scheme].contains(scheme),
              parts.user == nil, parts.password == nil else { return nil }
        if scheme == "https", (parts.host ?? "").isEmpty { return nil }
        return parts.url
    }

    static func shortcutURL(_ name: String) -> URL? {
        let clean = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return nil }
        var parts = URLComponents()
        parts.scheme = "shortcuts"
        parts.host = "run-shortcut"
        parts.queryItems = [URLQueryItem(name: "name", value: clean)]
        // Some URL handlers treat a literal plus as a form-encoded space.
        parts.percentEncodedQuery = parts.percentEncodedQuery?.replacingOccurrences(of: "+", with: "%2B")
        return parts.url
    }

    static func shortcutName(_ destination: String) -> String? {
        guard let parts = URLComponents(string: destination), parts.scheme == "shortcuts",
              parts.host == "run-shortcut", parts.queryItems?.count == 1,
              parts.queryItems?.first?.name == "name" else { return nil }
        return parts.queryItems?.first?.value
    }
}

// A widget may request a current top-level pin by its opaque ID, never supply a target URL.
enum ArcRoute: Equatable {
    case open, manage, pin(UUID)

    static let scheme = "jisredgearc"
    static let openURL = URL(string: "jisredgearc://arc")!
    static let manageURL = URL(string: "jisredgearc://manage")!
    static func url(for id: UUID) -> URL { openURL.appendingPathComponent(id.uuidString) }

    init?(_ url: URL) {
        if url == Self.openURL { self = .open; return }
        if url == Self.manageURL { self = .manage; return }
        guard let id = UUID(uuidString: url.lastPathComponent),
              url == Self.url(for: id) else { return nil }
        self = .pin(id)
    }
}
