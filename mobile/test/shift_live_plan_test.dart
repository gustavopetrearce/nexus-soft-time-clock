import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/src/features/attendance/application/shift_live_plan.dart';
import 'package:nexus_time_clock/src/features/attendance/application/today_attendance.dart';
import 'package:nexus_time_clock/src/features/attendance/data/upcoming_shift_service.dart';
import 'package:nexus_time_clock/src/features/attendance/domain/attendance_record.dart';
import 'package:nexus_time_clock/src/features/attendance/domain/break_type.dart';

final _now = DateTime(2026, 12, 15, 8, 0);
final _morning = UpcomingShift(name: 'Matutino', start: DateTime(2026, 12, 15, 9), end: DateTime(2026, 12, 15, 18));
final _evening = UpcomingShift(name: 'Vespertino', start: DateTime(2026, 12, 15, 19), end: DateTime(2026, 12, 15, 23));
const _lunch = BreakType(id: 'c', code: 'COMIDA', label: 'Comida', enabled: true, paid: false, maxMinutes: 45);

TodayAttendance _after(String event, DateTime at, {String? breakTypeId, String status = 'ACCEPTED'}) => TodayAttendance(
      lastRecord: AttendanceRecord(
        eventType: event,
        status: status,
        serverTime: at,
        workCenter: 'Centro',
        breakTypeId: breakTypeId,
        breakTypeLabel: breakTypeId == null ? null : 'Comida',
      ),
    );

ShiftLivePlan _plan(TodayAttendance today, DateTime now, {List<UpcomingShift>? shifts}) =>
    planShiftLive(today: today, shifts: shifts ?? [_morning, _evening], breakTypes: const [_lunch], now: now);

void main() {
  test('antes de entrar: avisa 10 min antes de cada turno, sin cuenta regresiva todavía', () {
    final plan = _plan(const TodayAttendance(), _now);
    expect(plan.live, isNull);
    expect(
      plan.reminders.map((r) => (r.kind, r.at)),
      [(LiveKind.entry, DateTime(2026, 12, 15, 8, 50)), (LiveKind.entry, DateTime(2026, 12, 15, 18, 50))],
    );
  });

  test('a menos de 10 min de la entrada: cuenta regresiva hasta la entrada', () {
    final plan = _plan(const TodayAttendance(), DateTime(2026, 12, 15, 8, 55));
    expect(plan.live?.kind, LiveKind.entry);
    expect(plan.live?.endsAt, _morning.start);
  });

  test('trabajando: cuenta regresiva a la salida, aviso de salida y aviso del siguiente turno', () {
    final plan = _plan(_after('ENTRADA', DateTime(2026, 12, 15, 9)), DateTime(2026, 12, 15, 10));
    expect((plan.live?.kind, plan.live?.title, plan.live?.endsAt), (LiveKind.shift, 'Matutino', _morning.end));
    expect(plan.reminders.map((r) => r.kind), [LiveKind.shift, LiveKind.entry]);
  });

  test('en descanso con límite: cuenta regresiva al regreso y aviso al terminar', () {
    final plan =
        _plan(_after('INICIO_DESCANSO', DateTime(2026, 12, 15, 14), breakTypeId: 'c'), DateTime(2026, 12, 15, 14, 10));
    expect(
      (plan.live?.kind, plan.live?.title, plan.live?.endsAt),
      (LiveKind.breakTime, 'Comida', DateTime(2026, 12, 15, 14, 45)),
    );
    expect(plan.reminders.first.kind, LiveKind.breakTime);
  });

  test('entrada con retardo en revisión o ya salió: sin cuenta regresiva del turno', () {
    expect(
      _plan(_after('ENTRADA', DateTime(2026, 12, 15, 9, 30), status: 'PENDING_REVIEW'), DateTime(2026, 12, 15, 10))
          .live,
      isNull,
    );
    expect(_plan(_after('SALIDA', DateTime(2026, 12, 15, 18)), DateTime(2026, 12, 15, 18, 5), shifts: []).live, isNull);
  });
}
