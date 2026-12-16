// Arnés de la auditoría responsive (skill flutter-responsive-audit): monta cada ruta con datos
// sintéticos largos en la matriz de tamaños, insets del sistema y escala de texto, y reporta los
// desbordamientos. Los tamaños son lógicos y sintéticos: no sustituyen un dispositivo real.
import 'dart:async';
import 'dart:io';

import 'package:dio/dio.dart';
import 'package:drift/drift.dart' show DatabaseConnection;
import 'package:drift/native.dart';
import 'package:flutter/material.dart' hide Viewport;
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/l10n/app_localizations.dart';
import 'package:nexus_time_clock/src/app/theme.dart';
import 'package:nexus_time_clock/src/core/db/app_database.dart';
import 'package:nexus_time_clock/src/core/i18n/locale_controller.dart';
import 'package:nexus_time_clock/src/core/services/location_service.dart';
import 'package:nexus_time_clock/src/features/admin_permits/data/admin_permit_repository.dart';
import 'package:nexus_time_clock/src/features/admin_permits/domain/admin_permit_models.dart';
import 'package:nexus_time_clock/src/features/admin_permits/presentation/admin_permits_screen.dart';
import 'package:nexus_time_clock/src/features/admin_vacations/data/admin_vacation_repository.dart';
import 'package:nexus_time_clock/src/features/admin_vacations/domain/admin_vacation_models.dart';
import 'package:nexus_time_clock/src/features/admin_vacations/presentation/admin_vacations_screen.dart';
import 'package:nexus_time_clock/src/features/attendance/application/attendance_controller.dart';
import 'package:nexus_time_clock/src/features/attendance/application/today_attendance.dart';
import 'package:nexus_time_clock/src/features/attendance/data/attendance_history_service.dart';
import 'package:nexus_time_clock/src/features/attendance/data/event_type_service.dart';
import 'package:nexus_time_clock/src/features/attendance/domain/attendance_event_type.dart';
import 'package:nexus_time_clock/src/features/attendance/domain/attendance_record.dart';
import 'package:nexus_time_clock/src/features/attendance/domain/break_type.dart';
import 'package:nexus_time_clock/src/features/attendance/presentation/attendance_history_screen.dart';
import 'package:nexus_time_clock/src/features/attendance/presentation/attendance_screen.dart';
import 'package:nexus_time_clock/src/features/auth/application/auth_controller.dart';
import 'package:nexus_time_clock/src/features/auth/data/auth_repository.dart';
import 'package:nexus_time_clock/src/features/auth/domain/auth_models.dart';
import 'package:nexus_time_clock/src/features/auth/presentation/change_password_screen.dart';
import 'package:nexus_time_clock/src/features/auth/presentation/login_screen.dart';
import 'package:nexus_time_clock/src/features/home/presentation/home_screen.dart';
import 'package:nexus_time_clock/src/features/notifications/data/notification_repository.dart';
import 'package:nexus_time_clock/src/features/notifications/presentation/notifications_screen.dart';
import 'package:nexus_time_clock/src/features/permits/data/permit_repository.dart';
import 'package:nexus_time_clock/src/features/permits/domain/permit_models.dart';
import 'package:nexus_time_clock/src/features/permits/presentation/permits_screen.dart';
import 'package:nexus_time_clock/src/features/profile/data/profile_repository.dart';
import 'package:nexus_time_clock/src/features/profile/domain/my_contract.dart';
import 'package:nexus_time_clock/src/features/profile/domain/my_profile.dart';
import 'package:nexus_time_clock/src/features/profile/presentation/profile_screen.dart';
import 'package:nexus_time_clock/src/features/sanctions/data/sanction_repository.dart';
import 'package:nexus_time_clock/src/features/sanctions/domain/sanction_models.dart';
import 'package:nexus_time_clock/src/features/sanctions/presentation/sanctions_screen.dart';
import 'package:nexus_time_clock/src/features/vacations/data/vacation_repository.dart';
import 'package:nexus_time_clock/src/features/vacations/domain/vacation_models.dart';
import 'package:nexus_time_clock/src/features/vacations/presentation/vacations_screen.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Viewport lógico con los insets del sistema de ese tipo de equipo.
class Viewport {
  const Viewport(this.name, this.width, this.height, {this.padding = EdgeInsets.zero});

