import SwiftUI
import WidgetKit

// The same JISR cat as the Android launcher mark.
struct CatMark: View {
    var body: some View {
        Canvas { context, size in
            let unit = min(size.width, size.height) / 40
            context.scaleBy(x: unit, y: unit)
            context.translateBy(x: 5, y: 7)
            var cat = Path()
            cat.move(to: CGPoint(x: 5, y: 20))
            cat.addQuadCurve(to: CGPoint(x: 3, y: 10), control: CGPoint(x: 0, y: 18))
            cat.move(to: CGPoint(x: 8, y: 11))
            for point in [CGPoint(x: 7, y: 2), CGPoint(x: 14, y: 7), CGPoint(x: 19, y: 7),
                          CGPoint(x: 26, y: 2), CGPoint(x: 25, y: 16)] {
                cat.addLine(to: point)
            }
            cat.addQuadCurve(to: CGPoint(x: 15, y: 24), control: CGPoint(x: 25, y: 24))
            cat.addQuadCurve(to: CGPoint(x: 7, y: 17), control: CGPoint(x: 7, y: 24))
            cat.closeSubpath()
            context.stroke(cat, with: .foreground,
                           style: StrokeStyle(lineWidth: 1.4, lineCap: .round, lineJoin: .round))
            for x in [11, 19] {
                context.fill(Path(ellipseIn: CGRect(x: CGFloat(x), y: 12, width: 2, height: 2)), with: .foreground)
            }
        }
        .accessibilityHidden(true)
    }
}

struct PinBadge: View {
    let pin: ArcPin
    let size: CGFloat

    var body: some View {
        ZStack {
            if pin.isFolder {
                RoundedRectangle(cornerRadius: size * 0.31, style: .continuous)
                    .fill(.white.opacity(0.9))
                ForEach(Array(pin.children.prefix(4).enumerated()), id: \.element.id) { i, item in
                    glyph(item, side: size * 0.36)
                        .offset(x: (i % 2 == 0 ? -0.2 : 0.2) * size, y: (i < 2 ? -0.2 : 0.2) * size)
                }
            } else {
                glyph(pin, side: size)
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }

    private func glyph(_ item: ArcPin, side: CGFloat) -> some View {
        RoundedRectangle(cornerRadius: side * 0.31, style: .continuous)
            .fill(color(item.symbol).gradient)
            .overlay {
                Image(systemName: item.symbol).font(.system(size: side * 0.45, weight: .semibold))
                    .foregroundStyle(.white).widgetAccentable()
            }
            .frame(width: side, height: side)
    }

    private func color(_ symbol: String) -> Color {
        switch symbol {
        case "message.fill", "headphones": return Color(red: 0.04, green: 0.61, blue: 0.44)
        case "music.note", "play.rectangle.fill", "envelope.open.fill": return .pink
        case "map.fill", "doc.text.fill": return Color(red: 0.89, green: 0.49, blue: 0.14)
        case "square.stack.3d.up.fill", "camera.fill": return .indigo
        case "envelope.fill", "calendar": return .blue
        case "photo.fill", "externaldrive.fill": return .teal
        default: return Color(red: 0.21, green: 0.42, blue: 0.40)
        }
    }
}
