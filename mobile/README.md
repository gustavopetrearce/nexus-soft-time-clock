# Nexus Soft Time Clock — App móvil (Flutter)

App de empleados **offline-first**. Estructura **feature-first** con Clean Architecture por feature.

## Estructura

```
lib/
├── main.dart                 # entry point (ProviderScope)
├── l10n/                     # internacionalización (arb → gen-l10n)
└── src/
    ├── app/                  # App raíz, router (GoRouter), tema (Material 3)
    ├── core/                 # (próximas iteraciones) red Dio, storage seguro, errores
    └── features/
        └── home/
            └── presentation/ # HomeScreen (placeholder)
```

Cada feature seguirá `data / domain / presentation` (Clean Architecture) con Riverpod
para estado, Drift para persistencia local y Dio para red.

## Requisitos

- Flutter (última estable) — **no instalado en el entorno de generación**, verificar localmente.

## Comandos

```bash
flutter pub get
flutter gen-l10n           # genera AppLocalizations desde lib/l10n/*.arb
dart run build_runner build --delete-conflicting-outputs   # freezed/json/riverpod/drift
flutter analyze
flutter test
flutter run
```

## Ambientes (flavors de Android)

| Flavor | applicationId | Nombre | API |
|---|---|---|---|
| `dev` | `com.condor.nexussoft.timeclock.dev` | Nexus Time DEV | `https://nexustime-dev.i-condor.com/api/v1` |
| `prod` | `com.condor.nexussoft.timeclock` | Nexus Soft Time Clock | `https://nexustime.i-condor.com/api/v1` |

Son dos apps independientes: se instalan a la vez y cada una tiene su propio almacenamiento
(sesión, BD local y cola offline). `flutter run` sin `--flavor` usa `dev` (`default-flavor`
en `pubspec.yaml`).

```bash
flutter run --flavor dev
flutter build apk --flavor dev --release
flutter build appbundle --flavor prod --release   # Play Store: siempre --flavor prod
```

`--dart-define=API_BASE_URL=http://10.0.2.2:8080/api/v1` sobrescribe la URL del flavor,
por ejemplo para usar un backend local desde el emulador.

Cuando se habilite Firebase, cada flavor llevará su `google-services.json` en
`android/app/src/<flavor>/`.
