# Life Track

Aplicación Android para seguimiento familiar y ubicación compartida, con controles explícitos de privacidad y sincronización.

> **Estado del proyecto:** desarrollo activo. Este repositorio todavía no tiene una versión estable publicada.

## Estado de versiones

| Referencia | Estado | Qué significa |
|---|---|---|
| `main` | Base actual: `0.31.0-dev` | Código actualmente integrado en la rama predeterminada. |
| `0.32.19-dev` | Candidata en desarrollo | Trabajo más reciente disponible en la rama `import/0.32.19-dev-integrated`, pendiente de revisión e integración. |
| Releases oficiales | Ninguna publicada | No hay todavía una versión distribuible declarada como release oficial. |

**Importante:** que exista una candidata en una rama o Pull Request no significa que ya esté integrada en `main`, validada por completo ni publicada como release.

- [Revisar la candidata 0.32.19-dev (PR #3)](https://github.com/Pipex2110/track-life/pull/3)
- [Consultar las ejecuciones de CI](https://github.com/Pipex2110/track-life/actions)
- [Consultar las versiones publicadas](https://github.com/Pipex2110/track-life/releases)

## Validación conocida

La automatización ha validado satisfactoriamente comprobaciones de backend (compilación Python y pruebas unitarias), pruebas unitarias Android, lint y generación de APK de depuración en una ejecución anterior.

**Bloqueo conocido:** la prueba instrumentada Android en CI no pudo completar el smoke test porque el emulador no estuvo disponible para ADB (`emulator-5554` no encontrado / timeout de arranque). Por ello, la validación global no debe considerarse aprobada. Las pruebas físicas en dispositivos Android también siguen pendientes.

Consulta el [historial de ejecuciones](https://github.com/Pipex2110/track-life/actions) para ver el resultado más reciente. Los resultados de una ejecución anterior no sustituyen la verificación de la ejecución actual.

## Documentación del proyecto

La documentación más completa de la candidata está en su rama de trabajo y se puede revisar sin confundirla con el contenido integrado en `main`:

- [Portal documental](https://github.com/Pipex2110/track-life/blob/import/0.32.19-dev-integrated/docs/README.md)
- [Estado maestro del proyecto](https://github.com/Pipex2110/track-life/blob/import/0.32.19-dev-integrated/docs/ESTADO_MAESTRO_PROYECTO_LIFE_TRACK.md)
- [Roadmap](https://github.com/Pipex2110/track-life/blob/import/0.32.19-dev-integrated/docs/ROADMAP.md)
- [Arquitectura](https://github.com/Pipex2110/track-life/blob/import/0.32.19-dev-integrated/docs/ARQUITECTURA.md)
- [Seguridad y privacidad](https://github.com/Pipex2110/track-life/blob/import/0.32.19-dev-integrated/docs/SEGURIDAD_PRIVACIDAD.md)
- [Plan y matriz de pruebas](https://github.com/Pipex2110/track-life/blob/import/0.32.19-dev-integrated/docs/PRUEBAS.md)
- [Registro de decisiones](https://github.com/Pipex2110/track-life/blob/import/0.32.19-dev-integrated/docs/DECISIONES.md)
- [Expediente de 0.32.19-dev](https://github.com/Pipex2110/track-life/blob/import/0.32.19-dev-integrated/releases/0.32.19-dev/README.md)

## Principios del proyecto

- La ubicación compartida debe ser voluntaria y controlada explícitamente por el usuario.
- No se debe activar el seguimiento automáticamente al iniciar sesión, abrir la aplicación o seleccionar un círculo.
- La privacidad, la seguridad y la transparencia del estado de validación son requisitos del producto.
- No declarar una prueba como aprobada sin evidencia de su ejecución.
- No presentar una versión candidata como estable ni como release oficial.

## Desarrollo

Antes de contribuir, revisa la documentación de la rama en la que estés trabajando y confirma el estado de Git y de las pruebas. No uses credenciales reales ni secretos en el repositorio o en los artefactos de compilación.
