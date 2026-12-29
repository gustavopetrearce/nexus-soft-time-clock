import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// Lectura que tolera un valor ilegible: si Android no puede descifrarlo (BAD_DECRYPT, típico de un
/// respaldo restaurado en otro teléfono), lo borra y devuelve `null`, como si nunca se hubiera
/// guardado. Sin esto, el mismo valor dañado bloqueaba todos los registros de asistencia.
Future<String?> readOrDiscard(FlutterSecureStorage storage, String key) async {
  try {
    return await storage.read(key: key);
  } on PlatformException {
    // En iOS el Keychain falla de forma pasajera con el equipo bloqueado: ahí no se borra nada.
    if (defaultTargetPlatform != TargetPlatform.android) rethrow;
  }
  // El Keystore también puede fallar una vez al iniciar; un valor dañado falla siempre.
  try {
    return await storage.read(key: key);
  } on PlatformException {
    await storage.delete(key: key);
    return null;
  }
}
