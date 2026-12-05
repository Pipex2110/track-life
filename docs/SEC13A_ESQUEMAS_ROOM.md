# SEC-13A — Exportación y validación de esquemas Room

**Estado:** snapshot Room v6 generado y versionado; prueba de migración con fixtures SQL reconstruidos añadida; JSON históricos 1–5 aún no disponibles  
**Versión Room actual:** 6  
**Alcance:** solo preparación de esquema. No modifica datos de usuarios ni habilita aislamiento por cuenta.

## Cambios introducidos

- `LifeTrackDatabase` pasa a declarar `exportSchema = true`.
- Room Gradle Plugin 2.6.1 recibe `schemaDirectory("$projectDir/schemas")` y coordina la salida de esquemas de Room/KSP bajo `app/schemas`.
- El CI busca recursivamente `6.json` y comprueba que sea JSON válido después de las pruebas unitarias Android.
- El CI conserva recursivamente `app/schemas/**/*.json` como artefacto. El snapshot autenticado está versionado en `app/schemas/com.lifetrack.app.data.LifeTrackDatabase/6.json`.

## Por qué es una etapa previa obligatoria

Las migraciones actuales cubren Room 1→2→3→4→5→6. Antes de modificar entidades o separar la base por cuenta, necesitamos contratos de esquema verificables. Un archivo JSON generado por Room representa el esquema actual; no sustituye los fixtures históricos reales de cada versión soportada.

## Siguiente secuencia

1. Confirmar que CI genera y valida `app/schemas/6.json`.
2. Revisar el snapshot v6 ya recuperado del artefacto CI y versionado en `app/schemas/com.lifetrack.app.data.LifeTrackDatabase/6.json`.
3. Obtener o construir fixtures SQLite representativos para versiones 1 a 6, basados en esquemas históricos verificables; no inventar columnas ni índices.
4. Ejecutar migraciones de cada fixture hasta la versión 6 y validar tablas, columnas, índices, tipos, nulabilidad, claves y conteos.
5. Añadir casos con viajes, muestras GPS, outbox, alertas y lugares; verificar que `tripId` mantiene su correspondencia.
6. Probar downgrade/upgrade solo en bases de prueba y documentar explícitamente cualquier versión que no pueda migrarse.
7. No iniciar migración de datos reales ni cambiar el nombre/partición de la base hasta superar estos controles y definir la política de datos legacy.

## Criterios de aceptación

- El snapshot 6 es generado por Room/KSP, no escrito manualmente.
- Los snapshots se revisan y se mantienen en control de versiones.
- Cada fixture corresponde a un esquema histórico respaldado por código o artefacto verificable.
- Las migraciones preservan datos y relaciones lógicas, incluidos los IDs usados por `location_samples.tripId`.
- Los tests se ejecutan en CI Android y los resultados quedan asociados al commit.
- La DB global legacy permanece intacta y no se atribuye automáticamente a ninguna cuenta.

## Límites actuales

No se ha modificado ninguna entidad, DAO ni migración de Room. No se ha copiado, reasignado ni borrado información local. SEC-13 continúa abierto y el cambio de cuenta en un mismo dispositivo no debe considerarse validado.


## Ajuste tras la primera ejecución CI
La primera ejecución confirmó que KSP procesaba las entidades y generaba implementaciones DAO, pero no produjo ningún JSON de esquema con la configuración directa anterior. Se migra la configuración al Room Gradle Plugin 2.6.1, recomendado por Android para declarar la carpeta como salida de compilación reproducible/cacheable. La verificación CI localiza el archivo v6 dentro de la estructura de carpetas administrada por el plugin; no presupone que quede directamente en la raíz de `app/schemas`. El cambio solo se considera validado cuando CI encuentre y valide el JSON real.


## Evidencia de ejecución — 2026-12-05

