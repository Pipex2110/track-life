# Life Track

**Aplicación Android nativa + backend API.**  
**Versión de referencia:** 0.32.19-dev  
**Estado:** desarrollo activo; no aprobada para producción.

Life Track busca ofrecer seguimiento y compartición voluntaria de ubicación, círculos, sincronización offline y flujos SOS. La privacidad y el consentimiento explícito son requisitos centrales.

## Estado del proyecto

- La rama de trabajo integra el árbol de código Android y backend y la documentación de entregas 0.32.16–0.32.19.
- Backend compileall/pytest, Android unit tests y Android Lint aprobaron en ejecuciones CI documentadas.
- La CI global continúa fallando por indisponibilidad del emulador durante el smoke test instrumentado. No se consideran aprobadas las pruebas instrumentadas.
- PostgreSQL real, Firebase/FCM, SMTP, pruebas físicas y validación integral de privacidad/producción siguen pendientes.
- No existe aprobación de release estable ni certificación de funcionamiento SOS para emergencias.

Consulta el [estado maestro](docs/ESTADO_MAESTRO_PROYECTO_LIFE_TRACK.md) para el detalle vigente y la evidencia.

## Navegación

- [Documentación principal](docs/README.md)
- [Roadmap priorizado](docs/ROADMAP.md)
- [Arquitectura](docs/ARQUITECTURA.md)
- [Seguridad y privacidad](docs/SEGURIDAD_PRIVACIDAD.md)
- [Plan y estado de pruebas](docs/PRUEBAS.md)
- [Registro de decisiones](docs/DECISIONES.md)
- [Auditoría técnica 0.32.19](docs/AUDITORIA_TECNICA_0.32.19.md)
- [Historial de entregas](docs/RELEASES_0.32.16-0.32.19.md)
- [Diseño de producto](design/README.md)
- [Expedientes de versiones](releases/README.md)
- [Changelog](CHANGELOG.md)

## Tecnologías principales

### Android
Kotlin, Jetpack Compose, Room, WorkManager, OkHttp, Google Maps Compose y Firebase Cloud Messaging.

### Backend
FastAPI, SQLAlchemy, PostgreSQL, Alembic, Pydantic, autenticación JWT/refresh sessions, Argon2/pwdlib, Firebase Admin y SMTP.

## Requisitos de seguridad y privacidad

- La ubicación debe ser opt-in y nunca activarse automáticamente al abrir la app, iniciar sesión o navegar por un círculo/mapa.
- No subir secretos, claves privadas, tokens, archivos `.env` ni credenciales Firebase.
- Los placeholders de API, Maps y Firebase deben configurarse por entorno antes de una distribución funcional.
- La política de backup y retención de datos de ubicación requiere cierre.
- No declarar SOS listo para producción hasta completar pruebas de backend, integraciones, Android y dispositivos reales.

## Desarrollo

Usa Java 17 y Gradle Wrapper del repositorio. Revisa los documentos de arquitectura y pruebas antes de ejecutar o modificar flujos sensibles. No ejecutar operaciones destructivas sobre el repositorio sin revisar primero los cambios locales.

## Ramas y publicaciones

La rama de integración actual es `import/0.32.19-dev-integrated`. La rama `main` se mantiene separada y no debe recibir cambios sin autorización expresa. Los expedientes en `releases/` documentan versiones; no equivalen a GitHub Releases ni a artefactos oficiales.
