# Auditoría técnica inicial — Life Track 0.32.19-dev

Fecha: 2026-12-04  
Rama auditada: `import/0.32.19-dev-integrated`  
Alcance: revisión estática del código publicado y resultados disponibles de GitHub Actions. No equivale a una certificación de seguridad ni a pruebas físicas.

## Estado comprobado

- Backend: compilación de sintaxis Python correcta.
- Backend: 58 pruebas aprobadas en GitHub Actions con Python 3.12 y SQLite en memoria; una advertencia deprecada de Starlette/AnyIO.
- Android: configuración inspeccionada: Android Gradle Plugin 8.7.3, Kotlin 2.0.21, compile/target SDK 35, min SDK 26, Java bytecode 17.
- La combinación AGP 8.7 requiere Gradle 8.9; el proyecto declara Gradle 8.9.
- Se publicó `gradle-wrapper.jar` en esta rama.
- Se añadió SHA-256 oficial para la distribución Gradle 8.9 y CI pasó a ejecutar tareas mediante `./gradlew`, con validación del Wrapper.
- CI incorpora `:app:lintDebug` y conserva APKs y reportes como artefactos.
- La ejecución Android más reciente está pendiente de resultados; no se declara APK generado hasta comprobar artefactos.

## Hallazgos y riesgos

### H-01 — Rate limiting y WebSocket son locales al proceso (alto para despliegue multiinstancia)

`backend/app/ratelimit.py` almacena contadores en memoria; `LiveHub` en `backend/app/main.py` mantiene conexiones WebSocket en memoria. El código lo documenta expresamente.

Impacto: con varios workers de Uvicorn o varias réplicas, cada proceso mantiene límites y conexiones distintos. Los límites de autenticación pueden multiplicarse por el número de procesos y los eventos de ubicación/SOS no se difunden a sockets conectados a otras réplicas.

Recomendación antes de escalar: rate limit compartido (por ejemplo Redis) y pub/sub o un broker para eventos WebSocket. Mantener una sola instancia/proceso reduce el problema temporalmente, pero no sustituye la solución distribuida.

### H-02 — Configuración de producción no está lista (bloqueante para una versión utilizable)

El APK usa por defecto `https://api.example.invalid` como URL de API; Maps usa `REPLACE_WITH_GOOGLE_MAPS_KEY` y los identificadores Firebase quedan vacíos si no se proporcionan propiedades Gradle.

Impacto: el APK de CI puede compilar e instalarse, pero no podrá conectarse al backend real ni mostrar el mapa/recibir push correctamente con esos valores.

Acción: configurar URL HTTPS real, clave restringida de Maps y configuración Firebase por entorno. No incluir credenciales privadas ni service-account de Firebase en el APK o repositorio.

### H-03 — Datos locales de ubicación pueden entrar en copias de seguridad Android (alto, decisión de privacidad pendiente)

El manifiesto declara `allowBackup=true`. Las reglas actuales excluyen únicamente `sharedpref/lifetrack_secure_session.xml`; la base Room `lifetrack.db` contiene muestras de ubicación, rutas y datos locales.

Impacto: según el mecanismo de backup/transferencia habilitado en el dispositivo, el historial local podría incluirse en una copia de seguridad. La sesión cifrada sí está excluida.

Decisión requerida: confirmar si Life Track debe permitir restaurar historial local desde backup. Si la prioridad es privacidad por defecto, excluir el dominio `database` en backup y device-transfer; si se conserva backup, documentar consentimiento, cifrado y retención.

### H-04 — Pruebas backend no cubren PostgreSQL real ni servicios externos (medio)

El fixture de pruebas fija `DATABASE_URL=sqlite://`, desactiva rate limiting y desactiva mantenimiento. Las 58 pruebas verifican lógica API en SQLite, no concurrencia PostgreSQL, migraciones reales, SMTP o FCM.

Acción: añadir job de integración con PostgreSQL (migraciones Alembic + pruebas), y pruebas de contrato/mocks para FCM y SMTP. Ejecutar pruebas reales con Firebase antes de producción.

### H-05 — Retención y privacidad de historial deben quedar explícitas (medio)

