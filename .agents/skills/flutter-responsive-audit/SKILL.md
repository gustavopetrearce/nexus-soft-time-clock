---
name: flutter-responsive-audit
description: Audita y corrige responsividad, accesibilidad y recortes de toda la aplicación Flutter de Nexus Time Clock, en Android e iOS, teléfonos y tablets, todas las rutas, áreas seguras, acciones, teclado, menús, orientación y accesibilidad. Usar ante overflow, controles ocultos o cambios de layout.
---

# Auditoría responsive móvil — Nexus Time Clock

## Alcance y reglas

- Revisar todas las rutas alcanzables desde GoRouter, incluyendo rutas por rol, estados autenticados y no autenticados, diálogos, bottom sheets y flujos de asistencia. Inventariar rutas y widgets reales en `mobile/lib/src`; no inventar pantallas.
- Conservar Flutter, Riverpod, GoRouter, Material, localización y design tokens existentes. Consultar las skills `flutter` y `ui-ux` si existen. No cambiar contratos, permisos, validaciones de asistencia, persistencia ni navegación funcional para arreglar layout.
- Consultar `mobile/pubspec.yaml`, configuración Android/iOS y `.github/workflows/ci.yml` para usar el SDK y flavors reales. No actualizar dependencias ni desactivar navegación del sistema para ocultar fallos.

## Áreas seguras multiplataforma: Android e iOS

- Verificar navegación Android de tres botones y gestos, barra de estado, recortes de cámara, esquinas y cambios de orientación. En iOS verificar home indicator, notch, Dynamic Island, barra de estado y recortes laterales en horizontal.
- Usar `SafeArea` en el contenido o contenedor inferior que realmente posee la responsabilidad del inset; evitar duplicarlo en Scaffold, barra inferior y widgets hijos. Permitir que el fondo llegue al borde, no los controles interactivos.
- Distinguir `MediaQuery.padding`, `viewPadding` y `viewInsets` (teclado). No sumar los tres indiscriminadamente. Verificar insets reales de cada contexto y el comportamiento del Scaffold (`resizeToAvoidBottomInset`, `extendBody`, `bottomNavigationBar`).
- No sustituir insets por márgenes fijos ni recurrir a modo inmersivo. Comprobar que el último botón, texto y destino de navegación quedan visibles y pulsables con ambos modos Android.
- En `showModalBottomSheet`, considerar `isScrollControlled`, `useSafeArea` (no protege el borde inferior por sí solo), scroll e inset inferior/teclado según el contexto. Verificar el último elemento y las acciones al abrir el teclado.

## Comportamiento específico de iOS y iPadOS

- Auditar iPhone con y sin botón Home, notch y Dynamic Island, y iPad con ventanas de diferentes tamaños, incluyendo multitarea cuando esté soportada. No asumir que todos tienen el mismo inset ni orientación.
- Revisar navegación GoRouter, barras superiores e inferiores, gesto de regreso desde el borde, modales Material/Cupertino, selectores y hojas nativas. No interceptar gestos del sistema innecesariamente. Garantizar que las acciones inferiores quedan encima del indicador Home y que las superiores no invaden la barra de estado.
- Probar teclado iOS normal, numérico y con accesorios o sugerencias, foco, cierre y desplazamiento hasta el último campo. En iPad probar teclado flotante o físico cuando esté disponible. No asumir que todo teclado ocupa la parte inferior completa.
- Respetar Dynamic Type, VoiceOver, Bold Text y Reduce Motion cuando afecten la interfaz; mantener objetivos táctiles de al menos 44 puntos en controles Cupertino y 48 dp en Material. No imponer un límite global al escalado de texto.
- Verificar cámara/QR, permisos, selector de imágenes y retorno desde pantallas nativas o segundo plano sin perder el estado ni bloquear acciones. Probar cambios de tamaño y orientación sin reiniciar formularios o perder checadas pendientes.
- En iPad, restringir ancho de lectura de formularios, adaptar columnas y navegación al espacio real; evitar estirar botones y tarjetas a toda la pantalla por defecto. No exigir orientación o multitarea que la configuración actual no soporte.

