import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:drift/drift.dart' show DatabaseConnection;
import 'package:drift/native.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nexus_time_clock/src/core/db/app_database.dart';
import 'package:nexus_time_clock/src/core/i18n/locale_controller.dart';
import 'package:nexus_time_clock/src/core/network/dio_provider.dart';
import 'package:nexus_time_clock/src/core/network/session_events.dart';
import 'package:nexus_time_clock/src/core/storage/device_identity_store.dart';
import 'package:nexus_time_clock/src/core/storage/secure_read.dart';
import 'package:nexus_time_clock/src/core/storage/secure_token_store.dart';
import 'package:nexus_time_clock/src/features/auth/application/auth_controller.dart';
import 'package:nexus_time_clock/src/features/auth/data/auth_repository.dart';
import 'package:nexus_time_clock/src/features/auth/domain/auth_models.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Todo responde 401, salvo la renovación, que responde lo que se indique (`null` = sin red).
class _Adapter implements HttpClientAdapter {
  _Adapter(this.refreshStatus);

  int? refreshStatus;
  var refreshCalls = 0;

  @override
  Future<ResponseBody> fetch(RequestOptions options, Stream<Uint8List>? body, Future<void>? cancel) async {
    final refresh = options.path.contains('/auth/refresh');
    if (refresh) {
      refreshCalls++;
      // Da tiempo a que los demás 401 lleguen con la renovación en curso.
      await Future<void>.delayed(const Duration(milliseconds: 20));
    }
    if (refresh && refreshStatus == null) {
      throw DioException.connectionError(requestOptions: options, reason: 'sin red');
    }
    return ResponseBody.fromString(
      '{}',
      refresh ? refreshStatus! : 401,
      headers: {
        Headers.contentTypeHeader: [Headers.jsonContentType],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('plugins.it_nomads.com/flutter_secure_storage');
  final messenger = TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  tearDown(() {
    messenger.setMockMethodCallHandler(channel, null);
    debugDefaultTargetPlatformOverride = null;
  });

  // Va primero: setMockInitialValues sustituye el canal del plugin por memoria.
  test('un valor que Android no puede descifrar se borra y se lee como ausente', () async {
    debugDefaultTargetPlatformOverride = TargetPlatform.android;
    final calls = <String>[];
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call.method);
      if (call.method == 'read') throw PlatformException(code: 'Exception encountered', message: 'BAD_DECRYPT');
      return null;
    });

    expect(await readOrDiscard(const FlutterSecureStorage(), 'k'), isNull);
    expect(calls, ['read', 'read', 'delete']);
  });

  Future<(DioException, int)> request(int? refreshStatus) async {
    FlutterSecureStorage.setMockInitialValues({'nexus.accessToken': 'a', 'nexus.refreshToken': 'r'});
    final container = ProviderContainer();
    addTearDown(container.dispose);
    final dio = container.read(dioProvider)..httpClientAdapter = _Adapter(refreshStatus);
    try {
      await dio.get<dynamic>('/users/me');
    } on DioException catch (e) {
      return (e, container.read(sessionExpiredSignalProvider));
    }
    fail('debía fallar');
  }

  test('sin red al renovar, la sesión sigue y el fallo no es un 401', () async {
    final (error, expired) = await request(null);
    expect(expired, 0);
    expect(error.response, isNull);
  });

  test('si el servidor rechaza la renovación, la sesión termina', () async {
    final (_, expired) = await request(401);
    expect(expired, 1);
  });

  test('un 403 o 404 al renovar (un proxy, no el servidor) no termina la sesión', () async {
    for (final status in [403, 404]) {
      final (error, expired) = await request(status);
      expect(expired, 0);
      expect(error.response, isNull, reason: 'la cola lo trata como falta de red, no como rechazo');
    }
  });

  test('una renovación ilegible termina la petición en vez de dejarla colgada', () async {
    final (error, expired) = await request(200); // cuerpo `{}`: sin tokens
    expect(expired, 0);
    expect(error.response, isNull);
  });