Al desactivar compartir ubicación, el backend revoca visibilidad en el círculo, pero conserva el historial de ubicaciones del usuario. Existe una política configurable de retención (90 días por defecto).

Acción: definir claramente en producto que desactivar compartir detiene nuevas publicaciones/visibilidad en ese círculo y aclarar qué ocurre con el historial propio y los datos exportados. Revisar el job de purga en un entorno PostgreSQL.

## Controles positivos observados

- La membresía se crea con `sharing_enabled=false`; la app no solicita iniciar el seguimiento automáticamente al abrirse.
- La UI inicia el servicio de seguimiento mediante una acción explícita de alternancia y permisos.
- El backend rechaza publicar ubicación si el usuario no activó voluntariamente compartir en al menos un círculo.
- La lectura de ubicaciones del círculo filtra por membresías con compartir activado.
- Los tickets WebSocket son de un solo uso, tienen caducidad breve y se almacenan como hash.
- El secreto JWT predeterminado se rechaza en modo producción si no se sustituye por uno largo.
- El cambio de contraseña revoca sesiones de actualización activas.

## Próximas acciones técnicas

1. Completar compilación, unit tests, lint, APK e instrumentación en emulador.
2. Añadir pruebas backend con PostgreSQL y validar migraciones desde una base vacía y una versión anterior.
3. Resolver H-01 antes de desplegar más de un worker/réplica.
4. Configurar endpoints y servicios reales sin secretos en el repositorio.
5. Resolver la política de backup de ubicación (H-03) antes de publicar.
6. Pruebas físicas: permisos, seguimiento en segundo plano, ahorro de batería, pérdida de red, reinicio del teléfono, Android 10/14/16 y revocación de compartir.

## Límites de esta auditoría

No se han probado teléfonos físicos, Firebase real, SMTP real, un servidor PostgreSQL de producción, restauración de backups Android ni escenarios de red móvil. No declarar la app lista para producción ni SOS crítico hasta completar esas validaciones.

 
## Revisión de remediaciones — 2026-12-04

### H-02 — Configuración de producción: MITIGADO EN CÓDIGO; configuración real pendiente
- Se eliminó el fallback de release a `https://api.example.invalid` y a `REPLACE_WITH_GOOGLE_MAPS_KEY`.
- Los builds debug usan por defecto el endpoint del emulador `http://10.0.2.2:8000`; se puede sobrescribir con `LIFETRACK_API_URL`.
- Los builds release sustituyen la URL debug por el valor configurado y quedan bloqueados por `:app:validateReleaseConfiguration` si falta una URL HTTPS real, una clave Maps o cualquiera de los cuatro identificadores Firebase cliente.
- Se documentó la configuración externa en [CONFIGURACION_ENTORNOS.md](CONFIGURACION_ENTORNOS.md).
- No se inventaron ni añadieron endpoints, claves o credenciales reales. El backend real, Firebase, Maps y SMTP siguen sin estar configurados/verificados; por tanto, H-02 no se considera cerrado para producción.

### H-03 — Backups de ubicación: CORREGIDO EN CONFIGURACIÓN; VALIDACIÓN EN CI PENDIENTE
- `backup_rules.xml` y `data_extraction_rules.xml` excluyen ahora el dominio completo `database` tanto de cloud backup como de device transfer.
- Se mantiene la exclusión de las preferencias que contienen la sesión ligada al Keystore.
- Consecuencia intencional: el historial Room local no se restaura desde Android Backup ni se transfiere al cambiar de teléfono. La sincronización explícita/autorizada con backend es independiente.
- La corrección debe validarse con build Android y revisión de reglas; no se ha ejecutado aún una restauración real en un dispositivo.

**Alcance de esta remediación:** solo H-02 (protección contra configuración release incompleta) y H-03 (exclusión de backup). H-01, H-04 y H-05 continúan abiertos y requieren trabajo específico.


### Seguimiento H-02 — prueba del guard Release

