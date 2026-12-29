import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/i18n/l10n.dart';
import '../../core/ui/nx_ui.dart';
import '../attendance/application/attendance_controller.dart';
import '../auth/application/auth_controller.dart';
import 'app_update.dart';

/// Abre la tienda en la ficha de la app; `false` si no se pudo.
final openStoreProvider = Provider<Future<bool> Function(Uri)>(
  (ref) => (url) => launchUrl(url, mode: LaunchMode.externalApplication),
);

/// Muestra el aviso de nueva versión encima de cualquier pantalla. [child] sigue montado debajo, así
/// que los registros pendientes se siguen enviando aunque la actualización sea obligatoria.
///
/// No usa `showDialog`: la redirección al iniciar sesión cambia la ruta y se llevaría el diálogo.
class AppUpdateGate extends ConsumerStatefulWidget {
  const AppUpdateGate({required this.child, this.recheckAfter = const Duration(minutes: 10), super.key});

  final Widget child;

  /// Tiempo fuera de la app para volver a consultar. Tomar la foto de un registro también manda la
  /// app atrás, y ahí no debe aparecer nada.
  final Duration recheckAfter;

  @override
  ConsumerState<AppUpdateGate> createState() => _AppUpdateGateState();
}

class _AppUpdateGateState extends ConsumerState<AppUpdateGate> with WidgetsBindingObserver {
  late final AppLifecycleListener _lifecycle;
  DateTime? _leftAt;
  bool _visible = false;
  bool _storeFailed = false;

  @override
  void initState() {
    super.initState();
    // Se registra antes que el Router (es su ancestro): recibe primero el botón Atrás.
    WidgetsBinding.instance.addObserver(this);
    _lifecycle = AppLifecycleListener(onPause: () => _leftAt = DateTime.now(), onRestart: _returned);
    unawaited(Future.microtask(_check));
  }

  void _check() {
    if (mounted) unawaited(ref.read(appUpdateControllerProvider.notifier).check());
  }

  void _returned() {
    final left = _leftAt;
    final blocked = ref.read(appUpdateControllerProvider)?.required ?? false;
    if (blocked || left == null || DateTime.now().difference(left) >= widget.recheckAfter) _check();
  }

  @override
  Future<bool> didPopRoute() async {
    if (!_visible) return false;
    if (ref.read(appUpdateControllerProvider)?.required ?? false) {
      await SystemNavigator.pop();
    } else {
      _postpone();
    }
    return true;
  }

  void _postpone() => unawaited(ref.read(appUpdateControllerProvider.notifier).postpone());

  Future<void> _openStore(Uri url) async {
    bool opened;
    try {
      opened = await ref.read(openStoreProvider)(url);
    } on PlatformException {
      opened = false;
    }
    if (mounted) setState(() => _storeFailed = !opened);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _lifecycle.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final update = ref.watch(appUpdateControllerProvider);
    // A mitad de un registro se espera a que termine.
    final registering = update != null &&
        ref.watch(authControllerProvider.select((s) => s.isAuthenticated)) &&
        ref.watch(attendanceControllerProvider.select((s) => s.busy));
    _visible = update != null && !registering;
    return Stack(
      children: [
        ExcludeFocus(excluding: _visible, child: widget.child),
        if (_visible) ...[
          ModalBarrier(dismissible: false, color: NxColors.of(context).overlayScrim),
          FocusScope(
            autofocus: true,
            child: _UpdateNotice(
              update: update!,
              storeFailed: _storeFailed,
              onUpdate: () => _openStore(update.url),
              onLater: _postpone,
            ),
          ),
        ],
      ],
    );
  }
}

class _UpdateNotice extends StatelessWidget {
  const _UpdateNotice({
    required this.update,
    required this.storeFailed,
    required this.onUpdate,
    required this.onLater,
  });

  final AppUpdate update;
  final bool storeFailed;
  final VoidCallback onUpdate;
  final VoidCallback onLater;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    return AlertDialog(
      scrollable: true,
      icon: Icon(Icons.system_update, size: NxTokens.iconSizeXl, color: NxColors.of(context).actionPrimary),
      title: Text(
        update.required ? l10n.updateRequiredTitle : l10n.updateAvailableTitle,
        textAlign: TextAlign.center,
      ),
      // Los botones van en el contenido: con letra grande se desplazan con él en vez de salirse.
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            update.required ? l10n.updateRequiredBody : l10n.updateAvailableBody(update.version),
            textAlign: TextAlign.center,
          ),
          if (storeFailed) ...[
            const SizedBox(height: NxTokens.spaceGapRelated),
            NxAviso(tone: NxTone.error, message: l10n.updateStoreError),
          ],
          const SizedBox(height: NxTokens.space16),
          NxBoton(label: l10n.updateAction, onPressed: onUpdate, block: true),
          if (!update.required) ...[
            const SizedBox(height: NxTokens.space8),
            NxBoton(
              label: l10n.updateLater,
              onPressed: onLater,
              variant: NxBotonVariant.tertiary,
              block: true,
            ),
          ],
        ],
      ),
    );
  }
}
