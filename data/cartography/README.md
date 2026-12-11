# Datos cartográficos locales

Este directorio contiene únicamente instrucciones y configuración versionada.

- Los datos descargados se guardan bajo `raw/` y están excluidos de Git.
- No incorporar GeoJSON, Shapefile, GeoPackage, adjuntos ni teselas de fuentes institucionales hasta verificar licencia, atribución y permiso de redistribución.
- Mantener manifiestos de procedencia, fecha, CRS, hash, conteo y estado de licencia junto a cada dataset local.
- Nunca versionar credenciales, tokens, datos personales ni archivos de trabajo de SIG.
- Los datos de inspección de puentes no son una fuente operacional de seguridad vial para usuarios de Life Track.

## Descargas WFS SNIT/IGN reanudables

`scripts/cartography/download_snit_layer.py` mantiene un checkpoint SQLite local y confirma cada página descargada. Si se interrumpe la conexión, el proceso puede volver a ejecutarse con los mismos parámetros y continúa desde el último bloque confirmado. No acumula la capa completa en RAM.

Ejemplo para la capa de vías IGN 1:5.000:

```powershell
python scripts/cartography/download_snit_layer.py `
  --endpoint "https://geos.snitcr.go.cr/be/IGN_5/wfs?" `
  --type-name "IGN_5:vias_5000" `
  --output "ign5_vias_5000.geojson" `
  --page-size 500 `
  --delay 0.5 `
  --min-free-gb 5 `
  --allow-noncommercial-personal-use
```

- El checkpoint se crea junto al destino con extensión `.checkpoint.sqlite3`; no se debe borrar mientras una descarga esté incompleta.
- Repetir el mismo comando reanuda automáticamente. Endpoint, capa, nombre de salida y tamaño de página deben coincidir con el checkpoint.
- Los errores transitorios HTTP/red se reintentan con espera exponencial limitada.
- Se comprueban páginas repetidas, conteos declarados por WFS, continuidad de offsets y espacio libre mínimo.
- El GeoJSON final se exporta por streaming a un temporal y se renombra atómicamente; el manifiesto se escribe de forma atómica.
- El checkpoint se elimina únicamente después de completar GeoJSON y manifiesto.
- Para detener voluntariamente, usar Ctrl+C una vez y esperar a que Python termine. La última página confirmada queda guardada.
- Pruebas offline: `python -m unittest discover -s scripts/cartography -p "test_*.py" -v`.

La descarga sigue siendo exclusivamente para evaluación local privada no comercial. No redistribuir ni incorporar los datos al APK, backend o repositorio sin autorización/licencia explícita del productor.
