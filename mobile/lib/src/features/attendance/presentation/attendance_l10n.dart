import 'package:intl/intl.dart';

import '../../../core/i18n/l10n.dart';
import '../application/attendance_message.dart';
import '../domain/attendance_record.dart';

/// Textos de asistencia en el idioma activo: mensajes del controller, motivos de rechazo y
/// etiquetas de los registros del historial. Los códigos vienen del backend.
extension AttendanceL10n on AppLocalizations {
  String attendanceMessageText(AttendanceMessage message) => switch (message) {
        GpsUnavailableMessage() => attendanceGpsUnavailable,
        AcceptedMessage(:final eventType, :final serverTime, :final lateMinutes) => [
            registeredText(eventType, serverTime),
            if (lateMinutes != null) attendanceLate(lateMinutes),
          ].join(' '),
        InReviewMessage(:final eventType, :final serverTime, :final flags) => [
            registeredText(eventType, serverTime),
            flagText(flags),
            attendanceReviewNote,
          ].join(' '),
        RejectedLowAccuracyMessage() => rejectMsgLowGpsAccuracy,
        RejectedMessage(:final reason, :final eventType, :final distanceM) =>
          rejectionMessage(reason, eventType: eventType, distanceM: distanceM),
        NotRegisteredMessage(:final failure) => attendanceNotRegistered(failurePhrase(failure)),
        SavedOfflineMessage() => attendanceSavedOffline,
        SavedRetryingMessage(:final failure) => attendanceSavedRetrying(failurePhrase(failure)),
        SyncCompletedMessage() => syncCompleted,
        SyncPendingMessage(:final count) => syncPending(count),
        SyncFailedMessage(:final failure) => syncFailed(failurePhrase(failure)),
      };

  /// "Entrada registrada a las 08:02." con la hora del servidor (RN-11), o sin hora si el
  /// servidor no la devolvió.
  String registeredText(String code, DateTime? serverTime) {
    final name = eventTypeName(code) ?? prettifyCode(code);
    // En español, Entrada y Salida son femeninos; el resto de eventos, masculinos.
    final gender = code == 'ENTRADA' || code == 'SALIDA' ? 'f' : 'm';
    return serverTime == null
        ? attendanceRegistered(name, gender)
        : attendanceRegisteredAt(name, DateFormat('HH:mm').format(serverTime), gender);
  }

  /// Frase de la bandera antifraude que deja el registro en revisión.
  String flagText(List<String> flags) {
    for (final flag in flags) {
      final text = switch (flag) {
        'MOCK_LOCATION' => flagMockLocation,
        'GPS_SPOOF_APP' => flagGpsSpoofApp,
        'ROOTED_DEVICE' => flagRootedDevice,
        'UNTRUSTED_DEVICE' => flagUntrustedDevice,
        'GPS_DISABLED' => flagGpsDisabled,
        _ => null,
      };
      if (text != null) return text;
    }
    return flagGeneric;
  }

  /// Mensaje completo de un rechazo (HIFI/05, P04 rechazado · motivo): qué pasó y qué hacer.
  String rejectionMessage(String? reason, {String? eventType, double? distanceM}) => switch (reason) {
        'OUT_OF_GEOFENCE' => distanceM == null
            ? rejectMsgOutOfGeofence
            : rejectMsgOutOfGeofenceDistance(distanceM.round()),
        'LOW_GPS_ACCURACY' => rejectMsgLowGpsAccuracy,
        'GPS_UNAVAILABLE' => attendanceGpsUnavailable,
        'INVALID_QR' => rejectMsgInvalidQr,
        'OUT_OF_SCHEDULE' => rejectMsgOutOfSchedule,
        'INVALID_SEQUENCE' => eventType == 'ENTRADA' ? rejectMsgInvalidSequenceEntry : rejectMsgInvalidSequence,
        'UNTRUSTED_DEVICE' => rejectMsgUntrustedDevice,
        'FRAUD_MOCK_LOCATION' => rejectMsgMockLocation,
        'FRAUD_GPS_SPOOF_APP' => rejectMsgGpsSpoofApp,
        'FRAUD_ROOTED_DEVICE' => rejectMsgRootedDevice,
        'REPLAY_DETECTED' => rejectMsgReplay,
        'PHOTO_REQUIRED' => rejectMsgPhotoRequired,
        'BIOMETRIC_REQUIRED' => rejectMsgBiometricRequired,
        'EVENT_TYPE_DISABLED' => rejectMsgEventTypeDisabled,
        'SITELESS_NOT_ALLOWED' => rejectMsgSitelessNotAllowed,
        'INVALID_BREAK_TYPE' => rejectMsgInvalidBreakType,
        'BREAK_ALREADY_USED' => rejectMsgBreakAlreadyUsed,
        'BREAK_NOT_ALLOWED_FOR_SHIFT' => rejectMsgBreakNotAllowed,
        _ => attendanceNotRegistered(rejectionPhrase(reason)),
      };

