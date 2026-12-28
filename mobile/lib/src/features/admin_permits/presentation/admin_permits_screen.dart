import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/i18n/l10n.dart';
import '../../../core/ui/nx_ui.dart';
import '../../auth/data/auth_repository.dart';
import '../../permits/domain/permit_models.dart';
import '../../permits/presentation/permits_screen.dart'
    show permitReasonLabel, permitStatusLabel, permitStatusTone, permitTypeIcon, permitTypeLabel;
import '../application/admin_permits_controller.dart';
import '../domain/admin_permit_models.dart';

/// Aprobar permisos (V40, `permit:manage`): solicitudes PENDING de los colaboradores, de la más
/// reciente a la más antigua, como la bandeja de vacaciones. Tocar una fila abre su hoja con el
/// detalle y la decisión. El goce de sueldo lo decide RR. HH. después, desde el portal.
class AdminPermitsScreen extends ConsumerWidget {
  const AdminPermitsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final state = ref.watch(adminPermitsControllerProvider);
    final controller = ref.read(adminPermitsControllerProvider.notifier);
    final l10n = context.l10n;
    // Las propias no se listan: el servidor no deja decidirlas (403 SELF_DECISION). Se quitan aquí y
    // no en el controlador para que «Cargar más» siga contando con el total del servidor.
    final myId = ref.watch(meProvider).valueOrNull?.userId;
    final items = [
      for (final r in state.items)
        if (myId == null || r.userId != myId) r,
    ];
    final failed = state.error == AdminPermitsError.load && items.isEmpty && !state.loading;

