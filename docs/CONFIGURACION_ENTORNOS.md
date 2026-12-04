# Configuración por entorno — Life Track

Esta guía describe los valores locales necesarios para ejecutar Android y generar un paquete release. No agregues claves, contraseñas, JSON de service accounts ni archivos `.env` al repositorio.

## Android debug

Los builds debug pueden usar el emulador Android con la URL de API por defecto `http://10.0.2.2:8000`. Si ejecutas contra otro backend, define `LIFETRACK_API_URL` en `~/.gradle/gradle.properties`.

Maps y FCM son opcionales en debug; sin sus parámetros, las funciones que dependen de esos servicios no estarán disponibles.

## Android release

El build release se bloquea deliberadamente si falta alguno de estos valores:

```properties
LIFETRACK_API_URL=https://api.tu-dominio.example
MAPS_API_KEY=clave_de_maps_restringida
FIREBASE_API_KEY=api_key_de_cliente_firebase
FIREBASE_APP_ID=app_id_de_firebase
FIREBASE_PROJECT_ID=project_id_de_firebase
FIREBASE_SENDER_ID=sender_id_de_firebase
```

Sustituye los valores de ejemplo por los del proyecto real. El dominio anterior es ilustrativo y no debe copiarse literalmente.

- `LIFETRACK_API_URL` debe ser HTTPS y apuntar al backend desplegado.
- Restringe `MAPS_API_KEY` por aplicación Android y APIs necesarias en Google Cloud.
- Los cuatro valores Firebase son configuración cliente, no el JSON privado de Admin SDK.
- Nunca incluyas Firebase service-account JSON en Android, Gradle properties del proyecto compartido o Git.
- El backend utiliza `FIREBASE_SERVICE_ACCOUNT_PATH` para un JSON montado como secreto en el servidor.

Genera APK/AAB release solo después de configurar esos valores y la firma fuera del repositorio. La validación Gradle `:app:validateReleaseConfiguration` comprueba los requisitos de endpoint, Maps y Firebase; `:app:preReleaseBuild` depende de ella.

## Backend

Copia `.env.example` a `.env` en la raíz y define una contraseña PostgreSQL y un JWT secret aleatorio de al menos 32 caracteres. En producción, configura HTTPS en el proxy inverso y monta los secretos fuera del repositorio. SMTP y Firebase Admin requieren sus propios datos de proveedor para activar correo y push.

## Privacidad local

La base Room `lifetrack.db` contiene historial y muestras de ubicación. Está excluida de Android Auto Backup y de device transfer en las reglas actuales. Esto protege la privacidad, pero implica que el historial local no se restaura automáticamente en un dispositivo nuevo. La sincronización autorizada con backend es independiente de Android Backup.


## Validación automatizada del guard de Release

El workflow de CI ejecuta dos escenarios sobre `:app:preReleaseBuild`:

1. **Negativo:** sin propiedades, la tarea debe fallar específicamente por faltar `LIFETRACK_API_URL`. Si falla por otra causa, el job también falla y conserva el log.
2. **Positivo:** se proporcionan valores sintéticos completos para API HTTPS, Maps y Firebase; la tarea debe superar el guard.

Los valores positivos son exclusivamente ficticios y se usan para comprobar la lógica de validación. No representan un entorno staging real, no permiten probar conectividad con proveedores y no generan ni publican APK/AAB. La configuración real sigue siendo responsabilidad del entorno seguro de build.
