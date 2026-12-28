import 'dart:async';

import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../features/attendance/application/attendance_controller.dart';
import '../features/attendance/application/today_attendance.dart';
import '../features/auth/application/auth_controller.dart';
import '../features/auth/data/auth_repository.dart';
import '../features/notifications/data/notification_repository.dart';
import '../features/profile/data/profile_repository.dart';

/// Mantiene la app al día sin cerrar sesión: envía los registros pendientes al abrir, al volver y
/// cada minuto con la app a la vista, y refresca los datos de Inicio al volver.
///
/// ponytail: con la app cerrada no se envía nada; para eso haría falta un trabajo en segundo plano
/// del sistema (workmanager / BGTaskScheduler). Un timer evita sumar un plugin de conectividad.
class AppResume extends ConsumerStatefulWidget {
  const AppResume({required this.child, super.key});

  static const syncEvery = Duration(minutes: 1);

  final Widget child;

  @override
  ConsumerState<AppResume> createState() => _AppResumeState();
}

class _AppResumeState extends ConsumerState<AppResume> {
  late final AppLifecycleListener _lifecycle;
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    // onRestart: volver del segundo plano. Los diálogos del sistema (huella, permisos) no cuentan.
    _lifecycle = AppLifecycleListener(onRestart: _resumed, onPause: () => _timer?.cancel());
    _startTimer();
    // Al abrir la app con sesión guardada (o tras iniciarla) se envía lo que quedó pendiente.
    ref.listenManual(
      authControllerProvider.select((s) => s.isAuthenticated),
      (_, signedIn) {
        if (signedIn) _sync();
      },
      fireImmediately: true,
    );
  }

  void _startTimer() {
    _timer?.cancel();
    _timer = Timer.periodic(AppResume.syncEvery, (_) => _sync());
  }

  bool get _signedIn {
    final auth = ref.read(authControllerProvider);
    return auth.isAuthenticated && !auth.loading; // `loading`: cerrando sesión
  }

  void _sync() {
    if (_signedIn) unawaited(ref.read(attendanceControllerProvider.notifier).autoSync());
  }

  Future<void> _resumed() async {
    _startTimer();
    // La cámara de la evidencia también manda la app atrás: a mitad de un registro no se toca nada.
    if (!_signedIn || ref.read(attendanceControllerProvider).busy) return;
    _sync();
    // Se refresca solo si el servidor responde: sin red, recargar cambiaría lo que ya se ve por un
    // error y olvidaría el último registro del día (y con él, el descanso abierto).
    try {
      await ref.read(authRepositoryProvider).me();
    } catch (_) {
      return;
    }
    if (!mounted || !_signedIn) return;
    ref.invalidate(meProvider);
    ref.invalidate(myProfileProvider);
    ref.invalidate(todayAttendanceProvider);
    ref.invalidate(unreadNoticesProvider);
  }

  @override
  void dispose() {
    _timer?.cancel();
    _lifecycle.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => widget.child;
}
