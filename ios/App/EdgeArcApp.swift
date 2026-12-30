import SwiftUI
import WidgetKit

@main
struct EdgeArcApp: App {
    var body: some Scene {
        WindowGroup { Launcher() }
    }
}

private struct Launcher: View {
    @Environment(\.openURL) private var openURL
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var layout = ArcLayout(pins: [])
    @State private var loaded = false
    @State private var editing = false
    @State private var expanded = true
    @State private var folder: UUID?
    @State private var offset = 0
    @State private var message: String?
    private let store = ArcStore.current

    var body: some View {
        ArcPanel(layout: layout, expanded: $expanded, folder: $folder, offset: $offset,
                 activate: activate, manage: manage)
            .sheet(isPresented: $editing) {
                ManageView(layout: $layout)
            }
            .onAppear { loadIfNeeded() }
            .onChange(of: layout) { _, value in
                if loaded { persist(value) }
            }
            .onOpenURL { url in
                guard let route = ArcRoute(url) else { return }
                loadIfNeeded()
                guard loaded else { return }
                editing = false
                expanded = true
                folder = nil
                offset = 0
                switch route {
                case .manage:
                    manage()
                case .open:
                    break
                case .pin(let id):
                    if let pin = layout.pins.first(where: { $0.id == id }) {
                        activate(pin)
                    } else {
                        WidgetCenter.shared.reloadTimelines(ofKind: ArcStore.widgetKind)
                        message = "That pin has been removed. Choose a shortcut from the arc."
                    }
                }
            }
            .alert("Edge Arc", isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } })) {
                Button("OK") { message = nil }
            } message: {
                Text(message ?? "")
            }
    }

    private func loadIfNeeded() {
        guard !loaded else { return }
        do {
            layout = try store.load()
            loaded = true
            persist(layout)
            #if DEBUG && targetEnvironment(simulator)
            if ProcessInfo.processInfo.arguments.contains("--render-widgets") {
                try renderWidgets()
            }
            #endif
        } catch {
            message = "Couldn’t read your shortcuts. Your saved file hasn’t been changed."
        }
    }

    private func persist(_ value: ArcLayout) {
        do {
            if try store.save(value) {
                WidgetCenter.shared.reloadTimelines(ofKind: ArcStore.widgetKind)
            }
        } catch {
            message = "Couldn’t save all changes. Check your available storage and reopen Edge Arc."
        }
    }

    private func manage() {
        guard loaded else { loadIfNeeded(); return }
        folder = nil
        offset = 0
        expanded = true
        editing = true
    }

    private func activate(_ pin: ArcPin) {
        if pin.isFolder {
            withAnimation(reduceMotion ? nil : .smooth(duration: 0.32)) {
                offset = 0
                folder = pin.id
            }
        } else if let url = ArcLink.validURL(pin.destination) {
            openURL(url) { accepted in
                if !accepted {
                    message = "Couldn’t open \(pin.title). Check the link or install the app, then try again."
                }
            }
        }
    }
}

#if DEBUG && targetEnvironment(simulator)
// Exercise the real shared widget view and the App Group read path in a fresh simulator.
// These images preview SwiftUI content, not the operating system's surrounding Home Screen.
@MainActor private func renderWidgets() throws {
    guard let layout = ArcStore.widgetLayout(), layout.pins.count == 6 else {
        throw CocoaError(.fileReadCorruptFile)
    }
    let output = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
    let sizes: [(String, WidgetFamily, CGFloat, CGFloat)] = [
        ("small", .systemSmall, 158, 158), ("medium", .systemMedium, 338, 158),
        ("large", .systemLarge, 338, 354)
    ]
    for (name, family, width, height) in sizes {
        let face = WidgetFace(layout: layout, family: family)
            .frame(width: width, height: height)
            .background(WidgetFace.paper(.light))
            .clipShape(RoundedRectangle(cornerRadius: 23, style: .continuous))
            .environment(\.colorScheme, .light)
        let renderer = ImageRenderer(content: face)
        renderer.scale = 3
        guard let png = renderer.uiImage?.pngData() else { throw CocoaError(.fileWriteUnknown) }
        try png.write(to: output.appendingPathComponent("widget-\(name).png"), options: .atomic)
    }
}
#endif
