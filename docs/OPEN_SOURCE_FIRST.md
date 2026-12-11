# Estrategia Open Source First — Life Track

**Fecha:** 2026-12-08  
**Rama de trabajo:** `feature/open-source-first`  
**Base:** `import/0.32.19-dev-integrated`  
**Estado:** auditoría inicial y plan aprobado por el propietario; migración de código pendiente.  
**Restricciones:** sin servicios de pago, sin activar facturación, sin publicar Beta/Release y sin fusionar PR #3.

## 1. Objetivo

Priorizar software libre/de código abierto, protocolos abiertos y autoalojamiento para que las funciones esenciales de Life Track no dependan de APIs comerciales ni de cuotas que puedan generar cargos inesperados.

"Open source" no significa que la infraestructura sea gratuita: servidores, almacenamiento, ancho de banda, dominios y operación pueden tener costes. El diseño debe permitir desarrollo y pruebas locales sin pagos y separar claramente cualquier coste futuro.

## 2. Auditoría inicial del código actual

La rama base todavía contiene dependencias de proveedores cerrados:

- Android Maps: `com.google.maps.android:maps-compose:6.4.1`; `MainActivity.kt` usa `GoogleMap`, `Marker`, `Polyline` y `CameraPosition`.
- Maps API key: `MAPS_API_KEY` se inyecta en el manifest; el guard de Release exige una clave Google Maps.
- Ubicación y reconocimiento de actividad: `com.google.android.gms:play-services-location:21.3.0`; `TrackingService.kt` usa `FusedLocationProviderClient` y `ActivityRecognitionClient`.
- Push: Firebase Messaging Android y Firebase Admin backend; `LifeTrackMessagingService.kt` depende de FCM.
- Backend: FastAPI, SQLAlchemy, PostgreSQL, Alembic y Docker; son componentes de código abierto.
- Android: Kotlin, Jetpack Compose, Room, WorkManager y OkHttp; dependencias principales de código abierto, sujetas a sus licencias concretas.
- SMTP: se usa el protocolo SMTP estándar; el proveedor de correo no está fijado en el código.

No se retirará ninguna dependencia hasta disponer de reemplazo, pruebas de equivalencia y un plan de reversión.

## 3. Arquitectura objetivo

### Cartografía
- MapLibre Native Android como motor de mapas.
- OpenStreetMap como fuente de datos, con atribución visible.
- Estilo vectorial y fuente de teselas intercambiables por configuración.
- No usar `tile.openstreetmap.org` como CDN de producción, proxy masivo ni fuente de descargas offline.
- Para desarrollo, usar un proveedor que permita explícitamente el uso de pruebas o un servicio local.
- Para producción/offline, evaluar autoalojamiento de teselas vectoriales/PMTiles a partir de extractos OSM, con actualización, almacenamiento, ancho de banda y mantenimiento documentados.

### Geocodificación y rutas
- Geocodificación: evaluar Nominatim, Photon o Pelias autoalojados. No depender del endpoint público de Nominatim para consultas masivas.
- Rutas: evaluar OSRM o Valhalla autoalojados; seleccionar tras pruebas con Costa Rica y perfiles peatonal/vehicular.
- Las rutas no sustituyen el historial GPS real: la traza guardada por Life Track sigue siendo la fuente de verdad de los viajes registrados.

### Ubicación Android
- Sustituir gradualmente Google Play Services Location por APIs Android del sistema (`LocationManager`, GNSS/network providers) cuando la cobertura funcional y el consumo de batería sean aceptables.
- Implementar detección de actividad local con señales de sensores y heurísticas propias; no prometer paridad inmediata con Activity Recognition de Google.
- Mantener permisos, consentimiento explícito, foreground service y política adaptativa de batería. No activar seguimiento automáticamente.

### Notificaciones
- Evaluar UnifiedPush con un distribuidor autoalojable como ntfy/NextPush.
- Mantener una interfaz de proveedor para que el backend no dependa de Firebase.
- La entrega en segundo plano varía por fabricante, versión Android y distribuidor instalado. No declarar SOS fiable hasta probarlo en dispositivos reales.
- FCM puede permanecer como adaptador opcional temporal durante la transición, no como requisito del núcleo Open Source First.

