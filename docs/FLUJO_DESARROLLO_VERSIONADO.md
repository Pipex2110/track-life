# Flujo de desarrollo, integración y versionado

**Estado:** propuesta operativa para revisión  
**Alcance:** proceso de trabajo del repositorio; no modifica la arquitectura ni autoriza publicaciones.  
**Principio rector:** cambios pequeños y trazables; entregas agrupadas por capacidad funcional; publicación solo con evidencia.

## 1. Modelo de trabajo

Life Track mantiene un único producto con áreas coordinadas: Android, backend/API, persistencia, infraestructura y calidad/documentación. La separación por áreas es funcional; no implica que cada área sea un módulo Gradle o servicio desplegable independiente.

El trabajo se organiza en tres niveles:

1. **Tarea:** corrección o mejora concreta con alcance, riesgo y criterio de aceptación.
2. **Pull Request (PR):** conjunto cohesivo de tareas que resuelve un objetivo revisable. No agrupar cambios sin relación solo para reducir el número de PR.
3. **Hito/versión:** conjunto de PR integrados que completan una capacidad o etapa y superan sus puertas de calidad.

Los commits registran pasos lógicos y descriptivos. No son por sí mismos versiones ni entregas al usuario.

## 2. Ramas y Pull Requests

Convención recomendada para ramas nuevas:

- `feat/<area>-<alcance>`: función nueva.
- `fix/<area>-<alcance>`: corrección.
- `security/<alcance>`: endurecimiento o corrección de seguridad.
- `test/<area>-<alcance>`: cobertura de pruebas.
- `docs/<alcance>`: documentación.
- `chore/<alcance>`: mantenimiento y automatización.

Reglas:

- Partir de la rama de integración que el proyecto haya designado explícitamente. No asumir que `main` es esa rama mientras el repositorio mantenga ramas de integración y PRs encadenados.
- Una rama debe perseguir un objetivo principal y evitar mezclar cambios funcionales no relacionados.
- PR pequeños y revisables son preferibles. Como orientación, mantener un área funcional principal y explicar cualquier excepción; el número de archivos o commits no sustituye la revisión del alcance.
- PR que dependan de otro deben declarar la dependencia y apuntar a la base correcta. Evitar PRs encadenados innecesariamente.
- Mantener Draft mientras falten implementación, revisión, evidencia o aceptación.
- No fusionar PR, cambiar la base, cerrar PR existentes ni modificar `main` sin autorización explícita del propietario.
- No reescribir historia compartida ni hacer force-push como limpieza rutinaria.

### PR existente de gran tamaño

El PR #5 contiene una serie extensa de trabajo ya acumulado. No se dividirá ni reescribirá automáticamente: hacerlo ahora puede romper dependencias y perder trazabilidad. Se conserva en Draft mientras se audita. Los cambios nuevos se separarán por objetivo desde el siguiente ciclo, y cualquier extracción del PR histórico requerirá un plan de dependencias y autorización.

## 3. Contrato mínimo de cada PR

Cada PR debe explicar:

- **Objetivo:** problema o capacidad que resuelve.
- **Alcance:** áreas y archivos/componentes afectados.
- **Fuera de alcance:** qué no pretende resolver.
- **Riesgos y compatibilidad:** datos, API, migraciones, permisos, privacidad, batería y despliegue según aplique.
- **Pruebas:** ejecutadas, omitidas y motivo; enlazar CI y reportes.
- **Validación manual:** pendiente o completada, con dispositivos/AVD y resultados cuando aplique.
- **Documentación:** archivos actualizados.
- **Pendientes conocidos:** sin ocultar limitaciones.
- **Evidencia:** commit SHA y enlaces a ejecuciones.

Checklist de salida del PR:

- [ ] El alcance es coherente y revisable.
- [ ] No se introducen secretos ni datos personales.
- [ ] Las pruebas pertinentes pasan; las omitidas están justificadas.
- [ ] Se revisaron impactos entre Android, API y persistencia.
- [ ] Documentación y changelog reflejan el cambio.
- [ ] No quedan errores conocidos bloqueantes sin registrar.
- [ ] La aprobación de integración/publicación sigue siendo una decisión separada.

## 4. Estrategia de pruebas incremental

Evitar repetir suites aprobadas sin una razón técnica.

