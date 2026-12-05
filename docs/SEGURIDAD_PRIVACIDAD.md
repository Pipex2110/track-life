# Seguridad y privacidad — Life Track

**Estado:** controles parcialmente implementados; revisión y validación de producción pendientes.  
**Referencia:** auditoría inicial de 0.32.19-dev y estado maestro del 2026-12-04.

Este documento registra controles observados y trabajo pendiente. No constituye una certificación de seguridad, evaluación legal ni garantía de protección absoluta.

## 1. Principios no negociables

- La ubicación es sensible y su compartición debe ser voluntaria, explícita y revocable.
- No iniciar seguimiento por abrir la app, autenticarse, seleccionar un círculo o mostrar el mapa.
- Aplicar autorización y aislamiento por usuario en el servidor, no confiar únicamente en filtros del cliente.
- Recoger y conservar solo los datos necesarios para la función solicitada.
- No registrar tokens, contraseñas, OTP, coordenadas sensibles ni secretos en logs.
- No versionar archivos `.env`, claves privadas, credenciales Firebase ni configuración privada.
- Documentar retención, eliminación, backup y exportación de datos.

## 2. Controles positivos registrados por la auditoría inicial

La auditoría de 0.32.19 documentó los siguientes controles en el código inspeccionado. Deben revalidarse cuando cambien las rutas o servicios relacionados:

- `sharing_enabled=false` como estado predeterminado.
- Seguimiento sujeto a toggle explícito y permisos.
- Filtrado backend de ubicaciones no compartidas.
- Tickets WebSocket con hash, uso único y expiración corta.
- Bloqueo del secreto JWT predeterminado en entorno de producción.
- Revocación de refresh sessions al cambiar contraseña.
- HMAC para almacenamiento de códigos OTP, con separación por usuario y propósito incorporada en 0.32.19-dev.
- Códigos de invitación de círculos: se entrega el valor aleatorio una sola vez y se almacena únicamente su digest SHA-256; la migración `0008_hash_invite_codes` transforma los códigos existentes.

## 3. Hallazgos y riesgos abiertos

| ID | Riesgo | Estado / acción |
|---|---|---|
| SEC-01 | Rate limiter y LiveHub en memoria no coordinan varias instancias | Mantener single-process hasta adoptar coordinación compartida y probarla. |
| SEC-02 | URL API placeholder y configuración Maps/Firebase incompleta | Bloqueante antes de distribución funcional; validar por entorno y sin secretos en Git. |
| SEC-03 | Datos Room potencialmente sensibles en backup | Las reglas Android excluyen Room y la sesión segura de cloud backup y transferencia entre dispositivos; faltan pruebas físicas de backup/restore y migración en Android 10/14/16. |
| SEC-04 | Integraciones externas no validadas en entorno real | PostgreSQL, migraciones y concurrencia tienen cobertura CI. FCM real en staging sigue pendiente de configuración y autorización; SMTP está congelado por decisión del propietario. |
| SEC-05 | Retención y tratamiento del historial de ubicación | Política fija de 90 días implementada en backend y Android y cubierta por CI; falta verificar purga operativa real en producción y pruebas físicas. SOS queda fuera de la purga GPS. |
| SEC-06 | SOS es una función sensible y dependiente de red/servicios externos | No declarar crítica para emergencias ni lista para producción sin validación integral, FCM staging y pruebas físicas. |
| SEC-07 | Los códigos de invitación se almacenaban en texto claro | Corregido con SHA-256 en reposo y migración `0008_hash_invite_codes`; backend y PostgreSQL CI aprobaron el commit `0e304fd658f08452d7fe9dccab156a32d5a8d056`, incluida la verificación del formato de los hashes. |
| SEC-08 | Carrera entre publicación de ubicación y revocación de compartición en tiempo real | Corregido con un bloqueo por usuario compartido por ambos flujos: se revalidan membresías después de adquirirlo y se mantiene hasta completar el broadcast. Dos pruebas deterministas cubren ambos órdenes; backend SQLite y PostgreSQL + Alembic CI aprobaron el commit `56e44677f787d352526abce0f895f036fcbfbdcd`. La garantía depende del despliegue single-process actual; una arquitectura multiworker requiere coordinación distribuida y fan-out compartido. |

