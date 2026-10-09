# Documento de diseño

## Qué hay aquí

| Fichero | Qué contiene |
|---|---|
| [2026-10-09-terraza-tpv-design.md](2026-10-09-terraza-tpv-design.md) | El documento de diseño completo: análisis del prototipo heredado, flujos detallados y diagramas |

## Por qué este directorio

El diseño se escribió antes de la primera línea de código, y conviene que siga
disponible tal cual. Es el documento del que salen las decisiones, no un
resumen de ellas: cuando alguien pregunte *por qué* el sistema es así, la
respuesta está aquí con el contexto completo, no solo con la conclusión.

Los documentos de `docs/` sí se reescriben: explican **cómo está** el sistema
hoy y se actualizan con el código. Este directorio guarda **por qué se decidió**
lo que se decidió.

## Cómo leerlo por secciones

| Si te interesa… | Ve a |
|---|---|
| Qué estaba mal en el prototipo | §3 |
| Los flujos de venta, cobro y sincronización | §7 |
| Los diagramas de secuencia | §7, §14 |
| El esquema de datos | §6 |
| El despliegue continuo y las alertas | §12 |
| El plan de fases | §15 |
| Los riesgos | §16 |
| Las decisiones que están sin cerrar | §17 |

## Estado

Las secciones 1 a 14 describen el diseño que se está construyendo. La 6.5
(fiscal) y la 8 (pago con tarjeta) están **a la espera de una decisión externa**
— un asesor fiscal y un contrato con un proveedor. No están cerradas porque no
se pueden cerrar: ver [Legal](../legal.md) y [Planificación](../planificacion.md).