# Funciones

Comportamiento por pantalla: qué hace, qué pasa en los bordes y qué no puede
fallar. Un TPV se juzga por los casos raros, no por el camino feliz.

Todas las operaciones se ejecutan **en el TPV Core**. La comandera solo envía
intenciones y muestra lo que el Core confirma. Ver
[ADR 0002](adr/0002-core-y-comanderas.md).

## Sala y mesas

- Las mesas se agrupan por **zona** (interior, terraza). El gerente da de alta
  zonas y mesas desde Gestión.
- Una mesa está **libre** u **ocupada**. Abrir una mesa crea una cuenta y pide el
  número de comensales (se puede cambiar después).
- Una mesa tiene **una sola cuenta abierta** a la vez.
- **Pedido de barra:** una cuenta sin mesa, para lo que se sirve y se cobra en la
  barra.
- **Mover una cuenta** a otra mesa y **juntar mesas** dejan constancia de quién y
  cuándo.

## Comanda

### Añadir líneas

- Un toque en la carta añade una unidad. Tocar de nuevo **suma otra unidad** si la
  línea aún no se ha enviado; una vez enviada, lo nuevo va en otra línea.
- El precio y el tipo de IVA vienen del producto **en el momento de añadirlo** y
  quedan congelados en la línea.
- Cada línea lleva **pase** (por defecto, el del producto), **notas** libres ("sin
  cebolla", "poco hecho") y, si se gestionan, los alérgenos.
- Cada línea tiene un **UUID generado en la comandera**: reenviar la misma comanda
  por un corte de red no duplica platos.

### Enviar

```
1. El camarero pulsa Enviar en la comandera
2. La comandera manda al Core: cuenta, versión que conoce y líneas nuevas
3. El Core comprueba la versión:
     · si coincide → guarda las líneas, sube la versión y confirma
     · si no → devuelve el estado actual; la comandera lo muestra y reintenta
4. Los pases que salen al enviar se marchan (ver abajo)
5. Todas las comanderas reciben el nuevo estado de la mesa
```

La comandera **no da la comanda por enviada hasta que el Core confirma**.

### Marchar un pase

- Marchar un pase manda sus líneas a imprimir **en su puesto**: la comida a cocina,
  la bebida a barra.
- Qué pases salen solos al enviar y cuáles espera el camarero es configurable
  (decisión abierta 7 de la [planificación](planificacion.md)).
- **El stock se descuenta al marchar**, en la misma transacción que marca las
  líneas como marchadas y crea los trabajos de impresión. Lo que sale a cocina ya
  se ha gastado, se cobre o no.

### Anular una línea

- Una línea **no marchada** se quita sin más.
- Una línea **marchada** no se borra: se anula con motivo y con permiso del rol,
  se imprime la anulación en su puesto y, si procede, se devuelve el stock como
  movimiento de corrección.

## Cobro (solo en el Core)

### Precuenta

Ticket informativo con las líneas y el total, con la leyenda **"NO ES FACTURA"**.
No genera registro fiscal. Su validez está pendiente del asesor (decisión abierta
2).

### Cobrar

```
1. Se elige la cuenta (mesa o pedido de barra) y se pulsa COBRAR
2. Se elige cómo: efectivo, tarjeta o mixto; opcionalmente, dividir la cuenta
3. Efectivo → importe recibido → cambio
   Tarjeta → se guarda el intento → CardPaymentPort.charge() → resultado
4. En una sola transacción de Room:
     · se insertan la venta, sus líneas y sus pagos
     · se cierra la cuenta (o la parte cobrada)
     · se escribe la fila en la outbox
5. Se imprime el ticket y, si hay efectivo, se abre el cajón
6. La mesa queda libre
```

**El paso 4 es una sola transacción.** Una cuenta cerrada sin venta, o una venta
con la cuenta aún abierta, es un descuadre que alguien tiene que corregir a mano.

### Tarjeta

- Antes de llamar al datáfono se guarda el intento en `card_payment_attempts`.
- **No se lanza otro cobro** mientras haya un intento sin resolver para esa cuenta.
- Si el resultado es **desconocido**, se consulta su estado al proveedor antes de
  hacer nada más.
- Si la integración no funciona, se cobra en el datáfono a mano y se registra como
  **tarjeta (manual)**.

Ver [ADR 0003](adr/0003-cobro-con-tarjeta.md).

### Dividir la cuenta

| Modo | Cómo | Qué se registra |
|---|---|---|
| Por platos | Cada comensal paga lo suyo | Una venta por comensal, cada una con su ticket |
| A partes iguales | Entre N; los céntimos que sobran van a la última parte | Una venta con N pagos |
| Pago mixto | Parte en efectivo y parte con tarjeta | Una venta con varios pagos |

La cuenta se cierra cuando no queda nada pendiente. Ver
[modelo de datos](modelo-datos.md).

### Si falla la impresión

La venta **ya está guardada**. El trabajo queda en la cola de impresión y se
reintenta; se puede reimprimir desde el menú de tickets. Un ticket de más es un
problema menor; una venta perdida no se recupera.

### Venta anulada

Solo con el turno abierto y antes del cierre fiscal. Se marca como anulada, **no se
borra**: el histórico tiene que mostrar que existió.

## Impresión por puesto

- Cada producto tiene un **puesto** (cocina, barra) y cada puesto, una impresora
  principal y una de **respaldo**.
- Si la impresora de cocina no responde, el trabajo se reintenta, se avisa en la
  barra y se puede **desviar a la de respaldo**.
- La comanda impresa lleva mesa, comensales, camarero, hora, pase, cantidades y
  notas, en letra grande.

## Empleados y dispositivos

- El gerente da de alta los **empleados**, con rol y PIN.
- Un **dispositivo** nuevo se empareja leyendo un QR en el Core y confirmando con
  el PIN del gerente. Se puede **revocar** en cualquier momento (móvil perdido).
- Cada operación queda asociada al empleado y al dispositivo que la hizo.

## Inventario

- Productos de stock de **cocina y de barra**, con unidad (kg, l, ud.).
- **Escandallos:** qué consume cada plato o bebida.
- Movimientos con motivo (entrada, merma, corrección, consumo por marcha). **Toda
  corrección deja rastro** con empleado y hora.
- **Recuentos** periódicos que comparan lo teórico con lo real.
- Aviso por existencias mínimas.
- Desactivar un producto no lo borra: los tickets antiguos deben seguir
  teniendo sentido.

## Caja

Turno y arqueo (fase 4, entrega 1). Especificación:
[turno y arqueo](superpowers/specs/2026-11-05-fase4-caja-1-turno-arqueo-design.md).
Paso a paso en el [runbook](runbook.md#la-caja-del-dinero-abrir-apuntar-y-cerrar).

- **Un turno por jornada**, que cuenta desde la hora de inicio de jornada (por
  defecto 06:00, hora de Madrid). Un solo turno abierto a la vez: abrir un segundo
  da un error explícito.
- **Sin turno abierto de hoy no se cobra ni se abre el cajón.** Mesas, comandas,
  precuenta y comanderas funcionan igual. Al cobrar sin caja, la tablet ofrece
  abrirla en ese momento. Con un turno sin cerrar de otro día, no se cobra hasta
  que el encargado lo cierre.
- **Abrir** (cualquiera): se comprueba el fondo fijo con **Es correcto** o **No
  coincide** (lo que hay y un motivo obligatorio).
- **Movimientos** con motivo de lista fija (nota obligatoria con «Otro»): las
  entradas no piden PIN, las salidas sí. Abren el cajón. **Abrir el cajón sin
  cobrar** pide PIN del encargado y un **motivo escrito obligatorio**, y queda en
  el turno.
- **Informe X** (PIN del encargado): lo mismo que el Z, con la hora de impresión y
  sin arqueo. No se guarda.
- **Cierre** (PIN del encargado): avisa de las cuentas abiertas, **recuento ciego**
  por billetes y monedas o por total, y después lo esperado, lo contado y **el
  descuadre, que se muestra siempre** («Sobran», «Faltan» o «Cuadra»). Con
  descuadre, motivo obligatorio. Dice cuánto retirar dejando el fondo fijo.
  **Volver** desde el resultado borra el recuento.
- **Lo esperado** = fondo + ventas en efectivo del turno + entradas − salidas.
  **Descuadre** = contado − esperado. Las propinas quedan fuera de la caja.
- **Inalterable:** turno cerrado, recuento y Z no se modifican. El cierre se guarda
  entero en una sola transacción. Z correlativo (Z-0001, Z-0002…).
- **El Z** lleva ventas, IVA, formas de pago, familias, zonas, invitaciones,
  anulaciones, aperturas del cajón sin cobro, entradas y salidas, y el arqueo. Las
  **anulaciones** salen de las cuentas cobradas en el turno y las **invitaciones**
  se valoran al precio actual de la carta. Los cobros «a cuenta» salen en «Por
  forma de pago» pero no tienen columna en la foto del cierre.
- **Tickets › Cierres:** lista de Z con su resumen y **Reimprimir** (COPIA si el
  original ya salió). El Z reimpreso es el guardado, con los datos del bar de
  cuando se cerró.
- Todo queda en el Registro: abrir, movimientos, aperturas del cajón, X, cierre y
  reimpresiones.

## Gestión (solo gerente)

- Datos del negocio (para el ticket).
- Carta, puestos, pases, zonas y mesas.
- Impresoras: IP, puesto y respaldo. **Imprimir de prueba** es la herramienta
  número uno.
- Empleados, roles y dispositivos.
- **Caja**: fondo fijo (en euros) y hora de inicio de la jornada; cada cambio queda en el Registro.
- Las pestañas de Gestión se desplazan hacia los lados cuando no caben en la pantalla.
- Proveedor de cobro con tarjeta (Comercia, SumUp de pruebas o solo manual).
- Estado de la nube y de la cola de sincronización.
- **Nunca** se edita a mano una venta ni un registro fiscal desde aquí.

## Escáner (opcional)

- Antirrebote de 1,5 s por código.
- Código desconocido → aviso con sonido.
- El escaneo **no cobra**: añade a la cuenta como un toque más.

## Estados de hardware

Se muestran en la barra superior del Core, siempre visibles:

| Indicador | Significado | Qué hacer |
|---|---|---|
| Impresora verde | Conectada y responde | Nada |
| Impresora ámbar | No responde, se reintentará | Avisar del retraso |
| Impresora roja | Inaccesible | Desviar a la de respaldo; se reimprime luego |
| Datáfono rojo | Sin conexión | Cobrar en el datáfono a mano |
| Comanderas | Cuántas están conectadas | Si una no está, revisar su Wi-Fi |
| Nube roja | Sin conexión | **El bar sigue vendiendo** |

## La regla que atraviesa toda la aplicación

> **Ninguna operación puede impedir cobrar.** Fallar la impresión, la nube, una
> comandera o el datáfono degrada la información o la comodidad. Nunca el cobro.

Ver [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §7 y §14.
