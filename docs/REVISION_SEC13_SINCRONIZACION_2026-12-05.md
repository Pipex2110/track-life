# Revisión SEC-13 — sincronización y consentimiento por cuenta

**Fecha:** 2026-12-05  
**Commit de código revisado:** `074de9ffe68dc4ff9279b6353316f6e06bc52a26`  
**Estado:** correcciones incorporadas; validación CI y auditoría integral pendientes.

## Hallazgos corregidos

### 1. Outbox periódica sin identidad inmutable
La programación periódica anterior utilizaba un nombre global y no transportaba el subject que originó el trabajo. Eso permitía que un trabajo antiguo resolviera la sesión activa al ejecutarse.

Corrección:
- Cada cuenta programa su propio trabajo periódico con un identificador derivado del subject.
- El request transporta `OUTBOX_INPUT_ACCOUNT_ID`.
- Se cancela el trabajo global legacy.
- El trabajo de retención continúa siendo independiente de login y sincronización.

### 2. Guard permisivo para trabajos sin subject
El guard anterior aceptaba `expectedAccountId == null`, suponiendo que el trabajo periódico resolvería la identidad al ejecutarse.

Corrección:
- Todos los trabajos de outbox deben incluir un subject no vacío.
- Un subject ausente, vacío o distinto del usuario activo falla de forma segura.
- Se comprueba la sesión antes de enviar y antes de aplicar las respuestas a la outbox.

### 3. Clave de consentimiento divergente en TrackingService
AccountRepository guardaba el consentimiento con una clave derivada de la cuenta, mientras TrackingService leía la clave global obsoleta `sharing_enabled_any`. Esto podía impedir que la publicación de ubicación respetara el consentimiento vigente.

Corrección:
- La clave se comparte mediante `sharingPreferenceKey(accountId)`.
- TrackingService consulta exclusivamente el consentimiento de `activeAccountId`.
- Las operaciones de lectura y actualización de círculos capturan credenciales y solo actualizan la caché si la sesión original sigue activa.

## Pruebas añadidas o endurecidas

- `SharingPreferenceKeyTest`: clave estable para la misma cuenta, distinta entre cuentas y legacy aislada.
- `OutboxSyncAccountGuardTest`: subject ausente/vacío/blanco rechazado.
- Las pruebas instrumentadas existentes cubren separación de Room, estado namespaced, guest/legacy y datos A/B.

## Riesgos que siguen abiertos

1. La prueba A→B→A actual valida los proveedores/almacenes; todavía falta una prueba integrada que coordine MainActivity, TrackingService, CircleRealtimeClient, ActivityRecognitionReceiver y workers con operaciones de red suspendidas durante el cambio de cuenta.
2. `ActivityCache` ya está asociada a un scope de cuenta/guest y tiene prueba instrumentada A/B; falta una prueba integrada que incluya eventos tardíos del receiver durante cambio de cuenta.
3. La auditoría de todos los consumidores de preferencias, caches, flows y realtime debe completarse; en particular, revisar el ciclo de vida de `CircleRealtimeClient` al cambiar sesión.
4. Los JSON históricos Room 1–5 no están disponibles. Los fixtures SQL reconstruidos validan las migraciones, pero no sustituyen snapshots originales.
5. Pruebas físicas de cambio de cuenta, GPS y segundo plano siguen pendientes.

## Estado de validación

El commit indicado requiere una ejecución CI completa. La última CI completamente verde anterior corresponde al commit `df67c89de953a140e8826407f6dc563403848204`; no debe atribuirse esa aprobación a cambios posteriores.

**Decisión:** SEC-13 permanece ABIERTO. No fusionar PR #3, no crear Release y no generar APK Beta hasta cerrar los riesgos y obtener evidencia del mismo commit candidato.


## Seguimiento ActivityCache — 2026-12-05

La caché de Activity Recognition se corrigió después de la revisión inicial:
- Snapshot inmutable etiquetado por scope.
- El receiver determina el scope desde la sesión actual; las sesiones inválidas no actualizan la caché.
- TrackingService consume únicamente el scope capturado y limpia solo ese scope.
- La prueba instrumentada A/B verifica que las señales no se crucen.

Esta corrección todavía requiere CI verde sobre el HEAD final y validación física de transiciones/segundo plano.


## Seguimiento CircleRealtimeClient — 2026-12-06

La revisión del cliente realtime encontró que su ciclo de reconexión consultaba la sesión dinámica del repositorio y que callbacks de WebSocket podían seguir actualizando los StateFlow tras un cambio de cuenta o una detención.

Correcciones incorporadas:
- AccountRepository expone internamente una captura exacta de access/refresh token y una comprobación CAS de vigencia para clientes de larga duración.
- CircleRealtimeClient captura la sesión al arrancar y detiene la reconexión si cambia cualquier credencial o se cierra la sesión.
- Comprueba la vigencia después de cada consulta de ticket, ubicaciones y SOS; las respuestas tardías no se publican en los StateFlow.
- Callbacks de WebSocket descartan eventos si el cliente está detenido, la sesión cambió o el socket ya no es el activo.
- stop() limpia miembros/SOS y elimina la referencia a la sesión capturada.

**Evidencia pendiente:** CI Android del nuevo HEAD, prueba determinista de cambio A→B durante cada request suspendido y prueba de callbacks tardíos después de stop/reconnect. El guard de sesión reduce el riesgo de contaminación, pero no sustituye esas pruebas. Revisar además que MainActivity recree el cliente al cambiar de sesión aunque el ID de círculo seleccionado no cambie.

SEC-13 permanece ABIERTO hasta que esas pruebas y la auditoría de consumidores restantes pasen.
