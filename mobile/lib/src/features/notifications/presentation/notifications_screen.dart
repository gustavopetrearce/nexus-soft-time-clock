import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../../core/i18n/l10n.dart';
import '../../../core/ui/nx_ui.dart';
import '../data/notification_repository.dart';

/// Mis notificaciones: lo que se decidió de mis vacaciones, permisos, incapacidades y retardos.
/// Al abrirla se marcan leídas; las que llegaron sin leer se ven en negritas esta vez.
class NotificationsScreen extends ConsumerStatefulWidget {
  const NotificationsScreen({super.key});

  @override
  ConsumerState<NotificationsScreen> createState() => _NotificationsScreenState();
}

class _NotificationsScreenState extends ConsumerState<NotificationsScreen> {
  @override
  void initState() {
    super.initState();
    _markRead();
  }

  Future<void> _markRead() async {
    final notices = await ref.read(myNoticesProvider.future).catchError((_) => const <AppNotice>[]);
    if (notices.every((n) => n.read)) return;
    try {
      await ref.read(notificationRepositoryProvider).markAllRead();
      ref.invalidate(unreadNoticesProvider);
    } catch (_) {
      // Sin red: se marcarán la próxima vez.
    }
  }

  @override
  Widget build(BuildContext context) {
    final notices = ref.watch(myNoticesProvider);
    final l10n = context.l10n;
    return Scaffold(
      appBar: AppBar(title: Text(l10n.notificationsTitle)),
      body: RefreshIndicator(
        onRefresh: () async => ref.invalidate(myNoticesProvider),
        child: ListView(
          padding: const EdgeInsets.all(NxTokens.spaceInsetPage),
          children: [
            notices.when(
              loading: () =>
                  const Center(child: Padding(padding: EdgeInsets.all(24), child: CircularProgressIndicator())),
              error: (e, _) => NxEstadoVacio.error(
                title: l10n.commonLoadError,
                description: l10n.commonLoadErrorHint,
                retryLabel: l10n.commonRetry,
                onRetry: () => ref.invalidate(myNoticesProvider),
              ),
              data: (list) => list.isEmpty
                  ? NxEstadoVacio(icon: Icons.notifications_none, title: l10n.notificationsEmpty)
                  : Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [for (final n in list) _NoticeTile(notice: n)],
                    ),
            ),
          ],
        ),
      ),
    );
  }
}

class _NoticeTile extends StatelessWidget {
  const _NoticeTile({required this.notice});
  final AppNotice notice;

  @override
  Widget build(BuildContext context) {
    final c = NxColors.of(context);
    final text = Theme.of(context).textTheme;
    final n = notice;
    final rejected = n.type.endsWith('REJECTED') || n.type.endsWith('DENIED');
    return Card(
      margin: const EdgeInsets.only(bottom: NxTokens.spaceGapRelated),
      child: Padding(
        padding: const EdgeInsets.all(NxTokens.spaceInsetCard),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(
              rejected ? Icons.cancel_outlined : Icons.check_circle_outline,
              color: rejected ? c.statusErrorFg : c.actionPrimary,
            ),
            const SizedBox(width: NxTokens.space2),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    n.title,
                    style: text.titleSmall?.copyWith(fontWeight: n.read ? FontWeight.w500 : FontWeight.w700),
                  ),
                  const SizedBox(height: NxTokens.space1),
                  Text(n.body, style: text.bodyMedium),
                  if (n.createdAt != null) ...[
                    const SizedBox(height: NxTokens.space1),
                    Text(
                      '${fullDate(context, n.createdAt!)} ${DateFormat.Hm().format(n.createdAt!)}',
                      style: text.bodySmall?.copyWith(
                        color: c.textSecondary,
                        fontFeatures: const [NxTokens.fontFeatureTabular],
                      ),
                    ),
                  ],
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
