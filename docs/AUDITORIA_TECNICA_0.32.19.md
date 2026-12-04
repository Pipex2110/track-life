# Auditoría técnica inicial — Life Track 0.32.19-dev

Fecha: 2026-12-04  
Rama auditada: `import/0.32.19-dev-integrated`  
Alcance: revisión estática del código publicado y resultados disponibles de GitHub Actions. No equivale a una certificación de seguridad ni a pruebas físicas.

## Estado comprobado

- Backend: compilación de sintaxis Python correcta.
- Backend: 58 pruebas aprobadas en GitHub Actions con Python 3.12 y SQLite en memoria; una advertencia deprecada de Starlette/AnyIO.
- Android: configuración inspeccionada: Android Gradle Plugin 8.7.3, Kotlin 2.0.21, compile/target SDK 35, min SDK 26, Java bytecode 17.
- La combinación AGP 8.7 requiere Gradle 8.9; el proyecto declara Gradle 8.9.
- Se publicó `gradle-wrapper.jar` en esta rama.
- Se añadió SHA-256 oficial para la distribución Gradle 8.9 y CI pasó a ejecutar tareas mediante `./gradlew`, con validación del Wrapper.
- CI incorpora `:app:lintDebug` y conserva APKs y reportes como artefactos.
- La ejecución Android más reciente está pendiente de resultados; no se declara APK generado hasta comprobar artefactos.

## Hallazgos y riesgos

### H-01 — Rate limiting y WebSocket son locales al proceso (alto para despliegue multiinstancia)

`backend/app/ratelimit.py` almacena contadores en memoria; `LiveHub` en `backend/app/main.py` mantiene conexiones WebSocket en memoria. El código lo documenta expresamente.

Impacto: con varios workers de Uvicorn o varias réplicas, cada proceso mantiene límites y conexiones distintos. Los límites de autenticación pueden multiplicarse por el número de procesos y los eventos de ubicación/SOS no se difunden a sockets conectados a otras réplicas.

Recomendación antes de escalar: rate limit compartido (por ejemplo Redis) y pub/sub o un broker para eventos WebSocket. Mantener una sola instancia/proceso reduce el problema temporalmente, pero no sustituye la solución distribuida.

### H-02 — Configuración de producción no está lista (bloqueante para una versión utilizable)

El APK usa por defecto `https://api.example.invalid` como URL de API; Maps usa `REPLACE_WITH_GOOGLE_MAPS_KEY` y los identificadores Firebase quedan vacíos si no se proporcionan propiedades Gradle.

Impacto: el APK de CI puede compilar e instalarse, pero no podrá conectarse al backend real ni mostrar el mapa/recibir push correctamente con esos valores.

Acción: configurar URL HTTPS real, clave restringida de Maps y configuración Firebase por entorno. No incluir credenciales privadas ni service-account de Firebase en el APK o repositorio.

### H-03 — Datos locales de ubicación pueden entrar en copias de seguridad Android (alto, decisión de privacidad pendiente)

El manifiesto declara `allowBackup=true`. Las reglas actuales excluyen únicamente `sharedpref/lifetrack_secure_session.xml`; la base Room `lifetrack.db` contiene muestras de ubicación, rutas y datos locales.

Impacto: según el mecanismo de backup/transferencia habilitado en el dispositivo, el historial local podría incluirse en una copia de seguridad. La sesión cifrada sí está excluida.

Decisión requerida: confirmar si Life Track debe permitir restaurar historial local desde backup. Si la prioridad es privacidad por defecto, excluir el dominio `database` en backup y device-transfer; si se conserva backup, documentar consentimiento, cifrado y retención.

### H-04 — Pruebas backend no cubren PostgreSQL real ni servicios externos (medio)

El fixture de pruebas fija `DATABASE_URL=sqlite://`, desactiva rate limiting y desactiva mantenimiento. Las 58 pruebas verifican lógica API en SQLite, no concurrencia PostgreSQL, migraciones reales, SMTP o FCM.

Acción: añadir job de integración con PostgreSQL (migraciones Alembic + pruebas), y pruebas de contrato/mocks para FCM y SMTP. Ejecutar pruebas reales con Firebase antes de producción.

### H-05 — Retención y privacidad de historial deben quedar explícitas (medio)

