import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:uuid/uuid.dart';

import '../../../core/i18n/l10n.dart';
import '../../../core/services/beacon_scanner.dart';
import '../../../core/services/biometric_service.dart';
import '../../../core/services/location_service.dart';
import '../../../core/ui/nx_ui.dart';
import '../application/attendance_controller.dart';
import '../application/attendance_message.dart';
import '../application/today_attendance.dart';
import '../data/evidence_capture_service.dart';
import '../data/event_type_service.dart';
import '../data/site_policy_service.dart';
import '../domain/beacon_sighting.dart';
import '../domain/break_type.dart';
import '../domain/qr_token.dart';
import 'attendance_l10n.dart';
import 'qr_scanner_screen.dart';

/// Registro de asistencia (P04, offline-first). El colaborador toca un evento y escanea el QR
/// firmado con la cámara (P05): de ahí se obtiene el token crudo y se deriva el ámbito. No hay
/// entrada manual de datos.
///
/// El QR puede ser de un centro (validación de geocerca habitual) o de empresa, en cuyo caso no
/// hay centro ni geocerca y la foto pasa a ser obligatoria.
class AttendanceScreen extends ConsumerStatefulWidget {
  const AttendanceScreen({super.key});

  @override
  ConsumerState<AttendanceScreen> createState() => _AttendanceScreenState();
}

/// Evento a registrar: el tipo y, en un Inicio de descanso, su categoría.
typedef _Event = ({String eventType, String? breakTypeId});

/// Clave del botón de un evento (para "Registrando…"): varios Inicio de descanso comparten tipo.
String _eventKey(String eventType, String? breakTypeId) => '$eventType:${breakTypeId ?? ''}';

/// Aviso que queda en pantalla hasta el siguiente intento (HIFI/08 R6).
class _Notice {
  const _Notice(this.tone, this.text, {this.icon, this.retry});

  final NxTone tone;
  final String text;
  final IconData? icon;

  /// Evento a repetir con "Reintentar" (vuelve a P05); `null` si no aplica.
  final _Event? retry;
}

class _AttendanceScreenState extends ConsumerState<AttendanceScreen> {
  static const _uuid = Uuid();

  /// Evento en curso desde que se leyó el QR hasta el veredicto; su botón muestra "Registrando…".
  /// Es la [_eventKey] del botón tocado.
  String? _activeEvent;
  _Notice? _notice;

  /// Umbral de precisión del último centro escaneado (su política), para el tono del indicador.
  int? _accuracyMaxM;

