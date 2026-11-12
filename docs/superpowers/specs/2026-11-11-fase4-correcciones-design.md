# Fase 4: correcciones tras la revisión y tarjeta manual

Fecha: 2026-11-11. Corrige lo que encontraron las revisiones de las entregas 3 (fichaje) y 4 (fiado) de la
fase 4, hechas después de fusionarlas, y añade el cobro con tarjeta manual. Revisiones en
`.superpowers/sdd/revision-retroactiva-2026-11-11/` (fuera de git).

Nada de esto está instalado en la tablet real: sigue en la entrega 2 (esquema 9).

## 1. Objetivo

- Que saldar una deuda de fiado sea un **cobro**, no una segunda venta.
- Poder apuntar en todos los cobros lo que se paga con tarjeta en el terminal de Comercia, que hoy no
  está integrado.
- Cerrar los fallos importantes del fiado y del fichaje.

## 2. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Saldar fiado | Un **pago en el libro del cliente**, con forma de pago y turno. No crea venta ni lleva IVA (se facturó al fiar) |
| 2 | Papel del pago | **Justificante de pago**, que no es factura ni entra en la serie T |
| 3 | Dónde se salda | En **Gestión › Clientes** (encargado) y en la **Sala** («Cobrar fiado»), con los permisos de cobrar |
| 4 | Tarjeta | **«Tarjeta (manual)»** (`TARJETA_MANUAL`) en todos los cobros: mesas, barra y fiado. `TARJETA` queda para el datáfono integrado (fase 6) |
| 5 | Datos del cliente | El ticket impreso dice «A cuenta: NOMBRE»; la venta, el libro y el Registro guardan solo el **id**. Borrar los datos de un cliente **anonimiza** su ficha |
| 6 | Saldos | El camarero elige cliente **sin ver saldos**; los saldos, solo en Gestión |
| 7 | Esquema | De la versión 11 a la 12, con una migración que no borra nada |
| 8 | Lo ya emitido | Ventas, tickets y Z ya emitidos no cambian |

## 3. Tarjeta (manual)

- En la pantalla de cobro, junto a **Efectivo** y **A cuenta**, el botón **Tarjeta (manual)**. Se usa después
  de cobrar en el terminal, con el comprobante en la mano.
- No abre el cajón, no pide entregado ni cambio. Mismos permisos que cobrar (interruptor «Los camareros pueden
  cobrar» y PIN del encargado si está apagado) y exige la caja abierta.
- El ticket dice «Pagado con tarjeta».
- En el X y el Z, línea **«Tarjeta (manual)»** en «Por forma de pago»; no cuenta en el esperado del cajón.
  Al cerrar se compara a mano con el cierre del terminal de Comercia.
- La forma de pago «Tarjeta» (sin «manual») no se ofrece en ninguna pantalla hasta la fase 6.

## 4. Fiado: saldar

- **Desde Gestión › Clientes** (encargado) o desde la **Sala › Cobrar fiado** (cualquiera que pueda cobrar):
  se elige el cliente, se ve **su** saldo, se escribe el importe (no mayor que el saldo) y la forma de pago:
  **Efectivo** (pide entregado, calcula el cambio y abre el cajón) o **Tarjeta (manual)**.
- Se guarda en una transacción: el **pago** en el libro del cliente, con forma de pago, turno, quién y
  cuándo, y su apunte en el Registro. No se crea ninguna venta.
- Se imprime en la impresora de caja un **justificante de pago**: datos del bar, «Justificante de pago (no es
  factura)», número correlativo propio (`P-000001`…), fecha, cliente, importe, forma de pago, saldo
  pendiente y quién cobró. Se puede reimprimir desde la ficha del cliente.
- **Turno:** el pago entra en el turno abierto de hoy. Sin caja abierta, se pide abrirla, como al cobrar.
- **X y Z:** bloque **«Cobros de fiado»** con número e importe por forma de pago. El efectivo **suma al
  esperado** del cajón; la tarjeta manual, no. No suman en «Ventas» ni en el IVA.
- Las ventas «a cuenta» siguen igual: se facturan al fiar, con su IVA, y salen en «Por forma de pago» como
  «A cuenta», fuera del esperado.

## 5. Fiado: otras correcciones

- **Ticket «a cuenta»:** la venta guarda el id del cliente; el ticket impreso y sus copias ponen
  «A cuenta: NOMBRE» con el nombre de la ficha **en el momento de imprimir el original**, guardado en el
  trabajo de impresión para que la copia salga igual.
