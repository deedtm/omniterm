import SwiftUI
import Charts
@preconcurrency import OmniTermShared

struct ScoreHistoryChartView: View {
    let points: [GradeHistoryPoint]

    private var validPoints: [GradeHistoryPoint] {
        points
            .filter { $0.studentScore != nil || $0.groupMedian != nil }
            .sorted { $0.epochDay < $1.epochDay }
    }

    var body: some View {
        if validPoints.count >= 2 {
            VStack(alignment: .leading, spacing: 8) {
                Text("Динамика баллов")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)

                Chart {
                    ForEach(validPoints, id: \.epochDay) { pt in
                        let date = OmniDateFormat.dateFromEpochDay(pt.epochDay)
                        if let p25 = pt.groupP25?.doubleValue, let p75 = pt.groupP75?.doubleValue {
                            AreaMark(
                                x: .value("Дата", date),
                                yStart: .value("P25", p25),
                                yEnd: .value("P75", p75)
                            )
                            .foregroundStyle(OmniCalmPalette.calm.opacity(0.14))
                        }
                        if let med = pt.groupMedian?.doubleValue {
                            LineMark(
                                x: .value("Дата", date),
                                y: .value("Медиана", med),
                                series: .value("Серия", "Медиана")
                            )
                            .foregroundStyle(OmniCalmPalette.calm)
                            .lineStyle(StrokeStyle(lineWidth: 1.5, dash: [4, 3]))
                        }
                        if let mine = pt.studentScore?.doubleValue {
                            LineMark(
                                x: .value("Дата", date),
                                y: .value("Ты", mine),
                                series: .value("Серия", "Ты")
                            )
                            .foregroundStyle(Color.accentColor)
                            .lineStyle(StrokeStyle(lineWidth: 2.5))
                            .symbol(.circle)
                        }
                    }
                }
                .frame(height: 150)

                HStack(spacing: 12) {
                    Label("Твой балл", systemImage: "circle.fill")
                        .font(.caption2)
                        .foregroundStyle(Color.accentColor)
                    Label("Медиана гр.", systemImage: "minus")
                        .font(.caption2)
                        .foregroundStyle(OmniCalmPalette.calm)
                }
            }
            .padding(.top, 6)
        }
    }
}