  void _snack(String text) {
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(text)));
  }

  Future<void> _register(String eventType, {String? breakTypeId}) async {
    if (_activeEvent != null) return; // bloquea el doble envío
    setState(() => _notice = null);

    // 0) Descansos con categoría ("Inicio de Comida" / "Fin de Comida"): se comprueba antes de abrir
    //    la cámara lo que el servidor rechazaría (V38), para no gastar un intento. El servidor sigue
    //    decidiendo; esto solo explica por qué ese botón no aplica ahora.
    final blocked = _breakBlocker(eventType, breakTypeId);
    if (blocked != null) {
      setState(() => _notice = _Notice(NxTone.info, blocked, icon: Icons.free_breakfast_outlined));
      return;
    }
    final retry = (eventType: eventType, breakTypeId: breakTypeId);

    // 1) Abrir la cámara y esperar el QR válido (o null si el colaborador cancela).
    final raw = await Navigator.of(context).push<String>(
      MaterialPageRoute(builder: (_) => const QrScannerScreen()),
    );
    if (!mounted || raw == null) {
      return;
    }

    // 2) Derivar el ámbito del token firmado. El escáner ya descarta los ilegibles; esto es la
    //    última red. Un QR de empresa es válido y no lleva centro: registra sin geocerca.
    final scope = scopeFromQrToken(raw);
    final l10n = context.l10n;
    if (scope == null) {
      setState(() => _notice = _Notice(NxTone.error, l10n.attendanceInvalidQr, retry: retry));
      return;
    }
    final workSiteId = scope.workSiteId;
    setState(() => _activeEvent = _eventKey(eventType, breakTypeId));

    try {
      // 3) ¿Hace falta foto? Con centro manda su política (HU-13 CA1), consultada al backend y
      //    cacheada para poder exigirla también sin conexión. Sin centro se exige siempre: es la
      //    evidencia que sustituye a la geocerca, y el servidor la reclamará igualmente.
      bool requirePhoto = true;
      SitePolicy? policy;
      if (workSiteId != null) {
        policy = await ref.read(sitePolicyServiceProvider).forSite(workSiteId);
        if (!mounted) return;
        requirePhoto = policy.requirePhoto;
        _accuracyMaxM = policy.gpsAccuracyMaxM;
      }

      // 3.5) Beacon Bluetooth (V42). Solo si el centro lo exige: se busca antes de la foto para no
      //      gastarle al colaborador un intento que el servidor rechazaría con BEACON_NOT_DETECTED.
      var beacons = const <BeaconSighting>[];
      if (policy != null && policy.requireBeacon) {
        final scan = await ref.read(beaconScannerProvider).scan(
              wanted: {for (final b in policy.beacons) b.key},
            );
        if (!mounted) return;
        if (scan.status != BeaconScanStatus.found) {
          final text = switch (scan.status) {
            BeaconScanStatus.bluetoothOff => l10n.attendanceBluetoothOff,
            BeaconScanStatus.unsupported => l10n.attendanceBeaconUnsupported,
            _ => l10n.attendanceBeaconNotFound,
          };
          setState(() => _notice = _Notice(NxTone.info, text, icon: Icons.bluetooth_searching, retry: retry));
          return;
        }
        beacons = scan.sightings;
      }

      // 4) Evidencia fotográfica. Si se exige, sin foto no hay registro: enviarlo sería gastarle al
      //    colaborador un intento que el servidor rechazará con PHOTO_REQUIRED.
      CapturedEvidence? evidence;
      if (requirePhoto) {
        evidence = await ref.read(evidenceCaptureServiceProvider).capture(_uuid.v4());
        if (!mounted) return;
        if (evidence == null) {
          setState(() => _notice = _Notice(
                NxTone.info,
                scope.isCompanyWide ? l10n.attendancePhotoRequiredSiteless : l10n.attendancePhotoRequiredSite,
                icon: Icons.photo_camera_outlined,
                retry: retry,
              ),);
          return;
        }
      }

      // 5) Autenticación biométrica local (HU-14). Es oportunista: el backend rechaza si el
      //    centro la exige y no fue exitosa. Si el dispositivo no la soporta, devuelve false.
      final biometricOk = await ref.read(biometricServiceProvider).authenticate(l10n.attendanceBiometricPrompt);
      if (!mounted) return;
      if (!biometricOk && (policy?.requireBiometric ?? false)) {
        // El servidor lo rechazaría; aquí sí se puede decir si falta configurar el teléfono.
        final ready = await ref.read(biometricServiceProvider).isAvailable();
        if (!mounted) return;
        setState(() => _notice = _Notice(
              NxTone.error,
              ready ? l10n.rejectMsgBiometricRequired : l10n.attendanceBiometricNotSetUp,
              retry: retry,
            ),);
        return;
      }

      // 6) Registrar (GPS → cola local → sincronización) con el token crudo. El try es la última
      //    red: sin él, un fallo antes de encolar (GPS, identidad del dispositivo, base local)
      //    dejaba el botón en carga y sin ningún aviso de por qué.
      await ref.read(attendanceControllerProvider.notifier).register(
            eventType: eventType,
            workSiteId: workSiteId,
            qrToken: raw,
            biometricVerified: biometricOk,
            evidencePath: evidence?.file.path,
            evidenceSha256: evidence?.sha256,
            breakTypeId: breakTypeId,
            beacons: beacons,
          );
      final result = ref.read(attendanceControllerProvider).message;
      if (!mounted || result == null) return;
      _showResult(result, retry);
    } catch (e) {
      debugPrint('Registro de asistencia: $e');
      if (mounted) {
        setState(() => _notice = _Notice(NxTone.error, l10n.attendanceUnexpected, retry: retry));
      }
    } finally {
      if (mounted) setState(() => _activeEvent = null);
    }
  }

  /// Motivo por el que un botón de descanso con categoría no aplica ahora; `null` si se puede
  /// intentar. Los botones nunca se deshabilitan (DS/09 n.º 1): se explica al tocarlos.
  String? _breakBlocker(String eventType, String? breakTypeId) {
    if (breakTypeId == null) return null;
    final l10n = context.l10n;
    final today = ref.read(todayAttendanceProvider).valueOrNull;
    final options = ref.read(breakOptionsProvider).valueOrNull ?? const <BreakOption>[];
    final option = options.where((o) => o.type.id == breakTypeId).firstOrNull;
    final label = option?.type.label ?? '';
    if (eventType == 'FIN_DESCANSO') {
      return today?.openBreakTypeId == breakTypeId ? null : l10n.attendanceBreakNotOpen(label);
    }
    final openLabel = today == null ? null : _openBreakLabel(today, options);
    if (openLabel != null) return l10n.attendanceBreakFinishFirst(openLabel);
    return switch (option?.availability) {
      'ALREADY_USED' => l10n.attendanceBreakUsedTodayNamed(label),
      'NOT_ALLOWED_FOR_SHIFT' => l10n.attendanceBreakNotInShiftNamed(label),
      _ => null,
    };
  }

  /// Resultado del registro: Snackbar si quedó registrado o a salvo; Aviso persistente si se
  /// rechazó o quedó en revisión (con "Reintentar" cuando volver a intentarlo tiene sentido).
  void _showResult(AttendanceMessage result, _Event retry) {
    final text = context.l10n.attendanceMessageText(result);
    if (!result.persistent) {
      _snack(text);
      return;
    }
    setState(() => _notice = switch (result) {
          InReviewMessage() => _Notice(NxTone.warning, text, icon: Icons.warning_amber_outlined),
          _ => _Notice(NxTone.error, text, retry: retry),
        },);
  }

  Future<void> _syncNow() async {
    await ref.read(attendanceControllerProvider.notifier).syncNow();
    final message = ref.read(attendanceControllerProvider).message;
    if (mounted && message != null) _snack(context.l10n.attendanceMessageText(message));
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(attendanceControllerProvider);
    final today = ref.watch(todayAttendanceProvider).valueOrNull;
    final l10n = context.l10n;
    final c = NxColors.of(context);
    final next = today?.nextEvent ?? 'ENTRADA';
    final notice = _notice;

    return Scaffold(
      appBar: AppBar(
        title: Text(l10n.attendanceTitle),
        actions: [
          IconButton(
            tooltip: l10n.attendanceSyncTooltip(state.pendingCount),
            color: c.actionPrimary,
            onPressed: state.busy ? null : _syncNow,
            icon: Badge(
              isLabelVisible: state.pendingCount > 0,
              label: Text('${state.pendingCount}'),
              child: const Icon(Icons.sync, size: NxTokens.iconSizeLg),
            ),
          ),
          const SizedBox(width: NxTokens.space2),
        ],
      ),
      body: NxContenido(
        children: [
          NxAviso(
            tone: NxTone.info,
            variant: NxAvisoVariant.instruccion,
            icon: Icons.qr_code_2,
            message: l10n.attendanceInstructions,
            liveRegion: false,
          ),
          if (notice != null)
            NxAviso(
              key: ObjectKey(notice),
              tone: notice.tone,
              icon: notice.icon,
              message: notice.text,
              liveRegion: true,
              action: notice.retry == null
                  ? null
                  : Align(
                      alignment: Alignment.centerLeft,
                      child: NxBoton(
                        label: l10n.commonRetry,
                        variant: NxBotonVariant.secondary,
                        onPressed: () =>
                            _register(notice.retry!.eventType, breakTypeId: notice.retry!.breakTypeId),
                      ),
                    ),
            ),
          Wrap(
            spacing: NxTokens.spaceGapGroup,
            runSpacing: NxTokens.space1,
            children: [
              _GpsIndicator(accuracyMaxM: _accuracyMaxM),
              if (today?.lastRecord != null)
                NxIndicador(icon: Icons.domain_outlined, label: today!.lastRecord!.workCenter),
            ],
          ),
          if (today?.awaitingLateApproval ?? false)
            NxAviso(
              tone: NxTone.warning,
              icon: Icons.hourglass_top,
              message: l10n.attendanceLateAwaitingApproval,
              liveRegion: true,
            )
          else
            _EventButtons(
              next: next,
              today: today,
              activeEvent: _activeEvent,
              onRegister: _register,
            ),
          _PendingStatus(count: state.pendingCount, failed: state.failedCount, issue: state.lastIssue),
        ],
      ),
    );
  }
}

