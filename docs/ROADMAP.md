# Life Track — Roadmap Maestro 1.1

**Aprobación del propietario:** aprobada el 2026-12-04.  
**Versión de referencia:** 0.32.19-dev.  
**Rama de trabajo:** `import/0.32.19-dev-integrated`.  
**Estado del producto:** desarrollo activo; no listo para producción ni publicación oficial.

Este plan ordena el trabajo por dependencias, riesgo, seguridad y calidad. No representa fechas comprometidas ni declara tareas implementadas. Cada fase se cierra únicamente con evidencia verificable.

## Estado de ejecución vigente — 2026-12-05

- SEC-09 a SEC-11: correcciones de consentimiento offline, invitaciones concurrentes, eliminación de cuenta y outbox sin sujeto válido documentadas.
- SEC-12: mutaciones de sesión compare-and-set incorporadas en SessionStore, AccountRepository, Outbox y SOS ACK. CI y pruebas de integración de carreras pendientes.
- SEC-13: proveedor Room por subject, DB guest signed-out, legacy en cuarentena, DataStore namespaced, retención multi-DB y backup exclusions incorporados. Revisión adicional encontró y corrigió el scheduler periódico global, el guard que aceptaba trabajos sin subject y una lectura de consentimiento de compartición con clave incorrecta; el refresco de consentimiento ahora queda ligado a la instantánea de sesión. Se aisló además `ActivityCache` por ámbito de cuenta y se añadieron pruebas instrumentadas; la validación CI del HEAD final está pendiente.
- SEC-13A: snapshot Room v6 auténtico versionado y validado; prueba de migración 1–5 añadida con fixtures SQL reconstruidos desde el contrato. Los JSON Room históricos 1–5 no están disponibles y no se han inventado. Ver [SEC-13A](SEC13A_ESQUEMAS_ROOM.md).
- CI ahora evita duplicar eventos push + pull_request en ramas de trabajo con PR; los PR se validan contra `develop`/`main` y los pushes directos se validan en ramas protegidas. Los runs completados conservan evidencia y los supersedidos se cancelan. La validación del cambio de workflow y del HEAD actual queda pendiente.
- H-01 single-process; H-02 infraestructura real HTTPS/Maps/Firebase pendiente; H-03 backup/restore físico pendiente; H-04 FCM real pendiente de staging/autorización y SMTP congelado; H-05 cerrado funcionalmente con pruebas físicas/operación pendientes.
- No generar APK/AAB oficial ni publicar hasta completar auditorías, infraestructura, aceptación y pruebas físicas.


## 1. Decisiones de alcance aprobadas

El propietario confirmó expresamente:

1. **Revisión visual completa:** auditar todas las pantallas, flujos y estados; mejorar o rediseñar lo que lo necesite, conservando la identidad visual aprobada y evitando rediseños arbitrarios.
2. **Alcance funcional completo:** completar, corregir y perfeccionar todas las funcionalidades previstas, no limitar el trabajo a las existentes.
3. **Distribución doble:** preparar APK firmado para distribución directa y AAB para Google Play. La publicación efectiva en Play también depende de sus requisitos y revisiones.

## 2. Fases

### Fase 0 — Estabilización y calidad de compilación
- Conseguir CI verde en el commit candidato.
- Corregir pruebas unitarias e instrumentadas sin ocultar fallos.
- Validar Lint, compilaciones y Gradle Wrapper.
- Generar APK debug y APK AndroidTest.
- Revisar XML, logs, pruebas ejecutadas, skips y fallos.
- Verificar que cada resultado y artefacto corresponde al commit probado.
**Salida:** validaciones automatizadas de la fase aprobadas en el mismo commit y evidencia enlazada.

### Fase 1 — Auditoría integral de arquitectura y código
- Auditar Kotlin, Compose, Activities, ViewModels, repositorios, casos de uso y límites de capas.
- Revisar Room, WorkManager, servicios, corrutinas, cancelación, lifecycle y concurrencia.
- Identificar código muerto, duplicación, complejidad, fugas y problemas de memoria.
- Auditar FastAPI, SQLAlchemy, Pydantic, Alembic, WebSockets, contratos API y concurrencia.
- Clasificar hallazgos por severidad, impacto y dependencias.
**Salida:** arquitectura y flujos documentados; bloqueantes corregidos o mitigados y aceptados expresamente.

