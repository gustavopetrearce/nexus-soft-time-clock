import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/dio_provider.dart';

/// Aviso de la bandeja del usuario (GET /notifications/me). Título y cuerpo vienen del servidor.
class AppNotice {
  const AppNotice({required this.type, required this.title, required this.body, required this.read, this.createdAt});

  factory AppNotice.fromJson(Map<String, dynamic> json) => AppNotice(
        type: json['type'] as String? ?? '',
        title: json['title'] as String? ?? '',
        body: json['body'] as String? ?? '',
        read: json['status'] == 'READ',
        createdAt: DateTime.tryParse(json['createdAt'] as String? ?? '')?.toLocal(),
      );

  final String type;
  final String title;
  final String body;
  final bool read;
  final DateTime? createdAt;
}

class NotificationRepository {
  NotificationRepository(this._dio);
  final Dio _dio;

  // ponytail: solo la primera página (50); paginar si alguien acumula más.
  Future<List<AppNotice>> mine() async {
    final res = await _dio.get<Map<String, dynamic>>('/notifications/me', queryParameters: {'size': 50});
    return ((res.data?['content'] as List<dynamic>?) ?? const [])
        .cast<Map<String, dynamic>>()
        .map(AppNotice.fromJson)
        .toList();
  }

  Future<int> unreadCount() async {
    final res = await _dio.get<Map<String, dynamic>>('/notifications/me/unread-count');
    return (res.data?['count'] as num?)?.toInt() ?? 0;
  }

  Future<void> markAllRead() => _dio.post<void>('/notifications/me/read');
}

final notificationRepositoryProvider =
    Provider<NotificationRepository>((ref) => NotificationRepository(ref.read(dioProvider)));

/// Datos del usuario en sesión: se invalidan en logout (ver `_clearUserScopedState`).
final myNoticesProvider = FutureProvider<List<AppNotice>>((ref) => ref.read(notificationRepositoryProvider).mine());

/// Sin leer, para el globo de la campana. Si falla (sin red) no hay globo.
final unreadNoticesProvider = FutureProvider<int>((ref) async {
  try {
    return await ref.read(notificationRepositoryProvider).unreadCount();
  } catch (_) {
    return 0;
  }
});