    return Scaffold(
      appBar: AppBar(title: Text(l10n.homeApprovePermitsTitle)),
      body: NxConCarga(
        loading: state.loading,
        label: l10n.commonLoading,
        child: RefreshIndicator(
          onRefresh: controller.load,
          child: NxContenido(
            children: [
              if (failed)
                NxEstadoVacio.error(
                  title: l10n.commonLoadError,
                  description: l10n.commonLoadErrorHint,
                  retryLabel: l10n.commonRetry,
                  onRetry: controller.load,
                )
              else if (items.isEmpty && !state.loading && (state.items.isEmpty || !state.hasMore))
                NxEstadoVacio(icon: Icons.event_available_outlined, title: l10n.adminPermitsEmpty)
              else if (state.items.isNotEmpty) ...[
                if (items.isNotEmpty)
                  NxLista(
                    children: [
                      for (final r in items) _RequestTile(request: r, onTap: () => _openDetail(context, r, controller)),
                    ],
                  ),
                if (state.error == AdminPermitsError.loadMore)
                  NxAviso(tone: NxTone.error, message: l10n.adminVacationsLoadMoreError),
                if (state.hasMore)
                  Center(
                    child: NxBoton(
                      label: l10n.adminVacationsLoadMore,
                      variant: NxBotonVariant.secondary,
                      busy: state.loadingMore,
                      onPressed: controller.loadMore,
                    ),
                  ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

/// Cuándo aplica: rango y días si es falta; fecha y hora autorizada si no.
String _when(BuildContext context, MyPermit p) {
  final l10n = context.l10n;
  if (p.isAbsence) {
    final range = p.startDate == p.endDate
        ? fullIsoDate(context, p.startDate)
        : '${fullIsoDate(context, p.startDate)} – ${fullIsoDate(context, p.endDate)}';
    return '$range · ${l10n.vacationsDays(p.days)}';
  }
  return '${fullIsoDate(context, p.startDate)} · ${p.shortTime ?? ''}';
}

/// Fila: colaborador, tipo y motivo, cuándo, chip de estado.
class _RequestTile extends StatelessWidget {
  const _RequestTile({required this.request, required this.onTap});

  final AdminPermit request;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = context.l10n;
    final p = request.permit;
    return NxListaFila(
      leading: permitTypeIcon(p.type),
      // El nombre identifica a quién se aprueba: completo, aunque ocupe varias líneas.
      title: Text(request.userName),
      subtitle: [
        Text('${permitTypeLabel(l10n, p.type)} · ${permitReasonLabel(l10n, p.reason)}'),
        Text(_when(context, p), style: const TextStyle(fontFeatures: [NxTokens.fontFeatureTabular])),
      ],
      trailing: NxChip(label: permitStatusLabel(l10n, p.status), tone: permitStatusTone(p.status)),
      onTap: onTap,
    );
  }
}

Future<void> _openDetail(BuildContext context, AdminPermit request, AdminPermitsController controller) async {
  final approved = await showNxHoja<bool>(context, (_) => _ResolveSheet(request: request, controller: controller));
  if (approved != null && context.mounted) {
    final l10n = context.l10n;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(approved ? l10n.adminVacationsApproved : l10n.adminVacationsRejected)),
    );
  }
}

/// Hoja de detalle y resolución. Devuelve por [Navigator.pop] `true` si se aprobó, `false` si se
/// rechazó.
class _ResolveSheet extends StatefulWidget {
  const _ResolveSheet({required this.request, required this.controller});

  final AdminPermit request;
  final AdminPermitsController controller;

  /// Largo máximo de `permits.resolution_note`.
  static const noteMaxLength = 500;

  @override
  State<_ResolveSheet> createState() => _ResolveSheetState();
}

class _ResolveSheetState extends State<_ResolveSheet> {
  final _note = TextEditingController();

  /// Decisión en curso (`true` aprobar); su botón muestra la carga.
  bool? _saving;
  String? _error;

  @override
  void dispose() {
    _note.dispose();
    super.dispose();
  }

  Future<void> _resolve(bool approve) async {
    if (_saving != null) return;
    setState(() {
      _saving = approve;
      _error = null;
    });
    final outcome = await widget.controller.resolve(widget.request, approve: approve, note: _note.text.trim());
    if (!mounted) return;
    final l10n = context.l10n;
    switch (outcome) {
      case PermitResolveOutcome.resolved:
        Navigator.of(context).pop(approve);
      case PermitResolveOutcome.conflict:
        setState(() {
          _saving = null;
          _error = l10n.adminPermitsConflict;
        });
      case PermitResolveOutcome.failed:
        setState(() {
          _saving = null;
          _error = l10n.adminVacationsResolveError;
        });
    }
  }

  @override
  Widget build(BuildContext context) {
    final r = widget.request;
    final p = r.permit;
    final l10n = context.l10n;
    final c = NxColors.of(context);
    final code = r.employeeCode;
    return NxHoja(
      title: r.userName,
      closeLabel: l10n.commonClose,
      subtitle: code == null || code.isEmpty ? null : Text(code, style: NxTokens.textCode.copyWith(color: c.textSecondary)),
      body: [
        if (_error != null) NxAviso(key: ValueKey(_error), tone: NxTone.error, message: _error!),
        NxDatoBloque(label: l10n.permitTypeLabel, value: permitTypeLabel(l10n, p.type)),
        NxDatoBloque(label: l10n.permitReasonLabel, value: permitReasonLabel(l10n, p.reason)),
        NxDatoBloque(label: p.isAbsence ? l10n.adminVacationsPeriod : l10n.permitDateLabel, value: _when(context, p)),
        NxDatoBloque(label: l10n.permitNotesLabel, value: p.notes),
        NxDatoBloque(
          label: l10n.adminVacationsStatus,
          child: Align(
            alignment: Alignment.centerLeft,
            child: NxChip(label: permitStatusLabel(l10n, p.status), tone: permitStatusTone(p.status)),
          ),
        ),
        if (r.isPending)
          NxCampo(
            label: l10n.adminVacationsNoteLabel,
            hint: l10n.adminVacationsNoteHint,
            controller: _note,
            maxLength: _ResolveSheet.noteMaxLength,
            minLines: 3,
            maxLines: null,
            keyboardType: TextInputType.multiline,
            textCapitalization: TextCapitalization.sentences,
          ),
      ],
      footer: r.isPending
          ? Row(
              children: [
                Expanded(
                  child: NxBoton(
                    label: l10n.adminVacationsReject,
                    icon: Icons.close,
                    variant: NxBotonVariant.secondary,
                    busy: _saving == false,
                    block: true,
                    onPressed: () => _resolve(false),
                  ),
                ),
                const SizedBox(width: NxTokens.spaceGapInline),
                Expanded(
                  child: NxBoton(
                    label: l10n.adminVacationsApprove,
                    icon: Icons.check,
                    busy: _saving == true,
                    block: true,
                    onPressed: () => _resolve(true),
                  ),
                ),
              ],
            )
          : null,
    );
  }
}
