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


## Auditoría de integración y decisión cartográfica — actualización 2026-12-11

> Esta actualización sustituye las cifras provisionales del snapshot 2026-12-10 cuando difieran. Se volvió a consultar GitHub el 2026-12-11; no se modificaron refs ni bases.

### 1. Topología actual confirmada

| PR | Base actual | Head actual | Commits declarados por GitHub | CI del HEAD |
|---|---|---|---:|---|
| #1 | `develop` | `sync/0.32.16-0.32.19-dev` | 3 | Sin ejecución |
| #2 | `develop` | `automation/bootstrap-ci` | 7 | Run antiguo fallido |
| #3 | `develop` | `import/0.32.19-dev-integrated` | 405 | CI #692, 4/4 SUCCESS |
| #4 | `import/0.32.19-dev-integrated` | `feature/open-source-first` | 45 | Sin ejecución |
| #5 | `work/maplibre-migration` | `work/auth-ui-circles` | 109 | CI #696, 5/5 SUCCESS |
| #6 | `work/auth-ui-circles` | `docs/development-workflow` | 7 | Sin ejecución |

Los seis PR siguen abiertos y Draft. GitHub devuelve `mergeable: true` en la consulta actual para todos; este indicador solo significa que GitHub no detecta un conflicto textual inmediato con la base indicada. No valida dependencias funcionales ni la integración entre PR.

Evidencias: CI #692 (`675c8e0768bdf8a98ec402088d661e0f841f2a86`) y CI #696 (`7eba16989889bc13c875f1573826a378dbe9aaed`). La CI antigua de PR #2 (`47379270553`) falló en `Verify required project files`; los jobs Android y backend se omitieron. No usar esa ejecución antigua como validación de los HEAD actuales.

### 2. Comparaciones de ramas actualizadas

| Base → head | Ahead | Behind | Lectura |
|---|---:|---:|---|
| `main` → `develop` | 5 | 9 | Ramas divergidas |
| `develop` → `import/0.32.19-dev-integrated` | 405 | 0 | Importación descendiente de develop |
| `import/0.32.19-dev-integrated` → `work/maplibre-migration` | 17 | 11 | Divergencia real |
| `import/0.32.19-dev-integrated` → `feature/open-source-first` | 45 | 11 | Divergencia real |
| `import/0.32.19-dev-integrated` → `work/auth-ui-circles` | 126 | 11 | Divergencia real |
| `work/maplibre-migration` → `work/auth-ui-circles` | 109 | 0 | PR #5 sí está apilada sobre la rama MapLibre |
| `work/auth-ui-circles` → `docs/development-workflow` | 7 | 2 | PR #6 quedó detrás de su base |

La comparación importación → Auth/UI modifica 36 archivos y comparte áreas críticas con la importación: `MainActivity.kt`, `app/build.gradle.kts`, `backend/app/main.py`, `backend/app/ratelimit.py`, `docker-compose.yml`, CI, configuración y documentación. No es correcto tratar PR #5 como un pequeño cambio visual independiente.

PR #4 y PR #5 son líneas hermanas, no una secuencia: comparten el ancestro `cd9a29c8153a7551c234144cb61a634d04fd03ff), pero PR #4 tiene 45 commits exclusivos y PR #5 contiene la línea MapLibre más 109 commits de Auth/UI. No fusionar ambas estrategias cartográficas entre sí.

### 3. Ruta de integración recomendada (sin ejecutar merges)

**Objetivo:** conservar la importación validada como base de referencia y llevar hacia ella la línea funcional de PR #5, que ya tiene CI 5/5.

1. Mantener PR #3 como referencia de la importación y su SHA validado. Su merge a `develop` requiere autorización expresa.
2. Crear, cuando se autorice, una rama temporal de integración desde el HEAD exacto de `import/0.32.19-dev-integrated`; no trabajar directamente sobre `develop`.
3. Incorporar primero la línea ancestro `work/maplibre-migration` mediante un merge explícito en esa rama temporal. Resolver los 11 commits exclusivos de importación y los 17 exclusivos de MapLibre revisando archivo por archivo.
4. Incorporar después `work/auth-ui-circles`, que desciende de `work/maplibre-migration`. Revisar especialmente Room 2.7.2/schema, migración Google Identity 0009, auth/círculos, backend, rate limiter, Caddy, Compose, CI y `MainActivity`.
5. Ejecutar CI completa sobre el SHA de integración, no reutilizar los checks de PR #3 o #5 como si validaran el merge combinado.
6. Solo después de resolver y validar esa integración, decidir si la rama temporal sustituye la línea de trabajo actual y actualizar PR/base con autorización.

**Tratamiento de PR #4:** no fusionarla completa en esta ruta. Mantenerla como propuesta alternativa de cartografía. Si se necesitan aportes únicos (por ejemplo, estado visible de error/reintento o pruebas de atribución), extraerlos selectivamente a una tarea pequeña sobre la rama de integración elegida, con pruebas propias. No cherry-pick de los 45 commits.

