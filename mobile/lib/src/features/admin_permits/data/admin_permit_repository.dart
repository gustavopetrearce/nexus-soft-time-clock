import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/dio_provider.dart';
import '../domain/admin_permit_models.dart';

/// Bandeja de permisos del tenant (V40): solicitudes de los colaboradores por resolver. El backend
/// protege todo con `permit:manage` (admin, RR. HH., supervisor).
class AdminPermitRepository {
  AdminPermitRepository(this._dio);
  final Dio _dio;

  Future<PagedPermits> pending({int page = 0, int size = 20}) async {
    final res = await _dio.get<Map<String, dynamic>>(
      '/permits',
      queryParameters: {'page': page, 'size': size, 'status': 'PENDING'},
    );
    return PagedPermits.fromJson(res.data!);
  }

  Future<void> resolve(String id, {required bool approve, String? note}) async {
    await _dio.patch<Map<String, dynamic>>(
      '/permits/$id/resolve',
      data: {
        'resolution': approve ? 'APPROVED' : 'REJECTED',
        if (note != null && note.isNotEmpty) 'note': note,
      },
    );
  }
}

final adminPermitRepositoryProvider =
    Provider<AdminPermitRepository>((ref) => AdminPermitRepository(ref.read(dioProvider)));
