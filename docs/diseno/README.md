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

El documento describe un **TPV de mostrador con una sola terminal**. El
2026-10-10 dos decisiones lo sustituyeron en parte, y no se reescribe: se
conserva como registro de lo que se pensó.

| Parte del diseño | Sustituida por |
|---|---|
| Una terminal, venta en mostrador (D2, §4, §7) | [ADR 0002](../adr/0002-core-y-comanderas.md): TPV Core en barra, comanderas, mesas y pases |
| Pago con un PSP y SDK alojado (D3, §8) | [ADR 0003](../adr/0003-cobro-con-tarjeta.md): `CardPaymentPort` con Comercia (DX4000) y SumUp de pruebas |
| Esquema de mostrador (§6) | [Modelo de datos](../modelo-datos.md), sección de hostelería |
| Fases (§15) | [Planificación](../planificacion.md) |

Lo demás (dinero en céntimos, outbox, idempotencia, impresión ESC/POS, fiscal)
sigue vigente. La 6.5 (fiscal) está **a la espera del asesor fiscal**: ver
[Legal](../legal.md) y [Planificación](../planificacion.md).