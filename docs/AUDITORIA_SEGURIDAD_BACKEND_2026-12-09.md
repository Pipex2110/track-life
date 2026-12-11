## Revisión adicional — carrera entre broadcast y revocación (2026-12-09)
- Hallazgo corregido: `broadcast()` tomaba una instantánea de sockets y podía continuar enviando a una conexión aunque otra operación ya la hubiera retirado del mapa durante una expulsión, salida, revocación de sesión o eliminación de círculo.
- Se añadió un bloqueo de envío por conexión. Cada broadcast vuelve a comprobar que el socket siga registrado inmediatamente antes de enviar. Las operaciones de revocación retiran el socket bajo el bloqueo de estado y esperan cualquier envío que ya hubiera comenzado antes de cerrar la conexión y completar la revocación.
- La espera es por socket, no global: un cliente lento no bloquea los envíos de otros sockets/círculos.
- `leave()` también espera la finalización de un envío en curso, para que la limpieza normal del WebSocket no deje una entrega activa tras terminar.
- Prueba determinista parametrizada para expulsión/salida, revocación global, revocación de sesión y eliminación de círculo. La prueba mantiene bloqueado un `send_json`, inicia la revocación y demuestra que esta no finaliza hasta que termina el envío; después confirma que no se envían mensajes adicionales.
- Validación de esta nueva modificación: pendiente de CI. La prueba usa WebSockets falsos en un único proceso; no sustituye pruebas de carga de red real ni coordinación multiinstancia.

# Auditoría de seguridad del backend — 2026-12-09

## Revisión adicional — capacidad concurrente de WebSockets (2026-12-09)
- Hallazgo corregido: varias conexiones podían leer simultáneamente el mismo cupo disponible porque `LiveHub.join()` comprobaba los límites y luego esperaba `ws.accept()` antes de registrar el socket.
- La nueva reserva se realiza bajo un bloqueo asíncrono antes del handshake. Los handshakes pendientes cuentan para los límites por círculo y global; las reservas se liberan tanto al completar el registro como si `accept()` falla o se cancela.
- Pruebas nuevas: `test_live_hub_reserves_per_circle_capacity_during_concurrent_handshakes`, `test_live_hub_reserves_global_capacity_across_circles` y `test_live_hub_releases_capacity_reservation_when_accept_fails`.
- Validación: CI #654 aprobó backend SQLite y PostgreSQL/Alembic sobre el commit `f16fc35`, que contiene esta corrección de reservas. La nueva corrección de broadcasts descrita a continuación tiene CI pendiente.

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
- Prueba PostgreSQL de concurrencia `test_circle_deletion_serializes_with_inflight_invitation_join_postgresql` aprobada en CI #649.
- CI backend SQLite y PostgreSQL/Alembic aprobada en CI #649 sobre el commit de código `e1b88be`.

## Riesgos residuales / no certificados
1. **Una sola instancia:** el rate limiter y LiveHub son estado en memoria (`backend/app/ratelimit.py` y `backend/app/main.py`). Docker fija un worker y Compose impide escalar el servicio. El rate limiter ahora impone un máximo estricto de 10.000 claves y rechaza claves nuevas cuando no hay entradas vencidas que liberar. Esto acota memoria, pero ante cardinalidad extrema puede afectar temporalmente a clientes legítimos; requiere métricas y un limitador compartido antes de escalar. No desplegar varias réplicas hasta introducir rate limiting y pub/sub compartidos.
2. **IP detrás de proxy — configuración explícita añadida, topología por validar:** Uvicorn recibe `--forwarded-allow-ips` desde `TRUSTED_PROXY_IPS`. El valor conservador por defecto es `127.0.0.1`; la configuración valida IPs/CIDR explícitas y rechaza `*` y valores inválidos. Compose conserva la publicación local `127.0.0.1:8000`. Antes de exponer el servicio, confirmar si el proxy corre en el host o en otro contenedor y establecer la IP/CIDR exacta en `.env`. Si no coincide con el origen real del proxy, Uvicorn ignorará sus cabeceras reenviadas y el rate limit verá la IP del proxy, lo que puede agrupar clientes y provocar bloqueos compartidos. Sigue pendiente probar que dos clientes distintos se identifican por separado y que no se puede falsificar `X-Forwarded-For`. No usar `*` ni confiar en todas las redes Docker.
3. **Correo y FCM reales:** SMTP está deliberadamente sin configurar; FCM real requiere staging. CI no certifica entregabilidad externa.
4. **Pruebas de concurrencia:** la carrera join/delete de círculo ya tiene una prueba PostgreSQL real aprobada en CI #649. Aún falta probar concurrencia real de conexiones WebSocket/revocación bajo carga y validar los caminos de expulsión/salida frente a eliminación de círculo en staging. La prueba actual no certifica coordinación entre varias instancias.
5. **Seguridad móvil:** esta auditoría cubre el backend; no sustituye la revisión Android de almacenamiento, permisos, backup, transporte y UX de privacidad ni pruebas físicas.

