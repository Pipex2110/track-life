# Plan y estado de pruebas — Life Track

**Baseline documental:** 2026-12-04  
**Versión de referencia:** 0.32.19-dev  
**Rama de trabajo:** `import/0.32.19-dev-integrated`

Este documento separa evidencia de CI, pruebas que faltan y criterios de aceptación. Un artefacto compilado no equivale a una prueba ejecutada.

## 1. Estado verificado de CI

Ejecuciones del commit documental anterior:

- [Push — run 47398835098](https://github.com/Pipex2110/track-life/actions/runs/47398835098)
- [Pull request — run 47398846629](https://github.com/Pipex2110/track-life/actions/runs/47398846629)

| Área | Estado | Evidencia / interpretación |
|---|---|---|
| Backend compileall | APROBADO | Paso completado en los runs indicados. |
| Backend pytest | APROBADO | Suite completada en SQLite/TestClient; no demuestra PostgreSQL real. |
| Android unit tests | APROBADO | Pruebas unitarias completadas en CI. |
| Android Lint | APROBADO | Lint completado sin fallo en esos runs. |
| APK debug | CONSTRUIDO | Artefacto generado; no equivale a instalación física. |
| APK AndroidTest | CONSTRUIDO | APK de instrumentación generado; no significa que las pruebas se ejecutaran. |
| Smoke test en emulador | FALLIDO/BLOQUEADO | `emulator-5554` no encontrado y timeout de arranque. |
| CI global | FALLIDO | El job Android terminó fallando por indisponibilidad del emulador. |

### Diagnóstico del emulador

El job Android `145271548743` del run `47398835098` mostró:
- `adb: device 'emulator-5554' not found`.
- `Timeout waiting for emulator to boot`.
- Fallo posterior de conexión al puerto TCP 5554.

No hay evidencia de que el test instrumentado se ejecutara dentro del sistema Android. No clasificar este resultado como fallo funcional de una pantalla ni como prueba instrumentada aprobada.

### Artefactos CI

- [APK debug + APK AndroidTest — artefacto 15877506593](https://github.com/Pipex2110/track-life/actions/runs/47398835098/artifacts/15877506593)
- [Reportes Android — artefacto 15877476671](https://github.com/Pipex2110/track-life/actions/runs/47398835098/artifacts/15877476671)

Verificar siempre el commit de origen y la disponibilidad del artefacto antes de utilizarlo.

## 2. Matriz de pruebas pendientes

| Área | Prueba requerida | Estado |
|---|---|---|
| Emulador Android | Arranque estable, serial visible y ejecución de `:app:connectedDebugAndroidTest` | BLOQUEADO |
| Instrumentación | Revisar XML, tests ejecutados, fallos y skips | PENDIENTE |
| Android físico | Instalación y flujos en Android 10, 14 y 16 | PENDIENTE |
| PostgreSQL | Suite, migraciones, transacciones y consultas reales | PENDIENTE |
| Concurrencia | Outbox SOS, leases y workers simultáneos | PENDIENTE |
| Firebase/FCM | Envío real, tokens inválidos, reintentos y ACK | PENDIENTE |
| SMTP | Envío, expiración OTP y errores de proveedor | PENDIENTE |
| Seguridad | Aislamiento multiusuario, autorización y abuso de endpoints | PENDIENTE |
| Offline | Pérdida/restauración de red, idempotencia y conflictos | PENDIENTE |
| Privacidad | Opt-in, revocación, historial, backup y retención | PENDIENTE |
| Rendimiento | Batería, GPS, segundo plano y estabilidad | PENDIENTE |

## 3. Próxima secuencia de ejecución

1. Diagnosticar configuración del runner, KVM, AVD, imagen/API/ABI y opciones de arranque.
2. Capturar `adb devices -l`, lista de AVD, logs del emulador y estado del proceso.
3. Hacer que el workflow espere por un dispositivo real en estado `device`, no solo por un puerto.
4. Ejecutar explícitamente `:app:connectedDebugAndroidTest`.
5. Publicar XML y logs incluso ante fallo.
6. Confirmar número de pruebas ejecutadas y resultado; un reporte vacío no es éxito.
7. Repetir CI y registrar nuevo run ID, commit y artefactos.
8. Continuar con PostgreSQL y servicios externos.
9. Completar pruebas físicas cuando los dispositivos estén disponibles.

## 4. Criterios de aceptación

Una ejecución de pruebas se marca aprobada solo si:
- La etapa realmente se ejecutó sobre el commit documentado.
- El proceso terminó con código de salida exitoso.
- Los reportes corresponden a esa ejecución y muestran pruebas ejecutadas.
- No existen fallos ocultos, exclusiones injustificadas o tests omitidos.
- Se registran logs y artefactos necesarios para reproducir el resultado.

## 5. Política de reporte

Usar estos estados de manera consistente:

- **APROBADO:** evidencia de ejecución satisfactoria.
- **FALLIDO:** ejecución real con uno o más fallos.
- **BLOQUEADO:** no se pudo ejecutar por dependencia/infraestructura.
- **PENDIENTE:** todavía no se ha ejecutado.
- **NO VERIFICADO:** existe una afirmación o artefacto, pero falta evidencia suficiente.

No sumar pruebas construidas, compiladas o saltadas como pruebas aprobadas.


---

## 6. Actualización de evidencia — CI run 47407688428 (2026-12-04)

- [GitHub Actions run 47407688428](https://github.com/Pipex2110/track-life/actions/runs/47407688428)
- Rama: `import/0.32.19-dev-integrated`.
- Commit: `e0771e4bea2dba06aba673bb72bb5f463caa1534`.
- Estado global: **APROBADO / SUCCESS**.

| Área | Estado | Evidencia / interpretación |
|---|---|---|
| Backend compileall | APROBADO | Paso completado. |
| Backend pytest | APROBADO | Paso completado con JUnit XML; la configuración CI no demuestra PostgreSQL real. |
| Android unit tests | APROBADO | Paso completado. |
| Android Lint | APROBADO | Paso completado sin fallo. |
| APK debug | CONSTRUIDO | Build completado; no equivale a validación física. |
| APK AndroidTest | CONSTRUIDO | Build completado y utilizado por el paso instrumentado. |
| KVM | APROBADO | Diagnóstico/habilitación completados y emulador iniciado. |
| Smoke test instrumentado API 35 | APROBADO | `connectedDebugAndroidTest` terminó con éxito en el emulador. |
| CI global | APROBADO | Ambos jobs Android y backend terminaron SUCCESS. |

### Interpretación y límites
Este run supera el bloqueo KVM/emulador que había impedido ejecutar pruebas instrumentadas. No es validación física ni prueba de todos los escenarios funcionales. No demuestra PostgreSQL real, migraciones en entorno real, Firebase/FCM, SMTP, infraestructura de producción ni compatibilidad en teléfonos físicos. Los runs anteriores se conservan como historial; el estado actual se basa en el run 47407688428.

### Matriz pendiente
| Área | Estado |
|---|---|
| CI automatizada de este commit | APROBADO |
| Revisión de XML y conteo detallado de pruebas instrumentadas | PENDIENTE |
| PostgreSQL y migraciones reales | PENDIENTE |
| Concurrencia y multiworker | PENDIENTE |
| Firebase/FCM real | PENDIENTE |
| SMTP y OTP con proveedor | PENDIENTE |
| Pruebas físicas Android 10, 14 y 16 | PENDIENTE |
| Privacidad, backups y retención | PENDIENTE |
| Rendimiento y batería en dispositivos | PENDIENTE |
| Seguridad de producción e infraestructura | PENDIENTE |
