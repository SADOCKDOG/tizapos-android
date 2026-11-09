# Fase 4, entrega 4: fiado

Fecha: 2026-11-09. Cuarta y última entrega de la fase 4 (caja y empleados) de `docs/planificacion.md`. Sigue a
`2026-11-08-fase4-caja-3-fichaje-design.md`.

## 1. Objetivo

Que un cliente del bar pueda cobrar «a cuenta» sin pagar al momento, con su deuda registrada, su saldo
visible y un cobro posterior que la liquida, sin tocar las ventas ya emitidas y sin que ese dinero entre
en el recuento de caja.

## 2. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Qué es el fiado | Una **cuenta de cliente** con sus movimientos; no es la `Cuenta` de mesa del día |
| 2 | Cobro | Igual que cobrar: cierra la cuenta de mesa en una sola transacción; el método es `A_CUENTA` |
| 3 | Saldo | **Suma de altas − pagos**, siempre ≥ 0; un pago mayor que el saldo se rechaza |
| 4 | Cajón | «A cuenta» **no abre el cajón** ni pide entregado/cambio |
| 5 | Cierre | «A cuenta» **no suma** en efectivo ni tarjeta; sale en el Z en «Por forma de pago» |
| 6 | Clientes | Lista cerrada (alta a mano en Gestión); en el cobro se elige de la lista, sin texto libre |
| 7 | Historial | Nada se borra: el alta de deuda y cada pago quedan como movimientos y en el Registro |
| 8 | Esquema | De la versión 10 a la 11, con una migración que no borra nada |
| 9 | Comanderas | No cambian: el cobro y el saldo viven solo en la tablet |

## 3. Cuentas de clientes

- **Gestión › Clientes** (pestaña nueva, solo encargado): alta con nombre y, opcionalmente, un apodo; baja
  lógica (`activa`) que no borra nada; la ficha muestra el saldo y la lista de movimientos con
  fecha, tipo, importe, venta vinculada y empleado.
- La **cuenta de cliente** es persistente: vive de unos días a otros, con las deudas que el bar quiera
  llevar. No se cierra nunca: su saldo baja al saldar.
- Un cliente **dado de baja** no puede recibir cobros «a cuenta» nuevos, pero sí puede saldar su saldo y
  consultar su historial.
- **Nombres:** los de partida, tal como se dieron de alta; renombrar una ficha no cambia las ventas ya
  emitidas (su ticket ya imprimió el nombre entonces).

## 4. Cobrar «a cuenta»

- En el cobro de la cuenta (mesa o barra), **A cuenta** es un método más junto a efectivo, tarjeta y
  mixto. Antes de confirmar, hay que **elegir el cliente** de la lista de clientes activos; si no hay
  ninguno, se avisa que hay que darlo de alta en Gestión y no se cobra.
- Al confirmar, en **una sola transacción**: se inserta la venta con `MetodoPago.A_CUENTA` (con su
  número de la serie `T` y su fila en la outbox, como el resto), se cierra la cuenta de mesa, se crea el
  movimiento **ALTA** de la deuda del cliente y se hace cola el ticket. Si algo falla, no queda venta
  sin cuenta cerrada ni número gastado.
- El ticket lleva la línea **«A cuenta»** con el nombre del cliente y **no** lleva «Entregado» ni
  «Cambio». No se abre el cajón.
- Necesita **turno abierto** y el permiso **COBRAR** (con PIN del encargado si el camarero no tiene el
  permiso, igual que en efectivo).
- **Comprobaciones:** la cuenta tiene líneas vivas y todo lo enviado; el cliente existe y está
  activo; el importa de la deuda es el total de la cuenta.

## 5. Saldar el saldo

- **Saldar** desde la ficha del cliente (Gestión › Clientes) o desde la Sala si el saldo es mayor que
  cero. Se elige el importe que se salda (con atajos **«Todo»**, parciales personalizados) y el método
  (**efectivo** o **tarjeta**).
- La liquidación **genera una venta normal** (con su número, su ticket y su registro fiscal) por el
  importe saldado, y un movimiento **PAGO** vinculado a esa venta. Las ventas anteriores no se tocan.
- **Efectivo** pide el importe entregado y calcula el cambio, y abre el cajón; **tarjeta** cobra con el
  datáfono por el camino habitual (con su intento guardado antes).
- Al saldar **todo**, el saldo queda a cero y el cliente deja de listar como deudor; los saldos
  parciales dejan el resto pendiente.
- Un pago **mayor que el saldo se rechaza** (no se regala ni genera saldo a favor). Un saldo **negativo
  no puede existir**: el dominio lo impide por construcción.

## 6. Caja, informes y Registro

- **Cierre:** «A cuenta» no suma en ninguna columna del recuento (ya lo hace `ResumenCaja` y el
  repositorio de turnos). Las ventas de liquidación sí suman en su método (efectivo o tarjeta) del turno
  en que se cobra.
- **Z:** «A cuenta» sale en «Por forma de pago» con su importe, desglosado por cliente en la página de
  Gestión › Caja si el diseño lo permite. El X sigue sin cargar cuentas de cliente.
- **Registro:** el alta del cliente, cada cobro «a cuenta» (con ticket, cuenta y cliente) y cada pago
  del saldo, con el actor y, si hubo autorización del encargado, quién autorizó.

## 7. Esquema (versión 11)

```
client_accounts     La ficha del cliente
  id (PK) · name · nickname (opcional) · active (0/1) · created_ts · created_by

account_movements   Los movimientos
  id (PK) · client_id FK → client_accounts · type (ALTA/PAGO) · amount_cents (siempre > 0)
  · sale_id FK → sales (nulo en el alta de cliente sin venta si la hubiese; con venta para ALTA y PAGO)
  · ts · employee_id · device_id
```

- `MIGRACION_10_11` crea las dos tablas y **no borra nada**. El esquema exportado es
  `app/schemas/.../11.json`.
- El saldo no se guarda: se calcula de los movimientos (como el esperado del turno).
- Las claves foráneas son `NO ACTION` y los movimientos son inalterables: un error se corrige con
  otro movimiento, no se edita.

## 8. Validación en el bar (9.2 de la fase 4)

1. Alta de un cliente y cobro «a cuenta» de una mesa; el ticket sale «A cuenta» con su nombre y sin abrir
   el cajón. La mesa queda libre.
2. Cobro «a cuenta» de una cuenta de barra con su nombre y de una mesa ocupada.
3. Saldo parcial en efectivo con cambio y saldo total en tarjeta; cada pago genera su venta e imprime su
   ticket, y el saldo baja en consecuencia.
4. Z del día: «A cuenta» en «Por forma de pago» y no en el recuento; descuadre 0.
5. Un pago mayor que el saldo se rechaza; un cobro «a cuenta» a un cliente de baja se rechaza.
6. Instalación sobre esquema 10: empleados, ventas, fichajes y Z anteriores se conservan.
