# Plan de pruebas funcionales Android 10, 14 y 16 — Life Track

Fecha: 2026-12-09  
Rama de trabajo: work/auth-ui-circles  
Estado: preparado; ejecución manual pendiente de disponibilidad del entorno de emuladores y backend.

## Objetivo y alcance

Validar el comportamiento real de la app en tres versiones Android y la comunicación entre instalaciones, sin repetir las suites automatizadas ya cubiertas por CI. Este plan no sustituye pruebas físicas de batería/GPS ni certifica producción.

Dispositivos objetivo:
- Android 10 (API 29).
- Android 14 (API 34).
- Android 16 (API 36).

Usar cuentas y círculos de prueba, nunca cuentas ni ubicaciones personales reales.

## Prerrequisitos

- [ ] Instalar el APK Debug del mismo commit que se va a probar y registrar su SHA.
- [ ] Backend de pruebas disponible y accesible desde el emulador; para un backend ejecutado en el host, confirmar el endpoint del emulador (normalmente 10.0.2.2) y que coincida con la configuración del build.
- [ ] Base de datos de pruebas limpia o cuentas/círculos identificados para evitar contaminación entre ejecuciones.
- [ ] Tres AVD identificados con versión/API, resolución, densidad y configuración de ubicación.
- [ ] Permitir acceso a Internet y configurar ubicaciones simuladas distintas para cada AVD.
- [ ] Registrar logs Android y backend con hora sincronizada.
- [ ] No depender de SMTP ni de entrega FCM real mientras esos proveedores sigan pendientes; anotar cualquier flujo que requiera esos servicios como no verificable en esta ronda.

## Matriz de ejecución

Ejecutar primero el recorrido básico en cada versión por separado. Después ejecutar los escenarios multiusuario con dos y tres AVD simultáneos.

| ID | Escenario | Android 10 | Android 14 | Android 16 | Evidencia |
|---|---|---|---|---|---|
| A01 | Instalación, primer arranque y navegación inicial | Pendiente | Pendiente | Pendiente | Captura + log |
| A02 | Registro, login, cierre de sesión y reingreso | Pendiente | Pendiente | Pendiente | Resultado API + log |
| A03 | Permiso de ubicación: conceder, denegar y volver a conceder | Pendiente | Pendiente | Pendiente | Capturas + estado permiso |
| A04 | Permiso de ubicación precisa/aproximada cuando el SO lo ofrece | N/A si no aplica | Pendiente | Pendiente | Captura + ubicación reportada |
| A05 | Crear círculo, generar invitación y unirse desde otro AVD | Pendiente | Pendiente | Pendiente | IDs de cuentas/círculo de prueba |
| A06 | Compartir ubicación entre miembros y actualizar marcadores | Pendiente | Pendiente | Pendiente | Capturas + timestamps |
| A07 | Mostrar precisión y antigüedad; ubicación vieja no debe parecer actual | Pendiente | Pendiente | Pendiente | Captura + datos backend |
| A08 | Panel inferior del mapa: expandir, contraer, arrastrar y tocar el tirador | Pendiente | Pendiente | Pendiente | Vídeo/capturas |
| A09 | Panel en pantalla pequeña, orientación y teclado; comprobar solapamientos | Pendiente | Pendiente | Pendiente | Capturas |
| A10 | Selección de círculos y actualización del contenido del panel | Pendiente | Pendiente | Pendiente | Capturas + log |
| A11 | Envío y recepción de SOS entre miembros | Pendiente | Pendiente | Pendiente | Eventos backend + capturas |
| A12 | Revocar membresía/sesión y comprobar que cesan actualizaciones privadas | Pendiente | Pendiente | Pendiente | Log backend + resultado cliente |
| A13 | Desconectar red, generar datos permitidos offline y reconectar/sincronizar | Pendiente | Pendiente | Pendiente | Logs + registros sincronizados |
| A14 | Historial de viajes y estadísticas disponibles; retención y ausencia de coordenadas vencidas | Pendiente | Pendiente | Pendiente | Datos de prueba + capturas |
| A15 | Reiniciar app/dispositivo y comprobar sesión, estado y recuperación | Pendiente | Pendiente | Pendiente | Logs + capturas |
| A16 | Consumo anómalo, GPS continuo y estabilidad durante una sesión prolongada | Pendiente | Pendiente | Pendiente | Duración, batería inicial/final, logs |
| A17 | Google Sign-In: acceso, cancelación, error de red y rechazo de token inválido | Pendiente | Pendiente | Pendiente | Capturas + logs API; cuenta de prueba |
| A18 | MapLibre: carga inicial, gestos, zoom, atribución OSM visible y estado de error/reintento | Pendiente | Pendiente | Pendiente | Capturas + URL de teselas usada |
| A19 | Marcadores propio/familiares, selección de círculo y coherencia con timestamps | Pendiente | Pendiente | Pendiente | Capturas + timestamps backend |
| A20 | Historial de viaje: traza, inicio/fin y segmentos coloreados por velocidad | Pendiente | Pendiente | Pendiente | Capturas + datos de ruta |
| A21 | Mapa tras pérdida/recuperación de red y uso de caché HTTP ya disponible | Pendiente | Pendiente | Pendiente | Vídeo/capturas + logs |

