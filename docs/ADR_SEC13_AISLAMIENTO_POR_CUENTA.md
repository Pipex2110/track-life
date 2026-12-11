# ADR SEC-13 — Aislamiento de persistencia local por cuenta

**Fecha:** 2026-12-05  
**Estado:** DECISIÓN DE IMPLEMENTACIÓN APROBADA — legacy permanece aislado; su importación/eliminación requiere decisión separada  
**Rama de referencia:** `import/0.32.19-dev-integrated`  
**Hallazgo relacionado:** [Auditoría SEC-13](AUDITORIA_SEC13_AISLAMIENTO_LOCAL.md)

## 1. Contexto

La versión auditada usa un único archivo Room (`lifetrack.db`) y un DataStore global (`lifetrack_state`). Viajes, muestras GPS, reglas e historial de alertas y lugares frecuentes no tienen propietario. La outbox tiene `accountId`, pero no resuelve el resto de la persistencia. Los workers y el servicio de tracking abren la base global.

Los guards de sesión SEC-12 reducen carreras de credenciales y respuestas tardías, pero no separan datos ya persistidos. Una modificación parcial no es aceptable para un producto que permite cambiar de cuenta en el mismo dispositivo.

## 2. Objetivos y no objetivos

### Objetivos
- Separar completamente los datos privados de cada identidad autenticada.
- Evitar que una operación iniciada por A lea, escriba o transmita datos bajo B.
- Mantener integridad de viajes, puntos GPS, estadísticas, outbox, alertas y lugares.
- Mantener la retención GPS de 90 días incluso sin sesión activa.
- Preservar los datos legacy sin asignarlos ni borrarlos silenciosamente.
- Permitir pruebas deterministas de aislamiento A→B→A y de workers tardíos.

### No objetivos
- No habilitar por sí solo el cambio de cuenta en producción.
- No decidir automáticamente quién es propietario de datos históricos.
- No introducir multiinstancia backend ni modificar la política SOS.
- No eliminar el almacén legacy ni migrarlo a la primera cuenta que inicie sesión.

## 3. Alternativas evaluadas

| Alternativa | Ventajas | Riesgos / costes |
|---|---|---|
| Una DB global con `accountId` en todas las tablas | Un solo archivo y migraciones Room convencionales | Requiere modificar cada entidad, índice, FK, consulta y agregado; un query olvidado filtra datos; el estado y cachés también necesitan partición |
| Una DB Room por cuenta | Límite físico de persistencia; reduce riesgo de consultas sin filtro | Gestión de ciclo de vida, enumeración para retención, migración legacy, workers y número de archivos |
| DB global + esquemas/DAO aislados por repositorio | Menor cambio inicial | El aislamiento depende de disciplina en cada acceso; no recomendado como frontera principal |

## 4. Recomendación técnica provisional

Evaluar una **base Room independiente por cuenta**, abierta exclusivamente mediante un proveedor central de contexto de cuenta. El nombre del archivo debe derivarse de un hash criptográfico estable de un identificador canónico e inmutable del sujeto autenticado (por ejemplo, SHA-256 del subject validado con separación de dominio/versionado). No usar email, nombre visible, ID proporcionado por UI ni token JWT completo.

La recomendación no equivale a autorización para migrar automáticamente los datos legacy. Antes de implementar se debe confirmar la política de acceso/recuperación de ese almacén.

### 4.1 Identidad y proveedor
- La identidad procede de claims verificados del access token/sesión autenticada y se normaliza en un tipo no construible desde texto arbitrario de UI.
- Un `AccountDatabaseProvider` central resuelve y cachea instancias por subject; impide abrir una DB de cuenta con identidad vacía o inválida.
- El proveedor debe serializar apertura/cierre y no cerrar una instancia mientras una operación o transacción la utiliza.
- Debe definirse un límite razonable de instancias abiertas y cierre seguro al abandonar cuentas.
- No incluir tokens ni PII en nombres de archivos, logs, métricas o excepciones.

