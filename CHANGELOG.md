## Unreleased — serialización de broadcasts y revocación WebSocket (2026-12-09)
- Corregida una carrera en la que un broadcast podía conservar una referencia a un socket y terminar de enviar después de que la conexión se retirara del mapa de conexiones.
- Se añadieron bloqueos de envío por socket. La revocación retira primero la conexión y espera cualquier envío ya iniciado antes de cerrar y completar la operación; los broadcasts posteriores vuelven a comprobar que el socket sigue registrado.
- La coordinación se aplica a expulsión/salida, cierre global de sesiones, revocación de una sesión y eliminación de círculo. Los envíos lentos no bloquean sockets de otros círculos.
- `hub.leave()` ahora espera la finalización de cualquier envío en curso antes de terminar la limpieza del socket.
- Añadida prueba determinista parametrizada para los cuatro caminos de revocación, bloqueando el envío en curso y verificando que no haya entregas posteriores.
- CI #654 (run `48351178010`, commit `f16fc355a28bb3c8ee13d7406de3c6d093f3f9b9`) terminó SUCCESS, 4/4 jobs, incluyendo backend SQLite, PostgreSQL/Alembic, Android unit/Lint/build APK debug+instrumentación/smoke test en emulador y Release guard. Esta ejecución valida el HEAD anterior a esta corrección; la validación del nuevo cambio queda pendiente de CI.
- No se habilita despliegue multiinstancia ni se declara certificación de producción.

## Unreleased — reserva atómica de capacidad WebSocket (2026-12-09)
- Corregida la carrera de capacidad en `LiveHub.join()`: cada handshake reserva su cupo antes del primer `await`, y las reservas pendientes cuentan contra los límites por círculo y global.
- Si el handshake falla o se cancela, la reserva se libera; si se excede la capacidad, el socket se rechaza con código 1013.
- Añadidas pruebas para competencia por el límite de un círculo, competencia por el límite global y liberación de reservas ante fallo de aceptación.
- Validación automatizada de este cambio pendiente de CI; no se declara aprobada hasta completar el workflow.

## Unreleased — serialización de uniones y eliminación de círculos (2026-12-09)
- La unión mediante invitación ahora bloquea primero la fila del círculo y después la invitación, con revalidación tras adquirir los bloqueos.
- La eliminación bloquea la misma fila del círculo antes de tomar la lista de miembros; una unión concurrente termina antes de la eliminación o se rechaza si el círculo ya fue eliminado.
- Se evita que una unión iniciada durante la eliminación quede fuera de la instantánea de miembros cuyos sockets deben revocarse.
- Añadida prueba de concurrencia real PostgreSQL que mantiene el bloqueo de eliminación mientras una unión intenta continuar y verifica que no se recree la membresía.
- CI #649 (run `48346400731`, HEAD `e1b88be2322135218bff09b48c57e0c58739506c`) completada con SUCCESS: backend SQLite, backend PostgreSQL/Alembic, guard de configuración Release, Android unit tests, Lint, APK debug, APK instrumentado, smoke test en emulador y verificación del reporte instrumentado.
- Artefactos conservados: `lifetrack-android-debug`, `android-test-reports`, `backend-test-results`, `backend-postgres-test-results` y `room-schema-snapshots` (retención indicada por GitHub hasta 2027-03-09).
- La CI valida compilación y smoke instrumentado, pero no sustituye pruebas manuales de interacción del panel ni pruebas en emuladores Android 10/14/16 locales o dispositivos físicos.

## Unreleased — panel inferior adaptable del mapa (2026-12-09)
- El mapa abre con el panel familiar en modo compacto para conservar más superficie cartográfica.
- Se incorporan alturas compacta/expandida con transición y gesto vertical en un tirador táctil ampliado.
- SOS se integra en el encabezado del panel y deja de depender de una posición fija respecto al borde inferior.
- La lista de miembros, estados, ubicación propia y estadísticas se consulta al expandir el panel.
- CI Android del nuevo commit pendiente. La interacción real, distribución en pantallas pequeñas y ausencia de solapamientos requieren validación en emuladores Android 10/14/16; no se declaran probadas todavía.

## Unreleased — rate limiting de operaciones sensibles de cuenta (2026-12-09)
- Aplicado el limitador existente a vinculación Google, cierre de sesión, cambio de contraseña y eliminación de cuenta.
- Añadida prueba de regresión: intentos fallidos de contraseña actual quedan limitados y responden HTTP 429 al superar el umbral.
- No se confía en encabezados de IP arbitrarios ni se configura forwarded-allow-ips global; el despliegue actual es una instancia y el proxy de confianza debe definirse al instalar la infraestructura real.

## Unreleased — cierre de carreras de revocación WebSocket (2026-12-09)
- La expulsión de miembros, salida voluntaria y eliminación de cuenta ahora serializan la revocación con el mismo bloqueo por usuario que valida y registra conexiones WebSocket.
- La eliminación de un círculo adquiere los bloqueos de todos sus miembros en orden estable, vuelve a validar la propiedad y cierra las conexiones antes de liberar los bloqueos.
- Añadidas pruebas de regresión que verifican que la desconexión ocurre dentro de la sección protegida por el bloqueo de sesión.
- Esta protección es válida para la topología actual de una sola instancia/proceso; no sustituye un broker compartido si se habilitan varias réplicas.

## Unreleased — auditoría de permisos y abuso de operaciones (2026-12-09)
- Corregida la jerarquía de miembros: un administrador ya no puede expulsar a otro administrador; solo el propietario puede hacerlo. Se mantiene la prohibición de expulsar al propietario.
- Añadido límite por IP a la creación de círculos y emisión de tickets WebSocket, reutilizando el limitador existente.
- Añadido límite SOS de cinco eventos por minuto y cuenta, compartido entre el endpoint directo y las operaciones SOS recibidas por sincronización offline. Las operaciones de ubicación y rutas no consumen este cupo.
- Pruebas de regresión para jerarquía owner/admin, rate limit de creación de círculos, rate limit SOS por usuario y ruta SOS offline.
- Hallazgos residuales documentados: rate limiter y LiveHub son locales al proceso; producción sigue limitada a un worker/una instancia. Para escalar se requiere almacenamiento/limitador compartido y pub/sub. La IP real depende de proxy de confianza configurado correctamente; no se habilita confianza global de X-Forwarded-For.
- CI de esta auditoría pendiente; no se declara cerrada hasta completar backend, PostgreSQL y Android CI.

## Unreleased — protección contra abuso de invitaciones (2026-12-09)
- Aplicado el límite de intentos por IP a la creación de invitaciones y a los intentos de unirse mediante código.
- Añadida prueba que verifica el bloqueo HTTP 429 tanto para creación repetida como para adivinación de códigos inválidos.
- Se conserva el requisito de pertenencia y rol owner/admin para crear invitaciones, así como el uso único y almacenamiento mediante hash del código.
- Validación CI de esta ampliación pendiente.

