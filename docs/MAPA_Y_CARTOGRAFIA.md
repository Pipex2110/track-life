# Life Track — mapa y cartografía

## Decisión vigente

- **Motor de representación:** MapLibre Native Android 13.8.0.
- **Backend gráfico:** OpenGL ES, elegido por su amplia compatibilidad entre dispositivos Android.
- **Estilo inicial:** Dark de OpenFreeMap (https://tiles.openfreemap.org/styles/dark).
- **Datos cartográficos:** OpenStreetMap, distribuidos por OpenFreeMap mediante estilos y teselas vectoriales.
- **Autenticación/facturación:** la instancia pública de OpenFreeMap no requiere cuenta, clave API ni facturación.
- **Atribución:** mantener visible el control de atribución de MapLibre. OpenFreeMap indica que el SDK muestra automáticamente los créditos de OpenFreeMap, OpenMapTiles y OpenStreetMap.

## Separación entre GPS y mapa

MapLibre dibuja la cartografía; no calcula la ubicación del teléfono. La ubicación sigue obteniéndose mediante Google Play Services Location (Fused Location Provider), que se conserva en esta migración.

Por tanto:
- Cambiar el proveedor cartográfico no mejora ni reduce por sí mismo la precisión GNSS.
- La frecuencia de captura, detección de movimiento, envío al servidor y estrategia de ahorro de batería no se modifican en esta fase.
- Los marcadores deben seguir mostrando datos de ubicación recibidos por Life Track, no una posición inferida por el mapa.
- La hora de captura, precisión y antigüedad de la ubicación deben seguir siendo visibles para evitar presentar coordenadas antiguas como actuales.

## Implementación Android

- LifeTrackMapView.kt encapsula el MapView nativo dentro de Compose y reenvía los eventos principales del ciclo de vida.
- Las rutas y los marcadores se envían como fuentes GeoJSON; las capas MapLibre dibujan líneas, puntos y etiquetas.
- La tasa máxima de renderizado del mapa se limita a 30 FPS. Esto limita animaciones del mapa, no el muestreo GPS.
- El mapa principal muestra ubicación propia, miembros del círculo y ruta activa.
- El detalle de viaje conserva la ruta segmentada y coloreada según velocidad, además de los puntos de inicio y fin.

## Límites y riesgos conocidos

- La instancia pública de OpenFreeMap no ofrece SLA. Es adecuada para la primera integración gratuita y pruebas, pero no debe considerarse infraestructura crítica garantizada.
- El mapa requiere conexión de red en esta primera fase. La descarga y gestión de cartografía offline todavía no están implementadas.
- La cobertura y el detalle dependen de los datos OSM disponibles en cada zona; deben probarse especialmente en Costa Rica.
- La cartografía base no sustituye una auditoría de precisión GPS ni una prueba de consumo energético real.
- Antes de integrar capas adicionales del SNIT, IGN, MOPT o Lanamme se debe verificar por separado su disponibilidad, licencia, atribución, frecuencia de actualización y condiciones de redistribución.

## Evolución prevista

1. Validar visualización, etiquetas, zoom, gestos y atribución en emuladores.
2. Verificar marcadores familiares, rutas y colores por velocidad con datos de prueba.
3. Medir consumo y estabilidad en sesiones prolongadas.
4. Evaluar cobertura cartográfica de Costa Rica y fuentes oficiales con licencia compatible.
5. Si el uso y la disponibilidad lo justifican, estudiar alojamiento propio de teselas para reducir dependencia de un proveedor público.

## Estado de validación

La migración inicial está implementada en la rama work/maplibre-migration. Compilación, Lint, pruebas instrumentadas, verificación visual en emuladores y medición de batería siguen pendientes. No se declara apta para beta ni publicación.
