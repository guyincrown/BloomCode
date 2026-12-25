import SwiftUI

/// The one-time Merry Christmas screen (ui/components/Christmas.kt), shown on the first launch after updating.
struct ChristmasWelcomeView: View {
    let onClose: () -> Void
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var shown = false

    private static let seenKey = "welcome2026Seen"

    /// True once, between 1 December and 6 January. It is marked as seen straight away, so it can never show twice.
    static func claim(now: Date = Date()) -> Bool {
        let date = Calendar(identifier: .gregorian).dateComponents([.month, .day], from: now)
        let inSeason = date.month == 12 || (date.month == 1 && (date.day ?? 31) <= 6)
        guard inSeason, !UserDefaults.standard.bool(forKey: seenKey) else { return false }
        UserDefaults.standard.set(true, forKey: seenKey)
        return true
    }

    var body: some View {
        ZStack {
            TimelineView(.animation(minimumInterval: 1.0 / 30, paused: still)) { time in
                Canvas { context, size in
                    draw(context, size, still ? 0 : time.date.timeIntervalSinceReferenceDate)
                }
            }
            .ignoresSafeArea()
            .accessibilityHidden(true)

            VStack(spacing: 10) {
                VStack(spacing: 0) {
                    Text("Merry").font(.custom("SnellRoundhand-Bold", size: 54)).foregroundColor(.white)
                    Text("Christmas")
                        .font(.system(size: 52, weight: .heavy))
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                        .foregroundStyle(LinearGradient(colors: [Color(hex: 0xFFB703), Color(hex: 0xFFF3B0), Color(hex: 0xFFD43B)],
                                                        startPoint: .leading, endPoint: .trailing))
                }
                .scaleEffect(shown || still ? 1 : 0.6)
                .opacity(shown || still ? 1 : 0)
                Text("Thank you for building with BloomCode. Wishing you happy holidays, bug-free code and a wonderful 2027.")
                    .foregroundColor(.white)
                    .multilineTextAlignment(.center)
                Spacer()
                Button(action: onClose) {
                    Text("Start coding").bold().foregroundColor(.white)
                        .frame(maxWidth: 360).padding(.vertical, 14)
                        .background(Color(hex: 0xC1121F)).clipShape(Capsule())
                }
            }
            .padding(.horizontal, 28)
            .padding(.top, 48)
            .padding(.bottom, 16)
        }
        .onAppear { withAnimation(.spring(response: 0.8, dampingFraction: 0.55)) { shown = true } }
    }

