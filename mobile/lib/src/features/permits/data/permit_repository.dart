import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/dio_provider.dart';
import '../domain/permit_models.dart';

/// Permisos propios del colaborador. Los solicita él mismo, como las vacaciones: quedan pendientes
/// hasta que su supervisor, RR. HH. o el administrador los resuelve. Las incapacidades no se
/// solicitan: las registra RR. HH. desde el portal.
class PermitRepository {
  PermitRepository(this._dio);
  final Dio _dio;

  Future<List<MyPermit>> myPermits() async {
    final res = await _dio.get<List<dynamic>>('/me/permits');
    return (res.data ?? const []).cast<Map<String, dynamic>>().map(MyPermit.fromJson).toList();
  }

  /// Solicita un permiso propio. Fechas `yyyy-MM-dd`; [timeAt] `HH:mm` solo para entrada tarde o
  /// salida temprano; [endDate] solo para una falta. [notes] es obligatorio; 409 si se traslapa con
  /// otro permiso o solicitud del mismo tipo.
  Future<MyPermit> requestPermit({
    required String type,
    required String reason,
    required String startDate,
    String? endDate,
    String? timeAt,
    required String notes,
  }) async {
    final res = await _dio.post<Map<String, dynamic>>(
      '/me/permits',
      data: {
        'type': type,
        'reason': reason,
        'startDate': startDate,
        if (endDate != null) 'endDate': endDate,
        if (timeAt != null) 'timeAt': timeAt,
        'notes': notes,
      },
    );
    return MyPermit.fromJson(res.data ?? const {});
  }
}

final permitRepositoryProvider = Provider<PermitRepository>((ref) => PermitRepository(ref.read(dioProvider)));

/// Datos del usuario en sesión: se invalida en logout (ver `_clearUserScopedState`).
final myPermitsProvider = FutureProvider<List<MyPermit>>((ref) => ref.read(permitRepositoryProvider).myPermits());
