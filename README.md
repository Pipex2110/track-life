# Life Track — 0.32.19-dev

Aplicación Android nativa en Kotlin + Jetpack Compose con backend FastAPI/SQLAlchemy y PostgreSQL.

> **Estado:** desarrollo. No es una versión estable ni está certificada para producción. El código de las entregas 0.32.16–0.32.19 se conserva en paquetes versionados; esta rama sincroniza primero la documentación de esas entregas. El árbol completo de código fuente aún debe importarse al repositorio.

## Entregas documentadas

- **0.32.16-dev:** CI y Firebase Test Lab instalan Gradle 8.9 directamente; los workflows dejan de depender del gradle-wrapper.jar ausente. No se ha ejecutado CI remoto.
- **0.32.17-dev:** códigos OTP de verificación/recuperación almacenados con HMAC-SHA256 y comparación constante.
- **0.32.18-dev:** validación estricta de coordenadas SOS, pares latitud/longitud, círculo positivo y mensajes no vacíos.
- **0.32.19-dev:** HMAC OTP separado por usuario y propósito para evitar colisiones del índice único global.

Ver CHANGELOG.md y docs/RELEASES_0.32.16-0.32.19.md.

## Estado de validación conocido de 0.32.19-dev

- Backend: 60 pruebas aprobadas en SQLite/TestClient con shim temporal externo para pwdlib. No equivale a validar la dependencia oficial ni Argon2 real.
- Python compileall: PASS.
- Workflows YAML: validación estática PASS.
- Integridad de los ZIP: PASS.
- Android Gradle build y pruebas Kotlin: pendientes.
- PostgreSQL multi-instancia, Firebase real, SMTP, CI remoto y pruebas físicas: pendientes.
- La cola SOS usa semántica at-least-once. FCM aceptado y ACK de la app no significan que una persona haya leído la alerta.

## Limitaciones y seguridad

- El limitador de autenticación y el hub WebSocket son locales por proceso; requieren coordinación compartida antes de escalar a varias instancias.
- La outbox SOS y FOR UPDATE SKIP LOCKED requieren validación en PostgreSQL real.
- No incluir credenciales, archivos .env, claves privadas ni google-services.json en el repositorio.
- No declarar SOS como listo para producción hasta completar pruebas Android, Firebase, PostgreSQL y dispositivos reales.

## Publicación Git

La rama develop contenía solamente documentación parcial y pruebas seleccionadas, no el proyecto completo. Esta rama de sincronización documenta las entregas 0.32.16–0.32.19; la importación del árbol completo de código y los artefactos ZIP como releases es un paso separado que todavía no se ha completado. No se modifica main.

## Desarrollo

Consulta docs/PRUEBAS.md, docs/ARQUITECTURA.md, docs/ANDROID.md, docs/DESPLIEGUE.md y docs/SEGURIDAD_PRIVACIDAD.md.
