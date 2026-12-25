import SwiftUI
@preconcurrency import OmniTermShared

/// Adaptive Apple HIG + iOS 26 Liquid Glass styling layer.
/// Uses native Liquid Glass APIs on iOS 26+ (Xcode 26 / Swift 6.2+) and falls back cleanly on Xcode 16 / iOS 17–18.
extension View {

    @ViewBuilder
    func omniGlassSurface(cornerRadius: CGFloat = 20, interactive: Bool = false) -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            if interactive {
                self.glassEffect(.regular.interactive(), in: .rect(cornerRadius: cornerRadius))
            } else {
                self.glassEffect(.regular, in: .rect(cornerRadius: cornerRadius))
            }
        } else {
            legacyGlassSurface(cornerRadius: cornerRadius)
        }
        #else
        legacyGlassSurface(cornerRadius: cornerRadius)
        #endif
    }

    @ViewBuilder
    func omniGlassCapsule(interactive: Bool = true) -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            if interactive {
                self.glassEffect(.regular.interactive(), in: .capsule)
            } else {
                self.glassEffect(.regular, in: .capsule)
            }
        } else {
            legacyGlassCapsule()
        }
        #else
        legacyGlassCapsule()
        #endif
    }

    @ViewBuilder
    func omniProminentButtonStyle() -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            self.buttonStyle(.glassProminent)
        } else {
            self.buttonStyle(.borderedProminent)
        }
        #else
        self.buttonStyle(.borderedProminent)
        #endif
    }

    @ViewBuilder
    func omniSecondaryButtonStyle() -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            self.buttonStyle(.glass)
        } else {
            self.buttonStyle(.bordered)
        }
        #else
        self.buttonStyle(.bordered)
        #endif
    }

    private func legacyGlassSurface(cornerRadius: CGFloat) -> some View {
        self
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .strokeBorder(.white.opacity(0.16), lineWidth: 0.5)
            )
    }

    private func legacyGlassCapsule() -> some View {
        self
            .background(.ultraThinMaterial, in: Capsule())
            .overlay(Capsule().strokeBorder(.white.opacity(0.18), lineWidth: 0.5))
    }

    @ViewBuilder
    func omniContentCard() -> some View {
        self
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                Color(.secondarySystemGroupedBackground),
                in: RoundedRectangle(cornerRadius: 16, style: .continuous)
            )
    }
}

enum OmniCalmPalette {
    static let urgent = Color(red: 0.78, green: 0.25, blue: 0.23)
    static let soon = Color(red: 0.76, green: 0.45, blue: 0.08)
    static let calm = Color(red: 0.12, green: 0.50, blue: 0.44)
    static let completed = Color(red: 0.08, green: 0.52, blue: 0.46)
}

struct TemperatureBadge: View {
    let temperature: CourseTemperature

    private var tint: Color {
        switch temperature {
        case .burning: return OmniCalmPalette.urgent
        case .attention: return OmniCalmPalette.soon
        case .calm: return OmniCalmPalette.calm
        }
    }

    private var iconName: String {
        switch temperature {
        case .burning: return "flame.fill"
        case .attention: return "clock.fill"
        case .calm: return "checkmark.seal.fill"
        }
    }

    var body: some View {
        Label(temperature.labelRu, systemImage: iconName)
            .font(.caption.weight(.semibold))
            .foregroundStyle(tint)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(tint.opacity(0.14), in: Capsule())
    }
}

enum OmniDateFormat {
    private static var utcCalendar: Calendar {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = .gmt
        return cal
    }

    static func dateFromEpochDay(_ epochDay: Int64) -> Date {
        let utcDate = Date(timeIntervalSince1970: Double(epochDay) * 86_400.0)
        let comps = utcCalendar.dateComponents([.year, .month, .day], from: utcDate)
        return Calendar.current.date(from: comps) ?? utcDate
    }

    static func epochDayFromDate(_ date: Date) -> Int64 {
        let comps = Calendar.current.dateComponents([.year, .month, .day], from: date)
        let utcDate = utcCalendar.date(from: comps) ?? date
        return Int64(floor(utcDate.timeIntervalSince1970 / 86_400.0))
    }

    static func formatShortRu(epochDay: Int64) -> String {
        dateFromEpochDay(epochDay).formatted(
            .dateTime.day().month(.abbreviated).locale(Locale(identifier: "ru_RU"))
        )
    }

    static func formatFullRu(epochDay: Int64) -> String {
        dateFromEpochDay(epochDay).formatted(
            .dateTime.day(.twoDigits).month(.twoDigits).year().locale(Locale(identifier: "ru_RU"))
        )
    }

    static func colorFromHex(_ argb: Int64) -> Color {
        let r = Double((argb >> 16) & 0xFF) / 255.0
        let g = Double((argb >> 8) & 0xFF) / 255.0
        let b = Double(argb & 0xFF) / 255.0
        return Color(red: r, green: g, blue: b)
    }

    static let weekdayLabels: [(Int32, String)] = [
        (1, "Пн"), (2, "Вт"), (3, "Ср"), (4, "Чт"), (5, "Пт"), (6, "Сб"), (7, "Вс")
    ]
}
