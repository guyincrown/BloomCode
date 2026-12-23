import SwiftUI
import UIKit

let bloomRainbow: [Color] = [0xFF4D4D, 0xFF9F1C, 0xFFD60A, 0x34D399, 0x38BDF8, 0x6366F1, 0xA855F7].map { Color(hex: $0) }

/// The dock's top edge: a string that arches around `at` (a tab position). `closed` fills the area below, `litOnly` is just the arch.
struct DockString: Shape {
    var at: CGFloat
    let count: Int
    var closed = false
    var litOnly = false
    var animatableData: CGFloat { get { at } set { at = newValue } }

    func path(in r: CGRect) -> Path {
        let slot = r.width / CGFloat(count), cx = (at + 0.5) * slot
        let half = max(slot * 0.95, 44), base: CGFloat = 16, peak: CGFloat = 2
        // Shorter on the outer side for the first and last tab, so the arch is never cut off.
        let left = min(half, cx), right = min(half, r.width - cx)
        var p = Path()
        if litOnly { p.move(to: CGPoint(x: cx - left, y: base)) } else {
            p.move(to: CGPoint(x: -half, y: base)); p.addLine(to: CGPoint(x: cx - left, y: base))
        }
        p.addCurve(to: CGPoint(x: cx, y: peak), control1: CGPoint(x: cx - left * 0.5, y: base), control2: CGPoint(x: cx - left * 0.45, y: peak))
        p.addCurve(to: CGPoint(x: cx + right, y: base), control1: CGPoint(x: cx + right * 0.45, y: peak), control2: CGPoint(x: cx + right * 0.5, y: base))
        if !litOnly { p.addLine(to: CGPoint(x: r.width + half, y: base)) }
        if closed { p.addLine(to: CGPoint(x: r.width + half, y: r.height + 60)); p.addLine(to: CGPoint(x: -half, y: r.height + 60)); p.closeSubpath() }
        return p
    }
}

struct StringDock: View {
    @Binding var tab: Int
    let items: [(String, String)]
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    @State private var drag: CGFloat?

    var body: some View {
        let pal = settings.palette(scheme)
        let at = drag ?? CGFloat(tab)
        GeometryReader { geo in
            let slot = geo.size.width / CGFloat(items.count)
            ZStack(alignment: .top) {
                DockString(at: at, count: items.count, closed: true).fill(pal.bg)
                DockString(at: at, count: items.count).stroke(pal.divider, lineWidth: 1)
                DockString(at: at, count: items.count, litOnly: true)
                    .stroke(LinearGradient(colors: bloomRainbow, startPoint: .leading, endPoint: .trailing), style: StrokeStyle(lineWidth: 3, lineCap: .round))
                    .mask(Rectangle().padding(.top, -4))
                HStack(spacing: 0) {
                    ForEach(items.indices, id: \.self) { i in
                        let on = i == tab
                        VStack(spacing: 4) {
                            Image(systemName: items[i].1).symbolVariant(on ? .fill : .none).font(.system(size: 20, weight: on ? .semibold : .regular))
                                .frame(height: 26).scaleEffect(on ? 1.18 : 1).offset(y: on ? -8 : 0)
                            Text(items[i].0).font(.system(size: 10, weight: .semibold)).opacity(on ? 1 : 0).lineLimit(1)
                        }
                        .foregroundColor(on ? pal.text : pal.muted)
                        .frame(width: slot, height: 48).padding(.top, 22)
                        .contentShape(Rectangle())
                        .onTapGesture { pick(i) }
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(items[i].0)
                        .accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
                        .accessibilityAction { pick(i) }
                    }
                }
            }
            .simultaneousGesture(DragGesture(minimumDistance: 8)
                .onChanged { v in drag = min(max(v.location.x / slot - 0.5, 0), CGFloat(items.count - 1)) }
                .onEnded { _ in pick(Int((drag ?? CGFloat(tab)).rounded())) })
        }
        .frame(height: 72)
    }

    private func pick(_ i: Int) {
        if i != tab { UISelectionFeedbackGenerator().selectionChanged() }
        withAnimation(.spring(response: 0.38, dampingFraction: 0.6)) { tab = i; drag = nil }
    }
}
