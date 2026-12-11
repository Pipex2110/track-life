# Cartografía enriquecida de Costa Rica — preparación de ingesta

**Estado:** investigación técnica y preparación de ingesta; no habilitado para producción.  
**Fecha de verificación:** 2026-12-10.  
**Rama:** `implementation/snit-noncommercial-ingest` (derivada de la investigación cartográfica).

## Objetivo

Enriquecer el mapa de Life Track con calles, caminos secundarios, puentes y referencias hidrográficas de Costa Rica, manteniendo separadas las fuentes, su procedencia y sus licencias.

Life Track es un localizador de personas y registro de recorridos, no un navegador giro a giro. Las capas ayudan a contextualizar posiciones y recorridos; no deben presentarse como instrucciones de navegación ni como garantía de transitabilidad.

## Arquitectura propuesta

1. **Mapa base:** MapLibre + OpenFreeMap (datos OpenStreetMap) para calles, caminos, etiquetas y contexto visual.
2. **Puentes:** capa temática de puntos procedente del inventario público de puentes de LanammeUCR, sujeto a validar licencia, atribución y redistribución.
3. **Vías e hidrografía de referencia:** capas IGN publicadas en el SNIT, inicialmente el nodo de Cartografía 1:25.000. Confirmar nombres de feature types, escala, fecha y metadatos de cada capa antes de incorporarla.
4. **MOPT y otros nodos:** evaluar sus WFS/WMS capa por capa. Un WMS es una imagen consultable, no un conjunto de geometrías descargables; priorizar WFS o descarga vectorial cuando se necesite geometría editable.
5. **Normalización:** conservar el original en almacenamiento de trabajo, transformar una copia a GeoJSON EPSG:4326 para validación y generar después teselas/capas optimizadas para MapLibre.
6. **Publicación:** no consultar servicios institucionales por cada actualización GPS. Ingesta programada y controlada, con versión, fecha, fuente, licencia y posibilidad de rollback.

## Fuentes verificadas

### 1. LanammeUCR — inventario de puentes

- Servicio ArcGIS FeatureServer:  
  https://gis.lanamme.ucr.ac.cr/server/rest/services/Servicios_WMS/LanammeUCR_PUENTES_RVN_1/FeatureServer
- Capa: `DBO.OGEO_02_04_001_InventarioPuentes_RVN` (ID 0).
- Tipo de geometría: puntos.
- CRS de origen declarado: EPSG:8908 (CR-SIRGAS/CRTM05).
- Formatos de consulta declarados: JSON, GeoJSON y PBF.
- Máximo por respuesta: 2.000 registros; la ingesta debe paginar.
- Atributos publicados incluyen ID, latitud/longitud, provincia, cantón, distrito, ruta, kilometraje, nombre, dimensiones/materiales, inspección y fecha de actualización.
- Se encontró además una copia alojada en ArcGIS Online; se conserva solo como endpoint espejo candidato, sin sustituir el dominio institucional:  
  https://services8.arcgis.com/gEjMfQjIBmRHMGao/ArcGIS/rest/services/Inventario_puentes_LanammeUCR/FeatureServer
- El servicio institucional expone la capa de inventario de puentes de la Red Vial Nacional:  
  https://gis.lanamme.ucr.ac.cr/server/rest/services/Servicios_WMS/LanammeUCR_PUENTES_RVN_1/FeatureServer/0
- El repositorio de Lanamme contiene un informe histórico de 2016 basado en datos disponibles hasta diciembre de 2015. No debe tratarse como inventario vigente:  
  https://www.lanamme.ucr.ac.cr/repositorio/handle/50625112500/1035

**Pendiente legal:** el servicio FeatureServer no muestra una licencia explícita clara en los metadatos consultados. La disponibilidad pública de consultas/GeoJSON no concede por sí misma derechos de redistribución. No incluir un volcado de sus registros en Git, APK, caché distribuida ni backend de producción hasta obtener confirmación escrita de LanammeUCR sobre uso en una app potencialmente comercial, transformación, almacenamiento, redistribución, atribución y frecuencia de actualización. El script incluido descarga solo a un directorio local ignorado por Git y exige una confirmación explícita de uso interno.

**Pendiente de calidad:** validar conteo, duplicados, coordenadas, campos nulos, fecha de inspección y fecha de actualización; no mostrar condición/calificación estructural como alerta de seguridad ni como estado actual sin validación institucional.

