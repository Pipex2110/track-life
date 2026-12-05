# Auditoría SEC-13 — Aislamiento local entre cuentas

**Fecha:** 2026-12-05  
**Rama inspeccionada:** `import/0.32.19-dev-integrated`  
**Commit inspeccionado:** `dde0b3d610a4311459270df4250c95d963d97694`  
**Estado:** HALLAZGO ABIERTO — bloqueante para permitir cambio de cuenta o uso multiusuario en un mismo dispositivo.

## 1. Resumen ejecutivo

La base Room se construye con un único nombre fijo (`lifetrack.db`) y no recibe la identidad de la cuenta. Los DAO de viajes, muestras GPS, alertas e historial de alertas y lugares frecuentes consultan tablas globales. La outbox sí contiene `accountId`, pero ese aislamiento parcial no protege el resto de los datos locales.

Además, `ActivityStateStore` utiliza un único DataStore (`lifetrack_state`) para actividad, seguimiento y viaje activo. Por tanto, proteger solo `TripEntity` y `LocationSample` no resolvería el aislamiento completo.

**No se modificó el esquema ni se migraron datos en esta auditoría.** La migración requiere una política explícita para los registros preexistentes cuyo propietario no se puede demostrar. No se debe asignar automáticamente el historial antiguo a la primera cuenta que inicie sesión ni borrarlo.

## 2. Inventario comprobado

| Recurso | Estado actual | Riesgo |
|---|---|---|
| Archivo Room | `LifeTrackDatabase.NAME = "lifetrack.db"` fijo | Todas las cuentas comparten archivo y tablas |
| `location_samples` / `LocationSample` | Sin `accountId`; consultas globales por timestamp y tripId | Exposición de ubicaciones y rutas de otra cuenta |
| `trips` / `TripEntity` | Sin `accountId`; consultas globales por estado, fecha y clientTripId | Historial y estadísticas cruzadas |
| `alert_rules` | Sin `accountId`; DAO global | Configuración de alertas cruzada |
| `alert_history` | Sin `accountId`; DAO global | Historial de actividad cruzado |
| `frequent_places` | Sin `accountId`; DAO global | Lugares y geocercas cruzados |
| `sync_operations` | Tiene `accountId` desde la migración 5→6 | Aislamiento parcial; filas legacy sin propietario siguen siendo un caso especial |
| DataStore `lifetrack_state` | Global; guarda actividad, tracking y activeTripId | Estado de una cuenta puede afectar a otra |
| `SessionStore` | Sesión protegida y compare-and-set incorporado en SEC-12 | Reduce carreras de credenciales, no particiona datos locales |

### Puntos de acceso confirmados

- `MainActivity` crea la base mediante `LifeTrackDatabase.create(this)` y consume viajes, muestras, alertas, historial y lugares guardados.
- `TrackingService` crea la misma base fija y lee/escribe viajes, muestras, alertas y estado de seguimiento.
- `OutboxSyncWorker` abre la base fija; filtra la outbox por cuenta y ejecuta mantenimiento de retención.
- `LocalRetentionWorker` abre la base fija incluso sin sesión y aplica retención GPS e historial de alertas.
- `TripSyncRepository` reconcilia viajes remotos contra las tablas globales. Su guard de sesión evita algunas respuestas tardías, pero no crea aislamiento persistente por cuenta.

## 3. Por qué no se debe aplicar una corrección parcial

- Añadir `accountId` solo a viajes y GPS dejaría alertas, lugares y estado de seguimiento compartidos.
- Cambiar únicamente el nombre del archivo Room sin revisar todos los workers puede hacer que un worker abra una base distinta de la usada por la interfaz o el servicio.
- La retención de 90 días debe continuar aplicándose incluso cuando no hay sesión iniciada; una base por cuenta exige que el mantenimiento pueda enumerar de forma segura las bases locales sin mezclar sus datos.
- Los IDs locales autogenerados y las referencias `tripId` requieren conservar su coherencia al migrar muestras y viajes.
- Las operaciones offline pendientes deben permanecer vinculadas a su cuenta y no pueden enviarse bajo otra sesión.
- Una respuesta remota tardía no debe insertar viajes en el almacén de otra cuenta.

## 4. Diseño requerido antes de implementar

La solución debe cubrir, como mínimo:

1. Un contexto de datos local resuelto a partir de un `accountId` autenticado y validado; nunca usar correo, nombre visible ni token completo como nombre de archivo.
2. Un único proveedor/fábrica de base de datos por cuenta, con identificador de archivo no reversible (hash estable de un identificador canónico) y ciclo de vida controlado.
3. Partición coherente de viajes, muestras GPS, alertas, historial, lugares frecuentes, estado de actividad/viaje y toda caché derivada de datos personales.
4. Workers que capturen la cuenta al programarse o ejecutarse, comprueben que sigue siendo la misma antes de leer/escribir y no dependan de la cuenta que esté activa dinámicamente.
5. Mantenimiento de retención de 90 días que cubra todas las bases locales pertinentes, sin mostrar ni sincronizar datos entre cuentas.
6. Aislamiento de caché, flujos Compose, navegación, mapa, agregados, exportación y reconciliación.
7. Cierre de bases y cancelación de trabajos ligados a la cuenta al cerrar sesión/cambiar de cuenta, sin cancelar procesos de mantenimiento que deban continuar.
8. Pruebas de migración Room desde cada versión soportada, incluidas bases con viajes activos, muestras vinculadas, outbox pendiente, alertas y lugares guardados.

