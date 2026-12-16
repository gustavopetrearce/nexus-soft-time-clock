import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/dio_provider.dart';

/// Una aparición de turno ya fechada (`GET /attendance/me/upcoming-shifts`).
class UpcomingShift {
  const UpcomingShift({required this.name, required this.start, required this.end});

  final String name;
  final DateTime start;
  final DateTime end;

  factory UpcomingShift.fromJson(Map<String, dynamic> json) => UpcomingShift(
        name: json['name'] as String,
        start: DateTime.parse(json['startsAt'] as String).toLocal(),
        end: DateTime.parse(json['endsAt'] as String).toLocal(),
      );
}

/// Turnos propios de las próximas 24 h, ordenados por inicio.
class UpcomingShiftService {
  UpcomingShiftService(this._dio);

  final Dio _dio;

  Future<List<UpcomingShift>> upcoming() async {
    final res = await _dio.get<List<dynamic>>('/attendance/me/upcoming-shifts');
    return (res.data ?? const []).cast<Map<String, dynamic>>().map(UpcomingShift.fromJson).toList();
  }
}

final upcomingShiftServiceProvider =
    Provider<UpcomingShiftService>((ref) => UpcomingShiftService(ref.watch(dioProvider)));
