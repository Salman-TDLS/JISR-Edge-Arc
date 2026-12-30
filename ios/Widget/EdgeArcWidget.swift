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
            WidgetFace(layout: entry.layout)
        }
        .configurationDisplayName("Edge Arc")
        .description("Open your arc with one tap or pick a shortcut right from the Home Screen.")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
        .contentMarginsDisabled()
    }
}

// Use the same quadratic for drawing the track and placing the tap targets on it.
private struct Track {
    let start: CGPoint
    let control: CGPoint
    let end: CGPoint

    func point(_ index: Int, of count: Int) -> CGPoint {
        let t = count > 1 ? CGFloat(index) / CGFloat(count - 1) : 0.5
        let s = 1 - t
        return CGPoint(x: s*s*start.x + 2*s*t*control.x + t*t*end.x,
                       y: s*s*start.y + 2*s*t*control.y + t*t*end.y)
    }

    func line(width: CGFloat) -> some View {
        let path = Path { p in
            p.move(to: start)
            p.addQuadCurve(to: end, control: control)
        }
        return ZStack {
            path.stroke(style: StrokeStyle(lineWidth: width, lineCap: .round)).opacity(0.075)
            path.stroke(lineWidth: 1.2).opacity(0.34)
        }
        .accessibilityHidden(true)
    }
}

private struct WidgetFace: View {
    let layout: ArcLayout?
    @Environment(\.widgetFamily) private var family
    @Environment(\.colorScheme) private var scheme

    private var ink: Color {
        scheme == .dark ? Color(red: 0.91, green: 0.95, blue: 0.9)
                        : Color(red: 0.16, green: 0.24, blue: 0.2)
    }

    private var empty: Bool { layout?.pins.isEmpty == true }

    var body: some View {
        GeometryReader { proxy in
            ZStack {
                if let layout, !layout.pins.isEmpty, family != .systemSmall {
                    if family == .systemLarge {
                        vertical(layout, proxy.size)
                    } else {
                        horizontal(layout, proxy.size)
                    }
                } else {
                    launcher
                }
                // Only the inward corners of the tab are visible.
                Capsule()
                    .fill(scheme == .dark ? Color.gray : Color(white: 0.28))
                    .frame(width: 8, height: min(60, proxy.size.height * 0.32))
                    .position(x: layout?.left == true ? 0 : proxy.size.width, y: proxy.size.height / 2)
                    .accessibilityHidden(true)
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
            .clipped()
        }
        .environment(\.layoutDirection, .leftToRight) // The chosen edge is physical.
        .foregroundStyle(ink)
        .tint(ink)
        .widgetURL(empty ? ArcRoute.manageURL : ArcRoute.openURL)
        .containerBackground(for: .widget) {
            scheme == .dark ? Color(red: 0.09, green: 0.15, blue: 0.13)
                            : Color(red: 0.97, green: 0.96, blue: 0.92)
        }
    }

    private var mark: some View {
        CatMark().foregroundStyle(ink)
            .widgetAccentable()
            .accessibilityHidden(true)
    }

    private var launcher: some View {
        VStack(spacing: 8) {
            mark.frame(width: 36, height: 36)
            Text("Edge Arc").font(.system(size: 18, weight: .semibold))
            HStack(spacing: 4) {
                Text(empty ? "Add shortcuts" : "Open arc")
                Image(systemName: "chevron.right").font(.system(size: 10, weight: .bold))
            }
            .font(.system(size: 12, weight: .medium))
            .padding(.horizontal, 10).padding(.vertical, 6)
            .background(ink.opacity(0.09), in: Capsule())
        }
        .accessibilityElement(children: .combine)
    }

    private var brand: some View {
        HStack(spacing: 6) {
            mark.frame(width: 21, height: 21)
            Text("Edge Arc").font(.system(size: 16, weight: .semibold))
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("Open Edge Arc")
    }

    private var settings: some View {
        Link(destination: ArcRoute.manageURL) {
            Image(systemName: "gearshape")
                .font(.system(size: 18, weight: .medium))
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("Manage shortcuts")
    }

    private func name(_ pin: ArcPin, size: CGFloat) -> some View {
        Text(verbatim: pin.title)
            .font(.system(size: size, weight: .medium))
            .lineLimit(1).minimumScaleFactor(0.83)
            .privacySensitive()
    }

    // Even on a 284 by 132 pt widget, six targets have 44 pt of space each.
    private func horizontal(_ layout: ArcLayout, _ size: CGSize) -> some View {
        let pins = layout.pins
        let icon = min(42, size.height * 0.25)
        let top = 52 + icon / 2
        let drop = max(0, size.height - top - icon / 2 - (layout.showNames ? 31 : 17))
        let track = Track(start: CGPoint(x: 32, y: top),
                          control: CGPoint(x: size.width / 2, y: top + 2 * drop),
                          end: CGPoint(x: size.width - 32, y: top))
        let cell = min(60, (size.width - 64) / CGFloat(max(1, pins.count - 1)))
        return ZStack {
            HStack {
                brand
                Spacer()
                settings
            }
            .padding(.leading, 17).padding(.trailing, 8)
            .frame(height: 44)
            .position(x: size.width / 2, y: 24)
            track.line(width: icon + 8)
            ForEach(pins.indices, id: \.self) { index in
                let pin = pins[index]
                let point = track.point(index, of: pins.count)
                Link(destination: ArcRoute.url(for: pin.id)) {
                    VStack(spacing: 4) {
                        PinBadge(pin: pin, size: icon)
                        if layout.showNames {
                            name(pin, size: 11).frame(height: 14)
                        }
                    }
                    .frame(width: cell, height: icon + (layout.showNames ? 22 : 12))
                    .contentShape(Rectangle())
                }
                .accessibilityLabel(Text(verbatim: pin.title))
                .position(x: point.x, y: point.y + (layout.showNames ? 9 : 0))
            }
        }
    }

    private func vertical(_ layout: ArcLayout, _ size: CGSize) -> some View {
        let pins = layout.pins
        let left = layout.left
        let row = min(52, (size.height - 68) / 5)
        let icon = min(44, row - 6)
        let x: CGFloat = left ? 48 : size.width - 48
        let bend = size.width * (left ? 0.52 : -0.52)
        let track = Track(start: CGPoint(x: x, y: 34),
                          control: CGPoint(x: x + bend, y: size.height / 2),
                          end: CGPoint(x: x, y: size.height - 34))
        return ZStack {
            brand.position(x: left ? size.width - 68 : 68, y: 34)
            settings.position(x: left ? size.width - 34 : 34, y: size.height - 34)
            track.line(width: icon + 12)
            ForEach(pins.indices, id: \.self) { index in
                let pin = pins[index]
                let point = track.point(index, of: pins.count)
                let inset: CGFloat = point.y < 65 ? 124 : 60
                let room = (left ? size.width - point.x : point.x) - inset - icon / 2
                let extra = layout.showNames ? max(0, min(136, room)) : 0
                Link(destination: ArcRoute.url(for: pin.id)) {
                    HStack(spacing: 8) {
                        if left { PinBadge(pin: pin, size: icon) }
                        if layout.showNames { name(pin, size: 14) }
                        if !left { PinBadge(pin: pin, size: icon) }
                    }
                    .frame(width: max(44, icon + extra), height: row, alignment: layout.showNames ? (left ? .leading : .trailing) : .center)
                    .contentShape(Rectangle())
                }
                .accessibilityLabel(Text(verbatim: pin.title))
                .position(x: point.x + (left ? extra : -extra) / 2, y: point.y)
            }
        }
    }
}