  /// Motivo de un envío fallido (no de un rechazo de negocio), en minúsculas para insertar en frase.
  String failurePhrase(String? reason) {
    if (reason == null) return failureUnknown;
    if (reason.startsWith('HTTP_401') || reason.startsWith('HTTP_403')) return failureForbidden;
    if (reason == 'SYNC_ERROR') return failureServer;
    // Nunca se muestra el texto técnico ("HTTP_422: …", "evidencia: …"): se traduce a una frase.
    if (reason.startsWith('evidencia:')) return failureEvidence;
    final http = RegExp(r'^HTTP_(\d{3})(?::\s*(.*))?$').firstMatch(reason);
    if (http != null) {
      final code = http.group(2)?.trim();
      if (code != null && RegExp(r'^[A-Z][A-Z0-9_]+$').hasMatch(code)) {
        final phrase = rejectionPhrase(code);
        if (phrase != failureUnknown) return phrase;
      }
      return int.parse(http.group(1)!) >= 500 ? failureServer : failureRejectedByServer;
    }
    return rejectionPhrase(reason);
  }

  /// Motivo de rechazo (código `RejectionReason` del backend), en minúsculas para insertar en frase.
  String rejectionPhrase(String? reason) => switch (reason) {
        'INVALID_QR' => rejectInvalidQr,
        'OUT_OF_GEOFENCE' => rejectOutOfGeofence,
        'LOW_GPS_ACCURACY' => rejectLowGpsAccuracy,
        'GPS_UNAVAILABLE' => rejectGpsUnavailable,
        'OUT_OF_SCHEDULE' => rejectOutOfSchedule,
        'FRAUD_MOCK_LOCATION' => rejectMockLocation,
        'FRAUD_ROOTED_DEVICE' => rejectRootedDevice,
        'FRAUD_GPS_SPOOF_APP' => rejectGpsSpoofApp,
        'REPLAY_DETECTED' => rejectReplay,
        'INVALID_SEQUENCE' => rejectInvalidSequence,
        'UNTRUSTED_DEVICE' => rejectUntrustedDevice,
        'PHOTO_REQUIRED' => rejectPhotoRequired,
        'BIOMETRIC_REQUIRED' => rejectBiometricRequired,
        'EVENT_TYPE_DISABLED' => rejectEventTypeDisabled,
        'SITELESS_NOT_ALLOWED' => rejectSitelessNotAllowed,
        'INVALID_BREAK_TYPE' => rejectInvalidBreakType,
        'BREAK_ALREADY_USED' => rejectBreakAlreadyUsed,
        'BREAK_NOT_ALLOWED_FOR_SHIFT' => rejectBreakNotAllowed,
        'BEACON_NOT_DETECTED' => rejectBeaconNotDetected,
        'LATE_APPROVAL_PENDING' => rejectLateApprovalPending,
        'LATE_NOT_APPROVED' => rejectLateNotApproved,
        'LATE_NOT_ALLOWED' => rejectLateNotAllowed,
        'LATE_DAY_BLOCKED' => rejectLateDayBlocked,
        // Errores de validación del servidor que llegan por la sincronización.
        'QR_EXPIRED' => rejectInvalidQr,
        'SITELESS_ATTENDANCE_DISABLED' => rejectSitelessNotAllowed,
        'EVIDENCE_TOO_LARGE' => failureEvidenceTooLarge,
        'EVENT_TIME_OUT_OF_RANGE' => failureEventTime,
        'WORK_SITE_NOT_FOUND' => failureWorkSite,
        'RESPUESTA_INVALIDA' => failureServer,
        // Código desconocido: frase genérica, nunca el código en crudo.
        _ => failureUnknown,
      };

