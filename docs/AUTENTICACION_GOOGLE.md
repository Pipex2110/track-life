# Inicio de sesión con Google

## Arquitectura

- Android usa Credential Manager y Google ID para obtener un ID token.
- El ID token se envía por HTTPS al endpoint `POST /auth/google`.
- El backend valida firma, emisor, expiración y audiencia con Google Auth; la audiencia debe coincidir con `GOOGLE_WEB_CLIENT_ID`.
- Life Track emite sus propios access/refresh tokens. El token de Google no se utiliza como sesión de la API.
- Una identidad Google se almacena por su identificador estable `sub`, no por el correo.
- Una cuenta de correo existente nunca se fusiona automáticamente. El usuario inicia sesión con su cuenta Life Track y luego usa **Vincular cuenta Google**; el backend exige que el correo Google esté verificado y coincida con el correo de Life Track.

## Configuración

1. En Google Cloud, conservar los clientes OAuth Android y Web creados para Life Track.
2. El cliente Android debe conservar el paquete `com.lifetrack.app` y las huellas SHA-1 de las claves de firma que se usarán. La clave debug y la clave release tienen SHA-1 diferentes.
3. El cliente Web es el ID público que Android utiliza como `serverClientId` y que el backend espera como audiencia.
4. En el archivo raíz `.env` del servidor, definir:

   ```dotenv
   GOOGLE_WEB_CLIENT_ID=741459263128-6i7ropco8bv9sc7ldj4lvqhimdrnplf1.apps.googleusercontent.com
   ```

5. Reconstruir/actualizar el servicio y aplicar la migración:

   ```powershell
   docker compose up -d --build
   docker compose exec api alembic upgrade head
   ```

6. En Android, el ID Web público ya está como valor predeterminado de `GOOGLE_WEB_CLIENT_ID` en Gradle. Puede sobrescribirse en `~/.gradle/gradle.properties` si se cambia el proyecto OAuth.

## Seguridad y límites

- El Client Secret no se incorpora a Android ni al repositorio.
- No se requiere habilitar facturación para el flujo OAuth/ID token.
- Mientras la pantalla de consentimiento esté en modo de prueba, solo podrán autenticarse las cuentas añadidas como usuarios de prueba.
- Las cuentas existentes requieren vinculación explícita; no se realiza account-linking por coincidencia de email.
- La configuración de producción requiere HTTPS y la migración Alembic `0009_google_identity`.
- El flujo necesita pruebas de integración en servidor y dispositivos/emuladores antes de considerarse aprobado.
