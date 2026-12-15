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
- Fuentes: mobile/pubspec.yaml, mobile/lib/src/features/attendance/data/attendance_sync_service.dart y .github/workflows/ci.yml.