  final String name;
  final double width;
  final double height;
  final EdgeInsets padding;

  @override
  String toString() => '$name ${width.toInt()}x${height.toInt()}';
}

// Insets típicos (dp): barra de estado Android 24, navegación de 3 botones 48 y de gestos 16;
// iPhone con notch 47/34, con botón Home 20/0; horizontal con recortes laterales.
const _android3 = EdgeInsets.only(top: 24, bottom: 48);
const _androidGestures = EdgeInsets.only(top: 24, bottom: 16);
const _iphoneNotch = EdgeInsets.only(top: 47, bottom: 34);
const _iphoneHome = EdgeInsets.only(top: 20);
const _landscapeNotch = EdgeInsets.only(left: 47, right: 47, bottom: 21);

const viewports = <Viewport>[
  Viewport('Android compacto 3 botones', 320, 568, padding: _android3),
  Viewport('Android compacto gestos', 360, 640, padding: _androidGestures),
  Viewport('Android común 3 botones', 360, 800, padding: _android3),
  Viewport('Android grande gestos', 412, 915, padding: _androidGestures),
  Viewport('iPhone con botón Home', 375, 667, padding: _iphoneHome),
  Viewport('iPhone notch', 390, 844, padding: _iphoneNotch),
  Viewport('iPhone Pro Max', 430, 932, padding: _iphoneNotch),
  Viewport('iPad vertical', 820, 1180, padding: EdgeInsets.only(top: 24, bottom: 20)),
  Viewport('iPad ventana estrecha', 400, 900, padding: EdgeInsets.only(top: 24, bottom: 20)),
  Viewport('Tablet Android', 800, 1280, padding: _androidGestures),
  Viewport('Horizontal teléfono', 640, 360, padding: _landscapeNotch),
  Viewport('Horizontal bajo', 800, 360, padding: EdgeInsets.only(bottom: 21)),
];

const textScales = <double>[1.0, 1.3, 1.5, 2.0];

/// Aplica el viewport y la escala; se restauran solos al terminar la prueba.
void applyViewport(WidgetTester tester, Viewport v, double scale) {
  tester.view.devicePixelRatio = 1;
  tester.view.physicalSize = Size(v.width, v.height);
  final p = FakeViewPadding(left: v.padding.left, top: v.padding.top, right: v.padding.right, bottom: v.padding.bottom);
  tester.view.padding = p;
  tester.view.viewPadding = p;
  tester.platformDispatcher.textScaleFactorTestValue = scale;
}

void resetViewport(WidgetTester tester) {
  tester.view.reset();
  tester.platformDispatcher.clearTextScaleFactorTestValue();
}

// ---------------------------------------------------------------- datos sintéticos largos

const longName = 'María Guadalupe Hernández de la Fuente Rodríguez';
/// Inicio de [longNote]: su vista previa de una línea en las listas es un recorte aceptado.
const notePreviewPrefix = 'Cita médica de especialidad';
const longNote = 'Cita médica de especialidad en la clínica del IMSS al otro lado de la ciudad; '
    'regreso en cuanto termine y repongo el tiempo el sábado si hace falta.';

Me me({List<String> permissions = const ['permit:request', 'permit:manage', 'vacation:approve']}) => Me(
      userId: 'u1',
      tenantId: 't1',
      platformAdmin: false,
      roles: const ['EMPLOYEE'],
      permissions: permissions,
    );

MyProfile profile() => MyProfile.fromJson(const {
      'userId': 'u1',
      'fullName': longName,
      'email': 'maria.guadalupe.hernandez.delafuente@empresa-con-nombre-largo.com.mx',
      'employeeCode': 'EMP-000123456',
      'phone': '+52 55 1234 5678',
      'address': 'Av. Insurgentes Sur 1234, Int. 56, Col. Del Valle Centro, Benito Juárez, CDMX, C.P. 03100',
      'emergencyContactName': 'José Antonio Hernández de la Fuente',
      'emergencyContactPhone': '+52 55 8765 4321',
      'hireDate': '2019-03-01',
      'birthDate': '1990-07-15',
      'gender': 'F',
    });