- Cambio Android: ejecutar pruebas unitarias Android y las validaciones específicas afectadas; instrumentación cuando el cambio lo requiera.
- Cambio backend: ejecutar pruebas backend relacionadas y las suites afectadas por contratos o persistencia.
- Cambio PostgreSQL/Alembic: ejecutar migraciones desde base limpia, downgrade/re-upgrade cuando corresponda y pruebas reales contra PostgreSQL.
- Cambio de infraestructura, CI, dependencias compartidas, configuración global o contratos entre capas: ampliar a las suites globales afectadas.
- Corrección de una falla: repetir primero la prueba que la detectó y las pruebas de regresión relacionadas.
- Antes de un candidato de versión: suite completa aplicable.
- Antes de publicar: aceptación y regresión completa, incluyendo validaciones manuales críticas.

Cada resultado debe vincularse al SHA exacto probado. Un CI verde de un commit anterior no valida automáticamente commits posteriores. Un smoke test de emulador CI no sustituye pruebas funcionales en los AVD/dispositivos objetivo.

## 5. Hitos y agrupación de cambios

Agrupar por capacidad funcional y dependencias, no por una fecha arbitraria. Ejemplos de paquetes de trabajo:

- Identidad y sesión: registro, inicio de sesión, renovación/revocación y cierre.
- Círculos: crear, unirse, invitar, permisos y miembros.
- Ubicación compartida: consentimiento, captura, publicación, realtime y recuperación offline.
- Historial: viajes, segmentos, métricas y retención.
- Seguridad/infraestructura: proxy confiable, rate limiting, WebSockets, secretos y despliegue.
- SOS/notificaciones: creación, entrega, ACK, reintentos y estados visibles.

Una capacidad solo se considera terminada cuando sus dependencias, pruebas y criterios de aceptación están satisfechos. Los ejemplos anteriores no declaran que esas funciones estén completas.

## 6. Versionado

Mientras el producto esté en desarrollo 0.x, usar SemVer como convención:

- **PATCH** (`0.x.Y`): correcciones compatibles sin ampliar el alcance funcional de forma significativa.
- **MINOR** (`0.Y.0`): capacidad funcional nueva o hito relevante.
- **MAJOR** (`1.0.0`): primera versión estable cuando se cumplan los criterios de producto, seguridad, compatibilidad, privacidad y operación.

No incrementar versión por cada commit. Los cambios aprobados se acumulan en `Unreleased` del changelog y se asignan a una versión cuando se define un candidato. No crear tags ni GitHub Releases hasta autorización explícita.

## 7. Puertas para candidato y publicación

### Candidato de versión

- Alcance del hito cerrado y trazable.
- CI completo del SHA candidato aprobado.
- Migraciones y persistencia validadas.
- Pruebas Android y backend aplicables aprobadas.
- Pruebas manuales críticas completadas o bloqueos declarados.
- Seguridad, privacidad, permisos y consumo de batería revisados según alcance.
- CHANGELOG, README, roadmap y expediente de versión actualizados.
- Riesgos residuales aceptados explícitamente.

### Publicación

Además de lo anterior:

- Aceptación/regresión final sobre el candidato exacto.
- Artefactos reproducibles y firma configurada correctamente.
- Evidencia y checksums archivados.
- Plan de despliegue/rollback cuando corresponda.
- Autorización expresa del propietario.

Generar un APK Debug o un APK de instrumentación en CI no equivale a aprobar un APK/AAB de distribución.

## 8. Documentación y fuente de verdad

- `CHANGELOG.md`: resumen cronológico de cambios, con secciones Unreleased y versiones publicadas.
- `docs/ROADMAP.md`: objetivos y prioridades pendientes.
- `docs/PRUEBAS.md`: política, estado de suites y evidencia.
- `docs/ARQUITECTURA.md`: arquitectura observada, límites y dependencias.
- `docs/DECISIONES.md`: decisiones arquitectónicas y operativas aceptadas.
- `docs/ESTADO_MAESTRO_PROYECTO_LIFE_TRACK.md`: fotografía consolidada del estado y próximos pasos.
- `releases/`: expediente de cada candidato/versión, sin confundirlo con una publicación pública.

Actualizar solo los documentos afectados. Evitar copiar el mismo historial en múltiples lugares; enlazar a la fuente canónica.

## 9. Reglas permanentes de seguridad y control

- La ubicación compartida sigue siendo voluntaria y opt-in.
- No habilitar producción, dominio, hosting ni infraestructura real sin decisión explícita.
- No habilitar multiinstancia mientras rate limiter y estado WebSocket no tengan coordinación compartida probada.
- SMTP permanece congelado hasta nueva decisión.
- FCM real, credenciales y servicios externos se validan en staging; no simular evidencia real con pruebas sintéticas.
- No declarar listo para emergencias el flujo SOS sin aceptación integral.
- Ningún estado `SUCCESS` aislado equivale a certificación o autorización de publicación.

