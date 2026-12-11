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

## Backend y proxy inverso Caddy

La topología de despliegue elegida para la primera instalación es **Caddy + Docker Compose + una instancia del backend + PostgreSQL privado**.

- Caddy es el único servicio que publica puertos al host: TCP 80/443 y UDP 443 (HTTP/3).
- Caddy termina HTTPS y reenvía HTTP internamente a `api:8000`. El soporte WebSocket se gestiona automáticamente por `reverse_proxy`.
- El backend no publica puertos al host; solo se comunica por redes Docker privadas.
- PostgreSQL no publica puertos y solo está conectado a la red de datos.
- La red `edge` conecta Caddy con la API; la red `data` conecta la API con PostgreSQL. Caddy no tiene acceso directo a PostgreSQL.
- Caddy tiene una IP estática dentro de `edge`. Uvicorn confía en esa IP exacta mediante `TRUSTED_PROXY_IPS`, para no aceptar cabeceras reenviadas de clientes arbitrarios.
- Se mantiene un solo worker y una sola instancia API: el rate limiter y el estado WebSocket siguen siendo locales al proceso.

### Antes de desplegar

1. Copia `.env.example` a `.env` y define contraseñas/secretos fuertes fuera de Git.
2. Compra o configura un dominio y crea un registro DNS `A` (y `AAAA` solo si IPv6 está correctamente configurado) para que `LIFETRACK_DOMAIN` apunte a la IP pública del servidor.
3. Comprueba que el proveedor de Internet permite conexiones entrantes y que no hay CGNAT bloqueando el acceso. Si el servidor está en casa, configura el reenvío de TCP 80/443 y UDP 443 en el router hacia el host Docker.
4. Comprueba que `172.30.0.0/24` no se solape con redes LAN, VPN u otras redes Docker. Si se solapa, cambia `LIFETRACK_DOCKER_SUBNET` y ajusta `LIFETRACK_CADDY_IP` y `TRUSTED_PROXY_IPS` de forma coherente.
5. Sustituye el dominio de ejemplo por el dominio real. Caddy obtendrá y renovará automáticamente certificados públicos cuando DNS y puertos sean accesibles.
6. Ejecuta `docker compose config` para validar la configuración renderizada y revisa que no se publiquen puertos de API ni PostgreSQL antes de iniciar servicios.

No se ha iniciado ni probado un despliegue público. El dominio, DNS, CGNAT, reglas del router, IP de red Docker y disponibilidad externa siguen pendientes de confirmar. No ejecutes el stack con el dominio de ejemplo.

### Operación y seguridad

- Conserva los volúmenes `caddy_data` y `caddy_config`; contienen estado de certificados/configuración de Caddy.
- No expongas el puerto de administración de Caddy (está desactivado en el Caddyfile).
- No abras PostgreSQL ni el puerto 8000 del backend en el router.
- Caddy no reemplaza autenticación, autorización, rate limiting de la API, controles de privacidad ni actualizaciones del sistema.
- No escales el backend a múltiples workers/replicas hasta implementar rate limiting compartido y un broker/pub-sub para WebSocket.
- Para operar desde casa, la disponibilidad depende de que el host, router y conexión a Internet permanezcan encendidos y accesibles.

## Privacidad local

La base Room `lifetrack.db` contiene historial y muestras de ubicación. Está excluida de Android Auto Backup y de device transfer en las reglas actuales. Esto protege la privacidad, pero implica que el historial local no se restaura automáticamente en un dispositivo nuevo. La sincronización autorizada con backend es independiente de Android Backup.

## Validación automatizada del guard de Release

El workflow de CI ejecuta dos escenarios sobre `:app:preReleaseBuild`:

1. **Negativo:** sin propiedades, la tarea debe fallar específicamente por faltar `LIFETRACK_API_URL`. Si falla por otra causa, el job también falla y conserva el log.
2. **Positivo:** se proporcionan valores sintéticos completos para API HTTPS, Maps y Firebase; la tarea debe superar el guard.

Los valores positivos son exclusivamente ficticios y se usan para comprobar la lógica de validación. No representan un entorno staging real, no permiten probar conectividad con proveedores y no generan ni publican APK/AAB. La configuración real sigue siendo responsabilidad del entorno seguro de build.
