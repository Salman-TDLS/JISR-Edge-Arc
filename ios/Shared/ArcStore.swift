import Foundation

struct ArcStore {
    static let widgetKind = "JISREdgeArc"
    let local: URL
    let shared: URL?

    static var current: ArcStore {
        let manager = FileManager.default
        let documents = manager.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        var group: URL?
        #if os(iOS)
        if let id = Bundle.main.object(forInfoDictionaryKey: "ArcGroup") as? String, !id.isEmpty {
            group = manager.containerURL(forSecurityApplicationGroupIdentifier: id)
        }
        #endif
        return ArcStore(local: documents.appendingPathComponent("layout.json"),
                        shared: group?.appendingPathComponent("widget.json"))
    }

    func load() throws -> ArcLayout {
        if !FileManager.default.fileExists(atPath: local.path) { return .sample }
        let layout = try JSONDecoder().decode(ArcLayout.self, from: Data(contentsOf: local))
        guard layout.isValid else { throw CocoaError(.fileReadCorruptFile) }
        return layout
    }

    // The app owns all edits. WidgetKit reads only a small, atomic presentation snapshot.
    @discardableResult
    func save(_ layout: ArcLayout) throws -> Bool {
        guard layout.isValid else { throw CocoaError(.fileWriteUnknown) }
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        try FileManager.default.createDirectory(at: local.deletingLastPathComponent(),
                                                withIntermediateDirectories: true)
        try encoder.encode(layout).write(to: local, options: .atomic)
        guard let shared else { return false }
        let data = try encoder.encode(layout.widgetSnapshot)
        if (try? Data(contentsOf: shared)) == data { return false }
        try data.write(to: shared, options: .atomic)
        return true
    }

    static func widgetLayout() -> ArcLayout? {
        guard let file = current.shared, let data = try? Data(contentsOf: file) else { return nil }
        return try? JSONDecoder().decode(ArcLayout.self, from: data)
    }
}