/// Indicador de GPS (R1): precisión en m, en warning si supera el umbral del centro.
class _GpsIndicator extends ConsumerWidget {
  const _GpsIndicator({required this.accuracyMaxM});

  final int? accuracyMaxM;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = context.l10n;
    final reading = ref.watch(gpsReadingProvider).valueOrNull;
    final accuracy = reading?.accuracyM;
    final limit = accuracyMaxM?.toDouble() ?? LocationService.defaultAccuracyMaxM;
    if (reading != null && !reading.enabled) {
      return NxIndicador(icon: Icons.location_disabled_outlined, label: l10n.attendanceGpsOff, tone: NxTone.warning);
    }
    if (accuracy == null) {
      return NxIndicador(icon: Icons.my_location_outlined, label: l10n.attendanceGpsSearching);
    }
    return NxIndicador(
      icon: Icons.my_location_outlined,
      label: l10n.attendanceGps(accuracy.round()),
      tone: accuracy > limit ? NxTone.warning : null,
    );
  }
}

/// Etiqueta del descanso abierto: la del servidor o, si se inició sin red, la de la caché.
String? _openBreakLabel(TodayAttendance today, List<BreakOption> options) {
  final id = today.openBreakTypeId;
  if (id == null) return null;
  return today.openBreakLabel ?? options.where((o) => o.type.id == id).firstOrNull?.type.label;
}