### Estrategia de datos legacy

Los registros actuales no contienen una prueba fiable de qué cuenta los creó. La migración debe conservarlos sin atribuirlos silenciosamente a una cuenta. La opción conservadora a evaluar es mantener el almacén legacy separado y no visible para las cuentas nuevas hasta que exista un flujo de recuperación/importación explícito. Cualquier decisión sobre acceso, exportación o eliminación de ese almacén debe quedar documentada y aprobada antes de implementarse.

## 5. Matriz mínima de aceptación

- [ ] Cuenta A crea viajes, GPS, alertas, historial y lugares.
- [ ] Cerrar sesión de A y entrar con B no muestra ni agrega ningún dato de A.
- [ ] B crea datos; salir y volver a A restaura únicamente los datos de A.
- [ ] Ciclo A→B→A conserva integridad de IDs, viajes activos, muestras y estadísticas.
- [ ] Respuesta de red iniciada por A que llega después del cambio a B no escribe en el almacén de B.
- [ ] Workers de A no usan credenciales ni base de B.
- [ ] Outbox de A permanece asociada a A y nunca se transmite como B.
- [ ] La retención elimina coordenadas vencidas según la política de 90 días sin borrar estadísticas históricas.
- [ ] La migración legacy preserva datos y no los atribuye a una cuenta sin autorización.
- [ ] Pruebas instrumentadas verifican las migraciones reales de Room y el aislamiento en Android.

## 6. Estado y siguiente paso

**SEC-13 permanece ABIERTO.** No habilitar cambio de cuenta ni multiusuario local como comportamiento aprobado hasta cumplir la matriz anterior.

Siguiente trabajo: cerrar el inventario de todos los consumidores de Room/DataStore y workers; definir el proveedor de contexto de cuenta y el plan de legacy; implementar el aislamiento en un cambio coordinado; ejecutar pruebas unitarias, instrumentadas y de migración pertinentes; revisar retención y ciclo de vida; actualizar auditoría, roadmap y changelog con el SHA y los resultados reales.

Esta auditoría no certifica que SEC-12 esté completamente validado: el CI Android del commit inspeccionado aún estaba en ejecución al redactarla.
## 7. Ampliación del inventario — revisión de consumidores

Revisión adicional del código en el HEAD documental `a083c125f688dbfe5d60ca8e6e2cd5a9d80ae3c7` (el código Android no cambió en los commits documentales posteriores):

- `AccountRepository.withDb` abre y cierra `LifeTrackDatabase.create(appContext)` global. Las operaciones de cola se filtran por accountId, pero las tablas de viajes, GPS, alertas y lugares permanecen compartidas.
- `AccountRepository.deleteAccount` elimina las operaciones de outbox de la cuenta eliminada, pero explícitamente conserva los viajes locales. Sin una política de propiedad, esos viajes quedan en el almacén global y pueden reaparecer en una sesión posterior.
- El consentimiento de compartir se cachea en SharedPreferences globales `lifetrack_sharing` mediante `sharing_enabled_any`. El valor se calcula desde círculos de la cuenta activa, por lo que debe tener namespace por cuenta y ser invalidado de forma segura al cambiar identidad.
- `MainActivity` abre Room y DataStore globales durante `onCreate`, observa viajes, muestras, estadísticas y tracking, y mantiene esos valores en estado Compose. Un cambio de sesión requiere cancelar/reiniciar collectors y limpiar estado de pantalla antes de mostrar datos de otra cuenta.
- `TrackingService` abre Room y DataStore globales en `onCreate`; mantiene cachés en memoria de reglas, historial reciente, última muestra, actividad y estado de viaje. El guard SEC-12 detiene el servicio ante cambio de sujeto, pero el almacenamiento compartido sigue existiendo.
- `ActivityRecognitionReceiver` mantiene `ActivityCache.activities` como singleton de proceso. Debe limpiarse y vincularse al ciclo de vida de tracking/cuenta; no debe alimentar el servicio de una sesión posterior con datos obsoletos.
- `CircleRealtimeClient` mantiene miembros/eventos en StateFlows en memoria. Al cambiar cuenta se debe detener y descartar el cliente anterior y no reutilizar su estado.
- `TripReconciliationWorker` y `OutboxSyncWorker` ya validan identidad/token según SEC-12, pero ambos abren la DB global. El aislamiento de sesión no equivale a aislamiento de almacenamiento.
- `LocalRetentionWorker` abre la DB global sin login y aplica retención. En el diseño por cuenta deberá recorrer almacenes registrados con exclusión mutua y manejo de fallos por base.