### Backend e infraestructura
- Conservar FastAPI, PostgreSQL, PostGIS y Alembic; evaluar Redis solo si las pruebas justifican su necesidad para coordinación compartida.
- Mantener Docker Compose para desarrollo y despliegue de un solo nodo.
- Autoalojar mapas, geocodificación, rutas y notificaciones cuando la capacidad/operación lo permita.
- Correo: mantener SMTP como protocolo; documentar opciones de servidor propio y pruebas locales Mailpit. El envío real no se habilitará sin autorización.

## 4. Fases de migración

1. **Inventario y diseño:** registrar dependencias, licencias, llamadas y capacidades; definir contratos internos y criterios de aceptación.
2. **Mapa Android:** añadir MapLibre detrás de una interfaz de mapa, retirar Google Maps Compose y eliminar `MAPS_API_KEY` del manifest/guard Release. Preservar marcadores, polilíneas, cámara, tema oscuro y estados de error/carga.
3. **Fuente cartográfica:** configurar proveedor intercambiable para desarrollo; atribución OSM; caché conforme a la política del proveedor. No implementar descargas offline con servidores comunitarios.
4. **Ubicación:** diseñar adaptador Android LocationManager y pruebas de precisión, intervalos, recuperación y batería antes de retirar Play Services Location.
5. **Actividad:** reemplazar Activity Recognition por clasificador local incremental; comparar contra datos de prueba y no degradar detección de caminata/vehículo sin evidencia.
6. **Push/SOS:** prototipo UnifiedPush separado; validar recepción en primer plano, segundo plano, proceso terminado, reinicio, ahorro de batería y fabricantes. No activar producción hasta superar pruebas.
7. **Auditoría de licencias y privacidad:** SBOM, avisos de terceros, atribuciones, retención, minimización y telemetría.
8. **Validación integral:** suites incrementales por cambio; matriz API 29/34/36; batería/red/offline; revisión de seguridad. PR #3 seguirá Draft hasta autorización expresa.

## 5. Reglas no negociables

- No introducir claves de Google, Firebase u otros servicios comerciales como requisito de compilación o funcionamiento básico.
- No activar facturación, suscripciones, APIs pagadas ni servicios reales sin autorización explícita.
- No sustituir un servicio externo por un endpoint comunitario sin revisar sus términos y límites.
- No enviar ubicación personal a servicios de terceros para geocodificación/rutas sin documentar el flujo y su impacto de privacidad.
- No eliminar ni reasignar datos locales/históricos durante migraciones.
- No marcar funciones como terminadas sin pruebas y evidencia vinculada al commit.
- No repetir suites aprobadas en el mismo SHA salvo causa técnica.
- Sin merge de PR #3, Beta ni Release en esta fase.

## 6. Criterios de salida del programa

- La app compila sin clave Google Maps ni configuración Firebase obligatoria.
- El mapa muestra cartografía, atribución, ubicación propia, miembros y rutas.
- La ubicación compartida continúa opt-in y funciona sin Google Play Services cuando el dispositivo lo permita.
- La degradación en dispositivos sin Google Play Services está documentada.
- Notificaciones/SOS tienen estados honestos y límites verificados; no se presenta entrega garantizada sin evidencia.
- Las funciones esenciales tienen modo local de desarrollo sin servicios de pago.
- Licencias y avisos de terceros están completos.
- No hay regresiones de privacidad, aislamiento por cuenta, sincronización, retención o consumo de batería.

## 7. Fuentes técnicas de referencia

- MapLibre Native Android: https://maplibre.org/maplibre-native/android/
- MapLibre Android SDK: https://github.com/maplibre/maplibre-native
- OpenStreetMap Tile Usage Policy: https://operations.osmfoundation.org/policies/tiles/
- OpenStreetMap Vector Tile Usage Policy: https://operations.osmfoundation.org/policies/vector/
- UnifiedPush: https://unifiedpush.org/
- Android LocationManager: https://developer.android.com/reference/android/location/LocationManager
- OSRM: https://project-osrm.org/
- Valhalla: https://valhalla.github.io/valhalla/
- Nominatim: https://nominatim.org/
- PostGIS: https://postgis.net/

## 8. Estado inicial

