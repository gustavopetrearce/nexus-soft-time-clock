import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:package_info_plus/package_info_plus.dart';

import '../../core/i18n/locale_controller.dart';
import '../../core/network/dio_provider.dart';

/// Actualización disponible en la tienda. [required]: la versión instalada ya no se admite.
class AppUpdate {
  const AppUpdate({required this.version, required this.url, required this.required});

  final String version;
  final Uri url;
  final bool required;
}

/// Compara «1.1.10» con «1.1.9» número a número; ignora sufijos («-dev»). Negativo si [a] es anterior,
/// `null` si alguna no es una versión: ante la duda no se avisa ni se bloquea.
int? compareVersions(String a, String b) {
  final left = _parts(a);
  final right = _parts(b);
  if (left == null || right == null) return null;
  for (var i = 0; i < left.length || i < right.length; i++) {
    final diff = (i < left.length ? left[i] : 0) - (i < right.length ? right[i] : 0);
    if (diff != 0) return diff;
  }
  return 0;
}

List<int>? _parts(String version) {
  final match = RegExp(r'^\d{1,9}(\.\d{1,9})*').firstMatch(version.trim());
  return match?.group(0)!.split('.').map(int.parse).toList();
}

/// Decide con la respuesta de `GET /app-version` para una tienda; `null` = nada que avisar.
AppUpdate? updateFor(String installed, Map<String, dynamic> store) {
  final latest = store['latest'] as String? ?? '';
  final minimum = store['minimum'] as String? ?? '';
  final url = Uri.tryParse(store['url'] as String? ?? '');
  if (url == null || !url.isScheme('https')) return null;
  bool olderThan(String version) => (compareVersions(installed, version) ?? 0) < 0;
  if (olderThan(minimum)) {
    return AppUpdate(version: olderThan(latest) ? latest : minimum, url: url, required: true);
  }
  return olderThan(latest) ? AppUpdate(version: latest, url: url, required: false) : null;
}

/// Versión instalada (`versionName` / `CFBundleShortVersionString`).
final installedVersionProvider =
    FutureProvider<String>((ref) async => (await PackageInfo.fromPlatform()).version);

/// Aviso de nueva versión. Sin red o ante cualquier fallo no hay aviso: nunca debe impedir checar.
class AppUpdateController extends Notifier<AppUpdate?> {
  static const _key = 'app.updatePostponed';

  @override
  AppUpdate? build() => null;

  Future<void> check() async {
    final store = switch (defaultTargetPlatform) {
      TargetPlatform.android => 'android',
      TargetPlatform.iOS => 'ios',
      _ => null,
    };
    if (store == null) return;
    try {
      final installed = await ref.read(installedVersionProvider.future);
      final response = await ref.read(dioProvider).get<Map<String, dynamic>>(appVersionPath);
      final update = updateFor(installed, response.data![store] as Map<String, dynamic>);
      final postponed = update != null && !update.required && _postponedToday(update);
      state = postponed ? null : update;
    } catch (e) {
      if (e is! DioException) debugPrint('app-version: $e');
      state = null;
    }
  }

  /// «Después»: no se vuelve a mostrar esa versión hasta mañana.
  Future<void> postpone() async {
    final update = state;
    if (update == null || update.required) return;
    state = null;
    await ref.read(sharedPreferencesProvider).setString(_key, _stamp(update));
  }

  bool _postponedToday(AppUpdate update) =>
      ref.read(sharedPreferencesProvider).getString(_key) == _stamp(update);

  String _stamp(AppUpdate update) =>
      '${update.version}|${DateTime.now().toIso8601String().substring(0, 10)}';
}

final appUpdateControllerProvider =
    NotifierProvider<AppUpdateController, AppUpdate?>(AppUpdateController.new);
