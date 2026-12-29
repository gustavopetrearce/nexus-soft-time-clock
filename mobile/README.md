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

## Ambientes (flavors)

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

En iOS los flavors son los esquemas `dev` y `prod` de Xcode (configuraciones `Debug|Profile|Release-<flavor>`).
`dev` usa `com.condor.nexussoft.timeclock.dev` ("Nexus Time DEV") y `prod` el bundle publicado
(`com.condor.nexussoft.timeclock`, "Nexus Time Clock"). Cada configuración fija `FLAVOR`, así que un
archive desde Xcode apunta al API correcto aunque el último `flutter` se haya corrido con otro flavor.
App Store: archivar siempre con el esquema `prod`.

```bash
flutter build ipa --flavor prod   # App Store
flutter build ipa --flavor dev    # TestFlight de la app DEV
```

Cuando se habilite Firebase, cada flavor llevará su `google-services.json` en
`android/app/src/<flavor>/`.


## Aviso de nueva versión

Al abrir la app (y al volver tras 10 minutos fuera) se consulta `GET /api/v1/app-version` y se
compara con la versión instalada (`lib/src/features/app_update/`). Sin red no avisa ni bloquea.

Se configura con variables del backend, sin publicar la app. Vacías = sin aviso:

| Variable | Efecto en las versiones anteriores a ese número |
|---|---|
| `APP_ANDROID_LATEST`, `APP_IOS_LATEST` | «Hay una nueva versión», con **Actualizar** y **Después** (hasta mañana) |
| `APP_ANDROID_MINIMUM`, `APP_IOS_MINIMUM` | «Actualiza la app para continuar»: no pueden checar hasta actualizar |

Al publicar: subir `version:` en `pubspec.yaml`, esperar a que la versión **ya se pueda descargar**
en esa tienda y solo entonces cambiar su variable y redesplegar el backend. En producción van en las
variables del stack de Portainer; en dev, en las variables de GitHub Actions (el deploy reemplaza
las del stack). La mínima, solo para fallos graves.

La app dev también abre la ficha de producción: la dev no está en las tiendas.
