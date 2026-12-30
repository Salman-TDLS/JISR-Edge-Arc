import Foundation

/// A six-slot parabola with a second track when a folder opens.
/// The end controls fit in the reserved space above and below the track.
struct ArcGeometry {
    let size: CGSize
    let left: Bool
    var spacing: CGFloat { min(72, (size.height - 132) / 5) }
    var icon: CGFloat { min(49, max(36, spacing - 9), size.width * 0.13) }
    var direction: CGFloat { left ? 1 : -1 }

    func center(_ index: Int, count: Int, outer: Bool = false) -> CGPoint {
        let slot = CGFloat(index) - CGFloat(count - 1) / 2
        let depth = size.width * (0.16 + 0.235 * (1 - slot * slot / 6.25))
        let inset = depth + (outer ? max(58, size.width * 0.20) : 0)
        return CGPoint(x: left ? inset : size.width - inset,
                       y: size.height / 2 + slot * spacing)
    }

    func arrow(before: Bool) -> CGPoint {
        let endpoint = center(before ? 0 : 5, count: 6, outer: true)
        return CGPoint(x: endpoint.x + direction * 10, y: endpoint.y + (before ? -49 : 49))
    }

    static func offset(_ current: Int, moving steps: Int, count: Int) -> Int {
        min(max(0, current + steps), max(0, count - 6))
    }

    func nearest(_ touch: CGPoint, count: Int) -> Int? {
        guard touch.x >= 0, touch.x <= size.width else { return nil }
        return (0..<count).first {
            let point = center($0, count: count)
            return abs(point.y - touch.y) < spacing / 2 && abs(point.x - touch.x) <= 58
        }
    }
}
