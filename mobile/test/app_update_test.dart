import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart' hide Viewport;
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/l10n/app_localizations.dart';
import 'package:nexus_time_clock/src/app/theme.dart';
import 'package:nexus_time_clock/src/core/i18n/locale_controller.dart';
import 'package:nexus_time_clock/src/core/network/dio_provider.dart';
import 'package:nexus_time_clock/src/features/app_update/app_update.dart';
import 'package:nexus_time_clock/src/features/app_update/app_update_gate.dart';
import 'package:nexus_time_clock/src/features/attendance/application/attendance_controller.dart';
import 'package:nexus_time_clock/src/features/auth/application/auth_controller.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'support/responsive_harness.dart';

const _play = 'https://play.google.com/store/apps/details?id=com.condor.nexussoft.timeclock';
const _apple = 'https://apps.apple.com/mx/app/nexus-time/id6809998232';

class _Server implements HttpClientAdapter {
  String latest = '';
  String minimum = '';
  bool online = true;
  int calls = 0;

  @override
  Future<ResponseBody> fetch(RequestOptions o, Stream<Uint8List>? s, Future<void>? c) async {
    calls++;
    if (!online) throw DioException.connectionError(requestOptions: o, reason: 'sin red');
    if (o.path != '/app-version') throw StateError(o.path);
    return ResponseBody.fromString(
      jsonEncode({
        'android': {'latest': latest, 'minimum': minimum, 'url': _play},
        'ios': {'latest': '', 'minimum': '', 'url': _apple},
      }),
      200,
      headers: {
        Headers.contentTypeHeader: ['application/json'],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}

class _Auth extends AuthController {
  @override
  AuthState build() => const AuthState(status: AuthStatus.authenticated);
}

class _Attendance extends AttendanceController {
  @override
  AttendanceUiState build() => const AttendanceUiState();

  void setBusy(bool busy) => state = AttendanceUiState(busy: busy);
}

void main() {
  setUpAll(loadAppFonts);

  test('compara versiones número a número y no opina si no las entiende', () {
    expect(compareVersions('1.1.9', '1.1.10'), isNegative);
    expect(compareVersions('1.2', '1.1.10'), isPositive);
    expect(compareVersions('1.1.10-dev', '1.1.10'), 0);
    expect(compareVersions('1.1', '1.1.0'), 0);
    expect(compareVersions('1.1.10', ''), isNull);
    expect(compareVersions('1.1.10', 'abc'), isNull);
  });

  test('avisa, obliga o calla según la versión instalada', () {
    AppUpdate? decide(String installed, {String latest = '1.1.12', String minimum = '1.1.11', String url = _play}) =>
        updateFor(installed, {'latest': latest, 'minimum': minimum, 'url': url});
    expect(decide('1.1.10')!.required, isTrue);
    expect(decide('1.1.10')!.version, '1.1.12');
    expect(decide('1.1.11')!.required, isFalse);
    expect(decide('1.1.12'), isNull);
    expect(decide('1.1.13'), isNull);
    expect(decide('1.1.10', latest: '', minimum: ''), isNull);
    // Mínima mal puesta (por encima de la publicada): se exige y se nombra esa.
    expect(decide('1.1.12', minimum: '1.1.13')!.version, '1.1.13');
    expect(decide('1.1.10', url: 'javascript:alert(1)'), isNull);
  });

  group('aviso', () {
    late _Server server;
    late _Attendance attendance;
    late List<Uri> opened;
    late bool storeWorks;
    late SharedPreferences prefs;

    setUp(() async {
      server = _Server();
      opened = [];
      storeWorks = true;
      SharedPreferences.setMockInitialValues({});
      prefs = await SharedPreferences.getInstance();
    });

    Future<void> pump(WidgetTester tester, {Duration recheckAfter = Duration.zero, Locale locale = const Locale('es')}) async {
      attendance = _Attendance();
      final dio = Dio(BaseOptions(baseUrl: 'https://x.test'))..httpClientAdapter = server;
      await tester.pumpWidget(
        ProviderScope(
          key: UniqueKey(),
          overrides: [
            sharedPreferencesProvider.overrideWithValue(prefs),
            dioProvider.overrideWithValue(dio),
            installedVersionProvider.overrideWith((ref) async => '1.1.10'),
            authControllerProvider.overrideWith(_Auth.new),
            attendanceControllerProvider.overrideWith(() => attendance),
            openStoreProvider.overrideWithValue((url) async {
              opened.add(url);
              return storeWorks;
            }),
          ],
          child: MaterialApp(
            locale: locale,
            theme: buildLightTheme(),
            supportedLocales: AppLocalizations.supportedLocales,
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            builder: (context, child) => AppUpdateGate(recheckAfter: recheckAfter, child: child!),
            home: const Scaffold(body: TextField()),
          ),
        ),
      );
      await settle(tester);
    }

    Future<void> leaveAndReturn(WidgetTester tester) async {
      for (final s in [
        AppLifecycleState.inactive,
        AppLifecycleState.hidden,
        AppLifecycleState.paused,
        AppLifecycleState.hidden,
        AppLifecycleState.inactive,
        AppLifecycleState.resumed,
      ]) {
        tester.binding.handleAppLifecycleStateChanged(s);
      }
      await settle(tester);
    }

    testWidgets('Actualizar abre la tienda; Después lo quita hasta mañana', (tester) async {
      server.latest = '1.1.11';
      await pump(tester);
      expect(find.text('Hay una nueva versión'), findsOneWidget);
      expect(find.textContaining('1.1.11'), findsOneWidget);
      await tester.tap(find.text('Actualizar'));
      await settle(tester);
      expect(opened, [Uri.parse(_play)]);

      await tester.tap(find.text('Después'));
      await settle(tester);
      expect(find.text('Hay una nueva versión'), findsNothing);
      await pump(tester); // abrir de nuevo la app
      expect(find.text('Hay una nueva versión'), findsNothing);

      // Otra versión, o el mismo aviso al día siguiente, sí se muestra.
      server.latest = '1.1.12';
      await pump(tester);
      expect(find.text('Hay una nueva versión'), findsOneWidget);
      await prefs.setString('app.updatePostponed', '1.1.12|2020-01-01');
      await pump(tester);
      expect(find.text('Hay una nueva versión'), findsOneWidget);
    });

    testWidgets('obligatoria: sin Después, tapa la app y Atrás no la quita', (tester) async {
      server
        ..latest = '1.1.12'
        ..minimum = '1.1.11';
      final calls = <String>[];
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(SystemChannels.platform, (c) async {
        calls.add(c.method);
        return null;
      });
      addTearDown(() => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(SystemChannels.platform, null));
      await pump(tester);
      expect(find.text('Actualiza la app para continuar'), findsOneWidget);
      expect(find.text('Después'), findsNothing);
      expect(find.byType(TextField).hitTestable(), findsNothing);
      await tester.binding.handlePopRoute();
      await settle(tester);
      expect(calls, contains('SystemNavigator.pop'));
      expect(find.text('Actualiza la app para continuar'), findsOneWidget);
    });

    testWidgets('Atrás pospone el aviso opcional', (tester) async {
      server.latest = '1.1.11';
      await pump(tester);
      await tester.binding.handlePopRoute();
      await settle(tester);
      expect(find.text('Hay una nueva versión'), findsNothing);
      expect(prefs.getString('app.updatePostponed'), startsWith('1.1.11|'));
    });

    testWidgets('sin red no avisa ni bloquea', (tester) async {
      server
        ..minimum = '1.1.11'
        ..online = false;
      await pump(tester);
      expect(find.byType(AlertDialog), findsNothing);
      expect(find.byType(TextField).hitTestable(), findsOneWidget);

      server.online = true;
      await leaveAndReturn(tester);
      expect(find.byType(AlertDialog), findsOneWidget);
      server.online = false;
      await leaveAndReturn(tester);
      expect(find.byType(AlertDialog), findsNothing);
    });

    testWidgets('no interrumpe un registro: ni al volver de la foto ni mientras se envía', (tester) async {
      await pump(tester, recheckAfter: const Duration(minutes: 10));
      server.latest = '1.1.11';
      await leaveAndReturn(tester);
      expect(server.calls, 1);

      await pump(tester, recheckAfter: const Duration(minutes: 10));
      expect(find.byType(AlertDialog), findsOneWidget);
      attendance.setBusy(true);
      await settle(tester);
      expect(find.byType(AlertDialog), findsNothing);
      attendance.setBusy(false);
      await settle(tester);
      expect(find.byType(AlertDialog), findsOneWidget);
    });

    testWidgets('si la tienda no abre, lo dice', (tester) async {
      server.latest = '1.1.11';
      storeWorks = false;
      await pump(tester);
      await tester.tap(find.text('Actualizar'));
      await settle(tester);
      expect(find.textContaining('No se pudo abrir la tienda'), findsOneWidget);
    });

    testWidgets('en iPhone usa la versión de App Store', (tester) async {
      server.latest = '1.1.11';
      await pump(tester);
      expect(server.calls, 1);
      expect(find.byType(AlertDialog), findsNothing);
    }, variant: TargetPlatformVariant.only(TargetPlatform.iOS));

    testWidgets('los botones se alcanzan en todos los tamaños y con letra grande', (tester) async {
      final problems = <String>[];
      storeWorks = false; // el caso más alto: con el error visible
      for (final v in viewports) {
        for (final s in textScales) {
          for (final minimum in ['', '1.1.11']) {
            for (final locale in const [Locale('es'), Locale('en')]) {
              applyViewport(tester, v, s);
              server
                ..latest = '1.1.11'
                ..minimum = minimum;
              await prefs.clear();
              await pump(tester, locale: locale);
              final es = locale.languageCode == 'es';
              final labels = [es ? 'Actualizar' : 'Update', if (minimum.isEmpty) es ? 'Después' : 'Later'];
              for (final label in labels) {
                await tester.ensureVisible(find.text(label));
                await tester.pump();
                if (find.text(label).hitTestable().evaluate().isEmpty) problems.add('$v x$s $locale: «$label»');
                if (label == labels.first) {
                  await tester.tap(find.text(label));
                  await settle(tester);
                }
              }
              final error = tester.takeException();
              if (error != null) problems.add('$v x$s $locale: $error');
            }
          }
        }
      }
      resetViewport(tester);
      expect(problems, isEmpty);
    });
  });
}