/// Botones de evento (R4): Entrada y Salida a 6 + 6, primary el que toca; los intermedios
/// habilitados por la empresa (HU-12 CA1) debajo, a ancho completo.
///
/// Si la empresa define categorías de descanso ("Desayuno", "Comida"…), el Inicio/Fin de descanso
/// genéricos se sustituyen por un par "Inicio de X" / "Fin de X" por categoría. El Fin del
/// descanso abierto es el primary (es lo que toca); los demás explican al tocarlos por qué no
/// aplican. Sin categorías, los botones genéricos de siempre.
class _EventButtons extends ConsumerWidget {
  const _EventButtons({
    required this.next,
    required this.today,
    required this.activeEvent,
    required this.onRegister,
  });

  final String next;
  final TodayAttendance? today;
  final String? activeEvent;
  final Future<void> Function(String eventType, {String? breakTypeId}) onRegister;

  static IconData _iconFor(String eventType) => switch (eventType) {
        'ENTRADA' => Icons.login,
        'SALIDA' => Icons.logout,
        'INICIO_DESCANSO' => Icons.free_breakfast_outlined,
        'FIN_DESCANSO' => Icons.work_history_outlined,
        'CAMBIO_SITIO' => Icons.location_on_outlined,
        _ => Icons.more_horiz,
      };

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = context.l10n;
    final intermediate = ref.watch(enabledIntermediateEventTypesProvider).valueOrNull ?? const [];
    final breakStart = intermediate.any((t) => t.eventType == 'INICIO_DESCANSO');
    final breakEnd = intermediate.any((t) => t.eventType == 'FIN_DESCANSO');
    final breakOptions = breakStart ? ref.watch(breakOptionsProvider) : null;
    // Mientras cargan las categorías no se pintan descansos: evita mostrar un instante los
    // genéricos a una empresa que sí las tiene (el servidor exigiría la categoría).
    final options = breakOptions?.valueOrNull ?? const <BreakOption>[];
    final loadingBreaks = breakOptions != null && breakOptions.isLoading && !breakOptions.hasValue;
    final named = options.isNotEmpty;
    final openId = today?.openBreakTypeId;
    final breakOpen = today?.breakOpen ?? false;
    // Un descanso abierto sin categoría (o de una que ya no se ofrece) se cierra con el genérico.
    final orphanOpenBreak = breakOpen && !options.any((o) => o.type.id == openId);

    Widget button(String code, String label, {String? breakTypeId, bool primary = false}) => NxBoton(
          label: label,
          icon: _iconFor(code),
          variant: primary || code == next ? NxBotonVariant.primary : NxBotonVariant.secondary,
          busy: activeEvent == _eventKey(code, breakTypeId),
          busyLabel: l10n.attendanceRegistering,
          block: true,
          onPressed: () => onRegister(code, breakTypeId: breakTypeId),
        );

