# Life Track 0.32.19-dev

<small>Expediente documental de versión — no es una publicación estable.</small>

## Identificación

| Campo | Valor |
|---|---|
| Versión | 0.32.19-dev |
| Tipo | Desarrollo |
| Rama de referencia | `import/0.32.19-dev-integrated` |
| Fecha del estado CI documentado | 2026-12-04 |
| Publicación estable | No |
| Aprobación de producción | No |

El SHA del commit que contiene este expediente se registra en el historial de Git después de su creación. Para el código, consultar el historial de la rama y el PR correspondiente.

## Resumen de entregas recientes

- 0.32.16-dev: ajustes para ejecutar Gradle 8.9 directamente en workflows sin depender del wrapper jar ausente.
- 0.32.17-dev: protección de códigos OTP mediante HMAC-SHA256 y comparación constante.
- 0.32.18-dev: validación estricta de coordenadas y campos del endpoint SOS.
- 0.32.19-dev: separación del HMAC OTP por usuario y propósito.

Ver [CHANGELOG](../../CHANGELOG.md) y [historial 0.32.16–0.32.19](../../docs/RELEASES_0.32.16-0.32.19.md).

## Evidencia de validación CI disponible

Los runs del commit documental previo terminaron en fallo global por el smoke test de emulador:

- [Run push 47398835098](https://github.com/Pipex2110/track-life/actions/runs/47398835098)
- [Run pull_request 47398846629](https://github.com/Pipex2110/track-life/actions/runs/47398846629)

Resultados observados en esos runs:
- Backend compileall y pytest: aprobados.
- Android unit tests: aprobados.
- Android Lint: aprobado.
- APK debug y APK de instrumentación: construidos.
- Smoke test instrumentado: falló porque el emulador no quedó disponible (`emulator-5554` no encontrado / timeout de arranque).
- Artefactos Android y reportes: subidos correctamente.

**Interpretación:** los tests instrumentados no se consideran ejecutados ni aprobados. La CI global sigue roja. Estos resultados pertenecen a los runs indicados y no certifican automáticamente commits posteriores.

## Riesgos y limitaciones conocidas

- PostgreSQL real, migraciones, concurrencia y despliegue multiinstancia pendientes de validación.
- Integraciones reales Firebase/FCM y SMTP pendientes.
- Pruebas instrumentadas bloqueadas por emulador; pruebas físicas Android pendientes.
- Revisión de URL API, Maps y Firebase por entorno pendiente.
- Decisión de backup/retención de datos de ubicación pendiente.
- Rate limiter y WebSocket hub locales al proceso según auditoría inicial.
- No considerar SOS apto para emergencias ni producción.

## Artefactos

No se declara aquí ningún APK como release oficial. Los artefactos CI históricos están enlazados desde los runs; verificar expiración y commit de origen antes de utilizarlos.

## Criterios para cerrar esta versión

- [ ] CI global verde en el commit candidato.
- [ ] Pruebas instrumentadas realmente ejecutadas y reportes revisados.
- [ ] Integraciones y base de datos reales validadas.
- [ ] Pruebas físicas completadas.
- [ ] Hallazgos críticos de seguridad/privacidad resueltos o aceptados.
- [ ] APK/AAB instalado y verificado; checksum registrado.
- [ ] Notas finales y rollback revisados.
- [ ] Aprobación expresa del propietario.

**Estado final:** expediente inicial creado; versión continúa en desarrollo y no está aprobada para publicación estable.


## Actualización de evidencia — 2026-12-04

La CI más reciente documentada es [run 47407688428](https://github.com/Pipex2110/track-life/actions/runs/47407688428), commit `e0771e4bea2dba06aba673bb72bb5f463caa1534`.

- Estado global: **SUCCESS**.
- Android: unit tests, Lint, APK debug, APK AndroidTest, KVM y smoke test instrumentado API 35 completados con éxito.
- Backend: compileall y pytest completados con éxito.

Esta evidencia reemplaza como estado actual el bloqueo anterior de emulador no disponible; los runs antiguos se conservan como historial. No demuestra PostgreSQL real, integraciones externas ni pruebas en teléfonos físicos.

El propietario aprobó el Roadmap Maestro 1.1: auditoría visual completa, alcance funcional completo y distribución APK + AAB. La aprobación del roadmap no constituye aprobación de publicación.

## Estado vigente de cierre
- [x] CI automatizada global verde en el commit documentado.
- [x] Prueba instrumentada ejecutada en emulador API 35.
- [ ] Revisión detallada de XML y conteo de pruebas instrumentadas.
- [ ] PostgreSQL real, migraciones e integraciones.
- [ ] Pruebas físicas Android 10, 14 y 16.
- [ ] Seguridad/privacidad, configuración de producción e infraestructura.
- [ ] APK release y AAB de producción validados.
- [ ] Aprobación expresa de publicación.

**Estado de versión:** continúa en desarrollo; no es una publicación estable ni está aprobada para producción.