- **Saldos en el cobro:** el diálogo de «A cuenta» de la Sala muestra solo los nombres de los clientes activos.
- **Lectura del libro:** el saldo se calcula sin depender del orden por hora; un libro incoherente no cierra
  la app: se muestra el aviso «Saldo por revisar» y se deja el cliente sin fiar hasta que el encargado lo
  revise.
- **Registro y permisos:** dar de baja, recuperar, renombrar y anonimizar un cliente exigen al encargado y
  quedan en el Registro (por id).
- **Anonimizar** (Gestión › Clientes › ficha): con saldo 0, cambia el nombre y el apodo por «Cliente NNNN»;
  el libro y los justificantes siguen cuadrando. Con saldo pendiente, no se deja.
- **Pruebas:** la transacción de las pruebas deshace de verdad; repositorio Room del libro; ticket leído de la
  base; efecto de fiar y saldar en el X y el Z; interruptor de cobrar apagado y PIN equivocado.

## 6. Fichaje: correcciones

- **Papel:** el total de cada empleado dice «Total NOMBRE»; la cabecera dice «Empleado» o «Todos». Un anulado
  sale «Anulado»; un tramo con aviso de reloj, «Reloj dudoso». Totales en horas y minutos («7 h 30 min»).
- **Registro:** «Fichajes exportados» muestra el formato (CSV o papel), las fechas y el fichero.
- **Doble pulsación:** Imprimir y Guardar CSV se bloquean mientras trabajan. El fichero se guarda fuera de la
  transacción de la base.
- **Documentación:** «jornada de negocio en curso» en lugar de «día de la migración»; estado de la fase 4
  coherente en `planificacion.md`; el runbook explica sacar el CSV por cable.

## 7. Datos

Esquema de la versión 11 a la 12, sin borrar nada:
- Libro del cliente: columnas de **forma de pago**, **turno** y **número de justificante** en los pagos.
- Ventas: **id del cliente** en las ventas «a cuenta».
- Trabajo de impresión: nombre del cliente impreso en el original, para las copias.
- Ajuste o secuencia para el número de justificante.

La fase 5 (inventario, rama `feat/inventario`) pasa a la versión 13 al rehacerse sobre esta.

## 8. Casos raros

| Caso | Qué pasa |
|---|---|
| Saldar más que el saldo | No se deja; se dice el saldo |
| Saldar sin caja abierta | Se pide abrirla, como al cobrar |
| Caja de otra jornada sin cerrar | No se salda hasta cerrarla, como al cobrar |
| Impresora caída | El pago ya está guardado; el justificante se reimprime desde la ficha |
| Cliente dado de baja con saldo | Puede saldar; no puede fiar |
| Anonimizar con saldo | No se deja |
| Ventas de liquidación hechas antes (solo caja de pruebas) | Se quedan como están |

## 9. Pruebas

### 9.1 Automáticas

Las de §5 y además: tarjeta manual en mesa, barra y fiado (sin cajón, en su línea del X y el Z, fuera del
esperado); saldar en efectivo y en tarjeta (sin venta nueva, justificante correlativo, esperado del cajón);
migración 11 → 12 sobre una base con fiado; papel de fichajes; Registro de exportaciones.

### 9.2 En el bar

Con la caja de pruebas y su impresora. **Imprime y abre el cajón**: se avisa antes.

| # | Prueba |
|---|---|
| 1 | Cobrar una mesa con tarjeta manual: sin cajón; ticket «Pagado con tarjeta» |
| 2 | Fiar una mesa: ticket «A cuenta: NOMBRE»; el camarero no ve saldos |
| 3 | Saldar en efectivo desde la Sala: justificante `P-…`, cajón, sin venta nueva |
| 4 | Saldar con tarjeta manual desde Gestión |
| 5 | Informe X: «Tarjeta (manual)», «A cuenta» y «Cobros de fiado»; esperado correcto |
| 6 | Exportar fichajes en papel con «Todos»: totales por empleado |
| 7 | Instalar encima de una caja con esquema 9 (como la real) y con esquema 11 |

## 10. Documentación

`runbook.md` (tarjeta manual, saldar, justificantes, anonimizar), `funciones.md`, `modelo-datos.md`
(esquema 12), `planificacion.md`. La plantilla de los planes vuelve a pedir el pie de commit
`Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
