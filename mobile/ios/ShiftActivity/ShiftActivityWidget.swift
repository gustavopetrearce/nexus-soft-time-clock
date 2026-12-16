import ActivityKit
import SwiftUI
import WidgetKit

@main
struct ShiftActivityBundle: WidgetBundle {
  var body: some Widget {
    ShiftActivityWidget()
  }
}

/// Pantalla bloqueada y Dynamic Island: nombre, hora objetivo y cuenta regresiva que el sistema
/// actualiza solo (no hace falta empujar cambios cada segundo).
struct ShiftActivityWidget: Widget {
  var body: some WidgetConfiguration {
    ActivityConfiguration(for: ShiftActivityAttributes.self) { context in
      HStack(spacing: 12) {
        Image(systemName: icon(context.state.kind))
          .font(.title2)
          .foregroundStyle(Color.indigo)
        VStack(alignment: .leading, spacing: 2) {
          Text(context.state.title).font(.headline).lineLimit(2)
          Text(context.state.subtitle).font(.subheadline).foregroundStyle(.secondary)
        }
        Spacer()
        Text(timerInterval: Date()...max(Date(), context.state.endsAt), countsDown: true)
          .font(.title2.monospacedDigit())
          .multilineTextAlignment(.trailing)
          .frame(maxWidth: 96)
      }
      .padding()
      .activityBackgroundTint(Color(.systemBackground))
    } dynamicIsland: { context in
      DynamicIsland {
        DynamicIslandExpandedRegion(.leading) {
          Image(systemName: icon(context.state.kind)).foregroundStyle(Color.indigo)
        }
        DynamicIslandExpandedRegion(.center) {
          Text(context.state.title).font(.headline).lineLimit(1)
        }
        DynamicIslandExpandedRegion(.bottom) {
          HStack {
            Text(context.state.subtitle).foregroundStyle(.secondary)
            Spacer()
            Text(timerInterval: Date()...max(Date(), context.state.endsAt), countsDown: true)
              .monospacedDigit()
          }
        }
      } compactLeading: {
        Image(systemName: icon(context.state.kind)).foregroundStyle(Color.indigo)
      } compactTrailing: {
        Text(timerInterval: Date()...max(Date(), context.state.endsAt), countsDown: true)
          .monospacedDigit()
          .frame(maxWidth: 56)
      } minimal: {
        Image(systemName: icon(context.state.kind)).foregroundStyle(Color.indigo)
      }
    }
  }

  private func icon(_ kind: String) -> String {
    switch kind {
    case "breakTime": return "cup.and.saucer.fill"
    case "entry": return "figure.walk.arrival"
    default: return "clock.fill"
    }
  }
}
