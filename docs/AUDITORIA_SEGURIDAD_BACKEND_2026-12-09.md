# Auditoría de seguridad del backend — 2026-12-09

## Alcance revisado
Autenticación y sesiones; recuperación/verificación; Google Sign-In; roles y permisos de círculos; invitaciones; acceso a ubicaciones; SOS y confirmaciones; sincronización offline; tickets y conexiones WebSocket; rate limiting; despliegue de una instancia.

## Correcciones incluidas en esta ronda
- Los administradores no pueden expulsar a otros administradores; esa acción queda reservada al propietario. Ningún rol puede expulsar al propietario.
- Creación de círculos, tickets WebSocket, vinculación Google, logout, cambio de contraseña y eliminación de cuenta usan el limitador por IP existente.
- SOS tiene un límite independiente de cinco eventos por minuto y cuenta, compartido entre el endpoint directo y la sincronización offline. No limita las operaciones GPS normales.
- La expulsión, salida, eliminación de cuenta y eliminación de círculo se serializan con los bloqueos usados por la validación/registro de WebSockets, reduciendo carreras que podrían dejar sockets activos tras revocar acceso.
- Se conservan los controles existentes: invitaciones de un solo uso con hash, tickets WebSocket de un solo uso y 60 segundos, sesiones duraderas y revocables, consentimiento de ubicación por círculo, aislamiento de consultas por membresía, validación de SOS y aislamiento de datos por usuario.

## Pruebas añadidas
- Jerarquía owner/admin.
- Límites de creación de círculos y SOS.
- Límite compartido entre SOS directo y offline.
- Límite de cambio de contraseña tras intentos fallidos.
- Bloqueos activos durante expulsión/salida/eliminación de cuenta.
- CI backend SQLite y PostgreSQL pendiente de completar sobre el commit final de esta auditoría.

## Riesgos residuales / no certificados
1. **Una sola instancia:** el rate limiter y LiveHub son estado en memoria. Docker fija un worker y Compose impide escalar el servicio. No desplegar varias réplicas hasta introducir rate limiting y pub/sub compartidos.
2. **IP detrás de proxy:** Uvicorn tiene habilitado `--proxy-headers`, pero la lista de proxies confiables debe configurarse con las IP reales de la infraestructura. No usar confianza global para `X-Forwarded-For`. La infraestructura final todavía no está desplegada.
3. **Correo y FCM reales:** SMTP está deliberadamente sin configurar; FCM real requiere staging. CI no certifica entregabilidad externa.
4. **Pruebas de concurrencia:** las pruebas unitarias verifican el bloqueo de revocación; la carrera real de sockets y varias instancias requiere una prueba de integración concurrente en PostgreSQL y luego staging.
5. **Seguridad móvil:** esta auditoría cubre el backend; no sustituye la revisión Android de almacenamiento, permisos, backup, transporte y UX de privacidad ni pruebas físicas.

## Decisión
Auditoría de código backend: correcciones de esta ronda implementadas. **No declarar certificada ni lista para producción** hasta que CI del HEAD final apruebe y se validen los riesgos residuales de infraestructura, proveedores y concurrencia en staging.
