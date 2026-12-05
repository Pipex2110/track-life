# Life Track — Roadmap Maestro 1.1

**Aprobación del propietario:** aprobada el 2026-12-04.  
**Versión de referencia:** 0.32.19-dev.  
**Rama de trabajo:** `import/0.32.19-dev-integrated`.  
**Estado del producto:** desarrollo activo; no listo para producción ni publicación oficial.

Este plan ordena el trabajo por dependencias, riesgo, seguridad y calidad. No representa fechas comprometidas ni declara tareas implementadas. Cada fase se cierra únicamente con evidencia verificable.

## Estado de ejecución vigente — 2026-12-05

- Rama activa: `import/0.32.19-dev-integrated`; PR #3 draft hacia `develop`, no fusionado; `main` intacta.
- SEC-09: carrera de consentimiento entre sincronización GPS offline y revocación corregida con bloqueo por usuario, revalidación y commit conjunto; prueba determinista incluida.
- SEC-10: concurrencia de invitaciones cubierta en PostgreSQL; eliminación de cuenta y protección de círculos del propietario con pruebas ampliadas.
- SEC-11: OutboxSyncWorker no procesa cola si no puede resolver el sujeto de cuenta; conserva datos y no transmite; prueba unitaria añadida.
- CI reciente: backend, PostgreSQL + Alembic y guard Release aprobados. Android tuvo HTTP 429 externo de Maven Central en una ejecución; otras seguían activas. CI 4/4 del HEAD documental pendiente.
- H-01: single-process; coordinación distribuida pendiente. H-02: infraestructura real HTTPS/Maps/Firebase pendiente. H-03: reglas de backup implementadas; pruebas físicas pendientes. H-04: FCM real pendiente de staging/autorización; SMTP congelado. H-05: cerrado funcionalmente, con pruebas físicas y operación real pendientes.
- No generar APK/AAB oficial ni publicar hasta completar auditorías, infraestructura, aceptación y pruebas físicas.

- [Push 47479803733](https://github.com/Pipex2110/track-life/actions/runs/47479803733) y [PR 47479808117](https://github.com/Pipex2110/track-life/actions/runs/47479808117): backend, PostgreSQL + Alembic y guard Release SUCCESS. Un intento Android no pudo descargar `org.robolectric:nativeruntime-dist-compat:1.0.16` por HTTP 429 de Maven Central; es fallo de infraestructura externa, no una aserción funcional.
- [Push 47479820656](https://github.com/Pipex2110/track-life/actions/runs/47479820656) y [PR 47479824551](https://github.com/Pipex2110/track-life/actions/runs/47479824551): backend, PostgreSQL + Alembic y guard Release SUCCESS; Android seguía ejecutándose al corte.
- Runs posteriores [47479827244](https://github.com/Pipex2110/track-life/actions/runs/47479827244), [47479827707](https://github.com/Pipex2110/track-life/actions/runs/47479827707) y [47479829750](https://github.com/Pipex2110/track-life/actions/runs/47479829750) en cola/en ejecución. No declarar CI completa del HEAD documental hasta 4/4 SUCCESS.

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