## 10. Adopción gradual

1. Revisar y aceptar este procedimiento.
2. Mantener el PR #5 en Draft y evitar una división retroactiva sin análisis.
3. Aplicar la convención de ramas y contrato de PR a trabajo nuevo.
4. Identificar y documentar la rama de integración canónica antes de abrir el siguiente PR funcional.
5. Revisar el tamaño y las dependencias de cada entrega al cerrar un hito.
6. Evaluar el procedimiento después de dos ciclos de trabajo y ajustarlo con evidencia.

---

**Estado actual:** este documento es una propuesta de proceso. Su presencia en una rama/PR no significa que el procedimiento esté aprobado, que el PR #5 se haya integrado ni que exista una nueva versión publicada.


## 11. Estado real de ramas e integración — corte 2026-12-10

Esta sección es una fotografía del repositorio durante la revisión del procedimiento. Antes de crear cada PR se deben volver a consultar las ramas y sus SHA; los nombres por sí solos no garantizan que la topología siga igual.

### PR abiertos observados

| PR | Head | Base | Estado |
|---|---|---|---|
| #1 | `sync/0.32.16-0.32.19-dev` | `develop` | Draft |
| #2 | `automation/bootstrap-ci` | `develop` | Draft |
| #3 | `import/0.32.19-dev-integrated` | `develop` | Draft |
| #4 | `feature/open-source-first` | `import/0.32.19-dev-integrated` | Draft |
| #5 | `work/auth-ui-circles` | `work/maplibre-migration` | Draft |
| #6 | `docs/development-workflow` | `work/auth-ui-circles` | Draft |

### Hallazgos de topología

- `main` y `develop` están divergidas: `develop` tiene 5 commits que no están en `main`, y `main` tiene 9 commits que no están en `develop`.
- `import/0.32.19-dev-integrated` está 403 commits por delante de `develop`, sin commits exclusivos de `develop` según la comparación consultada.
- `work/maplibre-migration` está divergida respecto de `import/0.32.19-dev-integrated`: 17 commits exclusivos en la primera y 9 exclusivos en la segunda.
- `work/auth-ui-circles` está 107 commits por delante de `work/maplibre-migration`.
- Las ramas consultadas reportaron `protected: false`; no se debe asumir que GitHub impone protección de rama o revisiones obligatorias.

**Conclusión operativa:** todavía no hay evidencia suficiente para declarar una rama canónica de integración. No seleccionar automáticamente `main`, `develop` ni la rama más reciente. Tampoco asumir que PR #4 es antecesor directo de PR #5: sus bases y comparaciones muestran una topología que debe reconciliarse primero.

Hasta resolverlo:
1. No abrir nuevos PR funcionales independientes.
2. No cambiar bases, fusionar, cerrar ni reescribir PR #1–#5.
3. Mantener el trabajo nuevo aislado en ramas con alcance claro, pero no abrir el PR hasta definir su destino.
4. Preparar un mapa de dependencias por commits y diferencias entre ramas; decidir la base canónica con el propietario.
5. Si una tarea es una continuación directa de PR #5, declarar expresamente esa dependencia y no presentarla como trabajo independiente.

### CI y selección de ramas

En el workflow CI observado en `work/auth-ui-circles`:
- Los eventos `push` se activan en `develop`, `main` y `work/auth-ui-circles`.
- Los eventos `pull_request` se activan cuando el destino es `develop`, `main` o `work/maplibre-migration`.

El PR #6 apunta a `work/auth-ui-circles`, que no figura entre los destinos del evento `pull_request`. Por eso el SHA `0bf9aaae597810abbc9fa98932d5a7407426baba` no tiene check runs ni estados de CI registrados; el estado `pending` sin checks no es un fallo de pruebas. Es una limitación de los filtros actuales del workflow y de la base elegida para este PR apilado.

Regla para evitar falsos verdes o falsos rojos:
- Antes de abrir un PR, comprobar que su rama base está incluida en los filtros del workflow correspondiente.
- Si es documentación exclusivamente, sin código, dependencias, CI, configuración ejecutable ni contratos, puede validarse con revisión de contenido, enlaces y diff; declarar explícitamente que no hubo CI.
- Si toca código, scripts, workflows, dependencias, configuración o contratos, exigir CI aplicable sobre el SHA exacto.
- No cambiar la base solo para provocar CI: primero comprobar que el diff resultante no incorpore cambios ajenos ni rompa la cadena de dependencias.
- Un resultado de CI de otro SHA o de otra rama no valida el commit actual.

## 12. Criterios de decisión para elegir rama base

Antes de crear una rama nueva, registrar en la tarea:

