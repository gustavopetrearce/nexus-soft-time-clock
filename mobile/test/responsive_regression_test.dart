// Regresión de la auditoría responsive (skill flutter-responsive-audit). Tamaños lógicos e insets
// sintéticos: detectan desbordamientos y acciones inalcanzables, pero no sustituyen probar en un
// dispositivo o simulador real (barras del sistema, teclados reales, VoiceOver/TalkBack).
import 'package:flutter/material.dart' hide Viewport;
import 'package:flutter/rendering.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/l10n/app_localizations.dart';
import 'package:nexus_time_clock/src/app/theme.dart';
import 'package:nexus_time_clock/src/core/i18n/language_picker.dart';
import 'package:nexus_time_clock/src/features/attendance/presentation/qr_scanner_screen.dart';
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
  bool validateFirst = false,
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
        if (validateFirst) {
          // Enviar vacío: aparecen los errores de validación y la hoja o la pantalla crecen.
          final submit = find.text(action).last;
          await tester.ensureVisible(submit);
          await settle(tester);
          await tester.tap(submit);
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
        problems.addAll(_truncatedTexts(tester).map((t) => '$v x$s: $t'));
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

/// Textos recortados con «…» o por límite de líneas. Excepciones aceptadas: el título de la barra
/// superior y el selector de fecha (componentes de Material de una línea por diseño; el lector de
/// pantalla lee el texto completo) y la vista previa de una nota libre en una lista (el texto
/// completo está en su hoja de detalle).
List<String> _truncatedTexts(WidgetTester tester) {
  // Además, el botón de mes y año del selector de fecha de Material (no es código de la app):
  // recorta «diciembre de 2026» en teléfonos angostos por diseño de Flutter.
  final appBarTexts = [
    ...find.descendant(of: find.byType(AppBar), matching: find.byType(RichText)).evaluate(),
    ...find.descendant(of: find.byType(DatePickerDialog), matching: find.byType(RichText)).evaluate(),
  ].map((e) => e.renderObject).toSet();
  return [
    for (final p in tester.allRenderObjects.whereType<RenderParagraph>())
      if (p.didExceedMaxLines && !appBarTexts.contains(p) && !p.text.toPlainText().startsWith(notePreviewPrefix))
        '«${p.text.toPlainText()}» recortado',
  ];
}

void main() {
  setUpAll(loadAppFonts);

  group('Todas las rutas y estados: sin desbordamientos ni textos críticos recortados', () {
    for (final route in auditedRoutes) {
      for (final state in route.states) {
        testWidgets('${route.path} [${state.name}]', (tester) async {
          final full = state == DataState.full;
          final variants = [
            (const Locale('es'), buildLightTheme(), full ? textScales : const [1.0, 2.0]),
            if (full) (const Locale('en'), buildLightTheme(), const [1.0, 2.0]),
            if (full) (const Locale('es'), buildDarkTheme(), const [1.0, 2.0]),
          ];
          final problems = <String>{};
          for (final (locale, theme, scales) in variants) {
            for (final v in viewports) {
              for (final s in scales) {
                applyViewport(tester, v, s);
                late final dynamic db;
                final errors = await _layoutErrors(() async {
                  db = await pumpRoute(tester, route, locale: locale, theme: theme, state: state);
                });
                for (final e in [...errors, ..._truncatedTexts(tester)]) {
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
    }
  });

  group('Con el teclado abierto, la acción principal se puede tocar', () {
    // Cada formulario, recién abierto y tras enviarlo vacío (con sus errores de validación).
    for (final validate in [false, true]) {
      final suffix = validate ? ' con errores de validación' : '';
      testWidgets('login$suffix',
          (t) => _expectReachableWithKeyboard(t, path: '/login', action: 'Iniciar sesión', validateFirst: validate));
      testWidgets(
          'cambiar contraseña$suffix',
          (t) => _expectReachableWithKeyboard(t,
              path: '/profile/change-password', action: 'Guardar contraseña', validateFirst: validate));
      testWidgets(
          'hoja de solicitar vacaciones$suffix',
          (t) => _expectReachableWithKeyboard(t,
              path: '/vacations',
              action: 'Enviar solicitud',
              validateFirst: validate,
              open: (t) => t.tap(find.text('Nueva solicitud').last)));
      testWidgets(
          'hoja de cancelar vacaciones$suffix',
          (t) => _expectReachableWithKeyboard(t,
                  path: '/vacations',
                  action: 'Enviar solicitud de cancelación',
                  validateFirst: validate, open: (t) async {
                final row = find.text('Toca para pedir su cancelación').first;
                await t.ensureVisible(row);
                await settle(t);
                await t.tap(row);
              }));
      testWidgets(
          'hoja de solicitar permiso$suffix',
          (t) => _expectReachableWithKeyboard(t,
              path: '/permits',
              action: 'Enviar solicitud',
              validateFirst: validate,
              open: (t) => t.tap(find.text('Solicitar permiso').last)));
    }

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

  group('Componentes: menús, selectores, avisos y escáner', () {
    /// En cada tamaño y escala: monta [path], abre el componente con [open] y comprueba que no
    /// desborde, que no recorte textos y que [actions] se puedan tocar.
    Future<void> check(
      WidgetTester tester, {
      required String path,
      required Future<void> Function(WidgetTester tester) open,
      required List<Finder> Function() actions,
    }) async {
      final problems = <String>{};
      for (final v in viewports) {
        for (final s in const [1.0, 2.0]) {
          applyViewport(tester, v, s);
          late final dynamic db;
          final errors = await _layoutErrors(() async {
            db = await pumpRoute(tester, auditedRoutes.firstWhere((r) => r.path == path));
            await open(tester);
            await settle(tester);
            for (final a in actions()) {
              if (a.hitTestable().evaluate().isEmpty)
                problems.add('$v x$s: ${a.describeMatch(Plurality.one)} no se puede tocar');
            }
            problems.addAll(_truncatedTexts(tester).map((t) => '$v x$s: $t'));
          });
          problems.addAll(errors.map((e) => '$v x$s: $e'));
          await tester.pumpWidget(const SizedBox());
          await db.close();
        }
      }
      resetViewport(tester);
      expect(problems, isEmpty);
    }

    testWidgets(
        'menú de idioma',
        (t) => check(t,
            path: '/login',
            open: (t) => t.tap(find.byType(LanguageButton)),
            actions: () => [find.byType(MenuItemButton).first, find.byType(MenuItemButton).last]));

    testWidgets(
        'selector de fecha',
        (t) => check(t,
            path: '/attendance/history',
            open: (t) => t.tap(find.byType(NxCampoFecha).first),
            actions: () => [find.text('ACEPTAR'), find.text('Cancelar')]));

    testWidgets(
        'selector de hora',
        (t) => check(t,
            path: '/permits',
            open: (t) async {
              await t.tap(find.text('Solicitar permiso').last);
              await settle(t);
              // Se toca la caja del campo (su ícono de reloj); la etiqueta no abre el selector.
              final field = find.byIcon(Icons.schedule);
              await t.ensureVisible(field);
              await settle(t);
              await t.tap(field);
            },
            actions: () => [find.text('ACEPTAR'), find.text('Cancelar')]));

    // Un aviso flotante no tapa la acción fija de abajo.
    testWidgets(
        'aviso flotante sobre la acción fija',
        (t) => check(t,
            path: '/vacations',
            open: (t) async {
              ScaffoldMessenger.of(t.element(find.byType(Scaffold).first))
                  .showSnackBar(const SnackBar(content: Text('Solicitud enviada.')));
            },
            actions: () => [find.text('Nueva solicitud'), find.text('Solicitud enviada.')]));

    testWidgets('escáner de QR: instrucción visible y Cancelar a la mano', (tester) async {
      final problems = <String>{};
      for (final v in viewports) {
        for (final s in textScales) {
          applyViewport(tester, v, s);
          final errors = await _layoutErrors(() async {
            await tester.pumpWidget(MaterialApp(
              locale: const Locale('es'),
              theme: buildLightTheme(),
              supportedLocales: AppLocalizations.supportedLocales,
              localizationsDelegates: AppLocalizations.localizationsDelegates,
              home: const QrScannerScreen(),
            ));
            await settle(tester);
            for (final label in ['Apunta al QR del centro', 'Cancelar']) {
              // Con letra grande la instrucción puede ocupar más líneas que su franja y se desplaza:
              // basta con que se vea su inicio.
              if (find.text(label).hitTestable(at: const Alignment(0, -0.8)).evaluate().isEmpty) {
                problems.add('$v x$s: «$label» no visible');
              }
            }
          });
          problems.addAll(errors.map((e) => '$v x$s: $e'));
          await tester.pumpWidget(const SizedBox());
        }
      }
      resetViewport(tester);
      expect(problems, isEmpty);
    });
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
    expect(_truncatedTexts(tester), isEmpty);
  });
}
