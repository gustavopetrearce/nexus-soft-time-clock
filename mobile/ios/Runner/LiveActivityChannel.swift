import ActivityKit
import Flutter
import Foundation

/// Canal `nexus/live_activity`: Flutter decide qué mostrar (ver shift_live_sync.dart); aquí solo
/// se inicia, actualiza o termina la Live Activity. Antes de iOS 16.2 no hace nada.
enum LiveActivityChannel {
  static func register(messenger: FlutterBinaryMessenger) {
    let channel = FlutterMethodChannel(name: "nexus/live_activity", binaryMessenger: messenger)
    channel.setMethodCallHandler { call, result in
      guard #available(iOS 16.2, *) else { return result(false) }
      switch call.method {
      case "update":
        guard let args = call.arguments as? [String: Any],
              let title = args["title"] as? String,
              let subtitle = args["subtitle"] as? String,
              let endsAtMs = args["endsAtMs"] as? NSNumber,
              let kind = args["kind"] as? String
        else { return result(FlutterError(code: "args", message: nil, details: nil)) }
        let state = ShiftActivityAttributes.ContentState(
          title: title, subtitle: subtitle,
          endsAt: Date(timeIntervalSince1970: endsAtMs.doubleValue / 1000), kind: kind)
        Task {
          await update(state)
          result(true)
        }
      case "end":
        Task {
          await endAll()
          result(true)
        }
      default:
        result(FlutterMethodNotImplemented)
      }
    }
  }

  @available(iOS 16.2, *)
  private static func update(_ state: ShiftActivityAttributes.ContentState) async {
    guard ActivityAuthorizationInfo().areActivitiesEnabled else { return }
    let content = ActivityContent(state: state, staleDate: state.endsAt.addingTimeInterval(15 * 60))
    if let current = Activity<ShiftActivityAttributes>.activities.first {
      await current.update(content)
    } else {
      _ = try? Activity.request(attributes: ShiftActivityAttributes(), content: content)
    }
  }

  @available(iOS 16.2, *)
  private static func endAll() async {
    for activity in Activity<ShiftActivityAttributes>.activities {
      await activity.end(nil, dismissalPolicy: .immediate)
    }
  }
}
