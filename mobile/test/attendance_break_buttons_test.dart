import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/l10n/app_localizations.dart';
import 'package:nexus_time_clock/src/app/theme.dart';
import 'package:nexus_time_clock/src/core/services/location_service.dart';
import 'package:nexus_time_clock/src/features/attendance/application/attendance_controller.dart';
import 'package:nexus_time_clock/src/features/attendance/application/today_attendance.dart';
import 'package:nexus_time_clock/src/features/attendance/data/event_type_service.dart';
import 'package:nexus_time_clock/src/features/attendance/domain/attendance_event_type.dart';
import 'package:nexus_time_clock/src/features/attendance/domain/attendance_record.dart';
import 'package:nexus_time_clock/src/features/attendance/domain/break_type.dart';
import 'package:nexus_time_clock/src/features/attendance/presentation/attendance_l10n.dart';
import 'package:nexus_time_clock/src/features/attendance/presentation/attendance_screen.dart';
import 'package:nexus_time_clock/src/features/attendance/presentation/qr_scanner_screen.dart';

/// Controlador inerte: la pantalla no debe llegar a registrar en estas pruebas.
class _IdleController extends AttendanceController {
  @override
  AttendanceUiState build() => const AttendanceUiState();
}

const _breakEvents = [
  AttendanceEventTypeSetting(eventType: 'INICIO_DESCANSO', enabled: true, label: 'Inicio de descanso'),
  AttendanceEventTypeSetting(eventType: 'FIN_DESCANSO', enabled: true, label: 'Fin de descanso'),
];

BreakOption _option(String id, String label, {String availability = 'AVAILABLE'}) => BreakOption(
      type: BreakType(id: id, code: label.toUpperCase(), label: label, enabled: true, paid: false),
      availability: availability,
    );

AttendanceRecord _record(String eventType, {String? breakTypeId, String? breakTypeLabel}) => AttendanceRecord(
      eventType: eventType,
      status: 'ACCEPTED',
      serverTime: DateTime.now().subtract(const Duration(minutes: 5)),
      workCenter: 'Centro',
      breakTypeId: breakTypeId,
      breakTypeLabel: breakTypeLabel,
    );

