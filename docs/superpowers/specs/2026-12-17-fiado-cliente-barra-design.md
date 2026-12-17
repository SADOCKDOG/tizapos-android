# Fiado: cliente en la barra, detalle de la deuda e impresión

Fecha: 2026-12-17. Estado: acordado con el titular ese día, sobre la marcha y probando en un móvil. Se apoya en el
[fiado de la fase 4](2026-11-09-fase4-caja-4-fiado-design.md) y sus
[correcciones](2026-11-11-fase4-correcciones-design.md), y en la PR 55 (total pendiente en Gestión y en el Z).

## Problema

- Una cuenta de barra («Pepe», escrito a mano) y un cliente de fiado («Pepe», de la lista) parecen lo mismo y la app no
  los relacionaba: al dejar a deber había que volver a elegirlo, y se podía cargar la deuda a otro.
- Al cobrar una deuda solo se veía el saldo: no de qué era, de cuándo ni quién atendió.
- El cliente no tiene un papel que revisar antes de pagar.

## Qué se hace

### 1. Elegir al cliente en la barra

- «Nueva cuenta de barra» admite escribir un nombre, como siempre, o elegir un cliente de fiado activo. La lista se
  filtra al escribir.
- Una cuenta de barra es de un cliente si se llama igual (sin distinguir mayúsculas y con el recorte a 20 letras). No se
  guarda ningún vínculo: los nombres de cliente no se repiten. Si dos quedan iguales al recortarlos, no se elige ninguno.
- Vale igual si el nombre se escribió a mano o la cuenta se abrió desde una comandera.
- En la barra, esa cuenta pone «Cliente de fiado». Al cobrarla «A cuenta», el cliente sale elegido; se puede cambiar y
  hay que confirmar.

### 2. De qué es la deuda

- «Cobrar fiado», al elegir al cliente: cada deuda sin pagar con fecha y hora, ticket, lugar (mesa o barra), quién
  atendió, quién la apuntó, productos con su importe y lo que queda. Hasta tres a la vista; el resto y los pagos, en
  «Ver todo el historial».
- Vale también para lo fiado antes de esta versión. Una deuda sin venta sale sin productos.
- El nombre de la cuenta de barra no sale: se borra al cobrar, por ser un dato personal.
- Si el detalle no se puede leer, se dice y se puede cobrar igual.

### 3. Impresión

- **Antes de cobrar:** «Imprimir detalle» saca por la impresora de caja el detalle de lo pendiente, por fecha, con el
  total. Lleva «No es factura». No cobra, no abre el cajón y no cambia nada.
- **Al cobrar:** el justificante `P-…` añade qué tickets cubre el pago y cuánto de cada uno. Los justificantes guardados
  antes se reimprimen igual que entonces.

## Reglas

- **Los pagos se descuentan de la deuda más antigua a la más reciente.** Un pago no dice qué ticket salda.
- **Lo que debe cada cliente en una lista solo lo ve el encargado.** Quien pueda cobrar ve la deuda del cliente que ha
  elegido, como hasta ahora.
- El fiado no descuadra la caja: cuenta como venta del día en que se fía y solo entra en el esperado al cobrarlo en
  efectivo.
- **Cobrar una deuda no emite otra factura.** Cada ticket ya la emitió al fiarse.
- Sin cambios en el esquema de la base (sigue en la versión 17), para no chocar con las versiones 18 y 19 de la PR 54.

## Fuera de esta entrega

| Qué | Por qué |
|---|---|
| Factura completa que sustituya a tickets ya emitidos (F3) | Necesita al asesor y la PR 54. Está en la [consulta](../../fiscal/consulta-asesor.md) |
| Cobrar la cuenta de hoy y la deuda en un solo paso | Después de esto: son un ticket y un justificante, dos operaciones |
| Impedir fiar desde las mesas | Sin decidir. Hoy se permite, porque no se puede pasar una mesa a la barra |
| Cambiar «A cuenta» y «Cobrar fiado» por «Dejar a deber» y «Cobrar deuda» | Propuesto, sin decidir |
| Pantallas de la caja en un móvil | Es otro trabajo: ver la lista de descuadres |

## Pruebas

- Automáticas: reconocer al cliente, reparto de los pagos, detalle con mesa, barra y dos camareros, privacidad del
  camarero, fallo al leer el detalle, papel a 33, 42 y 48 columnas y copia de un justificante antiguo.
- En dispositivo (2026-12-17, móvil en horizontal, datos inventados): elegir cliente en la barra, dejar a deber, detalle
  con deudas anteriores y pago parcial. El papel, en la tablet y en la impresora del bar (33 columnas): detalle de 8,00 €
  con tres tickets y justificante de 2,00 € repartido entre dos. Sin probar a mano: entrar como camarero.