### 4.2 Esquema e integridad
- Las entidades personales se mantienen juntas en la misma DB de la cuenta: `trips`, `location_samples`, `alert_rules`, `alert_history`, `frequent_places` y `sync_operations`.
- Las relaciones muestra→viaje conservan `tripId`; la migración debe preservar IDs o reconstruirlos mediante un mapa explícito y transaccional.
- Índices únicos y de consulta se validan por DB. El `clientTripId` debe conservar idempotencia dentro de la cuenta.
- Outbox con propietario no se copia a otra cuenta. Filas sin propietario se mantienen en cuarentena y no se envían.
- Evitar duplicar `accountId` dentro de cada tabla si el archivo ya representa la frontera, salvo que una necesidad concreta de integridad/diagnóstico lo justifique.

### 4.3 DataStore y cachés
- Sustituir el DataStore global de actividad/tracking/viaje activo por almacenamiento namespaced por cuenta, con nombre de archivo derivado de la misma función versionada de identidad.
- Separar también preferencias/cachés con información personal: sharing, alertas en memoria, última ubicación, estado del mapa, lugares y agregados.
- Los estados estrictamente globales (por ejemplo, configuración visual no personal) pueden permanecer globales.
- Al cerrar sesión, detener tracking de la cuenta anterior y limpiar estado en memoria antes de exponer la siguiente cuenta.

### 4.4 Workers y servicios
- Cada trabajo que acceda a datos de cuenta debe recibir un identificador de cuenta inmutable en sus input data al programarse.
- En ejecución, valida que la identidad del trabajo coincide con el contexto autenticado permitido; no debe consultar “la cuenta activa actual” para decidir qué DB abrir.
- Los trabajos de A pueden terminar o cancelarse, pero nunca continuar usando la DB ni credenciales de B.
- La retención no depende de una sesión activa: enumera las DB registradas en un índice local controlado, abre cada una de forma aislada, aplica la política y cierra.
- El índice de DB conocidas no contiene PII y debe tolerar archivos eliminados/incompletos.
- Definir coordinación para que retención no compita con cierre, migración o borrado de cuenta.

### 4.5 Migración Room y legacy
- Mantener una migración de esquema explícita y versionada para cada DB nueva.
- Probar cada versión soportada de Room (actualmente esquema 1→6) desde fixtures reales, no solo migración de la última versión.
- La DB global existente se convierte en **legacy separado**. No copiar sus registros a una cuenta por inferencia, correo actual, token actual ni porque sea la primera cuenta iniciada.
- No borrar legacy durante actualización. No cambiar su contenido hasta que exista una política aprobada.
- Diseñar flujo futuro explícito de recuperación/importación, con autenticación, consentimiento, revisión de contenido, posibilidad de cancelar y registro auditable. Si no se implementa ese flujo, legacy permanece inaccesible desde las cuentas y protegido de purga accidental.
- Outbox legacy sin propietario no se transmite. Los datos GPS legacy siguen sujetos a una decisión de retención que no destruya estadísticas ni los asigne a usuarios.
- La migración debe ser reanudable y atómica por unidad; un fallo no puede dejar muestras huérfanas o viajes duplicados.

## 5. Plan de implementación por etapas

1. **Inventario cerrado:** localizar cada llamada a `LifeTrackDatabase.create`, DAO, DataStore, preferencias, cachés, exportación, mapas, workers y servicios.
2. **Contratos:** crear tipos de identidad y proveedor de DB/DataStore; definir inputs inmutables de workers.
3. **Persistencia:** introducir DB por cuenta y migraciones; mantener legacy intacto.
4. **Consumidores:** migrar repositorios, Activity/Compose, TrackingService, notificaciones, workers y exportación.
5. **Retención:** enumerar y procesar todas las DB de cuenta sin depender de login, sin mezclar datos.
6. **Ciclo de vida:** logout/cambio de cuenta, cancelación de trabajos, cierre de DB y recuperación de tracking.
7. **Pruebas:** migración 1→actual y cada salto soportado; A→B→A; workers tardíos; outbox; retención; backup/restore; fallos/reinicio.
8. **Auditoría:** buscar referencias directas a DB global/DataStore global y demostrar que solo quedan en el migrador/legacy explícito.
9. **Habilitación:** no permitir el flujo multiusuario hasta superar criterios de aceptación y revisión de privacidad.