    private func draw(_ context: GraphicsContext, _ size: CGSize, _ t: Double) {
        let w = size.width, h = size.height
        func circle(_ x: Double, _ y: Double, _ r: Double, _ color: Color) {
            context.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)), with: .color(color))
        }
        func polygon(_ points: [CGPoint], _ color: Color) {
            var path = Path()
            path.addLines(points)
            path.closeSubpath()
            context.fill(path, with: .color(color))
        }
        /// A fixed pseudo-random number in 0..<1 for star and flake number i.
        func noise(_ i: Int, _ salt: Double) -> Double {
            let v = sin(Double(i) * 12.9898 + salt) * 43758.5453
            return v - floor(v)
        }

        context.fill(Path(CGRect(origin: .zero, size: size)),
                     with: .linearGradient(Gradient(colors: [Color(hex: 0x070B1D), Color(hex: 0x22386B)]),
                                           startPoint: .zero, endPoint: CGPoint(x: 0, y: h)))
        for i in 0..<90 {
            circle(noise(i, 1) * w, noise(i, 2) * h * 0.65, 0.6 + noise(i, 3), .white.opacity(0.45 + 0.45 * sin(t * 2 + noise(i, 4) * 6.28)))
        }
        circle(w * 0.86, h * 0.09, w * 0.06, Color(hex: 0xFFF0C8))

        func hill(_ top: Double, _ amplitude: Double, _ phase: Double, _ color: Color) {
            var points = [CGPoint(x: 0, y: h)]
            for i in 0...40 { points.append(CGPoint(x: w * Double(i) / 40, y: h * (top + sin(Double(i) / 8 + phase) * amplitude))) }
            points.append(CGPoint(x: w, y: h))
            polygon(points, color)
        }
        func tree(_ x: Double, _ base: Double, _ s: Double) {
            context.fill(Path(CGRect(x: x - s * 0.05, y: base - s * 0.12, width: s * 0.1, height: s * 0.12)), with: .color(Color(hex: 0x5B3A22)))
            for i in 0..<3 {
                let top = base - s + Double(i) * s * 0.22, half = s * (0.2 + Double(i) * 0.08)
                polygon([CGPoint(x: x, y: top), CGPoint(x: x + half, y: top + s * 0.44), CGPoint(x: x - half, y: top + s * 0.44)],
                        Color(hex: i % 2 == 0 ? 0x138A4E : 0x0B6B3A))
            }
            circle(x, base - s, s * 0.05, Color(hex: 0xFFD43B))
        }
        hill(0.74, 0.02, 1, Color(hex: 0x9FB6E0))
        tree(w * 0.14, h * 0.82, w * 0.3)
        tree(w * 0.86, h * 0.81, w * 0.33)
        hill(0.83, 0.012, 3.6, Color(hex: 0xE8EEFB))

        // Snowman with a Santa hat and waving arms.
        let s = min(w * 0.55, h * 0.3)
        func at(_ x: Double, _ y: Double) -> CGPoint { CGPoint(x: w * 0.5 + (x - 0.5) * s, y: h * 0.84 + (y - 0.95) * s) }
        func dot(_ x: Double, _ y: Double, _ r: Double, _ color: Color) { let p = at(x, y); circle(p.x, p.y, r * s, color) }
        let wave = sin(t * 4) * 0.05
        for (from, to, lift) in [(0.37, 0.14, wave), (0.63, 0.86, -wave)] {
            var arm = Path()
            arm.move(to: at(from, 0.56))
            arm.addLine(to: at(to, 0.43 + lift))
            context.stroke(arm, with: .color(Color(hex: 0x8B5A2B)), style: StrokeStyle(lineWidth: s * 0.022, lineCap: .round))
            dot(to, 0.43 + lift, 0.045, Color(hex: 0xE5383B))
        }
        let snow = Color(hex: 0xF4F7FA)
        dot(0.5, 0.74, 0.21, snow)
        dot(0.5, 0.52, 0.16, snow)
        dot(0.5, 0.33, 0.13, snow)
        dot(0.455, 0.31, 0.016, .black)
        dot(0.545, 0.31, 0.016, .black)
        polygon([at(0.5, 0.335), at(0.61, 0.362), at(0.5, 0.375)], Color(hex: 0xF08A24))
        polygon([at(0.38, 0.42), at(0.62, 0.42), at(0.62, 0.48), at(0.38, 0.48)], Color(hex: 0xE5383B))
        polygon([at(0.54, 0.44), at(0.61, 0.44), at(0.61, 0.62), at(0.54, 0.62)], Color(hex: 0xE5383B))
        var hat = Path()
        hat.move(to: at(0.37, 0.24))
        hat.addQuadCurve(to: at(0.71, 0.14), control: at(0.47, 0.01))
        hat.addLine(to: at(0.61, 0.24))
        context.fill(hat, with: .color(Color(hex: 0xE5383B)))
        polygon([at(0.36, 0.21), at(0.64, 0.21), at(0.64, 0.265), at(0.36, 0.265)], .white)
        dot(0.71, 0.145, 0.035, .white)

        for i in 0..<70 {
            let fall = (noise(i, 6) + t * 0.035 * Double(1 + i % 3)).truncatingRemainder(dividingBy: 1)
            circle((noise(i, 5) + 0.015 * sin(t + Double(i))) * w, fall * h, 1 + noise(i, 7) * 2.2, .white.opacity(0.8))
        }
    }
}