### Fase 2 — Seguridad y privacidad
- Revisar autenticación, JWT, refresh tokens, expiración, rotación y revocación.
- Validar almacenamiento local, permisos Android, componentes exportados, intents, deep links y backups.
- Revisar TLS, logs, secretos y configuración por entorno.
- Auditar autorización, aislamiento multiusuario, validación, rate limits y WebSockets.
- Revisar dependencias y vulnerabilidades.
- Definir consentimiento, revocación, retención, exportación y eliminación de datos.
- Preparar política de privacidad coherente con el comportamiento real.
**Salida:** sin vulnerabilidades críticas/altas abiertas sin tratamiento y sin decisiones esenciales de privacidad pendientes.

### Fase 3 — Backend, base de datos y comunicaciones
- Validar PostgreSQL real y Alembic desde base limpia y upgrades.
- Probar índices, constraints, transacciones, rollback, concurrencia y aislamiento.
- Integrar Firebase Admin/FCM y probar SMTP, OTP, recuperación y revocación.
- Probar WebSockets, tickets de un solo uso, desconexión y reconexión.
- Validar colas offline, reintentos, idempotencia y resolución de conflictos.
- Probar SOS y confirmaciones de entrega ante fallos.
**Salida:** pruebas de integración con base de datos y servicios reales documentadas.

### Fase 4 — Auditoría funcional completa
- Registro, login, logout y recuperación de cuenta.
- Círculos, invitaciones, membresías, roles y permisos.
- Consentimiento, privacidad y compartición de ubicación.
- SOS, notificaciones, historial y viajes.
- Sincronización y funcionamiento offline.
- Validaciones, estados de error y recuperación.
**Salida:** cada función prevista tiene comportamiento esperado, autorización, pruebas y criterios de aceptación verificados.

### Fase 5 — Detección automática de actividad y viajes
- Detectar caminar, correr y vehículos; diferenciar carro/moto cuando sea fiable.
- Combinar Activity Recognition, GPS, sensores, velocidad y desplazamiento.
- Aplicar histéresis y confirmación temporal.
- Evitar falsos positivos por caminar rápido, semáforos, tráfico y pausas breves.
- Registrar viajes automáticamente sin exigir inicio/detención manual.
- Gestionar GPS débil, túneles, permisos revocados, ahorro de batería y pérdida de red.
- Soportar offline, sincronización e idempotencia; evitar duplicados.
**Salida:** escenarios reales y simulados validados, con falsos positivos/negativos y consumo documentados.

### Fase 6 — Auditoría y mejora visual completa
**Alcance completo aprobado.**
- Auditar todas las pantallas y recorridos.
- Consolidar design system, tipografía, espaciado, colores, iconografía y componentes.
- Revisar splash, bienvenida, login, registro, recuperación, mapa, círculos, perfil, ajustes, historial, viajes, notificaciones, SOS, invitaciones y ayuda.
- Revisar menús, navegación, formularios, diálogos y confirmaciones.
- Corregir estados vacíos, carga, error, offline, permisos denegados y contenido no disponible.
- Validar accesibilidad, contraste, escalado, tamaños y animaciones.
- Mantener identidad oscura, morada y naranja.
- Integrar la mascota aprobada conservando sus rasgos reales; no sustituirla por una mascota genérica.
- Registrar cambios significativos y criterios de aceptación.
**Salida:** todas las pantallas, estados y flujos auditados; inconsistencias importantes corregidas y accesibilidad revisada.

### Fase 7 — Optimización y rendimiento
- Medir arranque, navegación y respuesta.
- Optimizar recomposiciones, listas, Room, red, caché y trabajo en hilo principal.
- Medir GPS, sensores y segundo plano.
- Investigar ANR, crashes, fugas, CPU, RAM y batería.
- Optimizar SQL, índices, paginación, conexiones y endpoints.
- Comparar mediciones antes/después.
**Salida:** mejoras cuantificadas sin regresiones funcionales, de seguridad o estabilidad.