## 6. Matriz obligatoria de pruebas

- A crea viaje activo y puntos GPS; B no los ve; volver a A los recupera.
- A crea alertas, historial y lugares; B obtiene valores independientes.
- Respuesta remota de A que llega después de iniciar B no escribe en B.
- Worker de A con retry/reinicio no adopta credenciales ni DB de B.
- Outbox A solo se transmite con credenciales A; filas legacy sin sujeto quedan bloqueadas.
- Logout durante escritura/transacción no cierra DB prematuramente ni deja escrituras cruzadas.
- Retención procesa todas las cuentas con app signed-out y conserva métricas de viajes.
- Migración desde Room 1, 2, 3, 4, 5 y 6 preserva relaciones e idempotencia.
- Backup/restore no mezcla ni restaura datos de otra cuenta.
- Fallo de migración permite reintento seguro sin duplicar ni perder datos.

## 7. Riesgos y mitigaciones

- **Subject inestable o mutable:** usar claim canónico estable y pruebas de identidad; bloquear apertura si falta.
- **Fuga por caché en memoria:** namespacing o limpieza estricta y pruebas de cambio A→B.
- **Worker antiguo sin accountId:** rechazar/quarantinar, nunca inferir la cuenta activa.
- **Retención incompleta:** registro de DB conocidas y pruebas con más de una cuenta sin sesión.
- **Legacy asignado por error:** no copiar ni borrar sin flujo aprobado.
- **Migración parcial:** transacciones, checkpoints, backups de seguridad y pruebas de fallo inducido.
- **Exceso de archivos/instancias:** política de cierre y límites, sin cerrar DB en uso.

## 8. Criterios de salida SEC-13

SEC-13 solo puede cerrarse cuando:
- todos los datos personales locales tienen frontera de cuenta;
- no quedan accesos accidentales a la DB global;
- legacy tiene política explícita y se preserva;
- workers y servicios son account-bound;
- retención funciona sin login en todos los almacenes;
- migraciones y pruebas A→B→A pasan en Android instrumentado;
- revisión de seguridad no encuentra cruces de datos;
- CI y evidencia corresponden al mismo commit.

## 9. Estado actual

Esta ADR es una propuesta documentada. No se cambió el esquema Room ni DataStore. No se migraron datos. No se habilitó cambio de cuenta. La decisión sobre acceso/importación/eliminación de datos legacy permanece pendiente de aprobación del propietario.
## 4.6 Preferencias y estado efímero adicional

La revisión de consumidores añadió controles que deben incluirse en la implementación:

- SharedPreferences `lifetrack_sharing` y `sharing_enabled_any`: migrar a namespace por subject y nunca confiar en un valor de otra cuenta.
- `MainActivity`: cambiar el contexto de cuenta debe cancelar collectors anteriores, vaciar estados Compose derivados de viajes/GPS/alertas y volver a suscribirse únicamente a la DB autorizada.
- `TrackingService`: sus caches de reglas, muestra previa, cooldowns y estado deben pertenecer a la sesión que inició el servicio; al cambiar sujeto debe detenerse y no reanudarse con el estado anterior.
- `ActivityCache`: limpiar en cada stop/logout y evitar que eventos del receiver anterior contaminen la siguiente sesión.
- `CircleRealtimeClient`: detener, descartar StateFlows y eventos pendientes al cambiar cuenta o cerrar sesión.
- El borrado de cuenta actualmente conserva viajes locales. La futura política debe especificar si esos datos se mantienen como legacy recuperable o se eliminan tras consentimiento explícito; no convertirlos automáticamente en propiedad de otra cuenta.

Estos elementos son criterios obligatorios de aislamiento, no tareas opcionales de limpieza.
## 10. Inventario de implementación confirmado en código

Revisión del árbol Android de la rama: 46 archivos Kotlin en `app/src/main`. Se verificaron directamente los componentes críticos siguientes:

