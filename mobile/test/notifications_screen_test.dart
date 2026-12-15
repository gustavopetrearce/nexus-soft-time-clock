import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/l10n/app_localizations.dart';
import 'package:nexus_time_clock/src/app/theme.dart';
import 'package:nexus_time_clock/src/features/notifications/data/notification_repository.dart';
import 'package:nexus_time_clock/src/features/notifications/presentation/notifications_screen.dart';

class _FakeRepo extends NotificationRepository {
  _FakeRepo() : super(Dio());
  int marked = 0;

  @override
  Future<void> markAllRead() async => marked++;
}

Future<_FakeRepo> _pump(WidgetTester tester, List<AppNotice> notices) async {
  final repo = _FakeRepo();
  await tester.pumpWidget(ProviderScope(
    overrides: [
      notificationRepositoryProvider.overrideWithValue(repo),
      myNoticesProvider.overrideWith((ref) async => notices),
    ],
    child: MaterialApp(
      locale: const Locale('es'),
      theme: buildLightTheme(),
      supportedLocales: AppLocalizations.supportedLocales,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      home: const NotificationsScreen(),
    ),
  ),);
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  test('AppNotice.fromJson lee estado y fecha', () {
    final n = AppNotice.fromJson(const {
      'type': 'PERMIT_APPROVED',
      'title': 'Permiso aprobado',
      'body': 'Tu permiso del 16/11/2026 fue aprobado.',
      'status': 'READ',
      'createdAt': '2026-11-16T15:00:00Z',
    });
    expect(n.read, isTrue);
    expect(n.createdAt, isNotNull);
  });

  testWidgets('muestra los avisos y marca leídas las que no lo estaban', (tester) async {
    final repo = await _pump(tester, const [
      AppNotice(type: 'LATE_REJECTED', title: 'Retardo rechazado', body: 'No cuenta como asistencia.', read: false),
    ]);

    expect(find.text('Retardo rechazado'), findsOneWidget);
    expect(find.text('No cuenta como asistencia.'), findsOneWidget);
    expect(repo.marked, 1);
  });

  testWidgets('si ya estaban leídas no vuelve a marcarlas', (tester) async {
    final repo = await _pump(tester, const [
      AppNotice(type: 'PERMIT_APPROVED', title: 'Permiso aprobado', body: 'Aprobado.', read: true),
    ]);
    expect(repo.marked, 0);
  });

  testWidgets('sin avisos muestra el estado vacío', (tester) async {
    await _pump(tester, const []);
    expect(find.text('No tienes notificaciones.'), findsOneWidget);
  });
}