### 2. SNIT / IGN — red vial e hidrografía

- Portal Servicios OGC: https://www.snitcr.go.cr/ico_servicios_ogc
- Nodo IGN Cartografía 1:25mil (servicios descritos en el manual del SNIT):
  - WFS: https://geos.snitcr.go.cr/be/IGN_25/wfs?
  - WMS: https://geos.snitcr.go.cr/be/IGN_25/wms?
- El directorio documenta temáticas de infraestructura vial y transportes, elementos hidrográficos, y capas como “Cauce y Drenaje 1:25mil”.
- SNIT indica que WFS permite consultar y descargar datos vectoriales; WMS representa mapas ráster y WMTS teselas.
- Sistemas de coordenadas anunciados por SNIT: EPSG:8908, EPSG:5367 y EPSG:4326.

**Alcance de uso para este proyecto:** las condiciones generales del SNIT indican que entidades privadas, con o sin fines de lucro, pueden usar sus servicios e información, pero prohíben el uso comercial de información geográfica directa o derivada. Life Track se está tratando aquí como proyecto privado, personal y no comercial; por eso se habilita una evaluación local no comercial, sujeta a las condiciones particulares del productor de cada capa. Esto no autoriza comercialización, publicación de datasets, redistribución, empaquetado para terceros ni uso comercial futuro. Si cambia el alcance del proyecto, detener el uso de estas capas hasta obtener autorización escrita.\n\n**Pendiente técnico:** descubrir el nombre exacto de cada feature type de vías y drenajes desde GetCapabilities; descargar metadatos de la capa elegida; verificar fecha, escala, productor y cobertura. La disponibilidad de WFS y la oficialidad del geoportal no anulan las condiciones de uso.

### 3. MOPT / CONAVI — red vial nacional

- El portal oficial de servicios del MOPT publica un **Dashboard de la Red Vial Nacional**, además de servicios de certificaciones y mapas: https://www.mopt.go.cr/destacados/planificacion-sectorial/servicios
- El catálogo de servicios OGC del SNIT identifica nodos MOPT, incluyendo Secretaría de Planificación Sectorial y CONAVI; el SNIT es el punto de descubrimiento para localizar sus WFS/WMS vigentes: https://www.snitcr.go.cr/servicios_ogc_completo
- Se localizó un FeatureServer denominado `RVN_2021`, descrito como “Red Vial Nacional”, con una capa cuya descripción dice que fue actualizada a abril de 2021 y CRS EPSG:5367: https://services5.arcgis.com/7nySRPdooOyUWjk6/ArcGIS/rest/services/RVN_2021/FeatureServer
- Ese servicio es un candidato histórico para contraste, no una fuente de producción actual. Antes de usarlo hay que confirmar productor, fecha de actualización real, atributos, licencia y relación con el visor oficial actual.
- También aparecen servicios ArcGIS de terceros con nombres relacionados con MOPT; no se deben tratar como fuente oficial sin confirmar su procedencia.

**Pendiente:** resolver desde el nodo SNIT el WFS exacto del MOPT/CONAVI y consultar GetCapabilities; comparar la capa vigente con el servicio histórico 2021. No usar el WMS como sustituto de geometrías.

### 4. OpenStreetMap / OpenFreeMap

Se mantiene como base cartográfica inicial para calles y caminos. Los datos OSM están bajo ODbL 1.0: se permite copiar, adaptar y redistribuir cumpliendo atribución y, cuando corresponda, compartir bajo ODbL las bases derivadas. La atribución debe ser visible y enlazar a https://www.openstreetmap.org/copyright.\n\nOpenFreeMap declara que permite uso comercial de su instancia pública y no impone límites ordinarios de vistas/solicitudes, pero el servicio se ofrece “as-is”, sin SLA ni garantía de disponibilidad. Sus términos prohíben la recolección automatizada de datos desde el servicio salvo descargas offline limitadas: máximo 3.000 teselas y 50 MB por descarga, hasta 4 solicitudes paralelas y User-Agent único que identifique la app. No extraer/replicar teselas del servicio público para crear una base propia; para autoservicio usar los datos/procedimientos autorizados del proyecto. El uso del servicio público es viable para pruebas y primera versión con fallback, pero no debe considerarse garantía de producción.

