// Regresión de la auditoría responsive (skill flutter-responsive-audit). Tamaños lógicos e insets
// sintéticos: detectan desbordamientos y acciones inalcanzables, pero no sustituyen probar en un
// dispositivo o simulador real (barras del sistema, teclados reales, VoiceOver/TalkBack).
import 'package:flutter/material.dart' hide Viewport;
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/src/app/theme.dart';
import 'package:nexus_time_clock/src/core/ui/nx_data.dart';
import 'package:nexus_time_clock/src/core/ui/nx_feedback.dart';
import 'package:nexus_time_clock/src/core/ui/nx_tone.dart';

import 'support/responsive_harness.dart';

/// Captura los errores de layout de [body] sin romper la prueba; devuelve uno por línea.
Future<List<String>> _layoutErrors(Future<void> Function() body) async {
  final errors = <String>[];
  final original = FlutterError.onError;
  FlutterError.onError = (d) {
    final where = RegExp(r'lib/src/[^\s)]+').firstMatch(d.toString())?.group(0) ?? '';
    errors.add('${d.exceptionAsString().split('\n').first} $where');
  };
  try {
    await body();
  } finally {
    FlutterError.onError = original;
  }
  return errors;
}

/// Simula el teclado: inset abajo (55 % del alto en horizontal) y el padding inferior del
/// sistema queda cubierto, como en un equipo real.
void _showKeyboard(WidgetTester tester, Viewport v) {
  tester.view.viewInsets = FakeViewPadding(bottom: v.height > v.width ? 300 : v.height * 0.55);
  tester.view.padding = FakeViewPadding(left: v.padding.left, top: v.padding.top, right: v.padding.right);
}

/// Con el teclado abierto en el último campo, [action] debe poder tocarse (desplazando si hace falta).
Future<void> _expectReachableWithKeyboard(
  WidgetTester tester, {
  required String path,
  required String action,
  Future<void> Function(WidgetTester tester)? open,
}) async {
  final problems = <String>[];
  for (final v in [viewports[0], viewports[5], viewports[10], viewports[7]]) {
    for (final s in const [1.0, 2.0]) {
      applyViewport(tester, v, s);
      late final dynamic db;
      final errors = await _layoutErrors(() async {
        db = await pumpRoute(tester, auditedRoutes.firstWhere((r) => r.path == path));
        if (open != null) {
          await open(tester);
          await settle(tester);
        }
        final fields = find.byType(EditableText);
        if (fields.evaluate().isNotEmpty) await tester.showKeyboard(fields.last);
        _showKeyboard(tester, v);
        await settle(tester);
        final target = find.text(action).last;
        await tester.ensureVisible(target);
        await settle(tester);
        if (target.hitTestable().evaluate().isEmpty) problems.add('$v x$s: «$action» no se puede tocar');
      });
      for (final e in errors) {
        problems.add('$v x$s: $e');
      }
      await tester.pumpWidget(const SizedBox());
      await db.close();
      tester.view.resetViewInsets();
    }
  }
  resetViewport(tester);
  expect(problems, isEmpty);
}

void main() {
  group('Todas las rutas, sin desbordamientos', () {
    for (final route in auditedRoutes) {
      testWidgets(route.path, (tester) async {
        final variants = [
          (const Locale('es'), buildLightTheme(), textScales),
          (const Locale('en'), buildLightTheme(), const [1.0, 2.0]),
          (const Locale('es'), buildDarkTheme(), const [1.0, 2.0]),
        ];
        final problems = <String>[];
        for (final (locale, theme, scales) in variants) {
          for (final v in viewports) {
            for (final s in scales) {
              applyViewport(tester, v, s);
              late final dynamic db;
              final errors = await _layoutErrors(() async {
                db = await pumpRoute(tester, route, locale: locale, theme: theme);
              });
              for (final e in errors) {
                problems.add('$v x$s ${locale.languageCode} ${theme.brightness.name}: $e');
              }
              await tester.pumpWidget(const SizedBox());
              await db.close();
            }
          }
        }
        resetViewport(tester);
        expect(problems, isEmpty);
      });
    }
  });

  group('Con el teclado abierto, la acción principal se puede tocar', () {
    testWidgets('login', (t) => _expectReachableWithKeyboard(t, path: '/login', action: 'Iniciar sesión'));

    testWidgets('cambiar contraseña',
        (t) => _expectReachableWithKeyboard(t, path: '/profile/change-password', action: 'Guardar contraseña'));

    testWidgets(
        'hoja de solicitar vacaciones',
        (t) => _expectReachableWithKeyboard(t,
            path: '/vacations', action: 'Enviar solicitud', open: (t) => t.tap(find.text('Nueva solicitud').last)));

    testWidgets(
        'hoja de cancelar vacaciones',
        (t) => _expectReachableWithKeyboard(t, path: '/vacations', action: 'Enviar solicitud de cancelación',
                open: (t) async {
              final row = find.text('Toca para pedir su cancelación').first;
              await t.ensureVisible(row);
              await settle(t);
              await t.tap(row);
            }));

    testWidgets(
        'hoja de solicitar permiso',
        (t) => _expectReachableWithKeyboard(t,
            path: '/permits', action: 'Enviar solicitud', open: (t) => t.tap(find.text('Solicitar permiso').last)));

    // P0 corregido: con nombre largo, letra al doble y teclado, Aprobar/Rechazar quedaban fuera.
    for (final path in ['/admin/permits', '/admin/vacations']) {
      for (final action in ['Aprobar', 'Rechazar']) {
        testWidgets(
            'hoja de decidir $path: $action',
            (t) => _expectReachableWithKeyboard(t,
                path: path, action: action, open: (t) => t.tap(find.text(longName).first)));
      }
    }
  });

  testWidgets('NxListaFila: un estado largo no deja sin ancho al texto principal', (tester) async {
    tester.view.devicePixelRatio = 1;
    tester.view.physicalSize = const Size(320, 568);
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(
      theme: buildLightTheme(),
      home: const Scaffold(
        body: NxLista(children: [
          NxListaFila(
            title: Text('01/12/2026 – 08/12/2026'),
            trailing: NxChip(label: 'Cancelada a petición del colaborador', tone: NxTone.neutral),
          ),
        ]),
      ),
    ));
    expect(tester.takeException(), isNull);
    final row = tester.getSize(find.byType(NxListaFila));
    final title = tester.getSize(find.text('01/12/2026 – 08/12/2026'));
    expect(title.width, greaterThan(row.width * 0.4));
    // El estado se parte en líneas en lugar de cortarse con «…».
    final chip = tester.widget<Text>(find.text('Cancelada a petición del colaborador'));
    expect(chip.maxLines, 2);
  });
}
