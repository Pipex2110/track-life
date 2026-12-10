> ## Estado vigente — protección de sesión y seguimiento Android (2026-12-05)
>
> - SEC-12 ampliado: SessionStore usa lock compartido de proceso y compare-and-set de access/refresh; AccountRepository evita que refresh/logout/cambio de contraseña/eliminación borren o sobrescriban otra sesión; errores transitorios de refresh conservan credenciales.
> - Registro FCM asíncrono comprueba la sesión solicitante y revierte una asociación tardía si hubo cambio de cuenta.
> - OutboxSyncWorker y SosAcknowledgementWorker fijan credenciales a la instantánea del worker y condicionan rotación/limpieza a que siga vigente.
> - TrackingService se vincula al subject de la cuenta inicial, detiene el GPS al detectar logout/cambio de cuenta, fija el token a esa cuenta y no guarda nuevas ubicaciones bajo otro perfil. La persistencia de viajes usa el accountId de la sesión que inició el servicio.
> - TripReconciliationWorker usa token de la instantánea inicial y TripSyncRepository descarta respuestas si detecta que la sesión cambió antes/durante la reconciliación.
> - Pruebas añadidas: SessionStoreConcurrencyTest (comparación de instantáneas) y SessionStoreInstrumentedTest (compare-and-set con Android Keystore real en emulador). Pendiente demostrar CI del HEAD final.
> - SEC-13 sigue abierto: Room todavía usa tablas compartidas sin accountId para TripEntity y LocationSample. Los guards reducen carreras de workers, pero no reemplazan la partición completa de datos locales. Antes de permitir cambio de cuenta multiusuario en un dispositivo, implementar aislamiento/migración y pruebas A→B→A. No borrar ni reasignar automáticamente datos legacy.
> - Auditoría de batería: perfiles adaptativos existentes —detenido 5 min (10 min en ahorro), caminando 90 s (3 min en ahorro), vehículo 15 s alta precisión—. No declarar consumo optimizado hasta pruebas físicas de duración, GPS, pantalla apagada, ahorro energético y fabricantes distintos.
> - CI para el código reciente: [push 47480994570](https://github.com/Pipex2110/track-life/actions/runs/47480994570) y [PR 47480997994](https://github.com/Pipex2110/track-life/actions/runs/47480997994) estaban en cola al corte. En ejecuciones anteriores backend, PostgreSQL + Alembic y Release guard aprobaron; un Android run falló por HTTP 429 de Maven Central al descargar Robolectric. No se declara 4/4 verde para el HEAD.
> - Rama de integración; PR #3 draft hacia develop, sin merge. main intacta. Sin Release ni APK/AAB oficial.
>
> ---
>
> ## Estado vigente — auditoría de sesión y aislamiento local (2026-12-05)
>
> - SEC-12 implementado en Android: SessionStore comparte lock de proceso y mutaciones compare-and-set; refresh/logout/cambio de contraseña/eliminación de cuenta condicionados a la sesión original; FCM registration tardío verifica snapshot; Outbox y SOS ACK fijan credenciales y protegen rotación/limpieza. Prueba unitaria de comparación añadida.
> - Cobertura pendiente de SEC-12: pruebas de integración deterministas de refresh/logout simultáneos con cambio A→B; CI del HEAD nuevo pendiente.
> - SEC-13 hallazgo abierto y relevante: Room no particiona TripEntity ni LocationSample por accountId; DAOs y reconciliación de viajes consultan tablas globales. No considerar seguro el uso multiusuario/cambio de cuenta en el mismo dispositivo hasta migración y pruebas A→B→A. No borrar ni reasignar datos legacy automáticamente.
> - La outbox sí está aislada por accountId y SEC-11 bloquea subject ausente; esto no corrige el aislamiento del resto de tablas locales.
> - H-04 FCM real pendiente de staging/autorización; SMTP congelado. H-05 funcionalmente cerrado, con pruebas físicas/operación pendientes. H-01 single-process; H-02 infraestructura real pendiente; H-03 backup/restore físico pendiente.
> - PR #3 sigue draft; no merge, main intacta, sin Release ni APK/AAB oficial.
>
> ---
>
> ## Estado vigente — SEC-09 a SEC-11 y evidencia CI (2026-12-05)
>
> **Esta sección prevalece sobre snapshots históricos anteriores.**
>
> - Rama: `import/0.32.19-dev-integrated`; HEAD documental al registrar este estado: `749d8aaf1a40cd7f57aae1385914acf33a4137e6`. PR #3 sigue draft y abierto hacia `develop`; no fusionado. `main` intacta.
> - SEC-09: la sincronización GPS offline y la revocación de consentimiento comparten el bloqueo por usuario; se revalida el consentimiento dentro del bloqueo y se confirman ubicación + idempotencia en la misma transacción. Prueba determinista de carrera.
> - SEC-10: prueba de integración PostgreSQL para dos consumos simultáneos de una invitación; exactamente uno crea membresía. Pruebas de eliminación de cuenta ampliadas para limpieza de membresías, GPS, operaciones sync, tokens FCM y refresh sessions; el propietario no puede borrar su cuenta mientras conserva círculos.
> - SEC-11: OutboxSyncWorker requiere un subject de cuenta no vacío antes de consultar la outbox. Si falta, no transmite ni borra operaciones; prueba unitaria para null, vacío, whitespace y válido. Commits: código `3bd9fc7a1f73979cefa820c12609eb71f47dc2b8`, test `d8c29bfb5808d3f4bbbc1dfa05fec7144e85c57d`.
> - CI: backend, PostgreSQL + Alembic y guard Release aprobaron en los runs recientes. Un intento Android falló al descargar una dependencia por HTTP 429 de Maven Central; otros intentos estaban en ejecución. No se declara 4/4 aprobado para el HEAD documental.
> - Evidencia: [47479803733](https://github.com/Pipex2110/track-life/actions/runs/47479803733), [47479808117](https://github.com/Pipex2110/track-life/actions/runs/47479808117), [47479820656](https://github.com/Pipex2110/track-life/actions/runs/47479820656), [47479824551](https://github.com/Pipex2110/track-life/actions/runs/47479824551).
> - Riesgos/pendientes: locks de consentimiento process-local; multiinstancia requiere coordinación distribuida. H-04 FCM real pendiente de staging/autorización y SMTP congelado. H-05 cerrado funcionalmente, pruebas físicas/operación pendientes. H-01 single-process; H-02 infraestructura real pendiente; H-03 backup/restore físico pendiente.
> - No Release, APK/AAB oficial, merge ni publicación.
>
> ---
>
> ## Estado vigente — auditoría de privacidad y concurrencia (2026-12-04/05)
>
> **Esta sección prevalece sobre snapshots históricos anteriores.**
>
> - Rama: `import/0.32.19-dev-integrated`. commit de código con las nuevas pruebas: `35dd3740045e857797c5111194eeca10e9be15f7`. PR #3 sigue draft, abierto hacia `develop`; sin merge y sin cambios en `main`.
> - [CI PR 47478604153](https://github.com/Pipex2110/track-life/actions/runs/47478604153): SUCCESS, 4/4 jobs para `3b71665507e536eb655947cc8e4c9be8d89d9263`, incluidos backend, PostgreSQL + Alembic, guard Release y Android smoke test.
> - SEC-09: sincronización GPS offline usa el mismo bloqueo por usuario que la revocación; consentimiento revalidado dentro del bloqueo y commit atómico con la clave de idempotencia. Prueba determinista añadida.
> - SEC-10: añadida prueba PostgreSQL de dos incorporaciones concurrentes con la misma invitación; debe demostrar exactamente un éxito y un 404.
> - Eliminación de cuenta: ampliadas pruebas de limpieza de membresías, GPS, sync operations, tokens FCM y refresh sessions; prueba adicional evita borrar la cuenta propietaria mientras tenga círculos.
> - Las pruebas nuevas están pendientes de CI en el SHA actual. [PR run](https://github.com/Pipex2110/track-life/actions/runs/47479045004) y [push run](https://github.com/Pipex2110/track-life/actions/runs/47479042765) estaban en cola/en ejecución al momento de esta actualización. No declarar esos cambios aprobados hasta ver 4/4 jobs SUCCESS.
> - Limitación: los locks de consentimiento son process-local. No desplegar múltiples workers/instancias hasta incorporar coordinación distribuida y fan-out compartido.
> - H-04 continúa parcial: FCM real pendiente de Firebase staging y autorización; SMTP real congelado. H-05 cerrado funcionalmente, con validación física/operacional pendiente. H-02 y H-03 conservan sus dependencias externas/físicas.
> - Sin Release, APK/AAB oficial, merge ni publicación.
>
> ---
>
> ## Estado vigente — CI #356 y auditoría de seguridad (2026-12-04)
>
> **Esta sección prevalece sobre snapshots históricos anteriores.**
>
> - Rama: `import/0.32.19-dev-integrated`. HEAD de código validado: `d265738c4ad8d901efb2bc9c79346643a54ed5f3`.
> - [CI #356 PR](https://github.com/Pipex2110/track-life/actions/runs/47463626733): **SUCCESS, 4/4 jobs**. Android unit/Lint/build debug/build instrumentado/smoke API 35: SUCCESS. Backend SQLite: 82 passed, 4 skipped. PostgreSQL 16/Alembic: 86 passed. Guard Release positivo/negativo: SUCCESS.
> - CI #355 del mismo SHA falló únicamente al descargar una dependencia de Robolectric desde Maven Central (HTTP 429). #356 validó Android completamente; el incidente se registra como transitorio externo.
> - Auditoría H-05 adicional: rechazo de GPS vencido en `POST /locations`; filtrado de coordenadas vencidas en `GET /trips/me` y `GET /circles/{circle_id}/members/locations` incluso antes del mantenimiento periódico.
> - Auditoría realtime: eliminar un círculo cierra sus sockets; eliminar una cuenta revoca sus conexiones WebSocket antes del evento de salida. Pruebas de regresión añadidas.
> - H-05: cerrado en código y CI; no implica prueba de purga real en producción ni pruebas físicas Android.
> - H-04: fencing/concurrencia PostgreSQL y adaptadores mock validados. SMTP real congelado por decisión del propietario; FCM real pendiente de staging y autorización expresa.
> - H-01 sigue limitado a un solo proceso/instancia. H-02 requiere configuración real de staging. H-03 requiere prueba física de backup/restore/transferencia en Android 10/14/16.
> - PR #3 permanece draft y sin fusionar; `main` intacta. No se generó ni publicó APK/AAB Release; no existe aprobación de producción.
>
> ---
>
> ## Estado vigente — validación CI y corrección H-05 (2026-12-05)
>
> **Esta sección prevalece sobre los snapshots históricos.**
>
> - Rama: `import/0.32.19-dev-integrated`. PR #3 continúa draft hacia `develop`; `main` no se modificó ni se fusionó nada.
> - HEAD de código probado: `1f00293715922e813b8874e8ffe729eb7d49f28f`.
> - [CI #335 push](https://github.com/Pipex2110/track-life/actions/runs/47461561112) y [#336 PR](https://github.com/Pipex2110/track-life/actions/runs/47461563280): SUCCESS, 4/4 jobs. SQLite 78 passed/4 skipped; PostgreSQL 16/Alembic 82 passed; Android unit tests, Lint, debug APK, AndroidTest APK y smoke instrumentado API 35 aprobados.
> - [CI #332](https://github.com/Pipex2110/track-life/actions/runs/47460861148) y [#333](https://github.com/Pipex2110/track-life/actions/runs/47460867234): guard Release positivo/negativo aprobado, 4/4 jobs. Keystore de CI efímero; ninguna clave real ni artefacto Release.
> - H-05: corregido y probado un bypass adicional: `POST /locations` rechazaba GPS vencido fuera de `/sync`. Ahora rechaza registros anteriores a 90 días con HTTP 422; prueba comprueba que no se almacena. Política H-05 sigue sin purga real de producción ni pruebas físicas.
> - Warning no bloqueante: Starlette TestClient referencia alias obsoleto `anyio.abc.BlockingPortal`. Registrar para actualización de dependencia compatible; no suprimir.
> - H-04 parcial: FCM real pendiente de staging/autorización; SMTP real congelado.
> - H-01 single-process, H-02 infraestructura real y H-03 pruebas físicas backup/restore continúan pendientes en sus alcances indicados.
> - Sin aprobación para merge PR #3, modificar `main`, publicar Release ni distribuir APK/AAB oficial.
>
> ### Próximos objetivos
> 1. Continuar auditoría estática focalizada de autenticación, permisos, WebSocket y aislamiento de datos.
> 2. Atender advertencias de dependencias únicamente con análisis de compatibilidad y pruebas pertinentes.
> 3. Preparar pruebas físicas H-03 y seguimiento Android cuando haya dispositivos disponibles.
> 4. Mantener FCM real pendiente de staging y autorización; SMTP congelado.
>
> ---
>
> ## Estado vigente y correcciones de continuidad — 2026-12-04
>
> **Esta sección es la referencia de estado actual y prevalece sobre los snapshots históricos posteriores que contengan resultados antiguos.** El resto del documento conserva decisiones y evidencia histórica; no interpretar sus listas antiguas de pendientes como estado vigente sin contrastarlas con esta sección.
>
> - Rama de trabajo: `import/0.32.19-dev-integrated`. PR #3 sigue abierto como borrador hacia `develop`; no fusionado. `main` permanece intacta.
> - Últimos runs completos previamente verificados: [push #323](https://github.com/Pipex2110/track-life/actions/runs/47446127070) y [PR #324](https://github.com/Pipex2110/track-life/actions/runs/47446134224), ambos SUCCESS, 4/4 jobs, sobre commit probado `46df04c8942e0168822ba77af028bfc66e9d6d93`.
> - Android: unit tests, Lint, APK debug, APK AndroidTest y smoke instrumentado API 35 aprobados en esos runs. No equivalen a pruebas físicas.
> - Backend: compileall/pytest aprobado. PostgreSQL 16/Alembic: migraciones desde base limpia, downgrade/re-upgrade y suite de integración aprobados.
> - H-05 **CERRADO**: retención fija de GPS detallado a 90 días; conservar métricas/historial de viajes sin coordenadas. SOS queda fuera de la purga. Validación automatizada aprobada; purga real en producción y pruebas físicas no realizadas.
> - H-04 **PARCIALMENTE VALIDADO**: PostgreSQL, migraciones, concurrencia/fencing token y pruebas de adaptadores con mocks aprobados. FCM real pendiente de staging y autorización. SMTP real **CONGELADO** por decisión del propietario; no configurar proveedor ni ejecutar envíos.
> - H-01 **MITIGADO OPERATIVAMENTE**: API de un solo proceso; rate limiting y WebSocket permanecen en memoria. No desplegar múltiples workers/réplicas.
> - H-02 **MITIGADO EN CÓDIGO**: guard exige endpoint HTTPS, Maps y configuración Firebase no-placeholder. Infraestructura y servicios reales aún no están configurados.
> - H-03 **IMPLEMENTADO EN CÓDIGO**: backup y transferencia excluyen Room y sesión segura; pruebas físicas backup/restore pendientes.
> - La auditoría de firma detectó que el guard anterior no exigía keystore. En esta actualización se añadió exigencia de archivo de keystore existente y credenciales completas, junto con CI negativa/positiva usando keystore sintético efímero. **Pendiente de CI en el nuevo commit**; no se han usado claves reales.
> - No hay autorización para fusionar PR, modificar `main`, publicar Release ni distribuir APK/AAB oficial. No declarar Life Track lista para producción ni SOS apto para emergencias.
>
> ### Próximos objetivos
> 1. Validar el nuevo guard de firma en CI; corregir cualquier fallo real.
> 2. Revisar y cerrar la auditoría de seguridad backend/Android por hallazgos priorizados.
> 3. Ejecutar pruebas físicas cuando estén disponibles los dispositivos.
> 4. Configurar staging y probar FCM únicamente con autorización; SMTP continúa congelado.
>
> ---
>
# Life Track — Estado maestro del proyecto y plan integral

**Fecha de actualización:** 2026-12-04  
**Repositorio:** https://github.com/Pipex2110/track-life  
**Rama de trabajo:** `import/0.32.19-dev-integrated`  
**Versión de código importada:** `0.32.19-dev`  
**VersionCode:** `339`  
**VersionName:** `0.32.19-dev`  
**Estado global:** desarrollo activo; NO listo para producción ni para publicación oficial.

> Este documento es el registro maestro de continuidad. Distingue hechos comprobados, trabajo realizado, validaciones pendientes, riesgos y decisiones de producto. Una tarea no se considera terminada por estar programada en CI: debe existir evidencia de ejecución satisfactoria.

---

## 1. Reglas de trabajo y protección del repositorio

1. Todo el trabajo técnico actual se realiza en `import/0.32.19-dev-integrated`.
2. La rama `main` debe permanecer intacta. No modificarla ni fusionar cambios sin autorización explícita del propietario.
3. El PR #3 continúa como propuesta de integración; no fusionarlo hasta completar auditoría, CI y criterios de aceptación.
4. No publicar APK oficial, versión etiquetada ni release de producción antes de completar los controles de este documento.
5. Nunca declarar una prueba, compilación, despliegue o integración como exitosa sin evidencia verificable (GitHub Actions, logs, artefactos o pruebas reproducibles).
6. No subir secretos, tokens, contraseñas, claves privadas, archivos `.env`, cuentas de servicio Firebase ni credenciales.
7. Los cambios deben ser pequeños, revisables, documentados y acompañados de pruebas pertinentes.
8. Priorizar corrección y calidad sobre velocidad o incorporación de nuevas funciones.
9. Las decisiones que afectan privacidad, retención o comportamiento de seguimiento deben confirmarse con el propietario; no tomar decisiones silenciosas.
10. Mantener la app en español y respetar la identidad visual aprobada.

## 2. Resumen ejecutivo del estado

### Comprobado en el repositorio / historial disponible

- El código fuente de la versión `0.32.19-dev` se importó a la rama de trabajo.
- La rama de trabajo incluye Android y backend, además de la configuración de CI.
- Se añadió el Gradle Wrapper que faltaba y se fijó Gradle 8.9 con checksum de distribución.
- La CI usa Java 17 y Android SDK 35 para Android; Python 3.12 para backend.
- CI ejecuta compilación de sintaxis Python y pruebas backend.
- CI está configurada para pruebas unitarias Android, Android Lint, APK debug, APK de instrumentación y prueba instrumentada en emulador API 35.
- Las ejecuciones recientes de CI correspondientes al commit `a9492d65c512b89f3b1ecaa4d970cc9210178ec0` informaron backend exitoso y pruebas unitarias Android exitosas.
- En esas mismas ejecuciones, Android Lint estaba todavía en ejecución al momento de esta actualización; por tanto no se puede declarar aprobado.
- La compilación APK, el APK de instrumentación y el smoke test en emulador aún no habían comenzado en esas ejecuciones al momento de la última consulta.
- No se han realizado pruebas en teléfonos físicos.
- Existe una auditoría técnica inicial en `docs/AUDITORIA_TECNICA_0.32.19.md`.

### No demostrado todavía

- Que Lint esté completamente limpio.
- Que el APK debug compile correctamente en el commit actual.
- Que el APK de instrumentación compile.
- Que la prueba instrumentada en emulador pase.
- Que el backend funcione sobre PostgreSQL real con migraciones.
- Que Firebase, FCM, SMTP, Maps y API real estén configurados y probados.
- Que el seguimiento en segundo plano funcione de forma fiable en teléfonos reales.
- Que el comportamiento de batería, permisos, reinicios, pérdida de red y revocación de permisos sea correcto.
- Que la app esté lista para producción, publicación o uso crítico de SOS.

## 3. Repositorio, ramas y Pull Requests

- Repositorio: [Pipex2110/track-life](https://github.com/Pipex2110/track-life)
- Rama activa: `import/0.32.19-dev-integrated`
- PR #3: [Importar código completo 0.32.19-dev y validar CI](https://github.com/Pipex2110/track-life/pull/3)
  - Base: `develop`
  - Head: `import/0.32.19-dev-integrated`
  - Se abrió como WIP/draft.
  - Al crearse se reportaron 128 archivos modificados, +8970/-19.
  - No fusionar hasta cerrar auditoría y validaciones.
- PR #1: draft, base `develop`, head `sync/0.32.16-0.32.19-dev`, documentación.
- PR #2: draft, base `develop`, head `automation/bootstrap-ci`.
- `main`: protegida por regla de trabajo; no modificar ni fusionar sin permiso explícito.

El ZIP de origen se transfirió por Codespaces y se sincronizó su contenido. No se debe versionar el ZIP dentro del repositorio. SHA-256 del ZIP de origen registrado: `9774a558a2c5fde03a89e3e01d706a613c4c18bd279d1c4f380eabc8dc985101`.

## 4. Arquitectura y tecnología identificadas

### Android

- Kotlin.
- Jetpack Compose.
- Room para persistencia local.
- WorkManager para trabajo diferido.
- OkHttp para comunicación HTTP.
- Google Maps Compose.
- Firebase Cloud Messaging.
- minSdk 26.
- compileSdk / targetSdk 35.
- Java/Kotlin bytecode 17.
- Configuración Android Gradle Plugin 8.7.3 y Kotlin 2.0.21, según auditoría inicial.

### Backend

- FastAPI.
- SQLAlchemy.
- PostgreSQL como base prevista para producción.
- Alembic para migraciones.
- Pydantic.
- Argon2 / pwdlib para hashing de contraseñas.
- JWT y refresh sessions.
- Firebase Admin para notificaciones.
- SMTP para correo.

### Infraestructura prevista

- Backend desplegado en una VM separada de Proxmox.
- Aún falta definir/configurar dominio y endpoint HTTPS de producción.
- La publicación final debe usar configuración por entorno y secretos gestionados fuera del repositorio.

## 5. Funcionalidad y decisiones de producto que deben respetarse

### Privacidad y ubicación

- Compartir ubicación siempre es voluntario y explícito.
- Iniciar sesión, abrir la app, elegir un círculo o abrir el mapa NO debe activar seguimiento automáticamente.
- La membresía se crea con `sharing_enabled=false`, según auditoría estática.
- El backend debe rechazar publicaciones si el usuario no habilitó voluntariamente compartir.
- La lectura de ubicaciones de un círculo debe respetar el consentimiento de cada miembro.
- Desactivar compartir debe detener nuevas publicaciones/visibilidad conforme a la regla de producto; falta definir y documentar el tratamiento del historial ya almacenado.
- La retención y eliminación de historial debe ser transparente y verificable.

### Detección de actividad y viajes

Objetivo funcional acordado:
- Detectar viajes y cambios de actividad automáticamente, sin obligar al usuario a iniciar/detener manualmente cada viaje.
- Distinguir caminar, correr y desplazamiento en vehículo (carro, motocicleta y otros).
- Usar Activity Recognition, GPS, sensores, velocidad, desplazamiento y confirmación temporal.
- No confundir caminar rápido con vehículo.
- No cambiar a caminar por una parada corta, semáforo o tráfico.
- Soportar almacenamiento local y sincronización posterior cuando vuelva la conectividad.
- Deben probarse falsos positivos/negativos, cambios bruscos de señal, túneles, tráfico y ahorro de batería.

### Diseño e identidad

- Interfaz en español.
- Estética oscura con morado y acento naranja.
- Mascota aprobada: gato real del propietario, negro y blanco, conservando sus marcas, ojos verdosos, bigotes y patas blancas.
- Expresiones aprobadas: bienvenida, cubriéndose los ojos al escribir contraseña y feliz al iniciar sesión.
- No sustituir por un gato genérico, zorro u otra mascota.

## 6. Historial técnico de cambios y correcciones conocidas

Los siguientes commits constan en el historial de trabajo compartido y deben conservarse al revisar regresiones:

| Commit | Cambio registrado |
|---|---|
| `32b07bfff95afd6091cd411d84afa48a03b064cd` | Correcciones de imports y referencias en MainActivity (AlertRuleEntity, recentSamples, MiniStat modifier). |
| `15e157b543df9d95fcd7b73db979eac0e23b2923` | Intento inicial de corrección de ActivityRecognitionClient; posteriormente se corrigió la implementación. |
| `94af69419df8946823349b348156648e8b7070` | Registro/eliminación de token FCM en LifeTrackApi. |
| `a251ed762ee47bd2477493c2e67e3ef6ffdf0439` | Imports BuildConfig y AccountRepository. |
| `0aca68bd11c28650fa0f87238441ece6d9895346` | Import de AccessTokenClaims. |
| `42b3e9189fad81c4de573e183b1ef80b911c5fa0` | Import de R en AccountScreens. |
| `04e87a368c50b865e36d619631206b16b1f97f9c` | Uso de `ActivityRecognition.getClient(this)`. |
| `e4484debb39e8ff0371208b59a8b712b17a2773d` | Retiro de `setHasSpeed()` en tests porque Android Location JVM no está mockeado. |
| `b4b53fe43c399aaada031a3f10b4db8024cd0f75` | Correcciones de tests/Robolectric/trip. |
| `3aeb1571c73ae1dab9f022ad569c5e39df2ae181` | Primer intento de corrección Lint en TrackingService. |
| `76ffe00cc368b101178f2ecde25f3c41a3de7fda` | Guardas de permiso, documentación y manejo de SecurityException al retirar Activity Transition updates. |
| `db26ee053fd1e67c5b6ba6864d8a09a9294f66c8` | Ajustes Compose en MainActivity para argumentos nombrados de produceState y MarkerState estable. |
| `c817a3e10059a6d01a2cce00c24dbeab43ff1780` | Añadió fragment-ktx 1.8.5; revisar si sigue siendo necesaria y compatible. |
| `a9492d65c512b89f3b1ecaa4d970cc9210178ec0` | Sustituyó produceState problemático por estado remember + LaunchedEffect para cargar ruta remota local-first, preservando cancelación de coroutine. |

### Detalles de la corrección Compose más reciente

En `MainActivity.kt`, la carga de ruta remota se cambió a estado `remember(selectedTrip.id)` y `LaunchedEffect`, evitando el error Lint `ProduceStateDoesNotAssignValue`. Se vuelve a lanzar `CancellationException` y se evita convertir cancelación de coroutine en error de red. Revisar imports no usados, comportamiento cuando cambia el viaje y casos de ruta local vacía/no vacía.

## 7. Configuración de Gradle y CI

- Codespaces tenía Java 25 y Gradle global 9.8.2, mientras CI utiliza Java 17.
- Se generó `gradle-wrapper.jar` usando Gradle 8.9, distribución bin.
- El wrapper se fijó a Gradle 8.9.
- SHA-256 fijado para la distribución Gradle 8.9: `d725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab`.
- Commit del wrapper: `f750e957a3f62301ffb8fe4d5039897a0ce4b2f3`.
- CI instala Android platform-tools, Android 35 y build-tools 35.0.0.
- CI ejecuta backend y Android por separado.
- CI sube resultados backend, APKs y reportes Android aun cuando una tarea posterior falle, si existen archivos.

### Pipeline actual configurado

Backend:
1. Checkout.
2. Python 3.12.
3. Instalar `backend/requirements-dev.txt`.
4. `python -m compileall -q app alembic tests`.
5. `pytest -q --junitxml=../backend-test-results.xml`.
6. Subir XML de resultados.

Android:
1. Checkout.
2. Java Temurin 17.
3. Instalar SDK platform-tools, platforms android-35 y build-tools 35.0.0.
4. Configurar Gradle y validar wrapper.
5. `./gradlew :app:testDebugUnitTest --no-daemon --stacktrace`.
6. `./gradlew :app:lintDebug --no-daemon --stacktrace`.
7. `./gradlew :app:assembleDebug --no-daemon --stacktrace`.
8. `./gradlew :app:assembleDebugAndroidTest --no-daemon --stacktrace`.
9. Emulador API 35, perfil Pixel 2, ejecuta `:app:connectedDebugAndroidTest`.
10. Sube APK debug, APK AndroidTest y reportes.

## 8. Estado de pruebas conocido a la hora de esta actualización

### Backend

- Una ejecución anterior reportó 60 pruebas exitosas con un shim temporal pwdlib.
- Ejecuciones CI posteriores reportaron 58 pruebas exitosas con Python 3.12 y SQLite en memoria.
- Las dos ejecuciones más recientes consultadas para commit `a9492d65c512b89f3b1ecaa4d970cc9210178ec0` tenían el job backend en estado `success`.
- La suite actual de CI usa SQLite; esto NO demuestra compatibilidad PostgreSQL, migraciones reales, SMTP o FCM real.
- Hubo una advertencia deprecada Starlette/AnyIO en una ejecución anterior; revisar y eliminarla cuando se aborde mantenimiento de dependencias.

### Android

- Una ejecución anterior reportó 45/45 pruebas unitarias exitosas.
- En una ejecución previa, Lint falló por `TrackingService.kt` MissingPermission en retirada de Activity updates/transitions.
- Después de correcciones, una ejecución falló con un único error Lint: `MainActivity.kt:275 ProduceStateDoesNotAssignValue`.
- El commit `a9492d6` reemplazó ese patrón.
- En las dos ejecuciones más recientes consultadas (run IDs `47397262493` y `47397274008`), el job Android terminó unit tests con éxito y estaba ejecutando `Android lint`.
- En el momento de la consulta, `Build debug APK`, `Build instrumentation test APK` y `Run instrumentation smoke test on Android emulator` seguían pendientes.
- Por lo tanto, Lint, APK, instrumentación y emulador quedan **PENDIENTES DE RESULTADO**; no declarar aprobados.

### Dispositivos físicos

No se ha realizado prueba física. Dispositivos disponibles cuando el propietario tenga acceso:
- Huawei P20 Pro — Android 10.
- Redmi 13X — Android 14.
- Redmi Note 13 Pro+ 5G — Android 16 (versión reportada por el propietario).

## 9. Auditoría técnica: hallazgos abiertos

Los hallazgos proceden de `docs/AUDITORIA_TECNICA_0.32.19.md`. Deben revalidarse contra el HEAD antes de cambiar código.

### H-01 — Rate limiting y WebSocket locales al proceso (ALTO para despliegue multiinstancia)

- `backend/app/ratelimit.py` mantiene contadores en memoria.
- `LiveHub` en `backend/app/main.py` mantiene conexiones WebSocket en memoria.
- Con múltiples workers/réplicas los límites pueden fragmentarse y los eventos no se propagan a conexiones de otros procesos.
- Mitigación temporal: un solo proceso/instancia y documentar la restricción.
- Solución antes de escalar: rate limit compartido (p. ej. Redis) y pub/sub/broker para eventos.
- Probar límites de autenticación y distribución de eventos entre instancias.

### H-02 — Configuración real de producción (BLOQUEANTE)

- URL API predeterminada detectada: `https://api.example.invalid`.
- Google Maps key placeholder: `REPLACE_WITH_GOOGLE_MAPS_KEY`.
- IDs/configuración Firebase pueden quedar vacíos si no se suministran propiedades Gradle.
- Configurar endpoint HTTPS real, Maps key restringida por package/SHA y Firebase por entorno.
- No incluir secretos de Firebase Admin o credenciales privadas en APK ni Git.
- Añadir validación de configuración de release para fallar explícitamente ante placeholders.
- Confirmar conectividad real con backend.

### H-03 — Backup de datos sensibles locales (ALTO, decisión de privacidad pendiente)

- Manifiesto detectado con `allowBackup=true`.
- Reglas excluyen `sharedpref/lifetrack_secure_session.xml`, pero la base Room `lifetrack.db` podría incluir ubicación/rutas.
- Decidir explícitamente si se permite backup/transferencia del historial local.
- Si privacidad por defecto: excluir base de datos en backup y device-transfer.
- Si se conserva: documentar consentimiento, cifrado, retención y restauración.
- Probar reglas reales en Android 10/14/16 y flujos de backup/transferencia.
- No modificar sin decisión del propietario.

### H-04 — Backend sin pruebas reales PostgreSQL/servicios externos (MEDIO)

- Fixture actual usa `DATABASE_URL=sqlite://`.
- Tests desactivan rate limiting y mantenimiento.
- Faltan integración PostgreSQL, migraciones desde base vacía y versión anterior, pruebas SMTP/FCM y pruebas de concurrencia.
- Añadir servicio PostgreSQL a CI y ejecutar Alembic upgrade/downgrade donde corresponda.
- Añadir tests de contrato con mocks para SMTP y Firebase; planificar prueba real en entorno aislado.

### H-05 — Retención y privacidad de historial (MEDIO, decisión de producto pendiente)

- Desactivar compartir revoca visibilidad/publicación nueva según auditoría, pero no elimina historial previo.
- Retención configurable con valor predeterminado reportado de 90 días.
- Definir claramente efecto de desactivar compartir, historial propio, datos de miembros, exportación y borrado de cuenta.
- Validar job de purga en PostgreSQL.
- Documentar consentimiento y política de privacidad comprensible.

### Otros aspectos que deben auditarse

- Gestión de refresh tokens, rotación, revocación, expiración y reutilización.
- JWT: algoritmo permitido, issuer/audience si aplican, expiración y secretos.
- Hashing de contraseñas y política de fuerza/brute force.
- Rate limit de login/registro/reset.
- Validación de autorización por propietario, miembro y círculo en cada endpoint.
- Aislamiento entre círculos/usuarios (IDOR/BOLA).
- WebSocket: autorización, tickets, expiración, replay, límites y desconexión.
- SOS: entrega, confirmación, reintentos, cancelación, historial y falsas alarmas; no tratar como servicio crítico hasta probarlo.
- FCM: token lifecycle, tokens inválidos, privacidad del payload.
- Logs: no incluir tokens, contraseñas ni coordenadas innecesarias.
- TLS, CORS, headers, configuración de proxy y secretos.
- Dependencias vulnerables, licencias y actualizaciones.
- Room: cifrado/retención/migraciones y manejo de datos corruptos.
- Seguridad de backups y exportaciones.
- Permisos Android, foreground service types, notificación persistente y restricciones por versión.
- Revocación de permisos durante seguimiento y comportamiento tras reinicio.
- Borrado de cuenta y derecho de eliminación en backend y dispositivos.

## 10. Plan integral pendiente, en orden de prioridad

### P0 — Cerrar CI Android actual

1. Consultar runs `47397262493` y `47397274008` hasta estado terminal.
2. Confirmar resultado exacto de Android Lint.
3. Si falla, abrir logs y reportes, corregir el primer error real y repetir; no ocultar errores mediante supresiones globales.
4. Revisar los warnings restantes por categoría y severidad; corregir causas reales, justificar únicamente excepciones inevitables.
5. Confirmar que no quedaron imports muertos ni dependencias agregadas innecesariamente.
6. Esperar a que continúe la secuencia de APK debug, APK de instrumentación y emulador.
7. Descargar/revisar reportes XML/HTML y artefactos; verificar existencia, tamaño y SHA cuando sea posible.
8. Registrar commit exacto, run ID, fecha, resultado y evidencia en este documento.

### P1 — Calidad de compilación y pruebas Android

9. Ejecutar build limpio y reproducible con wrapper, Java 17 y SDK 35.
10. Revisar warnings de Kotlin, Gradle, AGP y dependencias.
11. Validar configuración debug/release, minificación, recursos, manifiesto y permisos.
12. Revisar el grafo de dependencias y eliminar dependencias innecesarias; confirmar necesidad de fragment-ktx 1.8.5.
13. Ampliar tests unitarios de repositorios, casos de error, estados vacíos y reintentos.
14. Añadir pruebas de ViewModel/Compose donde aporten cobertura.
15. Añadir tests para cambio de viaje, carga local/remota de ruta, cancelación de coroutine y pérdida de conectividad.
16. Revisar migraciones Room y compatibilidad con bases existentes.
17. Revisar WorkManager: constraints, reintentos, idempotencia y ejecución tras reinicio.
18. Confirmar que los tests no dependen de estado global o del orden de ejecución.

### P2 — Instrumentación y comportamiento Android

19. Mantener smoke test de emulador API 35 y ampliar cobertura de flujos principales.
20. Probar registro, login, logout, recuperación/cambio de contraseña y sesión expirada.
21. Probar crear/unirse/salir de círculos, invitaciones y roles.
22. Probar compartir ubicación OFF por defecto y activación voluntaria.
23. Probar revocación de compartir y permisos mientras el servicio está activo.
24. Probar mapas, estados sin ubicación, permisos denegados y errores de red.
25. Probar viajes, rutas, historial y sincronización.
26. Probar notificaciones y navegación desde notificación.
27. Probar accesibilidad, escalado de texto, contraste, rotación y estados de carga/error.
28. Verificar consumo de batería y CPU en escenarios prolongados.

### P3 — Seguridad y privacidad Android

29. Resolver decisión H-03 sobre backup de Room.
30. Revisar almacenamiento seguro de tokens y claves.
31. Confirmar que datos sensibles no se escriben en logs.
32. Revisar permisos mínimos, permisos en tiempo de ejecución y justificación visible al usuario.
33. Revisar foreground service y restricciones de Android 10, 14 y 16.
34. Revisar exposición de Activities/Services/Receivers y configuración exported.
35. Revisar network security config y prohibir cleartext en producción.
36. Revisar deep links, intents, PendingIntent y componentes IPC.
37. Revisar captura de pantalla/recents para pantallas sensibles si procede.
38. Definir retención, exportación y eliminación local.
39. Validar reglas backup/device transfer según decisión aprobada.

### P4 — Backend y base de datos

40. Ejecutar tests actuales y registrar recuento exacto.
41. Añadir PostgreSQL como servicio de CI.
42. Probar Alembic desde base vacía.
43. Probar actualización desde esquema/versiones previas.
44. Verificar índices, constraints, foreign keys y cascadas.
45. Probar concurrencia, transacciones y rollback.
46. Probar rate limiting en entorno realista.
47. Resolver H-01 con Redis/broker antes de múltiples workers; hasta entonces documentar y hacer cumplir despliegue single-process.
48. Añadir pruebas de aislamiento multiusuario/multicírculo.
49. Revisar autorización de todos los endpoints.
50. Añadir tests de expiración/revocación de JWT y refresh tokens.
51. Revisar WebSocket tickets, replay, expiración y eventos.
52. Probar SMTP con servidor de pruebas.
53. Probar Firebase Admin/FCM en proyecto aislado.
54. Revisar retención/purga y H-05.
55. Revisar paginación, límites de payload, validación y manejo de errores.
56. Revisar observabilidad sin filtrar información sensible.

### P5 — Configuración e infraestructura de producción

57. Definir dominio y DNS.
58. Preparar VM Proxmox, sistema operativo actualizado y hardening.
59. Configurar HTTPS/TLS y renovación automática de certificados.
60. Configurar PostgreSQL con usuario de mínimo privilegio, backups y restauración probada.
61. Configurar variables/secretos fuera del repositorio.
62. Configurar URL real de API y validación anti-placeholder.
63. Configurar Firebase Android y Admin con credenciales seguras.
64. Configurar Maps key restringida por app/firma.
65. Definir proxy inverso, firewall, puertos y límites.
66. Definir despliegue reproducible, rollback y migraciones.
67. Definir monitoreo, alertas, logs y métricas.
68. Documentar recuperación ante desastre y rotación de secretos.
69. Ejecutar pruebas de carga moderadas y límites de recursos.
70. Confirmar que la arquitectura soporta el número esperado de usuarios y conexiones.

### P6 — Funcionalidad completa y pruebas de producto

71. Auditar todos los flujos de autenticación y cuenta.
72. Auditar círculos, miembros, invitaciones y permisos.
73. Auditar compartir ubicación, visibilidad y privacidad.
74. Auditar detección de actividad: caminar, correr, vehículo y transiciones.
75. Auditar detección automática de viajes y segmentación de rutas.
76. Auditar GPS: precisión, frecuencia, filtros, saltos y señal perdida.
77. Auditar sincronización offline-first, conflictos y deduplicación.
78. Auditar mapas y actualización de miembros en vivo.
79. Auditar notificaciones FCM.
80. Auditar SOS extremo a extremo antes de cualquier afirmación de fiabilidad crítica.
81. Auditar historial, exportación y borrado.
82. Auditar accesibilidad, localización y experiencia en español.
83. Validar mascota y recursos gráficos aprobados en todas las pantallas aplicables.

### P7 — Pruebas físicas obligatorias

84. Huawei P20 Pro Android 10: permisos, ubicación en segundo plano, batería, reinicio, red y notificaciones.
85. Redmi 13X Android 14: permisos, foreground service, restricciones de batería y notificaciones.
86. Redmi Note 13 Pro+ Android 16: compatibilidad, permisos y ejecución en segundo plano.
87. Repetir pruebas con ubicación compartida OFF/ON y revocación.
88. Probar pérdida y recuperación de conectividad.
89. Probar trayectos reales a pie, corriendo y en vehículo, incluyendo tráfico y paradas.
90. Registrar modelo, versión Android, pasos, resultado, logs y defectos.
91. No declarar validación física mientras el propietario no disponga de los teléfonos y se ejecuten estas pruebas.

### P8 — Preparación de release

92. Cerrar todos los P0/P1 y bloqueantes de seguridad/privacidad.
93. Confirmar build release reproducible.
94. Configurar firma segura; no subir keystore ni contraseñas.
95. Verificar applicationId, versionCode/versionName, permisos y configuración de producción.
96. Generar SBOM/inventario de dependencias si es viable.
97. Revisar licencias y avisos legales.
98. Completar política de privacidad, términos y divulgaciones de permisos.
99. Preparar notas de versión y changelog.
100. Generar APK/AAB firmado solo después de aprobación.
101. Instalar y probar artefacto release, no solo debug.
102. Publicar release y artefactos con checksums y trazabilidad.
103. Fusionar PR únicamente con autorización explícita y todos los gates aprobados.

## 11. Criterios mínimos para considerar lista la aplicación

No se considera lista hasta cumplir todos:
- CI verde en el commit candidato.
- Lint sin errores y warnings revisados.
- Unit tests e instrumentación aprobados.
- APK/AAB release construido y probado.
- PostgreSQL y migraciones verificados.
- Configuración real HTTPS, Firebase y Maps probada.
- Auditoría de autorización, sesiones, tokens, privacidad y backup cerrada.
- Política de retención y borrado aprobada.
- Seguimiento voluntario probado en Android 10/14/16.
- Detección de actividad y viajes validada con trayectos reales.
- Sincronización offline y notificaciones probadas.
- SOS probado en condiciones controladas, sin prometer uso crítico antes de evidencias.
- Firma, secretos, documentación y release revisados.

## 12. Guía para retomar con IA local desde casa

Al comenzar la sesión local:
1. Abrir el repositorio correcto y cambiar a `import/0.32.19-dev-integrated`.
2. Ejecutar `git status` y confirmar que no hay cambios inesperados.
3. Consultar el HEAD remoto y actualizar la rama sin sobrescribir cambios locales.
4. Leer este documento y `docs/AUDITORIA_TECNICA_0.32.19.md`.
5. Consultar las últimas ejecuciones de GitHub Actions del HEAD antes de tocar código.
6. Descargar y revisar reportes Lint/test de la ejecución más reciente.
7. Continuar desde P0; no saltar a nuevas funciones mientras existan errores de CI.
8. Antes de cada modificación: identificar causa, impacto, prueba de regresión y riesgo.
9. Ejecutar tareas localmente con el wrapper del repositorio y Java 17, no con una versión global incompatible.
10. Crear commits pequeños y descriptivos; push solo a la rama de trabajo.
11. No exponer secretos a la IA local, ni añadir `.env`, keystore o credenciales al contexto.
12. Tras cada push, esperar CI, leer logs y actualizar este documento con el resultado real.

Comandos iniciales orientativos:

```bash
git fetch origin
git switch import/0.32.19-dev-integrated
git status --short
git pull --ff-only origin import/0.32.19-dev-integrated
git log -10 --oneline --decorate
java -version
./gradlew --version
```

Si el entorno local usa Java distinto de 17, seleccionar Java 17 para reproducir CI antes de ejecutar Gradle. No ejecutar comandos destructivos ni `git reset --hard` sin revisar previamente los cambios locales.

## 13. Enlaces operativos

- Repositorio: https://github.com/Pipex2110/track-life
- Rama de trabajo: https://github.com/Pipex2110/track-life/tree/import/0.32.19-dev-integrated
- PR #3: https://github.com/Pipex2110/track-life/pull/3
- Auditoría técnica inicial: [docs/AUDITORIA_TECNICA_0.32.19.md](AUDITORIA_TECNICA_0.32.19.md)
- CI: https://github.com/Pipex2110/track-life/actions

---

## 14. Registro de actualización y próxima acción inmediata

**Último HEAD conocido al redactar este documento:** `a9492d65c512b89f3b1ecaa4d970cc9210178ec0`.

**Ejecuciones CI consultadas:**
- Run `47397262493` (push): backend success; Android unit tests success; Android Lint in progress; APK/instrumentation/emulator pending.
- Run `47397274008` (pull_request): backend success; Android unit tests success; Android Lint in progress; APK/instrumentation/emulator pending.

**Próxima acción obligatoria:** consultar ambas ejecuciones hasta estado final, capturar errores/warnings de Lint, corregirlos y dejar que CI continúe hasta APK e instrumentación. Después actualizar este documento con el run ID y la evidencia final. No declarar verde ni generar release basándose en estados intermedios.

**Límite de esta actualización:** documento de continuidad basado en commits, configuración, resultados de CI y auditoría que estaban disponibles en la consulta. Los hallazgos históricos deben revalidarse contra el código actual antes de implementar cambios. No representa certificación de seguridad ni aceptación de producción.


---
## 15. Actualización de CI — 2026-12-04 (consulta posterior)

Este apartado es más reciente y prevalece sobre los estados provisionales descritos en las secciones 2, 8, 10 y 14 cuando exista contradicción. Se consultaron directamente los runs y los jobs de GitHub Actions.

### Commits y ejecuciones

Commit de código evaluado: a9492d65c512b89f3b1ecaa4d970cc9210178ec0.

- Run push 47397262493: terminó como cancelled.
- Run pull_request 47397274008: terminó como cancelled.

Commit documental evaluado: ab9739cf9418296a41f2acea776a54ccb1f83437.

- [Run push 47398835098](https://github.com/Pipex2110/track-life/actions/runs/47398835098): failure.
- [Run pull_request 47398846629](https://github.com/Pipex2110/track-life/actions/runs/47398846629): failure.

Los dos runs del commit documental reportan los mismos resultados:

| Componente/paso | Resultado observado |
|---|---|
| Backend: instalación, compileall y pytest | Correcto |
| Android: configuración Java/SDK/Gradle Wrapper | Correcto |
| Android: pruebas unitarias | Correcto |
| Android: Lint | Correcto |
| Android: build APK debug | Correcto |
| Android: build APK instrumentación | Correcto |
| Android: smoke test instrumentado en emulador | Fallido por arranque del emulador |
| Subida de artefactos Android | Correcto |

### Diagnóstico exacto del bloqueo del emulador

El log del job Android 145271548743 del run 47398835098 muestra repetidamente:
- adb: device 'emulator-5554' not found.
- Timeout waiting for emulator to boot.
- El paso de terminación tampoco pudo conectar al puerto TCP 5554.

El fallo corresponde a la inicialización/disponibilidad del emulador en el runner de CI. No hay evidencia de que el test instrumentado haya llegado a ejecutarse dentro de Android; no se debe clasificar como fallo funcional de una pantalla o flujo de la app. Tampoco se debe marcar como prueba instrumentada aprobada.

### Artefactos generados y subidos

En run 47398835098:
- Artefacto lifetrack-android-debug, ID 15877506593, contiene dos archivos: APK debug y APK de AndroidTest. [Ver artefacto](https://github.com/Pipex2110/track-life/actions/runs/47398835098/artifacts/15877506593).
- Artefacto android-test-reports, ID 15877476671, contiene reportes de pruebas y Lint. [Ver reportes](https://github.com/Pipex2110/track-life/actions/runs/47398835098/artifacts/15877476671).

Los artefactos se generaron y subieron correctamente. Esto no equivale a validar la instalación/ejecución de la app en dispositivo.

### Estado real consolidado

- Backend compileall + pytest: APROBADO en CI.
- Android unit tests: APROBADO en CI.
- Android Lint: APROBADO en CI.
- APK debug: CONSTRUIDO.
- APK de instrumentación: CONSTRUIDO.
- Instrumentación en emulador: BLOQUEADA/FALLIDA por emulador no disponible; test funcional no verificado.
- Pruebas en teléfonos físicos Android 10/14/16: PENDIENTES.
- CI global: ROJO, porque el job Android termina en fallo por el smoke test del emulador.

### Próximas acciones P0 actualizadas

1. Corregir la inicialización del emulador en el workflow: revisar configuración de KVM/virtualización, imagen/API/ABI, opciones de arranque y compatibilidad del runner/acción utilizada.
2. Añadir diagnóstico explícito antes de los tests: listar AVDs, adb devices -l, estado del proceso/emulador y logs de arranque; asegurar que el serial esperado coincide con el que crea la acción.
3. Evitar reintentos ciegos o tiempos de espera sin diagnóstico; capturar logs útiles y terminar de forma determinista.
4. Reejecutar CI y confirmar que el emulador queda en estado device y que :app:connectedDebugAndroidTest realmente ejecuta los tests.
5. Revisar XML de instrumentación para confirmar número de tests ejecutados y resultados, no solo que el APK se compiló.
6. Registrar en este documento el nuevo commit, run ID, resultado de cada job y artefactos.
7. Mantener main intacta y no fusionar PR #3 hasta que CI esté verde y se hayan completado las demás puertas de calidad.

## 16. Política permanente de documentación de cambios importantes

A partir de la instrucción explícita del propietario del proyecto, se establece como regla operativa:

- Documentar en GitHub cada cambio de arquitectura, funcionalidad relevante, corrección crítica/importante, cambio de seguridad/privacidad, dependencia significativa, modificación de CI/CD, decisión de producto, migración, release o artefacto importante.
- Mantener este documento maestro como índice y estado vigente; usar documentos específicos en docs/ para auditorías, planes de prueba, decisiones, changelog y procedimientos cuando el detalle lo amerite.
- Cada entrada debe incluir: fecha, rama, commit, motivo, descripción del cambio, áreas afectadas, pruebas ejecutadas, resultados verificables, enlaces a CI/artefactos y riesgos o tareas pendientes.
- Los cambios pequeños y rutinarios pueden quedar descritos en el mensaje del commit/PR; los cambios de importancia requieren documentación persistente en el repositorio.
- No afirmar que algo está documentado/subido hasta verificar el archivo y el commit en GitHub.
- Actualizar la documentación en el mismo PR/serie de commits del cambio siempre que sea viable; si el cambio altera resultados de CI, actualizar el estado maestro después de obtener los resultados.


---

## 17. Reorganización documental y expediente de versión — 2026-12-04

**Rama:** `import/0.32.19-dev-integrated`  
**Alcance:** documentación, navegación y presentación de versiones.  
**Referencia visual/documental:** `github/spec-kit`, exclusivamente para organización documental y presentación de releases. No se copió código, plantillas ejecutables, comandos, dependencias ni procesos de implementación.  
**Código funcional:** no modificado en esta actualización.

### Estructura añadida

- `docs/README.md`: portal e índice documental.
- `docs/ROADMAP.md`: prioridades P0–P8 con criterios de salida.
- `docs/ARQUITECTURA.md`: componentes, responsabilidades, flujos y límites conocidos.
- `docs/SEGURIDAD_PRIVACIDAD.md`: controles registrados, riesgos y gates de producción.
- `docs/DECISIONES.md`: decisiones vigentes de producto/arquitectura y registro futuro.
- `design/README.md`: dirección visual aprobada y registro de decisiones UX.
- `releases/README.md`: política de versionado documental y publicación.
- `releases/0.32.19-dev/README.md`: expediente de la versión y evidencia CI disponible.
- Actualizados `README.md`, `CHANGELOG.md` y `docs/PRUEBAS.md` para reflejar el estado vigente.

### Estado de validación conservado

- Backend compileall y pytest: aprobados en los runs documentados.
- Android unit tests: aprobados en los runs documentados.
- Android Lint: aprobado en los runs documentados.
- APK debug y AndroidTest: construidos.
- Smoke test instrumentado: fallido/bloqueado por emulador no disponible; pruebas instrumentadas no verificadas.
- CI global: roja en los runs documentados.
- PostgreSQL real, Firebase/FCM, SMTP y pruebas físicas: pendientes.

Runs de evidencia:
- https://github.com/Pipex2110/track-life/actions/runs/47398835098
- https://github.com/Pipex2110/track-life/actions/runs/47398846629

### Decisiones y límites

- Se mantiene la rama de integración; no se modifica `main` ni se fusiona PR.
- La reorganización es documental y no cambia el comportamiento de la app.
- No se crea una GitHub Release ni se publica APK/AAB oficial.
- La nueva estructura no reemplaza los documentos históricos ni certifica los hallazgos; los riesgos deben revalidarse al modificar el código.
- Los siguientes trabajos técnicos siguen priorizados en P0 del roadmap: resolver el emulador y obtener ejecución instrumentada verificable.

### Regla de mantenimiento

Cada versión futura debe tener expediente en `releases/`; cada cambio visual significativo debe quedar en `design/`; cada decisión técnica relevante debe quedar en `docs/DECISIONES.md`; el estado maestro debe enlazar la evidencia y mantener el estado real de CI.


---

## 14. Aprobación del Roadmap Maestro 1.1 y estado CI — 2026-12-04

### Decisiones de alcance aprobadas
El propietario aprobó expresamente el Roadmap Maestro Life Track 1.1:
- **Revisión visual:** completa; auditar todas las pantallas, flujos y estados, mejorando o rediseñando lo necesario sin perder la identidad aprobada.
- **Alcance funcional:** completo; completar y perfeccionar todas las funcionalidades previstas.
- **Distribución:** ambas; APK firmado para distribución directa y AAB para Google Play.

La versión íntegra y los criterios por fase están en [Roadmap Maestro 1.1](ROADMAP.md). La aprobación del plan no significa que las fases estén implementadas ni que el producto esté aprobado para producción.

### CI — run 47407688428
- [GitHub Actions run 47407688428](https://github.com/Pipex2110/track-life/actions/runs/47407688428)
- Rama: `import/0.32.19-dev-integrated`.
- Commit probado: `e0771e4bea2dba06aba673bb72bb5f463caa1534`.
- Estado global: **SUCCESS**.
- Android: **SUCCESS** — unit tests, Lint, APK debug, APK AndroidTest, diagnóstico/habilitación KVM y smoke test instrumentado en emulador API 35 completados.
- Backend: **SUCCESS** — instalación, compileall y pytest completados.

Esta ejecución demuestra que el emulador pudo arrancar y que el paso instrumentado terminó correctamente. No sustituye la revisión detallada de reportes, PostgreSQL/servicios externos ni pruebas físicas; tampoco certifica producción.

### Validaciones pendientes
- Revisar XML y conteo exacto de pruebas instrumentadas.
- PostgreSQL real, migraciones, concurrencia, Firebase/FCM y SMTP.
- Pruebas físicas Android 10, 14 y 16.
- Seguridad, privacidad, backups, retención y configuración real de API/Maps/Firebase.
- Infraestructura y validación de APK/AAB de producción.

### Protección del repositorio
La documentación se actualiza únicamente en `import/0.32.19-dev-integrated`. `main` permanece sin cambios; PR #3 no se fusiona; no se crea GitHub Release ni se publica APK/AAB oficial.


---

## 18. Política incremental y corrección del bloqueo Robolectric — 2026-12-04

**Política permanente aprobada:** ejecutar pruebas según el alcance del cambio; no repetir suites aprobadas sin motivo técnico; suite completa antes de una candidata y gates completos antes de publicar. La matriz y reglas detalladas están en docs/PRUEBAS.md, sección 7.

### Evidencia de la incidencia
- CI run https://github.com/Pipex2110/track-life/actions/runs/47411479747, commit 36fd4cb30c695c8358c0b6a712441ceeda1d0e7e.
- Backend: SUCCESS; se conserva evidencia y no se repite por una incidencia limitada a Android.
- Android unit tests: FAILED por HTTP 429 al descargar el artefacto runtime de Robolectric desde repo1.maven.org.
- 27 fallos de tests comparten el mismo error de descarga; no se clasifican como 27 defectos funcionales.
- Lint, builds APK y smoke instrumentado fueron SKIPPED tras el fallo unitario.
- CI run https://github.com/Pipex2110/track-life/actions/runs/47407697275 mantiene evidencia previa de 45/45 Android unit, 5/5 instrumentadas, 58 backend, Lint y builds aprobados en su commit.

### Mitigación implementada
Se configura Robolectric para descargar sus artefactos runtime desde el mirror GCS público de Maven Central mediante las propiedades oficiales de Robolectric. No se cambian tests, expectativas, versiones ni cobertura.

**Estado:** cambio de configuración realizado; CI posterior aún pendiente. No declarar corregido hasta observar una descarga y ejecución exitosas en CI.

### Regla de ejecución para esta incidencia
Validar el job Android afectado en el nuevo commit. El job backend no necesita repetirse por un cambio exclusivo de configuración Android; sin embargo, si el workflow completo se dispara por el evento push/PR, registrar su resultado sin confundirlo con una necesidad técnica de repetir backend. Lint, APK y pruebas instrumentadas deben ejecutarse después de que las unitarias pasen.

No se modifica main, no se fusiona PR #3 y no se publica release.


---

## 19. Cierre de estabilización automatizada — CI #79 (2026-12-04)

**Run:** [47412765483](https://github.com/Pipex2110/track-life/actions/runs/47412765483)  
**Commit probado:** `0c25d7865e3396b24d68fbbad19c4e3b420f4877`  
**Rama:** `import/0.32.19-dev-integrated`  
**Resultado global:** **SUCCESS**. Los jobs Android y backend finalizaron con `success`.

### Evidencia confirmada
- Backend: instalación de dependencias, `compileall` y `pytest` completados satisfactoriamente.
- Android unit tests: SUCCESS.
- Android Lint: SUCCESS.
- `:app:assembleDebug`: SUCCESS; APK debug construido.
- `:app:assembleDebugAndroidTest`: SUCCESS; APK instrumentado construido.
- KVM/diagnóstico y arranque del emulador: SUCCESS.
- Smoke test instrumentado mediante `:app:connectedDebugAndroidTest` en emulador API 35: SUCCESS.
- Ambos jobs terminaron correctamente; el run global concluyó `completed / success`.

**Incidencia Robolectric:** la mitigación de repositorio alternativo queda validada por esta ejecución: las pruebas unitarias Android pasaron en el commit indicado. No se modificaron tests, aserciones ni versiones para conseguirlo.

### Estado del roadmap
- **Fase 0 — Estabilización y calidad de compilación: APROBADA para el alcance automatizado de CI #79 y el commit probado.**
- No equivale a completar fases 1–12 ni a certificar producción.
- La auditoría integral de arquitectura/código y seguridad/privacidad continúa pendiente.
- PostgreSQL real, migraciones reales, FCM, SMTP, pruebas físicas, backups, rendimiento e infraestructura siguen pendientes/no verificados según sus respectivas matrices.

Los registros anteriores que indicaban CI pendiente o emulador bloqueado describen el estado histórico de sus commits; quedan superados para la validación automatizada actual por CI #79, sin borrar ese historial.

No se modificó `main`, no se fusionó PR #3 y no se publicó release ni APK/AAB oficial.

 
---

## 20. Remediaciones de configuración y privacidad — 2026-12-04

**Rama:** `import/0.32.19-dev-integrated`.

- **H-02 — MITIGADO EN CÓDIGO:** se retiraron los endpoints/keys placeholder de la configuración release. Los builds release requieren URL HTTPS real, Maps API key restringida y configuración Firebase cliente completa; de lo contrario, la tarea de validación falla antes de empaquetar. Debug conserva endpoint de emulador configurable. Los valores reales siguen pendientes de provisionamiento externo.
- **H-03 — CAMBIO IMPLEMENTADO; VALIDACIÓN PENDIENTE:** Android Auto Backup y device transfer excluyen la base Room completa y las preferencias de sesión. El historial local no se restaura automáticamente. La prueba de build/recursos está pendiente.
- Guía añadida: [Configuración por entorno](CONFIGURACION_ENTORNOS.md).
- No se incluyeron secretos ni valores de infraestructura inventados.
- H-01 (estado compartido para multiinstancia), H-04 (PostgreSQL/servicios externos) y H-05 (política completa de retención/borrado) siguen abiertos.
- No se modificó `main`, no se fusionó PR #3 y no se generó release oficial.

**Validación:** cambios de Gradle/XML pendientes de CI sobre el commit que los contiene. No declarar H-02/H-03 cerrados hasta revisar el resultado automatizado y, para backup, una prueba real de comportamiento en dispositivo.

---

## 21. Validación automatizada del guard de Release — 2026-12-04

Se incorpora al workflow de CI un job dedicado para probar la protección de configuración Release en dos rutas: rechazo por configuración ausente y aceptación con valores sintéticos completos. Se ejecuta `:app:preReleaseBuild` para verificar también la dependencia del guard, sin generar paquetes ni usar secretos reales.

**Estado inicial de esta mejora:** workflow y documentación actualizados; resultado CI pendiente. H-02 permanece **MITIGADO EN CÓDIGO / VALIDACIÓN ESPECÍFICA PENDIENTE** hasta que el job nuevo termine correctamente. Los endpoints y credenciales reales de producción siguen pendientes de provisionamiento.


---

## 21. Evidencia CI #106 y estado de remediaciones — 2026-12-04

**Ejecución:** [GitHub Actions #106 / run 47417265627](https://github.com/Pipex2110/track-life/actions/runs/47417265627)  
**Commit probado:** `cc2486e7bb8e18ddaed2cc93324f50ddafe58521`  
**Rama:** `import/0.32.19-dev-integrated`  
**Resultado:** `completed / success`; los tres jobs (Android, backend y Release configuration guard) finalizaron correctamente.

### Evidencia

- Backend: instalación de dependencias, `compileall` y `pytest` correctos.
- Android: pruebas unitarias, Lint, build APK debug, build APK AndroidTest, KVM y smoke test instrumentado en emulador API 35 correctos.
- Guard Release negativo: rechazó la configuración incompleta por ausencia de `LIFETRACK_API_URL`, como se esperaba.
- Guard Release positivo: aceptó valores sintéticos completos.
- No se obtuvo un conteo de tests verificable para este run; no se atribuyen conteos de otras ejecuciones.
- Los valores sintéticos no son credenciales ni configuración real. No se ha demostrado conectividad con staging/producción ni se generó un paquete Release firmado.

### Estado de H-02 y H-03

- **H-02:** mitigado en código y guard automatizado validado. Continúa pendiente la configuración real de API, Maps y Firebase y una validación de staging segura.
- **H-03:** reglas de Android Backup/device transfer excluyen la base Room y la sesión. El build y los controles Android de CI pasan; falta la prueba física de backup/restore/transferencia. El historial Room local no se restaura automáticamente por Android Backup; la sincronización autorizada con backend es independiente.

### Siguiente prioridad técnica

1. **H-01:** hacer explícita y verificable la restricción de una instancia/proceso para el backend mientras rate limiter y WebSocket dependan de memoria local. No habilitar workers múltiples ni réplicas hasta implementar y probar almacenamiento/pub-sub compartidos.
2. **H-04:** incorporar PostgreSQL real a CI, ejecutar migraciones Alembic desde una base vacía y validar la suite de integración.
3. **H-05:** inspeccionar la tarea de purga/retención, validar el plazo configurable y probar la semántica de revocación, exportación y eliminación.
4. Completar pruebas físicas y configuración real de staging cuando existan los recursos necesarios.

No se fusionó PR #3, no se modificó `main`, no se publicó release ni APK/AAB oficial. La app continúa **NO LISTA PARA PRODUCCIÓN**.


---

## 22. Mitigación operativa H-01 — pendiente de CI

Se reforzó el camino de despliegue Docker documentado:
- Uvicorn queda fijado explícitamente en un worker (`--workers 1`) en `backend/Dockerfile`.
- El servicio API de `docker-compose.yml` utiliza un nombre de contenedor fijo (`lifetrack-api`) para impedir el escalado del servicio mediante `docker compose --scale`.
- CI incorpora un guard estático que verifica ambas restricciones.

**Estado:** cambio implementado; CI pendiente de confirmar. H-01 no se cierra como arquitectura distribuida: el rate limiter y LiveHub siguen siendo locales al proceso. No habilitar múltiples workers ni réplicas. El guard no cubre despliegues manuales, otros orquestadores ni instancias conectadas a bases de datos distintas.

La solución distribuida requerirá rate limiting compartido y broker/pub-sub para WebSocket, además de pruebas multiinstancia antes de habilitar escalado.


---

## 23. Cierre de validación automatizada CI #131 — 2026-12-04

**Ejecución:** [GitHub Actions CI #131 / run 47420541778](https://github.com/Pipex2110/track-life/actions/runs/47420541778)  
**Commit probado:** `9b24ca93f2eda62d7136e792cf6ff370224bfdf8`  
**Resultado global:** `completed / success`; 4/4 jobs aprobados.

### Evidencia por área

- **Backend SQLite:** 58 passed, 1 warning; compileall y guard de despliegue H-01 aprobados.
- **PostgreSQL 16.16:** Alembic ejecutó desde una base vacía hasta `0005_sos_delivery_claim_lease`; se verificaron 14 tablas ORM, restricciones únicas requeridas y una transacción; suite backend: 58 passed, 1 warning.
- **Android:** unit tests, Lint, build debug APK, build APK de instrumentación y smoke test instrumentado en emulador API 35 aprobados.
- **Release guard:** ruta negativa y positiva con valores sintéticos aprobadas.

### Estado de hallazgos

- **H-01:** mitigación operativa validada por guard CI: un worker y Compose no escalable por `--scale`. Continúa abierto hasta implementar estado compartido para rate limiting y broker/pub-sub; el guard no cubre despliegues externos/manuales.
- **H-02:** guard Release probado, pero los valores positivos son sintéticos; falta staging real.
- **H-03:** exclusiones de Room/sesión implementadas y build validado; falta prueba física de backup/restore/device transfer.
- **H-04:** PostgreSQL real, migraciones Alembic y las 58 pruebas backend aprobadas sobre PostgreSQL; se considera **parcialmente cerrado**. SMTP/FCM y concurrencia quedan pendientes.
- **H-05:** sigue abierto y es la siguiente prioridad: purga/retención, revocación de sharing, exportación y borrado de cuenta.

**Conclusión:** validación automatizada CI #131 finalizada correctamente. Esto no equivale a aceptación integral, pruebas físicas ni autorización de producción. La app sigue **NO LISTA PARA PRODUCCIÓN**.

No se fusionó PR #3, no se modificó `main`, no se publicó release ni APK/AAB oficial.



## Actualización — 2026-12-04: CI #133 y decisión H-05

- CI #133, run https://github.com/Pipex2110/track-life/actions/runs/47422452301: **COMPLETED / SUCCESS, 4/4 jobs aprobados** (backend, Android, guard Release y PostgreSQL + Alembic).
- H-05: el propietario aprobó la **opción A** para los viajes: eliminar después de 90 días los puntos GPS detallados y las coordenadas de inicio/fin, conservando distancia, duración, velocidad media y máxima. El viaje permanece en el historial sin mapa detallado.
- Estado H-05: **política aprobada; implementación pendiente**. La auditoría confirmó que la purga backend actual no incluye TripRoutePoint ni sanea coordenadas de TripSummary. Debe auditarse Room y la sincronización offline antes de implementar.
- SOS con coordenadas queda como categoría separada pendiente de decisión/auditoría; no se amplía automáticamente la decisión de retención de viajes.
- No se modificó main, no se fusionó PR #3 y no se publicó release ni APK/AAB oficial.


## H-05 — avance backend (2026-12-04)

- Política A aprobada: 90 días para GPS detallado; conservar métricas del viaje.
- Backend modificado en `117bd6925eb6e10ccc4a3c846745ede5393c988d` y `569d398ffa5dada48090e0d1daaecc9555b6c8db`: purga de TripRoutePoint, saneamiento de coordenadas TripSummary, rechazo de re-sincronización de ubicaciones/rutas vencidas, resumen antiguo sin coordenadas y exportación de puntos de ruta retenidos.
- Prueba focalizada añadida en `1659e6aec06f9fcabe68355fd6ca2599b23e8b07`.
- CI #144 run `47425265385` estaba QUEUED al documentar. Código aún NO APROBADO por CI.
- Pendiente: Room/outbox Android, pruebas de endpoint/sync y PostgreSQL, exportación completa y política SOS; H-05 permanece ABIERTO.

## H-05 — estado backend tras revisión adicional (2026-12-04)

- Política aprobada: 90 días para GPS detallado; mantener métricas e historial del viaje sin mapa.
- Correcciones implementadas: purga de puntos GPS por timestamp o por antigüedad del viaje padre; saneamiento de coordenadas; filtros de retención en exportación y endpoints de ruta; rechazo de sincronización GPS vencida; aislamiento de la purga por propietario.
- Pruebas añadidas: purga con punto tardío, exportación sin GPS vencido, aislamiento por usuario, rechazo de ubicación antigua, rechazo de ruta/point vencido y viaje histórico sin coordenadas.
- Commits: 87770fc6d828c8ddf9bb570a5677721bc14c3471, 83479d650dbf5c10cd2f617dc7ac37f2252315e8, 5b93056dbe85eb0b3f7c0702ab442779db6c779f, 5cc0a7d405c305430231cf7e0fd8bc96ca542df6, 52903d9fa4e3c17cb25e21120b7060b505acdc71.
- CI: #152/#153 aprobaron backend SQLite y PostgreSQL/Alembic sobre el arreglo de fixtures anterior, no esta segunda ronda. CI #158 quedó interrumpida tras un commit posterior. El HEAD actual carece de CI completa confirmada.
- Estado: H-05 backend IMPLEMENTADO / VALIDACIÓN PENDIENTE. No declarar cerrado.
- Bloqueo para siguiente subbloque: no comenzar Room/outbox Android hasta obtener backend SQLite y PostgreSQL verdes en el HEAD actual.
- Pendiente posterior: Room/outbox, worker periódico con tracking detenido, bloqueo de reenvíos vencidos, auditoría SOS, política in-app y pruebas físicas.

PR #3 sigue abierto y draft; main no se modifica, el PR no se fusiona y no se publica APK/AAB ni release oficial.

### CI #160 — resultado y corrección de pruebas (2026-12-04)

- CI #160 / run 47426137962: guard Release SUCCESS; compileall y migraciones/verificador PostgreSQL SUCCESS; backend SQLite y PostgreSQL fallaron por dos defectos en fixtures de pruebas, no por error de la lógica productiva.
- Primer fallo: el test consultaba un viaje por client_trip_id sin filtrar user_id, y el caso de aislamiento había creado correctamente el mismo ID para dos propietarios. Corregido con consulta owner-scoped.
- Segundo fallo: el fixture de exportación ponía el timestamp “reciente” a 1 ms del corte; se amplió el margen a dos días para eliminar la condición de carrera temporal.
- Commit correctivo: 5c552aeb3f6ff6be16c0dac8691014dd2755a004.
- Estado actual: **validación pendiente** hasta obtener una CI verde sobre este commit o un descendiente que contenga exactamente el mismo código.

### HEAD final de corrección backend H-05

- Ajuste SQL explícito de correlación de subconsulta para purga segura y portable: commit 1974393835c91a62e3c431ca2610ddeebea29c96.
- Este es el HEAD que debe validarse; las pruebas corregidas están en el commit anterior 5c552aeb3f6ff6be16c0dac8691014dd2755a004.
- No se considera aprobado hasta CI backend SQLite y PostgreSQL SUCCESS en este HEAD o un descendiente idéntico en código.

### Seguimiento CI #183

- Android: SUCCESS.
- Release configuration guard: SUCCESS.
- Backend SQLite: FAILURE, 61 passed / 1 failed.
- PostgreSQL/Alembic: FAILURE, mismo test de privacidad.
- Causa: aserción de test no filtraba por propietario al comprobar la eliminación del viaje antiguo; el punto del segundo usuario debía permanecer y era contado por la aserción.
- Corregido en 6c3dd15e59746b9f775c7ad11ff002d89325deed. No se modificó código productivo.
- CI del commit correctivo pendiente; H-05 sigue abierto.

### Infraestructura CI — protección de evidencia

- Detectado que CI #185/#191 se cancelaban durante instalación de dependencias debido a la política de concurrencia.
- Ajustado .github/workflows/ci.yml para agrupar por workflow + PR/ref + SHA y no cancelar ejecuciones en curso.
- Commit: 8163fc4a0c8590a209eb287d1b3ddf7a78be2141.
- Validación de la nueva política CI pendiente.

## H-05 — actualización Android (2026-12-04)

- CI #199, run [47428109592](https://github.com/Pipex2110/track-life/actions/runs/47428109592), terminó SUCCESS con 4/4 jobs: Android, backend SQLite, PostgreSQL + Alembic y Release configuration guard. Validó el HEAD anterior a los cambios Android descritos a continuación.
- Backend H-05: validado por SQLite y PostgreSQL en CI #199.
- Android H-05: implementación añadida, todavía pendiente de CI. Room elimina muestras GPS vencidas a 90 días, mantiene viajes y métricas, sanea coordenadas, limpia la outbox PENDING/FAILED, preserva SOS y bloquea reenvíos GPS vencidos antes de cada sync.
- WorkManager programa limpieza local cada 24 horas sin depender de TrackingService activo ni sesión. La primera programación ocurre al inicializar la programación periódica desde la app.
- Añadidas pruebas Robolectric para política y una prueba Room en memoria para conservación de estadísticas y SOS.
- Política in-app actualizada a 90 días. SOS permanece fuera del alcance de esta decisión.
- No repetir backend tests aprobados por CI #199 para este cambio Android-only. Ejecutar Android unit tests, Lint, builds debug/instrumentation y smoke instrumentado en el nuevo commit.
- Estado: H-05 BACKEND VALIDADO / ANDROID IMPLEMENTADO, VALIDACIÓN PENDIENTE / H-05 GLOBAL ABIERTO.


## H-05 — cierre en rama de integración (2026-12-04)

- **Estado:** CERRADO EN CÓDIGO Y VALIDACIÓN AUTOMATIZADA.
- Política A aprobada: GPS detallado y coordenadas de inicio/fin se eliminan al superar 90 días; se conservan estadísticas y viajes históricos sin mapa.
- Backend y Android alineados a 90 días. La configuración backend impide plazos distintos o retención indefinida; producción requiere mantenimiento periódico habilitado.
- Outbox offline PENDING/FAILED se limpia y se vuelve a sanear justo antes del envío. El backend rechaza GPS vencido para impedir su reintroducción.
- Exportación, consultas de ruta, aislamiento entre propietarios y borrado de cuenta cubiertos por pruebas.
- SOS queda fuera de la retención GPS; las pruebas verifican que no se purga por esa política, se exporta y se elimina al borrar la cuenta.
- CI #240: SUCCESS 4/4. CI #249: SUCCESS 4/4 en el commit con la implementación/configuración final. CI #252 revalidó backend SQLite y PostgreSQL (64 passed cada uno) y los tests Android/Lint en el commit que amplió las pruebas SOS y borrado.
- Evidencia detallada: [Auditoría técnica](AUDITORIA_TECNICA_0.32.19.md) y [Plan de pruebas](PRUEBAS.md).
- PR #3 sigue draft, no fusionado. No se modificó `main` ni se publicó release.

Este cierre solo aplica a H-05. No declara Life Track listo para producción ni sustituye pruebas físicas, staging, Firebase/FCM o SMTP reales.



## H-04 — protección de workers SOS obsoletos (2026-12-04)

- **Implementado en rama de integración; CI pendiente.**
- Migración nueva: `0006_sos_delivery_claim_token`.
- Se añadió un token UUID de fencing por reclamación. La escritura final del worker exige que el token siga vigente; ACK y resolución/cancelación lo invalidan.
- Pruebas nuevas: worker obsoleto después de takeover y concurrencia PostgreSQL con dos sesiones independientes.
- Semántica FCM documentada como at-least-once; no se afirma entrega exactly-once.
- Próxima evidencia requerida: compileall, backend SQLite, Alembic desde base vacía y backend PostgreSQL. Después continuar con las pruebas controladas de SMTP/FCM reales sin credenciales productivas.
- **H-04 permanece ABIERTO** hasta revisar resultados CI y completar la validación de proveedores externos.


## H-04 — actualización de auditoría y validación (2026-12-04)

**Estado actual: VALIDADO EN CI PARA POSTGRESQL/ALEMBIC Y CONCURRENCIA; ABIERTO POR PROVEEDORES EXTERNOS.**

HEAD de código validado: `2f7b4ab0140c821f08f096b6865923a6b05a8f2b`.

### Evidencia

- CI push #296: [run 47441912841](https://github.com/Pipex2110/track-life/actions/runs/47441912841).
- CI pull request #297: [run 47441921781](https://github.com/Pipex2110/track-life/actions/runs/47441921781).
- En ambos runs: backend SQLite SUCCESS (72 passed, 4 skipped, 1 warning), PostgreSQL + Alembic SUCCESS (76 passed, 1 warning), Release guard SUCCESS.
- PostgreSQL 16 aplicó migraciones desde base vacía hasta `0006_sos_delivery_claim_token`; verificador confirmó 14 tablas, constraints únicos, columnas `claimed_at`/`claim_token`, índice de fencing y transacción.
- El workflow ejecutó downgrade a `0005`, confirmó que desaparecieron la columna y el índice `claim_token`, volvió a aplicar `upgrade head` y verificó el esquema final.
- Las pruebas específicas PostgreSQL cubren takeover de lease real, worker obsoleto, no duplicación durante lease activa, ACK y resolución concurrentes durante el envío y protección de efectos secundarios FCM.
- Se detectó y corrigió un caso de recuperación heredada: filas `processing` con `claimed_at IS NULL` ahora se consideran recuperables. Se añadieron casos parametrizados para lease vencida y timestamp ausente.

### Correcciones principales

- `backend/scripts/verify_postgres.py`: actualizado al head Alembic `0006`, validando tipo, nulabilidad e índice de fencing.
- `backend/alembic/versions/0006_sos_delivery_claim_token.py`: upgrade/downgrade tolerantes a columna/índice ya existentes o ausentes.
- `.github/workflows/ci.yml`: verificación de ida y vuelta de la migración, incluida la ausencia del índice tras downgrade.
- `backend/app/main.py`: recuperación de filas `processing` con lease vencida o timestamp NULL.
- `backend/tests/test_circle_and_sos_api.py`: pruebas de takeover real, ACK/resolución en vuelo, protección de tokens inválidos y recuperación de filas heredadas.

### Pendientes explícitos

1. SMTP real en servidor/cuenta de pruebas aislada.
2. FCM real en proyecto Firebase de staging con credenciales de servicio de pruebas.
3. Revisar y registrar el resultado final del job Android de los runs #296/#297; no atribuir SUCCESS mientras siga ejecutándose.
4. Registrar nueva evidencia después de las pruebas de proveedores externos.

Los tests de adaptadores SMTP/FCM existentes usan mocks y validan contratos, errores y lotes; no constituyen evidencia de entrega real. No se utilizaron secretos de producción. La advertencia AnyIO/Starlette se mantiene visible como deuda de dependencia, no como fallo funcional.

H-04 no habilita despliegue multiworker ni cambia la restricción operativa H-01. PR #3 sigue draft y sin fusionar; `main` no se modificó y no se publicó release.


## H-04 — preparación de proveedores externos (2026-12-04)

- Se preparó un probe manual con doble confirmación para SMTP y FCM, restringido a `ENVIRONMENT=staging`; no se ejecuta en CI.
- SMTP requiere destinatario allowlisted y STARTTLS. FCM requiere token individual de staging y coincidencia de `project_id` del service account; el mensaje de prueba omite `event_id` para evitar ACK SOS.
- Runbook: `docs/PRUEBAS_PROVEEDORES_EXTERNOS_H04.md`.
- Script: `backend/scripts/test_notification_providers.py`.
- Variables de ejemplo: `backend/.env.example`.
- No se ejecutó ningún envío real ni se incorporaron secretos.
- Pendiente de provisionamiento: cuenta/bandeja SMTP staging, Firebase staging, service account y dispositivo/token Android staging. H-04 sigue ABIERTO hasta evidencia de recepción y visualización.


---

## Actualización de continuidad — 2026-12-04 (HEAD a880b6c)

Esta sección prevalece sobre las notas históricas anteriores cuando exista contradicción. Las notas previas se conservan como historial, no como estado vigente.

### Estado verificado del repositorio
- Rama de trabajo: `import/0.32.19-dev-integrated`.
- HEAD verificado: `a880b6cdd979454a5f47e55b5a1930844eaa468e`.
- PR #3: abierto, draft, base `develop`, sin fusionar.
- Rama por defecto: `main`; no se modificó.
- CI #316 push (run `47444191818`) y CI #317 pull_request (run `47444200032`): SUCCESS, 4/4 jobs cada uno, sobre el mismo HEAD.

### Validación CI vigente
- Backend SQLite: job SUCCESS; compileall y pytest.
- PostgreSQL 16 + Alembic: job SUCCESS; migraciones desde base limpia, verificación de esquema/revisión, downgrade/re-upgrade de migración SOS y suite backend PostgreSQL.
- Android: job SUCCESS; Gradle Wrapper, unit tests, Lint, APK debug, APK AndroidTest y smoke instrumentado en emulador.
- Release configuration guard: escenarios negativo y positivo SUCCESS con valores sintéticos.
- Java CI: 17.
- Gradle Wrapper: 8.9, distribución `bin`, checksum SHA-256 fijado en `gradle-wrapper.properties`.
- Esta evidencia valida CI; no demuestra que una sesión interactiva de Codespaces tenga Java 17 seleccionado ni reemplaza pruebas en dispositivos físicos.

### H-05
- H-05 permanece CERRADO en la rama de integración conforme a la evidencia CI registrada en esta documentación y en `docs/PRUEBAS.md`.
- No repetir suites aprobadas sin cambio relacionado o incidencia concreta.

### H-04 — estado ajustado a la decisión del propietario
- PostgreSQL/Alembic y concurrencia/fencing SOS: validados en CI.
- Adaptadores SMTP/FCM con mocks: validados como pruebas de contrato.
- **SMTP real: CONGELADO por decisión del propietario (2026-12-04).** No contratar/configurar servidor, no crear cuenta de proveedor y no ejecutar envíos. El código, probe y runbook se conservan para una eventual reactivación. SMTP no debe presentarse como validado.
- FCM real: pendiente de staging y autorización expresa de envío.
- H-04 queda parcialmente validado; no se debe bloquear el avance ordinario del roadmap por SMTP mientras siga congelado. FCM real permanece como validación externa diferida.
- La advertencia de deprecación AnyIO/Starlette observada en pruebas backend permanece como deuda no bloqueante, sin ocultarla.

### Próxima prioridad técnica
1. Revisar H-01: mantener explícita y comprobable la restricción de un único proceso/instancia del backend mientras rate limiting y WebSocket sigan siendo locales a memoria.
2. Revisar configuración de Codespaces (Java 17 y wrapper 8.9) separadamente de CI; no afirmar que está validada hasta ejecutar `java -version` y `./gradlew --version` en una sesión real de Codespaces.
3. Continuar auditoría H-02/H-03 y pruebas físicas solo donde siga pendiente evidencia concreta.
4. Mantener PR #3 draft y `main` intacta. No fusionar ni publicar release sin autorización explícita.


## Revisión H-01 y entorno de desarrollo — 2026-12-04

### H-01 — resultado de inspección estática
- Confirmado: `backend/app/ratelimit.py` mantiene contadores en memoria por proceso.
- Confirmado: `LiveHub` en `backend/app/main.py` mantiene sockets WebSocket en memoria por proceso.
- Mitigación presente en `backend/Dockerfile`: arranque explícito de Uvicorn con `--workers 1`; comentario prohíbe aumentar workers hasta incorporar rate limiting y broker compartidos.
- Mitigación presente en `docker-compose.yml`: `container_name: lifetrack-api` evita escalar el servicio API con `docker compose --scale api=N`.
- CI contiene el job `Enforce single-process API deployment guard`, que comprueba esas dos declaraciones.
- Conclusión: H-01 está **MITIGADO OPERATIVAMENTE para el camino Docker Compose documentado**, no resuelto como arquitectura distribuida. No habilitar workers múltiples, réplicas ni despliegues manuales alternativos. El guard basado en comprobaciones de texto no demuestra que cualquier plataforma externa respete la restricción.
- No se recomienda incorporar Redis/pub-sub en este bloque sin necesidad real de escalar; mantener la restricción explícita es la opción de menor riesgo/coste ahora.

### Gradle / Codespaces — resultado de inspección
- CI valida Java 17 y Gradle Wrapper 8.9 con checksum fijado; los jobs Android y Release guard completaron correctamente en CI #316/#317.
- No se encontró configuración versionada `.devcontainer/devcontainer.json` ni `devcontainer.json` en las rutas revisadas.
- No hay evidencia de ejecución de `java -version` ni `./gradlew --version` dentro de una sesión interactiva de Codespaces. Por tanto, Codespaces queda **PENDIENTE DE VERIFICACIÓN EN ENTORNO**, no es un fallo confirmado.
- Próxima acción cuando se disponga de sesión Codespaces: ejecutar `java -version`, `./gradlew --version` y `./gradlew :app:tasks --all`; comparar con Java 17/Gradle 8.9 de CI. No cambiar configuración global ni instalar toolchains a ciegas.



## Revisión estática H-02 / H-03 — 2026-12-04

### H-02 — configuración de release
- `app/build.gradle.kts` exige URL HTTPS real, Maps API key no placeholder y los cuatro valores cliente Firebase para variantes release.
- La tarea `validateReleaseConfiguration` se conecta a `preReleaseBuild`; configuración incompleta debe bloquear empaquetado release.
- CI #316/#317 ejecutó el guard negativo y positivo con valores sintéticos: demuestra el comportamiento fail-closed, no que exista infraestructura real.
- Estado: **MITIGADO EN CÓDIGO / CONFIGURACIÓN REAL PENDIENTE**. Antes de candidato de publicación se requiere endpoint HTTPS, Maps key restringida y Firebase cliente por entorno; verificar conectividad en staging. No poner secretos en Git ni APK.

### H-03 — Android Backup / transferencia
- El manifiesto conserva `allowBackup=true`, pero referencia `backup_rules.xml` y `data_extraction_rules.xml`.
- Las reglas excluyen la base de datos Room completa y `lifetrack_secure_session.xml` tanto para backup como para transferencia/device-to-device.
- La configuración está implementada y Android CI pasa; no existe evidencia aquí de prueba física de backup/restore o migración entre dispositivos Android 10/14/16.
- Estado: **REGLAS IMPLEMENTADAS / VALIDACIÓN FÍSICA PENDIENTE**. No afirmar que la prueba de comportamiento real está aprobada. Antes de publicación, ejecutar un ciclo controlado de backup/transferencia y comprobar que el historial local y la sesión no se restauran automáticamente.

### Decisión de avance
No se encontraron razones para repetir H-05 ni las suites H-04 ya aprobadas. La siguiente validación que requiere intervención del entorno es Codespaces (Java 17 + Gradle 8.9); las pruebas físicas H-03 se reservan para cuando haya dispositivos disponibles. H-01 continúa mitigado operativamente y no se debe escalar a múltiples workers.

## Estado actualizado — 2026-12-10
- CI #681: SUCCESS 4/4 sobre f6d3c8f95dfbd9e152430479881f9b9f34638224. Android unit tests, Lint, Room schema, debug/instrumentation APK y smoke test emulador aprobados; backend SQLite/PostgreSQL/Alembic y release guards aprobados.
- Corrección de sincronización de rutas con start_time_ms añadida a la outbox Android y cubierta por prueba unitaria.
- Auditoría de exportación personal encontró omisión de coordenadas SOS. Se añadió latitude y longitude a la exportación y prueba de regresión. CI de esta corrección queda pendiente.
- La política SOS no se ha cambiado; no se aplica automáticamente la retención GPS de 90 días a SOS.
- No hay release oficial; PR #3 permanece Draft y main sin cambios.
