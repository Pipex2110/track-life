# H-04 — ejecución controlada de proveedores externos (SMTP/FCM)

**Estado:** preparación técnica lista. SMTP real congelado por decisión de alcance (2026-12-04); FCM real pendiente de recursos de staging y autorización expresa.  
**Rama objetivo:** `import/0.32.19-dev-integrated`  
**Alcance:** una prueba de correo a una bandeja permitida y una notificación a un dispositivo Android de staging. No se prueba producción.

## 1. Salvaguardas

- El probe no se ejecuta en CI ni durante el arranque de la API.
- El script exige simultáneamente `ENVIRONMENT=staging`, `LIFETRACK_ALLOW_REAL_PROVIDER_TESTS=yes` y el argumento `--confirm-send`.
- SMTP exige que el destinatario esté incluido en una allowlist explícita y que STARTTLS esté habilitado.
- FCM exige un único token de dispositivo de staging y comprueba que el `project_id` del JSON de service account coincide con `LIFETRACK_TEST_FIREBASE_PROJECT_ID`.
- El mensaje FCM no incluye `event_id` ni campos SOS. La app puede mostrar una notificación genérica de prueba, pero no debe programar un ACK SOS.
- El script nunca imprime contraseñas, tokens, JSON de credenciales ni el código de verificación.
- No colocar secretos en Git, issues, PR, logs adjuntos ni mensajes. Usar exclusivamente archivos locales ignorados por Git o un gestor de secretos.

**Importante:** el envío solo debe ejecutarse cuando el propietario haya confirmado que la cuenta SMTP, la bandeja receptora, el proyecto Firebase y el dispositivo son recursos aislados de staging. Nunca reutilizar credenciales ni tokens de producción.

## 2. Recursos necesarios

### SMTP

Provisionar una cuenta o sandbox SMTP exclusiva para pruebas, con:
- Host y puerto del proveedor de staging.
- STARTTLS habilitado (el adaptador utiliza SMTP + STARTTLS; no SMTP implícito SSL).
- Usuario/contraseña de staging, si el proveedor requiere autenticación.
- Remitente verificado.
- Una bandeja de pruebas controlada por el equipo.

No utilizar listas de distribución ni direcciones de terceros. El destinatario de prueba debe estar explícitamente allowlisted.

### Firebase / FCM

Provisionar un proyecto Firebase separado de producción:
- Habilitar Firebase Cloud Messaging API.
- Registrar/usar la app Android de staging vinculada al mismo Firebase project.
- Instalar el build de staging en un dispositivo dedicado y obtener su token FCM actual.
- Crear una service account de staging con permisos mínimos para enviar mensajes FCM.
- Guardar el JSON fuera del repositorio y restringir permisos de lectura al usuario del proceso.

El `project_id` del service account, el proyecto Firebase del APK de staging y `LIFETRACK_TEST_FIREBASE_PROJECT_ID` deben ser idénticos. Un token FCM puede rotar; obtenerlo nuevamente si el dispositivo reinstala la app o Firebase lo renueva.

## 3. Preparación local

Desde la raíz del repositorio, crea una configuración local no versionada:

```bash
cp backend/.env.example backend/.env
```

Edita `backend/.env` solo en el equipo de pruebas. Configura los campos SMTP/FCM existentes y estos valores adicionales:

```dotenv
ENVIRONMENT=staging
SMTP_HOST=
SMTP_PORT=587
SMTP_USERNAME=
SMTP_PASSWORD=
SMTP_FROM_EMAIL=
SMTP_FROM_NAME=Life Track Staging
SMTP_STARTTLS=true
FIREBASE_SERVICE_ACCOUNT_PATH=/ruta/segura/firebase-staging-service-account.json

# Opt-in local para pruebas reales. Mantener en "no" hasta la autorización.
LIFETRACK_ALLOW_REAL_PROVIDER_TESTS=no
LIFETRACK_TEST_EMAIL_TO=
LIFETRACK_TEST_EMAIL_ALLOWLIST=
LIFETRACK_TEST_FCM_TOKEN=
LIFETRACK_TEST_FIREBASE_PROJECT_ID=
```