**PR #1 y #2:** posponer. Comparar sus cambios de README/CHANGELOG y workflows con la importación antes de integrar; evitar duplicar automatización. El fallo histórico de #2 debe analizarse sobre su HEAD actual si se decide retomarlo.

### 4. Decisión cartográfica recomendada

**Motor:** conservar MapLibre Native Android 13.8.0 con el artefacto multi-backend Vulkan/OpenGL de la línea `work/maplibre-migration`. La documentación de esa rama registra un SIGSEGV en el renderer OpenGL del primer intento Android 10; el artefacto multi-backend evita forzar ese renderer. La CI #696 valida el proyecto de esa rama de trabajo, pero aún falta la validación visual/manual en AVD Android 10, 14 y 16.

**Estilo/proveedor inicial:** preferir el estilo vectorial Dark de OpenFreeMap usado por PR #5 como candidato para desarrollo y pruebas. Se alinea con MapLibre + datos OpenStreetMap, no requiere clave API en el código y evita depender del servidor comunitario de teselas raster estándar de OSM. No ofrece SLA por ser una instancia pública; no se declara proveedor de producción ni disponibilidad garantizada.

**No adoptar el fallback raster de PR #4:** `MAP_TILE_URL` vacío cae en `https://tile.openstreetmap.org/{z}/{x}/{y}.png`. Aunque PR #4 añade User-Agent y caché OkHttp, ese endpoint no debe quedar como fallback silencioso para usuarios ni Release. La rama también añade una política local de `Cache-Control: max-age=604800` cuando la respuesta del servidor no trae cabeceras de caché; no copiar esa alteración de cabeceras sin revisión de política y semántica HTTP.

**Mejoras a extraer de PR #4 sin adoptar su proveedor:** estado de error y reintento accesible, control de atribución explícito, configuración inyectable del estilo/proveedor y pruebas de fallo de red. Deben implementarse de forma independiente y probarse con el estilo vectorial elegido.

### 5. Condiciones técnicas antes de cerrar la decisión

- Convertir la URL del estilo vectorial en configuración explícita, validada como HTTPS. Debug puede usar el estilo público elegido; Release debe exigir una URL de estilo aprobada explícitamente, no heredar silenciosamente un endpoint de desarrollo.
- Mantener atribución visible y accesible; comprobar créditos de OpenFreeMap, OpenMapTiles y OpenStreetMap en la vista real.
- Añadir estados de carga, fallo, reintento y recuperación de conectividad; no dejar un mapa vacío sin explicación.
- Verificar cámara, marcadores propios/familiares, rutas y segmentos por velocidad; la fuente de verdad de ubicación sigue siendo Life Track/GPS, no el proveedor del mapa.
- Medir tamaño APK/AAB, RAM, estabilidad y batería. El artefacto multi-backend incluye bibliotecas nativas adicionales; medir el coste real antes de optimizar.
- Probar cobertura en Costa Rica, especialmente San José y zonas rurales; comparar detalle de calles, lugares y actualización de datos OSM.
- No implementar precarga/offline ni utilizar servicios públicos como CDN. Si se requiere independencia operativa, evaluar autoalojamiento vectorial/PMTiles con costes de almacenamiento, ancho de banda y actualización documentados.

### 6. Decisión operativa

- Ruta preferida para integración: importación #3 → línea MapLibre → Auth/UI #5, mediante rama temporal y CI combinada.
- Candidato cartográfico: MapLibre + estilo vectorial OpenFreeMap para pruebas, con proveedor configurable y guard Release pendiente.
- PR #4: alternativa no integrada; extraer solo mejoras genéricas justificadas.
- No cambiar bases, fusionar, rebasear, force-push, cerrar PR ni tocar `main`/`develop` durante esta fase de análisis.
- Esta recomendación es técnica y reversible; no convierte ninguna PR Draft en aprobada para merge o publicación.


## Cartografía enriquecida de Costa Rica — fuentes institucionales y capas complementarias

Esta estrategia amplía la decisión de motor/proveedor descrita arriba. **OpenStreetMap + MapLibre + OpenFreeMap** es la base cartográfica aceptada para Costa Rica; el objetivo no es sustituirla por un único mapa institucional, sino enriquecerla con capas oficiales y especializadas que aporten información local verificable.

### Fuentes identificadas en la investigación previa