  test('varios 401 a la vez sin red al renovar: una sola renovación y la siguiente vuelve a intentar', () async {
    FlutterSecureStorage.setMockInitialValues({'nexus.accessToken': 'a', 'nexus.refreshToken': 'r'});
    final container = ProviderContainer();
    addTearDown(container.dispose);
    final adapter = _Adapter(null);
    final dio = container.read(dioProvider)..httpClientAdapter = adapter;
    Future<Object> failure() => dio.get<dynamic>('/users/me').then<Object>((r) => r, onError: (Object e) => e);

    final errors = await Future.wait([for (var i = 0; i < 4; i++) failure()]);
    expect(adapter.refreshCalls, 1);
    expect(errors, everyElement(isA<DioException>().having((e) => e.response, 'response', isNull)));
    expect(container.read(sessionExpiredSignalProvider), 0);

    adapter.refreshStatus = 401;
    await failure();
    expect(adapter.refreshCalls, 2);
    expect(container.read(sessionExpiredSignalProvider), 1);
  });

  test('las lecturas simultáneas de la identidad comparten el mismo identificador', () async {
    FlutterSecureStorage.setMockInitialValues({});
    final container = ProviderContainer();
    addTearDown(container.dispose);
    final store = container.read(deviceIdentityStoreProvider);
    final ids = await Future.wait([store.current(), store.current()]);
    expect(ids.first.deviceId, ids.last.deviceId);
  });

  group('la cola al terminar la sesión', () {
    String jwt(String sub) => 'h.${base64Url.encode(utf8.encode('{"sub":"$sub"}'))}.s';

    Future<(ProviderContainer, AppDatabase)> signedIn() async {
      FlutterSecureStorage.setMockInitialValues({'nexus.accessToken': jwt('ana'), 'nexus.refreshToken': 'r'});
      SharedPreferences.setMockInitialValues({});
      final prefs = await SharedPreferences.getInstance();
      final db = AppDatabase.forTesting(DatabaseConnection(NativeDatabase.memory()));
      final container = ProviderContainer(overrides: [
        sharedPreferencesProvider.overrideWithValue(prefs),
        appDatabaseProvider.overrideWithValue(db),
        authRepositoryProvider.overrideWith((ref) => _Login(ref.read(secureTokenStoreProvider), jwt)),
      ],);
      addTearDown(db.close);
      addTearDown(container.dispose);
      container.read(authControllerProvider);
      await pumpEventQueue();
      expect(container.read(authControllerProvider).isAuthenticated, isTrue);
      await db.enqueue('op-1', '{}');
      await container.read(authControllerProvider.notifier).sessionExpired();
      expect(container.read(authControllerProvider).isAuthenticated, isFalse);
      return (container, db);
    }

    test('se conserva si vuelve a entrar la misma persona', () async {
      final (container, db) = await signedIn();
      await container.read(authControllerProvider.notifier).login(const Credentials(email: 'ana', password: 'x'));
      expect(await db.pendingCount(), 1);
    });

    test('se vacía si entra otra persona', () async {
      final (container, db) = await signedIn();
      await container.read(authControllerProvider.notifier).login(const Credentials(email: 'beto', password: 'x'));
      expect(container.read(authControllerProvider).isAuthenticated, isTrue);
      expect(await db.pendingCount(), 0);
    });
  });
}

/// Acceso que siempre funciona: el correo es el id del usuario.
class _Login extends AuthRepository {
  _Login(this._tokens, this._jwt) : super(Dio(), _tokens);

  final SecureTokenStore _tokens;
  final String Function(String) _jwt;

  @override
  Future<TokenResponse> login(Credentials credentials) async {
    final tokens = TokenResponse(
      accessToken: _jwt(credentials.email),
      refreshToken: 'r2',
      tokenType: 'Bearer',
      expiresIn: 900,
    );
    await _tokens.save(tokens);
    return tokens;
  }
}
