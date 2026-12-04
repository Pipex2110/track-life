# Registro de entregas 0.32.16–0.32.19-dev

Fecha de registro: 2026-12-04.

Este documento registra las cuatro entregas de desarrollo preparadas fuera del repositorio. Los SHA-256 identifican exactamente los paquetes ZIP disponibles en la biblioteca de trabajo; no significan que esos binarios ya estén almacenados en GitHub.

| Versión | Cambio principal | SHA-256 del ZIP |
|---|---|---|
| 0.32.16-dev | Workflows CI/Firebase Test Lab con Gradle 8.9 instalado directamente; workflow_dispatch. | b44369c86b47ad8881749fedd417cec1b12e7bfc475ec6c6cdff191e25d09d5d |
| 0.32.17-dev | HMAC-SHA256 para códigos OTP y comparación constante. | 24e7316731a42f95a2d9a474b08405258cd34dd0fb3867d5042f04659d6106ea |
| 0.32.18-dev | Validación estricta de coordenadas y campos de SOS. | 0169d9390e1e013f4ad391e164520b8cf7e6ce535667676ded4f4aa27ac8a204 |
| 0.32.19-dev | HMAC OTP ligado a usuario y propósito para evitar colisiones. | 9774a558a2c5fde03a89e3e01d706a613c4c18bd279d1c4f380eabc8dc985101 |

## Estado de publicación

- La rama develop inspeccionada antes de esta sincronización contenía siete entradas en su árbol Git: README, CHANGELOG, documentación parcial y una prueba; no contenía el proyecto Android/backend completo ni los workflows.
- Se creó la rama sync/0.32.16-0.32.19-dev desde develop.
- En esta rama se actualizan README.md y CHANGELOG.md y se añade este registro.
- **El árbol completo de código fuente de 0.32.19-dev todavía no se ha importado a GitHub.** Tampoco se han subido los ZIP como assets de releases. Esta limitación se declara para no confundir documentación con publicación del código.
- main no se modifica.

## Evidencia de validación registrada para 0.32.19-dev

- 60 pruebas backend aprobadas en SQLite/TestClient con un shim temporal externo para pwdlib. No valida Argon2 real ni sustituye la ejecución con la dependencia oficial.
- Python compileall: PASS.
- Validación estática YAML de workflows: PASS.
- Integridad de los ZIP: PASS.
- Build Android/Gradle, pruebas Kotlin, GitHub Actions remoto, Firebase real, PostgreSQL multi-instancia, SMTP, despliegue y pruebas físicas: pendientes.

## Próximo paso obligatorio

Importar el árbol fuente completo de 0.32.19-dev en esta rama, excluyendo secretos, .env reales, cachés, artefactos temporales y credenciales. Después ejecutar CI en GitHub, revisar el resultado y solo entonces solicitar revisión/merge. Para preservar releases históricos exactos, publicar cada ZIP como asset de una release o reconstruir cada snapshot desde su propio paquete; el changelog por sí solo no equivale a un tag de código fuente.
