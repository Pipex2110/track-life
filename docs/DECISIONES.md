# Registro de decisiones — Life Track

Este registro resume decisiones que afectan arquitectura, seguridad, producto o mantenimiento. Cada decisión nueva debe tener fecha, contexto, alternativas, elección, consecuencias y estado.

## Decisiones vigentes

### DEC-001 — Ubicación compartida siempre opt-in

- **Estado:** aceptada.
- **Decisión:** no iniciar seguimiento ni compartir ubicación al abrir la app, iniciar sesión, seleccionar un círculo o abrir el mapa.
- **Motivo:** privacidad y control del usuario.
- **Consecuencia:** permisos Android y consentimiento funcional deben tratarse como controles separados; el backend también debe aplicar autorización.

### DEC-002 — No escalar componentes locales en memoria sin coordinación compartida

- **Estado:** aceptada como restricción operativa.
- **Decisión:** rate limiter y LiveHub/WebSocket hub locales no se consideran compatibles con varias instancias coordinadas.
- **Motivo:** estado no compartido entre procesos.
- **Consecuencia:** mantener despliegue de proceso único hasta diseñar, implementar y probar coordinación compartida.

### DEC-003 — CI verde y evidencia antes de publicar

- **Estado:** aceptada.
- **Decisión:** no publicar una versión estable si las pruebas instrumentadas no se ejecutan, CI global permanece roja o faltan validaciones críticas.
- **Motivo:** evitar confundir compilación con funcionamiento verificado.
- **Consecuencia:** cada release debe incluir runs, reportes, artefactos y limitaciones.

### DEC-004 — Spec Kit como referencia exclusivamente documental

- **Estado:** aceptada por el propietario.
- **Decisión:** usar el repositorio público GitHub Spec Kit únicamente como referencia de organización de documentación, navegación y presentación de versiones/lanzamientos.
- **Prohibiciones:** no copiar código, plantillas ejecutables, comandos, procesos de implementación ni incorporar dependencias de Spec Kit.
- **Consecuencia:** la organización de Life Track se diseña según sus propias necesidades y arquitectura.

### DEC-005 — Documentar cambios importantes en GitHub

- **Estado:** aceptada.
- **Decisión:** registrar cambios significativos, correcciones relevantes, decisiones técnicas, resultados de pruebas y artefactos en el repositorio.
- **Consecuencia:** actualizar changelog, estado maestro, documentos de área y expediente de versión según el alcance.

## Plantilla para nuevas decisiones

```markdown
### DEC-XXX — Título breve

- **Fecha:**
- **Estado:** propuesta | aceptada | reemplazada | rechazada
- **Contexto y problema:**
- **Alternativas consideradas:**
- **Decisión:**
- **Consecuencias positivas y negativas:**
- **Riesgos y mitigaciones:**
- **Áreas/documentos afectados:**
- **Evidencia o enlaces:**
```


### DEC-006 — Alcance aprobado del Roadmap Maestro 1.1

- **Fecha:** 2026-12-04.
- **Estado:** aceptada.
- **Contexto y problema:** fijar el alcance del trabajo restante y evitar ambigüedad sobre profundidad visual, cobertura funcional y formatos de distribución.
- **Alternativas consideradas:** revisión visual limitada o completa; completar solo funciones existentes o todo el alcance previsto; APK, AAB o ambos.
- **Decisión:** el propietario aprueba el Roadmap Maestro Life Track 1.1 con auditoría visual completa de todas las pantallas y flujos; alcance funcional completo para implementar, corregir y perfeccionar todas las funciones previstas; y distribución APK firmada para distribución directa más AAB para Google Play.
- **Consecuencias:** establece un alcance integral y criterios claros; requiere más auditoría, pruebas y preparación. La aprobación del roadmap no significa que las funciones estén implementadas ni que Google Play haya aprobado la aplicación.
- **Riesgos y mitigaciones:** controlar el alcance mediante fases y criterios de salida; no marcar tareas sin evidencia; separar generación de paquetes de publicación efectiva.
- **Áreas/documentos afectados:** `docs/ROADMAP.md`, estado maestro, pruebas, changelog y expediente de versión.
- **Evidencia:** [Roadmap Maestro 1.1](ROADMAP.md); aprobación del propietario del 2026-12-04.


### DEC-007 — Retención de GPS de viajes por 90 días y SOS separado