  /// Nombre del tipo de evento; `null` si el código no es uno de los conocidos.
  String? eventTypeName(String code) => switch (code) {
        'ENTRADA' => eventEntrada,
        'SALIDA' => eventSalida,
        'INICIO_DESCANSO' => eventInicioDescanso,
        'FIN_DESCANSO' => eventFinDescanso,
        'CAMBIO_SITIO' => eventCambioSitio,
        _ => null,
      };

  /// Nombre a mostrar de un tipo de evento configurado por la empresa. Si la empresa le puso un
  /// nombre propio se respeta tal cual; si conserva el nombre sembrado por defecto (en español),
  /// se traduce por código.
  String eventTypeLabel(String code, String serverLabel) {
    final label = serverLabel.trim();
    final custom = label.isNotEmpty && label != code && label != _defaultEventTypeLabels[code];
    return custom ? label : eventTypeName(code) ?? (label.isEmpty ? prettifyCode(code) : label);
  }

  /// Evento de un registro; en los descansos con categoría, con su nombre ("Inicio de Comida").
  String recordEventType(AttendanceRecord r) {
    final label = r.breakTypeLabel;
    if (label != null && label.isNotEmpty) {
      if (r.eventType == 'INICIO_DESCANSO') return attendanceBreakStart(label);
      if (r.eventType == 'FIN_DESCANSO') return attendanceBreakEnd(label);
    }
    return eventTypeName(r.eventType) ?? prettifyCode(r.eventType);
  }

  String recordStatus(AttendanceRecord r) => switch (r.status) {
        'ACCEPTED' => recordStatusAccepted,
        'REJECTED' => recordStatusRejected,
        'PENDING_REVIEW' => recordStatusPendingReview,
        'CANCELLED' => recordStatusCancelled,
        _ => prettifyCode(r.status),
      };

  /// Motivo de rechazo del registro como etiqueta (con mayúscula inicial); `null` si no aplica.
  String? recordRejectionReason(AttendanceRecord r) {
    final reason = r.rejectionReason;
    if (reason == null) return null;
    return switch (reason) {
      'INVALID_QR' => reasonInvalidQr,
      'OUT_OF_GEOFENCE' => reasonOutOfGeofence,
      'LOW_GPS_ACCURACY' => reasonLowGpsAccuracy,
      'GPS_UNAVAILABLE' => reasonGpsUnavailable,
      'OUT_OF_SCHEDULE' => reasonOutOfSchedule,
      'FRAUD_MOCK_LOCATION' => reasonMockLocation,
      'FRAUD_ROOTED_DEVICE' => reasonRootedDevice,
      'FRAUD_GPS_SPOOF_APP' => reasonGpsSpoofApp,
      'REPLAY_DETECTED' => reasonReplay,
      'INVALID_SEQUENCE' => reasonInvalidSequence,
      'UNTRUSTED_DEVICE' => reasonUntrustedDevice,
      'PHOTO_REQUIRED' => reasonPhotoRequired,
      'BIOMETRIC_REQUIRED' => reasonBiometricRequired,
      'EVENT_TYPE_DISABLED' => reasonEventTypeDisabled,
      'INVALID_BREAK_TYPE' => reasonInvalidBreakType,
      'BREAK_ALREADY_USED' => reasonBreakAlreadyUsed,
      'BREAK_NOT_ALLOWED_FOR_SHIFT' => reasonBreakNotAllowed,
      'SITELESS_NOT_ALLOWED' => reasonSitelessNotAllowed,
      _ => prettifyCode(reason),
    };
  }
}

/// Nombres con los que el backend siembra los tipos de evento de cada empresa.
const _defaultEventTypeLabels = {
  'ENTRADA': 'Entrada',
  'SALIDA': 'Salida',
  'INICIO_DESCANSO': 'Inicio de descanso',
  'FIN_DESCANSO': 'Fin de descanso',
  'CAMBIO_SITIO': 'Cambio de sitio',
};