| Fuente | Aporte esperado | Papel propuesto | Estado/precaución |
|---|---|---|---|
| OpenStreetMap (OSM) | Calles, carreteras, caminos y rutas secundarias | Red vial base y referencias de navegación visual | Revisar cobertura local y atribución; no depender del servidor público de teselas OSM para producción |
| LanammeUCR | Inventario geográfico de puentes: nombre/ID, provincia, cantón, distrito, ruta, kilometraje, coordenadas y atributos estructurales/inspección disponibles | Primera capa temática a investigar e integrar | Confirmar dataset vigente, descarga/API, sistema de coordenadas, fecha de actualización, licencia y permisos de redistribución |
| SNIT / IGN Costa Rica | Cartografía oficial y servicios geográficos WMS, WMTS y WFS; potenciales capas de red vial, límites administrativos, hidrografía y cuerpos de agua | Contraste y enriquecimiento oficial; priorizar servicios vectoriales WFS o descargas cuando estén disponibles | Inventariar capa por capa: disponibilidad real, escala, precisión, fecha, CRS, licencia y restricciones |
| MOPT | Información institucional de red vial y cartografía de referencia | Contraste de red vial oficial y fuente complementaria | En la revisión anterior se identificó un servicio WMS de imagen; un WMS no equivale a datos vectoriales editables ni permite extraer geometrías fiables por sí solo. No asumir que ofrece una descarga vectorial sin verificarla |

### Orden de incorporación propuesto

1. **Puentes LanammeUCR:** primera capa temática prioritaria por su valor para reconocer infraestructura vial. Empezar con ubicación, identificador/nombre y atributos públicos no sensibles; mostrar detalles adicionales solo si los datos y permisos lo permiten.
2. **Red vial OSM:** asegurar calles urbanas, carreteras nacionales, rutas secundarias y caminos rurales. Detectar zonas de baja cobertura y comparar con fuentes oficiales.
3. **SNIT/IGN:** evaluar por separado red vial oficial, límites administrativos, ríos y cuerpos de agua. Incorporar únicamente capas que aporten precisión o contexto adicional, no duplicados que empeoren el mapa.
4. **MOPT:** utilizar como referencia/contraste mientras el servicio disponible sea WMS de imagen. Si aparece un dataset vectorial oficial descargable, evaluarlo como una fuente independiente antes de integrarlo.

### Pipeline técnico propuesto

- Mantener OSM/OpenFreeMap como mapa base visual.
- Descargar o consultar las fuentes institucionales solo desde un proceso de ingestión controlado, nunca a partir de cada movimiento GPS de un usuario.
- Normalizar geometrías y atributos, documentar CRS original y reproyectar de forma explícita a WGS84/EPSG:4326 cuando corresponda.
- Depurar geometrías inválidas, duplicados, coordenadas fuera de Costa Rica y atributos incompatibles; conservar procedencia, fecha de captura/actualización y licencia por entidad.
- Convertir las capas seleccionadas a GeoJSON durante la preparación/validación y después generar teselas vectoriales o un servicio propio eficiente para MapLibre.
- Mantener capas separadas y activables: red vial complementaria, puentes, hidrografía y límites. No mezclar atributos institucionales dentro de los datos base OSM.
- Mostrar atribución de cada fuente de forma visible y conservar metadatos de procedencia en la documentación y en el pipeline.
- Versionar los datasets y permitir actualizaciones periódicas controladas, con comparación de cambios y rollback de una publicación cartográfica defectuosa.

### Reglas de calidad y aceptación

- Verificar licencia y derecho de redistribución/transformación antes de almacenar, convertir, publicar o empaquetar cada fuente.
- No inferir que una capa WMS permite descarga o reutilización de datos vectoriales.
- Comparar geometrías y atributos sin borrar silenciosamente diferencias entre OSM y las fuentes oficiales; resolver conflictos con reglas documentadas.
- Comprobar cobertura urbana y rural en Costa Rica, especialmente calles secundarias, caminos rurales, puentes y cruces de ríos.
- Validar coordenadas y posiciones visualmente contra puntos de control conocidos; registrar precisión/escala y fecha de cada fuente.
- Medir el tamaño de teselas, latencia, consumo de datos, memoria y batería en Android 10, 14 y 16.
- No incluir información estructural o de inspección de puentes como dato operacional crítico sin verificar vigencia y responsabilidad de la fuente.
- No activar descargas offline ni precarga masiva hasta tener una política de datos y licencias aprobada.

### Decisión consolidada

La estrategia cartográfica de Life Track queda definida en dos niveles:

1. **Base de visualización:** MapLibre + OpenFreeMap vectorial, con datos OSM, como candidato para la primera versión funcional.
2. **Enriquecimiento de Costa Rica:** LanammeUCR (puentes) como primera capa prioritaria; SNIT/IGN para evaluar red vial, hidrografía y límites oficiales; MOPT como contraste hasta confirmar una fuente vectorial utilizable.

Esta sección conserva la investigación anterior y evita reducir la decisión cartográfica a elegir entre teselas vectoriales o raster. La selección final de cada capa queda condicionada a validar disponibilidad actual, licencia, precisión y actualización antes de incorporarla.
