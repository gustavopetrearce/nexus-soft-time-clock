import '../data/upcoming_shift_service.dart';
import '../domain/break_type.dart';
import 'today_attendance.dart';

/// Qué muestra la actividad en vivo (iOS) o la notificación fija (Android): una cuenta regresiva.
class LiveCountdown {
  const LiveCountdown(this.kind, this.title, this.endsAt);

  final LiveKind kind;

  /// Nombre del turno o del descanso.
  final String title;
  final DateTime endsAt;
}

enum LiveKind { entry, shift, breakTime }

/// Aviso programado.
class ShiftReminder {
  const ShiftReminder(this.kind, this.at, this.name, this.target);

  final LiveKind kind;
  final DateTime at;

  /// Nombre del turno o del descanso.
  final String name;

  /// Hora de entrada, salida o fin del descanso.
  final DateTime target;
}

class ShiftLivePlan {
  const ShiftLivePlan(this.live, this.reminders);

  static const empty = ShiftLivePlan(null, []);

  final LiveCountdown? live;
  final List<ShiftReminder> reminders;
}

/// Minutos antes de la entrada en que se avisa y empieza la cuenta regresiva.
const entryLead = Duration(minutes: 10);

/// Decide la cuenta regresiva y los avisos a partir de lo registrado hoy y de los turnos próximos.
/// Pura: la plataforma solo aplica el resultado.
ShiftLivePlan planShiftLive({
  required TodayAttendance today,
  required List<UpcomingShift> shifts,
  required List<BreakType> breakTypes,
  required DateTime now,
}) {
  final last = today.lastEventType;
  final working = last != null && last != 'SALIDA' && !today.awaitingLateApproval;
  final current = working && shifts.isNotEmpty ? shifts.first : null;
  final reminders = <ShiftReminder>[];
  LiveCountdown? live;

  if (today.breakOpen && today.lastEventTime != null) {
    final type = breakTypes.where((b) => b.id == today.openBreakTypeId).firstOrNull;
    final max = type?.maxMinutes;
    if (max != null) {
      final ends = today.lastEventTime!.add(Duration(minutes: max));
      final name = today.openBreakLabel ?? type!.label;
      live = LiveCountdown(LiveKind.breakTime, name, ends);
      if (ends.isAfter(now)) reminders.add(ShiftReminder(LiveKind.breakTime, ends, name, ends));
    }
  }
  if (current != null) {
    live ??= LiveCountdown(LiveKind.shift, current.name, current.end);
    reminders.add(ShiftReminder(LiveKind.shift, current.end, current.name, current.end));
  }
  for (final s in shifts) {
    if (identical(s, current) || !s.start.isAfter(now)) continue;
    final at = s.start.subtract(entryLead);
    if (at.isAfter(now)) reminders.add(ShiftReminder(LiveKind.entry, at, s.name, s.start));
    // Dentro de los 10 minutos previos a la entrada: cuenta regresiva hasta la entrada.
    if (!working && live == null && !at.isAfter(now)) live = LiveCountdown(LiveKind.entry, s.name, s.start);
  }
  return ShiftLivePlan(live, reminders);
}
