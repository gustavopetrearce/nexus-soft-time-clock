package com.condor.nexussoft.timeclock.attendance.application;

import com.condor.nexussoft.timeclock.attendance.domain.*;
import com.condor.nexussoft.timeclock.attendance.domain.event.AttendanceRegistered;
import com.condor.nexussoft.timeclock.attendance.domain.event.AttendanceRejected;
import com.condor.nexussoft.timeclock.attendance.domain.port.in.*;
import com.condor.nexussoft.timeclock.attendance.domain.port.out.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Núcleo del sistema (CU-02). Aplica, en orden, las validaciones de:
 * idempotencia → QR firmado → antifraude → device binding → geocerca/precisión → horario →
 * secuencia de jornada → evidencia/biometría, fija la hora de servidor (RN-11), persiste el
 * registro (aceptado o rechazado con motivo) y publica el evento de dominio.
 *
 * <p>Existe un <b>camino opcional sin centro de trabajo</b> (V25): con un QR de empresa
 * ({@code workSiteId} nulo) no se evalúa geocerca alguna, el GPS se persiste sin contrastar, la
 * foto pasa a ser obligatoria y el registro queda marcado con la bandera {@code NO_GEOFENCE}.
 * Requiere que la empresa lo tenga habilitado; el resto de barreras (precisión GPS, antifraude,
 * device binding, secuencia, horario) siguen aplicándose igual.</p>
 *
 * <p>El anti-replay (RN-26) descansa en la idempotencia por {@code operation_uuid} (RN-51) y en la
 * secuencia coherente (RN-12), no en consumir el nonce del QR: el QR de centro lleva un nonce fijo
 * durante toda su vigencia y debe servir para todos los eventos de la jornada, y para todos los
 * turnos del día.</p>
 */
@Service
public class RegisterAttendanceService implements RegisterAttendanceUseCase {

    private final AttendanceRepositoryPort attendance;
    private final IdempotencyStorePort idempotency;
    private final QrValidationPort qrValidation;
    private final GeofenceCheckPort geofenceCheck;
    private final FraudCheckPort fraudCheck;
    private final DeviceRecognitionPort deviceRecognition;
    private final WorkSitePolicyPort sitePolicy;
    private final SchedulePolicyPort schedulePolicy;
    private final EventTypeConfigPort eventTypeConfig;
    private final BreakTypePort breakTypes;
    private final BreakAllowancePort breakAllowance;
    private final EvidenceStoragePort evidenceStorage;
    private final CompanyPolicyPort companyPolicy;
    private final ContractPolicyPort contractPolicy;
    private final AttendanceEventPublisherPort events;
    private final BeaconCheckPort beaconCheck;
    private final LateArrivalGate lateGate;
    private final Clock clock;

    /**
     * Antigüedad máxima de un fichaje offline para evaluar su ventana de turno con la hora del
     * dispositivo en lugar de la de llegada. Más allá, se usa la del servidor.
     */
    private final long offlineMaxAgeHours;

    /**
     * Umbral de precisión GPS de último recurso para la marcación sin centro. Con centro lo aporta
     * la propia geocerca; sin ella hace falta leerlo aquí. Misma propiedad que usa
     * {@code GeofenceCheckAdapter}, para que ambos caminos no puedan divergir por configuración.
     */
    private final double defaultGpsAccuracyMaxM;

