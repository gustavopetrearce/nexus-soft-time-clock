/// Registro de asistencia devuelto por el historial propio (RF-05, HU-16).
///
/// Refleja el DTO `AttendanceSummaryResponse` del backend (`GET /attendance/me`): no trae
/// ids ni coordenadas, solo fecha/hora de servidor, tipo de evento, estado (+ motivo de
/// rechazo), el nombre del centro de trabajo y, en los descansos, su categoría.
class AttendanceRecord {
  const AttendanceRecord({
    required this.eventType,
    required this.status,
    required this.serverTime,
    required this.workCenter,
    this.rejectionReason,
    this.cancelReason,
    this.breakTypeId,
    this.breakTypeLabel,
  });

  final String eventType;
  final String status;
  final DateTime serverTime;
  final String workCenter;
  final String? rejectionReason;

  /// Causa (texto libre) con la que un supervisor canceló la marca; solo si [isCancelled].
  final String? cancelReason;

  /// Categoría del descanso (V30) en INICIO/FIN_DESCANSO; `null` si no tiene.
  final String? breakTypeId;

  /// Etiqueta de esa categoría ("Comida"); `null` si no tiene.
  final String? breakTypeLabel;

  bool get isAccepted => status == 'ACCEPTED';
  bool get isRejected => status == 'REJECTED';

  /// Cancelada por un supervisor tras registrarse: ya no cuenta como asistencia.
  bool get isCancelled => status == 'CANCELLED';

  /// Cuenta para el estado de la jornada: aceptada o aún en revisión (no rechazada ni cancelada).
  bool get countsAsAttendance => status == 'ACCEPTED' || status == 'PENDING_REVIEW';

  factory AttendanceRecord.fromJson(Map<String, dynamic> json) => AttendanceRecord(
        eventType: json['eventType'] as String,
        status: json['status'] as String,
        serverTime: DateTime.parse(json['serverTime'] as String).toLocal(),
        workCenter: (json['workCenter'] as String?) ?? '—',
        rejectionReason: json['rejectionReason'] as String?,
        cancelReason: json['cancelReason'] as String?,
        breakTypeId: json['breakTypeId'] as String?,
        breakTypeLabel: json['breakTypeLabel'] as String?,
      );
}

/// Convierte un código enum (`OUT_OF_GEOFENCE`) en texto legible (`Out of geofence`) como respaldo
/// para códigos sin traducción. Las etiquetas traducidas están en `attendance_l10n.dart`.
String prettifyCode(String code) {
  final words = code.toLowerCase().replaceAll('_', ' ').trim();
  return words.isEmpty ? code : words[0].toUpperCase() + words.substring(1);
}