## Flujo de ingesta

1. Consultar metadatos de servicio y capa; registrar URL, entidad productora, fecha de consulta, CRS, formatos, escala y licencia.
2. Bloquear ingesta distribuible si la licencia/permiso no está documentado.
3. Descargar a `data/cartography/raw/` (directorio ignorado por Git).
4. Verificar respuesta, paginación, conteo esperado, geometría y CRS.
5. Transformar una copia de trabajo a GeoJSON EPSG:4326; nunca sobrescribir el original.
6. Ejecutar controles: geometrías vacías/invalidas, puntos fuera del país, duplicados, campos clave vacíos y fecha de actualización.
7. Comparar contra OSM sin fusionar silenciosamente entidades ni borrar diferencias.
8. Preparar capas vectoriales/teselas separadas y probar rendimiento en Android 10, 14 y 16.
9. Registrar hash, versión de fuente, fecha de ingesta y resultado QA. Mantener rollback.

## Preparación técnica incluida en esta rama

- `scripts/cartography/download_lanamme_bridges.py`: descarga paginada GeoJSON desde el FeatureServer institucional, reproyectado por ArcGIS a EPSG:4326, a un destino local; no incorpora datos al repositorio.
- `data/cartography/README.md`: política para datos generados y licencias.
- `docs/CARTOGRAFIA_COSTA_RICA_FUENTES_Y_INGESTA.md`: este registro de fuentes, riesgos y plan.

## Criterios de aceptación antes de integrar a la app

- Licencia/permiso y atribución aprobados por fuente y capa.
- Dataset reproducible y versionado, sin datos personales ni adjuntos sensibles.
- Geometrías y CRS validados; conteo y fechas documentados.
- Vías secundarias verificadas contra cobertura OSM y puntos de control.
- Puentes mostrados como referencia geográfica, no como garantía de condición o seguridad.
- Capas opcionales, con control de visibilidad y fallbacks; el mapa base funciona si una fuente institucional cae.
- Pruebas de carga, memoria, red y batería en Android 10/14/16.
- CI y evidencia ligadas al SHA final de integración.

## Referencias oficiales

- LanammeUCR FeatureServer: https://services8.arcgis.com/gEjMfQjIBmRHMGao/ArcGIS/rest/services/Inventario_puentes_LanammeUCR/FeatureServer
- LanammeUCR inventario RVN: https://gis.lanamme.ucr.ac.cr/server/rest/services/Servicios_WMS/LanammeUCR_PUENTES_RVN_1/FeatureServer/0
- Informe histórico de puentes: https://www.lanamme.ucr.ac.cr/repositorio/handle/50625112500/1035
- SNIT Servicios OGC: https://www.snitcr.go.cr/ico_servicios_ogc
- SNIT preguntas frecuentes: https://www.snitcr.go.cr/ico_preguntas_frecuentes\n- SNIT condiciones generales de uso: https://www.snitcr.go.cr/snit_condiciones\n- OSM derechos de autor/licencia ODbL: https://www.openstreetmap.org/copyright\n- OpenFreeMap términos del servicio: https://openfreemap.org/tos/\n- OpenFreeMap guía de uso y límites offline: https://openfreemap.org/
- IGN Cartografía 1:25mil (manual SNIT): https://www.snitcr.go.cr/pdfs/tutoriales_presentaciones/ManualConexiondelosServiciosaLosSoftwareQGISyARCGIS.pdf

## Limitaciones de esta entrega

La descarga binaria se intentó desde el entorno de trabajo, pero no pudo completarse porque el entorno no resuelve el DNS del servidor SNIT (error de resolución de nombre). Por tanto, todavía no hay un dataset descargado ni validado. El nuevo descargador y el inspector WFS quedaron preparados en esta rama para ejecutarse desde un equipo con conectividad. El uso se limita a evaluación privada no comercial; no se autoriza redistribución ni uso comercial. La implementación Android de las capas queda pendiente de obtener los feature types, descargar los datos y superar controles de calidad. OpenStreetMap/ODbL y OpenFreeMap sí presentan una ruta de uso comercial condicionada a atribución, share-alike cuando aplique y respeto de los términos del servicio. La rama contiene la preparación reproducible y las fuentes verificadas; no representa una integración funcional de capas en el mapa Android.
