import SwiftUI

struct ArcPanel: View {
    let layout: ArcLayout
    @Binding var expanded: Bool
    @Binding var folder: UUID?
    @Binding var offset: Int
    let activate: (ArcPin) -> Void
    let manage: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @GestureState private var drag: CGPoint?
    @State private var selection: UUID?

    private var active: ArcPin? { layout.pins.first { $0.id == folder } }
    private var visible: [ArcPin] { Array((active?.children ?? []).dropFirst(offset).prefix(6)) }
    private var animation: Animation? { reduceMotion ? nil : .smooth(duration: 0.32) }
    private var edge: Edge { layout.left ? .leading : .trailing }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                CatMark().frame(width: 36, height: 36)
                    .background(Color.white.opacity(0.14), in: RoundedRectangle(cornerRadius: 11))
                Text(active?.title ?? "Edge Arc").font(.title2.bold()).lineLimit(1)
                Spacer()
                Button(action: manage) {
                    Image(systemName: "gearshape").font(.title3).frame(width: 44, height: 44)
                }
                .accessibilityLabel("Manage apps")
            }
            .padding(.horizontal, 20)
            GeometryReader { proxy in
                let geometry = ArcGeometry(size: proxy.size, left: layout.left)
                ZStack {
                    Color.clear.contentShape(Rectangle()).onTapGesture { close() }
                    if layout.pins.isEmpty {
                        Button("Add shortcuts", systemImage: "plus.circle", action: manage)
                            .buttonStyle(.borderedProminent).tint(Color(white: 0.2))
                    } else {
                        if expanded {
                            mainTrack(geometry)
                                .transition(.move(edge: edge).combined(with: .opacity))
                            if let active {
                                folderTrack(active, geometry)
                                    .transition(.move(edge: edge).combined(with: .opacity))
                            }
                        }
                        handle(geometry)
                    }
                }
                .coordinateSpace(name: "arc")
                .simultaneousGesture(scroll(geometry), including: active == nil ? .subviews : .all)
            }
            footer.frame(height: 44).padding(.horizontal, 16)
        }
        .environment(\.layoutDirection, .leftToRight)
        .foregroundStyle(.white)
        .buttonStyle(.plain)
        .background(Landscape().ignoresSafeArea())
        .sensoryFeedback(.impact(weight: .light), trigger: expanded) { _, isOpen in isOpen }
        .sensoryFeedback(.selection, trigger: folder)
        .sensoryFeedback(.selection, trigger: offset)
        .sensoryFeedback(.selection, trigger: selection) { _, value in value != nil }
        .onChange(of: drag) { _, value in if value == nil { selection = nil } }
        .accessibilityAction(.escape) { close() }
    }

    @ViewBuilder private var footer: some View {
        if let active {
            Text("\(offset + 1)–\(offset + visible.count) of \(active.children.count)")
                .monospacedDigit().font(.subheadline.weight(.medium))
        } else if !layout.pins.isEmpty {
            Button(action: manage) {
                Label("Manage apps", systemImage: "slider.horizontal.3")
                    .font(.subheadline.weight(.semibold)).padding(.horizontal, 16)
                    .frame(height: 40).background(.white.opacity(0.12), in: Capsule())
            }
        }
    }

    private func close() {
        withAnimation(animation) {
            if folder != nil { folder = nil; offset = 0 }
            else if expanded { expanded = false }
        }
    }

    private func mainTrack(_ g: ArcGeometry) -> some View {
        ZStack {
            track(g, count: layout.pins.count, outer: false).opacity(active == nil ? 1 : 0.4)
            ForEach(Array(layout.pins.enumerated()), id: \.element.id) { index, pin in
                let point = g.center(index, count: layout.pins.count)
                if pin.id == folder {
                    Button(action: close) {
                        Image(systemName: "xmark").font(.title3.weight(.semibold))
                            .foregroundStyle(Color(red: 0.15, green: 0.32, blue: 0.25))
                            .frame(width: g.icon, height: g.icon)
                            .background(.white, in: RoundedRectangle(cornerRadius: g.icon * (layout.circleClose ? 0.5 : 0.3)))
                            .frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
                    }
                    .accessibilityLabel("Close folder")
                    .position(point)
                    .transition(.scale.combined(with: .opacity))
                } else {
                    pinButton(pin, point, g, showTitle: active == nil && layout.showNames)
                        .opacity(active == nil ? 1 : 0.32)
                        .disabled(active != nil)
                        .accessibilityHidden(active != nil)
                }
            }
        }
    }

    private func folderTrack(_ pin: ArcPin, _ g: ArcGeometry) -> some View {
        let children = visible
        return ZStack {
            track(g, count: children.count, outer: true)
            ForEach(Array(children.enumerated()), id: \.element.id) { index, child in
                pinButton(child, g.center(index, count: children.count, outer: true), g, showTitle: layout.showNames)
                    .transition(.scale(scale: 0.65).combined(with: .opacity))
            }
            if offset > 0 { arrow(before: true, g) }
            if offset + 6 < pin.children.count { arrow(before: false, g) }
        }
    }

    private func arrow(before: Bool, _ g: ArcGeometry) -> some View {
        Button { shift(before ? -1 : 1) } label: {
            Image(systemName: "triangle.fill").font(.system(size: 13))
                .rotationEffect(.degrees(before ? 0 : 180))
                .frame(width: 44, height: 44).contentShape(Rectangle())
        }
        .accessibilityLabel(before ? "Previous shortcut" : "Next shortcut")
        .position(g.arrow(before: before))
    }

    private func pinButton(_ pin: ArcPin, _ p: CGPoint, _ g: ArcGeometry, showTitle: Bool) -> some View {
        let space = (layout.left ? g.size.width - p.x : p.x) - g.icon / 2 - 12
        let extra = showTitle ? max(0, min(164, space)) : 0
        let icon = PinBadge(pin: pin, size: g.icon).scaleEffect(selection == pin.id ? 1.14 : 1)
        return Button { activate(pin) } label: {
            HStack(spacing: 9) {
                if layout.left { icon }
                if showTitle {
                    Text(verbatim: pin.title).font(.system(size: 16, weight: .semibold))
                        .lineLimit(1).minimumScaleFactor(0.75)
                        .shadow(color: .black.opacity(0.45), radius: 3, y: 1)
                }
                if !layout.left { icon }
            }
            .frame(width: max(44, g.icon + extra), height: max(44, g.icon),
                   alignment: showTitle ? (layout.left ? .leading : .trailing) : .center)
            .contentShape(Rectangle())
        }
        .accessibilityLabel(Text(verbatim: pin.title))
        .position(x: p.x + g.direction * extra / 2, y: p.y)
    }

    private func track(_ g: ArcGeometry, count: Int, outer: Bool) -> some View {
        let start = g.center(0, count: count, outer: outer)
        let end = g.center(count - 1, count: count, outer: outer)
        let middle = g.center(0, count: 1, outer: outer)
        let path = Path { p in
            p.move(to: start)
            p.addQuadCurve(to: end, control: CGPoint(x: 2 * middle.x - start.x, y: middle.y))
        }
        return ZStack {
            path.stroke(.white.opacity(0.11), style: StrokeStyle(lineWidth: g.icon + 17, lineCap: .round))
            path.stroke(.white.opacity(0.64), lineWidth: 1.3)
        }
        .allowsHitTesting(false)
    }

    private func shift(_ steps: Int) {
        guard let active else { return }
        withAnimation(reduceMotion ? nil : .smooth(duration: 0.22)) {
            offset = ArcGeometry.offset(offset, moving: steps, count: active.children.count)
        }
    }

    private func scroll(_ g: ArcGeometry) -> some Gesture {
        DragGesture(minimumDistance: 18).onEnded { event in
            let y = event.translation.height
            guard abs(y) > abs(event.translation.width), abs(y) >= 24 else { return }
            shift((y < 0 ? 1 : -1) * max(1, Int((abs(y) / g.spacing).rounded())))
        }
    }

    private func handle(_ g: ArcGeometry) -> some View {
        let left = layout.left
        return Capsule()
            .fill(Color(red: 0.26, green: 0.275, blue: 0.294))
            .frame(width: drag == nil ? 10 : 16, height: drag == nil ? 80 : 94)
            .offset(x: left ? -22 : 22)
            .frame(width: 44, height: 116)
            .contentShape(Rectangle())
            .animation(reduceMotion ? nil : .easeOut(duration: 0.14), value: drag == nil)
            .gesture(DragGesture(minimumDistance: 0, coordinateSpace: .named("arc"))
                .updating($drag) { event, state, _ in state = event.location }
                .onChanged { event in
                    guard folder == nil, event.translation.width * g.direction > 10 else { return }
                    if !expanded { withAnimation(animation) { expanded = true } }
                    selection = g.nearest(event.location, count: layout.pins.count).map { layout.pins[$0].id }
                }
                .onEnded { event in
                    defer { selection = nil }
                    if folder != nil { close(); return }
                    if event.translation.width * g.direction < 10 {
                        withAnimation(animation) { expanded.toggle() }
                    } else if let i = g.nearest(event.location, count: layout.pins.count) {
                        activate(layout.pins[i])
                    }
                })
            .accessibilityElement()
            .accessibilityLabel(expanded ? "Close arc" : "Open arc")
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { if expanded { close() } else { expanded = true } }
            .position(x: left ? 22 : g.size.width - 22, y: g.size.height / 2)
    }
}