## 4. Autenticación y secretos

- Contraseñas: usar el algoritmo configurado y validar el flujo real con la dependencia oficial; no inferir seguridad por tests que sustituyen temporalmente dependencias.
- OTP: limitar intentos, caducar, consumir una sola vez y comparar de forma constante.
- JWT/refresh: validar expiración, rotación, revocación y almacenamiento seguro en Android.
- Secretos: inyectar por variables de entorno o gestor de secretos; mantener solo valores ficticios en ejemplos.
- Firebase: separar credenciales de desarrollo, staging y producción; no subir service accounts ni `google-services.json` privado.
- Maps/API: usar restricciones y configuración específica por aplicación/entorno.

## 5. Ubicación y consentimiento

Criterios que deben mantenerse:
- Permiso del sistema y consentimiento funcional son controles separados.
- La app debe explicar qué comparte, con quién y cuándo.
- El usuario debe poder pausar/desactivar la compartición.
- La revocación debe impedir nuevas publicaciones autorizadas; el tratamiento del historial debe seguir una política explícita.
- La publicación y la revocación deben tener un orden consistente también en WebSocket: una ubicación ya en curso se entrega antes del evento de revocación, y una publicación posterior se rechaza. La sincronización actual es por proceso y presupone el despliegue single-process documentado en SEC-01.
- Las respuestas del backend no deben filtrar ubicaciones de usuarios que no comparten.
- Revisar permisos en segundo plano y notificaciones según versión de Android.

## 6. Requisitos para aprobar producción

- [ ] Revisión de secretos y configuración sin placeholders críticos.
- [ ] Política de privacidad, retención, eliminación y backup aprobada.
- [ ] Pruebas de autorización e aislamiento multiusuario.
- [ ] Pruebas PostgreSQL y concurrencia.
- [ ] Validación FCM en staging y tratamiento de fallos. SMTP está fuera del alcance activo y permanece congelado.
- [ ] Revisión de logs, telemetría y exposición de datos.
- [ ] Revisión Android de almacenamiento, backup, permisos y transporte.
- [ ] Pruebas instrumentadas y físicas en dispositivos objetivo.
- [ ] Plan de incidentes, rotación de secretos, backups y recuperación.
- [ ] Revisión final documentada con riesgos residuales aceptados.

## 7. Gestión de vulnerabilidades

Reportar vulnerabilidades de forma responsable y evitar publicar datos personales, tokens, ubicaciones reales o credenciales en issues. Antes de publicar una corrección, evaluar impacto, alcance, mitigación y necesidad de rotar secretos.

## 8. Referencias internas

- [Auditoría técnica 0.32.19](AUDITORIA_TECNICA_0.32.19.md)
- [Arquitectura](ARQUITECTURA.md)
- [Plan de pruebas](PRUEBAS.md)
- [Roadmap](ROADMAP.md)


## SEC-09 — Consentimiento durante la sincronización GPS offline

La ruta `/sync` serializa ahora la ingesta de operaciones GPS con el mismo bloqueo por usuario utilizado por el cambio de consentimiento y la publicación en tiempo real. La comprobación de `sharing_enabled`, la validación de retención y el commit de la ubicación junto con su clave de idempotencia ocurren dentro de esa sección crítica. Una sincronización que espera detrás de una revocación vuelve a comprobar el consentimiento y se rechaza sin persistir GPS ni marcar la operación como procesada.

La prueba determinista `test_offline_location_sync_waits_for_sharing_revocation` fuerza el orden revocación → sincronización concurrente y verifica que no se persiste ubicación ni registro de idempotencia. Esta coordinación, al igual que SEC-08, es local al proceso; un despliegue multiworker/multinstancia necesita coordinación distribuida.


## SEC-10 — Consumo concurrente de invitaciones

La ruta de incorporación utiliza `SELECT ... FOR UPDATE` sobre la invitación no utilizada antes de marcarla como consumida y crear la membresía. La protección depende de las garantías de bloqueo transaccional de PostgreSQL; SQLite no ofrece una validación equivalente para esta carrera.

