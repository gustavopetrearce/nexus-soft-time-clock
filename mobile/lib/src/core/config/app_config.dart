import 'package:flutter/services.dart' show appFlavor;

/// Ambiente al que apunta el build. Lo fija el flavor de Android (`--flavor dev|prod`);
/// sin flavor (p. ej. `flutter test`) se asume dev.
enum AppEnvironment { dev, prod }

/// Configuración de entorno.
///
/// La URL del API sale del flavor. `--dart-define=API_BASE_URL=...` la sobrescribe
/// (útil para un backend local; en el emulador de Android, 10.0.2.2 apunta al host).
class AppConfig {
  static AppEnvironment get environment =>
      appFlavor == 'prod' ? AppEnvironment.prod : AppEnvironment.dev;

  static const String _apiBaseUrlOverride = String.fromEnvironment('API_BASE_URL');

  static String get apiBaseUrl => _apiBaseUrlOverride.isNotEmpty
      ? _apiBaseUrlOverride
      : switch (environment) {
          AppEnvironment.prod => 'https://nexustime.i-condor.com/api/v1',
          AppEnvironment.dev => 'https://nexustime-dev.i-condor.com/api/v1',
        };
}
