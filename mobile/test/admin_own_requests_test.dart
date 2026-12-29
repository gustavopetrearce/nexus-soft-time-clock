import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/l10n/app_localizations.dart';
import 'package:nexus_time_clock/src/app/theme.dart';
import 'package:nexus_time_clock/src/features/admin_permits/data/admin_permit_repository.dart';
import 'package:nexus_time_clock/src/features/admin_permits/domain/admin_permit_models.dart';
import 'package:nexus_time_clock/src/features/admin_permits/presentation/admin_permits_screen.dart';
import 'package:nexus_time_clock/src/features/admin_vacations/data/admin_vacation_repository.dart';
import 'package:nexus_time_clock/src/features/admin_vacations/domain/admin_vacation_models.dart';
import 'package:nexus_time_clock/src/features/admin_vacations/presentation/admin_vacations_screen.dart';
import 'package:nexus_time_clock/src/features/auth/data/auth_repository.dart';
import 'package:nexus_time_clock/src/features/auth/domain/auth_models.dart';

/// Una página por elemento de [pages]; cada solicitud es el id de quien la pidió.
Map<String, dynamic> _page(List<List<String>> pages, int page) => {
      'content': [
        for (final user in pages[page])
          {
            'id': '$page-$user',
            'userId': user,
            'userName': 'Nombre $user',
            'type': 'ABSENCE',
            'reason': 'MEDICO',
            'startDate': '2026-12-08',
            'endDate': '2026-12-08',
            'days': 1,
            'status': 'PENDING',
          },
      ],
      'page': page,
      'totalElements': pages.expand((p) => p).length,
      'totalPages': pages.length,
    };

class _Permits extends AdminPermitRepository {
  _Permits(this.pages) : super(Dio());

  final List<List<String>> pages;

  @override
  Future<PagedPermits> pending({int page = 0, int size = 20}) async => PagedPermits.fromJson(_page(pages, page));
}

class _Vacations extends AdminVacationRepository {
  _Vacations(this.pages) : super(Dio());

  final List<List<String>> pages;

  @override
  Future<PagedVacations> list({int page = 0, int size = 20, String? status, bool cancellationPending = false}) async =>
      PagedVacations.fromJson(_page(pages, page));
}

/// El servidor no deja decidir las solicitudes propias (403 SELF_DECISION): no se listan.
void main() {
  Future<AppLocalizations> pump(WidgetTester tester, Widget screen, List<List<String>> pages) async {
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          meProvider.overrideWith(
            (ref) async =>
                const Me(userId: 'yo', tenantId: 't1', platformAdmin: false, roles: [], permissions: []),
          ),
          adminPermitRepositoryProvider.overrideWithValue(_Permits(pages)),
          adminVacationRepositoryProvider.overrideWithValue(_Vacations(pages)),
        ],
        child: MaterialApp(
          locale: const Locale('es'),
          theme: buildLightTheme(),
          supportedLocales: AppLocalizations.supportedLocales,
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          home: screen,
        ),
      ),
    );
    await tester.pumpAndSettle();
    return AppLocalizations.of(tester.element(find.byType(Scaffold).first));
  }

  final inboxes = <String, (Widget, String Function(AppLocalizations))>{
    'permisos': (const AdminPermitsScreen(), (l) => l.adminPermitsEmpty),
    'vacaciones': (const AdminVacationsScreen(), (l) => l.adminVacationsEmpty),
  };
  for (final MapEntry(key: name, value: (screen, empty)) in inboxes.entries) {
    testWidgets('$name: lista las ajenas y no las propias', (tester) async {
      final l10n = await pump(tester, screen, [
        ['yo', 'ada'],
      ]);
      expect(find.text('Nombre ada'), findsOneWidget);
      expect(find.text('Nombre yo'), findsNothing);
      expect(find.text(l10n.adminVacationsLoadMore), findsNothing);
    });

    testWidgets('$name: con solo propias la bandeja está vacía', (tester) async {
      final l10n = await pump(tester, screen, [
        ['yo'],
      ]);
      expect(find.text('Nombre yo'), findsNothing);
      expect(find.text(empty(l10n)), findsOneWidget);
    });

    testWidgets('$name: si la primera página es solo propia, se puede cargar más', (tester) async {
      final l10n = await pump(tester, screen, [
        ['yo'],
        ['ada'],
      ]);
      expect(find.text(empty(l10n)), findsNothing);
      await tester.tap(find.text(l10n.adminVacationsLoadMore));
      await tester.pumpAndSettle();
      expect(find.text('Nombre ada'), findsOneWidget);
      expect(find.text(l10n.adminVacationsLoadMore), findsNothing);
    });
  }
}
