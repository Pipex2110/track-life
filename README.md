# Life Track — 0.32.1-dev

Aplicación de seguimiento familiar y ubicación compartida. El artefacto de desarrollo completo 0.32.1-dev se genera fuera de GitHub; el repositorio GitHub aún no contiene el árbol completo de código fuente.

## Estado de validación 0.32.1-dev (2026-12-03)

- Backend: 44/44 pruebas PASS en SQLite + FastAPI TestClient.
- Cinco pruebas nuevas cubren aislamiento de ubicaciones por círculo, revocación de compartir, idempotencia de sync por usuario, reintentos de ubicación y emisión de tickets WebSocket.
- La suite usa un adaptador temporal Argon2 externo al proyecto porque `pwdlib` no se pudo instalar por un fallo DNS. No equivale a validar con la dependencia oficial.
- Sintaxis Python y YAML: PASS.
- PostgreSQL 16, Docker, Gradle/Android, Firebase, SMTP, Proxmox y dispositivos físicos: pendientes.

## Documentación de esta versión

- `docs/VALIDACION_TECNICA_0.32.1-dev.md`: alcance, resultados, limitaciones y próximos pasos.
- `docs/PRUEBAS.md`: matriz de pruebas.
- `backend/tests/test_security_isolation.py`: cinco pruebas nuevas.

## Pendiente de publicación Git

La rama `develop` todavía no tiene el código fuente completo ni el workflow CI. En esta actualización se sincronizan los documentos y pruebas nuevas; el ZIP completo debe importarse como árbol de archivos para que GitHub Actions pueda ejecutarse sobre el proyecto. No se afirma que el proyecto esté publicado ni que Actions haya corrido.

## Desarrollo

Consulta `docs/DESPLIEGUE.md`, `docs/ANDROID.md` y `docs/PRUEBAS.md`. Cada versión debe documentar cambios, validaciones reales y pendientes.
