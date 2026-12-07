import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/src/features/admin_permits/application/admin_permits_controller.dart';
import 'package:nexus_time_clock/src/features/admin_permits/data/admin_permit_repository.dart';
import 'package:nexus_time_clock/src/features/admin_permits/domain/admin_permit_models.dart';

/// Bandeja simulada: una solicitud pendiente; resolver responde [resolveStatus] (200 o 409).
class _FakeRepo extends AdminPermitRepository {
  _FakeRepo({this.resolveStatus = 200}) : super(Dio());

  final int resolveStatus;
  final decisions = <bool>[];
  var pendingCalls = 0;

  @override
  Future<PagedPermits> pending({int page = 0, int size = 20}) async {
    pendingCalls++;
    return PagedPermits.fromJson(const {
      'content': [
        {
          'id': 'p1',
          'userName': 'Ada Lovelace',
          'employeeCode': 'EMP-1',
          'type': 'LATE_ARRIVAL',
          'reason': 'MEDICO',
          'startDate': '2026-12-08',
          'endDate': '2026-12-08',
          'days': 1,
          'timeAt': '10:30:00',
          'status': 'PENDING',
          'payStatus': 'PENDING_REVIEW',
          'notes': 'Cita en el IMSS',
          'requestedByEmployee': true,
        },
      ],
      'page': 0,
      'totalElements': 1,
    });
  }

  @override
  Future<void> resolve(String id, {required bool approve, String? note}) async {
    if (resolveStatus == 409) {
      final options = RequestOptions(path: '/permits/$id/resolve');
      throw DioException(requestOptions: options, response: Response(requestOptions: options, statusCode: 409));
    }
    decisions.add(approve);
  }
}

void main() {
  test('la bandeja carga las solicitudes pendientes con quién las pidió', () async {
    final repo = _FakeRepo();
    final container = ProviderContainer(overrides: [adminPermitRepositoryProvider.overrideWithValue(repo)]);
    addTearDown(container.dispose);

    await container.read(adminPermitsControllerProvider.notifier).load();
    final state = container.read(adminPermitsControllerProvider);
    expect(state.items, hasLength(1));
    final item = state.items.single;
    expect(item.userName, 'Ada Lovelace');
    expect(item.isPending, isTrue);
    expect(item.permit.shortTime, '10:30');
    expect(state.hasMore, isFalse);
  });

  test('aprobar recarga la bandeja; un 409 se informa como conflicto', () async {
    final ok = _FakeRepo();
    final c1 = ProviderContainer(overrides: [adminPermitRepositoryProvider.overrideWithValue(ok)]);
    addTearDown(c1.dispose);
    final controller = c1.read(adminPermitsControllerProvider.notifier);
    await controller.load();
    final before = ok.pendingCalls;
    final item = c1.read(adminPermitsControllerProvider).items.single;
    expect(await controller.resolve(item, approve: true), PermitResolveOutcome.resolved);
    expect(ok.decisions, [true]);
    expect(ok.pendingCalls, greaterThan(before));

    final conflict = _FakeRepo(resolveStatus: 409);
    final c2 = ProviderContainer(overrides: [adminPermitRepositoryProvider.overrideWithValue(conflict)]);
    addTearDown(c2.dispose);
    final controller2 = c2.read(adminPermitsControllerProvider.notifier);
    await controller2.load();
    final item2 = c2.read(adminPermitsControllerProvider).items.single;
    expect(await controller2.resolve(item2, approve: true), PermitResolveOutcome.conflict);
  });
}