- `LIFETRACK_TEST_EMAIL_TO`: única bandeja que recibirá el correo de prueba.
- `LIFETRACK_TEST_EMAIL_ALLOWLIST`: lista separada por comas; debe incluir exactamente esa bandeja.
- `LIFETRACK_TEST_FCM_TOKEN`: token actual del dispositivo de staging, nunca uno productivo.
- `LIFETRACK_TEST_FIREBASE_PROJECT_ID`: identificador del proyecto Firebase de staging.

El archivo `backend/.env` está ignorado por Git. Verifica antes de continuar:

```bash
git check-ignore backend/.env
git status --short
```

No continúes si el archivo aparece como untracked o staged.

## 4. Ejecución manual — no ejecutar automáticamente

El script se encuentra en `backend/scripts/test_notification_providers.py`. Ejecutar desde `backend/` para que se lea el archivo `.env` correcto.

Primero confirma visualmente que el entorno está aislado y que los valores corresponden a staging. Después, cuando exista autorización expresa para enviar el correo:

```bash
cd backend
# Cambiar LIFETRACK_ALLOW_REAL_PROVIDER_TESTS a yes solo para esta prueba.
python scripts/test_notification_providers.py --smtp --confirm-send
```

Verifica que el mensaje llegue a la bandeja allowlisted. El resultado SMTP positivo confirma que el servidor aceptó el mensaje, no garantiza por sí solo que llegó a Inbox.

Para FCM, y solo después de confirmar que el token pertenece al dispositivo de staging:

```bash
python scripts/test_notification_providers.py --fcm --confirm-send
```

El script envía exactamente un mensaje de datos de prueba. La app Android puede mostrar una notificación genérica. Confirma su aparición en el dispositivo; la aceptación por FCM no equivale a entrega/visualización en el dispositivo.

Después de cada prueba, volver a establecer `LIFETRACK_ALLOW_REAL_PROVIDER_TESTS=no`. No ejecutar ambos proveedores en un mismo comando; son dos autorizaciones y evidencias independientes.

## 5. Evidencia que debe conservarse

Registrar en `docs/PRUEBAS.md` o en el expediente de auditoría, sin incluir secretos:
- Fecha/hora UTC.
- Commit SHA y rama exactos.
- Proveedor y entorno (`staging`).
- Identificador de prueba mostrado por el script.
- SMTP: resultado del adaptador y confirmación manual de recepción en la bandeja de pruebas.
- FCM: resultado de aceptación del proveedor y confirmación manual de visualización en el dispositivo.
- Versiones del backend y APK de staging.
- Incidencias, reintentos y logs saneados.

No adjuntar service-account JSON, contraseñas SMTP, destinatarios personales, tokens FCM ni códigos de autenticación. Para evidencia visual, ocultar cualquier dato privado.

## 6. Criterios para cerrar H-04

El alcance actual de H-04 separa la validación del mecanismo de entrega de la disponibilidad operativa de proveedores externos:

### Cierre técnico del bloque

1. La CI global pertinente debe estar verde sobre el commit candidato.
2. Las pruebas de PostgreSQL deben cubrir reclamaciones concurrentes, fencing token, expiración/recuperación de leases, reintentos y cambios de estado durante un envío.
3. Las pruebas de adaptadores SMTP/FCM con mocks y las pruebas fail-closed del probe deben pasar.
4. Los logs/evidencias deben estar revisados y saneados.
5. No deben existir efectos SOS/ACK inesperados; el test FCM de conectividad carece deliberadamente de `event_id`.
6. La documentación debe vincular los resultados al commit, hora y ejecución correspondiente.

### Validación externa pendiente

- **FCM real:** sigue siendo requisito para validar la entrega de extremo a extremo. Requiere proyecto Firebase de staging, service account de staging, APK/dispositivo de staging y autorización expresa para enviar una única notificación de prueba.
- **SMTP real:** queda **congelado y fuera del criterio de cierre actual** por decisión del propietario del proyecto del 2026-12-04. No contratar proveedor, crear cuenta, configurar credenciales ni enviar correos. La prueba real SMTP podrá reabrirse como trabajo independiente si se solicita en el futuro.

Por tanto, H-04 no se declarará completamente cerrado hasta validar FCM real. El trabajo técnico del backend puede quedar aprobado antes, con la validación externa FCM registrada como pendiente. Las pruebas con mocks y la aceptación del SDK no sustituyen la evidencia de visualización en el dispositivo.

No habilitar múltiples workers ni modificar la restricción H-01. No fusionar PR #3 ni publicar release como parte de este procedimiento.
