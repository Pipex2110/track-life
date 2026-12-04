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
