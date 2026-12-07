import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../data/admin_permit_repository.dart';
import '../domain/admin_permit_models.dart';

/// Error de la bandeja; la pantalla lo traduce al idioma activo.
enum AdminPermitsError { load, loadMore }

/// Resultado de resolver. `conflict` es el 409: otra persona ya la resolvió o, al aprobar, se
/// traslapa con un permiso ya aprobado del mismo tipo. La hoja lo avisa sin perder la nota.
enum PermitResolveOutcome { resolved, conflict, failed }

/// Bandeja de permisos por resolver, paginada por append ("Cargar más"), como la de vacaciones.
class AdminPermitsState {
  const AdminPermitsState({
    this.items = const [],
    this.loading = false,
    this.loadingMore = false,
    this.error,
    this.page = 0,
    this.total = 0,
  });

  final List<AdminPermit> items;
  final bool loading;
  final bool loadingMore;
  final AdminPermitsError? error;
  final int page;
  final int total;

  bool get hasMore => items.length < total;

  AdminPermitsState copyWith({
    List<AdminPermit>? items,
    bool? loading,
    bool? loadingMore,
    Object? error = _sentinel,
    int? page,
    int? total,
  }) =>
      AdminPermitsState(
        items: items ?? this.items,
        loading: loading ?? this.loading,
        loadingMore: loadingMore ?? this.loadingMore,
        error: identical(error, _sentinel) ? this.error : error as AdminPermitsError?,
        page: page ?? this.page,
        total: total ?? this.total,
      );

  static const _sentinel = Object();
}

class AdminPermitsController extends Notifier<AdminPermitsState> {
  static const _pageSize = 20;

  @override
  AdminPermitsState build() {
    // Carga inicial diferida para no disparar la petición dentro de build().
    Future.microtask(load);
    return const AdminPermitsState(loading: true);
  }

  AdminPermitRepository get _repo => ref.read(adminPermitRepositoryProvider);

  Future<void> load() async {
    state = state.copyWith(loading: true, error: null);
    try {
      final result = await _repo.pending(size: _pageSize);
      state = state.copyWith(items: result.content, total: result.totalElements, page: 0, loading: false);
    } catch (_) {
      state = state.copyWith(loading: false, error: AdminPermitsError.load);
    }
  }

  Future<void> loadMore() async {
    if (state.loadingMore || !state.hasMore) return;
    final nextPage = state.page + 1;
    state = state.copyWith(loadingMore: true);
    try {
      final result = await _repo.pending(page: nextPage, size: _pageSize);
      state = state.copyWith(
        items: [...state.items, ...result.content],
        total: result.totalElements,
        page: nextPage,
        loadingMore: false,
      );
    } catch (_) {
      state = state.copyWith(loadingMore: false, error: AdminPermitsError.loadMore);
    }
  }

  /// Aprueba o rechaza una solicitud y recarga la bandeja.
  Future<PermitResolveOutcome> resolve(AdminPermit request, {required bool approve, String? note}) async {
    try {
      await _repo.resolve(request.id, approve: approve, note: note);
      await load();
      return PermitResolveOutcome.resolved;
    } catch (e) {
      if (e is DioException && e.response?.statusCode == 409) {
        await load();
        return PermitResolveOutcome.conflict;
      }
      return PermitResolveOutcome.failed;
    }
  }
}

final adminPermitsControllerProvider =
    NotifierProvider<AdminPermitsController, AdminPermitsState>(AdminPermitsController.new);
