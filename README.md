## Estado verificado — auditoría y endurecimiento (2026-12-05)

- Rama: `import/0.32.19-dev-integrated`; HEAD documental `4256bdbc58c76f2e352ee3b479abd205dc1134fa`. PR #3 draft y abierto hacia `develop`; sin merge, `main` intacta.
- SEC-09: sincronización GPS offline y revocación de consentimiento serializadas; prueba determinista de carrera.
- SEC-10: pruebas PostgreSQL de consumo concurrente de invitación y ampliación de pruebas de eliminación de cuenta.
- SEC-11: OutboxSyncWorker falla de forma cerrada sin sujeto de cuenta; conserva la cola sin transmitir; prueba unitaria añadida.
- CI backend/PostgreSQL/guard Release aprobados en runs recientes. Android ha sufrido HTTP 429 externo al descargar Robolectric/Maven Central; la validación completa del HEAD documental queda pendiente hasta que Android termine correctamente.
- H-04 parcial (FCM real pendiente; SMTP congelado), H-05 funcionalmente cerrado con pruebas físicas/operación pendientes; H-01 single-process; H-02 infraestructura real pendiente; H-03 backup/restore físico pendiente.
- No se genera ni publica APK/AAB oficial hasta completar funcionalidad, auditorías, infraestructura y aceptación.

[Estado maestro](docs/ESTADO_MAESTRO_PROYECTO_LIFE_TRACK.md) · [Seguridad](docs/SEGURIDAD_PRIVACIDAD.md) · [Pruebas](docs/PRUEBAS.md) · [Roadmap](docs/ROADMAP.md) · [Changelog](CHANGELOG.md)

---

# Life Track

**Aplicación Android nativa + backend API.**  
**Versión de referencia:** 0.32.19-dev  
**Estado:** desarrollo activo; no aprobada para producción.

Life Track busca ofrecer seguimiento y compartición voluntaria de ubicación, círculos, sincronización offline y flujos SOS. La privacidad y el consentimiento explícito son requisitos centrales.

## Estado del proyecto

- La rama de trabajo integra el árbol de código Android y backend y la documentación de entregas 0.32.16–0.32.19.
- [CI #335 push](https://github.com/Pipex2110/track-life/actions/runs/47461561112) y [#336 PR](https://github.com/Pipex2110/track-life/actions/runs/47461563280), commit `1f00293715922e813b8874e8ffe729eb7d49f28f`: **SUCCESS, 4/4 jobs**. Backend SQLite: 78 passed, 4 skipped, 1 warning; PostgreSQL 16/Alembic: 82 passed, 1 warning; Android unit tests, Lint, debug APK, AndroidTest APK y smoke instrumentado API 35: SUCCESS. El guard Release positivo/negativo también quedó aprobado en [#332](https://github.com/Pipex2110/track-life/actions/runs/47460861148) y [#333](https://github.com/Pipex2110/track-life/actions/runs/47460867234), 4/4 jobs.
- El smoke test instrumentado API 35 sí se ejecutó correctamente en esos runs; no confundirlo con pruebas en teléfonos físicos.
- H-05 (retención de GPS durante 90 días) está cerrado y validado en CI; no implica verificación de purga real en producción.
- H-04 tiene PostgreSQL, migraciones, concurrencia y pruebas de adaptadores con mocks validados; FCM real sigue pendiente. SMTP real está congelado por decisión del propietario y no se ejecutará por ahora.
- H-01 está mitigado solo para despliegue de un proceso; H-02 está mitigado en configuración de código, con infraestructura real pendiente; H-03 tiene reglas de exclusión de backup implementadas, pendientes de prueba física.
- El guard de Release exige keystore existente y credenciales explícitas; pruebas negativa y positiva con keystore efímero aprobadas en CI. Esto no valida una clave real ni autoriza publicar.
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
- La retención de GPS de 90 días está implementada en backend y Android; también se rechaza GPS vencido en el endpoint directo `/locations`.
- No declarar SOS listo para producción hasta completar pruebas de backend, integraciones, Android y dispositivos reales.

## Desarrollo

Usa Java 17 y Gradle Wrapper del repositorio. Revisa los documentos de arquitectura y pruebas antes de ejecutar o modificar flujos sensibles. No ejecutar operaciones destructivas sobre el repositorio sin revisar primero los cambios locales.

## Ramas y publicaciones

La rama de integración actual es `import/0.32.19-dev-integrated`. La rama `main` se mantiene separada y no debe recibir cambios sin autorización expresa. Los expedientes en `releases/` documentan versiones; no equivalen a GitHub Releases ni a artefactos oficiales.