private struct Landscape: View {
    var body: some View {
        ZStack {
            LinearGradient(colors: [Color(red: 0.15, green: 0.33, blue: 0.30),
                                    Color(red: 0.66, green: 0.55, blue: 0.39),
                                    Color(red: 0.10, green: 0.26, blue: 0.22)],
                           startPoint: .topLeading, endPoint: .bottomTrailing)
            GeometryReader { proxy in
                let size = proxy.size
                Circle().fill(Color(red: 0.98, green: 0.8, blue: 0.54))
                    .frame(width: size.width * 0.24).position(x: size.width * 0.27, y: size.height * 0.45)
                ridge(size, 0.56, -0.12).fill(Color(red: 0.30, green: 0.43, blue: 0.34))
                ridge(size, 0.67, 0.17).fill(Color(red: 0.09, green: 0.27, blue: 0.24))
            }
            .blur(radius: 22)
            Color.black.opacity(0.27)
        }
    }

    private func ridge(_ size: CGSize, _ top: CGFloat, _ tilt: CGFloat) -> Path {
        Path { p in
            let w = size.width, h = size.height
            p.move(to: CGPoint(x: -80, y: h * top))
            p.addCurve(to: CGPoint(x: w + 80, y: h * (top + tilt)),
                       control1: CGPoint(x: w * 0.48, y: h * (top - 0.2)),
                       control2: CGPoint(x: w * 0.47, y: h * (top + 0.21)))
            p.addLine(to: CGPoint(x: w + 80, y: h + 80))
            p.addLine(to: CGPoint(x: -80, y: h + 80))
            p.closeSubpath()
        }
    }
}
