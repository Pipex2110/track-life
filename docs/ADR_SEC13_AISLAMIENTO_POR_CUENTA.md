# ADR SEC-13 — Aislamiento de persistencia local por cuenta

**Fecha:** 2026-12-05  
**Estado:** PROPUESTA TÉCNICA — no implementada ni aprobada como política de migración  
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
