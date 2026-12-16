import 'dart:io' show Platform;
import 'dart:ui' show PlatformDispatcher;

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart' show Locale;
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:timezone/timezone.dart' as tz;

import '../../../../l10n/app_localizations.dart';
import '../../../core/i18n/locale_controller.dart';
import '../../auth/application/auth_controller.dart';
import '../data/break_type_service.dart';
import '../data/upcoming_shift_service.dart';
import 'shift_live_plan.dart';
import '../domain/break_type.dart';
import 'today_attendance.dart';

/// Lleva el [ShiftLivePlan] al teléfono: Live Activity en iOS (canal `nexus/live_activity`, ver
/// `ios/Runner/AppDelegate.swift`), notificación fija con cuenta regresiva en Android, y avisos
/// programados en ambos. Un fallo de la plataforma nunca rompe la app: solo se pierde el aviso.
class ShiftLiveNotifier {
  final _plugin = FlutterLocalNotificationsPlugin();
  static const _ios = MethodChannel('nexus/live_activity');
  static const _liveId = 1000;
  static const _reminderIds = [2000, 2001, 2002, 2003, 2004, 2005];
  bool _ready = false;

  Future<void> _init() async {
    if (_ready) return;
    await _plugin.initialize(
      settings: const InitializationSettings(
        android: AndroidInitializationSettings('@mipmap/ic_launcher'),
        iOS: DarwinInitializationSettings(
          requestAlertPermission: false,
          requestBadgePermission: false,
          requestSoundPermission: false,
        ),
      ),
    );
    await _plugin
        .resolvePlatformSpecificImplementation<AndroidFlutterLocalNotificationsPlugin>()
        ?.requestNotificationsPermission();
    await _plugin
        .resolvePlatformSpecificImplementation<IOSFlutterLocalNotificationsPlugin>()
        ?.requestPermissions(alert: true, sound: true);
    _ready = true;
  }

  Future<void> apply(ShiftLivePlan plan, AppLocalizations l10n) async {
    try {
      await _init();
      final hm = DateFormat.Hm(l10n.localeName);
      await _showLive(plan.live, l10n, hm);
      for (final id in _reminderIds) {
        await _plugin.cancel(id: id);
      }
      final reminderDetails = NotificationDetails(
        android: AndroidNotificationDetails(
          'shift_reminders',
          l10n.reminderChannelName,
          importance: Importance.high,
          priority: Priority.high,
        ),
        iOS: const DarwinNotificationDetails(),
      );
      for (final (i, r) in plan.reminders.take(_reminderIds.length).indexed) {
        final (title, body) = switch (r.kind) {
          LiveKind.entry => (l10n.reminderEntryTitle, l10n.reminderEntryBody(r.name, hm.format(r.target))),
          LiveKind.breakTime => (l10n.reminderBreakTitle(r.name), l10n.reminderBreakBody),
          LiveKind.shift => (l10n.reminderExitTitle, l10n.reminderExitBody(r.name)),
        };
        await _plugin.zonedSchedule(
          id: _reminderIds[i],
          scheduledDate: tz.TZDateTime.from(r.at.toUtc(), tz.UTC),
          notificationDetails: reminderDetails,
          // ponytail: inexacto (puede llegar unos minutos tarde en reposo); exacto pide SCHEDULE_EXACT_ALARM.
          androidScheduleMode: AndroidScheduleMode.inexactAllowWhileIdle,
          title: title,
          body: body,
        );
      }
    } catch (_) {
      // Sin permiso, sin plugin (pruebas) o iOS < 16.2: la app sigue igual.
    }
  }

  Future<void> _showLive(LiveCountdown? live, AppLocalizations l10n, DateFormat hm) async {
    if (live == null) {
      if (Platform.isIOS) await _ios.invokeMethod('end');
      await _plugin.cancel(id: _liveId);
      return;
    }
    final subtitle = switch (live.kind) {
      LiveKind.entry => l10n.liveEntryAt(hm.format(live.endsAt)),
      LiveKind.shift => l10n.liveShiftEndsAt(hm.format(live.endsAt)),
      LiveKind.breakTime => l10n.liveBreakEndsAt(hm.format(live.endsAt)),
    };
    if (Platform.isIOS) {
      await _ios.invokeMethod('update', {
        'title': live.title,
        'subtitle': subtitle,
        'endsAtMs': live.endsAt.millisecondsSinceEpoch,
        'kind': live.kind.name,
      });
      return;
    }
    await _plugin.show(
      id: _liveId,
      title: live.title,
      body: subtitle,
      notificationDetails: NotificationDetails(
        android: AndroidNotificationDetails(
          'shift_live',
          l10n.liveChannelName,
          importance: Importance.low,
          priority: Priority.low,
          ongoing: true,
          autoCancel: false,
          onlyAlertOnce: true,
          silent: true,
          when: live.endsAt.millisecondsSinceEpoch,
          usesChronometer: true,
          chronometerCountDown: true,
        ),
      ),
    );
  }
}

final shiftLiveNotifierProvider = Provider<ShiftLiveNotifier>((ref) => ShiftLiveNotifier());

/// Recalcula y aplica el plan con cada cambio de la jornada (registro, sincronización) o de la
/// sesión. Sin sesión, quita la cuenta regresiva y los avisos.
final shiftLiveSyncProvider = FutureProvider<void>((ref) async {
  final notifier = ref.watch(shiftLiveNotifierProvider);
  final locale = ref.watch(localeControllerProvider) ?? Locale(PlatformDispatcher.instance.locale.languageCode);
  final l10n = lookupAppLocalizations(AppLocalizations.supportedLocales.contains(locale) ? locale : const Locale('es'));
  if (!ref.watch(authControllerProvider.select((s) => s.isAuthenticated))) {
    await notifier.apply(ShiftLivePlan.empty, l10n);
    return;
  }
  final today = await ref.watch(todayAttendanceProvider.future);
  final shifts = await ref.read(upcomingShiftServiceProvider).upcoming().catchError((_) => <UpcomingShift>[]);
  final breakTypes = await ref.read(breakTypeServiceProvider).enabled().catchError((_) => <BreakType>[]);
  await notifier.apply(
    planShiftLive(today: today, shifts: shifts, breakTypes: breakTypes, now: DateTime.now()),
    l10n,
  );
});