| Componente | Estado observado | Trabajo obligatorio |
|---|---|---|
| `data/LifeTrackDatabase.kt` | Room v6; nombre fijo `lifetrack.db`; fábrica global | Proveedor por cuenta y acceso explícito a legacy |
| `data/LifeTrackDatabaseMigrations.kt` | Migraciones 1→2→3→4→5→6; no exporta schema JSON | Fixtures de cada versión y validación de migración |
| `data/TripEntity.kt` | PK autogenerada; `clientTripId`; no accountId | Preservar IDs/idempotencia en migración |
| `data/LocationSample.kt` | PK autogenerada; `tripId` nullable sin FK Room declarada | Preservar correspondencia de puntos y viajes |
| `data/AlertEntities.kt` | Reglas, historial y lugares sin accountId | Partición conjunta por cuenta |
| `data/TripDao.kt`, `LocationDao.kt` | Consultas sin filtro de cuenta | Instancia DB scoped por cuenta y no exponer DB global a UI |
| `data/AlertDao.kt`, `FrequentPlaceDao.kt` | Consultas globales | Migrar consumidores a DB scoped |
| `data/ActivityStateStore.kt` | DataStore global `lifetrack_state` | Namespace por cuenta y store legacy separado |
| `account/AccountRepository.kt` | `withDb` crea DB global; sharing cache global | Recibir contexto autenticado y evitar consultas sobre DB global |
| `MainActivity.kt` | Room/DataStore globales; collectors de viajes/GPS/estadísticas | Reiniciar collectors y limpiar UI al cambiar identidad |
| `location/TrackingService.kt` | DB/DataStore globales; cachés por proceso | Fijar proveedor/identidad al inicio y detener ante cambio |
| `sync/OutboxSyncWorker.kt` | Token account-bound, DB global | Input account-bound; abrir solo DB de esa cuenta |
| `sync/TripReconciliationWorker.kt` | Verifica sesión, DB global | Igual que outbox; no resolver cuenta activa tardíamente |
| `sync/LocalRetentionWorker.kt` | Ejecuta signed-out sobre DB global | Enumerar todos los almacenes de cuenta y legacy según política |
| `data/TripSyncRepository.kt` | Callback de sesión antes de merges; ventana entre check y escritura | Ejecutar bajo contexto DB aislado y transacción/control de cancelación |
| `account/CircleRealtimeClient.kt` | Cliente realtime con estado en memoria | Detener y descartar estado al cambiar identidad |
| `location/ActivityRecognitionReceiver.kt` | Usa caché de actividad de proceso | Limpiar y ligar al ciclo de vida de cuenta/tracking |

### 10.1 Hallazgos de esquema que impiden un cambio mecánico

- Las muestras conservan `tripId` como referencia lógica, no una FK declarada. La migración debe verificar que cada ID apunta al viaje correcto y decidir explícitamente qué hacer con muestras huérfanas.
- `TripEntity.id` y `LocationSample.id` son autogenerados. Copiar filas a una DB de cuenta debe preservar IDs para que el `tripId` no se rompa; si hay colisiones, se requiere un mapa transaccional y actualización de referencias.
- La migración de Room existente solo conoce el esquema v1→v6; no existe evidencia de fixtures de todas las versiones en el árbol revisado.
- `exportSchema = false` reduce la capacidad de validar automáticamente esquemas históricos. Antes de una migración de datos de usuario, habilitar exportación de schema y versionar los JSON de Room es una tarea previa obligatoria.
- La base legacy puede contener información de más de una identidad histórica o de una etapa sin login. No hay evidencia técnica que permita inferir su propietario con seguridad.

## 11. Secuencia de cambios recomendada para la implementación

Para reducir riesgo y mantener compilación por etapas, no mezclar toda la migración en un único commit:

