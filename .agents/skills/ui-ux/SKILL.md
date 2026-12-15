---
name: ui-ux
description: Diseño web y móvil consistente con identidad corporativa índigo y design tokens.
---

# ui-ux

- Sigue Guia_UI_UX_Universal_Nexus_Soft_Time_Clock.md y design-tokens/. Conserva Inter, colores semánticos, jerarquía y componentes existentes.
- Prioriza tarea principal, accesibilidad, estados de carga/error/vacío y responsive. Evita gradientes genéricos, glassmorphism, KPIs y decoración sin utilidad.
- Mantén claro/oscuro, contraste, foco, navegación de teclado y tamaños táctiles. Usa localización existente.
- Cambia tokens en design-tokens/tokens.json y regenera con `npm ci` y `npm run build` desde design-tokens. No edites manualmente tokens.css, _tokens.scss ni tokens.g.dart.
- No inventes estados, permisos o acciones para completar pantallas; el backend es autoritativo.
