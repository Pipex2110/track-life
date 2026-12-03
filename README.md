# Life Track

Aplicación de seguimiento familiar y ubicación compartida.

## Estado actual

**Versión de desarrollo:** 0.31.0-dev

Esta versión incluye:
- autenticación y gestión de sesiones;
- verificación de correo y recuperación de contraseña;
- círculos familiares, miembros e invitaciones;
- ubicación compartida y seguimiento;
- SOS;
- sincronización offline/outbox;
- FCM y notificaciones locales;
- endurecimiento de códigos de autenticación;
- rotación segura de refresh tokens;
- limpieza de tokens FCM inválidos;
- migraciones Alembic;
- scripts de preflight para backend y Android;
- documentación versionada.

## Validación

La validación está dividida entre comprobaciones estáticas que ya se pueden ejecutar sin infraestructura externa y pruebas de entorno que requieren dependencias, PostgreSQL, Firebase, Android y/o el servidor de despliegue.

No se considera una prueba como PASS hasta ejecutarla realmente.

## Desarrollo

Consulta `docs/PRUEBAS.md`, `docs/DESPLIEGUE.md` y `docs/ANDROID.md` para los procedimientos.

## Versionado

Cada versión de desarrollo debe registrar en `README.md` y `CHANGELOG.md`:
- cambios realizados;
- mejoras de seguridad;
- validaciones ejecutadas;
- pruebas pendientes;
- limitaciones conocidas.
