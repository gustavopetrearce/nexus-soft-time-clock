# ADR-014 — Relojes ZKTeco por ADMS

**Estado:** Aceptado · **Fecha:** 2026-12-15 · Complementa [ADR-013](ADR-013-credenciales-de-sistema.md)

## Contexto

ADR-013 admite relojes que mandan JSON con una cabecera fija. La mayoría de los relojes biométricos que se instalan en México son ZKTeco o equipos que usan su firmware, y no pueden mandar ese JSON. Lo que sí traen es **ADMS** ("servidor en la nube"): el reloj llama a `/iclock/cdata` y `/iclock/getrequest` del servidor configurado, en texto plano, y sube sus marcas (tabla `ATTLOG`). El protocolo **no lleva contraseña**: el reloj solo envía su número de serie (`SN`).

## Decisión

1. **Registro previo por número de serie** (V49, `time_clocks`). Solo se aceptan relojes dados de alta y activos. El número es único entre **todas** las empresas, porque la petición no dice de qué empresa viene: la empresa y el centro salen del registro.
2. **IPs permitidas por reloj** (opcional, recomendado). NGINX sobrescribe `X-Forwarded-For` con la IP real en `/iclock/`, para que el backend no confíe en una cabecera del cliente.
3. **Mismas reglas que una marca externa** (ADR-013): idempotencia, tipo de evento, horario, secuencia, contrato y retardo con aprobación (V47). Se registran con las banderas `EXTERNAL_SOURCE` y `TIME_CLOCK`, y con `timeClockId` en `validations_json`.
4. **Tipo deducido de la jornada** (`EventTypeInference`): sin jornada abierta es ENTRADA; en descanso, FIN_DESCANSO; con jornada abierta, SALIDA. Las teclas de descanso del reloj (estado 2 y 3) fijan INICIO o FIN de descanso. La API JSON acepta también `eventType` vacío.
5. **Hora local del reloj** interpretada en la zona del centro o, si no tiene, en la de la empresa. El `operationUuid` se deriva de la serie, el PIN y la hora: los reenvíos no duplican.
6. **Todo se acusa como recibido** (`OK: n`), aunque se rechace, para que el reloj no reenvíe sin fin. Los rechazos quedan registrados y abren su incidencia como cualquier marca. Las líneas que no se pueden registrar, como un PIN inexistente, una hora de hace más de 72 h o una línea ilegible, se descartan con un aviso en el log.
7. **HTTP permitido solo en `/iclock/`**, también con TLS activo, porque muchos modelos no hablan HTTPS.

## Consecuencias

- ➕ Funciona con relojes ZKTeco sin intermediarios: se configura la dirección del servidor en el reloj y se da de alta su número de serie.
- ➖ **Quien conozca un número de serie registrado puede enviar marcas** en nombre de esa empresa. Mitigación: fijar las IPs permitidas, desactivar el reloj al retirarlo y revisar las marcas con `TIME_CLOCK`. Sin IP fija, el número de serie actúa como contraseña.
- ➖ **Sin HTTPS, las marcas y PIN viajan sin cifrar.** Usa HTTPS si el modelo lo soporta.
- ➖ Detrás de otro proxy o balanceador, la IP que ve NGINX es la de ese equipo: ahí la lista de IPs permitidas no sirve hasta configurar `real_ip`.
- ➖ La inferencia no distingue un descanso de una salida si el reloj no manda la tecla de descanso.
- ➖ No se probó contra un equipo físico: se implementó con el formato publicado de ADMS. El primer reloj real debe probarse antes de ponerlo en producción.
