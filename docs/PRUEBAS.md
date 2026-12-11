> ## Revisión adicional — caché de Activity Recognition por cuenta (2026-12-05)
>
> - `ActivityRecognitionReceiver` guarda señales con el scope actual de sesión; guest y cuentas autenticadas usan scopes separados.
> - `TrackingService` solo consume señales del scope capturado al iniciar y limpia su caché al detenerse.
> - `AccountDataIsolationInstrumentedTest.activityRecognitionCacheCannotCrossAccountScopes` verifica separación A/B y limpieza independiente.
> - Commit: `074de9ffe68dc4ff9279b6353316f6e06bc52a26`. CI del HEAD final pendiente.
>
> ---
>
> ## Revisión adicional — sincronización y consentimiento por cuenta (2026-12-05)
>
> - `SyncScheduler` programa la outbox periódica con nombre único y subject inmutable por cuenta; cancela el trabajo global legacy.
> - `OutboxSyncWorker` rechaza input sin subject, comprueba la instantánea antes de transmitir y antes de mutar la cola tras recibir respuesta.
> - `TrackingService` lee la clave de consentimiento de la cuenta activa, alineada con `AccountRepository`; el caché de consentimiento se actualiza solo si la sesión original sigue vigente.
> - `SharingPreferenceKeyTest` verifica estabilidad y separación de claves; `OutboxSyncAccountGuardTest` rechaza subject ausente.
> - Commit: `932e5c97b3e049101775ee20fdd09bec2e67e45c`. CI de este HEAD pendiente; no atribuir aprobación hasta terminar el workflow.
>
> ---
>
> ## Actualización — SEC-13 y pruebas de aislamiento/migración (2026-12-05)
>
> - Añadido `AccountDataIsolationInstrumentedTest`: comprueba que A, B y legacy usan bases distintas; valida GPS, viajes, alertas, lugares frecuentes, outbox, estado DataStore y retorno A→B→A.
> - Añadido `RoomLegacyMigrationInstrumentedTest`: aplica las migraciones reales 1→2→3→4→5→6 sobre fixtures SQLite reconstruidos desde el SQL versionado; comprueba preservación de muestras/viajes, outbox SOS en cuarentena, alertas, lugares y ausencia de FK en `tripId`.
> - Importante: estos fixtures son reconstrucciones de contrato, no snapshots Room históricos 1–5. Los JSON originales no están en el historial/archivos accesibles y no se han inventado.
> - Run [47489657227](https://github.com/Pipex2110/track-life/actions/runs/47489657227): Android unit tests, Room schema export, Lint, debug y test APK aprobaron. Smoke ejecutó 12 pruebas: 11 aprobadas; la migración 1–5→6 y el lanzamiento de Activity aprobaron. La única falla fue el test del catálogo, que consultaba databaseList() antes de abrir las DB Room (apertura lazy); el test ahora fuerza la apertura y verifica el catálogo después. Nueva ejecución pendiente.
> - Los trabajos one-shot y periódicos de outbox transportan el subject programador; todos terminan sin operar si falta la identidad o la sesión activa no coincide. El trabajo periódico ya no resuelve dinámicamente la cuenta al ejecutarse. El trabajo global legacy se cancela.
> - El smoke anterior falló por el modo en que `android-emulator-runner` separa las líneas del script. Se movió la espera del emulador a `.github/scripts/wait-for-android-emulator.sh`; el siguiente CI debe demostrar su corrección.
>
> ---
>
> ## Actualización — concurrencia de sesión y aislamiento local (2026-12-05)
>
> - SessionStoreConcurrencyTest verifica que solo una instantánea exacta (access + refresh) se considera vigente; cambio de cuenta y rotación invalidan la instantánea anterior.
> - SEC-12: código actualizado para mutaciones compare-and-set en SessionStore; AccountRepository protege refresh/logout/cambio de contraseña/eliminación de cuenta; workers Outbox y SOS fijan credenciales y no deben sobrescribir sesiones posteriores. FCM token registration tardío verifica que la sesión original siga activa.
> - Cobertura pendiente: pruebas de integración Robolectric/Android con dos operaciones de red concurrentes y cambio A→B mientras refresh/logout/worker está suspendido. La prueba pura de comparación no demuestra por sí sola el comportamiento de Android Keystore/SharedPreferences.
> - SEC-13: hallazgo pendiente, Room mantiene TripEntity y LocationSample sin accountId; DAO y reconciliación son globales. Se requiere migración/partición y pruebas A→B→A antes de considerar seguro el multiusuario local.
> - No se repiten suites aprobadas sin motivo. La CI de este HEAD debe confirmar compilación, Android unit tests, PostgreSQL/backend y guard Release.
>
> ---
>
> ## Evidencia vigente — auditoría SEC-09 a SEC-11 (2026-12-05)
>
> - SEC-09: prueba determinista `test_offline_location_sync_waits_for_sharing_revocation`; verifica que una sincronización que espera detrás de la revocación no persiste ubicación ni idempotencia.
> - SEC-10: prueba PostgreSQL concurrente de invitación de un solo uso; dos intentos simultáneos deben producir exactamente una membresía. SQLite no sustituye esta prueba de bloqueo transaccional.
> - Eliminación de cuenta: pruebas de limpieza de membresías, GPS, operaciones sync, tokens FCM y refresh sessions; protección HTTP 409 para el propietario con círculos activos.
> - SEC-11: prueba unitaria `OutboxSyncAccountGuardTest`; rechaza subject null/vacío/whitespace y acepta subject válido. Verifica el guard de cuenta; no sustituye pruebas de integración del flujo de sesión completo.
> - CI: backend, PostgreSQL + Alembic y guard Release SUCCESS en [47479803733](https://github.com/Pipex2110/track-life/actions/runs/47479803733), [47479808117](https://github.com/Pipex2110/track-life/actions/runs/47479808117), [47479820656](https://github.com/Pipex2110/track-life/actions/runs/47479820656) y [47479824551](https://github.com/Pipex2110/track-life/actions/runs/47479824551). Android tuvo HTTP 429 al descargar Robolectric desde Maven Central en un intento; otros seguían ejecutándose. No declarar 4/4 verde para HEAD documental.
> - Alcance: CI automatizada no equivale a pruebas físicas, FCM real, backup/restore físico ni producción.
>
> ---
>
> ## Actualización verificada — 2026-12-04: CI #356
>
> - Commit: `d265738c4ad8d901efb2bc9c79346643a54ed5f3`.
> - [CI #356 PR](https://github.com/Pipex2110/track-life/actions/runs/47463626733): **SUCCESS, 4/4 jobs**.
> - Android: unit tests, Lint, build debug APK, build AndroidTest APK y smoke instrumentado en emulador API 35, todos SUCCESS.
> - Backend SQLite: 82 passed, 4 skipped. PostgreSQL 16 + Alembic: 86 passed. Guard Release negativo/positivo: SUCCESS.
> - Pruebas de regresión incluidas en el commit: rechazo de GPS vencido por endpoint directo, filtrado de coordenadas vencidas en consultas de viajes/círculos y revocación de WebSockets al borrar cuenta/círculo.
> - CI #355 (push del mismo SHA) encontró HTTP 429 de Maven Central al descargar un artefacto Robolectric. #356 volvió a ejecutar el job Android y completó todas las etapas; clasificar #355 como incidencia transitoria externa, no como fallo de código.
> - Alcance: CI automatizada aprobada. No acredita pruebas físicas, backup/restore real, staging Firebase/FCM, entrega SOS real ni despliegue de producción.
>
> ---
>
> **Actualización verificada — 2026-12-05.** Esta evidencia prevalece sobre las matrices históricas más abajo.
>
> - [CI #335 push](https://github.com/Pipex2110/track-life/actions/runs/47461561112) y [#336 PR](https://github.com/Pipex2110/track-life/actions/runs/47461563280), commit `1f00293715922e813b8874e8ffe729eb7d49f28f`: **SUCCESS, 4/4 jobs**. Backend SQLite: 78 passed, 4 skipped, 1 warning; PostgreSQL 16/Alembic: 82 passed, 1 warning; Android unit tests, Lint, debug APK, AndroidTest APK y smoke instrumentado API 35: SUCCESS. El guard Release positivo/negativo también quedó aprobado en [#332](https://github.com/Pipex2110/track-life/actions/runs/47460861148) y [#333](https://github.com/Pipex2110/track-life/actions/runs/47460867234), 4/4 jobs.
> - Runs #334 (push del cambio de backend), #335 (push de prueba) y #336 (PR) completados SUCCESS. #336: backend SQLite **78 passed, 4 skipped, 1 warning**; PostgreSQL 16/Alembic **82 passed, 1 warning**; Android unit tests, Lint, APK debug, APK AndroidTest y smoke instrumentado API 35 aprobados.
> - #332/#333: Release configuration guard positivo y negativo aprobado, 4/4 jobs. La prueba positiva crea un keystore efímero RSA en el runner y ejecuta `:app:preReleaseBuild` y `:app:validateSigningRelease`; no prueba una clave real ni genera una distribución.
> - H-05: además del flujo `/sync`, `POST /locations` rechaza ubicaciones anteriores al corte fijo de 90 días (HTTP 422); la prueba verifica que no se persiste la ubicación.
> - Advertencia backend: deprecación de `anyio.abc.BlockingPortal` desde Starlette TestClient. No bloquea CI; queda registrada, no suprimida.
> - Los runs #334–#336 son CI automatizada; no son pruebas en teléfonos físicos ni verificación de purga en producción.
>
> ## Matriz vigente
>
> | Área | Estado | Alcance / límite |
> |---|---|---|
> | CI #335/#336, commit `1f002937` | APROBADO | 4/4 jobs |
> | Backend SQLite | APROBADO | 78 passed, 4 skipped |
> | PostgreSQL 16/Alembic | APROBADO | 82 passed |
> | Android smoke instrumentado API 35 | APROBADO | Emulador CI; no teléfono físico |
> | Firma Release fail-closed | APROBADO EN CI | Keystore efímero; clave real no probada |
> | H-05 endpoint directo y retención | APROBADO EN CI | GPS vencido rechazado; producción no probada |
> | H-04 FCM real | PENDIENTE | Staging y autorización |
> | SMTP real | CONGELADO | No configurar ni enviar |
> | H-03 backup/restore físico | PENDIENTE | Requiere dispositivos |
> | Pruebas físicas Android 10/14/16 | PENDIENTE | Requiere acceso a teléfonos |
>
> ---
>
> **Estado vigente — actualización 2026-12-04.** Esta sección prevalece sobre snapshots y matrices históricas más abajo cuando indiquen estados anteriores.
>
> - Runs [#323 / 47446127070](https://github.com/Pipex2110/track-life/actions/runs/47446127070) y [#324 / 47446134224](https://github.com/Pipex2110/track-life/actions/runs/47446134224), commit probado `46df04c8942e0168822ba77af028bfc66e9d6d93`: **SUCCESS, 4/4 jobs** en ambos.
> - Android: unit tests, Lint, debug APK, AndroidTest APK y smoke test instrumentado API 35 aprobados.
> - Backend: compileall/pytest aprobado. PostgreSQL 16 + Alembic: migraciones, downgrade/re-upgrade y suite de integración aprobados.
> - Release guard anterior: pruebas positiva/negativa de configuración aprobadas; no validaban keystore ni firma real.
> - H-05: cerrado y validado en CI; no hay prueba de purga real en producción ni pruebas físicas Android.
> - H-04: PostgreSQL/concurrencia y adaptadores con mocks validados; FCM real pendiente. SMTP real congelado por decisión expresa; no ejecutar envíos.
> - H-01: mitigación single-process solamente. H-02: guard de configuración implementado, infraestructura real pendiente. H-03: exclusiones de backup implementadas, prueba física pendiente.
> - Nuevo endurecimiento de firma Release y sus casos CI: **PENDIENTES** de ejecución sobre el nuevo commit.
>
> ## Matriz vigente de validación
>
> | Área | Estado | Alcance / límite |
> |---|---|---|
> | CI Android/backend/PostgreSQL, commit `46df04c` | APROBADO | Runs #323/#324, 4/4 jobs |
> | Smoke instrumentado API 35 | APROBADO | Emulador CI; no teléfono físico |
> | H-05 retención local/backend | CERRADO | Política 90 días validada; producción no probada |
> | H-04 PostgreSQL/Alembic/concurrencia | VALIDADO EN CI | Integraciones de proveedor real pendientes |
> | FCM real | PENDIENTE | Requiere Firebase staging y autorización de envío |
> | SMTP real | CONGELADO | No contratar/configurar proveedor ni ejecutar pruebas |
> | H-01 multiinstancia | MITIGADO OPERATIVAMENTE | Mantener un único proceso; no escalar |
> | H-02 infraestructura real | PENDIENTE | Endpoint HTTPS, Maps y Firebase de entorno real |
> | H-03 backup/restore físico | PENDIENTE | Reglas implementadas; falta probar en dispositivos |
> | Pruebas físicas Android 10/14/16 | PENDIENTE | Requiere acceso a los teléfonos |
> | Firma Release obligatoria | PENDIENTE DE CI | Nuevo guard y keystore efímero aún no ejecutados |
>
> ---
>
# Plan y estado de pruebas — Life Track

**Baseline documental:** 2026-12-04  
**Versión de referencia:** 0.32.19-dev  
**Rama de trabajo:** `import/0.32.19-dev-integrated`

Este documento separa evidencia de CI, pruebas que faltan y criterios de aceptación. Un artefacto compilado no equivale a una prueba ejecutada.

## 1. Estado verificado de CI

Ejecuciones del commit documental anterior:

- [Push — run 47398835098](https://github.com/Pipex2110/track-life/actions/runs/47398835098)
- [Pull request — run 47398846629](https://github.com/Pipex2110/track-life/actions/runs/47398846629)

| Área | Estado | Evidencia / interpretación |
|---|---|---|
| Backend compileall | APROBADO | Paso completado en los runs indicados. |
| Backend pytest | APROBADO | Suite completada en SQLite/TestClient; no demuestra PostgreSQL real. |
| Android unit tests | APROBADO | Pruebas unitarias completadas en CI. |
| Android Lint | APROBADO | Lint completado sin fallo en esos runs. |
| APK debug | CONSTRUIDO | Artefacto generado; no equivale a instalación física. |
| APK AndroidTest | CONSTRUIDO | APK de instrumentación generado; no significa que las pruebas se ejecutaran. |
| Smoke test en emulador | FALLIDO/BLOQUEADO | `emulator-5554` no encontrado y timeout de arranque. |
| CI global | FALLIDO | El job Android terminó fallando por indisponibilidad del emulador. |

### Diagnóstico del emulador

El job Android `145271548743` del run `47398835098` mostró:
- `adb: device 'emulator-5554' not found`.
- `Timeout waiting for emulator to boot`.
- Fallo posterior de conexión al puerto TCP 5554.

No hay evidencia de que el test instrumentado se ejecutara dentro del sistema Android. No clasificar este resultado como fallo funcional de una pantalla ni como prueba instrumentada aprobada.

### Artefactos CI

- [APK debug + APK AndroidTest — artefacto 15877506593](https://github.com/Pipex2110/track-life/actions/runs/47398835098/artifacts/15877506593)
- [Reportes Android — artefacto 15877476671](https://github.com/Pipex2110/track-life/actions/runs/47398835098/artifacts/15877476671)

Verificar siempre el commit de origen y la disponibilidad del artefacto antes de utilizarlo.

## 2. Matriz de pruebas pendientes

| Área | Prueba requerida | Estado |
|---|---|---|
| Emulador Android | Arranque estable, serial visible y ejecución de `:app:connectedDebugAndroidTest` | BLOQUEADO |
| Instrumentación | Revisar XML, tests ejecutados, fallos y skips | PENDIENTE |
| Android físico | Instalación y flujos en Android 10, 14 y 16 | PENDIENTE |
| PostgreSQL | Suite, migraciones, transacciones y consultas reales | PENDIENTE |
| Concurrencia | Outbox SOS, leases y workers simultáneos | PENDIENTE |
| Firebase/FCM | Envío real, tokens inválidos, reintentos y ACK | PENDIENTE |
| SMTP | Envío, expiración OTP y errores de proveedor | PENDIENTE |
| Seguridad | Aislamiento multiusuario, autorización y abuso de endpoints | PENDIENTE |
| Offline | Pérdida/restauración de red, idempotencia y conflictos | PENDIENTE |
| Privacidad | Opt-in, revocación, historial, backup y retención | PENDIENTE |
| Rendimiento | Batería, GPS, segundo plano y estabilidad | PENDIENTE |

## 3. Próxima secuencia de ejecución

1. Diagnosticar configuración del runner, KVM, AVD, imagen/API/ABI y opciones de arranque.
2. Capturar `adb devices -l`, lista de AVD, logs del emulador y estado del proceso.
3. Hacer que el workflow espere por un dispositivo real en estado `device`, no solo por un puerto.
4. Ejecutar explícitamente `:app:connectedDebugAndroidTest`.
5. Publicar XML y logs incluso ante fallo.
6. Confirmar número de pruebas ejecutadas y resultado; un reporte vacío no es éxito.
7. Repetir CI y registrar nuevo run ID, commit y artefactos.
8. Continuar con PostgreSQL y servicios externos.
9. Completar pruebas físicas cuando los dispositivos estén disponibles.

## 4. Criterios de aceptación

Una ejecución de pruebas se marca aprobada solo si:
- La etapa realmente se ejecutó sobre el commit documentado.
- El proceso terminó con código de salida exitoso.
- Los reportes corresponden a esa ejecución y muestran pruebas ejecutadas.
- No existen fallos ocultos, exclusiones injustificadas o tests omitidos.
- Se registran logs y artefactos necesarios para reproducir el resultado.

## 5. Política de reporte

Usar estos estados de manera consistente:

- **APROBADO:** evidencia de ejecución satisfactoria.
- **FALLIDO:** ejecución real con uno o más fallos.
- **BLOQUEADO:** no se pudo ejecutar por dependencia/infraestructura.
- **PENDIENTE:** todavía no se ha ejecutado.
- **NO VERIFICADO:** existe una afirmación o artefacto, pero falta evidencia suficiente.

No sumar pruebas construidas, compiladas o saltadas como pruebas aprobadas.


---

## 6. Actualización de evidencia — CI run 47407688428 (2026-12-04)

- [GitHub Actions run 47407688428](https://github.com/Pipex2110/track-life/actions/runs/47407688428)
- Rama: `import/0.32.19-dev-integrated`.
- Commit: `e0771e4bea2dba06aba673bb72bb5f463caa1534`.
- Estado global: **APROBADO / SUCCESS**.

| Área | Estado | Evidencia / interpretación |
|---|---|---|
| Backend compileall | APROBADO | Paso completado. |
| Backend pytest | APROBADO | Paso completado con JUnit XML; la configuración CI no demuestra PostgreSQL real. |
| Android unit tests | APROBADO | Paso completado. |
| Android Lint | APROBADO | Paso completado sin fallo. |
| APK debug | CONSTRUIDO | Build completado; no equivale a validación física. |
| APK AndroidTest | CONSTRUIDO | Build completado y utilizado por el paso instrumentado. |
| KVM | APROBADO | Diagnóstico/habilitación completados y emulador iniciado. |
| Smoke test instrumentado API 35 | APROBADO | `connectedDebugAndroidTest` terminó con éxito en el emulador. |
| CI global | APROBADO | Ambos jobs Android y backend terminaron SUCCESS. |

### Interpretación y límites
Este run supera el bloqueo KVM/emulador que había impedido ejecutar pruebas instrumentadas. No es validación física ni prueba de todos los escenarios funcionales. No demuestra PostgreSQL real, migraciones en entorno real, Firebase/FCM, SMTP, infraestructura de producción ni compatibilidad en teléfonos físicos. Los runs anteriores se conservan como historial; el estado actual se basa en el run 47407688428.

### Matriz pendiente
| Área | Estado |
|---|---|
| CI automatizada de este commit | APROBADO |
| Revisión de XML y conteo detallado de pruebas instrumentadas | PENDIENTE |
| PostgreSQL y migraciones reales | PENDIENTE |
| Concurrencia y multiworker | PENDIENTE |
| Firebase/FCM real | PENDIENTE |
| SMTP y OTP con proveedor | PENDIENTE |
| Pruebas físicas Android 10, 14 y 16 | PENDIENTE |
| Privacidad, backups y retención | PENDIENTE |
| Rendimiento y batería en dispositivos | PENDIENTE |
| Seguridad de producción e infraestructura | PENDIENTE |


## 7. Política permanente de ejecución incremental (2026-12-04)

La política aprobada para Life Track evita repetir suites sin motivo y conserva la evidencia histórica. La selección de pruebas depende del alcance real del cambio:

| Tipo de cambio | Validación mínima requerida |
|---|---|
| Función/clase Android | Pruebas unitarias relacionadas y compilación Android pertinente. |
| UI/Compose/navegación Android | Pruebas relacionadas, Lint y build del módulo/punto afectado. |
| Backend | Pruebas backend relacionadas y compileall cuando cambie Python. |
| Dependencias, Gradle, SDK, CI o configuración global de pruebas | Validación ampliada de las áreas afectadas; suite completa cuando el cambio pueda alterar el pipeline compartido. |
| Documentación sin cambios ejecutables | Revisión de formato/enlaces; no repetir pruebas funcionales solo por documentación. |
| Candidata de versión | Suite automatizada completa sobre el commit candidato. |
| Publicación | Todos los gates de aceptación, regresión, seguridad, distribución y pruebas de dispositivo aplicables. |

Reglas obligatorias:
- No repetir una suite aprobada si el cambio no afecta su código, dependencias, configuración o entorno de ejecución.
- Una prueba aprobada sigue siendo evidencia histórica válida para el commit exacto probado; no se presenta como validación del commit posterior.
- Cada resultado debe conservar run ID, commit SHA, conteo de pruebas, resultado y enlaces a reportes/artefactos disponibles.
- Si una ejecución falla por una dependencia o servicio externo, clasificar la causa con logs; no convertirla en éxito ni atribuirla automáticamente a defectos funcionales.
- No desactivar pruebas, reducir cobertura, debilitar aserciones ni usar reintentos ciegos para ocultar fallos.
- Ante un cambio de infraestructura de pruebas, volver a ejecutar la etapa afectada y cualquier etapa que dependa de ella.

### Aplicación a la incidencia Robolectric — CI run 47411479747

- Run: https://github.com/Pipex2110/track-life/actions/runs/47411479747, commit 36fd4cb30c695c8358c0b6a712441ceeda1d0e7e.
- Backend: **SUCCESS**; no requiere repetición por esta incidencia Android.
- Android unit tests: **FAILED**; 27 de 45 tests no pudieron completar su ejecución porque Robolectric no logró descargar org.robolectric:android-all-instrumented:14-robolectric-10818077-i7 desde repo1.maven.org (HTTP 429). Los 27 fallos comparten el mismo origen de descarga; no son 27 defectos de producto confirmados.
- Android Lint, APK debug, APK AndroidTest y smoke test instrumentado: **SKIPPED** en ese run, debido al fallo previo de unit tests. No declararlos aprobados en el run 78.
- Run 47407697275 conserva evidencia previa válida: 45/45 unit tests, 5/5 instrumentadas, 58 backend y Lint/build completados satisfactoriamente en ese commit. Esa evidencia no reemplaza la revalidación del cambio actual.

### Corrección de configuración aplicada

Se configura el endpoint de dependencias runtime de Robolectric mediante las propiedades oficiales robolectric.dependency.repo.url y robolectric.dependency.repo.id, usando el mirror GCS público de Maven Central como origen alternativo al endpoint que devolvió 429. No se modifica la versión de Robolectric, las pruebas, sus aserciones ni su cantidad.

**Estado de la corrección:** implementada en configuración; pendiente de validación en CI sobre el nuevo commit. Si el mirror no contiene el artefacto requerido o devuelve error, el resultado debe permanecer fallido/bloqueado y se investigará una alternativa reproducible; no se marcará como resuelto por anticipado.


---

## 8. Evidencia de cierre de la mitigación Robolectric — CI #79 (2026-12-04)

- Run: [47412765483](https://github.com/Pipex2110/track-life/actions/runs/47412765483).
- Commit probado: `0c25d7865e3396b24d68fbbad19c4e3b420f4877`.
- Rama: `import/0.32.19-dev-integrated`.
- Resultado global: **completed / success**.

| Área | Resultado comprobado |
|---|---|
| Backend install | APROBADO |
| Backend compileall | APROBADO |
| Backend pytest | APROBADO |
| Android unit tests | APROBADO |
| Android Lint | APROBADO |
| APK debug | CONSTRUIDO |
| APK AndroidTest | CONSTRUIDO |
| KVM y emulador API 35 | APROBADO |
| Smoke test `connectedDebugAndroidTest` | APROBADO |
| Jobs Android y backend | SUCCESS |

La configuración de Robolectric con el mirror alternativo queda validada en esta ejecución: el paso Android unit tests terminó correctamente. No se cambiaron la cantidad de pruebas, sus aserciones ni sus versiones como parte de la mitigación.

**Interpretación:** la Fase 0 del Roadmap Maestro 1.1 queda aprobada para el alcance automatizado y el commit exacto indicados. Esta evidencia no valida PostgreSQL real, servicios externos, pruebas en teléfonos físicos, seguridad completa, backups, rendimiento ni despliegue de producción.

### Siguiente trabajo (no incluido en CI #79)
1. Continuar la auditoría integral de arquitectura y código (Fase 1).
2. Tratar los hallazgos de seguridad/privacidad de la Fase 2, empezando por configuración de producción y la decisión pendiente sobre backups de Room.
3. Añadir integración PostgreSQL/Alembic y pruebas de servicios externos en la Fase 3.
4. Mantener las pruebas físicas como pendientes hasta disponer de los dispositivos.

Los estados históricos de CI #78 y #79 se conservan; CI #79 es la evidencia más reciente confirmada para el commit indicado.

 
---

## 9. Validación requerida para cambios de configuración y privacidad — 2026-12-04

Cambios implementados en la rama de trabajo:
- Android Gradle: endpoint debug por defecto en emulador; release sobrescribe ese valor y exige URL HTTPS real, Maps API key y Firebase client configuration antes de empaquetar.
- Recursos Android: exclusión del dominio `database` en cloud backup y device transfer; sesión cifrada continúa excluida.
- Guía: [CONFIGURACION_ENTORNOS.md](CONFIGURACION_ENTORNOS.md).

**Estado actual: PENDIENTE DE CI.** El build debug debe verificar compilación de Gradle, manifest y XML. La tarea `:app:validateReleaseConfiguration` debe comprobarse además con configuración ausente para demostrar que falla de forma segura. No se debe intentar crear release sin valores reales.

Validaciones aún necesarias:
1. Ejecutar unit tests Android, Lint y build debug sobre el commit de cambios.
2. Invocar `:app:validateReleaseConfiguration` sin propiedades y confirmar que rechaza el release con mensaje claro.
3. Probar la ruta positiva con valores de staging válidos y firma local fuera de Git antes de generar un release de prueba.
4. Inspeccionar reglas de backup y realizar prueba de backup/restore/device-transfer en dispositivo físico.
5. Confirmar que el historial sincronizado al backend sigue disponible por el flujo autorizado, aunque no se restaure mediante Android Backup.

No contar la validación negativa de release como una prueba funcional de producto; es un control de configuración.


## 10. Guard de configuración Release — validación automatizada

El workflow incorpora el job **Release configuration guard (negative + positive)**. Ejecuta `:app:preReleaseBuild` para comprobar que la dependencia `validateReleaseConfiguration` bloquea el build cuando faltan propiedades y permite continuar cuando recibe valores sintéticos completos.

| Escenario | Resultado esperado | Alcance |
|---|---|---|
| Sin propiedades requeridas | FALLA con mensaje específico de API ausente | Demuestra comportamiento fail-closed para el primer requisito |
| Valores sintéticos completos | SUCCESS | Demuestra que la validación acepta una configuración completa |
| Build APK/AAB release firmado | NO EJECUTADO | Requiere configuración real, firma protegida y gates de publicación |
| Conectividad API/Maps/FCM | NO VERIFICADA | Los valores sintéticos no prueban servicios externos |

Registrar el run ID, commit y conclusión del job antes de cambiar el estado de esta matriz. No marcar configuración real de producción como completa por aprobar con valores sintéticos.


---

## 11. Evidencia de validación Release y remediaciones H-02/H-03 — CI #106 (2026-12-04)

- Run: [GitHub Actions #106 / 47417265627](https://github.com/Pipex2110/track-life/actions/runs/47417265627).
- Commit probado: `cc2486e7bb8e18ddaed2cc93324f50ddafe58521`.
- Rama: `import/0.32.19-dev-integrated`.
- Estado global: **COMPLETED / SUCCESS**; 3 jobs de 3 completados correctamente.

| Job / control | Resultado | Qué demuestra |
|---|---|---|
| Backend | SUCCESS | Instalación, compileall y pytest completados. |
| Android | SUCCESS | Unit tests, Lint, build APK debug, build APK AndroidTest y smoke test instrumentado en emulador API 35 completados. |
| Release guard — escenario negativo | SUCCESS | `:app:preReleaseBuild` se bloqueó al faltar configuración requerida, con el mensaje esperado para `LIFETRACK_API_URL`. |
| Release guard — escenario positivo | SUCCESS | La validación aceptó un conjunto completo de valores sintéticos de prueba. |

### Interpretación y límites

- La validación negativa confirma el comportamiento fail-closed del guard para el requisito de API ausente.
- La validación positiva usa exclusivamente valores sintéticos; **no** acredita credenciales, endpoints ni servicios reales de staging o producción.
- No se generó ni publicó un APK/AAB Release firmado.
- La ejecución automatizada valida la compilación debug y las reglas de recursos Android; no sustituye una prueba física de backup, restauración o transferencia de dispositivo.
- No se publican nuevos conteos de pruebas porque el resumen de ejecución consultado no proporcionó un conteo verificable para este run.
- Run #106 es evidencia del commit exacto indicado; los resultados históricos de otras ejecuciones se conservan y no se atribuyen a este commit.

### Estado actualizado de remediaciones y pendientes

| Hallazgo / control | Estado | Pendiente |
|---|---|---|
| H-02 — configuración Release incompleta | MITIGADO EN CÓDIGO; guard automatizado APROBADO | Configuración real y prueba segura con staging; secretos fuera de Git. |
| H-03 — backup de base Room | REGLAS IMPLEMENTADAS; build Android CI APROBADO | Prueba física de backup/restore/device-transfer y comprobación del flujo de sincronización autorizada. |
| H-01 — estado local de rate limiter y WebSocket | ABIERTO | Restringir formalmente a una instancia/proceso hasta incorporar almacenamiento y pub/sub compartidos. |
| H-04 — PostgreSQL, migraciones y servicios externos | ABIERTO | CI con PostgreSQL real/Alembic; contratos y pruebas de integración de SMTP/FCM. |
| H-05 — retención e historial | ABIERTO | Verificar purga de 90 días y documentar/validar semántica de sharing, exportación y borrado. |

### Próxima secuencia

1. Resolver H-01 como restricción de despliegue de una instancia/proceso y añadir un control que impida declarar soporte multiworker/multirréplica antes de Redis/broker compartido.
2. Añadir validación PostgreSQL real y migraciones Alembic para H-04.
3. Revisar job y pruebas de retención para H-05.
4. Ejecutar pruebas físicas de backup/device transfer cuando haya dispositivos disponibles.
5. Validar configuración real de staging sin incorporar secretos al repositorio.


---

## 12. Guard operativo H-01 — despliegue API de una instancia/proceso

Cambio aplicado en la rama de trabajo:
- `backend/Dockerfile` fija explícitamente Uvicorn en `--workers 1`.
- `docker-compose.yml` asigna `container_name: lifetrack-api`, evitando escalar ese servicio con `docker compose --scale api=N`.
- El job backend de CI comprueba ambas restricciones mediante un guard estático.

**Estado de validación:** PENDIENTE de la ejecución CI disparada por este cambio. El guard solo se marca aprobado cuando el job backend correspondiente finalice correctamente.

Límites:
- Esto protege el camino de despliegue definido por Dockerfile + Docker Compose del repositorio.
- No impide que un operador cree contenedores manuales, utilice otro orquestador o conecte varias instancias a bases distintas.
- No habilita escalado horizontal. Rate limiter y WebSocket continúan usando memoria local.
- Antes de escalar se requiere estado compartido para rate limiting y un broker/pub-sub para eventos WebSocket, con pruebas de integración entre instancias.


---

## 13. Resultado final CI #131 — H-01 y PostgreSQL/Alembic (2026-12-04)

- Ejecución: [CI #131](https://github.com/Pipex2110/track-life/actions/runs/47420541778) — run ID `47420541778`.
- Commit probado: `9b24ca93f2eda62d7136e792cf6ff370224bfdf8`.
- Rama: `import/0.32.19-dev-integrated`.
- Evento: pull request.
- Estado global GitHub Actions: **COMPLETED / SUCCESS**; 4 jobs de 4 aprobados.

### Resultados comprobados

| Job / prueba | Resultado | Evidencia |
|---|---|---|
| Backend (SQLite) | SUCCESS | `58 passed, 1 warning`; compileall y guard H-01 aprobados. |
| Backend PostgreSQL + Alembic | SUCCESS | Migraciones desde DB vacía hasta `0005_sos_delivery_claim_lease`; 14 tablas ORM verificadas; restricciones únicas requeridas y transacción PostgreSQL comprobadas; `58 passed, 1 warning`. |
| Android | SUCCESS | Unit tests, Lint, build APK debug, build APK AndroidTest, KVM y smoke test instrumentado en emulador completados. |
| Release configuration guard | SUCCESS | Escenario negativo bloquea configuración incompleta; escenario positivo acepta valores sintéticos completos. |

PostgreSQL usado: `PostgreSQL 16.16`. Los dos avisos reportados por pytest corresponden a cada suite backend (SQLite y PostgreSQL); no se reportaron fallos de pruebas.

### Interpretación y límites

- El pipeline completo de CI #131 está aprobado.
- H-01: el guard de CI verificó el worker único en Dockerfile y el nombre fijo del servicio Compose. La mitigación operativa está validada para el camino de despliegue del repositorio, pero no impide despliegues manuales/externos y no reemplaza Redis/broker compartido. H-01 queda **ABIERTO / MITIGADO OPERATIVAMENTE**.
- H-04: PostgreSQL real en CI, migraciones Alembic desde base vacía y suite backend quedan validados. H-04 queda **PARCIALMENTE CERRADO**: faltan pruebas de integración de SMTP/FCM reales o controladas y pruebas de concurrencia/servicios externos.
- H-02: el guard Release sigue probado con valores sintéticos; configuración real de staging continúa pendiente.
- H-03: reglas de exclusión de backup aprobadas por build/CI; faltan pruebas físicas de backup/restore/device transfer.
- H-05: retención, revocación, exportación y eliminación aún requieren auditoría/pruebas específicas.
- No se declara validación en dispositivos físicos ni preparación para producción. No se generó ni publicó un Release firmado.

### Estado actualizado de la matriz

| Hallazgo | Estado tras CI #131 |
|---|---|
| H-01 | ABIERTO / MITIGADO OPERATIVAMENTE; guard CI aprobado |
| H-02 | MITIGADO EN CÓDIGO; staging real pendiente |
| H-03 | REGLAS IMPLEMENTADAS; prueba física pendiente |
| H-04 | PARCIALMENTE CERRADO; PostgreSQL/Alembic/suite aprobados; SMTP/FCM/concurrencia pendientes |
| H-05 | ABIERTO; siguiente prioridad de auditoría |

La sección 12 de este documento queda actualizada: el guard H-01 descrito allí terminó **SUCCESS** en CI #131.



## H-05 — política aprobada; pruebas aún no implementadas (2026-12-04)

El propietario aprobó opción A para la retención de viajes: al superar 90 días se eliminan los puntos GPS detallados y las coordenadas de inicio/fin de TripSummary, conservando distancia, duración, velocidad media y máxima. El viaje permanece visible en el historial sin ruta detallada.

**No marcar como PASS ni como implementado:** la purga backend actual aún no elimina TripRoutePoint ni sanea coordenadas de TripSummary. Falta inspeccionar almacenamiento Room y sincronización offline para evitar reintroducción de datos vencidos.

Pruebas de regresión requeridas antes de cerrar H-05:
- Corte temporal exacto: antes/en/después de 90 días, usando UTC y timestamps coherentes.
- Viajes vencidos: borrar todos los puntos de ruta y coordenadas de inicio/fin; conservar estadísticas.
- Viajes recientes: conservar ruta y coordenadas.
- Reintentos/colas offline: no reinsertar puntos vencidos tras purga.
- Exportación y endpoints de viajes: coherencia con datos purgados y aislamiento entre usuarios.
- Ejecutar pruebas backend focalizadas; PostgreSQL si se alteran consultas/migraciones; Android focalizado si cambia Room/sync.
- Añadir pruebas de SOS por separado cuando se defina su política.

CI #133 run 47422452301 terminó SUCCESS (4/4 jobs); no valida todavía los criterios H-05 anteriores.


## H-05 — corrección backend en validación (2026-12-04)

Se añadió prueba `test_purge_removes_expired_trip_gps_but_preserves_trip_statistics`: debe comprobar que el viaje antiguo pierde ruta y coordenadas, mantiene distancia/duración/velocidades, y que el viaje reciente conserva coordenadas y ruta. La implementación se encuentra en commits `117bd6925eb6e10ccc4a3c846745ede5393c988d`, `569d398ffa5dada48090e0d1daaecc9555b6c8db` y `1659e6aec06f9fcabe68355fd6ca2599b23e8b07`.

**CI #144** (`47425265385`) estaba QUEUED al registrar esta nota. No marcar esta prueba como aprobada hasta revisar el resultado del job. Pendiente añadir pruebas API de rechazo de reintentos vencidos, exportación y ejecución PostgreSQL, y pruebas Android para Room/outbox.

## H-05 — ampliación de pruebas y correcciones backend posteriores (2026-12-04)

Esta sección sustituye el estado de validación de la nota anterior; conserva CI #144 como antecedente histórico, no como estado vigente.

### Correcciones añadidas
- backend/app/maintenance.py: la purga elimina puntos GPS si su marca temporal venció o si pertenecen a un viaje cuyo inicio superó 90 días. La correlación incluye user_id para impedir que un client_trip_id coincidente de otra cuenta sea afectado.
- backend/app/main.py: la exportación filtra ubicaciones y puntos GPS vencidos incluso si el job periódico de mantenimiento aún no se ejecutó; excluye rutas de viajes vencidos y neutraliza las coordenadas de inicio/fin en la exportación. La consulta de ruta también filtra puntos individuales vencidos.
- backend/tests/test_privacy_and_limits.py: cubre puntos tardíos asociados a viajes vencidos, aislamiento entre propietarios y exportación sin GPS vencido.
- backend/tests/test_sync_api.py: añade regresiones para resumen de viaje vencido sin coordenadas, rechazo no reintentable de rutas vencidas, rechazo de puntos individuales vencidos y rechazo de ubicaciones antiguas aunque el usuario tenga sharing activado.

### Commits
- 87770fc6d828c8ddf9bb570a5677721bc14c3471 — filtros de retención en exportación y rutas.
- 83479d650dbf5c10cd2f617dc7ac37f2252315e8 — purga de todos los puntos GPS de viajes vencidos.
- 5b93056dbe85eb0b3f7c0702ab442779db6c779f — pruebas de purga y exportación.
- 5cc0a7d405c305430231cf7e0fd8bc96ca542df6 — pruebas API de sincronización y rutas vencidas.
- 52903d9fa4e3c17cb25e21120b7060b505acdc71 — aislamiento de purga por propietario.

### Evidencia CI
- CI #152 (47425426224) y CI #153 (47425437657) ejecutaron backend SQLite y PostgreSQL/Alembic con SUCCESS después de corregir los fixtures temporales; estos runs no incluyen las correcciones adicionales enumeradas arriba.
- CI #158 (47426059528) fue iniciada sobre el commit 5cc0a7d y quedó interrumpida/cancelada en jobs no completados al entrar un commit posterior.
- El HEAD actual documentado aquí es 52903d9fa4e3c17cb25e21120b7060b505acdc71. No hay todavía evidencia CI final asociada a este SHA. Las correcciones nuevas permanecen PENDIENTES DE VALIDACIÓN.

### Siguiente gate
Ejecutar CI sobre el HEAD vigente y revisar por separado backend SQLite, PostgreSQL/Alembic, Android, Release guard y resultados globales. No avanzar a Room/outbox Android hasta que backend SQLite y PostgreSQL estén verdes en el commit que contiene estas correcciones.

### Resultado de CI #160 y correcciones del fixture (2026-12-04)

CI #160 (run 47426137962), commit 52903d9fa4e3c17cb25e21120b7060b505acdc71, detectó los mismos dos fallos en SQLite y PostgreSQL:
- La prueba de purga consultaba TripSummary solo por client_trip_id, pero el caso de aislamiento crea ese mismo identificador para dos propietarios. Se corrigió la consulta de la prueba para incluir user_id.
- La prueba de exportación colocaba el punto reciente a solo 1 ms del corte; el tiempo transcurrido entre el cálculo y la exportación podía hacerlo vencer legítimamente. Se amplió el margen temporal del fixture a dos días.

Corrección de pruebas: commit 5c552aeb3f6ff6be16c0dac8691014dd2755a004. La lógica de producción no se relajó ni se cambió el umbral de retención. La nueva ejecución CI para este commit sigue pendiente de confirmación; no marcar PASS.

### Ajuste final de consulta correlacionada (2026-12-04)

La subconsulta de purga de rutas ahora declara explícitamente su correlación con TripRoutePoint y compara conjuntamente user_id + client_trip_id. Esto evita ambigüedad de correlación del ORM entre dialectos SQL. Commit: 1974393835c91a62e3c431ca2610ddeebea29c96. HEAD actual; CI para este HEAD aún no confirmada.

### CI #183 — último fallo de aislamiento del fixture (2026-12-04)

CI #183 (run 47426790237) ejecutó Android y Release guard con SUCCESS. Las suites backend SQLite y PostgreSQL reportaron 61 passed / 1 failed: la última aserción de la prueba de purga todavía contaba por client_trip_id sin incluir user_id, por lo que también contaba el punto válido del segundo propietario. Se corrigió la aserción para comprobar exclusivamente el propietario bajo prueba, sin alterar la purga ni el aislamiento de producción. Commit correctivo: 6c3dd15e59746b9f775c7ad11ff002d89325deed. Revalidación CI pendiente.

### Estabilidad de ejecución CI por commit (2026-12-04)

Las ejecuciones CI #185 y #191 quedaron canceladas antes de completar pruebas. Se detectó que el grupo de concurrencia se basaba únicamente en github.ref con cancel-in-progress=true, lo que permitía que una ejecución nueva del mismo ref cancelara evidencia en curso. Se cambió el grupo para incluir workflow, número de PR/ref y SHA del commit, y se desactivó la cancelación en curso. Así cada commit conserva su ejecución y evidencia independiente. Cambio: .github/workflows/ci.yml, commit 8163fc4a0c8590a209eb287d1b3ddf7a78be2141. La validación completa de este cambio está pendiente.

## H-05 Android — implementación y validación pendiente (2026-12-04)

Se implementó el bloque Android de retención local sobre la política A aprobada:

- Retención local alineada a 90 días para `location_samples`.
- Los viajes completados ya no se eliminan por antigüedad: permanecen en Room y conservan distancia, duración, velocidad media y máxima; se ponen a NULL las coordenadas de inicio/fin al vencer.
- Se añadió mantenimiento transaccional que limpia GPS de la outbox tanto en estado PENDING como FAILED. Las ubicaciones sin timestamp válido se descartan; los lotes de ruta filtran puntos vencidos y se eliminan si no queda ninguno.
- Para no alterar el contrato API de los lotes, el mantenimiento resuelve el viaje padre local a partir de `client_trip_id`, protegiendo también las operaciones históricas.
- Los resúmenes de viajes vencidos permanecen en la cola con métricas, pero sin coordenadas. Las operaciones SOS y las operaciones no GPS no se modifican.
- El OutboxSyncWorker vuelve a ejecutar la limpieza justo antes de enviar, para que un reintento offline no reintroduzca coordenadas vencidas.
- Se programó `LocalRetentionWorker` mediante WorkManager cada 24 horas. No requiere sesión, permiso de ubicación ni TrackingService activo. El mismo mantenimiento sigue disponible durante el seguimiento.
- Se actualizó el texto de política dentro de la app para reflejar 90 días y separar explícitamente la política SOS.

### Pruebas Android añadidas (aún no ejecutadas en CI)

- `LocationRetentionPolicyTest`: ubicación vencida/reciente, timestamp inválido, filtro de lotes, viaje padre vencido, resumen con métricas conservadas, y SOS no alterado.
- `LocalRetentionMaintenanceTest`: base Room en memoria; elimina muestras y lotes GPS vencidos, conserva una muestra reciente, conserva estadísticas y el viaje, sanea coordenadas y mantiene la operación SOS.

**Estado:** IMPLEMENTADO EN CÓDIGO / VALIDACIÓN PENDIENTE. No declarar H-05 Android aprobado hasta ejecutar las pruebas Android afectadas, Lint y builds en CI sobre el commit que contiene estos cambios. La suite backend ya aprobada en CI #199 no se repite por este cambio Android-only.

**Riesgo/alcance pendiente:** la política de retención de coordenadas SOS sigue separada y no se modificó. La limpieza periódica comienza a programarse cuando la app inicia y ejecuta SyncScheduler.schedulePeriodic; WorkManager persiste el trabajo después de esa primera programación.


## H-05 — resultado final de validación (2026-12-04)

**Estado H-05: APROBADO EN CÓDIGO Y CI en la rama de integración.**

| Control | Resultado | Evidencia |
|---|---|---|
| CI #240, commit `52ed324c` | SUCCESS, 4/4 jobs | [Run 47430711955](https://github.com/Pipex2110/track-life/actions/runs/47430711955) |
| CI #249, commit `58fa945c` | SUCCESS, 4/4 jobs | [Run 47433160711](https://github.com/Pipex2110/track-life/actions/runs/47433160711) |
| Backend SQLite | 64 passed | CI #249 y revalidación del commit de pruebas #252 |
| PostgreSQL + Alembic | 64 passed; migración desde base vacía hasta `0005_sos_delivery_claim_lease` | CI #249 y revalidación del commit de pruebas #252 |
| Android unit tests | SUCCESS | CI #249; repetidos y SUCCESS en CI #252 |
| Android Lint | SUCCESS | CI #249; repetido y SUCCESS en CI #252 |
| APK debug / APK AndroidTest | Construidos | CI #249 |
| Smoke instrumentado API 35 | 5 tests ejecutados, SUCCESS | CI #249 |
| Release configuration guard | Negativo y positivo SUCCESS | CI #249 y #252 |

### Cobertura H-05 añadida y aprobada
- Política de 90 días, corte temporal, timestamps inválidos y puntos recientes/vencidos.
- Purga por punto y por viaje padre, incluso si un punto tardío tiene timestamp reciente.
- Conservación de estadísticas y del registro histórico sin mapa.
- Limpieza local Room y outbox PENDING/FAILED; limpieza previa al envío para evitar reenvíos offline.
- Rechazo backend de ubicaciones y rutas vencidas; consulta/exportación filtran datos vencidos aunque mantenimiento aún no haya corrido.
- Aislamiento por propietario en purga y acceso a rutas.
- Configuración fija a 90 días; producción no puede desactivar el mantenimiento periódico.
- SOS no se purga por la regla GPS; se mantiene en exportación y se elimina en el flujo de borrado de cuenta.
- Borrado de cuenta cubre viajes, rutas, SOS y operaciones de sincronización.

El commit `b018f797970008019831821e854cc65eb8e57e40` amplía las pruebas de SOS/exportación/borrado; sus suites backend SQLite y PostgreSQL terminaron con 64 passed cada una. No cambió código Android de producción, cuya validación completa consta en CI #249.

**No repetir** las suites aprobadas por H-05 sin un cambio relacionado o una incidencia concreta. Continúan pendientes, fuera del alcance de H-05, las pruebas físicas Android 10/14/16, servicios reales Firebase/SMTP, infraestructura y staging/producción.



## H-04 — fencing de leases y concurrencia de outbox SOS (2026-12-04)

**Implementación añadida; validación CI pendiente.**

- Se incorpora `claim_token` UUID por entrega, persistido en `sos_notification_deliveries` mediante Alembic `0006_sos_delivery_claim_token`.
- Cada reclamación genera un token nuevo. La recuperación de un lease vencido reemplaza el token anterior.
- El worker solo procesa y finaliza una entrega si conserva el token vigente. La actualización final es condicional por ID, estado `processing` y token; un worker obsoleto no puede sobrescribir al nuevo propietario.
- Los flujos de ACK y resolución/cancelación limpian el token para invalidar cualquier worker que continúe en vuelo.
- Los fallos/reintentos y la aceptación FCM conservan la semántica at-least-once. No se promete entrega exactamente una vez: si FCM acepta y el proceso cae antes del commit, puede existir reenvío; el consumidor debe deduplicar por `event_id`.
- Prueba añadida: simula el reemplazo de token durante la llamada al proveedor y verifica que el worker antiguo no marque la entrega como enviada ni incremente intentos.
- Prueba PostgreSQL añadida: dos workers en hilos y sesiones independientes, con proveedor bloqueado; el segundo worker no debe reclamar ni enviar la misma entrega mientras el primer lease siga vigente.
- La prueba concurrente se omite explícitamente en SQLite y solo se ejecuta en PostgreSQL real.

**Validación pendiente:** compileall, suite backend SQLite, migración Alembic desde base vacía y suite backend sobre PostgreSQL. No declarar H-04 cerrado hasta CI verde y revisión de logs. Servicios SMTP/FCM reales en entorno aislado continúan pendientes.


## H-04 — validación PostgreSQL, migraciones y concurrencia (2026-12-04)

**Estado:** backend SQLite y PostgreSQL validados en CI; H-04 continúa abierto exclusivamente por la integración controlada con proveedores SMTP/FCM reales. La validación Android global de estos runs seguía en ejecución al documentar esta actualización.

### Evidencia sobre el commit `2f7b4ab0140c821f08f096b6865923a6b05a8f2b`

- [CI push #296](https://github.com/Pipex2110/track-life/actions/runs/47441912841): backend SQLite, PostgreSQL + Alembic y Release configuration guard terminaron SUCCESS.
- [CI pull request #297](https://github.com/Pipex2110/track-life/actions/runs/47441921781): backend SQLite, PostgreSQL + Alembic y Release configuration guard terminaron SUCCESS.
- Backend SQLite: **72 passed, 4 skipped, 1 warning**. Los cuatro skips son las pruebas de concurrencia/estado durante envío que requieren PostgreSQL real.
- Backend PostgreSQL 16: **76 passed, 1 warning**. Las pruebas PostgreSQL específicas sí se ejecutaron.
- Los dos jobs PostgreSQL validaron el esquema con Alembic `0006_sos_delivery_claim_token`, 14 tablas ORM, columnas de lease/fencing, índice de `claim_token`, constraints únicos y transacción real.
- La migración `0006` se probó en ambos sentidos: downgrade a `0005`, comprobación de eliminación de columna e índice `claim_token`, upgrade a head y nueva verificación del esquema.
- Release configuration guard: escenario negativo y positivo SUCCESS en ambos runs.

### Correcciones y cobertura añadida

- `backend/scripts/verify_postgres.py` actualizado para esperar `0006` y validar `claim_token` (VARCHAR(36), nullable) y su índice no único.
- Migración `0006` reforzada: columna e índice se inspeccionan de forma independiente; downgrade comprueba existencia antes de eliminar.
- CI añade prueba de downgrade/re-upgrade y comprueba que no quede el índice tras downgrade.
- El worker ahora recupera filas antiguas `processing` cuyo `claimed_at` sea NULL. Antes, la comparación `NULL <= lease_expired` no era verdadera en SQL y esas filas podían quedar bloqueadas indefinidamente.
- Prueba parametrizada para lease vencida y lease heredada sin timestamp.
- Prueba PostgreSQL de takeover real: el segundo worker recupera una lease vencida mientras el primer proveedor sigue bloqueado; el worker obsoleto no altera el estado ni elimina tokens FCM inválidos.
- Prueba PostgreSQL de dos workers que verifica que una lease activa no genera un segundo envío.
- Pruebas PostgreSQL parametrizadas para ACK y resolución mientras el envío está en curso; el worker antiguo no puede revertir la transición ni ejecutar efectos secundarios sobre tokens.
- Las pruebas de adaptadores SMTP/FCM con mocks permanecen como pruebas de contrato; no equivalen a un envío real a proveedores externos.
- Se conserva la semántica FCM **at-least-once**. No se promete exactly-once; los clientes deben deduplicar por `event_id`.

### Pendientes y límites

- SMTP real: pendiente de prueba en un entorno aislado con servidor/cuenta de prueba.
- FCM real: pendiente de proyecto Firebase de staging y credenciales de servicio de prueba. No se utilizaron credenciales productivas ni se simularon resultados reales.
- Android CI en los runs #296/#297: seguía en ejecución al momento de esta actualización; consultar los jobs antes de declarar CI global SUCCESS.
- Advertencia no bloqueante observada en backend: deprecación de `anyio.abc.BlockingPortal` referenciada por Starlette TestClient. No se ocultó ni se suprimió.
- H-04 no se declara cerrado hasta ejecutar y revisar SMTP/FCM reales en staging y obtener CI global final sobre el commit de integración.


## H-04 — preparación de pruebas reales SMTP/FCM en staging (2026-12-04)

**Estado: PREPARADO / EJECUCIÓN REAL PENDIENTE.**

- Se añadió `backend/scripts/test_notification_providers.py`, un probe manual con doble opt-in. Exige `ENVIRONMENT=staging`, `LIFETRACK_ALLOW_REAL_PROVIDER_TESTS=yes` y `--confirm-send`.
- SMTP limita el envío a un destinatario incluido en `LIFETRACK_TEST_EMAIL_ALLOWLIST` y exige STARTTLS.
- FCM se limita a un token individual; comprueba que el proyecto del service-account coincide con el ID esperado y omite `event_id`/campos SOS para no generar ACK SOS.
- Se añadió la guía `docs/PRUEBAS_PROVEEDORES_EXTERNOS_H04.md` con recursos requeridos, configuración local, comandos manuales, salvaguardas y criterios de aceptación.
- Se documentaron las variables de staging en `backend/.env.example`; no se agregaron credenciales, tokens ni destinatarios reales.
- El probe no se ejecuta en CI. CI sigue validando los adaptadores con mocks; no se ha enviado correo ni push real.

**Bloqueo actual:** faltan una cuenta/sandbox SMTP de pruebas, una bandeja allowlisted, un proyecto Firebase staging, service account de staging y token de un dispositivo Android de staging. Se requiere autorización expresa antes de ejecutar cada envío externo.

H-04 permanece ABIERTO hasta confirmar recepción SMTP y visualización FCM, conservar evidencia saneada y revisar CI global. PR #3 permanece draft y sin fusionar.


---

## Evidencia consolidada — CI #316 / #317 (2026-12-04)

HEAD probado: `a880b6cdd979454a5f47e55b5a1930844eaa468e`.

- [CI #316 push](https://github.com/Pipex2110/track-life/actions/runs/47444191818): SUCCESS, 4/4 jobs.
- [CI #317 pull_request](https://github.com/Pipex2110/track-life/actions/runs/47444200032): SUCCESS, 4/4 jobs.
- Backend: SUCCESS (compileall, suite SQLite y guard single-process).
- PostgreSQL + Alembic: SUCCESS (PostgreSQL 16, migración limpia, verificación de esquema, downgrade/re-upgrade de fencing y suite PostgreSQL).
- Android: SUCCESS (Wrapper, unit tests, Lint, APK debug, APK AndroidTest y smoke instrumentado en emulador).
- Release configuration guard: SUCCESS en casos negativo y positivo con valores sintéticos.
- Java usado en CI: 17. Gradle Wrapper: 8.9 con checksum SHA-256 fijado.

### Interpretación y límites
Esta evidencia aprueba los jobs automatizados sobre el HEAD indicado. No acredita pruebas en teléfonos físicos, despliegue real, credenciales de producción, recepción de notificaciones reales ni configuración de una sesión interactiva de Codespaces.

### Decisión SMTP — congelado
Desde 2026-12-04, el propietario decidió congelar la prueba SMTP real. No configurar proveedor/servidor, no contratar servicio y no enviar correo. Se conserva el probe y su runbook; los tests SMTP con mocks siguen siendo pruebas de contrato y no equivalen a entrega real. No contabilizar SMTP como aprobado.

FCM real permanece pendiente de proyecto Firebase de staging, token de dispositivo de pruebas y autorización expresa antes del envío.

## CI #681 — validación Android y backend (2026-12-10)
- Run: 48446175370, commit f6d3c8f95dfbd9e152430479881f9b9f34638224.
- Resultado global: SUCCESS, 4/4 jobs.
- Backend SQLite y PostgreSQL/Alembic: SUCCESS; downgrade/re-upgrade de migración SOS: SUCCESS.
- Android unit tests, Room schema export, Lint, debug APK, instrumentation APK y smoke test en emulador: SUCCESS.
- Guard de configuración y firma Release: SUCCESS con configuración sintética.
- La posterior corrección para incluir coordenadas SOS en la exportación personal todavía no está cubierta por este run; requiere CI nuevo.