En el run [47484073663](https://github.com/Pipex2110/track-life/actions/runs/47484073663), las pruebas unitarias Android finalizaron correctamente y el paso `Verify Room schema export` también terminó en SUCCESS. Esto confirma que el control recursivo encontró un `6.json` generado durante el build y que su contenido pasó la validación JSON. El run global continuaba en ejecución al registrar esta nota; lint, construcción y smoke instrumentado todavía no deben marcarse como aprobados. La carga del artefacto de esa ejecución usaba el patrón antiguo no recursivo y no garantizó conservar el snapshot; el patrón de carga se corrigió en el commit `ed9793f` y queda pendiente verificarlo en una ejecución posterior.


## Segunda validación CI — 2026-12-05

En el run [47484445565](https://github.com/Pipex2110/track-life/actions/runs/47484445565), correspondiente al commit `b5c1d8b88e734c20ca1df8b0dc8fa23082dba3cb`, Android unit tests y `Verify Room schema export` terminaron en SUCCESS. En el mismo run, backend, PostgreSQL/Alembic y el guard de configuración Release también terminaron en SUCCESS. Android Lint seguía en ejecución al consultar el estado; no se atribuye aprobación a lint, compilaciones debug/instrumentation ni smoke test instrumentado hasta que sus pasos concluyan. El artefacto `room-schema-snapshots` todavía no estaba publicado porque la job Android no había llegado a los pasos de subida. El snapshot generado aún debe recuperarse e inspeccionarse antes de incorporarlo al repositorio.


## Endurecimiento del guard de esquema

El paso CI ya no se limita a comprobar que el archivo sea JSON sintácticamente válido: verifica que exista el objeto `database`, que `database.version` sea exactamente 6, que `identityHash` esté presente y que la lista de entidades no esté vacía. Así se evita aceptar un JSON ajeno o un snapshot incompleto como evidencia de exportación Room. Esta validación se introdujo en `5d61a4d`; su resultado queda pendiente de la ejecución CI asociada.


## Conservación temprana del artefacto

El artefacto `room-schema-snapshots` se carga inmediatamente después de validar el esquema y antes de Lint, compilaciones y emulador. De este modo, un fallo posterior de la job Android no elimina la evidencia del esquema ya generado. La carga utiliza el patrón recursivo `app/schemas/**/*.json`; la presencia del artefacto y su contenido se verificarán en la siguiente ejecución del workflow.


## Snapshot Room v6 incorporado — evidencia

- Fuente: artefacto `room-schema-snapshots` del run [47484445565](https://github.com/Pipex2110/track-life/actions/runs/47484445565), generado por Room Gradle Plugin 2.6.1 en CI.
- Commit de código Android que generó el snapshot: `b5c1d8b88e734c20ca1df8b0dc8fa23082dba3cb`. La comparación con el HEAD documental previo a la incorporación confirmó que entre ambos solo cambiaron CI y documentación; las fuentes Android del esquema no cambiaron.
- Ruta versionada: `app/schemas/com.lifetrack.app.data.LifeTrackDatabase/6.json`.
- Identidad Room: `a8a40c49f0495deec892af68b5d60f51`.
- Versión: 6; entidades: 6 (`location_samples`, `trips`, `sync_operations`, `alert_rules`, `alert_history`, `frequent_places`).
- Validación independiente del artefacto descargado: JSON válido, versión 6, identidad presente, seis entidades y metadatos de nulabilidad comprobados.
- El esquema exportado no declara claves foráneas. `location_samples.tripId` es nullable y funciona como referencia lógica; no existe una FK Room/SQLite que garantice integridad referencial. Las pruebas de migración deben comprobar explícitamente muestras huérfanas y correspondencia de IDs.
- El snapshot representa únicamente el esquema v6 actual. No reconstruye ni sustituye los snapshots/fixtures históricos 1–5.

## Estado de cierre SEC-13A

La exportación y conservación del esquema actual queda documentada y versionada. SEC-13A no se cierra todavía: faltan fixtures históricos verificables, pruebas instrumentadas de migración desde cada versión soportada y comprobación de preservación de datos. No se han modificado entidades ni migraciones de producción.


## Eficiencia de CI

El workflow se ajustó para ejecutar validación de PR contra `develop`/`main` y validación por push solo en ramas de integración protegidas (`develop`/`main`), evitando duplicar cada ejecución de una rama de trabajo que ya tiene PR abierto. Los runs completados permanecen como evidencia; una ejecución en curso se cancela cuando un commit posterior del mismo PR la sustituye. La validación del propio cambio de workflow queda pendiente en el siguiente run.


## Revalidación del snapshot en HEAD actual — 2026-12-05

- Commit validado: `178a5539ce502016b58bbddc3916c0f79cc9b344` (PR #3, rama de integración).
- Run PR: [47485712957](https://github.com/Pipex2110/track-life/actions/runs/47485712957).
- En este run, Android unit tests, `Verify Room schema export` y `Preserve validated Room schema snapshot` finalizaron en SUCCESS. El guard comparó el JSON generado por Room contra el snapshot versionado en Git mediante igualdad semántica; por tanto, la exportación no solo existe, también coincide con el contrato revisado.
- Artefacto: `room-schema-snapshots`, ID `15918532214`, tamaño reportado 1,700 bytes; digest ZIP SHA-256 `5b055e4418ecdaafb422c14cddfbb7d748fdf4ff2a494af34c2ad5e56949b771`.
- Se descargó e inspeccionó el ZIP: contiene únicamente `com.lifetrack.app.data.LifeTrackDatabase/6.json` (14,276 bytes). SHA-256 del JSON extraído: `84610fd258ce065bce6dc7eb454fdcc602ca61bdb4d15f7d12275ca63d83a496`.
- El snapshot conserva versión 6, identityHash `a8a40c49f0495deec892af68b5d60f51` y las seis entidades documentadas. No declara claves foráneas; `location_samples.tripId` sigue siendo nullable y sin FK.
- En el mismo run, backend, PostgreSQL + Alembic y Release configuration guard terminaron en SUCCESS. Android Lint estaba en ejecución al corte; build debug, APK de instrumentación, KVM y smoke instrumentado aún no habían comenzado. No se declara CI global aprobada.
- SEC-13A continúa abierto hasta incorporar fixtures históricos verificables 1–5 y pruebas de migración/preservación de datos. No se modificó el esquema de producción.


## Fixtures SQL de migración — 2026-12-05

Se añadió `RoomLegacyMigrationInstrumentedTest`, que crea fixtures SQLite deterministas para las versiones 1–5 y aplica los objetos `Migration` de producción hasta v6. Se añadieron además pruebas de que el ámbito guest no comparte DB ni DataStore con cuentas autenticadas. Comprueba:
- preservación de muestras GPS y referencias lógicas `tripId`;
- conservación de viajes y columnas `clientTripId/syncStatus`;
- cuarentena de filas SOS antiguas sin propietario (`FAILED`, intento incrementado), sin asignarlas a otra cuenta;
- preservación de operaciones no SOS, alertas, historial y lugares;
- presencia de `accountId` nullable y ausencia de FK en `location_samples.tripId`.

**Advertencia de procedencia:** los fixtures se reconstruyen a partir del SQL de migraciones versionado; no son snapshots JSON históricos exportados por Room. No se inventaron archivos `1.json`–`5.json`. Para validar identidad Room histórica exacta todavía se necesitan esos snapshots originales o bases reales de cada versión. La prueba de migración 1–5→6 aprobó en el run [47489657227](https://github.com/Pipex2110/track-life/actions/runs/47489657227). El smoke global no aprobó por una aserción independiente del catálogo de DBs en AccountDataIsolationInstrumentedTest; se corrigió la prueba para forzar la apertura lazy antes de enumerar. Los JSON históricos 1–5 siguen pendientes.
