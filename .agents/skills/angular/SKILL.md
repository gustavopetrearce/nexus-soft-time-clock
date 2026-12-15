---
name: angular
description: Portal Angular 18.2, Material, Signals, RxJS, Transloco y PWA.
---

# angular

- Conserva standalone components, lazy loading y separación por features, servicios y modelos en web/src/app. Evita componentes monolíticos.
- Usa Signals para estado y RxJS para flujos asíncronos según convenciones existentes. Gestiona suscripciones y errores; evita llamadas duplicadas.
- Respeta contratos y permisos del backend. Los guards no sustituyen autorización del servidor. No inventes endpoints ni métricas.
- Mantén Angular Material, Transloco, STOMP/SockJS, Leaflet y PWA cuando corresponda; no agregues gestores de estado o librerías visuales sin necesidad.
- Desde web: `npm ci`, `npm run build`, `npm test -- --watch=false --browsers=ChromeHeadless`. Comunica fallos aunque CI los tolere.
- Pruebas: Transloco y los locales de Angular son globales entre specs y el orden es aleatorio. Usa `translocoTesting()`; si armas `TranslocoTestingModule` a mano, declara `availableLangs` (sin eso `es` se toma como scope y las claves salen `es.clave`). Si el componente formatea fechas, `beforeAll(() => registerLocaleData(localeEs))` en su spec.
- Fuentes: web/package.json, web/src/app/app.routes.ts y la guía UI/UX del repositorio.
