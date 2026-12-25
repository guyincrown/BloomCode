import SwiftUI
import UIKit

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(.sRGB,
                  red: Double((hex >> 16) & 0xFF) / 255,
                  green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255,
                  opacity: alpha)
    }
}

extension UIColor {
    convenience init(hex: UInt32, alpha: CGFloat = 1) {
        self.init(red: CGFloat((hex >> 16) & 0xFF) / 255,
                  green: CGFloat((hex >> 8) & 0xFF) / 255,
                  blue: CGFloat(hex & 0xFF) / 255,
                  alpha: alpha)
    }
}

struct Accent: Identifiable {
    let id: String
    let dark: UInt32
    let light: UInt32
}

let bloomAccents: [Accent] = [
    Accent(id: "Mono", dark: 0xE0E0E0, light: 0x111111),
    Accent(id: "Cobalt", dark: 0x8FB4FF, light: 0x315FCB),
    Accent(id: "Moss", dark: 0x9BD67A, light: 0x3F7D26),
    Accent(id: "Amber", dark: 0xF2B35C, light: 0xA8620A),
    Accent(id: "Coral", dark: 0xFF8A78, light: 0xC0432F),
    Accent(id: "Violet", dark: 0xB79CFF, light: 0x6A47D6),
    Accent(id: "Teal", dark: 0x5FD3C4, light: 0x0E7C70),
    Accent(id: "Pink", dark: 0xFF9EC4, light: 0xC2255C),
    Accent(id: "Sky", dark: 0x7CD4FF, light: 0x0B7BB5),
]

struct Palette {
    let dark: Bool
    let bgHex: UInt32
    let tileHex: UInt32
    let fieldHex: UInt32
    let dividerHex: UInt32
    let mutedHex: UInt32
    let editorHex: UInt32

    var bg: Color { Color(hex: bgHex) }
    var tile: Color { Color(hex: tileHex) }
    var field: Color { Color(hex: fieldHex) }
    var divider: Color { Color(hex: dividerHex) }
    var muted: Color { Color(hex: mutedHex) }
    var editor: UIColor { UIColor(hex: editorHex) }
    var text: Color { dark ? Color(hex: 0xF2F2F4) : Color(hex: 0x111113) }
    var success: Color { Color(hex: dark ? 0x7FD68A : 0x2E7D32) }
    var warning: Color { Color(hex: dark ? 0xF2B35C : 0xA8620A) }
    var danger: Color { Color(hex: dark ? 0xFF8A78 : 0xC0432F) }
}

final class AppSettings: ObservableObject {
    /// 0 = follow system, 1 = dark, 2 = light
    @Published var themeMode: Int { didSet { UserDefaults.standard.set(themeMode, forKey: "themeMode") } }
    @Published var blackBackground: Bool { didSet { UserDefaults.standard.set(blackBackground, forKey: "blackBg") } }
    @Published var accentIndex: Int { didSet { UserDefaults.standard.set(accentIndex, forKey: "accentIndex") } }
    @Published var fontSize: Double { didSet { UserDefaults.standard.set(fontSize, forKey: "fontSize") } }
    @Published var tabSize: Int { didSet { UserDefaults.standard.set(tabSize, forKey: "tabSize") } }
    @Published var wrap: Bool { didSet { UserDefaults.standard.set(wrap, forKey: "wrap") } }
    @Published var christmas: Bool { didSet { UserDefaults.standard.set(christmas, forKey: "christmas") } }
    @Published var tourDone: Bool { didSet { UserDefaults.standard.set(tourDone, forKey: "tourDone") } }
    @Published var ghName: String { didSet { UserDefaults.standard.set(ghName, forKey: "ghName") } }
    @Published var ghEmail: String { didSet { UserDefaults.standard.set(ghEmail, forKey: "ghEmail") } }

    init() {
        let d = UserDefaults.standard
        themeMode = d.integer(forKey: "themeMode")
        blackBackground = d.object(forKey: "blackBg") as? Bool ?? true
        accentIndex = min(max(d.integer(forKey: "accentIndex"), 0), bloomAccents.count - 1)
        let fs = d.double(forKey: "fontSize")
        fontSize = fs >= 10 ? fs : 14
        let ts = d.integer(forKey: "tabSize")
        tabSize = ts > 0 ? ts : 2
        wrap = d.object(forKey: "wrap") as? Bool ?? true
        christmas = d.object(forKey: "christmas") as? Bool ?? true
        tourDone = d.bool(forKey: "tourDone")
        ghName = d.string(forKey: "ghName") ?? ""
        ghEmail = d.string(forKey: "ghEmail") ?? ""
    }

    var preferredScheme: ColorScheme? {
        switch themeMode {
        case 1: return .dark
        case 2: return .light
        default: return nil
        }
    }

    func effective(_ system: ColorScheme) -> ColorScheme { preferredScheme ?? system }

    func accent(_ scheme: ColorScheme) -> Color {
        let a = bloomAccents[accentIndex]
        return Color(hex: scheme == .dark ? a.dark : a.light)
    }

    func accentUI(_ scheme: ColorScheme) -> UIColor {
        let a = bloomAccents[accentIndex]
        return UIColor(hex: scheme == .dark ? a.dark : a.light)
    }

    func palette(_ scheme: ColorScheme) -> Palette {
        if scheme == .dark {
            if blackBackground {
                return Palette(dark: true, bgHex: 0x0F0F0F, tileHex: 0x161618, fieldHex: 0x161618, dividerHex: 0x222224, mutedHex: 0x9A9AA0, editorHex: 0x0F0F0F)
            }
            return Palette(dark: true, bgHex: 0x131314, tileHex: 0x1C1C1E, fieldHex: 0x1C1C1E, dividerHex: 0x2A2A2B, mutedHex: 0x9A9AA0, editorHex: 0x131314)
        }
        return Palette(dark: false, bgHex: 0xF2F2F7, tileHex: 0xFFFFFF, fieldHex: 0xFFFFFF, dividerHex: 0xDFDFE3, mutedHex: 0x5E5E68, editorHex: 0xFFFFFF)
    }
}

enum SyntaxColors {
    static func color(_ t: Tok, dark: Bool) -> UIColor {
        let hex: UInt32
        switch t {
        case .keyword: hex = dark ? 0xC4A1FF : 0x7B3FD6
        case .type: hex = dark ? 0x7FD6C6 : 0x0E7C70
        case .string: hex = dark ? 0xA5D68A : 0x3F7D26
        case .number: hex = dark ? 0xF2B35C : 0xA8620A
        case .comment: hex = dark ? 0x6E6E76 : 0x8E8E94
        case .function: hex = dark ? 0x8FB4FF : 0x315FCB
        case .constant: hex = dark ? 0xFF8A78 : 0xC0432F
        case .annotation: hex = dark ? 0xE5C07B : 0x8A6A00
        case .tag: hex = dark ? 0xFF8A78 : 0xC0432F
        case .attribute: hex = dark ? 0xF2B35C : 0xA8620A
        case .property: hex = dark ? 0x8FB4FF : 0x315FCB
        case .op: hex = dark ? 0x9A9AA0 : 0x66666C
        case .heading: hex = dark ? 0x8FB4FF : 0x315FCB
        }
        return UIColor(hex: hex)
    }
}

/// Rounded tile used for cards and list rows.
struct TileModifier: ViewModifier {
    @EnvironmentObject var settings: AppSettings
    @Environment(\.colorScheme) var scheme
    func body(content: Content) -> some View {
        content
            .padding(14)
            .background(settings.palette(scheme).tile)
            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

extension View {
    func tile() -> some View { modifier(TileModifier()) }
}