- [x] Rama de trabajo aislada creada desde integración.
- [x] Auditoría inicial de mapas, ubicación, reconocimiento de actividad y push.
- [x] Primera migración de Google Maps Compose a MapLibre Native (renderizado, marcadores, polilíneas y atribución; CI y pruebas visuales pendientes).
- [ ] Sustitución de Google Play Services Location.
- [ ] Alternativa Open Source a FCM.
- [ ] Geocodificación/rutas autoalojables.
- [ ] SBOM y auditoría de licencias.
- [ ] Pruebas y evidencia de cada fase.

## Implementación inicial de mapas — 2026-12-08

Se añadió `LifeTrackMap`, un host Compose de `MapView` que reenvía eventos de ciclo de vida, dibuja la última ubicación, miembros familiares y la ruta activa existente. El estilo raster se empaqueta en `app/src/main/assets/map_style_osm_dark.json` y muestra atribución OSM. La app ya no declara la clave Google Maps ni requiere `MAPS_API_KEY` para construir Release.

**Fuente de teselas temporal:** `https://tile.openstreetmap.org/{z}/{x}/{y}.png`. Solo para desarrollo y pruebas interactivas de bajo volumen, sujeta a la política oficial. No se permite tratarla como CDN de producción, precargar regiones ni usarla para paquetes offline. Antes de producción se debe seleccionar un proveedor con condiciones apropiadas o autoalojar teselas.

**No migrado en esta fase:** Google Play Services Location/Activity Recognition y Firebase Cloud Messaging. El código de tracking, Room, backend, realtime familiar y rutas históricas no se ha modificado. Su retirada requiere fases y pruebas separadas.

**Pendiente:** compilar con CI; corregir cualquier incompatibilidad de API; validar carga de teselas, gestos, marcadores y ruta en emuladores API 29/34/36; revisar rendimiento y consumo de memoria; comprobar comportamiento sin red; auditar licencias/avisos.

## Implementación inicial de mapas — 2026-12-08

Se añadió `LifeTrackMap`, un host Compose de `MapView` que reenvía eventos del ciclo de vida y dibuja la última ubicación, miembros familiares, rutas activas y rutas históricas con tramos coloreados por velocidad y marcadores de inicio/fin. El estilo raster se empaqueta en `app/src/main/assets/map_style_osm_dark.json`; la atribución OSM es visible y enlaza a la página de copyright. Los errores de carga muestran un aviso en pantalla.

Se eliminó Google Maps Compose y la clave `MAPS_API_KEY` del manifest/guard de Release. No se tocaron las tablas Room, el backend, los puntos GPS, las rutas guardadas, los círculos ni la sincronización.

**Fuente de teselas temporal:** `https://tile.openstreetmap.org/{z}/{x}/{y}.png`. Solo para desarrollo y pruebas interactivas de bajo volumen, sujeta a la política oficial. No se permite tratarla como CDN de producción, precargar regiones ni usarla para paquetes offline. Antes de producción se debe seleccionar un proveedor con condiciones apropiadas o autoalojar teselas.

**No migrado en esta fase:** Google Play Services Location/Activity Recognition y Firebase Cloud Messaging. Su retirada requiere fases separadas y pruebas de precisión, batería, entrega y fiabilidad.

**Pendiente:** compilar con CI; corregir incompatibilidades de API; validar carga de teselas, gestos, marcadores y rutas en API 29/34/36; revisar rendimiento/memoria; probar desconexión; auditar licencias y avisos.

## Cumplimiento inicial de teselas OSM — 2026-12-08

- La URL de teselas se puede cambiar con la propiedad Gradle opcional `MAP_TILE_URL` (HTTPS requerido); el estilo se construye desde JSON local para no fijar el proveedor en el archivo de estilo.
- MapLibre usa `HttpRequestUtil.setOkHttpClient` con un User-Agent identificable `LifeTrack/0.32.19-dev (+https://github.com/Pipex2110/track-life)`.
- Se configura caché HTTP local de 64 MiB que respeta Cache-Control/Expires; si el endpoint OSM estándar no envía ninguno, se añade TTL de 7 días. No se añaden cabeceras request no-cache.
- La atribución es visible, clickable y no queda escondida por el panel.
- El endpoint estándar OSM sigue siendo solo para desarrollo/pruebas interactivas. Está prohibido usarlo para descargas masivas/offline y no tiene SLA; para producción se deberá alojar tiles propios o elegir proveedor con condiciones apropiadas.