    Widget breakPair(BreakOption option) {
      final type = option.type;
      final start = button('INICIO_DESCANSO', l10n.attendanceBreakStart(type.label), breakTypeId: type.id);
      final end = breakEnd
          ? button('FIN_DESCANSO', l10n.attendanceBreakEnd(type.label),
              breakTypeId: type.id, primary: openId == type.id,)
          : null;
      final details = [
        if (option.availability == 'ALREADY_USED') l10n.attendanceBreakUsedToday,
        if (option.availability == 'NOT_ALLOWED_FOR_SHIFT') l10n.attendanceBreakNotInShift,
        if (type.maxMinutes != null) l10n.attendanceBreakTypeMax(type.maxMinutes!),
        if (type.paid) l10n.attendanceBreakTypePaid,
      ];
      return Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          _Pair(first: start, second: end, labels: [
            l10n.attendanceBreakStart(type.label),
            if (end != null) l10n.attendanceBreakEnd(type.label),
          ],),
          if (details.isNotEmpty) ...[
            const SizedBox(height: NxTokens.space1),
            Text(details.join(' · '), style: Theme.of(context).textTheme.bodySmall),
          ],
        ],
      );
    }

    final children = <Widget>[];
    for (final t in intermediate) {
      final isBreak = t.eventType == 'INICIO_DESCANSO' || t.eventType == 'FIN_DESCANSO';
      if (isBreak && loadingBreaks) continue;
      if (isBreak && named) {
        // Los pares van una sola vez, en el lugar del Inicio de descanso.
        if (t.eventType == 'INICIO_DESCANSO') {
          for (final o in options) {
            children.add(breakPair(o));
          }
        } else if (orphanOpenBreak) {
          children.add(button(t.eventType, l10n.eventTypeLabel(t.eventType, t.label), primary: true));
        }
        continue;
      }
      children.add(button(t.eventType, l10n.eventTypeLabel(t.eventType, t.label)));
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Row(
          children: [
            Expanded(child: button('ENTRADA', l10n.eventEntrada)),
            const SizedBox(width: NxTokens.spaceGapRelated),
            Expanded(child: button('SALIDA', l10n.eventSalida)),
          ],
        ),
        for (final child in children) ...[
          const SizedBox(height: NxTokens.spaceGapRelated),
          child,
        ],
      ],
    );
  }
}

/// Dos botones lado a lado si sus etiquetas caben a medio ancho; si no (etiqueta larga, letra
/// grande), uno debajo del otro para no cortar el nombre del descanso con puntos suspensivos.
class _Pair extends StatelessWidget {
  const _Pair({required this.first, required this.second, required this.labels});

  final Widget first;
  final Widget? second;
  final List<String> labels;

  /// Lo que ocupa un botón además del texto: relleno horizontal, ícono y su separación.
  static const double _chrome = NxTokens.space4 * 2 + NxTokens.iconSizeMd + NxTokens.spaceGapInline;

  @override
  Widget build(BuildContext context) {
    final second = this.second;
    if (second == null) return first;
    final style = Theme.of(context).textTheme.labelLarge;
    final scaler = MediaQuery.textScalerOf(context);
    return LayoutBuilder(
      builder: (context, constraints) {
        final half = (constraints.maxWidth - NxTokens.spaceGapRelated) / 2;
        final fits = labels.every((label) {
          final painter = TextPainter(
            text: TextSpan(text: label, style: style),
            textDirection: Directionality.of(context),
            textScaler: scaler,
            maxLines: 1,
          )..layout();
          final width = painter.width;
          painter.dispose();
          return width + _chrome <= half;
        });
        if (fits) {
          return Row(
            children: [
              Expanded(child: first),
              const SizedBox(width: NxTokens.spaceGapRelated),
              Expanded(child: second),
            ],
          );
        }
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [first, const SizedBox(height: NxTokens.spaceGapRelated), second],
        );
      },
    );
  }
}

/// Pendientes (R5): siempre visible, con 0 cuando está al día; con fallidos, en tono error.
class _PendingStatus extends StatelessWidget {
  const _PendingStatus({required this.count, required this.failed, required this.issue});

  final int count;

  /// Marcaciones que el servidor rechazó en firme; no se reintentan solas.
  final int failed;

  /// Último motivo real de fallo. Se muestra porque, sin él, un 403 o un error del servidor se
  /// veían igual que una falta de cobertura y el colaborador esperaba una sincronización que
  /// nunca iba a llegar.
  final String? issue;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final hasFailures = failed > 0;
    final tone = hasFailures ? NxTone.error : NxTone.info;
    final c = NxColors.of(context);
    return NxAviso(
      tone: tone,
      variant: NxAvisoVariant.fila,
      liveRegion: false,
      icon: hasFailures
          ? Icons.error_outline
          : count == 0
              ? Icons.cloud_done_outlined
              : Icons.cloud_upload_outlined,
      message: hasFailures ? l10n.attendanceFailedOps : l10n.attendancePendingOps,
      action: issue == null
          ? null
          : Text(issue!, style: Theme.of(context).textTheme.bodyMedium?.copyWith(color: tone.fg(c))),
      trailing: Text(
        '${hasFailures ? failed : count}',
        style: Theme.of(context).textTheme.titleLarge?.copyWith(
              color: tone.fg(c),
              fontFeatures: const [NxTokens.fontFeatureTabular],
            ),
      ),
    );
  }
}
