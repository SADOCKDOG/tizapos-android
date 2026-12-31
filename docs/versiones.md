# Versiones

Qué trae cada versión de la app, para el bar. La versión instalada se ve en la tablet, en la barra de
**Gestión**, y en el móvil, bajo el nombre del camarero en la sala. Cómo se publica una versión:
[runbook](runbook.md#publicar-una-versión-nueva).

## 0.11.0 — 31/12/2026

- **Platos fuera de carta.** Marca el producto como «Fuera de carta» y toca **Ofrecer hoy** el día que lo haya. Sale el primero
  en la tablet y en los móviles, y se quita solo a las 6:00. Al día siguiente hay que ofrecerlo otra vez.
- **Un plato fuera de carta se puede guardar sin referencia a inventario** y completarla después. Mientras, no descuenta inventario.
  Los demás productos nuevos la siguen pidiendo, y si le quitas «Fuera de carta», también.
- **Descripción** de cada producto, si quieres ponerla: «Con patatas y pimientos».
- **«Alérgenos revisados».** Márcalo cuando hayas comprobado los alérgenos de un producto, también si no lleva ninguno.
  Si después cambias el nombre o la descripción sin mirar los alérgenos, la marca se quita y la ficha te lo dice.
- **La carta en la web del bar**, en **Gestión › Carta en la web**. La web enseña los precios de la caja, lo agotado, si la
  cocina está cerrada y los platos fuera de carta de hoy. **Viene apagada**: no se envía nada hasta que el encargado la active.
- **Solo sale lo que ya se lee en una carta.** Nunca ventas, clientes, empleados, costes ni existencias. Si no hay internet, se
  cobra igual.
- **Los avisos del cobro con tarjeta ya no desaparecen solos.** «Tarjeta denegada» se queda hasta que lo cierras o vuelves a
  cobrar, y «Cobro con tarjeta sin venta», hasta que tocas «Ya lo he revisado».
- **El número de operación dice cómo se escribe**: solo números, hasta 20 cifras.
- En la ficha de un producto, **tocar el nombre de un alérgeno lo marca**; ya no hay que acertar en la casilla.
- En **Gestión › Carta**, «Cambiar nombre» de una familia se llama ahora **«Editar familia»**: ahí se elige si se ve en la web.
- Esta versión **cambia la base de datos**. Haz una copia de seguridad antes de instalarla. Las copias de la 0.10.0 se pueden
  importar en ella; las suyas, en la 0.10.0 no.

## 0.10.0 — 30/12/2026

- **Asistente para cobrar con tarjeta**, en **Gestión › Tarjeta**. Explica las tres formas: el datáfono aparte, como hasta
  ahora; un datáfono de Comercia conectado por la Wi-Fi; y cobrar en el móvil, que todavía **no cobra** porque depende de
  Comercia.
- **Datáfono conectado:** TizaPOS le manda el importe y cierra la cuenta sola cuando el banco aprueba. Hace falta que Comercia
  active el cobro por red y dé una clave. **Está programado según su documentación y aún no se ha probado con un datáfono real.**
- **Datáfono simulado** en el bar de ejemplo, para practicar sin dinero. En un bar de verdad no se puede usar.
- **Si no tocas nada, se cobra como hasta ahora**, con **Tarjeta (manual)**.
- Esta versión no cambia la base de datos.

## 0.9.0 — 30/12/2026

- **Una caja nueva pregunta cómo empezar**: de cero, con una copia de otra tablet o con un bar de ejemplo. **La tablet que ya
  está en uso no lo pregunta** y no cambia nada en ella.
- **Restaurar una copia ya no obliga a crear antes un PIN.** Se elige el fichero, se escribe su contraseña y, al terminar, se
  crea el PIN.
- **Bar de ejemplo** para enseñar la app o practicar: carta, mesas, inventario con costes y márgenes. Una banda dice siempre que
  es una demostración, y cada papel sale con «DEMOSTRACIÓN: SIN VALIDEZ».
- **El ejemplo se puede borrar** para empezar de verdad. Un bar de verdad, no: la app no tiene ninguna forma de borrarlo.
- Esta versión no cambia la base de datos.

## 0.8.0 — 30/12/2026

- **La app se llama ahora TizaPOS** y tiene su propio icono, azul con una tiza. Es la misma de siempre: se instala encima, con
  la carta, las ventas, el PIN y los móviles como estaban. **No hay que hacer nada.**
- **Los tickets siguen saliendo con el nombre del bar.**
- **En los móviles** cambian el nombre y el icono al actualizarlos desde la tablet. Mientras tanto funcionan igual.
- **Las copias de seguridad nuevas** se llaman `tizapos-copia-…`. Las que empiezan por `laterraza-copia-` siguen valiendo.
- Esta versión no cambia la base de datos.

## 0.7.0 — 29/12/2026

- **Lo que haces en casa ya se puede llevar en el inventario**: una salsa, un fondo, un guiso. Es un producto de inventario de
  tipo **Elaboración propia**, y en su ficha de **Gestión › Stock** sale el botón **Elaborar**.
- **Al elaborar un lote** escribes cuánto ha salido y lo que has gastado. Baja lo gastado y sube la salsa, con su coste. Con
  1 L de aceite a 4,00 €/L, 0,1 kg de ajo a 5,00 €/kg y 6 huevos a 0,20 €, el lote cuesta 5,70 €; si salen 1,2 kg de alioli,
  son 4,75 €/kg.
- **La siguiente vez sale ya puesto lo del último lote.** Si ha salido más o menos, **Ajustar cantidades** cambia lo gastado en
  proporción.
- **Avisa antes de guardar** de lo que cuesta el lote, de si a algo le falta el coste y de lo que quedará en negativo. Nada de
  eso impide guardar.
- **Deshacer el último lote**, si la salsa no ha tenido ningún movimiento después: vuelve todo al inventario.
- En los avisos de la Sala, a una elaboración propia que se acaba le sale debajo **«Hay que elaborarlo»**.
- **Cambia las referencias de la carta que llevaban los productos sueltos de esa salsa.** Si un producto llevaba aceite, ajo y
  huevo por el alioli, quítalos y pon el alioli. Si no, se restan dos veces: al elaborar y al vender.
- Solo lo hace el encargado, y todo queda en el Registro.
- Esta versión **no cambia la base de datos**. Eso sí, una copia de seguridad hecha con ella no se debe importar en una
  versión anterior. Al revés no hay problema.

## 0.6.0 — 29/12/2026

- **El coste de cada producto de inventario es ahora el medio de lo que hay**, no el de la última compra. Con 24 refrescos
  comprados a 0,40 € y otros 24 a 0,50 €, cada uno cuesta 0,45 €. Con ese coste salen el margen de la carta, el valor del
  almacén, las mermas y los recuentos.
- **En la ficha de Stock se ven los dos**: «Coste medio» y «Última compra», o solo «Coste» si son iguales. Si no quedan
  existencias, vale el de la última compra. Un producto a 0 € sale como **«Sin coste»**: es que aún no se sabe.
- **Al apuntar una entrada, la tablet avisa de cómo queda el coste** antes de guardar («El coste medio pasará de 0,40 € a
  0,45 €/ud»).
- **Cambiar el coste a mano corrige el de todo lo que hay.** Está en **Cambiar datos**, en la ficha del producto. Sirve
  para poner los costes la primera vez y para arreglar una entrada con el precio mal escrito. Queda en el libro como
  «Coste cambiado».
- **Los regalos** se apuntan como una entrada a 0 €: bajan el coste medio, pero no cambian la última compra.
- **En el libro de cada producto**, las ventas y las correcciones nuevas llevan el coste que tenía en ese momento. Las de
  antes se quedan como estaban.
- **Rendimiento de lo que se limpia o se pela.** En la referencia a inventario, lo que va en kg o en L tiene «Rendimiento
  %». Si una ración lleva 0,25 kg de patata pelada y al pelar queda el 80 %, la tablet dice «Gasta 0,313 kg», y eso es lo
  que descuenta y lo que cuesta. Con 100, que es lo que viene puesto, todo sigue igual.
- **Márgenes de toda la carta**, en **Gestión › Carta › Más › Márgenes**: precio, coste y margen de cada producto, con lo
  que menos deja primero y lo que pierde dinero en rojo. Al final, los que aún no tienen margen y lo que les falta. Al
  tocar uno se abre su ficha.
- **Un coste a mano de 0 € en la carta** ya no da un margen del 100 %: cuenta como que no se sabe.
- **Exportar carta** añade al final la columna «Rendimiento».
- **Con Gestión abierta, la sesión del encargado ya se cierra sola.** Antes no se cerraba nunca: quien cogiera la tablet
  podía seguir como encargado. Ahora, tras el tiempo sin tocarla (10 minutos si no lo has cambiado), vuelve a «¿Quién
  eres?», como en el resto de la tablet. Se cambia en **Gestión › Permisos**. Un recuento a medias no se pierde.
- **En el móvil, las mesas también se ponen en rojo** y dicen qué pase lleva demasiado tiempo esperando, como en la tablet.
  Hay que actualizar también los móviles.
- Esta versión **no cambia la base de datos**: existencias, ventas y costes apuntados se quedan como están. Eso sí, una
  copia de seguridad hecha con ella no se debe importar en una versión anterior.
- **Si cambiaste costes a mano antes de esta versión**, revisa en la ficha los de los productos que ya tuvieran entradas o
  existencias iniciales a otro precio: ahora el coste sale de esos apuntes, y puede no ser el que pusiste. Se corrige con
  **Cambiar datos**.

## 0.5.1 — 22/12/2026

- Al dar de alta un refresco u otra mercancía con **+ Desde inventario**, el formato que se propone es **Unidad** y no
  Plato. Se puede cambiar en la ficha, como siempre.

## 0.5.0 — 22/12/2026

- **Un producto nuevo de la carta lleva su referencia a inventario desde el principio.** En la ficha, cada formato tiene
  su botón **Referencia a inventario**, también antes de guardar, y todo se guarda de una vez con **Guardar**. Si falta la
  de algún formato, la ficha lo dice («Falta la referencia a inventario») y no se guarda. Una referencia puesta se puede
  cambiar, pero no dejar vacía.
- **«+ Desde inventario»**, junto a «+ Nuevo producto»: para lo que se vende tal como se compra (un refresco, una
  cerveza de botella). Se elige y la ficha sale con el nombre y la referencia de 1 ud puestos: falta el precio.
- **«+ Crear producto de inventario»**, al elegir los productos de una referencia: si no está en el inventario, se crea ahí
  mismo, sin salir de la ficha. Entra sin existencias.
- **Conviene hacer antes el recuento.** Un producto que está a 0 en inventario sale como «Sin existencias» en la sala en
  cuanto está en la referencia de algo de la carta. Se puede seguir vendiendo.
- **«Sin referencia (n)»**, en la columna de familias: la lista de los productos de la carta a los que aún les falta. Se
  siguen vendiendo y se les puede cambiar el precio o el nombre como siempre; así se van completando poco a poco.
- **Exportar carta**: guarda en Descargas un fichero para Excel con la carta, sus precios y sus referencias.
- **Botón «Más» en la carta**: dentro están ahora **Formatos**, **Pases** y **Exportar carta**. Las familias ganan sitio.
- **Aviso del coste que falta**: si algún producto de la referencia está a 0 €, la ficha dice cuál («Coste sin completar:
  falta el de…») en vez de enseñar un margen que no es verdad.
- **El aviso de una impresora se quita solo.** Si se enciende después de abrir la app, se le pone papel o se le cierra la
  tapa, en cosa de medio minuto vuelve a salir bien, sin imprimir nada ni tocar «Reintentar ahora».
- Esta versión **no cambia la base de datos**: los datos se quedan como están.

## 0.4.1 — 18/12/2026

- En **Gestión › Stock** la lista empieza mucho más arriba: los filtros de familia van en **una sola fila que se
  desliza** con el dedo.
- **Importar géneros, Familias, Proveedores y Ubicaciones** pasan al botón nuevo **Más**. Añadir producto, Recuento,
  Recuentos y Mermas siguen a la vista.
- En las listas de familias, proveedores y ubicaciones el nombre se lee entero, encima de sus botones.

## 0.4.0 — 18/12/2026

- **El inventario se ordena por familias.** En **Gestión › Stock** los productos salen agrupados por familia
  (Cervezas, Vinos, Huerta…), con un buscador y una fila de filtros para ver solo una familia. Cada producto lleva
  también su **tipo** (materia prima, elaboración propia o mercancía), su **proveedor** y su **ubicación** (almacén,
  cámara, congelador o barra). Se eligen al dar de alta un producto y al cambiar sus datos.
- Nuevos botones **Familias**, **Proveedores** y **Ubicaciones**, para ver, añadir, cambiar de nombre, ordenar y
  dar de baja cada lista. No deja dar de baja una que aún usa algún producto activo.
- **Importar géneros** ahora también clasifica: los géneros nuevos entran ya con su familia, tipo y ubicación, y los
  que ya estaban se reclasifican sin tocar su coste, sus existencias ni su mínimo. Si el fichero nombra una familia o
  una ubicación que no existe, no se importa nada.
- En **Referencia a inventario**, «Añadir producto de inventario» abre una lista con **buscador**, ordenada por familia.
- **Antes de instalar esta versión, haz una copia de seguridad** (en **Gestión › Copias › Exportar copia**; si no
  tienes puesta la contraseña de las copias, hay que fijarla antes). La actualización cambia la base de datos y, una
  vez instalada, no se puede volver a la 0.3.x con los mismos datos.
- Los productos que ya estaban cargados salen en **«Sin familia»** hasta que se clasifiquen, importando el fichero
  nuevo o a mano con **Cambiar datos**. Mientras tanto, todo funciona como antes.

## 0.3.6 — 18/12/2026

- En los tickets del móvil, el botón «Actualizar» se ve (salía azul sobre azul).

## 0.3.5 — 18/12/2026

- Al importar una copia en una tablet nueva, se piden los **últimos números emitidos** (ticket, Z y justificante), aunque
  el papel no llegara a salir, no los impresos.

## 0.3.4 — 18/12/2026

- En la carta, «producto» en lugar de «plato»: «+ Nuevo producto».
- «Escandallo» pasa a llamarse **«Referencia a inventario»**, y va debajo de cada formato, que ya no sale aplastado.
  Dentro, «Añadir producto de inventario».

## 0.3.3 — 18/12/2026

- **Tickets en el móvil:** botón «Tickets» en la sala, para cualquier camarero. Los tickets de hoy de todos, con su
  detalle (líneas, forma de pago, quién cobró), solo para consultar. Hace falta tener la 0.3.3 también en la caja.

## 0.3.2 — 18/12/2026

- La versión instalada se ve en la tablet (barra de Gestión) y en el móvil (sala, bajo el nombre del camarero).
- Notas de cada versión en este documento.

## 0.3.1 — 18/12/2026

- La mesa dice cuánto lleva abierta en horas o días («2 h 05», «22 d»), no en minutos.
- Las bebidas y platos de un solo tamaño dicen cuál es: «Agua · 0,5 L · 2,80 €».
- En el móvil, volver a la sala ya no pregunta si no queda nada sin enviar.

## 0.3.0 — 18/12/2026

- Primera con número propio: los móviles ven que hay versión nueva y se pueden actualizar desde la caja.
- Mismo funcionamiento que la 0.2.0 del 18/12/2026.

## 0.2.0 — de octubre a diciembre de 2026

La versión con la que empezó la caja real. Durante este tiempo no cambió de número, así que aquí va todo junto:

- Carta, sala, cuentas, cobro en efectivo y con tarjeta (manual), tickets y cierres X y Z.
- Impresión en barra y cocina, con comandas por pases.
- Comanderas en los móviles, emparejadas con la caja y repartidas desde ella con un QR.
- Caja: apertura, entradas y salidas, arqueo y cierre; roles y permisos; fichajes.
- Fiado: cobrar «a cuenta», saldar con justificante, total pendiente, detalle de la deuda e impresión, cliente
  elegido en la barra y crear el cliente al cobrar.
- Inventario: productos de stock, escandallos, mermas, recuentos y avisos de stock.
- Copias de seguridad cifradas, avisos de batería y apagado, y arranque al encender.
- Cadena fiscal de ensayo (sin envío a la AEAT).