1. **SEC-13A — contratos y fixtures:** habilitar exportación de schemas Room, añadir fixtures 1–6, pruebas de integridad y tipos de identidad canónica; sin cambiar el comportamiento de producción.
2. **SEC-13B — proveedor:** introducir proveedor de DB/DataStore por cuenta, registro local de almacenes y apertura/cierre concurrente; conservar la DB actual como legacy explícito.
3. **SEC-13C — repositorios y workers:** migrar AccountRepository, outbox, reconciliación, SOS acknowledgement y retención con identidad inmutable en WorkManager input.
4. **SEC-13D — tracking y UI:** migrar TrackingService, MainActivity, collectors, mapa, estadísticas, alertas, lugares, cachés y realtime.
5. **SEC-13E — validación de extremo a extremo:** ejecutar pruebas A→B→A, workers atrasados, retención signed-out, reinicios, migración inducida con fallo, exportación y backup/restore.
6. **SEC-13F — habilitación controlada:** solo después de auditoría y aceptación; documentar cómo se accede al almacén legacy. No borrar ni importar legacy automáticamente.

Cada etapa debe compilar y ejecutar pruebas específicas antes de avanzar. No ejecutar suites completas redundantes sobre un SHA ya aprobado; sí ejecutar regresión completa al preparar una candidata.

## 12. Bloqueos y decisiones que permanecen

- No existe evidencia de acceso autenticado a todas las versiones históricas instaladas para generar fixtures reales; deben crearse fixtures representativos y probarse en emulador.
- El propietario de los datos legacy no puede determinarse automáticamente. La estrategia segura por defecto es mantenerlos en cuarentena, no importarlos y no borrarlos.
- No hay aún proveedor central account-scoped ni contrato de identidad de DB implementado.
- No hay pruebas instrumentadas A→B→A, de cambio de cuenta durante collector/worker, ni de retención en múltiples DB.
- Por lo anterior, SEC-13 sigue abierto y el cambio de cuenta en el mismo dispositivo no puede considerarse validado.


## 10. Verificación del código fuente en HEAD 1ecf2d2

Revisión estática adicional realizada contra el árbol de la rama de integración el 2026-12-05. Esta sección registra evidencia de código; no representa ejecución de pruebas Android.

### 10.1 Accesos globales confirmados

- `LifeTrackDatabase.create(context)` construye siempre `lifetrack.db`; no recibe identidad ni contexto de cuenta.
- `MainActivity.onCreate()` abre esa base global, crea `ActivityStateStore` global y conecta observadores de ubicaciones, viajes, distancias, conteos y muestras recientes directamente a sus DAO.
- `MainActivity` entrega además el DAO de ubicaciones a la pantalla para resolver rutas por viaje. Por tanto, cambiar únicamente el repositorio de sincronización no aislaría la interfaz.
- `TrackingService.onCreate()` abre otra instancia de la misma base global y crea el mismo `ActivityStateStore`. Inicializa reglas de alertas y el tracking consulta/restaura viajes y muestras desde esa base.
- `LocalRetentionWorker` construye la base mediante el mismo factory global. La política de retención no conoce un catálogo de bases por cuenta.
- `ActivityStateStore` usa el DataStore fijo `lifetrack_state`; las claves `last_activity`, `tracking_enabled` y `active_trip_id` carecen de namespace de identidad.
- `TripSyncRepository` recibe una instancia concreta de `LifeTrackDatabase`, pero sus operaciones leen y escriben viajes en esa base sin partición interna. El callback de sesión reduce respuestas tardías, pero no constituye una frontera de persistencia.
- `MainActivity.onDestroy()` cierra su instancia Room mientras `TrackingService` mantiene otra instancia propia. El nuevo proveedor deberá coordinar referencias/leases y no cerrar una base todavía utilizada por un servicio o worker.

### 10.2 Riesgos de migración detectados

- Room declara `version = 6` y `exportSchema = true`. El Room Gradle Plugin 2.6.1 exporta el snapshot v6, ya versionado en `app/schemas/com.lifetrack.app.data.LifeTrackDatabase/6.json`; los fixtures históricos 1–5 y sus pruebas siguen pendientes.
- Las migraciones explícitas cubren 1→2→3→4→5→6. El plan de aceptación debe probar fixtures reales para cada versión soportada y verificar conteos, índices, constraints y relación `location_samples.tripId → trips.id`.
- La migración 5→6 agrega `accountId` nullable a `sync_operations`; esto no demuestra propiedad fiable de las filas antiguas. Las filas legacy deben seguir en cuarentena y no ser enviadas bajo la sesión actual.
- La migración de legacy no puede ejecutarse como una copia automática en el primer login. Primero se requiere una política de recuperación aprobada y un flujo explícito, cancelable y auditable.