### Fase 8 — Tamaño y recursos
- Medir APK debug, APK release y AAB.
- Revisar dependencias y recursos duplicados.
- Optimizar imágenes, ilustraciones, fuentes e idiomas.
- Configurar R8/minificación y reducción de recursos cuando sea seguro.
- Analizar paquetes y verificar builds optimizadas.
**Salida:** paquetes optimizados y funcionalidad verificada.

### Fase 9 — Compatibilidad y pruebas físicas
Dispositivos objetivo:
- Huawei P20 Pro — Android 10.
- Redmi 13X — Android 14.
- Redmi Note 13 Pro+ 5G — Android 16 (versión reportada por el propietario).

Validar instalación/actualización, GPS, permisos, ubicación opt-in, segundo plano, batería, reinicio, notificaciones, SOS, offline, sincronización, detección de actividad, viajes, pantallas y estabilidad.
**Salida:** evidencia por dispositivo. Ninguno se marca aprobado sin prueba física real.

### Fase 10 — Infraestructura de producción
- Preparar VM Proxmox, sistema operativo, dominio, DNS, HTTPS y proxy inverso.
- Desplegar backend y PostgreSQL.
- Configurar Firebase, Maps y SMTP por entorno.
- Gestionar secretos fuera del repositorio y APK.
- Configurar firewall, backups y pruebas de restauración.
- Incorporar logs, métricas, alertas, health checks, rollback y recuperación ante desastres.
**Salida:** infraestructura desplegada, monitorizada y con restauración/rollback probados.

### Fase 11 — Publicación oficial APK + AAB
**APK directo:** generar APK release firmado; proteger la clave; validar instalación/actualización; preparar GitHub Release con checksum SHA-256, notas y limitaciones, solo con autorización.
**Google Play:** generar AAB firmado; validar manifiesto, permisos, target SDK y políticas; preparar ficha, capturas y política de privacidad; probar canales internos/cerrados y preparar producción.
**Salida:** APK y AAB generados y validados. La aprobación final de Google Play depende también de sus revisiones.

### Fase 12 — Mantenimiento y evolución
- Monitorear errores, estabilidad y rendimiento.
- Corregir vulnerabilidades y actualizar dependencias.
- Validar nuevas versiones Android.
- Revisar feedback y métricas.
- Mantener documentación, changelog y expedientes.
- Incorporar mejoras mediante cambios pequeños y releases controladas.
**Salida:** mantenimiento y publicación reproducibles.

## 3. Reglas de ejecución
1. Trabajar en `import/0.32.19-dev-integrated`.
2. No modificar `main` ni fusionar PR sin autorización expresa y específica.
3. No fusionar PR #3 antes de auditoría, CI y gates.
4. No publicar releases ni APK/AAB oficiales sin autorización y evidencia.
5. Priorizar bloqueantes antes de nuevas funciones.
6. No ocultar errores con supresiones injustificadas, tests desactivados o expectativas debilitadas.
7. No declarar pruebas exitosas sin evidencia.
8. Documentar cambios importantes, decisiones, auditorías, pruebas y artefactos en GitHub.
9. Mantener roadmap, changelog, estado maestro y expediente sincronizados.
10. Preferir commits pequeños, trazables y revisables.
11. Medir antes de optimizar y comprobar regresiones.
12. No sacrificar seguridad o privacidad por rendimiento.
13. Mantener ubicación opt-in e identidad visual aprobada.
14. Diferenciar APROBADO, FALLIDO, BLOQUEADO, PENDIENTE y NO VERIFICADO.

## 4. Criterio global de finalización
Life Track no se considera terminado por compilar o generar un APK. Se requiere código auditado; CI y pruebas aprobadas; seguridad y privacidad revisadas; funciones previstas implementadas y verificadas; auditoría visual completa; detección de actividad y viajes validada; backend e infraestructura operativos; pruebas físicas documentadas; APK release y AAB validados; documentación y operación preparadas; y aprobación expresa para publicar.

## 5. Seguimiento
Consultar [Estado maestro](ESTADO_MAESTRO_PROYECTO_LIFE_TRACK.md), [Plan de pruebas](PRUEBAS.md), [Decisiones](DECISIONES.md), [Auditoría técnica](AUDITORIA_TECNICA_0.32.19.md) y expedientes en `releases/`. Una tarea se cierra solo con commit identificable, pruebas pertinentes ejecutadas, revisión de impactos, documentación actualizada y riesgos residuales registrados.
- ADR SEC-13: decisión de DB por cuenta implementada; legacy en cuarentena y sin importación automática. La política de recuperación/importación legacy permanece pendiente.
### SEC-13 — Aislamiento local por cuenta (IMPLEMENTACIÓN EN VALIDACIÓN / BLOQUEANTE PARA CIERRE)