AttendanceRecord record(String type, int minutesAgo, {String status = 'ACCEPTED'}) => AttendanceRecord(
      eventType: type,
      status: status,
      serverTime: DateTime.now().subtract(Duration(minutes: minutesAgo)),
      workCenter: 'Centro de Distribución Norte — Nave Industrial 3, Andén de Carga',
    );

BreakOption breakOption(String id, String label) => BreakOption(
      type: BreakType(id: id, code: id.toUpperCase(), label: label, enabled: true, paid: false),
      availability: 'AVAILABLE',
    );

Map<String, dynamic> _permitJson(int i, String status) => {
      'id': 'p$i',
      'userName': longName,
      'employeeCode': 'EMP-00012345$i',
      'type': i.isEven ? 'LATE_ARRIVAL' : 'FULL_DAY',
      'reason': 'MEDICO',
      'startDate': '2026-12-0${i + 1}',
      'endDate': '2026-12-0${i + 2}',
      'days': 2,
      'timeAt': '10:30:00',
      'status': status,
      'payStatus': 'PENDING_REVIEW',
      'notes': longNote,
      'resolutionNote': status == 'PENDING' ? null : longNote,
      'resolvedByName': status == 'PENDING' ? null : longName,
      'requestedByEmployee': true,
    };

Map<String, dynamic> _vacationJson(int i, String status) => {
      'id': 'v$i',
      'userId': 'u$i',
      'userName': longName,
      'employeeCode': 'EMP-00012345$i',
      'startDate': '2026-12-1$i',
      'endDate': '2026-12-2$i',
      'days': 8,
      'status': status,
      'reason': longNote,
      'resolutionNote': status == 'PENDING' ? null : longNote,
      'createdAt': '2026-12-01T10:00:00Z',
      'canRequestCancellation': status == 'APPROVED',
    };

// ---------------------------------------------------------------- fakes sin red ni base real

class _Unauthenticated extends AuthController {
  @override
  AuthState build() => const AuthState(status: AuthStatus.unauthenticated);
}

class _IdleAttendance extends AttendanceController {
  @override
  AttendanceUiState build() => const AttendanceUiState(pendingCount: 3);
}

class _Notices extends NotificationRepository {
  _Notices() : super(Dio());

  @override
  Future<void> markAllRead() async {}
}

/// Estado de los datos remotos con que se monta una ruta.
enum DataState { full, empty, error, loading }

/// [full] o [empty] según el estado; error de red o una carga que nunca termina.
Future<T> data<T>(DataState s, T full, T empty) => switch (s) {
      DataState.full => Future.value(full),
      DataState.empty => Future.value(empty),
      DataState.error => Future.error(DioException(requestOptions: RequestOptions(path: '/'))),
      DataState.loading => Completer<T>().future,
    };

class _History extends AttendanceHistoryService {
  _History(this.state) : super(Dio());

  final DataState state;

  @override
  Future<List<AttendanceRecord>> myHistory({DateTime? from, DateTime? to, int limit = 100}) =>
      data(state, [for (var i = 0; i < 12; i++) record(i.isEven ? 'ENTRADA' : 'SALIDA', 60 * 24 * i + 5)], const []);
}

class _AdminPermits extends AdminPermitRepository {
  _AdminPermits(this.state) : super(Dio());

  final DataState state;

  @override
  Future<PagedPermits> pending({int page = 0, int size = 20}) => data(
        state,
        PagedPermits.fromJson({
          'content': [for (var i = 0; i < 6; i++) _permitJson(i, 'PENDING')],
          'page': 0,
          'totalElements': 6,
        }),
        PagedPermits.fromJson(const {'content': [], 'page': 0, 'totalElements': 0}),
      );
}

class _AdminVacations extends AdminVacationRepository {
  _AdminVacations(this.state) : super(Dio());

  final DataState state;

  @override
  Future<PagedVacations> list({int page = 0, int size = 20, String? status, bool cancellationPending = false}) => data(
        state,
        PagedVacations.fromJson({
          'content': [for (var i = 0; i < 6; i++) _vacationJson(i, 'PENDING')],
          'page': 0,
          'totalElements': 6,
          'totalPages': 1,
        }),
        PagedVacations.fromJson(const {'content': [], 'page': 0, 'totalElements': 0, 'totalPages': 0}),
      );
}

typedef RouteOverrides = List<Override> Function(SharedPreferences prefs, AppDatabase db, DataState state);