Al desactivar compartir ubicación, el backend revoca visibilidad en el círculo, pero conserva el historial de ubicaciones del usuario. Existe una política configurable de retención (90 días por defecto).

Acción: definir claramente en producto que desactivar compartir detiene nuevas publicaciones/visibilidad en ese círculo y aclarar qué ocurre con el historial propio y los datos exportados. Revisar el job de purga en un entorno PostgreSQL.

## Controles positivos observados

- La membresía se crea con `sharing_enabled=false`; la app no solicita iniciar el seguimiento automáticamente al abrirse.
- La UI inicia el servicio de seguimiento mediante una acción explícita de alternancia y permisos.
- El backend rechaza publicar ubicación si el usuario no activó voluntariamente compartir en al menos un círculo.
- La lectura de ubicaciones del círculo filtra por membresías con compartir activado.
- Los tickets WebSocket son de un solo uso, tienen caducidad breve y se almacenan como hash.
- El secreto JWT predeterminado se rechaza en modo producción si no se sustituye por uno largo.
- El cambio de contraseña revoca sesiones de actualización activas.

## Próximas acciones técnicas

1. Completar compilación, unit tests, lint, APK e instrumentación en emulador.
2. Añadir pruebas backend con PostgreSQL y validar migraciones desde una base vacía y una versión anterior.
3. Resolver H-01 antes de desplegar más de un worker/réplica.
4. Configurar endpoints y servicios reales sin secretos en el repositorio.
5. Resolver la política de backup de ubicación (H-03) antes de publicar.
6. Pruebas físicas: permisos, seguimiento en segundo plano, ahorro de batería, pérdida de red, reinicio del teléfono, Android 10/14/16 y revocación de compartir.

## Límites de esta auditoría

No se han probado teléfonos físicos, Firebase real, SMTP real, un servidor PostgreSQL de producción, restauración de backups Android ni escenarios de red móvil. No declarar la app lista para producción ni SOS crítico hasta completar esas validaciones.

 
## Revisión de remediaciones — 2026-12-04

### H-02 — Configuración de producción: MITIGADO EN CÓDIGO; configuración real pendiente
- Se eliminó el fallback de release a `https://api.example.invalid` y a `REPLACE_WITH_GOOGLE_MAPS_KEY`.
- Los builds debug usan por defecto el endpoint del emulador `http://10.0.2.2:8000`; se puede sobrescribir con `LIFETRACK_API_URL`.
- Los builds release sustituyen la URL debug por el valor configurado y quedan bloqueados por `:app:validateReleaseConfiguration` si falta una URL HTTPS real, una clave Maps o cualquiera de los cuatro identificadores Firebase cliente.
- Se documentó la configuración externa en [CONFIGURACION_ENTORNOS.md](CONFIGURACION_ENTORNOS.md).
- No se inventaron ni añadieron endpoints, claves o credenciales reales. El backend real, Firebase, Maps y SMTP siguen sin estar configurados/verificados; por tanto, H-02 no se considera cerrado para producción.

### H-03 — Backups de ubicación: CORREGIDO EN CONFIGURACIÓN; VALIDACIÓN EN CI PENDIENTE
- `backup_rules.xml` y `data_extraction_rules.xml` excluyen ahora el dominio completo `database` tanto de cloud backup como de device transfer.
- Se mantiene la exclusión de las preferencias que contienen la sesión ligada al Keystore.
- Consecuencia intencional: el historial Room local no se restaura desde Android Backup ni se transfiere al cambiar de teléfono. La sincronización explícita/autorizada con backend es independiente.
- La corrección debe validarse con build Android y revisión de reglas; no se ha ejecutado aún una restauración real en un dispositivo.

**Alcance de esta remediación:** solo H-02 (protección contra configuración release incompleta) y H-03 (exclusión de backup). H-01, H-04 y H-05 continúan abiertos y requieren trabajo específico.


### Seguimiento H-02 — prueba del guard Release

Se añadió una validación CI específica de las rutas negativa y positiva de `:app:preReleaseBuild`. La ruta negativa debe fallar por el mensaje de API ausente; la positiva usa exclusivamente valores sintéticos. Esta prueba verifica el mecanismo fail-closed, no la validez de credenciales reales, conectividad con servicios ni la preparación para producción. Resultado pendiente del primer run posterior al cambio.
