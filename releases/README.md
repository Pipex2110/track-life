# Life Track — Versiones y publicaciones

Cada versión de Life Track debe tener un expediente propio, incluso si es una versión de desarrollo y no se publica como GitHub Release.

## Estructura por versión

```text
releases/
  README.md
  0.32.19-dev/
    README.md
```

Para nuevas versiones, crear `releases/X.Y.Z[-suffix]/README.md`.

## Contenido obligatorio del expediente

1. Identificación: versión, fecha, rama, commit base y estado (dev, prerelease, estable).
2. Resumen ejecutivo de cambios.
3. Funcionalidades añadidas y modificadas.
4. Correcciones y cambios de seguridad.
5. Cambios incompatibles y migraciones.
6. Dependencias y configuración requeridas.
7. Pruebas ejecutadas, resultado y enlaces a runs/reportes.
8. Pruebas no ejecutadas, bloqueos y limitaciones conocidas.
9. Artefactos publicados, tamaño y SHA-256, si existen.
10. Procedimiento de instalación/actualización y rollback.
11. Aprobaciones y criterios pendientes.

## Estados de publicación

- **Borrador:** expediente en preparación.
- **Dev:** versión de desarrollo; no prometer estabilidad.
- **Prerelease:** artefacto compartido para evaluación, con limitaciones explícitas.
- **Estable:** solo después de superar gates de calidad y aprobación del propietario.

La creación de una carpeta documental no crea una GitHub Release, no genera APK/AAB y no certifica el producto.

## Gates mínimos antes de una publicación estable

- CI relevante en verde.
- Pruebas backend, unitarias e instrumentadas ejecutadas.
- Integración real y pruebas físicas completadas según matriz soportada.
- Auditoría de seguridad/privacidad actualizada.
- Configuración de producción validada.
- Artefacto generado, instalado y verificado.
- Notas de versión, checksum y rollback disponibles.
- Aprobación expresa del propietario.

## Política de artefactos

No subir secretos ni datos reales. Adjuntar binarios grandes mediante GitHub Releases/Actions artifacts según el propósito, no como archivos sueltos versionados en el código fuente. Registrar siempre el enlace y checksum del artefacto.
