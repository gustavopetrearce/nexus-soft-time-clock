import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/src/features/attendance/domain/attendance_operation.dart';
import 'package:nexus_time_clock/src/features/attendance/domain/beacon_sighting.dart';

void main() {
  group('parseEddystoneUid', () {
    final uid = <int>[
      0x00, 0xEB, // marco UID, potencia
      0xED, 0xD1, 0xEB, 0xEA, 0xC0, 0x4E, 0x5D, 0xEF, 0xA0, 0x17, // namespace
      0x01, 0x23, 0x45, 0x67, 0x89, 0xAB, // instancia
      0x00, 0x00, // reservados
    ];

    test('lee namespace e instancia en hexadecimal minúscula', () {
      final b = parseEddystoneUid(uid, rssi: -62)!;
      expect(b.namespaceId, 'edd1ebeac04e5defa017');
      expect(b.instanceId, '0123456789ab');
      expect(b.rssi, -62);
      expect(b.key, 'edd1ebeac04e5defa017:0123456789ab');
    });

    test('ignora otros marcos Eddystone (URL = 0x10)', () {
      expect(parseEddystoneUid([0x10, ...uid.skip(1)]), isNull);
    });

    test('ignora marcos incompletos', () {
      expect(parseEddystoneUid(uid.sublist(0, 10)), isNull);
    });
  });

  test('la operación solo envía beacons si los hay', () {
    AttendanceOperation op(List<BeaconSighting> beacons) => AttendanceOperation(
          operationUuid: 'op-1',
          workSiteId: 'site-1',
          qrToken: 'qr',
          latitude: 19.4,
          longitude: -99.1,
          accuracyM: 8,
          eventType: 'ENTRADA',
          source: 'ONLINE',
          beacons: beacons,
        );

    expect(op(const []).toJson().containsKey('beacons'), isFalse);
    final json = op(const [BeaconSighting(namespaceId: 'edd1ebeac04e5defa017', instanceId: '0123456789ab', rssi: -70)])
        .toJson();
    expect(json['beacons'], [
      {'namespaceId': 'edd1ebeac04e5defa017', 'instanceId': '0123456789ab', 'rssi': -70},
    ]);
  });
}