- **Fecha:** 2026-12-04.
- **Estado:** aceptada e implementada.
- **Contexto y problema:** definir un límite coherente de conservación de coordenadas precisas sin eliminar el valor histórico de los viajes ni alterar el comportamiento SOS.
- **Alternativas consideradas:** eliminar el viaje completo; conservar indefinidamente la ruta; eliminar GPS detallado y coordenadas de inicio/fin después de 90 días conservando métricas.
- **Decisión:** aplicar opción A. Al superar 90 días se eliminan puntos GPS detallados y coordenadas de inicio/fin tanto en backend como en Android. Se conservan distancia, duración, velocidad media, velocidad máxima y el registro del viaje sin mapa detallado. SOS permanece fuera de esta política y no se purga por la regla GPS.
- **Consecuencias:** la aplicación mantiene estadísticas históricas sin conservar rutas precisas vencidas; las colas offline no pueden reintroducir coordenadas vencidas. La retención SOS sigue siendo una categoría separada.
- **Riesgos y mitigaciones:** fijar el plazo a 90 días en backend, exigir mantenimiento activo en producción, sanear outbox antes de cada envío, filtrar lectura/exportación y probar aislamiento por propietario.
- **Áreas/documentos afectados:** backend maintenance/API/config, Android Room/WorkManager/outbox, política in-app, pruebas, auditoría y changelog.
- **Evidencia:** CI #249 [run 47433160711](https://github.com/Pipex2110/track-life/actions/runs/47433160711); CI #252 [run 47433817110](https://github.com/Pipex2110/track-life/actions/runs/47433817110); [Auditoría técnica H-05](AUDITORIA_TECNICA_0.32.19.md).
### DEC-008 — Propuesta de persistencia local aislada por cuenta (SEC-13)

- **Fecha:** 2026-12-05.
- **Estado:** propuesta técnica; no aprobada para migración de datos.
- **Contexto:** Room y DataStore globales permiten que viajes, GPS, alertas, lugares y estado de seguimiento se mezclen al cambiar de cuenta. SEC-12 protege credenciales y respuestas tardías, pero no particiona almacenamiento.
- **Alternativas:** DB global con accountId completo; DB Room por cuenta; separación lógica por repositorios.
- **Recomendación provisional:** evaluar una DB Room por cuenta, abierta por un proveedor central a partir de un subject autenticado y validado, con nombre de archivo derivado de hash criptográfico versionado. Namespacing equivalente para estado personal. Workers account-bound y retención que recorra todas las DB sin requerir login.
- **Protección legacy:** la DB global actual debe permanecer separada; no asignar registros a la primera cuenta, no borrarlos ni importarlos automáticamente. El acceso/importación/eliminación requiere flujo explícito y aprobación.
- **Consecuencias:** frontera física más fuerte, a cambio de mayor complejidad de ciclo de vida, retención, workers y migración. Se exige prueba de todas las versiones Room soportadas y escenarios A→B→A.
- **Riesgos:** subject no canónico, workers tardíos, fugas por caché, retención incompleta, migración parcial y datos legacy sin propietario.
- **Áreas afectadas:** Room, DataStore, DAO, repositorios, MainActivity, TrackingService, WorkManager, cachés, mapas, exportación, backups y retención.
- **Evidencia:** [ADR SEC-13 — Aislamiento por cuenta](ADR_SEC13_AISLAMIENTO_POR_CUENTA.md); [Auditoría SEC-13](AUDITORIA_SEC13_AISLAMIENTO_LOCAL.md).
- **Restricción:** SEC-13 permanece abierto; no se habilita el cambio de cuenta multiusuario en el mismo dispositivo hasta cumplir sus criterios de salida.


### DEC-009 — Prioridad Open Source First y ausencia de servicios de pago

- **Fecha:** 2026-12-08.
- **Estado:** aceptada.
- **Contexto:** el propietario establece que Life Track debe construirse mayoritariamente con proyectos de código abierto y no depender de servicios de pago, facturación obligatoria ni cuotas que puedan generar cargos inesperados.
- **Alternativas consideradas:** conservar proveedores propietarios con cuotas gratuitas; migrar a servicios abiertos alojados por terceros; priorizar componentes abiertos y diseñar autoalojamiento progresivo.
- **Decisión:** adoptar Open Source First. Para mapas se selecciona MapLibre + datos OpenStreetMap; para geocodificación/rutas se evaluarán Nominatim/Photon/Pelias y OSRM/Valhalla autoalojables; para ubicación Android se evaluará LocationManager; para push se evaluará UnifiedPush. Las dependencias propietarias actuales no se eliminan hasta implementar reemplazos y demostrar equivalencia suficiente.
- **Consecuencias:** mayor control, auditabilidad y menor dependencia de proveedores comerciales; mayor trabajo de integración y responsabilidad de operación, actualizaciones, alojamiento, seguridad y disponibilidad. Open Source no significa infraestructura ilimitada ni coste operativo cero.
- **Riesgos y mitigaciones:** respetar licencias/atribución y políticas de teselas; no usar servidores comunitarios como CDN ni para descargas offline; medir consumo, batería y fiabilidad; mantener adaptadores temporales solo durante la transición; no habilitar servicios reales ni facturación sin autorización.
- **Áreas afectadas:** Android maps/location/notifications, backend notifications/geospatial, Docker Compose, CI, privacidad, licencias, documentación y pruebas.
- **Plan y evidencia:** [Estrategia Open Source First](OPEN_SOURCE_FIRST.md), rama `feature/open-source-first`. La auditoría está documentada; la migración de código sigue pendiente.
