## Unreleased — incorporación de Caddy como proxy inverso (2026-12-09)

- Elegido Caddy como proxy inverso para el primer despliegue de Life Track.
- Docker Compose incorpora Caddy con HTTPS automático, reverse proxy compatible con WebSocket y puertos públicos 80/443 (TCP) y 443/UDP.
- El backend deja de publicar el puerto 8000 al host; PostgreSQL permanece sin puertos publicados.
- Separadas las redes Docker: Caddy/API en la red de entrada y API/PostgreSQL en la red de datos. Caddy no tiene acceso directo a PostgreSQL.
- Asignada IP estática a Caddy en la red privada y limitada la confianza de Uvicorn a esa IP para las cabeceras reenviadas.
- Añadidos Caddyfile, variables de entorno de ejemplo y guía de despliegue, incluyendo DNS, CGNAT, router, solapamiento de subredes y preservación de volúmenes TLS.
- Corregido el comentario de retención: la política del backend es fija a 90 días; no se debe configurar 0 para desactivarla.
- El dominio de ejemplo es un placeholder. No se ha desplegado ni probado acceso público, certificados reales, WebSocket externo ni red doméstica. Se requiere configurar dominio/DNS y verificar la conectividad antes de iniciar Caddy.

## Unreleased — CI #666 aprobado y endurecimiento de proxy/rate limiter (2026-12-09)

- CI #666 (run `48357867491`) terminó SUCCESS, 4/4 jobs, sobre HEAD `421794c4cb88d11640e8a0cb1133919ec6e9970f`.
- Aprobadas las suites backend y PostgreSQL/Alembic, guard de configuración Release y validaciones Android (unit tests, Room, Lint, APK Debug, APK instrumentado y smoke test en emulador).
- El rate limiter limita su cardinalidad a 10.000 claves y falla de forma cerrada cuando no puede admitir claves nuevas; se documenta el posible impacto temporal en disponibilidad.
- La lista `TRUSTED_PROXY_IPS` se valida como IP/CIDR explícitas y rechaza comodines/listas inválidas. La topología del proxy real aún no estaba elegida al ejecutar CI #666.
- La CI automatizada no sustituye pruebas manuales Android 10/14/16 ni pruebas físicas de GPS/batería.

## Unreleased — límites de espera WebSocket y auditoría de seguridad (2026-12-09)

- Los envíos `send_json()` y cierres `close()` de sockets ahora tienen límites de espera de 10 segundos para impedir que un peer bloqueado retenga indefinidamente una operación.
- Los sockets sanos conservan su bloqueo de envío mientras siguen registrados; las entradas de locks se limpian al retirar conexiones.
- Añadidas pruebas deterministas de broadcast bloqueado y cierre bloqueado durante revocación.
- Se documentan como pendientes las pruebas de carga/red real y el ajuste del timeout con métricas de staging.
- No se habilita despliegue multiinstancia ni se declara certificación de producción.

