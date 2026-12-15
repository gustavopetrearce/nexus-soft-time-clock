---
name: devops
description: Docker, NGINX, Redis, MinIO, observabilidad y CI/CD.
---

# devops

- Inspecciona infra/docker-compose.yml, infra/portainer-stack.yml si existe y workflows CI/deploy. Distingue dev y producción. Respeta imágenes fijadas, perfiles, healthchecks y volúmenes.
- Mantén Java 21, Node 22 y Flutter fijado en CI. No actualices dependencias ni imágenes fuera de alcance; no ocultes errores de pruebas.
- Desarrollo local: `docker compose -f infra/docker-compose.yml config` y `up -d --build` cuando proceda. No uses down -v ni borres volúmenes sin autorización.
- Mantén TLS, rutas API/WebSocket, Redis, MinIO y métricas compatibles. No expongas servicios internos ni secretos.
- Comunica builds y pruebas realmente ejecutados. No despliegues automáticamente por editar documentación ni agregues flujos de aprobación o certificación.
- `infra/nginx/iclock.conf` se incluye en los dos servidores y también en el puerto 80 con TLS, porque los relojes sin HTTPS lo necesitan. Al tocar NGINX valida ambos modos con `nginx -t` en un contenedor `nginx:alpine` (hosts `backend`, `web`, `minio` con `--add-host`; certificado autofirmado para TLS).
- Fuentes: infra/, .github/workflows/ y docs/iteracion-13-produccion/.