1. **Base y SHA:** rama exacta y commit de partida.
2. **Motivo:** por qué esa base contiene las dependencias necesarias.
3. **Relación con PR abiertos:** independiente, continuación o dependencia explícita.
4. **Destino del PR:** debe coincidir con el flujo de integración aprobado y con los filtros CI.
5. **Tamaño del diff esperado:** confirmar que no arrastra cambios de otras funcionalidades.
6. **Riesgo de integración:** migraciones, contratos API, esquema Room, configuración, seguridad y compatibilidad.

Si no se pueden responder esos puntos con evidencia, la tarea puede investigarse o prepararse, pero no se abre el PR todavía.



## Auditoría de topología e integración — snapshot 2026-12-10

### Estado de los PR

| PR | Base | Rama origen | Estado | Observación |
|---|---|---|---|---|
| #1 | `develop` | `sync/0.32.16-0.32.19-dev` | Draft | README/CHANGELOG coinciden parcialmente con el alcance documental de #3. |
| #2 | `develop` | `automation/bootstrap-ci` | Draft | Añade un segundo workflow de CI; revisar solapamiento con `ci.yml` de #3 antes de integrar. |
| #3 | `develop` | `import/0.32.19-dev-integrated` | Draft | Importación principal; 405 commits, 170 archivos. |
| #4 | `import/0.32.19-dev-integrated` | `feature/open-source-first` | Draft | 45 commits exclusivos y 9 commits de la base que no están en la rama; GitHub informa no fusionable. |
| #5 | `work/maplibre-migration` | `work/auth-ui-circles` | Draft | 107 commits funcionales sobre su base; mantener sin merge. |
| #6 | `work/auth-ui-circles` | `docs/development-workflow` | Draft | 6 commits documentales; su base avanzó después de crearse esta rama. |

### Relaciones entre ramas verificadas

- `main` y `develop` están divergidas: 5 commits exclusivos en `develop` y 9 exclusivos en `main`.
- `import/0.32.19-dev-integrated` está 403 commits por delante de `develop` en la comparación registrada.
- `work/maplibre-migration` y la rama importada están divergidas: 17 commits exclusivos en la primera y 9 exclusivos en la segunda.
- `work/auth-ui-circles` está 107 commits por delante de `work/maplibre-migration`, sin commits exclusivos de la base en esa comparación.
- `docs/development-workflow` está 6 commits por delante de `work/auth-ui-circles` en su comparación original. La rama base recibió después documentación adicional; no se reescribe esta rama automáticamente.

### Consecuencia para integración

No existe todavía una cadena lineal segura de PR. #4 no debe integrarse sobre la base actual sin resolver su divergencia. #5 depende de la línea `work/maplibre-migration`, no de la rama importada actual. #1 y #3 comparten archivos documentales; #2 introduce automatización adicional que debe compararse con el workflow de #3. No seleccionar una rama canónica ni cambiar bases automáticamente.

### Cobertura CI por rama destino

El workflow `.github/workflows/ci.yml` de la línea de #5 filtra PR hacia `develop`, `main` y `work/maplibre-migration`. Por ello:
- PR #3 hacia `develop`: CI activable y ejecutada.
- PR #5 hacia `work/maplibre-migration`: CI activable.
- PR #4 hacia `import/0.32.19-dev-integrated`: no coincide con el filtro.
- PR #6 hacia `work/auth-ui-circles`: no coincide con el filtro.

La configuración de push cubre `develop`, `main` y `work/auth-ui-circles`, pero no sustituye el evento de PR que falta para #4 y #6. No ampliar filtros hasta decidir qué ramas seguirán siendo bases de integración; hacerlo ahora podría consolidar una topología provisional.

### Divergencia de estrategia cartográfica

La base `work/maplibre-migration` usa MapLibre con estilo vectorial OpenFreeMap y atribución documentada mediante el control del SDK. PR #4 plantea una línea distinta: teselas raster OSM configurables, con `tile.openstreetmap.org` solo como fallback de pruebas interactivas de bajo volumen. Ambas líneas parten de una base común antigua y no deben combinarse a ciegas. Antes de integrar cartografía hay que elegir proveedor/estilo, confirmar atribución y políticas de uso, y validar Costa Rica, Android 10/14/16 y consumo.

### Decisión de esta auditoría

- Mantener #1–#6 abiertos y Draft.
- No fusionar, cerrar, cambiar base, rebasear ni hacer force-push.
- No modificar `main` ni `develop`.
- Resolver primero la estrategia de integración y la línea cartográfica; después ajustar los filtros CI a las bases realmente aprobadas.