## Unreleased — recuperación de cuentas ante fallos SMTP (2026-12-09)
- Los endpoints de verificación de correo y recuperación de contraseña invalidan el código recién emitido cuando el adaptador SMTP informa que no pudo entregarlo.
- Se conserva la respuesta genérica y el mismo estado HTTP para cuentas existentes y no existentes; no se revela la disponibilidad de SMTP ni la existencia de la cuenta.
- Añadida prueba parametrizada de regresión para ambos flujos con fallo de entrega, incluyendo la comprobación de que el código no queda activo.
- Los tests de adaptador SMTP ya cubren configuración ausente y fallo del proveedor sin enviar correos reales.
- Validación CI de esta corrección pendiente; no se ha probado un proveedor SMTP real ni se ha configurado uno.

## Unreleased — verificador PostgreSQL alineado con Alembic 0009 (2026-12-09)
- CI #636 aplicó correctamente la migración `0009_google_identity`, pero el verificador PostgreSQL seguía exigiendo la revisión anterior `0008_hash_invite_codes`.
- Actualizado `backend/scripts/verify_postgres.py` para exigir la revisión head `0009_google_identity` y comprobar las columnas requeridas de `google_identities`.
- El verificador también exige los índices únicos de `user_id` y `subject` con sus nombres y columnas esperados.
- Esta corrección elimina la discrepancia detectada; queda pendiente confirmarla con una nueva ejecución CI PostgreSQL. No se declara validada hasta que el job termine correctamente.

## Unreleased — idempotencia de migración de identidad Google (2026-12-09)
- CI #634 detectó que `google_identities` podía existir antes de aplicar Alembic `0009_google_identity` en el job PostgreSQL.
- La migración ahora reconoce una tabla precreada por los caminos de bootstrap, valida que estén presentes las columnas requeridas y crea de forma independiente los índices únicos ausentes.
- El downgrade comprueba la existencia de tabla e índices antes de eliminarlos.
- La corrección queda pendiente de revalidación en PostgreSQL desde una base limpia; no se declara aprobada hasta que CI complete migraciones y suite.

## Unreleased — CI del PR #5 y validación de integración (2026-12-09)
- El workflow CI ahora se ejecuta también cuando un pull request tiene como rama base `work/maplibre-migration`, que es la base de integración del PR #5.
- Se mantiene la validación por push limitada a `develop` y `main`, evitando ejecuciones duplicadas en ramas de trabajo.
- Corregido el paso de validación de sintaxis Bash para ejecutar ambos scripts como comandos separados dentro de un bloque explícito.
- La ejecución CI del HEAD actualizado queda pendiente; el cambio de configuración por sí solo no constituye evidencia de compilación ni de pruebas aprobadas.

## Unreleased — recuperación de cuentas y corrección de errores HTTP (2026-12-09)
- El registro que recibe HTTP 409 por correo ya utilizado muestra: “Esta cuenta ya está creada. ¿Deseas recuperarla?”.
- Se incorpora la acción “Recuperar cuenta”, que solicita el flujo de restablecimiento existente para el correo introducido, sin crear cuentas duplicadas.
- La recuperación depende de que el servicio de correo transaccional/SMTP esté habilitado; su entrega real sigue pendiente de configuración y prueba.
- Se conserva la protección HTTP 429 y el mensaje simplificado “Demasiados intentos. Vuelve a intentarlo más tarde.”.
- Corregido el mapeo Kotlin de errores 409/429 para evitar un `return` no permitido dentro de una función con cuerpo expresivo.
- Validación Android (compilación, pruebas unitarias y comprobación visual): PENDIENTE. No se declara este flujo aprobado hasta completar esas verificaciones.

## Unreleased — mensajes de autenticación más claros (2026-12-09)
- Los errores HTTP 429 en los flujos de autenticación se presentan como: “Demasiados intentos. Vuelve a intentarlo más tarde.”, sin exponer el cuerpo técnico de la API.
- Inicio de sesión, registro y Google Sign-In usan el mapeo de mensajes de usuario para errores de API y conectividad.
- El limitador del servidor sigue activo (10 solicitudes de autenticación por IP en una ventana deslizante de 60 segundos); no se elimina ni se debilita la protección contra intentos automatizados.
- Pendiente: compilar y probar los mensajes en Android. Si el registro sigue bloqueado tras varios minutos sin nuevos intentos, revisar logs del backend/proxy y la IP observada por el limitador; no aumentar el límite sin evidencia.


## Unreleased — acceso inicial y recuperación de Google Sign-In (2026-12-08)
- El acceso con Google intenta primero Credential Manager y, ante NoCredentialException, recurre al flujo explícito GetSignInWithGoogleOption para usuarios sin credencial coincidente.
- El flujo de vinculación de Google reutiliza la misma estrategia.
- Antes de autenticar, ProfileScreen oculta las pestañas Cuenta, Círculos/SOS y Privacidad; solo muestra el apartado Acceso.
- Pendiente: compilar este nuevo HEAD, probar Google en emulador con Google Play Services/cuenta disponible y verificar el resultado de token contra el backend. La animación articulada de las patas del gato sigue pendiente de integrar con recursos gráficos separados.
## Unreleased — corrección de compilación Kotlin (2026-12-09)
- Corregido el import de `rememberInfiniteTransition` para usar `androidx.compose.animation.core`.
- Movidos los estados `circleBusy` e `inviteBusy` al ámbito de `CircleAndSafetyPanel`, donde se utilizan para bloquear envíos duplicados y mostrar progreso.
- Compilación local posterior al arreglo y validación visual en emuladores: PENDIENTES.

## Unreleased — mascota: reacción al campo de contraseña (2026-12-09)
- La mascota activa la pose de cubrirse los ojos al enfocar el campo de contraseña, incluso antes de escribir.
- Mantiene la pose mientras hay contraseña escrita; al mostrar la contraseña vuelve a una expresión visible.
- La transición visual utiliza los estados animados existentes de Compose. Validación visual y compilación Android pendientes.

## Unreleased — acceso, Google, círculos y rediseño visual (2026-12-09)
- Se añadió acceso obligatorio: sin sesión, la app abre la pantalla de registro/inicio de sesión y oculta la navegación hacia mapa, viajes y actividad.
- Se integró Android Credential Manager para Google ID token, validación de audiencia/firma en backend, sesiones Life Track y vinculación explícita de cuentas existentes.
- Se agregó la tabla `google_identities`, migración Alembic `0009_google_identity` y pruebas de regresión de autenticación Google y creación de círculos.
- Se hizo funcional el control SOS del mapa con triángulo de advertencia rojo y confirmación antes de enviar.
- El panel familiar del mapa adopta la paleta oscura de Life Track y ahora se puede expandir/colapsar arrastrando su asa; la mascota tiene movimiento continuo suave durante el acceso, además de cambios de expresión por estado.
- Se hizo determinista la recarga de círculos y miembros después de crear/unirse/salir/eliminar; se selecciona el círculo al unirse, se bloquean dobles envíos al crear y generar invitaciones, y se conservan errores visibles cuando el backend no responde.
- Validación de compilación, pruebas backend y ejecución en Android 10/14/16: PENDIENTE. No declarar autenticación/círculos listos hasta ejecutar pruebas y verificar con el backend real.
- La animación articulada de la mascota fiel a la foto original queda pendiente de recibir la imagen de referencia original; la animación actual es movimiento continuo del arte existente, no un GIF ni una animación por partes.

