import SwiftUI
import CoreText

/// Android's New UI type and controls (ui/theme/Theme.kt, ui/components), ported to SwiftUI.
enum BloomFont {
    static func register() {
        for url in Bundle.main.urls(forResourcesWithExtension: "ttf", subdirectory: nil) ?? [] {
            CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        }
    }
}

extension Text {
    /// Inter with Android's -0.05em tracking.
    func bloom(_ size: CGFloat, _ weight: String = "SemiBold") -> Text {
        font(.custom("Inter24pt-\(weight)", size: size)).tracking(-0.05 * size)
    }
}

struct CircleButton: View {
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    let icon: String
    let label: String
    var filled = true
    let action: () -> Void

    var body: some View {
        let pal = settings.palette(scheme)
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 17, weight: .semibold))
                .foregroundColor(pal.text)
                .frame(width: 40, height: 40)
                .background(filled ? pal.field : Color.clear)
                .clipShape(Circle())
        }
        .buttonStyle(BounceStyle())
        .accessibilityLabel(label)
    }
}

struct BounceStyle: ButtonStyle {
    var scale: CGFloat = 0.9
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? scale : 1)
            .animation(.spring(response: 0.3, dampingFraction: 0.6), value: configuration.isPressed)
    }
}

struct ModeSwitch: View {
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    let openForge: () -> Void

    var body: some View {
        let pal = settings.palette(scheme)
        HStack(spacing: 2) {
            Text("BloomCode").bloom(15.4)
                .foregroundColor(scheme == .dark ? .black : .white)
                .padding(.horizontal, 14).padding(.vertical, 7)
                .background(Capsule().fill(settings.accent(scheme)))
            Button(action: openForge) {
                Text("BotForge").bloom(15.4).foregroundColor(pal.muted)
                    .padding(.horizontal, 14).padding(.vertical, 7)
            }
        }
        .padding(3)
        .background(Capsule().fill(pal.field))
        .overlay(Capsule().stroke(pal.divider, lineWidth: 1))
    }
}

/// Android BloomTopBar with its scrolling band.
struct BloomHeader<Actions: View>: View {
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    let title: String
    var subtitle: String? = nil
    @ViewBuilder var actions: () -> Actions

    var body: some View {
        let pal = settings.palette(scheme)
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Image("BloomLogo").resizable().scaledToFit().frame(width: 30, height: 30).padding(.trailing, 4)
                VStack(alignment: .leading, spacing: 0) {
                    Text(title).bloom(36, "ExtraBold").foregroundColor(pal.text).lineLimit(1).minimumScaleFactor(0.7)
                    if let s = subtitle { Text(s).bloom(13.2).foregroundColor(pal.muted).lineLimit(1) }
                }
                Spacer(minLength: 8)
                actions()
            }
            .padding(.leading, 20).padding(.trailing, 14).padding(.vertical, 10)
            .frame(minHeight: 80)
            TopBand(title: title)
        }
        .background(pal.bg)
    }
}

extension BloomHeader where Actions == EmptyView {
    init(title: String, subtitle: String? = nil) {
        self.init(title: title, subtitle: subtitle) { EmptyView() }
    }
}

private struct WidthKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = max(value, nextValue()) }
}

/// "TITLE • BLOOMCODE •" marquee, 30 points a second like Compose's basicMarquee.
struct TopBand: View {
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    @Environment(\.accessibilityReduceMotion) var reduceMotion
    @Environment(\.tabActive) var tabActive
    let title: String
    @State private var width: CGFloat = 0

    var body: some View {
        let pal = settings.palette(scheme)
        VStack(spacing: 0) {
            Rectangle().fill(pal.divider).frame(height: 1)
            Color.clear
                .frame(height: 41)
                .overlay(alignment: .leading) {
                    TimelineView(.animation(minimumInterval: 1.0 / 60, paused: reduceMotion || !tabActive)) { time in
                        let shift = width > 0 && !reduceMotion
                            ? CGFloat(time.date.timeIntervalSinceReferenceDate * 30).truncatingRemainder(dividingBy: width) : 0
                        HStack(spacing: 0) {
                            unit(pal).background(GeometryReader { g in Color.clear.preference(key: WidthKey.self, value: g.size.width) })
                            unit(pal)
                            unit(pal)
                        }
                        .fixedSize()
                        .offset(x: -shift)
                    }
                }
                .clipped()
            Rectangle().fill(pal.divider).frame(height: 1)
        }
        .onPreferenceChange(WidthKey.self) { width = $0 }
        .accessibilityHidden(true)
    }

    private func unit(_ pal: Palette) -> some View {
        HStack(spacing: 0) {
            ForEach(Array([title.uppercased(), "BLOOMCODE"].enumerated()), id: \.offset) { _, word in
                Text(word).font(.custom("Inter24pt-SemiBold", size: 15.4)).tracking(3).foregroundColor(pal.muted)
                Text("•").font(.system(size: 15)).foregroundColor(settings.accent(scheme)).padding(.horizontal, 26)
            }
        }
    }
}

/// Android EmptyState with the Bloom mascot.
struct BloomEmptyState: View {
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    let title: String
    let message: String
    let button: String
    let action: () -> Void

    var body: some View {
        let pal = settings.palette(scheme)
        VStack(spacing: 0) {
            Image("Mascot").resizable().scaledToFit().frame(width: 132, height: 132).accessibilityHidden(true)
            Text(title).bloom(24).foregroundColor(pal.text).multilineTextAlignment(.center).padding(.top, 4)
            Text(message).bloom(15.4).foregroundColor(pal.muted).multilineTextAlignment(.center).padding(.top, 8)
            Button(action: action) { Text(button).bloom(15.4).padding(.horizontal, 6).padding(.vertical, 5) }
                .buttonStyle(AccentButtonStyle())
                .padding(.top, 24)
        }
        .padding(.horizontal, 36)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// Material 3 style switch in the accent colour, as on Android.
struct BloomToggle: ToggleStyle {
    let on: Color
    let knobOn: Color
    let off: Color

    func makeBody(configuration: Configuration) -> some View {
        HStack {
            configuration.label
            Spacer(minLength: 8)
            Capsule()
                .fill(configuration.isOn ? on : off)
                .frame(width: 52, height: 32)
                .overlay(alignment: configuration.isOn ? .trailing : .leading) {
                    Circle()
                        .fill(configuration.isOn ? knobOn : Color.gray)
                        .frame(width: 24, height: 24)
                        .padding(4)
                }
        }
        .contentShape(Rectangle())
        .onTapGesture { withAnimation(.spring(response: 0.3)) { configuration.isOn.toggle() } }
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { configuration.isOn.toggle() }
    }
}