## Layout y accesibilidad

- Usar `LayoutBuilder` y restricciones locales; `Flexible`, `Expanded`, `Wrap`, scroll y límites de ancho donde correspondan. Evitar anchos/altos rígidos, `Row` con texto sin restricciones, `Expanded` en eje sin límite y scroll anidado innecesario.
- Revisar formularios largos, acciones fijas, menús, barras inferiores, cards, listas, historial, cámara/QR, GPS, permisos, evidencia, errores, carga y estados offline si existen. No tapar contenido con FAB, overlays, snackbars ni acciones fijas.
- Formularios: enfocar primer/último campo, abrir/cerrar teclado, asegurar scroll al foco y acceso al submit. Conservar datos y estado Riverpod durante redimensionamiento.
- Texto: respetar `TextScaler`, traducciones reales y etiquetas largas. Permitir wrap o layout alternativo; no reducir arbitrariamente tipografía, bloquear escalado ni usar ellipsis para información crítica.
- Controles táctiles preferentemente >=48 dp en Material; no sacrificar contraste, semántica, foco o acceso al botón para hacerlos caber.
- En pantallas amplias mantener ancho legible y diseño coherente; adaptar columnas/menús solo cuando sea necesario. Mantener tema claro/oscuro y tokens; no editar archivos generados manualmente.

## Matriz mínima de pruebas (dp lógicos)

| Escenario | Tamaño de referencia |
|---|---|
| Android compacto | 320x568, 360x640 |
| Android común | 360x800, 393x873 |
| Android grande | 412x915 |
| iPhone con botón Home / compacto | 320x568, 375x667 |
| iPhone con notch / Dynamic Island | 375x812, 390x844, 393x852, 430x932 |
| iPad / ventanas redimensionadas | 768x1024, 820x1180, 1024x1366; ventana estrecha 400x900 |
| Tablet / ventana amplia | 600x960, 800x1280 |
| Horizontal / ventana baja | 640x360, 800x360 |

Tamaños sintéticos, no afirmaciones sobre modelos físicos. Combinar casos representativos con escala de texto 1.0, 1.3, 1.5 y 2.0; tema claro/oscuro; idiomas existentes; teclado visible/oculto; insets inferiores cero y no cero, recortes superiores/laterales; estados de carga, error, contenido largo y offline. Priorizar rutas críticas y combinaciones que reproduzcan fallos; no exigir producto cartesiano completo. Probar orientación horizontal cuando esté soportada por la aplicación.

## Ejecución

1. Inventariar rutas, shells, Scaffold, SafeArea, barras inferiores, overlays, formularios y componentes compartidos; identificar propietarios de insets. Registrar hallazgos por ruta, dispositivo/viewport, estado y pasos reproducibles.
2. Reproducir antes de modificar cuando sea posible. Priorizar P0 (acción esencial inaccesible), P1 (recorte/overflow que impide uso), P2 (defecto visual sin bloqueo).
3. Corregir causa raíz en el componente compartido apropiado, sin aplicar padding global a ciegas. Validar consumidores y rutas afectadas; evitar refactor general sin necesidad.
4. Crear widget tests de regresión con tamaño lógico, DPR controlado, MediaQuery/insets y TextScaler; restaurar configuración de tester.view y overrides al terminar. Usar ProviderScope con overrides y datos sintéticos. Verificar ausencia de excepciones/RenderFlex overflow y visibilidad real, hit testing y tap de acciones; comprobar scroll hasta último elemento y foco con teclado. `findsOneWidget` solo no demuestra visibilidad.
5. Ejecutar desde `mobile/`: `flutter analyze`, `flutter test` y pruebas focalizadas. Generar l10n/Drift solo si corresponde. No ocultar errores ni actualizar snapshots sin explicar cambios.
6. En emulador/dispositivo Android, comprobar navegación de tres botones y gestos, edge-to-edge, IME y rotación soportada. En simulador o dispositivo iOS verificar modelos con y sin indicador Home, notch/Dynamic Island, teclado, hojas modales, escalado de texto y orientación soportada. Probar iPad si el proyecto lo soporta. Usar simulador con Xcode y `flutter devices` / `flutter test integration_test -d <device-id>` si existen pruebas adecuadas. Registrar versión de SO, dispositivo y resultados; verificar VoiceOver y TalkBack manualmente cuando sea posible. Los widget tests sintéticos no sustituyen integración real con barras del SO. Si no hay macOS/Xcode, marcar iOS como pendiente de validación nativa, no como aprobado. No declarar pruebas físicas ejecutadas si no se dispone de entorno.