## Unreleased — rediseño de pantalla de círculos (2026-12-08)
- La pantalla del mapa adopta una composición inspirada en la referencia proporcionada: mapa a pantalla completa, controles flotantes y panel inferior claro con esquinas superiores redondeadas.
- El panel inferior muestra círculos disponibles, estado de conexión, alertas SOS activas, integrantes, batería y antigüedad de ubicación; conserva un resumen de ubicación propia y estadísticas.
- Los marcadores del mapa siguen usando las ubicaciones reales disponibles; los avatares del panel usan iniciales mientras no exista un sistema de fotos de perfil.
- La equivalencia visual y funcional completa con la referencia, así como compilación y pruebas en Android 10/14/16, quedan pendientes de validación local. Los controles de SOS/ajustes todavía requieren conexión a sus flujos funcionales antes de considerarse terminados.

## Unreleased — rediseño de pantalla principal del mapa (2026-12-09)
- Reorganizada la pantalla principal con prioridad al mapa: encabezado compacto, estado familiar reducido y una sola tarjeta inferior para ubicación propia y estadísticas.
- Eliminada la repetición visual entre la tarjeta de actividad y la tarjeta “Mi ubicación”; el estado GPS, precisión, actividad, viajes, distancia y seguimiento quedan agrupados.
- El estado sin sesión/círculo deja de ocupar un bloque de gran altura; se conserva el acceso a círculos, errores y alertas SOS.
- Validación de compilación y revisión visual en Android 10/14/16: PENDIENTE. No se declara terminado hasta probar en emuladores.

## Unreleased — estabilidad del renderizador MapLibre (2026-12-08)
- Sustituido el artefacto OpenGL exclusivo por `android-sdk-vulkan-opengl:13.8.0`, que incorpora ambos backends y permite autodetección de Vulkan con fallback a OpenGL ES.
- Motivo: el emulador Android 10 reportó `SIGSEGV` dentro de `libmaplibre.so` durante `MapRenderer.render()`, acompañado de errores OpenGL `0x500`.
- Se conserva `MapLibre.getInstance(context)` sin forzar backend; la selección se realiza una vez por proceso según las capacidades que declara el dispositivo.
- El artefacto multi-backend incrementa el tamaño frente a un backend único (estimación del proveedor: ~10 MB); medir el APK generado.
- Validación de compilación, instalación, arranque y renderizado en Android 10: PENDIENTE. No se considera corregido hasta superar la reproducción original; validar también Android 14 y 16 después.
 
## Unreleased — actualización de Room para KSP2 (2026-12-08)
- Actualizados el plugin Gradle de Room, room-runtime, room-ktx y room-compiler de 2.6.1 a 2.7.2, manteniendo todos los artefactos en la misma versión.
- El cambio aborda el fallo conocido `unexpected jvm signature V` del procesamiento KSP de métodos DAO suspend con retorno Unit, corregido en versiones posteriores de Room.
- Kotlin 2.2.10 y KSP 2.2.10-2.0.2 se mantienen alineados con los metadatos de MapLibre 13.8.0.
- Compilación local y pruebas de Room/migraciones tras la actualización: PENDIENTES; no se declara validado hasta recibir resultados.

## Unreleased — compatibilidad Kotlin/MapLibre (2026-12-08)
- Alineados Kotlin Android y Compose Compiler Plugin a 2.2.10, junto con KSP 2.2.10-2.0.2, para procesar los metadatos Kotlin 2.2 publicados por MapLibre Native Android 13.8.0.
- Se conserva AGP 8.7.3 y Gradle 8.9; ambos están dentro del rango de compatibilidad documentado para Kotlin 2.2.10.
- Compilación local tras el ajuste: PENDIENTE. No se declara resuelto hasta que el usuario confirme el resultado de `assembleDebug`.

## Unreleased — migración inicial a MapLibre (2026-12-08)
- Sustituido Google Maps Compose por MapLibre Native Android 13.8.0 con backend OpenGL ES para ampliar compatibilidad de dispositivos.
- El mapa base utiliza el estilo oscuro público de OpenFreeMap; no requiere cuenta, API key ni facturación. Se conserva la atribución automática de MapLibre a OpenFreeMap, OpenMapTiles y OpenStreetMap.
- Migrados el mapa principal y el mapa de detalle de viajes, con marcadores propios/familiares y rutas; el detalle conserva la segmentación por velocidad.
- Se conserva Google Play Services Location (Fused Location Provider): esta migración cambia únicamente la cartografía, no el sistema de ubicación ni su política de batería.
- Eliminada la dependencia, metadata y validación de clave de Google Maps.
- Validación de compilación, Lint, pruebas instrumentadas y visualización en emuladores: PENDIENTE. No se declara la migración terminada ni apta para publicación.

## Unreleased — movimiento de mascota en autenticación (2026-12-08)
- Se añadió movimiento Compose dirigido por estado para la mascota de acceso: transición de poses, desplazamiento horizontal suave durante la escritura del correo, inclinación/escala al introducir contraseña y reacción de éxito.
- La animación solo cambia cuando cambia el estado o el correo; no usa bucles infinitos ni sondeo continuo.
- Limitación conocida: los recursos actuales son ilustraciones completas. El desplazamiento simula seguimiento, pero no mueve pupilas de forma independiente; el gesto de cubrirse usa la ilustración de contraseña existente con transición animada. Para fidelidad completa hacen falta capas/recursos separados del gato original.
- Pendiente compilar y probar en emuladores API 29, 34 y 36; no se declara validado hasta pasar CI y prueba visual.

## Unreleased — aislamiento de Activity Recognition (2026-12-05)
- ActivityCache deja de ser un singleton global sin identidad: ahora conserva un snapshot asociado a un scope de cuenta/guest.
- ActivityRecognitionReceiver etiqueta eventos con la sesión actual; TrackingService consume únicamente el scope con el que inició y limpia su snapshot al detenerse.
- Añadida prueba instrumentada de aislamiento A/B y limpieza independiente.
- Commit: `074de9ffe68dc4ff9279b6353316f6e06bc52a26`; CI pendiente.

## Unreleased — endurecimiento de sincronización y consentimiento SEC-13 (2026-12-05)
- El scheduler periódico de outbox queda ligado a un subject inmutable y con nombre único por cuenta; se cancela el trabajo global legacy sin identidad.
- Outbox rechaza trabajos sin account ID y vuelve a comprobar la sesión antes de transmitir y antes de aplicar respuestas a la cola.
- TrackingService consulta el consentimiento de ubicación mediante la misma clave namespaced por cuenta que AccountRepository.
- Los refrescos de consentimiento de círculos usan la sesión capturada y no guardan resultados tardíos en la caché de otra cuenta.
- Añadida prueba unitaria de claves de consentimiento por cuenta y endurecida la prueba del guard de outbox.
- Commit de código: `932e5c97b3e049101775ee20fdd09bec2e67e45c`; CI pendiente. SEC-13 no se cierra con estos cambios.

