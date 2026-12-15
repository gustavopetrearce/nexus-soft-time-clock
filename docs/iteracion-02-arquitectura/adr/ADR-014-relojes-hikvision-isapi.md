# ADR-014 — Relojes Hikvision por ISAPI (HTTP Listening)

**Estado:** Aceptado · **Fecha:** 2026-12-15 · Complementa [ADR-013](ADR-013-credenciales-de-sistema.md)

## Contexto

El cliente usa terminales de reconocimiento facial Hikvision (DS-K1T342MFWX-E1, familia MinMoe). Según su ficha soportan **ISAPI** e **ISUP 5.0**, no el JSON de ADR-013 con cabecera fija. Hay tres formas de leerlos:

- **Consultar el reloj** (`/ISAPI/AccessControl/AcsEvent`) desde el servidor: no sirve, porque el reloj está en la red del cliente, detrás de NAT.
- **ISUP 5.0**: es un protocolo propietario que necesita el SDK de Hikvision.
- **"HTTP Listening"**: el reloj envía cada evento por HTTP(S) a una URL configurada. Es la que se usa.

El evento es `AccessControllerEvent` en JSON. Si el reloj adjunta la foto, llega como multipart, con el JSON en la parte `event_log`.

## Decisión

1. **Una URL con clave secreta por reloj**, `/api/v1/clock-events/{clave}`, como la pantalla del QR rotativo (V41).
   - La clave es de 32 bytes aleatorios.
   - Se guarda solo su SHA-256 (V49, `time_clocks.token_hash`).
   - Se muestra una sola vez y se puede renovar.
   - El reloj no inicia sesión. La empresa y el centro salen del registro del reloj, nunca del evento.
2. **IPs permitidas por reloj**, opcionales. NGINX sobrescribe `X-Forwarded-For` en `/api/v1/clock-events/` para que el backend no crea una cabecera del cliente.
3. **Solo eventos con persona identificada** se registran: `majorEventType = 5` y `employeeNoString`, que es el código de empleado en Nexus. Los latidos, las alarmas y los intentos fallidos sin persona se acusan y se ignoran. La foto no se guarda.
4. **Mismas reglas que una marca externa** (ADR-013): idempotencia, tipo de evento, horario, secuencia, contrato y retardo con aprobación (V47).
   - Banderas `EXTERNAL_SOURCE` y `TIME_CLOCK`, y `timeClockId` en `validations_json`.
   - El `operationUuid` se deriva del reloj, del `serialNo` del evento y de la hora, así que los reintentos no duplican.
5. **Tipo deducido de la jornada** (`EventTypeInference`): sin jornada abierta es ENTRADA; en descanso, FIN_DESCANSO; con jornada abierta, SALIDA. Los estados `breakOut` y `breakIn` del reloj fijan el descanso. La API JSON también acepta `eventType` vacío.
6. **Siempre 200 a un reloj válido**, aunque la marca se rechace, para que no reintente sin fin. Los rechazos quedan registrados con su incidencia.
7. **Solo HTTPS**: la clave viaja en la URL.

## Consecuencias

- ➕ No hace falta servidor intermedio ni SDK. Se configura la URL en el reloj.
- ➕ A diferencia de ADMS de ZKTeco, que se evaluó y descartó, la URL lleva un secreto. Si se filtra, se renueva.
- ➖ **La clave queda en la configuración del reloj y en los logs de cualquier proxy** que registre URLs. NGINX del stack no registra cuerpos, pero sí la ruta: hay que rotar los logs y renovar la clave si se compromete.
- ➖ Detrás de otro proxy o balanceador, la IP que ve NGINX es la de ese equipo: ahí la lista de IPs permitidas no sirve hasta configurar `real_ip`.
- ➖ La inferencia no distingue un descanso de una salida si el reloj no manda `breakOut` o `breakIn`.
- ➖ **No se probó contra un equipo físico.** Se implementó con el formato publicado de ISAPI. El primer reloj real debe revisarse antes de producción: que el firmware tenga HTTP Listening con HTTPS, y el formato de `dateTime` y `employeeNoString`.
