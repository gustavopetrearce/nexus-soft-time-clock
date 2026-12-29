import 'dart:io';

import 'package:device_info_plus/device_info_plus.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:uuid/uuid.dart';

import 'secure_read.dart';

/// Identidad estable del dispositivo para device binding (RF-28, RN-27).
///
/// Genera y persiste un identificador propio la primera vez (get-or-create) en el
/// almacenamiento seguro, y expone los metadatos (plataforma/modelo/OS) que el backend
/// usa al enrolar el dispositivo. El identificador vive mientras la app no se desinstale;
/// no depende de IDs de hardware (privacidad) sino de un UUID generado localmente.
class DeviceIdentity {
  const DeviceIdentity({
    required this.deviceId,
    required this.platform,
    this.model,
    this.osVersion,
  });

  final String deviceId;
  final String platform; // ANDROID | IOS | WEB
  final String? model;
  final String? osVersion;
}

class DeviceIdentityStore {
  DeviceIdentityStore(this._storage, this._deviceInfo);

  final FlutterSecureStorage _storage;
  final DeviceInfoPlugin _deviceInfo;
  static const _deviceIdKey = 'nexus.deviceId';
  static const _uuid = Uuid();

  Future<DeviceIdentity>? _current;

  /// Devuelve la identidad del dispositivo, creándola la primera vez. Las llamadas simultáneas
  /// comparten la misma lectura: por separado, cada una crearía un identificador distinto.
  Future<DeviceIdentity> current() => _current ??= _load().onError<Object>((e, stack) {
        _current = null;
        Error.throwWithStackTrace(e, stack);
      });

  Future<DeviceIdentity> _load() async {
    var deviceId = await readOrDiscard(_storage, _deviceIdKey);
    if (deviceId == null || deviceId.isEmpty) {
      deviceId = _uuid.v4();
      await _storage.write(key: _deviceIdKey, value: deviceId);
    }

    final info = await _readInfo();
    return DeviceIdentity(
      deviceId: deviceId,
      platform: info.$1,
      model: info.$2,
      osVersion: info.$3,
    );
  }

  /// (platform, model, osVersion). Tolerante a fallos: si device_info no responde, igual
  /// se enrola con la plataforma del SO y sin modelo/OS.
  Future<(String, String?, String?)> _readInfo() async {
    try {
      if (Platform.isAndroid) {
        final a = await _deviceInfo.androidInfo;
        return ('ANDROID', '${a.manufacturer} ${a.model}'.trim(), 'Android ${a.version.release}');
      }
      if (Platform.isIOS) {
        final i = await _deviceInfo.iosInfo;
        return ('IOS', i.utsname.machine, '${i.systemName} ${i.systemVersion}');
      }
    } catch (_) {
      // Ignorado: el enrolamiento no debe fallar por metadatos opcionales.
    }
    final platform = Platform.isIOS ? 'IOS' : Platform.isAndroid ? 'ANDROID' : 'WEB';
    return (platform, null, null);
  }
}

final deviceIdentityStoreProvider = Provider<DeviceIdentityStore>(
  (ref) => DeviceIdentityStore(const FlutterSecureStorage(), DeviceInfoPlugin()),
);