## Unreleased — aislamiento local SEC-13 y pruebas de migración (2026-12-05)
- Añadido `AccountDatabaseProvider`: base Room por subject autenticado con nombre SHA-256; `lifetrack.db` queda preservada como legacy aislada, sin reasignación automática.
- MainActivity cambia de ámbito al iniciar/cerrar sesión, cambio de contraseña o eliminación de cuenta; detiene el TrackingService del perfil anterior.
- TrackingService queda ligado a la identidad inicial y se detiene si cambia la sesión.
- AccountRepository, Outbox, TripReconciliation y LocalRetentionWorker usan bases por cuenta; la retención recorre legacy, guest y cuentas sin requerir login. Los jobs one-shot verifican el subject que los programó.
- ActivityStateStore y caché de compartición namespaced por cuenta.
- Backup excluye las bases Room, el DataStore de estado y la caché de compartición.
- Añadidas pruebas instrumentadas A/B/legacy, aislamiento de GPS/viajes/alertas/lugares/outbox, DataStore y retorno A→B→A.
- Añadida prueba instrumentada de migraciones 1–5 hacia v6 con fixtures SQL reconstruidos. No se presentan como snapshots Room históricos; los JSON 1–5 originales siguen pendientes.
- Run [47489657227](https://github.com/Pipex2110/track-life/actions/runs/47489657227): unit tests Android, Room export, Lint, debug/test APK, backend, PostgreSQL y Release guard aprobaron. Smoke: 11/12 instrumentadas; migración 1–5→6 y launch smoke pasaron. Se corrigió el test del catálogo Room (apertura lazy antes de databaseList()); falta nueva ejecución verde. No cerrar SEC-13 hasta validar el nuevo smoke y auditoría final.
- Corregido el arranque del emulador: la espera de `sys.boot_completed` se movió a un script Bash dedicado porque el runner separa las líneas del bloque `script`.

## Unreleased — revalidación de esquema y CI parcial (2026-12-05)
- En el commit `178a5539ce502016b58bbddc3916c0f79cc9b344`, el run PR [47485712957](https://github.com/Pipex2110/track-life/actions/runs/47485712957) volvió a generar Room v6 y verificó igualdad semántica con el JSON versionado.
- Artefacto `room-schema-snapshots` ID `15918532214`: ZIP SHA-256 `5b055e4418ecdaafb422c14cddfbb7d748fdf4ff2a494af34c2ad5e56949b771`; JSON extraído SHA-256 `84610fd258ce065bce6dc7eb454fdcc602ca61bdb4d15f7d12275ca63d83a496`.
- Android unit tests, export/compare de Room y conservación del artefacto: SUCCESS. Backend, PostgreSQL + Alembic y Release guard: SUCCESS. Android Lint seguía en ejecución; compilación debug y smoke instrumentado pendientes al corte. No declarar CI global aprobada.
- SEC-13A sigue abierto por fixtures históricos 1–5 y pruebas de migración. Sin cambios de esquema productivo, merge ni APK/AAB oficial.

## Unreleased — auditoría y mejoras de calidad del 2026-12-05

- Snapshot Room v6 generado por Room Gradle Plugin 2.6.1, recuperado del artefacto CI e incorporado al repositorio en `app/schemas/com.lifetrack.app.data.LifeTrackDatabase/6.json`.
- Inspección: seis entidades, identityHash presente y cero claves foráneas declaradas. `location_samples.tripId` es nullable y representa una relación lógica, no una FK; se corrigieron las notas de auditoría/ADR para reflejarlo.
- CI compara el esquema generado con el snapshot versionado mediante igualdad JSON semántica, para detectar deriva no revisada.
- CI evita duplicar push + pull_request en ramas de trabajo; valida PR hacia `develop`/`main` y pushes directos a ramas protegidas.
- Smoke test del run [47484445565](https://github.com/Pipex2110/track-life/actions/runs/47484445565): 9 pruebas instrumentadas finalizaron en emulador API 35; 58 unit tests Android, Lint, compilaciones debug/AndroidTest y los cuatro jobs del workflow aprobaron.
- Backend: 91 passed / 5 skipped; PostgreSQL + Alembic: 96 passed; guard de configuración Release: SUCCESS.
- Se añadió validación explícita de `sys.boot_completed`, verificación de XML instrumentado no vacío y sin fallos, y carga de reportes conectados. Estas nuevas puertas están pendientes de CI del HEAD actual.
- No se cambiaron entidades ni migraciones de producción. Fixtures Room históricos 1–5 y migración SEC-13 siguen pendientes. Sin merge, Release ni APK/AAB oficial.

## Unreleased — corrección exportación Room con plugin oficial (2026-12-05)
- CI: el artefacto de esquemas Room ahora recoge JSON de forma recursiva bajo `app/schemas`, alineado con la salida jerárquica del plugin; el guard Release registra diagnóstico Gradle `--info` para distinguir fallos de resolución de plugins de fallos reales de configuración.
- La primera CI confirmó que KSP ejecutaba Room y generaba implementaciones, pero no exportaba JSON con la configuración directa anterior.
- Se adopta Room Gradle Plugin 2.6.1 y `room.schemaDirectory("$projectDir/schemas")`, con salida de esquema declarada y gestionada por Gradle.
- La verificación CI busca el esquema v6 dentro de la estructura real de salida y valida el JSON; queda pendiente demostrarlo en CI.
- El snapshot Room v6 auténtico se recuperó del artefacto CI y se versionó en `app/schemas/com.lifetrack.app.data.LifeTrackDatabase/6.json`; fixtures históricos 1–5 siguen pendientes. SEC-13 permanece abierto; no se modificaron entidades ni migraciones.

## Unreleased — preparación SEC-13A y exportación de Room (2026-12-05)
- Activado `exportSchema = true` en `LifeTrackDatabase` (Room versión 6) y configurada la salida KSP en `app/schemas`.
- CI comprueba recursivamente la exportación Room v6 y conserva `app/schemas/**/*.json` como artefacto; el snapshot v6 ya está versionado en `app/schemas/com.lifetrack.app.data.LifeTrackDatabase/6.json`.
- Añadida la guía `docs/SEC13A_ESQUEMAS_ROOM.md` con la secuencia obligatoria para validar fixtures históricos y migraciones 1→6.
- El snapshot v6 se generó en CI, se recuperó y se incorporó al repositorio; faltan fixtures históricos y pruebas de migración.
- No se modificaron entidades, DAO ni migraciones; no se reasignaron ni borraron datos legacy. SEC-13 sigue abierto.
- Sin merge de PR #3, sin cambios en `main`, sin Release ni APK/AAB oficial.

## Unreleased — ampliación de auditoría SEC-13 (2026-12-05)
- Documentado el inventario completo de aislamiento local: Room global, viajes, muestras GPS, alertas, historial, lugares frecuentes y DataStore de actividad/seguimiento.
- Confirmado que la outbox tiene partición por cuenta, pero no compensa el resto del almacenamiento compartido.
- Registrados puntos de acceso, riesgos de workers/retención, estrategia de migración y matriz A→B→A en `docs/AUDITORIA_SEC13_AISLAMIENTO_LOCAL.md`.
- SEC-13 permanece ABIERTO. No se modificó el esquema ni se reasignaron/borraron datos legacy.
- Sin merge de PR #3, sin cambios en `main`, sin Release ni APK/AAB oficial.

## Unreleased — SEC-12 sesión compare-and-set y auditoría SEC-13 (2026-12-05)

- SessionStore ahora serializa las mutaciones entre instancias del proceso y ofrece rotación/eliminación compare-and-set contra la pareja access/refresh original.
- AccountRepository evita que refresh tardío, logout, cambio de contraseña o eliminación de cuenta borren/sobrescriban una sesión posterior. Fallos transitorios de refresh ya no eliminan credenciales.
- Eliminación de cuenta borra solo operaciones outbox del usuario eliminado; registro FCM asíncrono comprueba que la sesión solicitante siga vigente.
- OutboxSyncWorker y SosAcknowledgementWorker fijan el token de la instantánea inicial; solo guardan tokens renovados o limpian credenciales si la sesión sigue coincidiendo.
- Se añade SessionStoreConcurrencyTest para comparar instantáneas y detectar cambios de cuenta/rotación. La cobertura de integración de carreras con Android Keystore y red simulada sigue pendiente.
- SEC-13: hallazgo abierto; TripEntity y LocationSample locales no están particionados por accountId y TripSyncRepository opera sobre tablas compartidas. Requiere migración segura y pruebas A→B→A antes de multiusuario en un mismo dispositivo.
- No declarar CI aprobada hasta completar el nuevo HEAD; no merge, Release ni APK/AAB oficial.

## Unreleased — SEC-09 a SEC-11 y auditoría de cuenta (2026-12-05)

- SEC-09: sincronización GPS offline sincronizada con revocación de consentimiento bajo el bloqueo por usuario; revalidación del consentimiento y persistencia atómica de ubicación + idempotencia; prueba determinista de carrera.
- SEC-10: prueba PostgreSQL de dos incorporaciones simultáneas con una invitación de un solo uso; exactamente una debe crear membresía. Se amplían pruebas de eliminación de cuenta y prevención de círculos huérfanos.
- SEC-11: OutboxSyncWorker requiere un subject de cuenta válido antes de consultar operaciones offline; ante ausencia conserva la cola y no transmite. Prueba unitaria incluida.
- Commits SEC-11: `3bd9fc7a1f73979cefa820c12609eb71f47dc2b8` (código), `d8c29bfb5808d3f4bbbc1dfa05fec7144e85c57d` (prueba), `c69f719482ac54622fd6ab350f2f690d9baff4ce` (seguridad), `4256bdbc58c76f2e352ee3b479abd205dc1134fa` (changelog).
- Backend, PostgreSQL + Alembic y guard Release aprobaron en los runs recientes. Un intento Android falló al descargar una dependencia desde Maven Central por HTTP 429; otros intentos seguían en ejecución. No declarar CI completa hasta Android SUCCESS en el HEAD.
- [Push 47479803733](https://github.com/Pipex2110/track-life/actions/runs/47479803733), [PR 47479808117](https://github.com/Pipex2110/track-life/actions/runs/47479808117), [Push 47479820656](https://github.com/Pipex2110/track-life/actions/runs/47479820656), [PR 47479824551](https://github.com/Pipex2110/track-life/actions/runs/47479824551).
- PR #3 continúa draft; sin cambios en `main`, sin Release ni APK/AAB oficial. FCM real pendiente de staging/autorización; SMTP real congelado.

## Unreleased — aislamiento de cuenta en sincronización offline Android
- El OutboxSyncWorker ahora falla de forma cerrada si el access token no contiene un sujeto de cuenta no vacío; evita seleccionar y transmitir filas legacy con `accountId IS NULL` bajo una sesión distinta.
- La cola se conserva sin transmisión cuando no puede identificarse la cuenta; se añade prueba unitaria para sujetos nulos, vacíos y válidos.
- Validación CI del cambio pendiente; no atribuir aprobación hasta completar Android unit tests y smoke instrumentado.

## Unreleased — auditoría de consentimiento, invitaciones y eliminación de cuenta (2026-12-04/05)
- Se serializó la sincronización GPS offline con cambios de consentimiento usando el bloqueo por usuario; el consentimiento se revalida dentro de la sección crítica y ubicación + clave de idempotencia se confirman juntas.
- Se añadió prueba determinista de sincronización offline concurrente con revocación; confirma que una operación que queda detrás de la revocación no persiste GPS ni se marca como procesada.
- Se añadió prueba PostgreSQL concurrente para demostrar que dos intentos de incorporación con la misma invitación producen exactamente una incorporación y un rechazo.
- Se amplió la verificación de eliminación de cuenta para comprobar limpieza de membresías, ubicaciones, operaciones de sincronización, tokens FCM y sesiones; también se prueba que un propietario no puede borrar su cuenta mientras mantenga círculos.
- Evidencia y alcance documentados en docs/SEGURIDAD_PRIVACIDAD.md. Los bloqueos por usuario siguen siendo locales al proceso; despliegues multiworker/multinstancia requieren coordinación distribuida.
- CI completo [47478604153](https://github.com/Pipex2110/track-life/actions/runs/47478604153) aprobó 4/4 jobs para `3b71665507e536eb655947cc8e4c9be8d89d9263`, incluyendo Android smoke test.
- Las nuevas pruebas de invitaciones y eliminación de cuenta están en validación CI en el SHA actual `35dd3740045e857797c5111194eeca10e9be15f7`; no atribuirles aprobación hasta completar [CI PR](https://github.com/Pipex2110/track-life/actions/runs/47479045004) y [CI Push](https://github.com/Pipex2110/track-life/actions/runs/47479042765).
- PR #3 permanece draft y sin fusionar. `main` intacta. SMTP real congelado; FCM real pendiente de staging y autorización. No Release ni APK/AAB oficial.

## Unreleased — protección de códigos de invitación y seguimiento H-04 (2026-12-05)
- Los códigos de invitación de círculos se generan aleatoriamente, se entregan una sola vez y se almacenan como SHA-256; el endpoint de unión calcula el digest antes de buscar la invitación.
- Nueva migración 0008_hash_invite_codes transforma los códigos ya existentes. Es irreversible por diseño porque no se puede reconstruir el secreto original desde el hash.
- La prueba de invitaciones comprueba que el valor persistido no coincide con el código entregado y que el hash es correcto; se conserva la validación de uso único y pertenencia privada por defecto.
- Auditoría de seguridad actualizada en docs/SEGURIDAD_PRIVACIDAD.md.
- CI PR #3 para e923c687: SUCCESS, 4/4 jobs. Los nuevos cambios de invitaciones están en validación CI; una primera ejecución detectó un fixture de prueba ausente, corregido en d28df97; no se declara verde el nuevo SHA hasta completar su CI.
- SMTP real continúa congelado; FCM real permanece pendiente de staging y autorización. Sin merge, sin cambios en main, sin Release ni APK/AAB oficial.

## Unreleased — auditoría H-05, revocación WebSocket y CI completa (2026-12-04)
- Se cerró una brecha de retención: `POST /locations` rechaza GPS con más de 90 días y las consultas `GET /trips/me` y `GET /circles/{circle_id}/members/locations` no exponen coordenadas vencidas aunque el mantenimiento aún no haya corrido.
- La eliminación de círculos cierra explícitamente todas sus conexiones WebSocket; la eliminación de cuenta revoca las conexiones del usuario antes de emitir la salida del miembro.
- Se añadieron pruebas de regresión para rechazo de GPS vencido, filtrado por retención y revocación de conexiones en tiempo real.
- Commit validado: `d265738c4ad8d901efb2bc9c79346643a54ed5f3`.
- [CI #356 PR](https://github.com/Pipex2110/track-life/actions/runs/47463626733): SUCCESS, 4/4 jobs. SQLite 82 passed/4 skipped; PostgreSQL 16/Alembic 86 passed; Android unit tests, Lint, debug APK, AndroidTest APK y smoke instrumentado API 35 aprobados; guard Release aprobado.
- CI #355 registró HTTP 429 externo descargando Robolectric; #356 validó el mismo SHA íntegramente.
- Sin cambios en `main`, sin merge de PR #3 y sin publicación de Release/APK/AAB. SMTP real permanece congelado; FCM real pendiente de staging y autorización.

## Unreleased — cierre de validación de firma y corrección adicional H-05 (2026-12-05)
- El guard Release exige keystore existente y las tres credenciales de firma; CI negativa y positiva aprobada con keystore efímero, sin secretos reales ni publicación de artefactos Release.
- Añadida protección al endpoint directo `POST /locations`: rechaza coordenadas con más de 90 días, evitando reintroducir GPS vencido fuera de la ruta `/sync`.
- Prueba de regresión confirma HTTP 422 y ausencia de persistencia de la coordenada vencida.
- CI #335/#336 sobre `1f00293715922e813b8874e8ffe729eb7d49f28f`: SUCCESS, 4/4 jobs. Backend SQLite 78 passed/4 skipped; PostgreSQL 82 passed; Android unit/Lint/build/smoke API 35 aprobados.
- CI #332/#333 valida el guard de firma, también SUCCESS 4/4.
- Advertencias no bloqueantes: deprecación de `anyio.abc.BlockingPortal` en Starlette TestClient y aviso Node.js 20 de acciones CI; no se ocultaron.
- No se usó keystore real, no se generó APK/AAB Release, no se modificó `main`, no se fusionó PR ni se publicó versión.

## Unreleased — endurecimiento de firma Release y actualización de estado (2026-12-04)
- El guard de Release ahora exige keystore existente y credenciales explícitas de firma; evita aceptar una configuración que solo permita compilar una variante sin firma de distribución.
- CI añade un caso negativo para ausencia de credenciales de firma y un caso positivo con keystore efímero generado en el runner. No usa secretos reales ni publica artefactos.
- README y documentos de estado/pruebas se sincronizan con los runs CI #323/#324, el cierre de H-05 y el aplazamiento de integraciones reales H-04.
- Validación de esta actualización: PENDIENTE de CI sobre el nuevo commit.

# CHANGELOG — Life Track

Los cambios se agrupan por versión. Unreleased registra cambios funcionales y documentales que todavía no forman parte de una publicación estable.

## Unreleased — organización documental (2026-12-04)
- Añadido portal de documentación con navegación, roadmap priorizado, arquitectura, seguridad/privacidad y registro de decisiones.
- Añadida estructura de diseño para preservar decisiones visuales aprobadas y estructura de expedientes por versión.
- Añadido expediente documental 0.32.19-dev con evidencia de CI, limitaciones y gates de publicación.
- Actualizados README y plan de pruebas para reflejar el estado real: CI global roja por emulador no disponible; instrumentación no verificada.
- No se modificó código de aplicación ni backend en esta actualización.

## 0.32.19-dev — aislamiento de hashes OTP por cuenta y propósito
- El HMAC de códigos OTP incorpora user_id y purpose además del código, evitando hashes idénticos entre cuentas o flujos distintos bajo el índice único global.
- Prueba unitaria para separación por secreto, cuenta y propósito.
- Android versionCode=339; backend VERSION=0.32.19-dev.

## 0.32.18-dev — validación estricta de coordenadas SOS
- El endpoint SOS directo valida rangos geográficos, exige ambas coordenadas juntas o ninguna, limita circle_id a valores positivos y rechaza mensajes vacíos.
- Se alinea la validación del endpoint directo con el contrato SOS sincronizado desde la cola offline.
- Pruebas de esquema para coordenadas fuera de rango, pares incompletos, círculo inválido y mensaje vacío.
- Android versionCode=338; backend VERSION=0.32.18-dev.

## 0.32.17-dev — protección de códigos de verificación y recuperación
- Los códigos de seis dígitos se almacenan como HMAC-SHA256 con clave derivada del secreto privado del servidor y separación de dominio.
- La comparación usa hmac.compare_digest. Refresh tokens y tickets WebSocket conservan SHA-256 por su alta entropía.
- Android versionCode=337; backend VERSION=0.32.17-dev.

## 0.32.16-dev — CI Android independiente del Gradle Wrapper
- CI puede iniciarse manualmente mediante workflow_dispatch.
- CI y Firebase Test Lab instalan Gradle 8.9 directamente con gradle/actions/setup-gradle@v4 y ejecutan gradle sin depender del gradle-wrapper.jar ausente.
- El wrapper local sigue pendiente de restauración y validación.
- No se ejecutaron workflows remotos ni build Android.
- Android versionCode=336; backend VERSION=0.32.16-dev.

## 0.32.15-dev — robustez de entrega SOS y permisos independientes
- Outbox SOS con estado processing, lease claimed_at, recuperación de reclamaciones abandonadas y FOR UPDATE SKIP LOCKED para PostgreSQL.
- Reintentos de FCM sin ACK, hasta cinco intentos; protección contra carreras con ACK y cancelación/resolución.
- Permiso de notificaciones independiente del permiso de ubicación y ACK vinculado a la cuenta destinataria.
- 58 pruebas backend con shim temporal de pwdlib; migración 0005 validada en SQLite. Build Android, PostgreSQL real, FCM y dispositivos pendientes.

## 0.32.1-dev — 2026-12-03
- Añadidas cinco pruebas adversariales de aislamiento, privacidad de ubicación, idempotencia de sync y tickets WebSocket.
- Suite backend: 44/44 PASS en SQLite/TestClient con adaptador temporal externo para pwdlib.
- PostgreSQL, Android/Gradle, Docker, Firebase, SMTP, Proxmox y pruebas físicas pendientes.


## Unreleased — Roadmap Maestro 1.1 y evidencia CI (2026-12-04)
- Aprobado por el propietario el Roadmap Maestro Life Track 1.1.
- Fijado el alcance de revisión visual completa, alcance funcional completo y distribución APK + AAB para Google Play.
- Ampliado `docs/ROADMAP.md` con 13 fases, reglas de ejecución y criterios de aceptación.
- Actualizados el estado maestro, plan de pruebas y expediente 0.32.19-dev con CI run 47407688428.
- CI run 47407688428, commit `e0771e4bea2dba06aba673bb72bb5f463caa1534`: Android y backend SUCCESS; emulador API 35 y smoke test instrumentado completados.
- No se modificó código de aplicación/backend; no se modificó `main`; no se fusionó PR; no se publicó release ni paquete oficial.


## Unreleased — política incremental de pruebas y mitigación Robolectric (2026-12-04)
- Establecida como regla permanente la ejecución incremental según el alcance de cada cambio, conservando evidencia por commit/run y evitando repetir suites no afectadas.
- Documentada la incidencia CI #78: backend SUCCESS; Android unit tests fallaron por HTTP 429 al descargar una dependencia de Robolectric; etapas posteriores Android fueron omitidas.
- Configurado Robolectric para utilizar el mirror GCS público de Maven Central mediante sus propiedades oficiales de repositorio runtime.
- No se modificaron pruebas, aserciones, versiones ni cobertura. La mitigación queda pendiente de validación en CI.


## Unreleased — CI #79 aprobado y estabilización automatizada (2026-12-04)
- CI run [47412765483](https://github.com/Pipex2110/track-life/actions/runs/47412765483), commit `0c25d7865e3396b24d68fbbad19c4e3b420f4877`: jobs Android y backend finalizaron SUCCESS.
- Backend install, compileall y pytest: SUCCESS.
- Android unit tests y Lint: SUCCESS.
- APK debug y APK AndroidTest: construidos correctamente.
- KVM y emulador API 35 iniciaron correctamente; smoke test instrumentado `connectedDebugAndroidTest`: SUCCESS.
- Mitigación Robolectric con mirror alternativo validada; no se modificaron pruebas, aserciones ni versiones.
- Fase 0 del Roadmap Maestro 1.1 aprobada para el alcance automatizado de este commit.
- Continúan pendientes las fases de auditoría integral, seguridad/privacidad, PostgreSQL y servicios reales, pruebas físicas e infraestructura de producción.
- Sin cambios en `main`; PR #3 no fusionado; no se publicó release ni APK/AAB oficial.

 
## Unreleased — protección de datos locales y validación fail-closed de release (2026-12-04)
- Android Auto Backup y device transfer excluyen la base Room completa, que contiene muestras de ubicación e historial, además de mantener excluida la sesión ligada al Keystore.
- Los builds debug ya no apuntan al host ficticio `api.example.invalid`; usan el endpoint del emulador `http://10.0.2.2:8000` por defecto y admiten `LIFETRACK_API_URL`.
- Los builds release sobrescriben el endpoint debug y quedan bloqueados si no hay URL HTTPS real, Maps API key y configuración Firebase cliente completa.
- Se añadió `docs/CONFIGURACION_ENTORNOS.md` para explicar configuración por entorno sin guardar secretos en Git.
- H-02 mitigado en código, pero endpoint/servicios reales pendientes. H-03 corregido en reglas, pendiente de CI y prueba física de backup/transferencia.
- H-01, H-04 y H-05 continúan abiertos. CI de estos cambios pendiente; no se declara validación hasta que termine.


## Unreleased — prueba negativa y positiva del guard Release (2026-12-04)
- Añadido job CI dedicado que comprueba que `:app:preReleaseBuild` se bloquea sin configuración y acepta valores sintéticos completos.
- El escenario positivo no usa secretos reales, no prueba conectividad externa y no genera APK/AAB release.
- Documentados alcance, límites y evidencia pendiente en configuración por entorno, plan de pruebas y estado maestro.


## Unreleased — evidencia CI #106 y continuidad de auditoría (2026-12-04)

- Registrada la ejecución CI #106 (`47417265627`, commit `cc2486e7bb8e18ddaed2cc93324f50ddafe58521`): jobs Android, backend y Release configuration guard completados con SUCCESS.
- Confirmada la ruta negativa del guard Release (bloqueo ante configuración incompleta) y la ruta positiva con valores sintéticos.
- Aclarado que los valores sintéticos no validan servicios reales ni habilitan una publicación Release.
- Documentado el estado actualizado de H-02 (mitigado en código; staging real pendiente) y H-03 (reglas de backup implementadas; prueba física pendiente).
- Continuidad de auditoría priorizada: H-01 (restricción de una instancia/proceso y estado en memoria), H-04 (PostgreSQL/Alembic/servicios externos) y H-05 (retención e historial).


## Unreleased — contención operativa de H-01 (2026-12-04)

- Fijado Uvicorn en un worker en el Dockerfile para mantener el estado local de rate limiting y WebSocket consistente.
- Asignado nombre de contenedor fijo al servicio API de Compose para impedir el escalado del servicio mediante `docker compose --scale`.
- Añadido un guard estático al job backend de CI para verificar ambas restricciones.
- H-01 permanece abierto: esta medida no habilita múltiples réplicas ni sustituye Redis/broker compartido. Validación CI pendiente.


## Unreleased — CI #131 aprobada: PostgreSQL, Android y guard H-01 (2026-12-04)

- CI #131 (`47420541778`, commit `9b24ca93f2eda62d7136e792cf6ff370224bfdf8`) finalizó SUCCESS con 4/4 jobs aprobados.
- Backend SQLite: 58 passed, 1 warning.
- PostgreSQL 16.16: Alembic desde base vacía hasta `0005_sos_delivery_claim_lease`; 14 tablas verificadas y 58 pruebas backend aprobadas, 1 warning.
- Android unit tests, Lint, builds debug/instrumentation y smoke test en emulador API 35 aprobados.
- Guard H-01 de un worker y servicio Compose no escalable aprobado.
- H-04 pasa a PARCIALMENTE CERRADO: PostgreSQL/Alembic/suite aprobados; SMTP/FCM/concurrencia pendientes.
- H-01 sigue abierto hasta disponer de estado compartido y pub/sub para despliegue distribuido.
- Se mantienen pendientes H-02 staging real, H-03 prueba física de backup/transferencia y H-05 retención/privacidad.
- La validación CI no equivale a aceptación física ni autorización de producción.


## Unreleased — CI #133 y decisión de retención H-05 (2026-12-04)
- CI #133 (47422452301) finalizó COMPLETED / SUCCESS con 4/4 jobs aprobados: backend, Android, Release configuration guard y PostgreSQL + Alembic.
- Aprobada por el propietario la opción A para retención de viajes: después de 90 días eliminar puntos GPS detallados y coordenadas de inicio/fin, conservando distancia, duración, velocidad media y máxima; mantener el viaje en historial sin mapa detallado.
- La política está aprobada, pero su implementación sigue pendiente. La purga actual no incluye TripRoutePoint ni sanea coordenadas de TripSummary; se debe auditar también Room y sincronización offline.
- La retención de coordenadas SOS queda fuera de esta decisión y requiere auditoría separada.


## Unreleased — H-05 primera corrección backend (2026-12-04)
- La purga backend elimina puntos TripRoutePoint con más de 90 días y elimina coordenadas de inicio/fin de viajes vencidos, conservando sus estadísticas.
- `/sync` rechaza ubicaciones y lotes de ruta vencidos; los resúmenes antiguos se almacenan sin coordenadas.
- El endpoint de ruta no devuelve recorridos GPS de viajes vencidos.
- La exportación incorpora puntos de ruta aún retenidos y coordenadas de resumen disponibles.
- Se añadió prueba de regresión para purga de ruta y preservación de estadísticas. CI #144 (`47425265385`) estaba queued; validación pendiente.
- H-05 sigue abierto hasta completar Android Room/outbox, pruebas de integración y auditoría de SOS.

## Unreleased — H-05: robustez de retención y exportación backend (2026-12-04)
- La purga elimina puntos GPS vencidos tanto por fecha individual como por antigüedad del viaje padre, con aislamiento por propietario.
- La exportación omite ubicaciones/rutas vencidas y no expone coordenadas de viajes expirados aunque la tarea de mantenimiento todavía no haya corrido.
- El endpoint de rutas filtra puntos vencidos y no devuelve rutas de viajes fuera del periodo.
- Añadidas pruebas API para rechazo de sincronización de GPS vencido y pruebas de privacidad/exportación/aislamiento.
- Commits de código y pruebas registrados en el historial de import/0.32.19-dev-integrated.
- CI #152/#153 aprobaron la versión anterior de backend tras corregir fixtures, pero no validan esta segunda ronda. CI #158 fue interrumpida por un commit posterior; validación de HEAD pendiente.
- H-05 continúa abierto; Room/outbox Android y SOS siguen pendientes.

## Unreleased — H-05: estabilización de pruebas de retención (2026-12-04)
- CI #160 detectó dos defectos en fixtures: búsqueda de viaje sin scope de propietario y timestamp de prueba demasiado próximo al corte de retención.
- Corregidos ambos fixtures sin modificar la política de 90 días ni relajar la lógica de producción.
- Commit: 5c552aeb3f6ff6be16c0dac8691014dd2755a004.
- Revalidación backend SQLite/PostgreSQL pendiente; H-05 sigue abierto.

## Unreleased — H-05: correlación SQL explícita de purga (2026-12-04)
- Se declaró explícitamente la correlación de la subconsulta de viaje padre con TripRoutePoint, preservando el aislamiento por propietario en la purga.
- Commit: 1974393835c91a62e3c431ca2610ddeebea29c96.
- CI de validación del HEAD pendiente.

## Unreleased — H-05: corrección final de aserción de privacidad (2026-12-04)
- CI #183 identificó una aserción de test que contaba un punto perteneciente a otro usuario; se limitó la consulta al propietario bajo prueba.
- Código de producción sin cambios; commit 6c3dd15e59746b9f775c7ad11ff002d89325deed.
- Revalidación backend SQLite/PostgreSQL pendiente.

## Unreleased — CI: conservar evidencia por commit (2026-12-04)
- Ajustada la concurrencia de GitHub Actions para que cada commit tenga una ejecución independiente y una nueva actualización no cancele una validación en curso.
- Commit: 8163fc4a0c8590a209eb287d1b3ddf7a78be2141.
- Validación pendiente.

## Unreleased — H-05 Android: retención local y protección de outbox (2026-12-04)

- Alineada la retención Android con la política aprobada de 90 días.
- Las muestras GPS locales vencidas se eliminan; los viajes y estadísticas se conservan y sus coordenadas se sanean al vencer.
- Añadido saneamiento transaccional de outbox GPS PENDING/FAILED, incluido filtrado de puntos de ruta y eliminación de ubicaciones vencidas.
- Los resúmenes vencidos se mantienen con métricas y sin coordenadas; SOS y operaciones no GPS no se modifican.
- OutboxSyncWorker vuelve a aplicar retención justo antes del envío para impedir reenvíos offline vencidos.
- Añadido LocalRetentionWorker programado por WorkManager cada 24 horas, independiente de seguimiento activo y sesión.
- Actualizada la política de privacidad in-app y añadidas pruebas Robolectric/Room.
- Validación Android CI pendiente; no declarar H-05 global cerrado hasta aprobarla.


## H-05 — cerrado en código y CI (2026-12-04)
- Cerrada la política A de retención GPS a 90 días en backend y Android: se eliminan coordenadas/rutas detalladas vencidas y se conservan viajes y métricas.
- La configuración backend fija 90 días y bloquea en producción la desactivación del mantenimiento periódico.
- Limpieza Room/outbox PENDING y FAILED, saneamiento antes de sincronizar y rechazo backend de datos vencidos para evitar reintroducción offline.
- Exportación, acceso a rutas, aislamiento entre propietarios y borrado de cuenta cubiertos por pruebas.
- SOS permanece fuera de la retención GPS; pruebas verifican conservación/exportación y borrado al eliminar cuenta.
- CI #240 y #249 SUCCESS 4/4; suites backend SQLite y PostgreSQL 64 passed en la validación más reciente del commit de pruebas.
- Evidencia y límites registrados en `docs/AUDITORIA_TECNICA_0.32.19.md` y `docs/PRUEBAS.md`.
- PR #3 permanece draft; no merge, release ni cambios a `main`.


### Corrección de compilación Android — 2026-12-08

- Corregido el import de `graphicsLayer` en `AccountScreens.kt`: la extensión pertenece a `androidx.compose.ui.graphics.graphicsLayer`, no a `androidx.compose.ui.draw`.
- La ejecución CI #629 había fallado en compilación Kotlin por este import; backend y pruebas PostgreSQL finalizaron correctamente.
- La corrección queda pendiente de una nueva ejecución CI y de compilación/prueba local en los emuladores.


## Unreleased — CI #658 aprobado y límites de espera WebSocket (2026-12-09)

- CI #658 (48353212942) finalizó SUCCESS con 4/4 jobs sobre el commit 249f7138f958ceabc7ecb8cc5d25925fd622bc15.
- Backend SQLite, PostgreSQL/Alembic, guard de configuración Release y Android finalizaron correctamente.
- Android: unit tests, Room schema, Lint, APK Debug, APK de instrumentación, smoke test instrumentado en emulador y verificación de reportes aprobados.
- Artefactos publicados por CI: APK Debug, informes Android, resultados backend/PostgreSQL y snapshot Room; retención indicada por GitHub hasta el 2027-03-09.
- Auditoría posterior detectó que un send_json() o close() bloqueado podía mantener una operación WebSocket esperando indefinidamente. Se añadieron límites de espera por socket y pruebas específicas; estos cambios posteriores todavía requieren CI.
- No se cambió main, no se fusionó PR #5 y no se publicó Beta ni Release.