### Resultado de esta ampliación

La frontera de cuenta debe incluir cuatro capas, no solo Room:
1. Persistencia (Room y DataStore).
2. Preferencias/cachés persistentes (incluido consentimiento de compartir).
3. Estado efímero en memoria (Compose, ActivityCache, clientes realtime y caches del servicio).
4. Trabajo diferido (WorkManager, outbox, reconciliación y retención).

La implementación deberá probar también logout/eliminación de cuenta, collectors Compose, eventos realtime y cachés de proceso; no basta con verificar consultas SQL.


## 8. Verificación posterior del esquema Room v6 — 2026-12-05

Se recuperó el artefacto `room-schema-snapshots` del run CI [47484445565](https://github.com/Pipex2110/track-life/actions/runs/47484445565) y se inspeccionó el JSON generado por Room Gradle Plugin 2.6.1.

Hallazgos:
- Esquema v6 con identidad `a8a40c49f0495deec892af68b5d60f51`.
- Seis entidades: viajes, muestras GPS, outbox, reglas e historial de alertas y lugares frecuentes.
- Cero claves foráneas declaradas.
- `location_samples.tripId` es nullable y no tiene FK; es una relación lógica que requiere validación de integridad explícita.
- El snapshot generado se incorporó al repositorio en `app/schemas/com.lifetrack.app.data.LifeTrackDatabase/6.json`.

Esta comprobación corrige la suposición de que la relación `tripId` estaba protegida por una FK. No demuestra que las bases históricas tengan datos íntegros ni sustituye fixtures de migración. No se modificaron datos, entidades ni migraciones de producción. SEC-13 permanece abierto.


## 9. Implementación SEC-13 en la rama de integración — 2026-12-05

**Commit de implementación inicial:** `3b5cf52a605ef2ca89a093b1fc46ad431595f1ec`  
**Commit de corrección de nulabilidad:** `b75d5852aa1e9a599e7998273e4437483b8fd486`  
**Commit de pruebas/backup/CI en validación:** `afec8a1b2850cef091861563cd4b6579ed32f327`.

Cambios incorporados:
- Base Room por subject autenticado con nombre derivado de SHA-256; base legacy `lifetrack.db` preservada en cuarentena; el ámbito signed-out utiliza `lifetrack_guest.db` y no ve el historial legacy.
- DataStore namespaced por subject, sin migrar automáticamente las claves legacy.
- MainActivity cambia el ámbito de DB al autenticar/desautenticar y fuerza la detención del servicio anterior.
- TrackingService captura la identidad al crearse; si la sesión cambia, deja de registrar/publicar. La instancia Room es compartida por proceso para evitar que Activity cierre una DB aún usada por Service/Worker.
- AccountRepository usa la DB capturada de la cuenta para SOS/outbox, logout y eliminación; logout descarta solo la cola de la cuenta cerrada.
- Outbox y TripReconciliation usan DB por cuenta; los trabajos one-shot transportan el subject que los programó y se descartan si la sesión cambia antes de ejecutarse.
- LocalRetentionWorker recorre todas las bases existentes sin requerir sesión.
- Caché de consentimiento de compartición y estado de tracking separados por cuenta.
- Backup excluye bases Room, DataStore de estado y SharedPreferences de caché de compartición tanto en cloud backup como device transfer.
- Pruebas Android instrumentadas de aislamiento A/B/legacy, persistencia A→B→A y DataStore.
- Prueba de migración 1–5 hacia v6 con fixtures SQL reconstruidos desde el contrato de migraciones.

**Límites:** no se cambiaron entidades ni versión Room; el esquema productivo continúa en v6. Los fixtures SQL son reconstruidos y no equivalen a JSON Room históricos 1–5. Los snapshots originales no estaban presentes en el historial Git ni en los archivos accesibles. La CI del commit `afec8a1` aún debe validar compilación y ejecución; no se declara SEC-13 cerrado.


## 10. Evidencia CI intermedia — run 47489657227

- Android unit tests, Room schema export, Android Lint, debug build y test APK: SUCCESS.
- Backend, PostgreSQL + Alembic y Release configuration guard: SUCCESS.
- Emulador API 35 arrancó correctamente y ejecutó 12 instrumented tests. 11 pasaron; RoomLegacyMigrationInstrumentedTest y AppLaunchSmokeTest pasaron.
- Única falla: AccountDataIsolationInstrumentedTest comprobó el catálogo databaseList() antes de que Room abriera físicamente las DB (Room abre de forma lazy). No fue una mezcla de datos ni un fallo de migración. Se añadió apertura explícita de las cuatro bases antes de verificar el catálogo; nueva CI pendiente.
- El artefacto android-test-reports conserva XML conectado y HTML de cada clase para que las siguientes auditorías no dependan solo del resumen del job.
