import SwiftUI
import WidgetKit

private struct ArcEntry: TimelineEntry {
    let date = Date()
    let layout: ArcLayout?
}

private struct ArcProvider: TimelineProvider {
    func placeholder(in context: Context) -> ArcEntry {
        ArcEntry(layout: .sample)
    }

    func getSnapshot(in context: Context, completion: @escaping (ArcEntry) -> Void) {
        completion(context.isPreview ? placeholder(in: context) : ArcEntry(layout: ArcStore.widgetLayout()))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<ArcEntry>) -> Void) {
        // The app reloads this timeline after saving changes to the shared layout.
        completion(Timeline(entries: [ArcEntry(layout: ArcStore.widgetLayout())], policy: .never))
    }
}

@main
struct EdgeArcWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: ArcStore.widgetKind, provider: ArcProvider()) { entry in
            WidgetContainer(layout: entry.layout)
        }
        .configurationDisplayName("Edge Arc")
        .description("Open your arc with one tap or pick a shortcut right from the Home Screen.")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
        .contentMarginsDisabled()
    }
}

private struct WidgetContainer: View {
    @Environment(\.widgetFamily) private var family
    @Environment(\.colorScheme) private var scheme
    let layout: ArcLayout?

    var body: some View {
        WidgetFace(layout: layout, family: family)
            .widgetURL(layout?.pins.isEmpty == true ? ArcRoute.manageURL : ArcRoute.openURL)
            .containerBackground(for: .widget) { WidgetFace.paper(scheme) }
    }
}
