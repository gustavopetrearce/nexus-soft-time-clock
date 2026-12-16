import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/db/app_database.dart';
import '../data/attendance_history_service.dart';
import '../data/break_type_service.dart';
import '../domain/attendance_record.dart';
import '../domain/break_type.dart';

/// Marcación que sigue en la cola local («Pendiente de enviar», RN-53): aún no tiene hora del
/// servidor, así que se muestra con la del dispositivo al registrarla.
class LocalPendingRecord {
  const LocalPendingRecord({required this.eventType, required this.deviceTime, this.breakTypeId});

  final String eventType;
  final DateTime deviceTime;

  /// Categoría del descanso, si es un INICIO_DESCANSO con categoría.
  final String? breakTypeId;
}

/// Categorías de descanso iniciadas hoy que aún no llegan al servidor: sin red, el selector las
/// marca como ya usadas para no ofrecer un segundo almuerzo que se rechazaría al sincronizar.
Set<String> breakTypesUsedOfflineToday(List<LocalPendingRecord> pending, DateTime now) {
  final startOfDay = DateTime(now.year, now.month, now.day);
  return {
    for (final p in pending)
      if (p.eventType == 'INICIO_DESCANSO' && p.breakTypeId != null && !p.deviceTime.isBefore(startOfDay))
        p.breakTypeId!,
  };
}

/// Operaciones aún por enviar, de la más reciente a la más antigua.
Future<List<LocalPendingRecord>> localPendingRecords(AppDatabase db) async {
  final rows = await db.pending();
  final out = <LocalPendingRecord>[];
  for (final row in rows) {
    try {
      final json = jsonDecode(row.payload) as Map<String, dynamic>;
      final epoch = json['deviceTimeEpochMs'] as int?;
      out.add(LocalPendingRecord(
        eventType: json['eventType'] as String,
        deviceTime: epoch == null ? row.createdAt : DateTime.fromMillisecondsSinceEpoch(epoch),
        breakTypeId: json['breakTypeId'] as String?,
      ),);
    } catch (_) {
      // Una fila ilegible no debe tumbar la pantalla: el sync la resolverá o la marcará.
    }
  }
  out.sort((a, b) => b.deviceTime.compareTo(a.deviceTime));
  return out;
}

/// Lo registrado hoy: el último registro válido del servidor (cabecera de P03) y el evento que
/// toca ahora (botón primary de P04).
class TodayAttendance {
  const TodayAttendance({this.lastRecord, this.lastPending, this.serverAvailable = true});

  /// Último registro del día que cuenta para la secuencia (aceptado o en revisión).
  final AttendanceRecord? lastRecord;

  /// Última marcación de hoy que sigue en la cola local.
  final LocalPendingRecord? lastPending;

  /// `false` si no se pudo consultar el historial (sin red): solo se conoce la cola local.
  final bool serverAvailable;

  /// `true` si lo más reciente de hoy es una marcación que sigue en la cola local.
  bool get _pendingIsLatest {
    final pending = lastPending;
    final record = lastRecord;
    return pending != null && (record == null || pending.deviceTime.isAfter(record.serverTime));
  }

  /// Evento más reciente de hoy, contando la cola local.
  String? get lastEventType => _pendingIsLatest ? lastPending!.eventType : lastRecord?.eventType;

  /// Hora del evento más reciente de hoy, contando la cola local.
  DateTime? get lastEventTime => _pendingIsLatest ? lastPending!.deviceTime : lastRecord?.serverTime;

  /// La entrada de hoy llegó con retardo y espera la aprobación del supervisor (V47): el servidor
  /// rechaza cualquier otra marca hasta que se decida, así que no se ofrecen.
  bool get awaitingLateApproval =>
      !_pendingIsLatest && lastRecord?.eventType == 'ENTRADA' && lastRecord?.status == 'PENDING_REVIEW';

  /// Hay un descanso iniciado sin cerrar.
  bool get breakOpen => lastEventType == 'INICIO_DESCANSO';

  /// Categoría del descanso abierto (el servidor la hereda al cerrarlo); `null` si no hay descanso
  /// abierto o no tiene categoría. Sin red sale de la cola local, que guarda la categoría elegida.
  String? get openBreakTypeId {
    if (!breakOpen) return null;
    return _pendingIsLatest ? lastPending!.breakTypeId : lastRecord?.breakTypeId;
  }

  /// Etiqueta del descanso abierto según el servidor; `null` si se inició sin red (se resuelve con
  /// las categorías en caché) o no tiene categoría.
  String? get openBreakLabel => breakOpen && !_pendingIsLatest ? lastRecord?.breakTypeLabel : null;

  /// Lo siguiente es la salida si hay una entrada (o un evento intermedio) sin cerrar.
  String get nextEvent {
    final last = lastEventType;
    return last == null || last == 'SALIDA' ? 'ENTRADA' : 'SALIDA';
  }
}

final todayAttendanceProvider = FutureProvider<TodayAttendance>((ref) async {
  final now = DateTime.now();
  final startOfDay = DateTime(now.year, now.month, now.day);
  final pending = (await localPendingRecords(ref.read(appDatabaseProvider)))
      .where((p) => !p.deviceTime.isBefore(startOfDay))
      .toList();
  try {
    final records = await ref.read(attendanceHistoryServiceProvider).myHistory(from: startOfDay, to: now, limit: 50);
    final valid = records.where((r) => r.countsAsAttendance && !r.serverTime.isBefore(startOfDay)).toList()
      ..sort((a, b) => b.serverTime.compareTo(a.serverTime));
    return TodayAttendance(
      lastRecord: valid.isEmpty ? null : valid.first,
      lastPending: pending.isEmpty ? null : pending.first,
    );
  } catch (_) {
    return TodayAttendance(lastPending: pending.isEmpty ? null : pending.first, serverAvailable: false);
  }
});

/// Categorías de descanso con su disponibilidad para hoy (V38), una por par de botones
/// "Inicio de X" / "Fin de X". Se recalcula con cada cambio del día (registro, sincronización).
/// Vacía si la empresa no define categorías: entonces se muestran los botones genéricos.
final breakOptionsProvider = FutureProvider.autoDispose<List<BreakOption>>((ref) async {
  await ref.watch(todayAttendanceProvider.future);
  final pending = await localPendingRecords(ref.read(appDatabaseProvider));
  return ref
      .read(breakTypeServiceProvider)
      .options(usedOffline: breakTypesUsedOfflineToday(pending, DateTime.now()));
});
