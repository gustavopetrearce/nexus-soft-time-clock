import 'package:dio/dio.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/src/app/app_resume.dart';
import 'package:nexus_time_clock/src/features/attendance/application/attendance_controller.dart';
import 'package:nexus_time_clock/src/features/attendance/application/today_attendance.dart';
import 'package:nexus_time_clock/src/features/auth/application/auth_controller.dart';
import 'package:nexus_time_clock/src/features/auth/data/auth_repository.dart';
import 'package:nexus_time_clock/src/features/auth/domain/auth_models.dart';

class _Auth extends AuthController {
  _Auth(this.initial);

  final AuthState initial;

  @override
  AuthState build() => initial;

  void set(AuthState next) => state = next;
}

class _Attendance extends AttendanceController {
  var syncs = 0;

  @override
  AttendanceUiState build() => const AttendanceUiState();

  @override
  Future<void> autoSync() async => syncs++;
}

class _Repo implements AuthRepository {
  bool online = true;

  @override
  Future<Me> me() async {
    if (!online) throw DioException(requestOptions: RequestOptions(path: '/auth/me'));
    return const Me(userId: 'u1', tenantId: 't1', platformAdmin: false, roles: [], permissions: []);
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => super.noSuchMethod(invocation);
}

const _in = AuthState(status: AuthStatus.authenticated);
const _out = AuthState(status: AuthStatus.unauthenticated);

void main() {
  late _Auth auth;
  late _Attendance attendance;
  late _Repo repo;
  late int todayLoads;

  Future<void> pump(WidgetTester tester, AuthState initial) async {
    auth = _Auth(initial);
    attendance = _Attendance();
    repo = _Repo();
    todayLoads = 0;
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          authControllerProvider.overrideWith(() => auth),
          attendanceControllerProvider.overrideWith(() => attendance),
          authRepositoryProvider.overrideWithValue(repo),
          todayAttendanceProvider.overrideWith((ref) async {
            todayLoads++;
            return const TodayAttendance();
          }),
        ],
        child: AppResume(
          child: Consumer(
            builder: (context, ref, _) {
              ref.watch(todayAttendanceProvider);
              return const SizedBox();
            },
          ),
        ),
      ),
    );
    await tester.pump();
  }

  /// Los estados por los que pasa la app en Android y iOS al ir al segundo plano y volver.
  void background(WidgetTester tester) {
    for (final s in [AppLifecycleState.inactive, AppLifecycleState.hidden, AppLifecycleState.paused]) {
      tester.binding.handleAppLifecycleStateChanged(s);
    }
  }

  Future<void> resume(WidgetTester tester) async {
    for (final s in [AppLifecycleState.hidden, AppLifecycleState.inactive, AppLifecycleState.resumed]) {
      tester.binding.handleAppLifecycleStateChanged(s);
    }
    await tester.pump();
    await tester.pump();
  }

  testWidgets('envía al abrir con sesión guardada y al iniciar sesión', (tester) async {
    await pump(tester, _in);
    expect(attendance.syncs, 1);

    await tester.pumpWidget(const SizedBox());
    await pump(tester, _out);
    expect(attendance.syncs, 0);
    auth.set(_in);
    await tester.pump();
    expect(attendance.syncs, 1);
  });

  testWidgets('envía cada minuto a la vista, no en segundo plano, y al volver', (tester) async {
    await pump(tester, _in);
    await tester.pump(AppResume.syncEvery);
    expect(attendance.syncs, 2);

    background(tester);
    await tester.pump(AppResume.syncEvery * 3);
    expect(attendance.syncs, 2);

    await resume(tester);
    expect(attendance.syncs, 3);
    expect(todayLoads, 2);
    await tester.pump(AppResume.syncEvery);
    expect(attendance.syncs, 4);
  });

  testWidgets('un diálogo del sistema (huella, permisos) no cuenta como volver', (tester) async {
    await pump(tester, _in);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pump();
    expect(attendance.syncs, 1);
    expect(todayLoads, 1);
  });

  testWidgets('al volver sin red no se recarga lo que ya se ve', (tester) async {
    await pump(tester, _in);
    repo.online = false;
    background(tester);
    await resume(tester);
    expect(attendance.syncs, 2);
    expect(todayLoads, 1);
  });

  testWidgets('sin sesión, o mientras se cierra, no envía nada', (tester) async {
    for (final state in [_out, const AuthState(status: AuthStatus.authenticated, loading: true)]) {
      await pump(tester, state);
      await tester.pump(AppResume.syncEvery);
      background(tester);
      await resume(tester);
      expect(attendance.syncs, 0);
      expect(todayLoads, 1);
      await tester.pumpWidget(const SizedBox());
    }
  });
}
