# Seguridad y privacidad — Life Track

**Estado:** controles parcialmente implementados; revisión y validación de producción pendientes.  
**Referencia:** auditoría inicial de 0.32.19-dev y estado maestro del 2026-12-04.

Este documento registra controles observados y trabajo pendiente. No constituye una certificación de seguridad, evaluación legal ni garantía de protección absoluta.

## 1. Principios no negociables

- La ubicación es sensible y su compartición debe ser voluntaria, explícita y revocable.
- No iniciar seguimiento por abrir la app, autenticarse, seleccionar un círculo o mostrar el mapa.
- Aplicar autorización y aislamiento por usuario en el servidor, no confiar únicamente en filtros del cliente.
- Recoger y conservar solo los datos necesarios para la función solicitada.
- No registrar tokens, contraseñas, OTP, coordenadas sensibles ni secretos en logs.
- No versionar archivos `.env`, claves privadas, credenciales Firebase ni configuración privada.
- Documentar retención, eliminación, backup y exportación de datos.

## 2. Controles positivos registrados por la auditoría inicial

La auditoría de 0.32.19 documentó los siguientes controles en el código inspeccionado. Deben revalidarse cuando cambien las rutas o servicios relacionados:

- `sharing_enabled=false` como estado predeterminado.
- Seguimiento sujeto a toggle explícito y permisos.
- Filtrado backend de ubicaciones no compartidas.
- Tickets WebSocket con hash, uso único y expiración corta.
- Bloqueo del secreto JWT predeterminado en entorno de producción.
- Revocación de refresh sessions al cambiar contraseña.
- HMAC para almacenamiento de códigos OTP, con separación por usuario y propósito incorporada en 0.32.19-dev.
- Códigos de invitación de círculos: se entrega el valor aleatorio una sola vez y se almacena únicamente su digest SHA-256; la migración `0008_hash_invite_codes` transforma los códigos existentes.

## 3. Hallazgos y riesgos abiertos

| ID | Riesgo | Estado / acción |
|---|---|---|
| SEC-01 | Rate limiter y LiveHub en memoria no coordinan varias instancias | Mantener single-process hasta adoptar coordinación compartida y probarla. |
| SEC-02 | URL API placeholder y configuración Maps/Firebase incompleta | Bloqueante antes de distribución funcional; validar por entorno y sin secretos en Git. |
| SEC-03 | `allowBackup=true` y datos Room potencialmente sensibles | Revisar reglas Android backup/data extraction y decidir exclusión/cifrado con criterio de privacidad. |
| SEC-04 | Tests SQLite y servicios externos desactivados | Añadir pruebas PostgreSQL, migraciones, Firebase/FCM, SMTP y concurrencia. |
| SEC-05 | Desactivar sharing no necesariamente elimina historial previo; retención reportada de 90 días | Definir y probar política de retención, revocación, eliminación y comunicación al usuario. |
| SEC-06 | SOS es una función sensible y dependiente de red/servicios externos | No declarar crítica para emergencias ni lista para producción sin validación integral y pruebas físicas. |\n| SEC-07 | Los códigos de invitación se almacenaban en texto claro | Corregido en `0008_hash_invite_codes`: hash SHA-256 en reposo; falta validar la migración y el flujo en CI. |

## 4. Autenticación y secretos

- Contraseñas: usar el algoritmo configurado y validar el flujo real con la dependencia oficial; no inferir seguridad por tests que sustituyen temporalmente dependencias.
- OTP: limitar intentos, caducar, consumir una sola vez y comparar de forma constante.
- JWT/refresh: validar expiración, rotación, revocación y almacenamiento seguro en Android.
- Secretos: inyectar por variables de entorno o gestor de secretos; mantener solo valores ficticios en ejemplos.
- Firebase: separar credenciales de desarrollo, staging y producción; no subir service accounts ni `google-services.json` privado.
- Maps/API: usar restricciones y configuración específica por aplicación/entorno.

## 5. Ubicación y consentimiento

Criterios que deben mantenerse:
- Permiso del sistema y consentimiento funcional son controles separados.
- La app debe explicar qué comparte, con quién y cuándo.
- El usuario debe poder pausar/desactivar la compartición.
- La revocación debe impedir nuevas publicaciones autorizadas; el tratamiento del historial debe seguir una política explícita.
- Las respuestas del backend no deben filtrar ubicaciones de usuarios que no comparten.
- Revisar permisos en segundo plano y notificaciones según versión de Android.

## 6. Requisitos para aprobar producción

- [ ] Revisión de secretos y configuración sin placeholders críticos.
- [ ] Política de privacidad, retención, eliminación y backup aprobada.
- [ ] Pruebas de autorización e aislamiento multiusuario.
- [ ] Pruebas PostgreSQL y concurrencia.
- [ ] Validación FCM en staging y tratamiento de fallos. SMTP está fuera del alcance activo y permanece congelado.
- [ ] Revisión de logs, telemetría y exposición de datos.
- [ ] Revisión Android de almacenamiento, backup, permisos y transporte.
- [ ] Pruebas instrumentadas y físicas en dispositivos objetivo.
- [ ] Plan de incidentes, rotación de secretos, backups y recuperación.
- [ ] Revisión final documentada con riesgos residuales aceptados.

## 7. Gestión de vulnerabilidades

Reportar vulnerabilidades de forma responsable y evitar publicar datos personales, tokens, ubicaciones reales o credenciales en issues. Antes de publicar una corrección, evaluar impacto, alcance, mitigación y necesidad de rotar secretos.

## 8. Referencias internas

- [Auditoría técnica 0.32.19](AUDITORIA_TECNICA_0.32.19.md)
- [Arquitectura](ARQUITECTURA.md)
- [Plan de pruebas](PRUEBAS.md)
- [Roadmap](ROADMAP.md)
