---
name: flutter
description: Aplicación móvil Flutter, Riverpod, GoRouter, Dio, Drift y offline-first.
---

# flutter

- Conserva features y capas en mobile/lib/src. Riverpod para estado e inyección, GoRouter para navegación, Dio para red y Drift para persistencia.
- Respeta el SDK fijado en CI (3.44.8 en la auditoría), pubspec, serialización manual, gen-l10n y codegen de Drift. No introduzcas otros gestores de estado.
- Persiste UUID antes del envío, conserva cola y evidencias; distingue fallos de transporte, HTTP y rechazo de negocio. No declares aceptación sin veredicto del servidor.
- Respeta permisos de cámara, ubicación, Bluetooth y autenticación local. Guarda credenciales en secure storage. No registres tokens ni ubicación sensible.
- Desde mobile: `flutter pub get`, `flutter gen-l10n`, `dart run build_runner build` cuando aplique, `flutter analyze`, `flutter test`. Conserva flavors dev/prod.
- Responsive: `test/responsive_regression_test.dart` monta las 13 rutas (arnés `test/support/responsive_harness.dart`) en la matriz de tamaños, insets, escala de texto 1.0–2.0, inglés y tema oscuro, y comprueba con teclado que la acción de cada formulario y hoja se pueda tocar (`hitTestable`, no solo `findsOneWidget`). Una ruta o hoja nueva se agrega ahí. Lo de la derecha de `NxListaFila` toma ≤ 40 % de la fila; el encabezado fijo de `NxHoja` ≤ 30 % y el pie ≤ 50 % del alto; los chips de estado se parten en 2 líneas antes de recortarse.
- Avisos de turno: `shift_live_plan.dart` decide (función pura, con prueba) y `shift_live_sync.dart` aplica: Live Activity en iOS por el canal `nexus/live_activity` (extensión `ios/ShiftActivity`, iOS 16.2+, xcconfig propio sin Pods), notificación fija con cronómetro en Android y avisos con `flutter_local_notifications` (inexactos, sin permiso de alarma exacta). Un fallo de plataforma se ignora. Un target nuevo de iOS necesita las 6 configuraciones dev/prod y su fase «Embed Foundation Extensions» antes de «Thin Binary».
- Fuentes: mobile/pubspec.yaml, mobile/lib/src/features/attendance/data/attendance_sync_service.dart y .github/workflows/ci.yml.
