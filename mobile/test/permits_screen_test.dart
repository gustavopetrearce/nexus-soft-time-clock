import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/l10n/app_localizations.dart';
import 'package:nexus_time_clock/src/app/theme.dart';
import 'package:nexus_time_clock/src/features/auth/data/auth_repository.dart';
import 'package:nexus_time_clock/src/features/auth/domain/auth_models.dart';
import 'package:nexus_time_clock/src/features/permits/data/permit_repository.dart';
import 'package:nexus_time_clock/src/features/permits/domain/permit_models.dart';
import 'package:nexus_time_clock/src/features/permits/presentation/permits_screen.dart';

/// Repositorio falso: registra lo que se envía en vez de llamar a la API.
class _FakeRepo implements PermitRepository {
  final sent = <Map<String, String>>[];

  @override
  Future<List<MyPermit>> myPermits() async => const [];

  @override
  Future<MyPermit> requestPermit({
    required String type,
    required String reason,
    required String startDate,
    String? endDate,
    String? timeAt,
    required String notes,
  }) async {
    sent.add({
      'type': type,
      'reason': reason,
      'startDate': startDate,
      if (endDate != null) 'endDate': endDate,
      if (timeAt != null) 'timeAt': timeAt,
      'notes': notes,
    });
    return MyPermit(
      id: 'n1',
      type: type,
      reason: reason,
      startDate: startDate,
      endDate: endDate ?? startDate,
      days: 1,
      status: 'PENDING',
      payStatus: 'PENDING_REVIEW',
      notes: notes,
      requestedByEmployee: true,
    );
  }
}

Me _me(List<String> permissions) =>
    Me(userId: 'u1', tenantId: 't1', platformAdmin: false, roles: const ['EMPLOYEE'], permissions: permissions);

Widget _app(List<MyPermit> permits, {PermitRepository? repo, List<String> permissions = const ['permit:request']}) =>
    ProviderScope(
      overrides: [
        myPermitsProvider.overrideWith((ref) async => permits),
        meProvider.overrideWith((ref) async => _me(permissions)),
        if (repo != null) permitRepositoryProvider.overrideWithValue(repo),
      ],
      child: MaterialApp(
        locale: const Locale('es'),
        theme: buildLightTheme(),
        supportedLocales: AppLocalizations.supportedLocales,
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        home: const PermitsScreen(),
      ),
    );

