package com.condor.nexussoft.timeclock.attendance.domain;

/** Motivos de rechazo del registro (RN-10..RN-28). Los nombres coinciden con los códigos de API. */
public enum RejectionReason {
    INVALID_QR,
    OUT_OF_GEOFENCE,
    LOW_GPS_ACCURACY,
    GPS_UNAVAILABLE,
    OUT_OF_SCHEDULE,
    FRAUD_MOCK_LOCATION,
    FRAUD_ROOTED_DEVICE,
    FRAUD_GPS_SPOOF_APP,
    REPLAY_DETECTED,
    INVALID_SEQUENCE,
    UNTRUSTED_DEVICE,
    PHOTO_REQUIRED,
    BIOMETRIC_REQUIRED,
    EVENT_TYPE_DISABLED,
    /** Categoría de descanso ausente (si la empresa las exige), desconocida o deshabilitada (V30). */
    INVALID_BREAK_TYPE,
    /** La empresa no admite registrar sin centro de trabajo (V25). */
    SITELESS_NOT_ALLOWED,
    /** Esa categoría de descanso ya se usó en el día de la jornada (V38). */
    BREAK_ALREADY_USED,
    /** El turno de la jornada no admite esa categoría de descanso (V38). */
    BREAK_NOT_ALLOWED_FOR_SHIFT,
    /** El centro exige beacon Bluetooth y el celular no vio ninguno de los suyos (V42). */
    BEACON_NOT_DETECTED,
    /** La ENTRADA de la jornada tuvo retardo y espera la aprobación del supervisor (V47). */
    LATE_APPROVAL_PENDING,
    /** El supervisor no aprobó la ENTRADA con retardo: no cuenta como asistencia (V47). */
    LATE_NOT_APPROVED,
    /** La empresa no admite entradas después de la tolerancia sin permiso de entrada tarde (V50). */
    LATE_NOT_ALLOWED,
    /** El supervisor ya rechazó hoy su entrada con retardo a este turno: no vuelve a entrar (V50). */
    LATE_DAY_BLOCKED
}
