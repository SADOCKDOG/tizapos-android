# Comandera: consultar los tickets del día

Fecha: 2026-12-18. Estado: acordado con el titular ese día.

## Para qué

Un camarero con el móvil tiene que poder comprobar con un cliente lo que se le cobró (importe, forma de pago, qué
llevaba), aunque el ticket lo hiciera otro camarero que ya no está en el servicio. Hoy solo se puede en la tablet.

## Qué se hace

- Botón **«Tickets»** en la sala del móvil, para **cualquier camarero** (el permiso `VER_TICKETS`, que el camarero ya
  tiene sin PIN).
- **Tickets de hoy** (el día del bar, como en la tablet), de todos los camareros, del último al primero: número, hora,
  mesa o barra, forma de pago y total; arriba, cuántos y el total del día. Se actualiza al entrar y con «Actualizar».
- Al tocar uno, su **detalle**: líneas (cantidad, plato, formato e importe; las invitaciones a 0 € dicen «Invitación»),
  total, forma de pago, «A cuenta: nombre» si fue fiado, y quién lo cobró.
- **Solo lectura**: sin reimprimir, anular ni cambiar nada. Reimprimir sigue siendo de la tablet.
- Solo los de **hoy**: el detalle de un ticket de otro día se rechaza.

## Cómo

- La caja reutiliza lo que ya usa la pantalla **Tickets** de la tablet (`ConsultarTickets`); no hay datos nuevos ni
  cambios en la base.
- Dos consultas nuevas en la API local: `GET /lan/v1/tickets` y `GET /lan/v1/tickets/{ventaId}`, con la sesión del
  camarero como el resto. Añadir rutas no rompe la compatibilidad: `PROTOCOLO_LAN` no cambia. Un móvil con la versión
  anterior no ve el botón; uno nuevo con una caja antigua recibe 404 y lo dice («Actualiza la caja para ver los
  tickets»).

## Fuera

| Qué | Por qué |
|---|---|
| Días anteriores | El titular pidió los del día |
| Reimprimir desde el móvil | Solo lectura |
| Cierres X y Z | Son del encargado, en la tablet |

## Pruebas

- Caso de uso: tickets de hoy con mesa y barra; el detalle de hoy con líneas e invitación; uno de ayer se rechaza.
- API: lista y detalle con la sesión; sin sesión, 401; ticket inexistente, 404.
- Móvil: el botón abre la lista; tocar un ticket abre su detalle; con una caja antigua, el aviso.
