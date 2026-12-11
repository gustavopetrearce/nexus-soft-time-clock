import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../../core/db/app_database.dart';
import '../../../core/i18n/locale_controller.dart';
import '../../../core/network/dio_provider.dart';
import '../domain/beacon_sighting.dart';

/// Política de registro del centro, ya resuelta la herencia empresa → centro en el backend.
class SitePolicy {
  const SitePolicy({
    required this.requirePhoto,
    required this.requireBiometric,
    this.gpsAccuracyMaxM,
    this.requireBeacon = false,
    this.beacons = const [],
  });

  final bool requirePhoto;
  final bool requireBiometric;
  final int? gpsAccuracyMaxM;

  /// El centro exige detectar uno de sus beacons Bluetooth al registrar (V42).
  final bool requireBeacon;

  /// Beacons del centro; solo vienen si los exige.
  final List<BeaconSighting> beacons;

  /// Sin política conocida no se exige nada: el servidor decidirá al recibir el registro.
  static const SitePolicy unknown = SitePolicy(requirePhoto: false, requireBiometric: false);
}

/// Consulta la política del centro y la cachea para poder aplicarla sin conexión.
///
/// La app la usa para pedir la foto *antes* de enviar; el veredicto sigue siendo del servidor
/// (RN-53). Si nunca se consultó este centro y no hay red, se ofrece la foto sin exigirla: es
/// preferible un rechazo explicable a bloquear un fichaje por una política que se desconoce.
///
/// Los beacons (V42) se cachean aparte, en preferencias, para no cambiar el esquema de la base
/// local: la exigencia de beacon también tiene que conocerse sin conexión.
class SitePolicyService {
  SitePolicyService(this._dio, this._db, [this._prefs]);

  static const _beaconKeyPrefix = 'attendance.siteBeacons.';

  final Dio _dio;
  final AppDatabase _db;
  final SharedPreferences? _prefs;

  Future<SitePolicy> forSite(String workSiteId) async {
    try {
      final res = await _dio.get<Map<String, dynamic>>('/attendance/site-policy/$workSiteId');
      final data = res.data!;
      final requireBeacon = data['requireBeacon'] as bool? ?? false;
      final beacons = (data['beacons'] as List<dynamic>? ?? const [])
          .cast<Map<String, dynamic>>()
          .map(BeaconSighting.fromJson)
          .toList();
      final policy = SitePolicy(
        requirePhoto: data['requirePhoto'] as bool? ?? false,
        requireBiometric: data['requireBiometric'] as bool? ?? false,
        gpsAccuracyMaxM: data['gpsAccuracyMaxM'] as int?,
        requireBeacon: requireBeacon,
        beacons: beacons,
      );
      await _db.saveSitePolicy(
        workSiteId,
        policy.requirePhoto,
        policy.requireBiometric,
        policy.gpsAccuracyMaxM,
      );
      await _prefs?.setString(
        '$_beaconKeyPrefix$workSiteId',
        jsonEncode({'required': requireBeacon, 'beacons': [for (final b in beacons) b.toJson()]}),
      );
      return policy;
    } on DioException {
      final cached = await _db.sitePolicy(workSiteId);
      if (cached == null) {
        return SitePolicy.unknown;
      }
      final beacons = _cachedBeacons(workSiteId);
      return SitePolicy(
        requirePhoto: cached.requirePhoto,
        requireBiometric: cached.requireBiometric,
        gpsAccuracyMaxM: cached.gpsAccuracyMaxM,
        requireBeacon: beacons.$1,
        beacons: beacons.$2,
      );
    }
  }

  (bool, List<BeaconSighting>) _cachedBeacons(String workSiteId) {
    final raw = _prefs?.getString('$_beaconKeyPrefix$workSiteId');
    if (raw == null) return (false, const []);
    try {
      final json = jsonDecode(raw) as Map<String, dynamic>;
      return (
        json['required'] as bool? ?? false,
        (json['beacons'] as List<dynamic>? ?? const [])
            .cast<Map<String, dynamic>>()
            .map(BeaconSighting.fromJson)
            .toList(),
      );
    } catch (_) {
      return (false, const []);
    }
  }
}

final sitePolicyServiceProvider = Provider<SitePolicyService>((ref) {
  // Las preferencias se inyectan en main(); en pruebas que no las proveen, la política de beacons
  // simplemente no se cachea.
  SharedPreferences? prefs;
  try {
    prefs = ref.read(sharedPreferencesProvider);
  } catch (_) {
    prefs = null;
  }
  return SitePolicyService(ref.read(dioProvider), ref.read(appDatabaseProvider), prefs);
});