    public RegisterAttendanceService(AttendanceRepositoryPort attendance, IdempotencyStorePort idempotency,
                                     QrValidationPort qrValidation,
                                     GeofenceCheckPort geofenceCheck, FraudCheckPort fraudCheck,
                                     DeviceRecognitionPort deviceRecognition,
                                     WorkSitePolicyPort sitePolicy, SchedulePolicyPort schedulePolicy,
                                     EventTypeConfigPort eventTypeConfig, BreakTypePort breakTypes,
                                     BreakAllowancePort breakAllowance,
                                     EvidenceStoragePort evidenceStorage,
                                     CompanyPolicyPort companyPolicy,
                                     ContractPolicyPort contractPolicy,
                                     AttendanceEventPublisherPort events,
                                     BeaconCheckPort beaconCheck,
                                     LateArrivalGate lateGate,
                                     Clock clock,
                                     @Value("${attendance.offline.max-age-hours:72}") long offlineMaxAgeHours,
                                     @Value("${attendance.default-gps-accuracy-max-m:50}")
                                     double defaultGpsAccuracyMaxM) {
        this.attendance = attendance;
        this.idempotency = idempotency;
        this.qrValidation = qrValidation;
        this.geofenceCheck = geofenceCheck;
        this.fraudCheck = fraudCheck;
        this.deviceRecognition = deviceRecognition;
        this.sitePolicy = sitePolicy;
        this.schedulePolicy = schedulePolicy;
        this.eventTypeConfig = eventTypeConfig;
        this.breakTypes = breakTypes;
        this.breakAllowance = breakAllowance;
        this.evidenceStorage = evidenceStorage;
        this.companyPolicy = companyPolicy;
        this.contractPolicy = contractPolicy;
        this.events = events;
        this.beaconCheck = beaconCheck;
        this.lateGate = lateGate;
        this.clock = clock;
        this.offlineMaxAgeHours = offlineMaxAgeHours;
        this.defaultGpsAccuracyMaxM = defaultGpsAccuracyMaxM;
    }