/// Una ruta auditada: su pantalla, lo que necesita para montarse sin red y los estados de datos
/// que tiene (las que no dependen del servidor solo tienen [DataState.full]).
class AuditedRoute {
  const AuditedRoute(this.path, this.screen, this.overrides, {this.states = DataState.values});

  final String path;
  final Widget screen;
  final RouteOverrides overrides;
  final List<DataState> states;
}

List<Override> _session(SharedPreferences prefs, [DataState state = DataState.full]) => [
      sharedPreferencesProvider.overrideWithValue(prefs),
      meProvider.overrideWith((ref) async => me()),
      myProfileProvider.overrideWith((ref) => data(state, profile(), profile())),
    ];

const _justData = [DataState.full];

final auditedRoutes = <AuditedRoute>[
  AuditedRoute(
      '/login',
      const LoginScreen(),
      (prefs, db, s) => [
            sharedPreferencesProvider.overrideWithValue(prefs),
            authControllerProvider.overrideWith(_Unauthenticated.new),
          ],
      states: _justData),
  AuditedRoute(
      '/',
      const HomeScreen(),
      (prefs, db, s) => [
            ..._session(prefs, s),
            todayAttendanceProvider.overrideWith(
                (ref) => data(s, TodayAttendance(lastRecord: record('ENTRADA', 95)), const TodayAttendance())),
            attendanceControllerProvider.overrideWith(_IdleAttendance.new),
            unreadNoticesProvider.overrideWith((ref) => data(s, 128, 0)),
          ]),
  AuditedRoute(
      '/attendance',
      const AttendanceScreen(),
      (prefs, db, s) => [
            ..._session(prefs),
            attendanceControllerProvider.overrideWith(_IdleAttendance.new),
            gpsReadingProvider.overrideWith((ref) => Stream.value(s == DataState.error
                ? const GpsReading(enabled: false)
                : const GpsReading(enabled: true, accuracyM: 5))),
            enabledIntermediateEventTypesProvider.overrideWith((ref) => data(s, const [
                  AttendanceEventTypeSetting(eventType: 'INICIO_DESCANSO', enabled: true, label: 'Inicio de descanso'),
                  AttendanceEventTypeSetting(eventType: 'FIN_DESCANSO', enabled: true, label: 'Fin de descanso'),
                ], const <AttendanceEventTypeSetting>[])),
            todayAttendanceProvider.overrideWith(
                (ref) => data(s, TodayAttendance(lastRecord: record('ENTRADA', 95)), const TodayAttendance())),
            breakOptionsProvider.overrideWith((ref) => data(s, [
                  breakOption('d', 'Desayuno con compañeros de turno'),
                  breakOption('c', 'Comida'),
                  breakOption('p', 'Pausa activa'),
                ], const <BreakOption>[])),
          ]),
  AuditedRoute(
      '/attendance/history',
      const AttendanceHistoryScreen(),
      (prefs, db, s) => [
            ..._session(prefs),
            attendanceHistoryServiceProvider.overrideWithValue(_History(s)),
            appDatabaseProvider.overrideWithValue(db),
          ]),
  AuditedRoute(
      '/profile',
      const ProfileScreen(),
      (prefs, db, s) => [
            ..._session(prefs, s),
            myContractProvider.overrideWith((ref) => data<MyContract?>(
                s,
                const MyContract(
                    type: 'PROJECT',
                    startsOn: '2026-01-01',
                    endsOn: '2027-06-30',
                    projectCode: 'PRY-2026-ALMACEN-NORTE',
                    projectName: 'Implementación del almacén automatizado Norte'),
                null)),
          ]),
  AuditedRoute('/profile/change-password', const ChangePasswordScreen(), (prefs, db, s) => _session(prefs),
      states: _justData),
  AuditedRoute(
      '/vacations',
      const VacationsScreen(),
      (prefs, db, s) => [
            ..._session(prefs),
            vacationSummaryProvider.overrideWith((ref) => data(
                s,
                VacationSummary.fromJson(const {
                  'yearsOfService': 7,
                  'entitledDays': 20,
                  'takenDays': 12,
                  'pendingDays': 4,
                  'availableDays': 4,
                }),
                VacationSummary.fromJson(const {}))),
            myVacationsProvider.overrideWith((ref) => data(s, [
                  for (final st in ['PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'])
                    MyVacationRequest.fromJson(_vacationJson(st.length, st)),
                ], const <MyVacationRequest>[])),
          ]),
  AuditedRoute(
      '/permits',
      const PermitsScreen(),
      (prefs, db, s) => [
            ..._session(prefs),
            myPermitsProvider.overrideWith((ref) => data(s, [
                  for (final st in ['PENDING', 'APPROVED', 'REJECTED'])
                    MyPermit.fromJson(_permitJson(st.length % 7, st))
                ], const <MyPermit>[])),
          ]),
  AuditedRoute(
      '/sanctions',
      const SanctionsScreen(),
      (prefs, db, s) => [
            ..._session(prefs),
            mySanctionsProvider.overrideWith((ref) => data(s, [
                  for (var i = 0; i < 3; i++)
                    MySanction.fromJson({
                      'id': 's$i',
                      'type': i == 0 ? 'SUSPENSION' : 'WRITTEN_WARNING',
                      'status': 'ACTIVE',
                      'reason': 'Retardos reiterados sin justificación durante el periodo',
                      'description': longNote,
                      'incidentDate': '2026-11-2$i',
                      'issuedByName': longName,
                      'suspensionDays': 3,
                      'suspensionStart': '2026-12-01',
                      'suspensionEnd': '2026-12-03',
                    }),
                ], const <MySanction>[])),
          ]),
  AuditedRoute(
      '/notifications',
      const NotificationsScreen(),
      (prefs, db, s) => [
            ..._session(prefs),
            notificationRepositoryProvider.overrideWithValue(_Notices()),
            myNoticesProvider.overrideWith((ref) => data(s, [
                  for (var i = 0; i < 8; i++)
                    AppNotice(
                      type: 'PERMIT_DECIDED',
                      title: 'Tu permiso de entrada tarde fue aprobado por tu supervisor',
                      body: 'Tu permiso del 25/11/2026 fue aprobado. Nota: $longNote',
                      read: i > 2,
                      createdAt: DateTime(2026, 12, 15, 9, i),
                    ),
                ], const <AppNotice>[])),
          ]),
  AuditedRoute(
      '/admin/permits',
      const AdminPermitsScreen(),
      (prefs, db, s) => [
            ..._session(prefs),
            adminPermitRepositoryProvider.overrideWithValue(_AdminPermits(s)),
          ]),
  AuditedRoute(
      '/admin/vacations',
      const AdminVacationsScreen(),
      (prefs, db, s) => [
            ..._session(prefs),
            adminVacationRepositoryProvider.overrideWithValue(_AdminVacations(s)),
          ]),
];