Future<void> _pump(
  WidgetTester tester, {
  required List<BreakOption> options,
  TodayAttendance today = const TodayAttendance(),
}) async {
  await tester.pumpWidget(ProviderScope(
    overrides: [
      attendanceControllerProvider.overrideWith(_IdleController.new),
      gpsReadingProvider.overrideWith((ref) => Stream.value(const GpsReading(enabled: true, accuracyM: 5))),
      enabledIntermediateEventTypesProvider.overrideWith((ref) async => _breakEvents),
      todayAttendanceProvider.overrideWith((ref) async => today),
      breakOptionsProvider.overrideWith((ref) async => options),
    ],
    child: MaterialApp(
      locale: const Locale('es'),
      theme: buildLightTheme(),
      supportedLocales: AppLocalizations.supportedLocales,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      home: const AttendanceScreen(),
    ),
  ),);
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('con categorías: un par Inicio/Fin por descanso, sin los genéricos', (tester) async {
    await _pump(tester, options: [_option('d', 'Desayuno'), _option('c', 'Comida')]);

    for (final label in ['Inicio de Desayuno', 'Fin de Desayuno', 'Inicio de Comida', 'Fin de Comida']) {
      expect(find.text(label), findsOneWidget, reason: label);
    }
    expect(find.text('Inicio de descanso'), findsNothing);
    expect(find.text('Fin de descanso'), findsNothing);
  });

  testWidgets('entrada con retardo pendiente: avisa y no ofrece descansos ni salida', (tester) async {
    final pending = AttendanceRecord(
      eventType: 'ENTRADA',
      status: 'PENDING_REVIEW',
      serverTime: DateTime.now().subtract(const Duration(minutes: 5)),
      workCenter: 'Centro',
    );
    await _pump(tester, options: [_option('c', 'Comida')], today: TodayAttendance(lastRecord: pending));

    expect(find.textContaining('espera la aprobación de tu supervisor'), findsOneWidget);
    expect(find.text('Inicio de Comida'), findsNothing);
    expect(find.text('Salida'), findsNothing);
  });

  testWidgets('sin categorías: los botones genéricos de siempre', (tester) async {
    await _pump(tester, options: const []);

    expect(find.text('Inicio de descanso'), findsOneWidget);
    expect(find.text('Fin de descanso'), findsOneWidget);
  });

  testWidgets('descanso de Comida abierto: su Fin es el primary y los otros explican sin abrir la cámara',
      (tester) async {
    await _pump(
      tester,
      options: [_option('d', 'Desayuno'), _option('c', 'Comida')],
      today: TodayAttendance(lastRecord: _record('INICIO_DESCANSO', breakTypeId: 'c', breakTypeLabel: 'Comida')),
    );

    final finComida = find.ancestor(of: find.text('Fin de Comida'), matching: find.byType(FilledButton));
    expect(finComida, findsOneWidget);
    expect(find.ancestor(of: find.text('Fin de Desayuno'), matching: find.byType(FilledButton)), findsNothing);

    await tester.tap(find.text('Fin de Desayuno'));
    await tester.pumpAndSettle();
    expect(find.text('No tienes abierto un descanso de Desayuno. Inícialo primero.'), findsOneWidget);
    expect(find.byType(QrScannerScreen), findsNothing);

    await tester.tap(find.text('Inicio de Desayuno'));
    await tester.pumpAndSettle();
    expect(find.text('Termina tu descanso de Comida antes de iniciar otro.'), findsOneWidget);
    expect(find.byType(QrScannerScreen), findsNothing);
  });

  testWidgets('descanso ya usado hoy: se avisa al tocar su Inicio', (tester) async {
    await _pump(
      tester,
      options: [_option('d', 'Desayuno', availability: 'ALREADY_USED')],
      today: TodayAttendance(lastRecord: _record('ENTRADA')),
    );

    expect(find.text('Ya lo usaste hoy'), findsOneWidget);
    await tester.tap(find.text('Inicio de Desayuno'));
    await tester.pumpAndSettle();
    expect(find.text('Ya usaste tu descanso de Desayuno hoy.'), findsOneWidget);
    expect(find.byType(QrScannerScreen), findsNothing);
  });

  test('el descanso abierto sale del servidor o, sin red, de la cola local', () {
    final server = TodayAttendance(lastRecord: _record('INICIO_DESCANSO', breakTypeId: 'c', breakTypeLabel: 'Comida'));
    expect(server.openBreakTypeId, 'c');
    expect(server.openBreakLabel, 'Comida');

    final offline = TodayAttendance(
      lastRecord: _record('ENTRADA'),
      lastPending: LocalPendingRecord(eventType: 'INICIO_DESCANSO', deviceTime: DateTime.now(), breakTypeId: 'd'),
    );
    expect(offline.openBreakTypeId, 'd');
    expect(offline.openBreakLabel, isNull);

    expect(TodayAttendance(lastRecord: _record('FIN_DESCANSO', breakTypeId: 'c')).openBreakTypeId, isNull);
  });

  test('el historial nombra los descansos con categoría', () async {
    final l10n = await AppLocalizations.delegate.load(const Locale('es'));
    expect(l10n.recordEventType(_record('INICIO_DESCANSO', breakTypeId: 'c', breakTypeLabel: 'Comida')),
        'Inicio de Comida',);
    expect(l10n.recordEventType(_record('FIN_DESCANSO', breakTypeId: 'c', breakTypeLabel: 'Comida')), 'Fin de Comida');
    expect(l10n.recordEventType(_record('INICIO_DESCANSO')), 'Inicio de descanso');
  });
}
