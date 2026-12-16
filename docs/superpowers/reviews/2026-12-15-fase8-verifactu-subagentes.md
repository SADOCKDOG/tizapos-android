# Revisión de fase 8 VERI*FACTU — trabajo de subagentes

Fecha de consolidación: 2026-12-15  
Rama revisada: `codex/fase8-verifactu-implementation`  
Alcance: trabajo de implementación y revisión delegado durante las tareas T5 y T6, más auditorías de persistencia/entrega.

Este documento consolida los resultados comunicados por los subagentes y los contrasta con el estado del worktree. No atribuye como verificación propia las pruebas que un agente no ejecutó. Los informes individuales también señalaron si revisaron solo una parte, si trabajaron sobre un checkout equivocado o si la ejecución falló por el entorno.

## Resultados útiles incorporados

| Área | Trabajo delegado / hallazgo | Resolución observada en la rama | Límite que permanece |
|---|---|---|---|
| Contrato XML y T5 | Se construyó el generador de registros y remisiones AEAT, el validador XSD offline y pruebas para F1/F2, caracteres especiales, desglose, consultas y límites de lote. El análisis detectó discrepancias que requerían no inventar una interpretación para `1150` y el art. 6.1.d). | `AeatXmlBuilder`, `AeatXmlValidator` y las pruebas están en la rama. El comportamiento no resuelto se bloquea conservadoramente y se documenta como decisión fiscal pendiente. | Antes de aceptar el alcance fiscal completo, revisar el tratamiento de `1150`, art. 6.1.d), IVA 0 %, invitaciones/total cero y remisiones por requerimiento. No se debe inferir validez legal solo de superar el XSD. |
| Emisión y persistencia | Una auditoría encontró que el XML guardado debía vincularse a la instantánea, y que la persistencia de un XML no demostraba que existiese un procesador que garantizara guardarlo antes del transporte. | La rama reconstruye el XML esperado desde la instantánea y rechaza diferencias byte a byte; valida asimismo que el QR corresponda a esa instantánea antes de abrir la transacción. Hay pruebas de rechazo sin persistencia parcial. | No existe todavía el `ProcesadorFiscal`/transporte SOAP completo. Por eso aún no está demostrada la secuencia integral persistir solicitud → enviar → persistir respuesta → recuperar tras reinicio. Es trabajo T7–T8. |
| Revisión inicial de T6 | Revisión independiente encontró cobertura insuficiente para coherencia entre QR y factura, aislamiento al reimprimir ventas distintas, UTF-8/zona de silencio y una guarda explícita de `ModoFiscal.ENSAYO`. | El fix round añadió pruebas con QR derivado de cada instantánea, dos ventas reimpresas en secuencia intercalada y verificación UTF-8/zona de silencio. Está reflejado en `0017fe7` y en [el informe T6](2026-12-15-fase8-verifactu-t6.md). | La guarda de `BuildConfig.DEBUG` no demuestra el requisito de modo fiscal. T7 debe asegurar que solo `PRUEBAS` en debug imprima QR y que `ENSAYO` en debug y todas las variantes release no lo hagan. Falta una revisión integral final de T6 contra ese requisito. |
| Endurecimiento del QR | Una revisión detectó que un QR arbitrario podía acompañar a una instantánea válida. Otra revisión posterior comprobó el vínculo QR/instantánea, el rechazo de hosts ajenos y los casos negativos. | `RoomSaleRepository` verifica el QR contra los datos esperados de la instantánea y los tests cubren discrepancias y URLs no admitidas. La revisión final enfocada en este control no comunicó bloqueantes concretos. | Esa revisión enfocada no volvió a ejecutar Gradle ni sustituye la puerta de `ModoFiscal` ni la aceptación end-to-end. |

## Revisiones no concluyentes

- Una auditoría de T8 fue de solo lectura y no encontró el procesador fiscal ni la llamada de transporte en el estado entonces inspeccionado. Su hallazgo sigue siendo pertinente: T7–T8 no están implementadas en la rama.
- Un intento de prueba delegado de persistencia no arrancó Gradle porque el `JAVA_HOME` de ese entorno apuntaba a un JBR incompleto. El código de validación XML se incorporó igualmente; la verificación posterior válida se registra en el informe y resultados del repositorio, no en aquel intento fallido.
- Una revisión se ejecutó por error sobre `C:\Users\yo\repo\LA_TERRAZA`, checkout que no contenía los commits de implementación. Su conclusión de que faltaban clases en ese checkout no es evidencia sobre esta rama y no se considera aprobación ni hallazgo de producto.
- Una tarea delegada terminó con límite del proveedor HTTP 429; no produjo revisión técnica.

## Estado consolidado

1. Los agentes aportaron implementación, análisis de requisitos y revisiones independientes, con resultados desiguales según el alcance descrito.
2. Los hallazgos de coherencia XML/QR y la cobertura específica de reimpresión se abordaron en el código y pruebas de la rama.
3. Las suites completas debug/release declaradas para T6 se registraron en el informe T6; el fix round final ejecutó la suite focal (123 pruebas), no una nueva suite completa.
4. No hay revisión que certifique conformidad fiscal integral ni aceptación de producción.
5. El conjunto de subagentes no implementó T7–T10 ni realizó llamadas externas a AEAT, pruebas físicas de impresión o instalación en dispositivos durante estas tareas.

## Referencias

- [Plan de la entrega 2](../plans/2026-12-11-fase8-fiscal-2-verifactu-directo.md)
- [SPEC aprobada](../specs/2026-12-11-fase8-fiscal-2-verifactu-directo-design.md)
- [Informe T6](2026-12-15-fase8-verifactu-t6.md)
- [Estado de la fase 8](../../planificacion.md#estado-de-la-fase-8)