/// Carga Inter (la fuente real de la app): con la fuente de prueba de Flutter, más ancha, los
/// textos parecerían recortarse donde en un equipo no se recortan.
Future<void> loadAppFonts() async {
  final loader = FontLoader('Inter Variable');
  for (final w in ['Regular', 'Medium', 'SemiBold', 'Bold']) {
    loader.addFont(File('assets/fonts/Inter-$w.ttf').readAsBytes().then((b) => ByteData.view(b.buffer)));
  }
  await loader.load();
}

/// Monta [route] y espera a que cargue. Devuelve la base para cerrarla.
Future<AppDatabase> pumpRoute(WidgetTester tester, AuditedRoute route,
    {Locale locale = const Locale('es'), ThemeData? theme, DataState state = DataState.full}) async {
  SharedPreferences.setMockInitialValues({});
  final prefs = await SharedPreferences.getInstance();
  final db = AppDatabase.forTesting(DatabaseConnection(NativeDatabase.memory()));
  await tester.pumpWidget(ProviderScope(
    overrides: route.overrides(prefs, db, state),
    child: MaterialApp(
      locale: locale,
      theme: theme ?? buildLightTheme(),
      supportedLocales: AppLocalizations.supportedLocales,
      localizationsDelegates: AppLocalizations.localizationsDelegates,
      home: route.screen,
    ),
  ));
  await settle(tester);
  return db;
}

/// pumpAndSettle con tope: hay pantallas con animaciones o relojes que nunca se asientan.
Future<void> settle(WidgetTester tester) async {
  for (var i = 0; i < 20; i++) {
    await tester.pump(const Duration(milliseconds: 100));
  }
}
