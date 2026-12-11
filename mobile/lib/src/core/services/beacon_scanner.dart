import 'dart:async';

import 'package:flutter_blue_plus/flutter_blue_plus.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../features/attendance/domain/beacon_sighting.dart';

/// Resultado de buscar los beacons del centro.
enum BeaconScanStatus {
  /// Se vio al menos uno de los beacons buscados.
  found,

  /// Bluetooth encendido, pero ninguno de los beacons buscados apareció a tiempo.
  notFound,

  /// Bluetooth apagado o sin permiso: no se pudo buscar.
  bluetoothOff,

  /// El dispositivo no tiene Bluetooth de baja energía.
  unsupported,
}

class BeaconScanResult {
  const BeaconScanResult(this.status, this.sightings);

  final BeaconScanStatus status;

  /// Beacons Eddystone-UID vistos durante la búsqueda (los del centro y otros cercanos).
  final List<BeaconSighting> sightings;
}

/// Busca beacons Eddystone-UID por Bluetooth (V42). Termina en cuanto ve uno de [wanted] o al
/// agotar [timeout]. La app solo escanea si el centro exige beacon; el servidor decide.
class BeaconScanner {
  static const _eddystoneShort = 'feaa';
  static const _eddystoneLong = '0000feaa-0000-1000-8000-00805f9b34fb';

  Future<BeaconScanResult> scan({
    required Set<String> wanted,
    Duration timeout = const Duration(seconds: 8),
  }) async {
    if (!await FlutterBluePlus.isSupported) {
      return const BeaconScanResult(BeaconScanStatus.unsupported, []);
    }
    final adapter = await FlutterBluePlus.adapterState
        .where((s) => s != BluetoothAdapterState.unknown)
        .first
        .timeout(const Duration(seconds: 3), onTimeout: () => BluetoothAdapterState.unknown);
    if (adapter != BluetoothAdapterState.on) {
      return const BeaconScanResult(BeaconScanStatus.bluetoothOff, []);
    }

    final seen = <String, BeaconSighting>{};
    final done = Completer<void>();
    final sub = FlutterBluePlus.scanResults.listen((results) {
      for (final r in results) {
        r.advertisementData.serviceData.forEach((uuid, data) {
          final id = uuid.toString().toLowerCase();
          if (id != _eddystoneShort && id != _eddystoneLong) return;
          final sighting = parseEddystoneUid(data, rssi: r.rssi);
          if (sighting == null) return;
          seen[sighting.key] = sighting;
          if (wanted.contains(sighting.key) && !done.isCompleted) done.complete();
        });
      }
    });
    try {
      await FlutterBluePlus.startScan(withServices: [Guid(_eddystoneShort)], timeout: timeout);
      await Future.any([done.future, Future<void>.delayed(timeout)]);
    } catch (_) {
      // Permiso denegado o Bluetooth apagado a mitad de la búsqueda.
      return BeaconScanResult(BeaconScanStatus.bluetoothOff, seen.values.toList());
    } finally {
      await sub.cancel();
      try {
        await FlutterBluePlus.stopScan();
      } catch (_) {}
    }
    final found = seen.keys.any(wanted.contains);
    return BeaconScanResult(found ? BeaconScanStatus.found : BeaconScanStatus.notFound, seen.values.toList());
  }
}

final beaconScannerProvider = Provider<BeaconScanner>((ref) => BeaconScanner());