## Lecciones de este repositorio

- Arnés existente: `mobile/test/support/responsive_harness.dart` (12 viewports con insets reales de Android 3 botones/gestos, iPhone con Home/notch, iPad, tablet y horizontal; `textScales` 1.0–2.0; `auditedRoutes` con overrides y estados `DataState.full/empty/error/loading`). Regresión en `mobile/test/responsive_regression_test.dart`. Al agregar una ruta, sumarla a `auditedRoutes` con sus estados; no crear otro arnés.
- Cargar la fuente real (`setUpAll(loadAppFonts)`, Inter desde `assets/fonts/`): la fuente de prueba de Flutter es más ancha y exagera recortes.
- Detectar recortes con `RenderParagraph.didExceedMaxLines` sobre `tester.allRenderObjects`, no a ojo. Excepciones aceptadas y documentadas en la prueba: título del AppBar, selector de fecha de Material y vistas previas de notas libres en listas (texto completo en su hoja).
- Límites de los componentes compartidos: `NxListaFila` da al trailing ≤ 40 % del ancho; `NxHoja` limita el encabezado al 30 % del alto con scroll propio; `NxChip`, `NxBoton`, `NxIndicador` y `NxCampoFecha` se parten en líneas y nunca usan ellipsis; los nombres de personas en bandejas de aprobación no se recortan.
- Teclado: simular con `tester.view.viewInsets` y `padding.bottom = 0`; en horizontal usar ~55 % del alto. Probar cada formulario recién abierto y tras enviarlo vacío (errores de validación).
- Alcance real de una acción: `ensureVisible` + esperar el scroll + `find...hitTestable()`. Con varios `Scrollable` en pantalla, pasar `scrollable:` explícito a `scrollUntilVisible`.
- Campos `NxCampoFecha` obligatorios muestran «Etiqueta *» y se abren tocando la caja (ícono), no la etiqueta. El selector de fecha de Material muestra «ACEPTAR» en mayúsculas.
- Los permisos de los usuarios simulados deben coincidir con los getters de `Me` (`permit:request`, `permit:manage`, `vacation:approve`); si no, se ocultan botones y la auditoría da falsos verdes.
- Escáner QR: se monta en widget test (la cámara no inicia); el marco se dimensiona por alto disponible para que en horizontal no tape la instrucción ni la barra.
- Validar también guías de Flutter (`androidTapTargetGuideline`, `iOSTapTargetGuideline`, `labeledTapTargetGuideline`, `textContrastGuideline`) en claro y oscuro.
- No correr `dart format` sobre carpetas completas: reformatea código ajeno y ensucia el diff.

## Criterios de salida

- Cobertura de todas las rutas y componentes compartidos mediante inventario y evidencia; registrar explícitamente cualquier exclusión o limitación.
- Sin recortes, desbordamientos ni acciones inaccesibles en escenarios probados; barra inferior y menús completos por encima del área reservada al sistema.
- Último elemento de cada lista/hoja y submit alcanzables; teclado no bloquea acciones; textos críticos legibles con escalado.
- Regresión automatizada de cada defecto corregido cuando sea viable; sin cambios funcionales ajenos al alcance.
- Resumen breve: rutas cubiertas, fallos corregidos, pruebas/comandos y resultado real, dispositivos o escenarios no verificados. No declarar cobertura total sin inventario y evidencia. No crear revisores, orquestadores ni flujos de certificación adicionales.