Se añade una prueba de integración exclusiva para PostgreSQL que inicia dos intentos concurrentes con la misma invitación y verifica que exactamente uno se incorpora, el otro recibe 404 y solo existe una membresía nueva. La prueba se omite en SQLite y debe aprobar en el job PostgreSQL de CI.


La prueba de eliminación de cuenta también verifica la eliminación explícita de membresías, ubicaciones, operaciones de sincronización, tokens FCM y sesiones de renovación. Se comprueba además que el propietario no pueda borrar su cuenta mientras conserve círculos a su nombre (HTTP 409), evitando dejar círculos huérfanos.


## SEC-11 — Aislamiento de cuenta en la cola offline Android

El trabajador de sincronización exige un sujeto de cuenta no vacío extraído del access token antes de consultar la outbox. Esto evita que una sesión malformada o sin `sub` seleccione filas heredadas con `accountId IS NULL` y las intente enviar bajo otra sesión. Ante un sujeto ausente, el worker termina sin transmitir ni borrar la cola; los registros quedan preservados hasta disponer de una sesión válida. La comprobación tiene una prueba unitaria para valores nulos, vacíos y válidos.


## SEC-12 — Mutaciones de sesión seguras frente a cambios de cuenta

La auditoría encontró que un refresh, logout, cambio de contraseña o registro FCM podía finalizar después de un cambio de cuenta y mutar la sesión que ya pertenecía a otra operación. Se incorporó en Android un bloqueo compartido por todas las instancias de SessionStore y operaciones compare-and-set (saveIfCurrent / clearIfCurrent) que solo rotan o eliminan credenciales si siguen coincidiendo ambos tokens de la instantánea original. El almacenamiento cifrado se confirma de forma síncrona antes de declarar la mutación persistida.

- AccountRepository.refreshSession conserva la sesión ante fallos transitorios y solo la elimina ante rechazo de autenticación, condicionado a que siga siendo la misma sesión.
- Logout, cambio de contraseña y eliminación de cuenta usan credenciales capturadas y no borran una sesión posterior. La eliminación descarta únicamente la outbox del usuario eliminado.
- Registro FCM tardío se cancela si cambió la sesión desde que se solicitó el token.
- Outbox y ACK SOS fijan el token de acceso a la instantánea del worker y condicionan la rotación/limpieza a que la sesión siga siendo la misma.

**Estado:** corrección de código incorporada; pendiente de CI Android en el HEAD actual y de pruebas de integración deterministas con cambios de cuenta durante operaciones de red. La prueba unitaria de comparación de instantáneas no sustituye esas pruebas.

## SEC-13 — Aislamiento de datos locales entre cuentas (IMPLEMENTACIÓN EN VALIDACIÓN)

La auditoría inicial confirmó que Room y DataStore eran globales. En la rama de integración se incorporó separación por subject autenticado:

- `AccountDatabaseProvider` abre `lifetrack_account_<SHA-256(subject)>.db` por cuenta.
- Las sesiones signed-out utilizan `lifetrack_guest.db`; el antiguo `lifetrack.db` queda en cuarentena y no se muestra en la UI.
- `ActivityStateStore` y la caché de compartición usan namespace por subject.
- `MainActivity` cambia de ámbito tras login/logout/cambio de contraseña/eliminación; una sesión malformada nunca cae al legacy.
- `TrackingService` captura el subject inicial y detiene el tracking si cambia la sesión.
- `AccountRepository`, Outbox y TripReconciliation usan la DB de la cuenta capturada. Los jobs one-shot llevan el subject programador y se descartan si ya no coincide.
- `LocalRetentionWorker` recorre todas las bases existentes: cuentas, guest y legacy.
- Backup excluye Room, DataStore de estado y caché de compartición tanto en cloud como en device transfer.

**Estado:** implementación de código incorporada; pruebas instrumentadas y CI del HEAD actual pendientes de resultado. No cerrar SEC-13 hasta que CI confirme aislamiento A→B→A, migraciones, workers y smoke; después quedan pruebas físicas de backup/restore y cambio de cuenta en dispositivos.

**Riesgo legacy:** la recuperación/importación de datos antiguos sigue sin política aprobada. El historial se conserva aislado y oculto; no se atribuye a la primera cuenta que inicie sesión.
