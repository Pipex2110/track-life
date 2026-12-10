# Documentación de Life Track

**Proyecto:** Life Track  
**Versión de referencia del código:** 0.32.19-dev  
**Estado:** desarrollo; no aprobado para producción.  
**Rama de referencia del árbol importado:** `import/0.32.19-dev-integrated`  \n**Nota:** no está designada como rama canónica de integración; consultar [el flujo de desarrollo](FLUJO_DESARROLLO_VERSIONADO.md) y verificar el mapa de ramas vigente antes de crear PR.

Este directorio es la fuente principal de documentación técnica y operativa. Su objetivo es que una persona desarrolladora o una IA pueda comprender el estado real del proyecto, continuar el trabajo y verificar cada afirmación mediante evidencia.

## Empezar aquí

1. [Estado maestro del proyecto](ESTADO_MAESTRO_PROYECTO_LIFE_TRACK.md) — estado consolidado, decisiones, historial reciente y próximos pasos.
2. [Roadmap](ROADMAP.md) — trabajo pendiente priorizado por riesgo y dependencias.
3. [Arquitectura](ARQUITECTURA.md) — componentes, límites y flujos principales.
4. [Seguridad y privacidad](SEGURIDAD_PRIVACIDAD.md) — controles, riesgos y criterios de aceptación.
5. [Plan y estado de pruebas](PRUEBAS.md) — evidencia de CI, pruebas manuales y puertas de calidad.
6. [Auditoría técnica 0.32.19](AUDITORIA_TECNICA_0.32.19.md) — hallazgos de la auditoría inicial; deben revalidarse al modificar el código.
7. [Historial de entregas 0.32.16–0.32.19](RELEASES_0.32.16-0.32.19.md) — contexto de las entregas previas.

## Flujo de trabajo y versiones

- [Flujo de desarrollo, integración y versionado](FLUJO_DESARROLLO_VERSIONADO.md) — reglas para ramas, PR, pruebas incrementales, hitos, SemVer y puertas de publicación. Estado: propuesta para revisión.

## Áreas documentales

| Área | Ubicación | Responsabilidad |
|---|---|---|
| Estado y planificación | `docs/` | Estado vigente, roadmap, pruebas, arquitectura, seguridad y decisiones. |
| Diseño de producto | [`design/`](../design/README.md) | Principios visuales, UX, recursos aprobados y registro de cambios de diseño. |
| Versiones | [`releases/`](../releases/README.md) | Expediente reproducible de cada versión y su evidencia. |
| Cambios | [`CHANGELOG.md`](../CHANGELOG.md) | Resumen cronológico de cambios visibles y técnicos. |
| Automatización | [GitHub Actions](../.github/workflows/) | Ejecución verificable de validaciones y generación de artefactos. |

## Convenciones documentales

- Documentar cambios importantes en el mismo PR o serie de commits siempre que sea viable.
- Diferenciar claramente **aprobado**, **fallido**, **bloqueado**, **pendiente** y **no verificado**.
- Adjuntar enlaces a commits, ejecuciones CI, reportes y artefactos; no sustituir evidencia por afirmaciones.
- Registrar fecha, versión, rama, commit, alcance, riesgos, pruebas y tareas pendientes.
- No marcar una versión como estable por el simple hecho de compilar o generar un APK.
- No almacenar secretos, credenciales, datos personales ni archivos de configuración privados.
- Mantener los documentos históricos como evidencia; las secciones más recientes del estado maestro prevalecen cuando declaran explícitamente que sustituyen estados anteriores.

## Alcance de esta organización

La estructura se inspira exclusivamente en la claridad de navegación, la separación de documentación y el expediente de versiones observados en repositorios de referencia. No incorpora código, herramientas, plantillas ejecutables ni procesos de implementación de terceros.


## Auditorías de seguridad específicas
- [SEC-13 — Aislamiento local entre cuentas](AUDITORIA_SEC13_AISLAMIENTO_LOCAL.md): inventario Room/DataStore, riesgos de migración legacy y criterios A→B→A.
8. [Auditoría SEC-13 — Aislamiento local](AUDITORIA_SEC13_AISLAMIENTO_LOCAL.md) — hallazgo abierto sobre datos locales compartidos entre cuentas.
9. [ADR SEC-13 — Aislamiento por cuenta](ADR_SEC13_AISLAMIENTO_POR_CUENTA.md) — diseño técnico propuesto, migración legacy y criterios de aceptación; todavía no implementado.


## Preparación de migraciones Room
- [SEC-13A — Esquemas Room](SEC13A_ESQUEMAS_ROOM.md): exportación de esquema v6, puerta CI y criterios para fixtures/migraciones históricas.
