# Versiones

Qué trae cada versión de la app, para el bar. La versión instalada se ve en la tablet, en la barra de
**Gestión**, y en el móvil, bajo el nombre del camarero en la sala. Cómo se publica una versión:
[runbook](runbook.md#publicar-una-versión-nueva).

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