Se añadió una validación CI específica de las rutas negativa y positiva de `:app:preReleaseBuild`. La ruta negativa debe fallar por el mensaje de API ausente; la positiva usa exclusivamente valores sintéticos. Esta prueba verifica el mecanismo fail-closed, no la validez de credenciales reales, conectividad con servicios ni la preparación para producción. Resultado pendiente del primer run posterior al cambio.


---

## Seguimiento de auditoría — CI #106 y priorización de H-01 (2026-12-04)

### Evidencia de remediaciones H-02/H-03

La ejecución [CI #106 / run 47417265627](https://github.com/Pipex2110/track-life/actions/runs/47417265627), sobre el commit `cc2486e7bb8e18ddaed2cc93324f50ddafe58521`, terminó `completed / success` con los jobs Android, backend y Release configuration guard aprobados.

- El guard negativo bloqueó `:app:preReleaseBuild` ante la ausencia de `LIFETRACK_API_URL`.
- El guard positivo aceptó valores sintéticos completos.
- Android unit tests, Lint, builds debug/instrumentation y smoke test en emulador API 35 finalizaron correctamente.
- Backend install, compileall y pytest finalizaron correctamente.
- Los valores positivos son sintéticos: no validan servicios reales, secrets, staging ni producción.
- H-03 cuenta con reglas de exclusión de Room implementadas y validación de build en CI; resta la prueba física de backup/restore/device transfer.
- No se atribuye a este run ningún conteo de pruebas no expuesto por su reporte.

### H-01 — restricción operativa mientras el estado sea local

La inspección del `backend/Dockerfile` muestra que el comando de arranque ejecuta Uvicorn sin el argumento `--workers`; por tanto, el contenedor descrito arranca con un worker por defecto. El archivo `docker-compose.yml` define un único servicio `api` y no configura réplicas. Esto es coherente con el modo de operación de una sola instancia, pero **no constituye por sí solo una política de escalado ni impide que un operador lance workers o réplicas adicionales**.

Mientras `backend/app/ratelimit.py` mantenga contadores en memoria y `LiveHub` mantenga conexiones WebSocket por proceso:
- No habilitar Uvicorn con más de un worker.
- No desplegar más de una réplica del servicio API.
- No declarar soporte para escalado horizontal.
- Antes de habilitar multiworker/multirréplica, implementar rate limiting compartido y distribución de eventos WebSocket mediante Redis o infraestructura equivalente, con pruebas de integración y reconexión.

**Estado H-01: ABIERTO; riesgo contenido solo por la configuración actual observada, pendiente de guard/documentación operativa verificable.**

### Próximas comprobaciones

1. Añadir un control explícito de configuración/despliegue que rechace workers múltiples mientras el backend use estado local, y documentar el límite de una réplica.
2. Revisar todos los manifiestos y comandos de despliegue para detectar configuraciones alternativas que puedan activar workers o réplicas.
3. Añadir CI PostgreSQL + Alembic para H-04.
4. Auditar el job de purga y la retención configurable para H-05.
5. Mantener las pruebas físicas de H-03 pendientes hasta disponer de dispositivos.


### H-01 — mitigación operativa añadida (pendiente de CI)

Se fijó `--workers 1` en el comando Uvicorn del Dockerfile y se agregó `container_name: lifetrack-api` al servicio API de Compose para impedir su escalado mediante `docker compose --scale`. El workflow CI ahora verifica ambas condiciones con un guard estático.

Esto reduce el riesgo en el camino de despliegue documentado, pero no convierte el backend en distribuido ni bloquea despliegues manuales/externos. El estado de rate limiter y LiveHub sigue siendo local. H-01 permanece **ABIERTO / MITIGADO OPERATIVAMENTE**, a la espera de CI y de una futura solución compartida (rate limiting + pub/sub).


### Resultado de CI #131 — guard H-01 y H-04 PostgreSQL/Alembic (2026-12-04)

La ejecución [CI #131 / run 47420541778](https://github.com/Pipex2110/track-life/actions/runs/47420541778), sobre `9b24ca93f2eda62d7136e792cf6ff370224bfdf8`, terminó **COMPLETED / SUCCESS** con los cuatro jobs aprobados.

- Backend SQLite: 58 passed, 1 warning.
- Backend PostgreSQL 16.16: migraciones Alembic desde DB vacía hasta `0005_sos_delivery_claim_lease`, 14 tablas ORM verificadas, restricciones únicas requeridas y prueba transaccional; 58 passed, 1 warning.
- Android: unit tests, Lint, APK debug, APK de instrumentación y smoke test instrumentado en emulador API 35 aprobados.
- Release guard negativo y positivo con valores sintéticos: aprobados.

**H-01:** el guard estático que exige `--workers 1` y `container_name: lifetrack-api` pasó. Estado: ABIERTO / MITIGADO OPERATIVAMENTE; no hay soporte multiworker/multirréplica ni protección frente a configuraciones externas. Redis o equivalente y pub/sub siguen siendo necesarios para escalado.

**H-04:** PostgreSQL, migraciones y suite backend quedan validados en CI. Estado: PARCIALMENTE CERRADO. Permanecen pendientes integración SMTP/FCM y concurrencia/servicios externos.

La evidencia de CI no sustituye pruebas físicas ni valida servicios reales de producción. H-02, H-03 y H-05 conservan los pendientes ya descritos.



## H-05 — decisión de retención aprobada y auditoría en curso (2026-12-04)

**Decisión del propietario: opción A.** Para los viajes, al superar 90 días se eliminarán los puntos GPS detallados y las coordenadas de inicio/fin que permitan reconstruir o identificar el recorrido. Se conservarán las estadísticas agregadas del viaje: distancia, duración, velocidad media y velocidad máxima. El viaje seguirá apareciendo en el historial, sin mapa detallado. La política debe cubrir backend y almacenamiento local Android, con sincronización diseñada para impedir que datos vencidos reaparezcan.

**Estado: POLÍTICA APROBADA; IMPLEMENTACIÓN PENDIENTE.** No se han borrado ni modificado datos en esta fase.

### Evidencia de auditoría actual
- backend/app/maintenance.py purga Location y SyncOperation, pero no purga TripRoutePoint ni anonimiza las coordenadas start_latitude, start_longitude, end_latitude y end_longitude de TripSummary.
- TripSummary contiene estadísticas agregadas y coordenadas de inicio/fin; TripRoutePoint contiene latitud/longitud detalladas con marca temporal.
- GET /trips/me expone actualmente coordenadas de inicio/fin; GET /trips/{client_trip_id}/route expone la ruta detallada. Ambos contratos deberán seguir siendo coherentes después de la purga.
- La exportación personal incluye estadísticas y conteo de puntos, pero no los puntos de ruta; debe revisarse para que el usuario pueda exportar sus datos completos antes de la purga, sin exponer datos de terceros.
- El borrado de cuenta elimina explícitamente TripRoutePoint y TripSummary, pero aún faltan pruebas de cobertura integral de los datos personales relacionados.
- La retención de coordenadas SOS es una categoría distinta y queda pendiente de evaluación; no se cambia su política por esta decisión sobre viajes.
- La retención local Room y el comportamiento de sincronización/reintentos todavía deben inspeccionarse antes de afirmar que la política está aplicada en ambos lados.

### Criterios para cerrar H-05
1. Purga de puntos GPS y saneamiento de coordenadas de resumen tras el umbral exacto de 90 días; estadísticas conservadas.
2. Configuración segura y explícita para el plazo; evitar que 0 o una configuración inválida provoque borrado inesperado.
3. Prevención de re-sincronización de puntos vencidos desde Room o colas offline.
4. Pruebas de límites temporales, viajes recientes/antiguos, exportación, acceso a rutas y aislamiento entre usuarios, en SQLite y PostgreSQL cuando corresponda.
5. Política documentada para datos SOS y validación de eliminación/exportación de cuenta.
6. Evidencia CI vinculada al commit exacto. No declarar H-05 cerrado antes de completar estos criterios.

**CI #133:** run https://github.com/Pipex2110/track-life/actions/runs/47422452301, rama import/0.32.19-dev-integrated, terminó COMPLETED / SUCCESS, 4/4 jobs aprobados: backend, Android, Release configuration guard y PostgreSQL + Alembic. Es una validación del código/documentación de ese commit, no evidencia de implementación H-05.


### Avance H-05 — primera corrección backend (2026-12-04)

Commits de implementación: `117bd6925eb6e10ccc4a3c846745ede5393c988d` (purga) y `569d398ffa5dada48090e0d1daaecc9555b6c8db` (sincronización/exportación). Se agregó a `purge_expired` la eliminación de TripRoutePoint por `recorded_at_ms` anterior al corte de 90 días y el saneamiento de coordenadas de TripSummary de viajes iniciados antes del corte, conservando las métricas. `/sync` ahora rechaza ubicaciones antiguas y lotes de rutas vencidos; los resúmenes antiguos entrantes se guardan sin coordenadas. `/trips/{id}/route` devuelve ruta vacía para viajes vencidos. La exportación ahora incluye puntos de ruta propios aún retenidos y coordenadas disponibles del resumen.

Se añadió `test_purge_removes_expired_trip_gps_but_preserves_trip_statistics` para comprobar viaje antiguo/reciente y conservación de métricas. Commit de prueba: `1659e6aec06f9fcabe68355fd6ca2599b23e8b07`.

**Estado:** corrección backend implementada, pendiente de validación CI #144 (run `47425265385`, queued al documentar). No declarar aprobada hasta SUCCESS. Aún falta Android Room/outbox, coherencia de exportación y pruebas API/sync de regresión, revisión SOS separada y actualización final de política de privacidad. No se ha modificado main ni fusionado PR #3.

### H-05 — revisión adicional de consistencia backend (2026-12-04)

La primera implementación dejó dos ventanas de exposición que se corrigen en los commits posteriores:

1. Purga por viaje y no solo por timestamp de punto: un punto con timestamp anómalo reciente podía sobrevivir aunque su viaje padre ya hubiera superado 90 días. La purga ahora elimina también por antigüedad del viaje, con correlación por propietario (user_id + client_trip_id) para evitar borrar datos de otra cuenta.
2. Lectura/exportación antes del mantenimiento periódico: la exportación y el endpoint de ruta no deben depender de que el job periódico ya haya purgado físicamente los registros. Ahora filtran ubicaciones y puntos vencidos al consultar, y la exportación omite coordenadas de viajes vencidos incluso si aún permanecen en la base.

Se agregaron pruebas de regresión para el caso de punto tardío, aislamiento entre propietarios, exportación y rechazo de sincronización vencida. Commits: 87770fc6d828c8ddf9bb570a5677721bc14c3471, 83479d650dbf5c10cd2f617dc7ac37f2252315e8, 5b93056dbe85eb0b3f7c0702ab442779db6c779f, 5cc0a7d405c305430231cf7e0fd8bc96ca542df6 y 52903d9fa4e3c17cb25e21120b7060b505acdc71.

Validación: CI #152/#153 aprobaron SQLite y PostgreSQL/Alembic para el arreglo del fixture previo, pero no incluyen esta segunda ronda de cambios. CI #158 fue interrumpida por un commit posterior. El HEAD actual 52903d9fa4e3c17cb25e21120b7060b505acdc71 aún no tiene una ejecución completa confirmada. Por tanto, H-05 backend está IMPLEMENTADO EN CÓDIGO / VALIDACIÓN PENDIENTE, no cerrado.

Riesgo residual: el alcance de retención local Android Room, outbox offline y prevención de reenvío tras 90 días sigue pendiente. La retención de coordenadas SOS continúa separada y no queda cubierta por esta decisión.

### Seguimiento CI #160 — fallos de regresión y ajuste de fixtures (2026-12-04)

CI #160 (47426137962) ejecutó compileall correctamente y completó migraciones/verificador PostgreSQL, pero falló en dos pruebas de privacidad en ambas bases:
- consulta de fixture ambigua porque dos usuarios compartían client_trip_id; la consulta se hizo explícitamente owner-scoped.
- fixture de exportación demasiado cercano al corte temporal (1 ms); se amplió el margen a dos días para evitar un test dependiente del tiempo de ejecución.

Commit de corrección: 5c552aeb3f6ff6be16c0dac8691014dd2755a004. No se alteró la política ni se relajaron validaciones de producción. Revalidación de SQLite y PostgreSQL en este SHA pendiente.

### Ajuste SQL final de H-05

La purga correlacionada del viaje padre declara explícitamente correlate(TripRoutePoint), manteniendo el aislamiento por usuario en SQLite y PostgreSQL. Commit 1974393835c91a62e3c431ca2610ddeebea29c96. La prueba CI #160 falló en fixtures y estos se corrigieron en 5c552aeb3f6ff6be16c0dac8691014dd2755a004; no existe aún evidencia de una ejecución completa para el HEAD final. Validación sigue pendiente.

### CI #183 — cierre del defecto de fixture

CI #183 aprobó Android y Release guard. Backend SQLite y PostgreSQL/Alembic fallaron con el mismo test (61 passed / 1 failed): una aserción de la prueba de purga seguía usando solo client_trip_id y contaba deliberadamente el punto de otro propietario que la prueba verifica debe preservarse. La aserción ahora filtra también por user_id. No se modificó la lógica de producción. Commit: 6c3dd15e59746b9f775c7ad11ff002d89325deed. Validación del commit correctivo pendiente.

### Mejora de fiabilidad CI — concurrencia por commit

Las ejecuciones #185 y #191 fueron canceladas durante instalación de dependencias, sin fallo funcional nuevo. La configuración anterior usaba un concurrency group basado solo en github.ref y cancel-in-progress=true. Se sustituyó por un grupo que incluye workflow, número de PR/ref y github.sha, con cancel-in-progress=false, para preservar cada evidencia por commit. Commit 8163fc4a0c8590a209eb287d1b3ddf7a78be2141. Debe validarse mediante una ejecución completa posterior.

## H-05 Android — retención local y outbox offline (2026-12-04)

Se implementó en Android la misma política de 90 días aprobada para backend:

- `LocalRetentionMaintenance` elimina `LocationSample` vencidos y sanea coordenadas de `TripEntity` sin eliminar el viaje ni sus estadísticas.
- La outbox se sanea transaccionalmente para operaciones `location`, `route_points` y `trip_summary`, incluidas filas FAILED. Se eliminan ubicaciones vencidas, se filtran puntos de ruta vencidos y se retienen resúmenes con métricas sin coordenadas.
- Sin alterar el contrato API de los lotes de ruta, el mantenimiento consulta el viaje local padre mediante `client_trip_id` para eliminar también operaciones históricas asociadas a viajes vencidos.
- `OutboxSyncWorker` ejecuta la política inmediatamente antes de transmitir.
- `LocalRetentionWorker` queda programado con WorkManager cada 24 horas desde la inicialización de la programación periódica; no depende de seguimiento activo ni de sesión autenticada.
- El cleanup del `TrackingService` utiliza la misma política de 90 días y deja de eliminar viajes completados.
- El texto de privacidad in-app fue actualizado. SOS queda fuera de esta política, sin cambios.

Se añadieron pruebas Robolectric/Room para política, sincronización offline, estadísticas y preservación de SOS. **La implementación aún no está validada por CI** en este commit. Estado H-05: backend validado por CI #199; Android implementado / validación pendiente. No cerrar H-05 completo hasta CI Android verde y revisión posterior de privacidad/exportación/SOS.


## H-05 — cierre técnico y validación automatizada (2026-12-04)

**Estado: CERRADO EN CÓDIGO Y VALIDACIÓN AUTOMATIZADA en `import/0.32.19-dev-integrated`.** Este cierre no equivale a merge, release ni certificación de producción.

### Política aprobada
Se aplica la opción A aprobada por el propietario: después de 90 días se eliminan las coordenadas GPS detalladas y las coordenadas de inicio/fin del viaje. Se conservan el viaje y sus estadísticas agregadas (distancia, duración, velocidad media y máxima); el viaje permanece en el historial sin mapa detallado. La política cubre backend y almacenamiento local Android.

Las alertas SOS permanecen fuera de esta retención GPS. No se cambió su tratamiento por esta decisión; siguen exportándose y se eliminan cuando el propietario elimina su cuenta.

### Implementación verificada
- Backend: purga de puntos por antigüedad individual y por viaje padre vencido, correlacionada por propietario; saneamiento de coordenadas de resúmenes sin borrar métricas.
- API: rechazo no reintentable de GPS vencido, filtro de rutas y exportación aun cuando el job periódico no haya purgado todavía.
- Configuración: el plazo queda fijado exactamente en 90 días para mantener coherencia con Android. En producción se rechaza desactivar el mantenimiento periódico; un valor 0 o distinto de 90 no puede convertir la retención en indefinida ni crear plazos divergentes.
- Android: limpieza Room transaccional, incluida outbox PENDING y FAILED; saneamiento de resúmenes y lotes de ruta; limpieza justo antes de sincronizar; mantenimiento WorkManager cada 24 horas. Los viajes y estadísticas se conservan.
- SOS: operaciones SOS no se alteran por la política GPS de 90 días.

### Evidencia de pruebas
- [CI #240 — run 47430711955](https://github.com/Pipex2110/track-life/actions/runs/47430711955), commit `52ed324c2402416a8224e65dca748ad8e50b7b0e`: 4/4 jobs SUCCESS; Android unit tests, Lint, APKs y smoke instrumentado en emulador completados.
- [CI #249 — run 47433160711](https://github.com/Pipex2110/track-life/actions/runs/47433160711), commit `58fa945c939df783763b35c68df5749284d5f7d6`: 4/4 jobs SUCCESS. Backend SQLite 64 passed; PostgreSQL 64 passed; Android unit tests, Lint, APK debug, APK AndroidTest y 5 pruebas instrumentadas en emulador API 35 completadas; Release guard negativo y positivo aprobados.
- [CI #252 — run 47433817110](https://github.com/Pipex2110/track-life/actions/runs/47433817110), commit de pruebas `b018f797970008019831821e854cc65eb8e57e40`: backend SQLite 64 passed y PostgreSQL 64 passed; Release guard aprobado. Este commit añade comprobaciones de que SOS no se purga por la retención GPS, permanece exportable y se elimina junto con viajes, rutas y cola al borrar la cuenta. No modifica código Android de producción; la validación Android completa del código sin cambios está en CI #249.

### Criterios de aceptación H-05
1. Corte de 90 días, datos vencidos y recientes: **APROBADO**.
2. Estadísticas y viajes históricos sin coordenadas/ruta detallada: **APROBADO**.
3. Prevención de reenvío offline desde Room/outbox y rechazo backend de GPS vencido: **APROBADO**.
4. Exportación, lectura de rutas y aislamiento por propietario: **APROBADO**.
5. SOS separado, exportación y eliminación de datos al borrar cuenta: **APROBADO**.
6. Evidencia CI vinculada a commits concretos: **APROBADO**.

**Límites:** no se ejecutó una purga sobre una base de producción ni se hicieron pruebas físicas de Android en esta validación. Estas limitaciones no invalidan el cierre automatizado de H-05, pero siguen siendo gates de staging/producción y de preparación general de Life Track. PR #3 permanece draft y sin fusionar; `main` no se modificó.

## Actualización — 2026-12-10: CI #681 y completitud de exportación SOS
- CI #681 (48446175370) terminó SUCCESS, 4/4 jobs, sobre f6d3c8f95dfbd9e152430479881f9b9f34638224.
- Android: pruebas unitarias, Room schema export, Android Lint, APK debug, APK instrumentado y smoke test en emulador: SUCCESS.
- Backend SQLite, PostgreSQL/Alembic y guard de configuración/firma Release: SUCCESS.
- La auditoría de GET /users/me/export detectó que se exportaban eventos SOS sin sus coordenadas aunque el modelo las almacena.
- Corrección posterior: incluir latitude y longitude en cada evento SOS exportado y añadir aserciones de regresión. Esta corrección es posterior a CI #681 y requiere su propia ejecución CI.
- No se modifica la retención SOS; sigue separada de la política GPS de 90 días.
