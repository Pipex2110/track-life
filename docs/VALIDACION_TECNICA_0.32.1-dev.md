# Informe de validación técnica — Life Track 0.32.1-dev

Fecha: 2026-12-03. Base: 0.32.0-dev validado.

## Alcance
Se añadieron cinco pruebas de regresión, sin cambiar lógica de producción:
1. Aislamiento de ubicaciones por círculo y rechazo de usuarios externos.
2. Revocación de compartir: se oculta la ubicación anterior sin borrar el historial privado.
3. Los operation_id se aíslan por usuario.
4. El reintento de una operación de ubicación aceptada es idempotente.
5. Los tickets WebSocket requieren membresía y se persiste el hash, con TTL de 60 segundos.

## Resultado
`PYTHONPATH=/tmp/lifetrack-test-shims:$PYTHONPATH pytest -q backend/tests` → **44 passed**.

El adaptador temporal vive fuera del repositorio y delega hash/verificación en argon2-cffi. No equivale a ejecutar con `pwdlib[argon2]==0.2.1` oficial; la instalación oficial quedó bloqueada por DNS.

## Limitaciones
- SQLite/TestClient; no sustituye PostgreSQL 16 ni prueba concurrencia real entre conexiones.
- La prueba WebSocket verifica emisión/autorización y almacenamiento del hash, no el consumo único con un socket real.
- Android/Gradle no compiló por fallo DNS al descargar Gradle 8.9.
- Docker, PostgreSQL, Firebase/FCM, SMTP, Proxmox y dispositivos físicos pendientes.
- No se ejecutó carga ni pentest.

## Dictamen
La suite subió de 39 a 44 pruebas y pasa en el entorno descrito. Es cobertura de regresión, no certificación de producción.