### 10.3 Decisiones de implementación obligatorias antes del primer cambio de esquema

1. Incorporar Room schema export y fixtures de versiones 1 a 6, con pruebas de migración Android.
2. Implementar un contexto tipado de cuenta y un proveedor central de DB con apertura/cierre seguros; prohibir el uso directo de `LifeTrackDatabase.create` fuera del proveedor y del almacén legacy explícito.
3. Hacer que la programación de cada worker incluya un identificador inmutable de cuenta; los workers sin identidad válida deben fallar de forma segura o tratarse como mantenimiento global explícito.
4. Diseñar el registro de bases conocidas para que la retención de 90 días cubra todas las cuentas aun con sesión cerrada, sin abrir una base bajo identidad incorrecta.
5. Separar DataStore y SharedPreferences personales, y cancelar collectors/flows y limpiar estado efímero al cambiar de cuenta.
6. Probar la coordinación entre MainActivity, TrackingService, workers, logout y eliminación de cuenta; no cerrar una base que tenga operaciones activas.
7. Mantener legacy intacto hasta que exista decisión de producto sobre recuperación o eliminación. No atribuir, fusionar ni purgar datos históricos por inferencia.

### 10.4 Resultado de esta revisión

**Hallazgo confirmado:** el aislamiento local no está implementado. Se confirma que Activity, servicio de tracking, estado de actividad, sincronización y retención siguen usando el almacén global.

**Acción deliberadamente no realizada:** no se modificaron entidades, migraciones, nombres de bases ni datos existentes. Hacerlo antes de resolver el ciclo de vida compartido y las pruebas de migración podría provocar pérdida de historial, muestras huérfanas o cierre prematuro de Room.

**Gate:** no habilitar cambio de cuenta con datos locales ni cerrar SEC-13 hasta completar los puntos 1–7 y obtener evidencia Android instrumentada para el mismo commit candidato.


## 13. Evidencia actualizada de esquema Room v6

El snapshot generado en CI fue recuperado e inspeccionado. Confirma seis entidades y cero claves foráneas declaradas. En particular, `location_samples.tripId` es una columna nullable sin FK; la integridad muestra→viaje es lógica y debe verificarse mediante pruebas y validación de datos, no suponerse garantizada por SQLite.

La exportación actual está configurada con Room Gradle Plugin 2.6.1 y `exportSchema = true`. El JSON v6 ya está versionado. Esta evidencia actualiza los apartados anteriores que indicaban que el schema export estaba desactivado. No existen todavía fixtures históricos verificables para 1–5, ni pruebas instrumentadas completas de migración; por eso SEC-13A y SEC-13 continúan abiertos.


## 14. Implementación inicial — 2026-12-05

La decisión arquitectónica de DB por cuenta se implementó en la rama de integración:
- `AccountDatabaseProvider` crea una DB por subject autenticado con nombre SHA-256.
- La DB original `lifetrack.db` permanece en cuarentena como almacén legacy no atribuido; la UI signed-out usa una DB guest nueva. No se migra ni elimina el legacy.
- DataStore, caché de compartición, AccountRepository, Outbox, reconciliación y retención fueron adaptados al ámbito de cuenta. Los trabajos one-shot transportan y verifican el subject programador.
- MainActivity recrea el ámbito al cambiar sesión y detiene el servicio del ámbito anterior.
- TrackingService captura subject y no cambia de propietario durante su vida.
- Backup excluye DB, estado DataStore y caché de compartición.

La validación automática instrumentada se añadió para A→B→A y migraciones SQL desde 1–5. **Los fixtures de migración son reconstruidos desde el contrato de SQL, no exports históricos de Room**; se mantienen pendientes los JSON originales 1–5. El CI del commit `afec8a1` está pendiente de resultado. SEC-13 no se cierra hasta que la ejecución sea verde y la auditoría de worker tardío/cambio de cuenta se complete.
