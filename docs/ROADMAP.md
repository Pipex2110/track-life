# Roadmap de Life Track

**Baseline:** 0.32.19-dev  
**Estado general:** desarrollo. Los elementos se consideran abiertos hasta que exista evidencia verificable y el estado maestro se actualice.

Este roadmap ordena el trabajo por riesgo, seguridad y dependencias. No es una promesa de fechas ni implica que una tarea esté implementada.

## P0 — Bloqueantes de validación y seguridad

- [ ] Corregir el arranque del emulador Android en GitHub Actions. Investigar KVM/virtualización, imagen/API/ABI, opciones de arranque y compatibilidad del runner/acción.
- [ ] Añadir diagnóstico de AVD, `adb devices -l`, proceso y logs de arranque; eliminar reintentos ciegos.
- [ ] Confirmar que el emulador llega a estado `device` y que `:app:connectedDebugAndroidTest` ejecuta pruebas reales.
- [ ] Inspeccionar XML de resultados y documentar el número de pruebas ejecutadas.
- [ ] Revalidar configuración y secretos de producción: URL API, Google Maps y Firebase. Ningún secreto debe entrar en Git ni en el APK.
- [ ] Decidir y aplicar una política de backup/retención compatible con la sensibilidad de los datos de ubicación.
- [ ] Mantener la publicación bloqueada mientras CI global esté rojo y las pruebas instrumentadas no se hayan ejecutado.

**Criterio de salida P0:** pipeline relevante verde con pruebas instrumentadas realmente ejecutadas; configuración segura documentada; riesgos de privacidad resueltos o aceptados expresamente.

## P1 — Pruebas de integración y backend real

- [ ] Ejecutar suite contra PostgreSQL real, incluidas migraciones Alembic.
- [ ] Validar concurrencia, transacciones y reclamación de outbox SOS con múltiples workers.
- [ ] Probar Firebase Admin/FCM en un entorno controlado y documentar límites de entrega y ACK.
- [ ] Probar SMTP, expiración y consumo de OTP, recuperación de cuenta y revocación de sesiones.
- [ ] Probar WebSocket, tickets de un solo uso, desconexiones y reconexión.
- [ ] Añadir pruebas de aislamiento multiusuario, autorización y abuso de endpoints.

## P2 — Android y comportamiento en dispositivos

- [ ] Ejecutar pruebas instrumentadas en emulador Android.
- [ ] Validar instalación, actualización, permisos, notificaciones y funcionamiento en segundo plano.
- [ ] Realizar pruebas físicas en Android 10, 14 y 16 cuando los dispositivos estén disponibles.
- [ ] Medir consumo de batería, estabilidad GPS, pérdida de conectividad y recuperación offline.
- [ ] Validar accesibilidad, tamaños de pantalla, rotación y estados de error.

## P3 — Seguimiento y detección de actividad

- [ ] Validar flujo de ubicación opt-in y persistencia de la preferencia.
- [ ] Diseñar y probar detección automática de caminar, correr y vehículo con Activity Recognition, GPS, sensores, velocidad y confirmación temporal.
- [ ] Evitar falsos cambios de actividad por caminata rápida, semáforos, tráfico o pausas cortas.
- [ ] Validar cola offline, sincronización idempotente y resolución de conflictos.
- [ ] Verificar que detener el sharing impida nuevas publicaciones y que la retención del historial sea explícita.

## P4 — Privacidad, seguridad y resiliencia

- [ ] Definir política de retención, exportación y eliminación de ubicaciones.
- [ ] Evaluar cifrado local, backups Android y exposición de datos en logs.
- [ ] Definir coordinación compartida (por ejemplo, Redis o broker equivalente) antes de ejecutar rate limiter y WebSocket hub en varias instancias.
- [ ] Revisar modelo de amenazas, permisos mínimos, gestión de claves y rotación de secretos.
- [ ] Realizar revisión de dependencias y análisis de vulnerabilidades.

## P5 — Infraestructura y operación

- [ ] Configurar dominio, TLS, proxy inverso y despliegue reproducible.
- [ ] Preparar despliegue backend en infraestructura objetivo y estrategia de rollback.
- [ ] Incorporar observabilidad, métricas, alertas, health checks y copias de seguridad verificadas.
- [ ] Documentar recuperación ante desastres y restauración.
- [ ] Validar límites de recursos, escalabilidad y operación multiinstancia.

## P6 — Producto, UX y accesibilidad

- [ ] Completar revisión de flujos de registro, inicio de sesión, permisos y recuperación.
- [ ] Revisar estados vacíos, carga, errores, offline y conectividad.
- [ ] Mantener consistencia del tema oscuro/morado con acento naranja y la mascota aprobada.
- [ ] Validar textos en español, accesibilidad y contraste.
- [ ] Documentar cada cambio de UX con capturas y criterios de aceptación cuando aplique.

## P7 — Release y distribución

- [ ] Definir estrategia de versionado y notas de publicación.
- [ ] Establecer gates de CI para impedir releases con pruebas bloqueantes fallidas.
- [ ] Generar APK/AAB reproducibles y registrar checksum SHA-256.
- [ ] Preparar pruebas de instalación/actualización y matriz de compatibilidad.
- [ ] Crear GitHub Release solo con aprobación y evidencia; mantener prereleases claramente etiquetadas.
- [ ] Adjuntar notas, artefactos y limitaciones conocidas.

## P8 — Mantenimiento continuo

- [ ] Revisar deuda técnica y dependencias periódicamente.
- [ ] Mantener documentación sincronizada con el código.
- [ ] Registrar decisiones arquitectónicas y cambios incompatibles.
- [ ] Revisar issues, reportes de usuarios y métricas para priorizar mejoras.

## Regla de avance

Una tarea solo cambia a completada cuando:
1. El cambio está en la rama correspondiente y tiene commit identificable.
2. Las pruebas pertinentes se ejecutaron y sus resultados están disponibles.
3. Se revisaron impactos de seguridad, privacidad y compatibilidad.
4. La documentación relacionada está actualizada.
5. No quedan bloqueantes ocultos; los riesgos residuales están escritos.

Los estados y resultados actuales se mantienen en [Estado maestro](ESTADO_MAESTRO_PROYECTO_LIFE_TRACK.md) y [Pruebas](PRUEBAS.md).
