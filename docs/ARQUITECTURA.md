# Arquitectura de Life Track

**Versión de referencia:** 0.32.19-dev  
**Estado:** documentación de la arquitectura observada; no constituye certificación ni sustituye la inspección del código.

## 1. Visión general

Life Track es una aplicación Android nativa con backend HTTP y persistencia relacional. Su dominio principal es el seguimiento y la compartición voluntaria de ubicación, con flujos de cuenta, círculos, sincronización y SOS.

## 2. Componentes

### Cliente Android

- Kotlin y Jetpack Compose para aplicación e interfaz.
- Room para persistencia local.
- WorkManager para trabajo diferido y sincronización.
- OkHttp para comunicación HTTP.
- Google Maps Compose para representación cartográfica.
- Firebase Cloud Messaging para notificaciones push.
- Java/Kotlin 17; minSdk 26 y targetSdk 35 según la configuración auditada.

Responsabilidades:
- Gestionar estado de interfaz, sesión y permisos.
- Respetar la decisión explícita del usuario de compartir ubicación.
- Mantener datos locales y recuperarse de conectividad intermitente.
- Enviar operaciones sincronizables de forma controlada.
- Mostrar estados reales de entrega; una aceptación de FCM no significa que el destinatario haya leído una alerta.

### Backend

- FastAPI como capa HTTP.
- SQLAlchemy para acceso a datos.
- PostgreSQL como base de datos objetivo.
- Alembic para migraciones.
- Pydantic para validación de contratos.
- Argon2/pwdlib para manejo de contraseñas según configuración de dependencias.
- JWT y refresh sessions para autenticación.
- Firebase Admin para integración FCM.
- SMTP para correo.

Responsabilidades:
- Autenticación, autorización y validación de solicitudes.
- Persistencia y aislamiento de datos por usuario.
- Gestión de círculos, eventos y operaciones SOS.
- Emisión de notificaciones y sincronización de estado.
- Aplicación de reglas de privacidad en el servidor.

### Infraestructura y automatización

- GitHub Actions para validación automatizada.
- Docker Compose y Dockerfile como base de ejecución del backend.
- PostgreSQL y servicios externos para entornos de integración/despliegue.
- Infraestructura final, dominio y HTTPS: pendientes de configuración y validación.

## 3. Límites y flujos críticos

### Ubicación compartida

1. El usuario concede permisos Android requeridos.
2. El usuario activa explícitamente la función de compartir.
3. El cliente obtiene y procesa ubicación según permisos y estado de actividad.
4. Los datos se almacenan/sincronizan según las reglas locales y del backend.
5. El backend debe filtrar cualquier dato que no esté autorizado para compartirse.

La app no debe activar el seguimiento simplemente por abrirse, iniciar sesión, entrar a un círculo o abrir un mapa.

### Sincronización offline

- Las operaciones locales pueden quedar pendientes cuando no hay red.
- WorkManager facilita la reprogramación de tareas.
- El backend debe tratar reintentos de forma idempotente cuando el contrato lo requiera.
- La sincronización debe recuperar conectividad sin duplicar acciones ni ampliar permisos.

### SOS y notificaciones

- La entrega SOS debe tratarse como flujo distribuido con reintentos y estados.
- La semántica at-least-once puede producir reintentos; las operaciones deben ser idempotentes.
- FCM aceptado no equivale a entrega visual garantizada ni lectura humana.
- El ACK de la aplicación confirma una acción técnica definida por el contrato, no que una persona haya comprendido el mensaje.

## 4. Restricciones conocidas

- El rate limiter y el hub WebSocket se identificaron como estructuras en memoria local al proceso. No deben considerarse coordinados entre varias instancias.
- La outbox SOS y `FOR UPDATE SKIP LOCKED` requieren validación con PostgreSQL real.
- Las pruebas backend históricas se ejecutaron principalmente con SQLite/TestClient y servicios externos desactivados; no demuestran compatibilidad completa con producción.
- Las configuraciones de API, Maps y Firebase deben completarse por entorno sin incluir secretos en el repositorio.
- La topología de despliegue multiinstancia no está aprobada.

## 5. Entornos

| Entorno | Propósito | Estado |
|---|---|---|
| Desarrollo local | Modificación y pruebas rápidas | Disponible sujeto a configuración local |
| GitHub Actions | Compilación y pruebas automatizadas | Parcial; smoke test Android bloqueado por emulador |
| Integración PostgreSQL/Firebase/SMTP | Validar dependencias reales | Pendiente |
| Dispositivos físicos | Compatibilidad Android y comportamiento real | Pendiente |
| Producción | Servicio para usuarios | No aprobado |

## 6. Documentos relacionados

- [Seguridad y privacidad](SEGURIDAD_PRIVACIDAD.md)
- [Plan de pruebas](PRUEBAS.md)
- [Auditoría inicial](AUDITORIA_TECNICA_0.32.19.md)
- [Roadmap](ROADMAP.md)
- [Estado maestro](ESTADO_MAESTRO_PROYECTO_LIFE_TRACK.md)

## 7. Mantenimiento del documento

Cada cambio que altere componentes, contratos, persistencia, seguridad, comunicación, sincronización o despliegue debe actualizar esta arquitectura y registrar la decisión correspondiente. No describir como existente una integración que solo esté planificada.