    @Override
    @Transactional
    public AttendanceResult register(UUID tenantId, UUID userId, RegisterAttendanceCommand cmd) {
        // 0) Idempotencia: reenvío del mismo UUID → devuelve el resultado previo (RN-51).
        var previous = idempotency.find(tenantId, cmd.operationUuid());
        if (previous.isPresent()) {
            return previous.get();
        }

        Instant now = clock.instant();              // hora de servidor autoritativa (RN-11)
        UUID recordId = UUID.randomUUID();
        AttendanceEventType eventType = AttendanceEventType.valueOf(cmd.eventType());
        String source = normalizeSource(cmd.source());
        List<String> flags = new ArrayList<>();
        RejectionReason reason = null;

        // Marcación sin centro: la abre un QR de empresa y prescinde de la geocerca (V25).
        boolean siteless = cmd.workSiteId() == null;
        CompanyPolicyPort.CompanyPolicy company = companyPolicy.find(tenantId);

        // 1) QR firmado + vigencia + coincidencia de tenant/centro (RN-25).
        QrValidationPort.QrCheck qr = qrValidation.verify(cmd.qrToken());

        // Hora del evento respaldada por el QR (V41). Un QR rotativo lleva firmada la ventana en que
        // se mostró en la sede, así que en un registro sin conexión es esa ventana —y no el reloj
        // del celular, que el colaborador puede mover— la que fecha el evento. Nulo si no aplica.
        Instant qrBackedTime = qrBackedTime(cmd, source, qr, now, flags);

        // Momento con el que se contrasta la ventana de turno. Para un lote offline sincronizado
        // horas después, la hora de llegada caería sistemáticamente fuera de ventana (OUT_OF_SCHEDULE
        // espurio). Con QR rotativo se usa la hora que prueba el QR; con QR fijo, la del dispositivo,
        // que es manipulable: se acota al pasado y en antigüedad, queda marcada con una bandera
        // visible para el supervisor y el resto de barreras (geocerca, antifraude, device binding)
        // siguen actuando. La hora oficial de recepción sigue siendo la del servidor (RN-11).
        Instant effectiveTime = qrBackedTime != null ? qrBackedTime : effectiveTime(cmd, source, now);
        if (qrBackedTime != null) {
            flags.add("OFFLINE_QR_TIME_USED");
        } else if (!effectiveTime.equals(now)) {
            flags.add("OFFLINE_DEVICE_TIME_USED");
        }

        // La comparación de centro es simétrica a propósito: un QR de empresa solo casa con un
        // comando sin centro y uno de centro solo con el suyo. Sin esa simetría bastaría con omitir
        // el workSiteId frente a un QR de centro para saltarse la geocerca. Un QR rotativo caducado
        // sigue valiendo para un registro sin conexión si su ventana lo respalda.
        boolean qrInTime = qr.valid() || (qr.expired() && qrBackedTime != null);
        boolean qrOk = qrInTime
                && tenantId.equals(qr.tenantId()) && Objects.equals(cmd.workSiteId(), qr.workSiteId());
        if (qr.expired() && qrBackedTime == null) {
            // Mismo motivo de rechazo, pero distinguible en la traza: es el fallo más probable de un
            // lote offline contra un QR de vigencia corta.
            flags.add("QR_EXPIRED");
        }
        // Centro con QR rotativo: el cartel fijo deja de servir, aunque su firma sea buena. Es lo que
        // hace inútil la foto de un QR impreso.
        if (qrOk && !siteless && !qr.rotating()
                && qrValidation.siteRequiresRotatingQr(tenantId, cmd.workSiteId())) {
            qrOk = false;
            flags.add("STATIC_QR_NOT_ALLOWED");
        }
        if (!qrOk) {
            reason = RejectionReason.INVALID_QR;
        }

        // 1.5) Tipo de evento habilitado para la empresa (HU-12 CA1). Solo se consulta para tipos
        //       intermedios; ENTRADA/SALIDA son núcleo y siempre están habilitados.
        if (reason == null && EventTypeCatalog.isConfigurable(eventType)
                && !EventTypeCatalog.isEnabled(eventType, eventTypeConfig.findByTenant(tenantId))) {
            reason = RejectionReason.EVENT_TYPE_DISABLED;
        }

        // 1.55) Categoría del descanso (V30). INICIO_DESCANSO la elige —obligatoria si la empresa
        //        tiene categorías habilitadas—; FIN_DESCANSO la hereda del descanso abierto (3.5).
        UUID breakTypeId = null;
        if (reason == null && eventType == AttendanceEventType.INICIO_DESCANSO) {
            BreakTypePolicy.Resolution breakType = BreakTypePolicy.resolve(eventType, cmd.breakTypeId(),
                    breakTypes.findByTenant(tenantId), Optional.empty(), true);
            breakTypeId = breakType.breakTypeId();
            reason = breakType.rejection();
        }

        // 1.6) El camino sin centro es opt-in por empresa. Se comprueba aquí, y no solo al emitir el
        //       QR, porque un cartel generado antes de apagar la política seguiría siendo válido.
        if (reason == null && siteless && !company.sitelessAttendanceEnabled()) {
            reason = RejectionReason.SITELESS_NOT_ALLOWED;
        }

        // 2) Antifraude (mock, root, spoofing, GPS) — RN-20..RN-28.
        FraudCheckPort.FraudCheckResult fraud = fraudCheck.evaluate(cmd.mockLocation(),
                cmd.rootedOrJailbroken(), cmd.gpsSpoofApp(), cmd.gpsDisabled(), cmd.deviceTrusted());
        flags.addAll(fraud.flagTypes());
        if (reason == null && fraud.blocked()) {
            reason = RejectionReason.valueOf(fraud.blockingReason());
        }

        // 2.5) Device binding (RF-28, RN-27): el dispositivo debe ser uno reconocido del colaborador.
        //       El servidor decide la confianza desde el registro de dispositivos (no del flag del cliente);
        //       enrola con TOFU y aplica la política del tenant (REJECT bloquea, FLAG solo marca).
        DeviceRecognitionPort.DeviceRecognition device = deviceRecognition.resolve(tenantId, userId,
                cmd.deviceId(), cmd.devicePlatform(), cmd.deviceModel(), cmd.deviceOsVersion());
        if (device.action() == DeviceRecognitionPort.Action.FLAG) {
            flags.add("UNTRUSTED_DEVICE");
        } else if (reason == null && device.action() == DeviceRecognitionPort.Action.REJECT) {
            reason = RejectionReason.UNTRUSTED_DEVICE;
        }

        // 3) Geocerca + precisión GPS (RN-13, RN-14). El umbral de precisión es por-centro (HU-10);
        //    si el centro no lo define, se usa el default de plataforma que expone la geocerca.
        //    Sin centro no hay geocerca contra la que medir: la posición se registra tal cual y el
        //    registro se marca con NO_GEOFENCE, pero la PRECISIÓN se sigue exigiendo —un fix de
        //    ±2 km no prueba nada tampoco aquí— contra el umbral de la empresa.
        WorkSitePolicyPort.SitePolicy policy = sitePolicy.find(tenantId, cmd.workSiteId());
        Double distance = null;
        if (siteless) {
            double accuracyMax = policy.gpsAccuracyMaxM() != null
                    ? policy.gpsAccuracyMaxM() : defaultGpsAccuracyMaxM;
            // La bandera se pone aunque la marca acabe rechazada por otro motivo: describe cómo se
            // validó, no si se aceptó (mismo criterio que OUT_OF_SCHEDULE).
            flags.add("NO_GEOFENCE");
            if (reason == null && cmd.accuracyM() > accuracyMax) {
                reason = RejectionReason.LOW_GPS_ACCURACY;
            }
        } else {
            GeofenceCheckPort.GeofenceCheck geo = geofenceCheck.check(tenantId, cmd.workSiteId(),
                    cmd.latitude(), cmd.longitude());
            distance = geo.exists() ? geo.distanceM() : null;
            double accuracyMax = policy.gpsAccuracyMaxM() != null
                    ? policy.gpsAccuracyMaxM() : geo.accuracyMaxM();
            if (reason == null) {
                if (cmd.accuracyM() > accuracyMax) {
                    reason = RejectionReason.LOW_GPS_ACCURACY;
                } else if (!geo.exists() || !geo.withinRadius()) {
                    reason = RejectionReason.OUT_OF_GEOFENCE;
                }
            }
        }

        // 3.3) Beacon Bluetooth (V42): si el centro lo exige, el celular debe haber visto uno de sus
        //      beacons. Opcional por centro; sin centro no aplica.
        BeaconCheckPort.Result beacon = beaconCheck.check(tenantId, cmd.workSiteId(), cmd.beacons());
        if (beacon == BeaconCheckPort.Result.DETECTED) {
            flags.add("BEACON_DETECTED");
        } else if (reason == null && beacon == BeaconCheckPort.Result.NOT_DETECTED) {
            reason = RejectionReason.BEACON_NOT_DETECTED;
        }

        // 3.4) Ventana de horario del turno asignado (RN-15, HU-10 CA1). Sin turno vigente no restringe.
        //      La ventana gobierna CUÁNDO se puede abrir la jornada, así que solo rechaza la ENTRADA:
        //      rechazar una SALIDA tardía dejaba al colaborador sin poder cerrar, con la jornada
        //      abierta hasta que caducara por open_shift_max_hours (RN-12). El resto de eventos se
        //      aceptan marcados, y esa marca abre una incidencia FUERA_DE_VENTANA. Sin turno vigente la
        //      marca se acepta igualmente, pero con NO_SCHEDULE: la ENTRADA abre una incidencia
        //      SIN_TURNO para que el supervisor vea a quien ficha sin horario asignado.
        SchedulePolicyPort.ScheduleDecision schedule =
                schedulePolicy.check(tenantId, userId, cmd.workSiteId(), eventType, effectiveTime);
        // Una SALIDA tras la ventana de quien genera extra (V43) no se marca: es tiempo extra.
        boolean outOfWindow = schedule.flaggedOutOfWindow();
        boolean noSchedule = schedule.outcome() == SchedulePolicyPort.Outcome.NO_SCHEDULE;
        if (outOfWindow) {
            flags.add("OUT_OF_SCHEDULE");
        }
        if (noSchedule) {
            flags.add("NO_SCHEDULE");
        }
        if (reason == null && outOfWindow && eventType == AttendanceEventType.ENTRADA) {
            reason = RejectionReason.OUT_OF_SCHEDULE;
        }

        // 3.45) Contrato del colaborador (V33). La marca se atribuye al proyecto de su contrato
        //       (RN-67) y, si cae fuera de la vigencia del contrato o del proyecto, se ACEPTA marcada
        //       con OUT_OF_CONTRACT (RN-66): la ENTRADA abre una incidencia FUERA_DE_VIGENCIA. Un dato
        //       administrativo atrasado no debe impedir que alguien que está trabajando fiche.
        ContractPolicyPort.ContractDecision contract =
                contractPolicy.check(tenantId, userId, cmd.workSiteId(), effectiveTime);
        if (contract.outOfValidity()) {
            flags.add("OUT_OF_CONTRACT");
        }

        // 3.5) Secuencia coherente de la jornada (RN-12): entrada/salida emparejadas en el mismo
        //       centro (HU-11 CA1), sin dobles descansos ni eventos fuera de orden (HU-12 CA2).
        Optional<AttendanceSequenceValidator.LastEvent> last = Optional.empty();
        if (reason == null) {
            // La jornada abierta caduca: sin cota, una ENTRADA sin su SALIDA bloquearía al
            // colaborador para siempre (INVALID_SEQUENCE en cada intento posterior), porque nada
            // cierra las jornadas huérfanas. Ventana deslizante —no día natural— para no partir en
            // dos un turno nocturno.
            Instant since = now.minus(company.openShiftMaxHours(), ChronoUnit.HOURS);
            last = attendance.findLastAcceptedEvent(tenantId, userId, since);
            reason = AttendanceSequenceValidator.validate(last, eventType, cmd.workSiteId()).orElse(null);
            if (eventType == AttendanceEventType.FIN_DESCANSO) {
                breakTypeId = BreakTypePolicy.resolve(eventType, null, List.of(), last, false).breakTypeId();
            }
            // 3.55) Límites de descanso (V38): la categoría debe admitirla el turno de la jornada y
            //        no haberse usado ya ese día.
            if (reason == null && eventType == AttendanceEventType.INICIO_DESCANSO && breakTypeId != null) {
                reason = BreakAllowancePolicy.check(breakTypeId,
                        breakAllowance.find(tenantId, userId, since, now)).orElse(null);
            }
        }

        // 3.6) Evidencia fotográfica (HU-13). La clave la emitió el servidor al prefirmar la subida;
        //       aquí se comprueba contra el almacenamiento que el objeto EXISTE, cuelga del prefijo
        //       de este tenant/usuario/centro y es reciente. Sin esta verificación bastaría con
        //       enviar una clave inventada para dar por cumplida la exigencia de foto.
        Evidence evidence = null;
        if (cmd.evidenceKey() != null) {
            EvidenceStoragePort.Outcome outcome = evidenceStorage.validate(
                    tenantId, userId, cmd.workSiteId(), cmd.evidenceKey(), now);
            if (outcome == EvidenceStoragePort.Outcome.VALID) {
                // El bucket lo fija el servidor: el que declare el cliente se descarta.
                evidence = new Evidence(evidenceStorage.bucket(), cmd.evidenceKey(), cmd.evidenceHash());
            } else {
                // Con foto opcional el registro sigue adelante sin evidencia (no se penaliza al
                // colaborador por un fallo de subida); la bandera queda para revisión del supervisor.
                flags.add("EVIDENCE_REJECTED_" + outcome.name());
            }
        }

        // Políticas obligatorias del centro: foto (HU-13 CA1) y biometría (HU-14 CA1). Sin centro la
        // foto se exige siempre, aunque la empresa la tenga desactivada: retirada la geocerca, es la
        // única evidencia que queda de que quien fichó estaba realmente allí.
        boolean photoRequired = siteless || policy.requirePhoto();
        if (reason == null && photoRequired && evidence == null) {
            reason = RejectionReason.PHOTO_REQUIRED;
        }
        if (reason == null && policy.requireBiometric() && !cmd.biometricVerified()) {
            reason = RejectionReason.BIOMETRIC_REQUIRED;
        }

        // 4) Retardo (RN-16): ENTRADA aceptada tras la tolerancia del turno. No rechaza (RN-15);
        //    marca el registro con el flag LATE + minutos para reporte/incidencia (RETARDO).
        int lateMinutes = 0;
        if (reason == null && eventType == AttendanceEventType.ENTRADA
                && schedule.outcome() == SchedulePolicyPort.Outcome.WITHIN_WINDOW && schedule.minutesLate() > 0) {
            lateMinutes = schedule.minutesLate();
            flags.add("LATE");
        }

        // Retardo según el modo de la empresa (V47, V50): esperar al supervisor, rechazar o dejar pasar.
        LateArrivalGate.Outcome lateOutcome = reason == null && lateMinutes > 0
                ? lateGate.decide(tenantId, userId, cmd.workSiteId(), effectiveTime, last, schedule.shiftId(), lateMinutes)
                : LateArrivalGate.Outcome.ACCEPT;
        if (lateOutcome == LateArrivalGate.Outcome.REJECT_NOT_ALLOWED) {
            reason = RejectionReason.LATE_NOT_ALLOWED;
        } else if (lateOutcome == LateArrivalGate.Outcome.REJECT_DAY_BLOCKED) {
            reason = RejectionReason.LATE_DAY_BLOCKED;
        }
        boolean pendingApproval = lateOutcome == LateArrivalGate.Outcome.PENDING;
        if (pendingApproval) {
            flags.add("LATE_PENDING_APPROVAL");
        }
        AttendanceStatus status = reason != null ? AttendanceStatus.REJECTED
                : pendingApproval ? AttendanceStatus.PENDING_REVIEW : AttendanceStatus.ACCEPTED;

        // La evidencia verificada se persiste aunque el registro se rechace por otro motivo: es la
        // prueba de un intento real (útil para incidencias) y hace exacta la regla de huérfanos.
        AttendanceRecord record = buildRecord(recordId, tenantId, userId, cmd, now, status, reason,
                qrOk ? qr.nonce() : null, distance, flags, lateMinutes, evidence, source, schedule.shiftId(),
                breakTypeId, contract.projectId(), qrBackedTime);
        attendance.save(record);

        AttendanceResult result = new AttendanceResult(recordId, status.name(),
                reason == null ? null : reason.name(), now, distance, flags, lateMinutes);
        idempotency.save(tenantId, cmd.operationUuid(), result);

        publishEvent(record, reason, lateMinutes, outOfWindow, noSchedule, contract.outOfValidity(), pendingApproval,
                now);
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AttendanceSummary> history(UUID tenantId, UUID userId, Instant from, Instant to, int limit) {
        // {@code to} llega como fin de día inclusivo; se convierte a cota exclusiva (+1 día).
        Instant toExclusive = to == null ? null : to.plus(1, ChronoUnit.DAYS);
        return attendance.findRecentByUser(tenantId, userId, from, toExclusive,
                Math.min(Math.max(limit, 1), 200));
    }

    private AttendanceRecord buildRecord(UUID recordId, UUID tenantId, UUID userId, RegisterAttendanceCommand cmd,
                                         Instant now, AttendanceStatus status, RejectionReason reason,
                                         String nonce, Double distance, List<String> flags, int lateMinutes,
                                         Evidence evidence, String source, UUID shiftId, UUID breakTypeId,
                                         UUID projectId, Instant eventTime) {
        Instant deviceTime = cmd.deviceTimeEpochMs() == null ? null : Instant.ofEpochMilli(cmd.deviceTimeEpochMs());
        Integer skew = deviceTime == null ? null : (int) (now.getEpochSecond() - deviceTime.getEpochSecond());
        GpsFix gps = new GpsFix(cmd.latitude(), cmd.longitude(), cmd.accuracyM());

        return new AttendanceRecord(recordId, tenantId, now, userId, cmd.workSiteId(), shiftId,
                AttendanceEventType.valueOf(cmd.eventType()), status, reason, gps, distance,
                cmd.deviceId(), deviceTime, skew, nonce, cmd.operationUuid(),
                source, cmd.biometricVerified(), evidence,
                buildValidationsJson(flags, reason, distance, lateMinutes), breakTypeId, projectId, eventTime);
    }

    private void publishEvent(AttendanceRecord record, RejectionReason reason, int lateMinutes,
                              boolean outOfWindow, boolean noSchedule, boolean outOfContract,
                              boolean pendingApproval, Instant now) {
        if (reason == null) {
            events.publish(AttendanceRegistered.of(record.tenantId(), record.id(), record.userId(),
                    record.workSiteId(), record.eventType().name(), lateMinutes, outOfWindow, noSchedule,
                    record.projectId(), outOfContract, pendingApproval, now));
        } else {
            events.publish(AttendanceRejected.of(record.tenantId(), record.id(), record.userId(),
                    reason.name(), now));
        }
    }

    /**
     * Hora con la que se evalúa la ventana de turno: la del dispositivo para un fichaje offline
     * reciente y coherente (anterior a la llegada), la del servidor en cualquier otro caso.
     */
    private Instant effectiveTime(RegisterAttendanceCommand cmd, String source, Instant now) {
        if (!"OFFLINE_SYNC".equals(source) || cmd.deviceTimeEpochMs() == null) {
            return now;
        }
        Instant deviceTime = Instant.ofEpochMilli(cmd.deviceTimeEpochMs());
        boolean usable = deviceTime.isBefore(now)
                && !deviceTime.isBefore(now.minus(offlineMaxAgeHours, ChronoUnit.HOURS));
        return usable ? deviceTime : now;
    }

    /**
     * Hora que respalda un QR rotativo en un registro sin conexión, o {@code null} si no aplica (en
     * línea, QR fijo, firma inválida o QR más antiguo que la antigüedad máxima offline). Si el reloj
     * del celular cae dentro de la ventana firmada se respeta, que es más preciso; si cae fuera, el
     * reloj está mal o lo movieron, y manda el inicio de la ventana.
     */
    private Instant qrBackedTime(RegisterAttendanceCommand cmd, String source, QrValidationPort.QrCheck qr,
                                 Instant now, List<String> flags) {
        if (!"OFFLINE_SYNC".equals(source) || !qr.rotating() || !qr.authentic()) {
            return null;
        }
        Instant from = qr.issuedAt();
        Instant to = qr.expiresAt();
        if (from.isAfter(now) || from.isBefore(now.minus(offlineMaxAgeHours, ChronoUnit.HOURS))) {
            return null;
        }
        Instant device = cmd.deviceTimeEpochMs() == null ? null : Instant.ofEpochMilli(cmd.deviceTimeEpochMs());
        if (device != null && !device.isBefore(from) && !device.isAfter(to)) {
            return device;
        }
        flags.add("DEVICE_TIME_MISMATCH");
        return from;
    }

    private String normalizeSource(String source) {
        return "OFFLINE_SYNC".equalsIgnoreCase(source) ? "OFFLINE_SYNC" : "ONLINE";
    }

    private String buildValidationsJson(List<String> flags, RejectionReason reason, Double distance, int lateMinutes) {
        String flagsArray = flags.stream().map(f -> "\"" + f + "\"").collect(Collectors.joining(",", "[", "]"));
        String reasonJson = reason == null ? "null" : "\"" + reason.name() + "\"";
        String distanceJson = distance == null ? "null" : distance.toString();
        return "{\"flags\":" + flagsArray + ",\"rejectionReason\":" + reasonJson
                + ",\"distanceToSiteM\":" + distanceJson + ",\"lateMinutes\":" + lateMinutes + "}";
    }
}