**No habilitar cambio de cuenta en el mismo dispositivo hasta cerrar todas las etapas.** El inventario confirmado cubre Room v6, DataStore, SharedPreferences, collectors Compose, tracking, realtime y workers.

- [x] SEC-13A parcial: snapshot Room v6 exportado y versionado; añadida prueba de migración 1–5 con fixtures SQL reconstruidos. Siguen faltando los JSON Room históricos 1–5 auténticos.
- [x] SEC-13B implementado en código: AccountDatabaseProvider por subject, guest separado y legacy en cuarentena; DataStore namespaced.
- [x] SEC-13C implementado en código: AccountRepository, Outbox y TripReconciliation account-bound; jobs one-shot verifican el subject programador; retención multi-DB.
- [x] SEC-13D implementado en el núcleo local: MainActivity, TrackingService, alertas, lugares, GPS, viajes, cachés de compartición y backup exclusions por ámbito. La validación completa de realtime/collectors queda dentro de la auditoría final.
- [ ] SEC-13E: CI instrumentado del HEAD; pruebas de worker tardío, cierre/reinicio, fallo de migración, retención y backup/restore físico.
- [ ] SEC-13F: auditoría final y habilitación controlada; política explícita para recuperación/importación legacy sigue pendiente.

**Restricciones:** no asignar legacy a la primera cuenta; no borrarlo ni importarlo automáticamente; no usar email/token como nombre de DB; no permitir que workers consulten la cuenta activa para reinterpretar su propietario; no declarar SEC-13 cerrado por compilación solamente.

Detalle: [ADR SEC-13 — Aislamiento por cuenta](ADR_SEC13_AISLAMIENTO_POR_CUENTA.md) y [Auditoría SEC-13](AUDITORIA_SEC13_AISLAMIENTO_LOCAL.md).


## Revisión adicional de sincronización y consentimiento — 2026-12-05

Commit de código revisado: `932e5c97b3e049101775ee20fdd09bec2e67e45c`.

- El trabajo periódico de outbox ahora usa un nombre único derivado de la cuenta y transporta `OUTBOX_INPUT_ACCOUNT_ID`; el trabajo global legacy se cancela. El mantenimiento de retención permanece independiente de la sesión.
- Outbox rechaza trabajos sin identidad programada, valida la sesión antes de iniciar la solicitud y vuelve a validarla antes de aplicar ACK/rechazos a la cola.
- TrackingService consulta el consentimiento usando la misma clave namespaced que AccountRepository; se eliminó la lectura de la clave global obsoleta `sharing_enabled_any`.
- La lectura/actualización de consentimiento de círculos usa credenciales capturadas y solo persiste el resultado si la instantánea sigue siendo la sesión activa.
- Añadida prueba unitaria para claves de consentimiento por cuenta y endurecida `OutboxSyncAccountGuardTest`.
- Validación CI del commit indicado pendiente al registrar esta actualización. SEC-13 sigue abierto: faltan revisión completa de consumidores/estado efímero, prueba A→B→A de flujos reales de aplicación/servicio/workers y evidencias de migración histórica exacta 1–5.


### Revisión de estado efímero Android

En el commit `074de9ffe68dc4ff9279b6353316f6e06bc52a26`:
- `ActivityRecognitionReceiver` etiqueta las señales con el scope de sesión activo (cuenta o guest).
- `TrackingService` consume únicamente señales del scope capturado al iniciar y limpia ese scope al detenerse.
- Se eliminaron las lecturas/escrituras del singleton global sin identidad.
- Se añadió prueba instrumentada para demostrar que las señales de actividad de A no son visibles para B y que limpiar A no elimina B.

Pendiente: revisar el ciclo de vida de `CircleRealtimeClient` al cambiar de sesión y ejecutar una prueba integrada que coordine pantalla, servicio, receiver y workers con cambios de cuenta durante operaciones asíncronas.
