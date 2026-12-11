/// Beacon Bluetooth Eddystone-UID visto al registrar (V42). Se envía tal cual al servidor, que
/// lo compara con los beacons dados de alta en el centro.
class BeaconSighting {
  const BeaconSighting({required this.namespaceId, required this.instanceId, this.rssi});

  /// 10 bytes en hexadecimal minúscula (20 caracteres).
  final String namespaceId;

  /// 6 bytes en hexadecimal minúscula (12 caracteres).
  final String instanceId;
  final int? rssi;

  String get key => '$namespaceId:$instanceId';

  Map<String, dynamic> toJson() => {
        'namespaceId': namespaceId,
        'instanceId': instanceId,
        if (rssi != null) 'rssi': rssi,
      };

  factory BeaconSighting.fromJson(Map<String, dynamic> json) => BeaconSighting(
        namespaceId: (json['namespaceId'] as String).toLowerCase(),
        instanceId: (json['instanceId'] as String).toLowerCase(),
        rssi: json['rssi'] as int?,
      );
}

String _hex(List<int> bytes) => bytes.map((b) => (b & 0xff).toRadixString(16).padLeft(2, '0')).join();

/// Lee un marco Eddystone-UID de los datos de servicio 0xFEAA: tipo 0x00, potencia, 10 bytes de
/// namespace y 6 de instancia. Devuelve `null` si es otro tipo de marco (URL, TLM, EID) o está
/// incompleto.
BeaconSighting? parseEddystoneUid(List<int> serviceData, {int? rssi}) {
  if (serviceData.length < 18 || serviceData[0] != 0x00) {
    return null;
  }
  return BeaconSighting(
    namespaceId: _hex(serviceData.sublist(2, 12)),
    instanceId: _hex(serviceData.sublist(12, 18)),
    rssi: rssi,
  );
}
