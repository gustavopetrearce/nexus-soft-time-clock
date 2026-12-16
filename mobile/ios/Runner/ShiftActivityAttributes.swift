import ActivityKit
import Foundation

/// Cuenta regresiva del turno, del descanso o de la entrada. La comparten la app (que la inicia y
/// actualiza desde Flutter, canal `nexus/live_activity`) y la extensión ShiftActivity (que la pinta).
struct ShiftActivityAttributes: ActivityAttributes {
  struct ContentState: Codable, Hashable {
    var title: String
    var subtitle: String
    var endsAt: Date
    /// entry | shift | breakTime
    var kind: String
  }
}