void main() {
  test('MyPermit.fromJson lee el permiso y acorta la hora', () {
    final p = MyPermit.fromJson(const {
      'id': 'p1',
      'type': 'LATE_ARRIVAL',
      'reason': 'MEDICO',
      'startDate': '2026-11-16',
      'endDate': '2026-11-16',
      'days': 1,
      'timeAt': '10:30:00',
      'status': 'APPROVED',
      'payStatus': 'WITH_PAY',
    });
    expect(p.isAbsence, isFalse);
    expect(p.shortTime, '10:30');
    expect(p.payStatus, 'WITH_PAY');
  });

  testWidgets('muestra tipo, motivo, goce y estatus de cada permiso', (tester) async {
    await tester.pumpWidget(_app(const [
      MyPermit(
        id: 'p1',
        type: 'ABSENCE',
        reason: 'INCAPACIDAD',
        startDate: '2026-11-16',
        endDate: '2026-11-20',
        days: 5,
        status: 'APPROVED',
        payStatus: 'PENDING_REVIEW',
        grantedByName: 'Sara López',
      ),
      MyPermit(
        id: 'p2',
        type: 'EARLY_DEPARTURE',
        reason: 'PERSONAL',
        startDate: '2026-11-23',
        endDate: '2026-11-23',
        days: 1,
        timeAt: '15:00:00',
        status: 'CANCELLED',
        payStatus: 'WITHOUT_PAY',
      ),
    ]));
    await tester.pumpAndSettle();

    expect(find.text('Falta · Incapacidad'), findsOneWidget);
    expect(find.text('Goce pendiente'), findsOneWidget);
    expect(find.text('Aprobado'), findsOneWidget);
    expect(find.text('Otorgado por Sara López'), findsOneWidget);
    expect(find.text('Salida temprano · Personal'), findsOneWidget);
    expect(find.textContaining('15:00'), findsOneWidget);
    expect(find.text('Sin goce'), findsOneWidget);
    expect(find.text('Cancelado'), findsOneWidget);
  });

  testWidgets('sin permisos muestra el estado vacío', (tester) async {
    await tester.pumpWidget(_app(const []));
    await tester.pumpAndSettle();
    expect(find.text('No tienes permisos registrados.'), findsOneWidget);
  });

  testWidgets('una solicitud pendiente muestra su estatus y el motivo, sin goce', (tester) async {
    await tester.pumpWidget(_app(const [
      MyPermit(
        id: 'p3',
        type: 'ABSENCE',
        reason: 'INCAPACIDAD',
        startDate: '2026-11-16',
        endDate: '2026-11-16',
        days: 1,
        status: 'PENDING',
        payStatus: 'PENDING_REVIEW',
        notes: 'Gripe, folio 123',
        requestedByEmployee: true,
      ),
      MyPermit(
        id: 'p4',
        type: 'ABSENCE',
        reason: 'INCAPACIDAD',
        startDate: '2026-11-18',
        endDate: '2026-11-18',
        days: 1,
        status: 'REJECTED',
        payStatus: 'PENDING_REVIEW',
        notes: 'Migraña',
        resolvedByName: 'Sara López',
        resolutionNote: 'Sin comprobante',
        requestedByEmployee: true,
      ),
    ]));
    await tester.pumpAndSettle();

    expect(find.text('Pendiente'), findsOneWidget);
    expect(find.text('Rechazado'), findsOneWidget);
    expect(find.text('Observaciones: Gripe, folio 123'), findsOneWidget);
    expect(find.text('Nota: Sin comprobante'), findsOneWidget);
    expect(find.text('Rechazado por Sara López'), findsOneWidget);
    expect(find.text('Goce pendiente'), findsNothing);
  });

  testWidgets('sin permit:request no se ofrece solicitar', (tester) async {
    await tester.pumpWidget(_app(const [], permissions: const []));
    await tester.pumpAndSettle();
    expect(find.text('Solicitar permiso'), findsNothing);
  });

  testWidgets('solicitar una falta exige motivo, fecha y observaciones; sin "hasta" es de un día', (tester) async {
    final repo = _FakeRepo();
    await tester.pumpWidget(_app(const [], repo: repo));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Solicitar permiso').first);
    await tester.pumpAndSettle();
    // La incapacidad no se ofrece: la registra RR. HH.
    expect(find.widgetWithText(ChoiceChip, 'Incapacidad'), findsNothing);

    await tester.tap(find.widgetWithText(ChoiceChip, 'Falta'));
    await tester.tap(find.text('Enviar solicitud'));
    await tester.pumpAndSettle();
    expect(find.text('Escribe el motivo del permiso.'), findsOneWidget);
    expect(find.text('Este campo es obligatorio.'), findsNWidgets(2)); // motivo y fecha
    expect(repo.sent, isEmpty);

    await tester.tap(find.widgetWithText(ChoiceChip, 'Asunto familiar'));
    await tester.tap(find.text('Elige una fecha').first);
    await tester.pumpAndSettle();
    final ok = MaterialLocalizations.of(tester.element(find.byType(DatePickerDialog))).okButtonLabel;
    await tester.tap(find.text(ok));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField).last, '  Boda de mi hermana  ');
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Enviar solicitud'));
    await tester.tap(find.text('Enviar solicitud'));
    await tester.pumpAndSettle();

    expect(repo.sent, hasLength(1));
    final sent = repo.sent.single;
    expect(sent['type'], 'ABSENCE');
    expect(sent['reason'], 'FAMILIAR');
    expect(sent['endDate'], sent['startDate']);
    expect(sent.containsKey('timeAt'), isFalse);
    expect(sent['notes'], 'Boda de mi hermana');
    expect(find.text('Solicitud de permiso enviada.'), findsOneWidget);
  });

  testWidgets('entrada tarde: una fecha y la hora de llegada obligatoria', (tester) async {
    final repo = _FakeRepo();
    await tester.pumpWidget(_app(const [], repo: repo));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Solicitar permiso').first);
    await tester.pumpAndSettle();
    // Entrada tarde viene elegida por defecto: no hay "Hasta", sí "Hora de llegada".
    expect(find.text('Hasta (opcional)'), findsNothing);
    expect(find.text('Hora de llegada *'), findsOneWidget);

    await tester.tap(find.widgetWithText(ChoiceChip, 'Cita médica'));
    await tester.enterText(find.byType(TextField).last, 'Cita en el IMSS');
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Enviar solicitud'));
    await tester.tap(find.text('Enviar solicitud'));
    await tester.pumpAndSettle();
    expect(find.text('Este campo es obligatorio.'), findsNWidgets(2)); // fecha y hora
    expect(repo.sent, isEmpty);
  });
}