## Consideraciones específicas de Google Sign-In y cartografía

- Para Google Sign-In, usar un AVD con imagen Google Play y una cuenta de prueba. Confirmar que el Web Client ID del backend coincide con el audience del ID token; no copiar credenciales reales al repositorio ni a capturas.
- La prueba de vinculación Google debe usar una cuenta de prueba ya registrada y verificar que no se fusionan cuentas automáticamente por coincidencia de correo.
- En A18, usar únicamente pruebas interactivas de bajo volumen. La URL pública estándar de teselas OSM es provisional; no ejecutar barridos, precargas ni descargas offline.
- La atribución © OpenStreetMap contributors debe permanecer visible y abrir la página de copyright.
- Registrar el proveedor/URL de teselas del build probado. Si se usa OSM estándar, el resultado solo acredita pruebas funcionales limitadas, no idoneidad para producción.
- A21 comprueba recuperación y caché normal del cliente; no se debe presentar como soporte de mapas offline.

## Escenarios multi-AVD

1. AVD Android 10 inicia sesión con cuenta A y crea un círculo de prueba.
2. AVD Android 14 inicia sesión con cuenta B y se une mediante invitación.
3. AVD Android 16 inicia sesión con cuenta C y se une al mismo círculo.
4. Asignar ubicaciones simuladas separadas y comprobar que cada cliente ve los miembros correctos, con timestamps y precisión coherentes.
5. Alternar red, cerrar sesión, revocar membresía y eliminar el círculo; verificar que no continúan llegando datos privados tras completar la revocación.
6. Repetir los escenarios de ubicación y revocación con dos AVD a la vez para aislar fallos antes de usar los tres.

## Criterios de aprobación

- Ningún crash, ANR ni bloqueo de navegación.
- Los permisos denegados se manejan sin cierres ni falsa indicación de seguimiento activo.
- Los marcadores identifican correctamente al miembro y no presentan datos vencidos como ubicación actual.
- El panel inferior responde al toque y al gesto vertical, no tapa controles y se adapta a pantallas pequeñas.
- Los cambios de membresía/sesión impiden nuevas entregas privadas después de completar la revocación.
- Los datos generados offline se sincronizan sin duplicados ni pérdida silenciosa; las estadísticas se conservan según la política de retención.
- Cualquier fallo se registra con versión Android, AVD, commit, pasos, resultado esperado/real, hora y logs.

## Política de ejecución y evidencia

- No repetir unit tests, Lint, Room schema ni smoke automatizado si el commit y CI ya los validan; repetir solo si el fallo manual apunta a esa capa o cambió el código relacionado.
- Ejecutar pruebas manuales en cada versión porque permisos, compatibilidad y UX dependen del sistema operativo.
- Ante un fallo, conservar logs/capturas, aislarlo y repetir solo el caso afectado después de la corrección.
- Registrar el SHA del APK/commit probado y enlazar la ejecución CI correspondiente.
- No declarar aceptación funcional global hasta completar los casos aplicables en los tres AVD y los escenarios multi-AVD.
- Las pruebas de GPS/batería de emulador son indicativas; la validación física sigue pendiente.
