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
  número de comensales, que después no se cambia.
- Una mesa tiene **una sola cuenta abierta** a la vez.
- **Pedido de barra:** una cuenta sin mesa, para lo que se sirve y se cobra en la
  barra.
- **Sin hacer:** mover una cuenta a otra mesa y juntar mesas.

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
2. La comandera manda al Core: cuenta y líneas nuevas
3. El Core comprueba que la cuenta sigue abierta y que todo se puede pedir:
     · si es así → guarda las líneas (las que ya tenía se saltan) y confirma
     · si no → no guarda ninguna y dice por qué; el pedido sigue en el móvil
4. Los pases que salen al enviar se marchan (ver abajo)
5. Todas las comanderas reciben el nuevo estado de la mesa
```

Las demás órdenes (marchar, servir, anular, invitar, precuenta) sí llevan la versión de la
cuenta: si ha cambiado desde otro sitio, no se hacen y hay que repetirlas.

La comandera **no da la comanda por enviada hasta que el Core confirma**.

### Marchar un pase

- Al enviar, cada puesto imprime todo lo suyo: la comida a cocina, la bebida a barra. Lo de los
  pases que no salen solos va marcado «EN ESPERA». En una cuenta de barra, lo de un puesto que no avisa de
  los pedidos de barra no imprime comanda: queda servido al enviar.
- Marchar un pase imprime en su puesto otro papel, «MARCHA», con sus líneas.
- Qué pases salen solos al enviar y cuáles espera el camarero se elige en
  **Gestión › Carta › Más › Pases**.
- **El stock no se descuenta al marchar.** Se descuenta **al cobrar**, en la misma
  transacción que la venta (fase 5, entrega 2; ver [Inventario](#inventario)). Lo
  anulado no descuenta al cobrar: si se gastó, es una merma.

### Anular una línea

- Una línea **sin enviar** la quita cualquiera, sin PIN.
- Una línea **enviada**, aunque siga en espera, no se borra: se anula con motivo y con permiso
  del rol, se imprime la anulación en su puesto (si aún no se había servido) y, si lo anulado se gastó y el formato tiene
  escandallo, se apunta sola una **merma** (fase 5, entrega 3; ver [Inventario](#inventario)).

## Cobro (solo en el Core)

### Precuenta

Ticket informativo con las líneas y el total, con la leyenda **"NO ES FACTURA"**.
No genera registro fiscal. Su validez está pendiente del asesor (decisión abierta
2).

### Cobrar

```
1. Se elige la cuenta (mesa o pedido de barra) y se pulsa COBRAR
2. Se elige cómo: Efectivo, A cuenta o Tarjeta (manual), siempre por el total
3. Efectivo → importe recibido → cambio
   Tarjeta (manual) → se cobra antes en el terminal y se escribe el nº de operación del recibo (o «Sin recibo»)
   Tarjeta (integrada, con un datáfono activado) → CardPaymentPort.charge(), ver [Tarjeta integrada](#tarjeta-integrada)
4. En una sola transacción de Room:
     · se insertan la venta, sus líneas y su pago
     · se cierra la cuenta
     · se escribe la fila en la outbox
5. Se imprime el ticket y, si hay efectivo, se abre el cajón (la tarjeta manual no lo abre)
6. La mesa queda libre
```

**El paso 4 es una sola transacción.** Una cuenta cerrada sin venta, o una venta
con la cuenta aún abierta, es un descuadre que alguien tiene que corregir a mano.

### Cobrar «a cuenta» (fiado)

- En el cobro de la cuenta (mesa o barra), **A cuenta** es un método más junto a
  Efectivo y Tarjeta (manual). Antes de confirmar hay que **elegir el cliente** de la
  lista de clientes activos de Gestión, **solo con nombre y apodo: el camarero no ve
  saldos**; uno con «Saldo por revisar» sale desactivado. Si no está, **Crear cliente** lo da
  de alta ahí mismo (un camarero, con el PIN del encargado).
- Al confirmar, en **una sola transacción**: se inserta la venta con el método
  «A cuenta» (con su número de la serie `T` y su fila en la outbox, como el resto),
  se cierra la cuenta de mesa, se crea el movimiento **ALTA** de la deuda del
  cliente (la venta guarda el **id** del cliente) y se hace cola el ticket. Si algo
  falla, no queda venta sin cuenta cerrada ni número gastado.
- El ticket lleva la línea **«A cuenta: NOMBRE»** (el nombre de la ficha al cobrar,
  guardado en el trabajo de impresión para que las copias salgan igual) y **no** lleva
  «Entregado» ni «Cambio». **No abre el cajón**. En el Registro solo va el id.
- Necesita **turno abierto** y el permiso **COBRAR** (con el PIN del encargado si
  el camarero no lo tiene, igual que en efectivo).
- **Gestión › Clientes** (solo el encargado): alta con nombre y, opcionalmente, un
  apodo; baja lógica que no borra nada (un cliente de baja no puede recibir cobros
  «a cuenta» nuevos, pero sí saldar su saldo y consultar su historial); recuperar,
  cambiar el nombre y anonimizar; la lista con el saldo y el último movimiento de
  cada uno, y la ficha con el saldo y la lista de movimientos (fecha, tipo, importe,
  número de justificante y empleado). El alta, la baja, recuperar, renombrar y
  anonimizar exigen al encargado y quedan en el Registro, solo con el id.
- **Anonimizar** (ficha, con confirmación): exige **saldo 0**; el nombre pasa a
  «Cliente NNNN» y el apodo se borra, y también se limpian el nombre y el apodo de las
  altas antiguas del Registro. Es la **única escritura permitida sobre el Registro**,
  confirmada por el usuario. Las copias ya impresas o encoladas conservan el nombre.
- **«Saldo por revisar»:** si el libro de un cliente no cuadra (pagos mayores que las
  deudas), la app no se cae: lo avisa y **no se le puede fiar ni saldar** hasta
  revisarlo.
- **Saldar el saldo** es un **cobro con justificante, no una venta**: se guarda un
  movimiento **PAGO** en el libro del cliente con su **forma de pago** (**Efectivo** o
  **Tarjeta (manual)**), el **turno** abierto de hoy, quién y cuándo, y un número de
  **justificante `P-000001`**, propio y correlativo. **No crea venta**, no lleva IVA (se
  facturó al fiar) y no entra en la serie T ni en la cola fiscal. Se hace desde
  **Cobrar fiado** en la Sala (cualquiera que pueda cobrar; la lista solo enseña saldos al encargado y,
  al elegir cliente, se ve el suyo) y desde la ficha en Gestión › Clientes. Importe
  con atajo **«Todo»** y parciales; con efectivo pide el entregado, calcula el cambio y
  abre el cajón; con tarjeta manual no. Pide la caja abierta de hoy (ofrece abrirla).
- El **justificante** sale en la impresora de caja («Justificante de pago (no es
  factura)», con número, cliente, importe, forma, saldo pendiente y quién cobró). Se
  **reimprime desde la ficha** como COPIA igual que el original.
- Un pago **mayor que el saldo se rechaza** (no se regala ni genera saldo a favor); un
  saldo **negativo no puede existir**. Al saldar todo, el saldo queda a cero y el
  cliente deja de listar como deudor.
- En el cierre, «A cuenta» **no suma** en efectivo ni en tarjeta; sale en el Z en
  «Por forma de pago». Los **cobros de fiado** salen en su bloque **«Cobros de fiado»**
  (solo si los hay), con número e importe por forma; su **efectivo suma al esperado**
  del cajón y no suman en «Ventas» ni en el IVA.
- Todo queda en el Registro: el alta del cliente, cada cobro «a cuenta» (con
  ticket, cuenta y cliente) y cada pago del saldo (con su justificante). Solo van
  ids: el nombre del cliente está en la ficha y en el papel.

### Tarjeta (manual)

- Sin un datáfono conectado, se cobra en el terminal
  y después se apunta en el TPV con **Tarjeta (manual)** (`TARJETA_MANUAL`), en mesas,
  barra y fiado. La «Tarjeta» sin «manual» solo sale con un datáfono activado en
  [Gestión › Tarjeta](#gestión--tarjeta-0100) (ver [Tarjeta integrada](#tarjeta-integrada)).
- **No abre el cajón** y no pide entregado ni cambio.
- **Número de operación** (fase 6, entrega 1): al cobrar (y al saldar un fiado) sale el campo
  **«Nº de operación del recibo»** (solo dígitos, de 1 a 20, sin espacios; debajo pone «Solo números, hasta 20 cifras») con **Sin recibo**,
  **Cancelar** y **Cobrar**. Ya no sale «¿Cobrado en el terminal de tarjeta?». El PIN del encargado, si
  hace falta, se pide después. Al saldar, cambiar el importe o la forma de pago olvida el número.
- El ticket dice «Pagado con tarjeta · Op. 123456» (la copia enseña el número vigente); el justificante
  de fiado lleva «Op. 123456» congelado al saldar. Se guarda en `card_op_refs`, solo con inserciones, en
  la misma transacción que el cobro (ver [modelo de datos](modelo-datos.md#tarjeta-manual-números-de-operación-versión-16-de-la-base)).
- Mismos permisos que cobrar (interruptor «Los camareros pueden cobrar» y PIN del
  encargado si está apagado) y exige la **caja abierta de la jornada**. Queda en el
  Registro como «Cobro con tarjeta (manual)», con el número o «sin recibo».
- En el X y el Z sale en su **propia línea** de «Por forma de pago», **fuera del
  esperado** del cajón, y al cerrar se compara con el cierre del terminal. Si hay cobros sin número,
  el X y el Z añaden «Sin nº de operación: N».
- **Cobros con tarjeta del turno:** paso nuevo de «Cerrar caja», después del aviso de cuentas abiertas y
  antes del recuento, solo si hubo cobros con tarjeta manual. Enseña «N cobros · total» para compararlo
  con el cierre del terminal, los **«Sin recibo»** primero con **Añadir nº** (solo para quien puede
  cobrar sin PIN; un número ya puesto no se cambia; queda en el Registro como «Nº de operación
  añadido») y después los «Con número». **Seguir al recuento** no exige completar nada.

### Gestión › Tarjeta (0.10.0)

El asistente que deja listo el cobro con tarjeta. Solo el encargado. Plan:
[0.10.0](superpowers/plans/2026-12-30-tizapos-0100-datafono.md).

| Forma | Qué hace |
|---|---|
| **Datáfono o móvil aparte** | La de siempre: explica los pasos de «Tarjeta (manual)» |
| **Datáfono conectado (Comercia)** | Dirección → certificado → clave → probar y activar. Al activarlo sale «Tarjeta» al cobrar |
| **Cobrar en el móvil con TizaPOS** | Dice si el aparato cumple (NFC, Android 9, 64 bits) y da la huella de firma. **No cobra** |

- **Nada cambia hasta «Activar».** Salir o volver atrás deja lo que había.
- **«Hacer cobro de prueba»**: 1,00 € en las pantallas de prueba del datáfono. Ni mueve dinero ni crea una venta.
- **«Usar el datáfono simulado»** solo sale en el bar de ejemplo y en la app de pruebas. Enseña la ventana «Datáfono simulado», con
  «Aprobar», «Denegar», «Cancelar en el datáfono» y «Cortar la conexión».
- **«Probar la conexión»** dice si el datáfono activado sigue contestando.
- Con un cobro con tarjeta **sin resolver no se puede cambiar** de datáfono; sí corregir la dirección o la clave del mismo. El cambio de forma queda en el Registro, sin dirección ni clave.
- La configuración es de la tablet: no viaja en las copias de seguridad y hay que ponerla otra vez al cambiar de tablet.

La conexión con Comercia está sin probar con un datáfono real. Decisiones: [ADR 0003](adr/0003-cobro-con-tarjeta.md).

### Tarjeta integrada

Fase 6, entrega 2 ([especificación](superpowers/specs/2026-11-23-fase6-tarjeta-2-cobro-integrado-design.md)).
Con el datáfono activado en Gestión › Tarjeta o, solo en la app de pruebas, contra el lector virtual Solo del sandbox de
SumUp: la release no lleva ese adaptador ni sus claves.

- **«Tarjeta»** sale junto a «Tarjeta (manual)» solo si hay un datáfono activado (o, en la app de pruebas, las tres claves
  `sumup.*`).
  Solo cobra **cuentas** (mesa o barra) en la tablet; saldar fiados y los móviles siguen como hoy.
- Misma regla de permisos que cobrar (PIN del encargado antes de llamar) y caja abierta de hoy. Se **guarda el
  intento antes de llamar** al datáfono. Pantalla de espera: «Tarjeta · <importe>», «Esperando al
  datáfono…», «Pide al cliente que pase la tarjeta» y **Cancelar** (solo vale antes de pasar la tarjeta).
- **Aprobado:** la cuenta se cierra sola, con venta `TARJETA` y ticket «Pagado con tarjeta · Op. <código>», sin
  abrir el cajón. Si el datáfono no llega a pedir la tarjeta (apagado, clave mala…), sale el diálogo
  **«El cobro no ha empezado»**, con la causa. **Denegado** («Tarjeta denegada», con el motivo si lo hay) y **cancelado** («Cobro
  cancelado»): la cuenta sigue abierta.
- **Los avisos se quedan a la vista** (0.11.0), junto al total, sin tapar los botones. «Tarjeta denegada» y «Cobro cancelado» en el
  datáfono dicen «La cuenta sigue sin cobrar.» y se quitan con **«Cerrar aviso»**, al empezar otro cobro con tarjeta, al cobrar o
  anular la cuenta o al abrir otra. Añadir algo a la cuenta no los quita. Si se canceló con «Cancelar» en la tablet, solo sale un
  aviso breve.
- **«Cobro con tarjeta sin venta»** se queda con el importe, el nº de operación y la cuenta hasta tocar **«Ya lo he revisado»**. No lo
  quitan otro cobro ni otra cuenta. Si hay varios, salen todos. Si Android cierra la app se pierde de la pantalla, pero sigue en el
  Registro y en el cierre.
- **Cuenta bloqueada** mientras el cobro está en curso o sin aclarar («Hay un cobro con tarjeta en curso en
  esta cuenta»), también para los móviles, sin cambiar el protocolo. El cobro corre en el Core: salir de la
  pantalla no lo corta.
- **Desconocido:** «No sabemos si se ha cobrado.», «Comprobando con el datáfono…», con **Comprobar ahora** y
  **Resolver a mano**. Consulta sola cada 10 s con la pantalla abierta y al arrancar la app. Cada llamada
  tiene un tiempo máximo de 15 s y la espera del cobro llega a 150 s con Comercia y a unos 90 s con SumUp. Si SumUp pierde la respuesta del cobro, solo
  queda resolver a mano (no admite referencia propia).
- **Resolver a mano** (permiso `RESOLVER_COBRO_TARJETA`: encargado sí, camarero con PIN): «Mira el datáfono:
  ¿se cobró este importe?» → **«Sí se cobró»** (pide el número del recibo o «Sin recibo» y cierra la cuenta)
  o **«No se cobró»** (la cuenta queda libre). Solo cuando el datáfono **ya no espera** ese cobro: mientras
  espera, el cliente aún puede pasar la tarjeta y sale «El datáfono aún está esperando este cobro». Con Comercia, «No se
  cobró» no se acepta hasta **3 minutos** después de empezar, y antes se pregunta otra vez al datáfono. Un cobro
  en curso que se quedó colgado (ya no espera) se ve como desconocido, con «Comprobar ahora» y «Resolver a
  mano». «Sí se cobró» vale con la caja abierta aunque sea de otro día (la venta va a esa caja, como el
  aprobado del datáfono), para poder cerrarla.
- **Aprobado tardío:** si el datáfono aprueba un cobro que ya se resolvió a mano como «No se cobró», no se
  crea venta ni cambia el intento, pero queda «Cobro con tarjeta sin venta» en el Registro (motivo «resuelto a
  mano como no cobrado», importe y «Op. <código>») y en el aviso del cierre, para devolverlo en el datáfono.
- **Cerrar caja:** el primer paso bloquea con «Hay un cobro con tarjeta sin resolver en la mesa <X>» y
  «Resolver a mano» ahí mismo; el que aún espera al datáfono enseña «Esperando al datáfono…» sin botón (sigue
  bloqueando) y la lista se vuelve a leer sola. Un error al resolver sale en el propio paso. El paso «Cobros con
  tarjeta del turno» incluye los cobros `TARJETA` (los resueltos a mano «Sin recibo» se completan con «Añadir
  nº») y avisa de «Cobro con tarjeta sin venta: revisa y devuelve en el datáfono» sin bloquear.
- Sin datos de tarjeta en ningún sitio. Tabla `card_payment_attempts`
  ([modelo de datos](modelo-datos.md#cobro-con-tarjeta-integrado-intentos-de-cobro-versión-17-de-la-base)).

### Dividir la cuenta (sin hacer)

La app **no divide cuentas** ni admite dos formas de pago en el mismo cobro: cada cuenta se
cobra entera, de una vez y de una sola forma. La idea, sin fecha, es dividir por platos, a partes
iguales o con pago mixto.

### Si falla la impresión

La venta **ya está guardada**. El trabajo queda en la cola de impresión y se
reintenta; se puede reimprimir desde el menú de tickets. Un ticket de más es un
problema menor; una venta perdida no se recupera.

### Anular una venta (sin hacer)

Una venta ya cobrada **no se puede anular ni devolver** desde la app. Se anulan líneas y cuentas
antes de cobrar. La rectificación llegará con la fase fiscal.

## Impresión por puesto

- Cada producto tiene un **puesto** (cocina, barra) y cada puesto, una impresora
  principal y una de **respaldo**.
- Si la impresora de cocina no responde, el trabajo se reintenta, se avisa en la
  barra y las comandas **salen solas por la de respaldo**, si el puesto la tiene.
- La comanda impresa lleva mesa, comensales, camarero, hora, pase, cantidades y
  notas, en letra grande.

## Empleados y dispositivos

- El gerente da de alta los **empleados**, con rol y PIN.
- Un **dispositivo** nuevo se empareja leyendo un QR en el Core, en Gestión › Dispositivos, y el
  encargado lo **acepta** allí. Se puede **revocar** en cualquier momento (móvil perdido).
- Cada operación queda asociada al empleado y al dispositivo que la hizo.

## Roles y permisos

Fase 4, entrega 2. Especificación:
[roles y permisos](superpowers/specs/2026-11-06-fase4-caja-2-roles-permisos-design.md).
Paso a paso en el [runbook](runbook.md#quién-usa-la-tablet-identificarse-permisos-y-ventas-por-camarero).

- **La tablet se usa identificado.** Al arrancar y tras el tiempo sin uso sale «¿Quién eres?»
  (empleados en activo y teclado del PIN). El encargado entra con el PIN de Gestión ›
  Permisos; los camareros, con el de su ficha. Arriba, en la Sala, se ve quién está y se
  puede **Cambiar de persona**. Los fallos de PIN usan el mismo bloqueo que el móvil.
- **Cierre por inactividad:** 2, 5, 10, 15 o 30 minutos (por defecto 10), desde el último
  toque. Un cobro o un diálogo abierto no caduca mientras se usa; si se abandona todo el
  tiempo, el siguiente toque cierra la sesión y vuelve a pedir «¿Quién eres?». Con Gestión
  abierta también se cierra (desde la 0.6.0).
- **Cada acción se firma con quien la hace:** abrir mesas y cuentas de barra, pedir, enviar,
  marchar, servir, anular, invitar, cobrar, la caja, el cajón y los informes. Queda en la
  venta, la cuenta, las líneas y el Registro, y con PIN del encargado, también quién autorizó.
- **Un solo encargado** (ficha fija). Varios encargados queda fuera.
- **Permisos fijos por rol** con dos interruptores en Gestión › Permisos:

  | Acción | Camarero | Encargado |
  |---|---|---|
  | Abrir mesa o barra; pedir, enviar, marchar, servir; precuenta | Sí | Sí |
  | Quitar una línea sin enviar | Sí | Sí |
  | Anular lo enviado, invitar, anular una cuenta con algo enviado | Con PIN del encargado | Sí |
  | Anular una cuenta sin nada enviado | Sí | Sí |
  | Cobrar en la tablet | Interruptor (por defecto sí) | Sí |
  | Abrir la caja y apuntar entradas | Sí | Sí |
  | Salidas de dinero | Con PIN del encargado | Sí |
  | Abrir el cajón sin cobrar | Interruptor (por defecto sí), con motivo | Sí, con motivo |
  | Informe X, cerrar la caja, reimprimir un Z | No | Sí |
  | Ver tickets del día y reimprimir un ticket | Sí | Sí |
  | Marcar agotado | Interruptor existente | Sí |
  | Entrar en Gestión | No | Sí |
  | Ventas por camarero | No | Sí |

- **Con un interruptor apagado** el camarero hace esa acción con el PIN del encargado en ese
  momento. Lo marcado «No» no se le ofrece. Un cobro con ese PIN deja en el Registro
  «Cobro con PIN del encargado».
- **Motivos del cajón sin cobrar** (lista fija): «Dar cambio», «Error en un cobro» y «Otro»
  (con nota obligatoria).
- **Las órdenes del móvil** siguen las mismas reglas. Las comanderas no cambian.
- **Ventas por camarero:** cuentan para quien abrió la mesa o la cuenta de barra, también las
  que el móvil abrió antes de esta versión; las del camarero genérico de la tablet (anteriores
  a esta versión), las que no tienen autor y las que ya no existen, para el encargado; solo las
  ventas completadas. El X y el Z llevan
  el bloque «Por camarero» y el Z guarda los nombres al cerrarse. Gestión › Ventas por camarero
  (solo encargado) las suma por día o por rango de jornadas.
- Quien se da de baja con la sesión abierta la pierde en la tablet y en el móvil.

## Fichaje

Fase 4, entrega 3. Especificación:
[fichaje](superpowers/specs/2026-11-08-fase4-caja-3-fichaje-design.md).
Paso a paso en el [runbook](runbook.md#fichaje-entrar-salir-y-corregir).

- **Botón Fichar en la tablet**, con nombre y PIN de la ficha: en «¿Quién eres?» y en la Sala (**PACO ▾ › Fichar**). El encargado no ficha. Fichar no abre la sesión de la tablet.
- **Varias entradas y salidas por jornada**; un tramo es de la jornada de negocio de su entrada (hora de inicio de jornada, 06:00 por defecto). Fichar dos veces seguidas: la segunda es la salida.
- **Salida olvidada:** queda «Sin salida»; al fichar la entrada siguiente avisa «Tu salida del 07/11 quedó sin fichar: díselo al encargado». Al entrar sin tramo abierto, aviso «No has fichado la entrada» con **Fichar ahora** y **Seguir sin fichar**, sin bloquear.
- **Vigencia de temporales** en la ficha (**Desde** por defecto hoy, **Hasta** vacío = indefinido), con alta rápida («Indefinido», «Solo hoy», «Fin de semana»). Fuera de ella no sale en listas, ni ficha, y pierde la sesión.
- **Gestión › Fichajes** (solo el encargado): empleado y día o rango, tramos con duración y total del día, marcas «Corregido», «Añadido», «Anulado», historial al tocar un corregido.
- **Corregir, anular y añadir** con motivo de lista fija («Olvidó fichar», «Fichó a otra hora», «Fichaje por error», «Otro» con nota obligatoria), sin solapes, sin horas futuras y salida posterior. Nada se borra: corrección es una versión nueva y la anterior queda sustituida.
- **Exportar**: imprimir en la impresora de caja (por empleado y jornada, tramos, total del día, total por empleado y del periodo, y marcas, con las duraciones en horas y minutos) y guardar CSV en Descargas (`fichajes_2026-11.csv` o `fichajes_2026-11-01_2026-11-30.csv`, `;`, UTF-8 con BOM). Los botones se bloquean mientras trabajan. Cada exportación va al Registro con el formato, las fechas y el fichero.
- Todo al Registro: fichar, corregir, anular, añadir, cambiar vigencia y exportar.

## Inventario

Fase 5. Se hace por entregas: la 1 son los productos de stock y el libro de movimientos, la 2 los
escandallos, la 3 las mermas y los recuentos, la 4 añade avisos y agotado, y la 5 carga los géneros de una vez. Después, la fase 1a de la revisión de carta e
inventario (versión 0.4.0) clasifica el stock (ver [más abajo](#clasificación-del-stock-versión-040)) y la fase 1b (versión
0.5.0) exige la referencia en la carta (ver [Carta íntegra](#carta-íntegra-versión-050)). La fase 2
(versión 0.6.0) calcula el coste real (ver [Coste real](#coste-real-versión-060)) y la fase 3 (versión 0.7.0) añade las
[elaboraciones propias](#elaboraciones-propias-versión-070). Cómo se usa:
[runbook](runbook.md#inventario-productos-de-stock-y-sus-movimientos).

**Entrega 1, productos de stock (hecha)**

- **Gestión › Stock** (solo el encargado): lista con buscador, «Ocultar los de baja», existencias,
  coste por unidad, valor y marca «Bajo mínimos» o «De baja», y el valor del almacén al pie.
- Productos de stock con unidad **ud**, **kg** o **L**; cantidades en milésimas (hasta tres
  decimales; en ud, enteras).
- **Las existencias son la suma de un libro** que solo admite inserciones: existencia inicial,
  entrada de mercancía y corrección (con motivo «Error al apuntar» u «Otro» con nota).
  **Toda corrección deja rastro** con empleado y hora, y todo va al Registro.
- El coste del producto es el medio de lo que hay (desde la 0.6.0; antes, el de la última entrada: ver
  [Coste real](#coste-real-versión-060)); una entrada con coste 0 avisa antes de guardar.
- Mínimo opcional: marca «Bajo mínimos». Las existencias negativas salen en rojo y no bloquean.
- Dar de baja no borra el producto; un producto de baja no admite movimientos ni cambios, y se
  puede recuperar.

**Entrega 2, escandallos (hecha)**

Especificación: [escandallos](superpowers/specs/2026-11-15-fase5-inventario-2-escandallos-design.md).
Paso a paso en el [runbook](runbook.md#referencias-a-inventario-escandallos-qué-gasta-cada-formato-y-cuándo-se-descuenta).

- **Escandallo por formato** de la carta (solo el encargado): en Gestión › Carta, en la ficha del
  producto, **Referencia a inventario › Añadir producto de inventario**, con la cantidad
  en la unidad del producto de stock (hasta tres decimales; en ud, enteras), sin repetir producto y solo
  con productos activos. Cada cambio va al Registro con el antes y el después.
- **Coste calculado**: con escandallo, el coste del formato sale de los costes actuales del stock («Coste:
  0,24 € (calculado)») y el coste manual no se usa. Lo ya pedido conserva su coste.
- **Margen** sobre el precio sin IVA («Margen: 1,26 € · 84 %»), también con el coste manual si no hay
  escandallo.
- **Las ventas descuentan existencias al cobrar**, con efectivo, tarjeta manual y a cuenta: un
  movimiento «Venta» por producto de stock y venta, con el escandallo vigente al cobrar. Las
  invitaciones descuentan; lo anulado no (si se gastó, es una merma), y saldar un fiado tampoco.
- **La venta nunca se bloquea por el stock**: las existencias pueden quedar negativas.
- **Gestión › Stock**: la ficha enseña **Se usa en** («Plato · Formato»), el libro con **Ver más** de 50 en
  50 y las ventas como «Venta · T-000123 · -0,4 L · 2,50 €/L» (el coste, desde la 0.6.0).
- **No se da de baja un producto de stock que está en uso** («Quítalo antes de: Plato · Formato»); los
  platos y formatos de baja no cuentan.
- Las comanderas no cambian.

**Entrega 3, mermas y recuentos (hecha)**

Especificación: [mermas y recuentos](superpowers/specs/2026-11-20-fase5-inventario-3-mermas-recuentos-design.md).
Paso a paso en el [runbook](runbook.md#mermas-y-recuentos-lo-que-se-pierde-y-lo-que-hay-de-verdad).

- **Merma a mano** (solo el encargado): en la ficha del producto, **Merma**, con cantidad mayor que 0 y
  motivo «Rotura», «Caducado o en mal estado», «Consumo del personal» u «Otro» (con nota obligatoria). Resta
  existencias y no cambia el coste. La **corrección** queda solo para errores al apuntar.
- **Merma automática al anular** una línea o una cuenta (también desde las comanderas): si lo anulado se
  gastó y el formato tiene escandallo, un movimiento «Merma» por producto de stock, en la misma operación que
  la anulación y con el escandallo vigente al anular. Nunca lleva el nombre del cliente.
- **Valor de la merma**: cantidad por el coste del producto en ese momento, guardado en el apunte («Merma ·
  Rotura · -0,2 L · 0,60 €»).
- **Recuento del almacén** (solo el encargado): **a ciegas** y de todos los productos activos, con buscador;
  se guarda al momento, hay uno abierto a la vez y se puede descartar. Lo no escrito es «no contado» y no se
  ajusta; para decir que no queda nada, se escribe 0.
- **Ver diferencias**: contado, teórico (el de ese momento), diferencia y valor, total en euros, «No
  contados» y el aviso «Ha cambiado mientras contabas: cuéntalo otra vez o confirma». **Volver a contar** o
  **Confirmar**.
- **Confirmar** apunta un «Recuento» por producto con diferencia, en una sola operación, y el recuento ya no
  se cambia. **Recuentos** lista los confirmados con su detalle.
- **Informe de mermas** (Gestión › Stock › Mermas): entre dos jornadas (por defecto, el mes en curso), total,
  por motivo (las automáticas bajo «Anulación») y por producto; los ajustes de recuento no cuentan; «sin
  coste» si el coste es 0. Solo en pantalla.
- Todo al Registro: merma a mano, recuento abierto, descartado y confirmado.
- Las comanderas no cambian sus pantallas.

**Avisos y agotado propuesto (entrega 4)**

Especificación:
[avisos de stock y agotado propuesto](superpowers/specs/2026-11-21-fase5-inventario-4-avisos-agotado-design.md).
Paso a paso en el [runbook](runbook.md#avisos-de-stock).

- **Insignia «Avisos (N)»** en la barra de la sala de la tablet, antes de «Tickets»; no sale con 0 y se destaca
  si hay algún «Sin existencias». Los móviles no la tienen.
- Tres avisos, uno por producto como mucho: **Sin existencias**, **Bajo mínimo** y **Hay otra vez** (el
  producto vuelve a tener existencias y un plato que lo gasta sigue agotado). A 0 solo avisa si algún plato lo
  gasta o el producto tiene mínimo.
- **Agotado propuesto, no automático:** el diálogo ofrece **«Marcar agotado: plato»** y **«Quitar el agotado:
  plato»** solo a quien puede marcar agotados, con el mismo camino que la cuenta de la tablet (a nombre de
  quien está en la caja, hasta las 6:00, con su evento en el Registro). El sistema nunca marca ni quita un
  agotado por su cuenta y nunca bloquea una venta.
- Se calculan al momento, no se guardan y no se descartan: se van solos cuando dejan de hacer falta.

**Importar géneros (entrega 5)**

Especificación: [carga de géneros](superpowers/specs/2026-11-25-fase5-inventario-5-carga-generos-design.md).
Paso a paso en el [runbook](runbook.md#importar-géneros-de-una-vez).

- **Gestión › Stock › Más › Importar géneros** (solo el encargado): lee `generos.json` de la carpeta de la app en la
  tablet y da de alta de una vez los géneros que no existen. Cada uno entra con **coste 0, existencias 0 y
  sin mínimo**, por el mismo camino que el alta a mano (Registro y movimiento «Existencia inicial»).
- **Vista previa antes de tocar nada**: cuántos se darán de alta, cuáles ya existen y se saltan (activos y de
  baja, con «de baja» y con aviso si tienen otra unidad) y los errores del fichero, que impiden importar.
- Repetir la importación no duplica nada. Si un alta falla al confirmar, las demás siguen y el resumen lo
  cuenta.
- El fichero se genera en el PC con `tools/inventario/generar_generos.py` desde la base preparada aparte y la
  revisión del titular. Los datos del bar no van a git.
- No importa escandallos, costes, mínimos ni existencias: el orden es importar, recuento y escandallos plato
  a plato.
- Sin cambios de esquema en esa entrega (la base estaba en `version = 17`). Desde la 0.4.0 el fichero es de la
  versión 2 y clasifica: ver [Clasificación del stock](#clasificación-del-stock-versión-040).

### Clasificación del stock (versión 0.4.0)

Fase 1a de la revisión de carta e inventario. Especificación:
[clasificación, elaboraciones y trazabilidad](superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md).
Paso a paso en el [runbook](runbook.md#familias-tipo-proveedor-y-ubicación). En la tablet real desde el 2026-12-18, con los 98 géneros clasificados.

- **Clasificación** de cada producto de stock: **familia** (15 de serie), **tipo** (Materia prima, Elaboración
  propia, Mercancía), **proveedor** y **ubicación** (Almacén, Cámara, Congelador, Barra). La familia es obligatoria al
  dar de alta; el resto, opcional. Los productos antiguos quedan «Sin familia» y se pueden editar sin elegirla.
- **Gestión › Stock** agrupada por familia, con buscador, chips «Todas» / familia / «Sin familia» y «Ocultar los de baja».
- **Familias, Proveedores y Ubicaciones** (en «Más», desde la 0.4.1): alta, cambiar nombre, orden, baja y recuperar; solo el encargado, todo al
  Registro. No se da de baja el que usa un producto de stock activo.
- **Importar géneros, versión 2 del fichero**: clasifica los nuevos y reclasifica los existentes activos y de la misma
  unidad (familia y tipo del fichero; la ubicación solo si no tenían). No toca nombre, unidad, coste, existencias,
  mínimo ni proveedor. Una familia o ubicación desconocida o de baja bloquea toda la importación. La versión 1 se
  sigue leyendo. El script `generar_generos.py` traduce las categorías a las 15 familias y admite `familias` y `tipos`
  en la revisión.
- **«Elegir producto de inventario»** (Referencia a inventario): lista con buscador, agrupada por familia.
- Esquema 18: ver [modelo de datos](modelo-datos.md#inventario-clasificación-del-stock-versión-18-de-la-base).
- **Todavía no**: el cuadre entre ventas y existencias (fase 4). El proveedor y la ubicación solo se guardan y se ven; el
  tipo decide además qué ofrece «+ Desde inventario» y qué se puede [elaborar](#elaboraciones-propias-versión-070) (ver
  abajo).

### Carta íntegra (versión 0.5.0)

Fase 1b de la revisión de carta e inventario: hecha y en la tablet real desde el 2026-12-22. Especificación: §6 de
[clasificación, elaboraciones y trazabilidad](superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md).
Paso a paso en el [runbook](runbook.md#dar-de-alta-un-producto-en-la-carta). Sin cambio de esquema (sigue en el 18).

- **La referencia a inventario se guarda con el producto**, en la misma operación: o entra todo o no entra nada. Un
  producto nuevo no se guarda con algún formato sin referencia, y un formato nuevo en un producto existente también la
  exige, salvo que sea [fuera de carta](#fuera-de-carta-descripción-y-alérgenos-revisados-versión-0110) (0.11.0). Una referencia puesta se cambia, pero no se vacía.
- **Lo que ya estaba sin referencia sigue vendiéndose** y se puede editar o recuperar sin completarla. Sale marcado «Sin
  referencia» y en la lista **«Sin referencia (n)»**, por familia, que se calcula de la carta y no se guarda.
- **«+ Crear producto de inventario»** desde la propia referencia: se guarda en el momento, con existencias 0.
- **«+ Desde inventario»**: producto nuevo desde una mercancía en unidades, con su nombre y el formato «Unidad» (0.5.1) con
  su referencia de 1 ud; falta el precio. Avisa si ya está en la carta, sin impedirlo.
- **Coste que falta**: con algún producto de la referencia a 0 €, la ficha dice cuál en lugar del coste y del margen.
- **Exportar carta**: CSV en Descargas (`carta_2026-12-18.csv`, `;`, UTF-8 con BOM) con lo que está a la venta y sus
  referencias. Queda en el Registro.
- **«Más»** en la columna de familias reúne Formatos, Pases y Exportar carta (y, desde la 0.6.0, Márgenes).
- Todo, solo del encargado y en el Registro.

### Fuera de carta, descripción y alérgenos revisados (versión 0.11.0)

Diseño: [carta en la web](superpowers/specs/2026-12-31-carta-en-la-web-design.md). Esquema 19. Sirve aunque no haya web.

- **«Fuera de carta»** (ficha del producto): un producto normal, con su familia, precio, IVA, puesto y pase, que **solo se puede
  pedir los días que se ofrece**.
- **Se puede crear y guardar sin referencia a inventario**, también con formatos nuevos. Sale en «Sin referencia (n)» y se completa
  después; una vez puesta no se vacía. Sin ella se vende igual y no descuenta inventario. Si se quita «Fuera de carta»,
  la referencia vuelve a ser obligatoria en todos sus formatos, también en un producto ya guardado. Los productos antiguos que nunca
  fueron fuera de carta siguen como hasta ahora.
- **«Ofrecer hoy»** vale al momento y dura **hasta las 6:00 siguientes**, como un agotado. Está en la lista de productos, donde pone
  «Fuera de carta · hoy sí» o «hoy no», y en la ficha. **«Dejar de ofrecer»** lo retira. Solo el encargado. En el Registro: «Fuera de
  carta: se ofrece hoy» y «Fuera de carta: ya no se ofrece».
- **Al pedir**, lo ofrecido sale en la familia **«Fuera de carta»**, la primera, en la tablet y en los móviles. Esa familia la calcula
  la caja: no se guarda, y en ventas e informes el plato cuenta en la suya. No cambia `PROTOCOLO_LAN`.
- **Al dar las 6:00** deja de poder pedirse. Lo que ya estaba en la cuenta se envía, se marcha y se cobra igual. **Lo que un
  móvil tenga sin enviar, no:** la caja rechaza ese envío entero hasta que se quita la línea, igual que con un agotado.
- Quitar la marca o dar de baja el producto cierra su oferta.
- Lo que hoy no se ofrece no cuenta en los avisos de stock.
- En el móvil, si se ofrecen platos de familias distintas, cada uno enseña juntas las notas rápidas de todas ellas.
- **Descripción**: opcional, hasta 200 caracteres. **«Alérgenos revisados»**: alguien ha comprobado los alérgenos. Se conserva al
  cambiarlos después. Sin la marca, la web dice «Consúltanos», nunca una lista vacía. Con la marca y ningún alérgeno, la ficha avisa: «La
  web dirá que no lleva ninguno de los 14».
- **La marca se quita sola** si se cambia el nombre o la descripción sin tocar ni los alérgenos ni la marca. La ficha lo dice antes de
  guardar («Has cambiado el plato: vuelve a revisar los alérgenos») y se puede volver a marcar. Corregir mayúsculas, tildes o espacios no la
  quita.
- **«Se ve en la web»**: en la familia, con **«Editar familia»**. De fábrica, todas se ven. Al crear una con la carta en la web
  activada, el diálogo dice que se publicará.
- **Exportar la carta** lleva cuatro columnas más al final: Descripción, Fuera de carta, Alérgenos revisados y Se ve en la web.

### Coste real (versión 0.6.0)

Fase 2 de la revisión de carta e inventario: en la tablet real desde el 2026-12-29. Especificación: §5.4 y §5.5 de
[clasificación, elaboraciones y trazabilidad](superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md).
Paso a paso en el [runbook](runbook.md#el-coste-medio-cuánto-cuesta-lo-que-hay). Sin cambio de esquema (sigue en el 18).

- **Coste medio de compra** de cada producto de inventario, calculado desde su libro. Sin existencias vale el de la **última
  compra**; a 0 € sale «Sin coste». Con él se valoran el almacén, las mermas, los recuentos y la carta.
- **Cada venta, merma, corrección y recuento guarda el coste del momento.** Lo anterior a la 0.6.0 no se rellena.
- **Entrada de mercancía**: dice cómo quedará el coste antes de guardar. A 0 € es un regalo: baja la media y no cambia la
  última compra.
- **Cambiar el coste a mano** fija el de todo lo que hay y queda en el libro como «Coste cambiado».
- **Rendimiento** en la referencia, en % y solo en kg y L: lo que se descuenta y lo que cuesta cuentan lo que se pierde al
  limpiar o pelar («Patata 0,25 kg (80 %)» gasta 0,313 kg). También sale en el CSV de la carta.
- **Más › Márgenes**: todos los formatos a la venta con precio, coste y margen, de menor a mayor porcentaje; lo negativo, en
  rojo, y detrás lo que aún no tiene margen, con lo que le falta. Un coste a mano de 0 € cuenta como que no se sabe.
- Nada de esto impide cobrar ni anular. Todo cambio, solo del encargado y en el Registro.

### Elaboraciones propias (versión 0.7.0)

Fase 3 de la revisión de carta e inventario: hecha, instalada en la tablet real el 2026-12-30. Especificación: §5.3 de
[clasificación, elaboraciones y trazabilidad](superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md).
Paso a paso en el [runbook](runbook.md#elaborar-salsas-fondos-y-guisos-hechos-en-casa). Sin cambio de esquema (sigue en el 18).

- **«Elaborar»**, en la ficha de los productos de tipo «Elaboración propia»: cuánto ha salido y qué se ha gastado. En una sola
  operación baja lo gastado y sube lo elaborado.
- **El coste del lote** es lo gastado entre lo que ha salido, y hace media como una compra. Si a algo le falta el coste, el lote
  queda «Sin coste» y no cambia la media.
- **La receta es la del último lote**: la ventana sale con ella, y «Ajustar cantidades» la pone en proporción a lo que ha
  salido. No hay una ficha aparte.
- Avisa del coste y de lo que quedará en negativo, **sin impedir guardar**. Una elaboración puede llevar otra, pero no a sí misma.
- **Deshacer el último lote**, si lo elaborado no se ha movido ni ha cambiado de coste después. El libro no se borra: se
  apuntan los movimientos contrarios.
- **Avisos de stock**: «Hay que elaborarlo» bajo una elaboración propia sin existencias o bajo mínimo.
- Todo, solo del encargado y en el Registro.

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
  entradas no piden PIN, las salidas piden el del encargado si las hace un camarero.
  Abren el cajón. **Abrir el cajón sin cobrar** lleva un **motivo de lista fija**
  (ver [Roles y permisos](#roles-y-permisos)) y queda en el turno.
- **Informe X** (solo el encargado): lo mismo que el Z, con la hora de impresión y
  sin arqueo. No se guarda.
- **Cierre** (solo el encargado): avisa de las cuentas abiertas, **recuento ciego**
  por billetes y monedas o por total, y después lo esperado, lo contado y **el
  descuadre, que se muestra siempre** («Sobran», «Faltan» o «Cuadra»). Con
  descuadre, motivo obligatorio. Dice cuánto retirar dejando el fondo fijo.
  **Volver** desde el resultado borra el recuento.
- **Lo esperado** = fondo + ventas en efectivo del turno + cobros de fiado en efectivo + entradas − salidas.
  **Descuadre** = contado − esperado. Las propinas quedan fuera de la caja.
- **Inalterable:** turno cerrado, recuento y Z no se modifican. El cierre se guarda
  entero en una sola transacción. Z correlativo (Z-0001, Z-0002…).
- **El Z** lleva ventas, IVA, formas de pago, familias, zonas, camareros, invitaciones,
  anulaciones, aperturas del cajón sin cobro, entradas y salidas, y el arqueo. Las
  **anulaciones** salen de las cuentas cobradas en el turno y las **invitaciones**
  se valoran al precio actual de la carta. Los cobros «a cuenta» salen en «Por
  forma de pago» pero no tienen columna en la foto del cierre.
- **Tickets › Cierres:** lista de Z con su resumen y **Reimprimir** (COPIA si el
  original ya salió). El Z reimpreso es el guardado, con los datos del bar de
  cuando se cerró.
- Todo queda en el Registro: abrir, movimientos, aperturas del cajón, X, cierre y
  reimpresiones.
- **Aviso de copia tras el cierre:** ver [Copias de seguridad](#copias-de-seguridad).

## Gestión (solo gerente)

- Datos del negocio (para el ticket).
- Carta, puestos, pases, zonas y mesas.
- Impresoras: IP, puesto y respaldo. **Imprimir de prueba** es la herramienta
  número uno.
- Empleados, roles y dispositivos.
- **Caja**: fondo fijo (en euros) y hora de inicio de la jornada; cada cambio queda en el Registro.
- **Permisos**: PIN del encargado, los interruptores de los camareros (marcar agotado, cobrar, abrir
  el cajón sin cobrar) y el tiempo sin uso de la tablet.
- **Ventas por camarero**: tickets e importe por quien abrió la cuenta, por día o por rango.
- **Clientes**: los clientes «a cuenta», con su saldo y sus movimientos; alta, baja
  lógica, recuperar, renombrar, anonimizar y saldar el saldo (ver
  [Cobrar «a cuenta»](#cobrar-a-cuenta-fiado)).
- **Stock**: productos de stock con sus existencias, entradas y correcciones, agrupados por familia, y, en **Más**,
  Familias, Proveedores y Ubicaciones (ver [Inventario](#inventario)).
- Las pestañas de Gestión se desplazan hacia los lados cuando no caben en la pantalla.
- **Tarjeta**: con qué se cobra y el asistente para conectar un datáfono (ver
  [Gestión › Tarjeta](#gestión--tarjeta-0100)).
- **Carta en la web**: activar el envío a la web del bar, ver cómo va y dejar de enviar (ver
  [Gestión › Carta en la web](#gestión--carta-en-la-web-0110)).
- **Fiscal** (solo el encargado): «Cadena fiscal (ensayo)». Cada ticket genera un registro con la huella
  oficial de la AEAT, encadenada a la anterior. **Es un ensayo: no se envía a la AEAT ni sale en el
  ticket.** La pestaña enseña cuántos registros hay, el primer y el último ticket.
  **«Comprobar la cadena»** recalcula cada huella y su enlace con la anterior y dice «La cadena
  está bien: N registros» o el primer ticket donde se rompe y por qué, y enseña «Ventas sin registro» si las hay. No cambia nada, y cada comprobación
  deja «Cadena fiscal comprobada» en el Registro. Sin registros, contesta «Comprobado: todavía no hay ningún
  ticket que revisar». Ver [Legal](legal.md).
- **Copias** (solo el encargado, solo en la caja): copia de seguridad de toda la base. Ver
  [Copias de seguridad](#copias-de-seguridad).
- **Nunca** se edita a mano una venta ni un registro fiscal desde aquí.

### Gestión › Carta en la web (0.11.0)

La caja envía su carta a la web del bar y la web la enseña. Solo el encargado. **Apagada de fábrica.** Diseño:
[carta en la web](superpowers/specs/2026-12-31-carta-en-la-web-design.md). Instalación y averías:
[runbook](runbook.md#la-carta-en-la-web). Por dentro: [manual técnico](manual-tecnico.md#24-la-carta-en-la-web).

- **Qué sale**, y nada más: familia, producto, descripción, formatos y precios, alérgenos si están revisados, si está disponible y
  por qué no, si el bar está abierto o sin cocina, y la hora. **Nunca** ventas, clientes, empleados, costes, existencias ni
  identificadores internos. Una prueba lo comprueba.
- **Activar** pide la dirección y la clave. Dice si faltan letras o si hay alguna cambiada; «Ver lo que escribo» la enseña mientras se
  teclea. Una vez guardada no se vuelve a enseñar.
- **Antes de activar** enseña «Lo que ve el cliente»: cuántos productos, qué familias no se ven y cuántos están sin los alérgenos
  revisados.
- **Cuándo se envía**: a los 3 segundos del último cambio y cada 5 minutos aunque no cambie nada. Si falla, reintenta a los 10 s, 30 s,
  1 min y cada 5 min, y manda solo la última carta.
- **«Enviar ahora»** espera la respuesta hasta 45 segundos. Arriba pone «Última carta enviada a las …» o qué falla y qué hacer. A los
  10 minutos sin un envío bueno, avisa.
- **«Dejar de enviar»**: la web vuelve a su carta fija. Si no hay conexión, queda pendiente y se reintenta; mientras, «Avisar ahora».
- **Para cambiar de web**, primero hay que dejar de enviar.
- **Ningún fallo de la web para ni retrasa un cobro, una comanda ni una impresión.**
- **El bar de ejemplo y la app de pruebas** solo pueden enviar a una dirección local, nunca a una web de internet.
- La dirección y la clave son de la tablet: no van en las copias de seguridad. Importar una copia no las cambia. En el Registro queda
  «Carta en la web activada» o «desactivada», con la dirección y sin la clave.

| Situación | Lo que ve el cliente |
|---|---|
| Todo normal | La carta con los precios de la caja y, arriba, «Sugerencias del día» con los platos fuera de carta de hoy |
| Producto agotado | En gris y con «Agotado hoy» |
| Cocina cerrada | «La cocina está cerrada ahora», y sus platos con «Cocina cerrada» |
| No se ofrece en esta franja | «Ahora no» |
| Bar cerrado (Fuera de servicio) | «Ahora estamos cerrados» y el horario. La carta, con precios y sin decir qué hay |
| Más de 15 minutos sin noticias de la caja | La última carta, con precios y el día de esos precios. Sin decir qué hay, sin sugerencias y con «Consúltanos» en todos los alérgenos |
| Se ha dejado de enviar, o la web nunca ha recibido nada | La carta fija de la web, con la fecha de sus precios |

La página pregunta cada 30 segundos mientras está a la vista. Los alérgenos salen al tocar «Ver alérgenos».

## Copias de seguridad

Fase 7, entrega 1. Especificación:
[exportar la copia](superpowers/specs/2026-11-25-fase7-copias-1-exportar-design.md). Paso a paso en el
[runbook](runbook.md#copias-de-seguridad). **Ninguna copia va a la nube:** la app no la envía por red; el fichero lo
guarda el encargado con «Guardar como» en una carpeta del propietario (Drive, un pendrive o la tablet).

- **Gestión › Copias**, solo para el encargado y solo en la caja (las comanderas no la tienen).
- **Contraseña de las copias:** una sola, mínima de 8 caracteres y escrita dos veces («Contraseña de las
  copias» y «Repítela»). La tablet la recuerda cifrada con el Keystore; no se puede ver una vez guardada. Se
  puede cambiar («Cambiar contraseña»): las copias anteriores siguen con la antigua, y la pantalla lo dice.
  Junto al campo: «Apúntala fuera de la tablet: si la tablet se rompe, sin ella la copia no sirve.»
- **Sin contraseña no se exporta:** «Exportar copia» está desactivado y la pestaña dice «Fija la contraseña de
  las copias para poder exportar.»
- **«Exportar copia»** abre el «Guardar como» con el nombre propuesto
  `tizapos-copia-AAAA-MM-DD-HHMM.ltcopia` (hora de Madrid); el nombre que elija el encargado es el que se
  apunta. Cancelar el selector no hace nada. Se puede exportar en pleno servicio: un cobro no espera por la
  copia y la venta entra entera o no entra.
- **La copia** es toda la base, cifrada con SQLCipher y la contraseña de las copias, con una cabecera mínima
  en claro (marca de la app, formato y versión de esquema); ningún dato del bar en claro. Se niega a
  hacerse si la base no está en modo WAL.
- **Resultado:** «Copia guardada: <fichero>» solo si lo escrito se relee y coincide; entonces queda «Copia
  exportada» en el Registro, con el nombre del fichero. Si falla, «No se pudo guardar la copia. Prueba otra
  vez o elige otra carpeta.»: se borra el fichero a medias, «Última copia» no cambia y no queda nada en el
  Registro.
- **«Última copia: dd/MM/aaaa HH:mm · <fichero>»** o «Aún no hay ninguna copia».
- **Aviso tras el Z:** al terminar el cierre de caja, si hace más de 7 días naturales (Madrid) de la última
  copia o no hay ninguna: «Hace N días que no hay copia» o «Aún no hay ninguna copia de seguridad». Quien es
  encargado ve **«Exportar ahora»** (abre Gestión › Copias y el «Guardar como») y **«Más tarde»**; otra
  persona ve «El encargado la hace en Gestión › Copias.» y **«Entendido»**. «Más tarde» no apunta nada.
- **Fuera de la copia:** la contraseña de las copias y «Última copia» (viven fuera de la base), el PIN del
  encargado y el emparejamiento de las comanderas. En una tablet restaurada el encargado conserva el PIN fijado en ella, las comanderas hay que emparejarlas otra
  vez y la contraseña pasa a ser la de la copia.
- **Importar copia** (entrega 2; paso a paso en el
  [runbook](runbook.md#restaurar-una-copia-en-una-tablet-nueva)): solo el encargado y solo en una caja sin
  ventas, sin Z, sin movimientos de fiado y sin registros fiscales; si no, «Solo se puede importar en una
  caja sin ventas.». Se elige el `.ltcopia`, se escribe la «Contraseña de la copia» y se comprueba (que sea una
  copia, que no sea de una versión más nueva, que la contraseña la abra, que no esté dañada). El resumen enseña
  «Datos hasta», «Último ticket», «Último Z» y «Último justificante» (o «ninguno»). Se escriben los últimos
  números emitidos (aunque no se imprimieran), que no pueden ser menores que los de la copia. Al confirmar, la app se reinicia y el
  cambio de base se hace al arrancar; cancelar antes descarta la copia leída.
- **Tras importar:** el siguiente ticket, Z y justificante siguen de lo escrito; el Registro lleva «Copia
  importada» y «Tickets perdidos con la tablet anterior» (rangos, o «Sin números perdidos»); las comanderas
  de la copia quedan dadas de baja; la contraseña usada pasa a ser la de las copias y «Última copia» queda
  vacía. Si el cambio falla, la caja sigue como estaba y Gestión › Copias dice «No se pudo importar la copia.
  La caja sigue como estaba.».
- Sin cambios de esquema.

## Batería, apagado y arranque de la caja

Fase 7, entrega 3 (hecha; en la tablet real desde el 2026-11-29). Especificación:
[avisos y arranque](superpowers/specs/2026-11-26-fase7-avisos-apagado-design.md). Paso a paso en el
[runbook](runbook.md#el-core-está-apagado-o-colgado). Todo es local: **no hay avisos fuera del bar**.

- **Banda de batería:** en la **Sala**, encima de las demás bandas, con la caja abierta (hay turno) y la
  tablet sin enchufar a ninguna fuente:
  - batería del 30 % o más: «Caja desenchufada · batería N %»;
  - menos del 30 %: «Batería baja: N %. Enchufa la caja ya».
- La banda no se toca ni abre nada. Cambia sola con el cargador y el porcentaje, y desaparece al enchufar o
  al cerrar la caja. Enchufada pero cargando mal cuenta como enchufada. Si Android no da el dato, no sale.
- **«Caja apagada»:** la app de la caja guarda fuera de la base una señal (hora y número de arranque) cada
  minuto y cuando Android avisa de que la tablet se apaga. Al volver a ponerse en marcha, apunta en el
  Registro, a nombre de **«Caja»**, si la tablet **se ha reiniciado** y pasaron **5 minutos o más** entre la
  última señal y el encendido (o si la hora no cuadra):
  - «Caja apagada. Última señal HH:mm · encendida HH:mm»;
  - si son días distintos (hora de Madrid): «Caja apagada. Última señal dd/MM HH:mm · encendida dd/MM HH:mm»;
  - si el encendido es anterior a la última señal: «Caja apagada (la hora de la tablet no cuadra)».
- El apunte se escribe **un minuto después** de ponerse en marcha, una sola vez, con la caja abierta o
  cerrada. Si la tablet se vuelve a apagar antes, sale en un arranque posterior, desde la misma señal. Sin
  reinicio (app cerrada, actualizada o parada por Android) no se apunta nada; la primera vez, tampoco.
- **Límites:** la última señal es aproximada y **no es la hora del apagado**. Suele quedar a un minuto, pero
  con la pantalla apagada y la tablet desenchufada Android puede retrasarla incluso horas, y no se guarda
  mientras la app está parada. «Encendida» es la hora de encendido de la tablet, no la de apertura de la app.
- **Arranque al encender:** solo la app real y solo con el rol **Caja (Core)** se pone en marcha sola
  (datos, comanderas e impresión) y avisa con «Toca para abrir la caja»; al abrirla hay que identificarse.
  Permiso de notificaciones y casos en que no arranca, en el
  [runbook](runbook.md#el-core-está-apagado-o-colgado).
- Nada de esto bloquea ni retrasa un cobro. Sin cambios de esquema.

## Escáner (opcional, sin hacer)

La app no lee códigos de productos. Si se hace algún día:

- Antirrebote de 1,5 s por código.
- Código desconocido → aviso con sonido.
- El escaneo **no cobra**: añade a la cuenta como un toque más.

## Estados de hardware

En la barra superior de la **Sala** y de la **Cuenta** sale una etiqueta por impresora activa. Al tocarla se
ven su estado, su IP y el último error, con **Reintentar ahora**:

| Indicador | Significado | Qué hacer |
|---|---|---|
| Impresora, solo el nombre | Lista | Nada |
| «Sin papel», «Tapa abierta», «Con error» o «Reintentando» | Contesta, pero no puede imprimir, o se está reintentando | Arreglarla; se quita solo |
| «Sin respuesta» o «N sin imprimir» | No contesta, o hay papeles de hoy que no salieron | Revisarla y **Reimprimir** |
| Banda «Las comanderas no pueden conectarse» (solo en la Sala) | El servidor de los móviles no ha arrancado | Ver [La caja real y la de pruebas a la vez](runbook.md#la-caja-real-y-la-de-pruebas-a-la-vez) |

No hay indicador del datáfono ni de cuántas comanderas están conectadas: en **Gestión › Dispositivos** se
ve el último contacto de cada móvil.

## La regla que atraviesa toda la aplicación

> **Ninguna operación puede impedir cobrar.** Fallar la impresión, una copia de
> seguridad, una comandera o el datáfono degrada la información o la comodidad. Nunca el cobro.

Ver [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §7 y §14.