## Evidencia CI del HEAD auditado
- Workflow: [CI #649](https://github.com/Pipex2110/track-life/actions/runs/48346400731).
- Commit validado: `e1b88be2322135218bff09b48c57e0c58739506c`.
- Resultado global: `success` (4/4 jobs).
- Backend SQLite: instalación, `compileall` y suite pytest aprobados.
- PostgreSQL: migraciones desde base limpia, verificación de esquema/revisión, downgrade/re-upgrade de migración SOS y suite backend aprobados.
- Android: unit tests, exportación/preservación de Room schema, Lint, APK debug, APK instrumentado, smoke test en emulador y verificación de reporte aprobados.
- Release guard: escenarios negativos sin configuración/credenciales y escenario positivo sintético aprobados. Esto no genera ni autoriza un APK/AAB Release.
- Artefactos: APK debug, reportes Android, resultados backend/ PostgreSQL y snapshots Room; disponibles desde la ejecución CI mientras no expiren.

## Decisión
La auditoría de código backend de esta ronda y la validación automatizada del HEAD están aprobadas. **No declarar el backend certificado ni listo para producción**: siguen pendientes los riesgos residuales de infraestructura, proxy confiable, proveedores externos y pruebas de concurrencia WebSocket/staging. La CI tampoco valida la UX del panel familiar ni la aplicación en dispositivos físicos.


## Revisión adicional — límites de espera de I/O WebSocket (2026-12-09)
- Hallazgo: broadcast esperaba send_json() sin límite de tiempo y la revocación esperaba close() sin límite; un peer lento o bloqueado podía retrasar indefinidamente el envío o la finalización de una revocación.
- Se añadió un límite configurable por clase de 10 segundos para operaciones de envío y cierre por socket. Si el envío falla o vence, el socket se retira del LiveHub y se intenta cerrarlo con el mismo límite. Un cierre lento no bloquea indefinidamente la revocación.
- Se ajustó la limpieza de bloqueos por socket para conservar el bloqueo de conexiones sanas y retirar únicamente entradas de sockets desconectados/fallidos, evitando recrear bloqueos mientras un envío activo sigue usando el anterior.
- Pruebas nuevas: timeout de broadcast bloqueado, retirada del socket y limpieza del bloqueo; timeout de cierre durante revocación. La validación CI de estos cambios está pendiente.
- El límite de 10 segundos es una protección operativa inicial, no un SLA medido. Debe revisarse con métricas y pruebas de red/carga reales antes de producción.
- Esta modificación no resuelve la coordinación multiinstancia ni sustituye las pruebas WebSocket bajo carga en staging.


## Revisión adicional — endurecimiento de rate limiting y proxy inverso (2026-12-09)
- **Memoria acotada:** `RateLimiter` ahora usa un diccionario normal con capacidad estricta de 10.000 claves. Al alcanzar el máximo, poda ventanas vencidas; si aún está lleno, rechaza nuevas claves (`fail closed`) y conserva las ya registradas. Esto evita crecimiento ilimitado por cardinalidad de IPs. Riesgo operativo: un atacante distribuido podría llenar temporalmente la tabla y causar rechazos a IPs nuevas; se documenta como trade-off de disponibilidad, no como defensa distribuida completa.
- **Proxy confiable explícito:** se añade `TRUSTED_PROXY_IPS`, lista separada por comas de IPs/CIDR, pasada a Uvicorn mediante `--forwarded-allow-ips`. Default seguro `127.0.0.1`; la validación rechaza lista vacía, wildcard y entradas no IP/CIDR. No confiar en `*`.
- **Compose:** la API sigue publicada únicamente en loopback; `TRUSTED_PROXY_IPS` se puede definir en el `.env` del despliegue. El valor debe coincidir con la dirección de origen que Uvicorn observa para el proxy.
- **Pruebas nuevas:** capacidad estricta/fail-closed, recuperación de espacio al expirar ventanas y validación de IP/CIDR del proxy.
- **Validación pendiente:** backend SQLite, PostgreSQL/Alembic y CI para estos cambios. No se ha probado aún el proxy real ni el spoofing de `X-Forwarded-For`; para ello primero se necesita conocer si el proxy correrá en host o en contenedor.
- **Escalado:** rate limiter y LiveHub siguen siendo locales al proceso. No aumentar workers ni réplicas hasta introducir estado compartido y pub/sub.


## Revisión complementaria de Caddy, Compose y confianza del proxy — 2026-12-10

### Controles verificados en el código

- `deploy/Caddyfile` desactiva el endpoint administrativo de Caddy (`admin off`) y publica un único reverse proxy hacia `api:8000`.
- Docker Compose publica los puertos HTTP/HTTPS únicamente en Caddy. La API no declara puertos de host y PostgreSQL tampoco.
- PostgreSQL permanece en la red `data`; Caddy no está conectado a esa red. API y Caddy comparten la red `edge`.
- Caddy recibe una IP estática configurable (`LIFETRACK_CADDY_IP`, por defecto `172.30.0.2`).
- Uvicorn activa `--proxy-headers` y limita `--forwarded-allow-ips` a `TRUSTED_PROXY_IPS`; no se utiliza wildcard.
- La configuración de producción exige IPs exactas (`/32` o `/128`), mantiene rate limiting activo y requiere un secreto JWT propio de al menos 32 caracteres.
- Compose fija un único contenedor API y Dockerfile arranca un solo worker. Esto es coherente con el estado en memoria de `RateLimiter` y `LiveHub`; no habilitar más workers ni réplicas todavía.
- Caddy soporta el proxy de WebSockets mediante `reverse_proxy`; no se necesita una ruta de upgrade separada.

### Riesgos y validaciones pendientes

1. **Alineación de IP del proxy:** `TRUSTED_PROXY_IPS` tiene un valor por defecto independiente (`172.30.0.2`) de `LIFETRACK_CADDY_IP`. Si se cambia la IP de Caddy, también debe cambiarse explícitamente `TRUSTED_PROXY_IPS` para que coincida con la IP de origen que ve Uvicorn. Un desajuste puede hacer que todos los clientes aparezcan con la IP del proxy y compartan el límite de autenticación.
2. **Prueba de falsificación de cabeceras:** no se ha ejecutado tráfico real a través de Caddy. Sigue pendiente demostrar que dos clientes externos se identifican con IP distintas y que un cliente no puede imponer una IP arbitraria mediante `X-Forwarded-For`.
3. **Topología real:** no se ha confirmado si el proxy futuro correrá en el mismo host, en Docker o en otra máquina. No desplegar ni abrir el servicio hasta decidirlo y comprobar la IP real observada por Uvicorn.
4. **Observabilidad y protección perimetral:** Caddy no tiene una política explícita de access logs ni límites de solicitudes en esta configuración. El rate limiting de la aplicación protege rutas seleccionadas, no constituye un límite global de tráfico en el borde. Definir métricas, retención de logs y límites perimetrales antes de exponer públicamente el servicio.
5. **Escalado:** la topología actual es deliberadamente de una sola instancia. Antes de escalar hacen falta rate limiting compartido y pub/sub para eventos WebSocket, además de pruebas de revocación y concurrencia multiinstancia.

### Resultado

La configuración inspeccionada es coherente con una primera instalación de una sola API detrás de Caddy y PostgreSQL privado. **No está certificada para producción ni se ha probado contra un proxy real.** No se ha desplegado infraestructura, elegido dominio ni abierto ningún puerto en un servidor real.
