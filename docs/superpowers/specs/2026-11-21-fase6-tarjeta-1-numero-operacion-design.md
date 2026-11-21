# Fase 6, entrega 1: número de operación en «Tarjeta (manual)»

Fecha: 2026-11-21. Primera entrega de la fase 6 (pago con tarjeta) de `docs/planificacion.md`.

## 0. La fase 6

El cobro integrado con el datáfono de Comercia está bloqueado: Comercia dijo que el APOS A8 Pro no admite
integraciones y la consulta a su departamento de partners se reenvió el 2026-11-21 (el primer envío rebotó por
una errata en la dirección que dieron). Decisión del usuario (opción C): **primero lo que sirve ya en el bar,
después el cobro integrado contra el sandbox de SumUp**, y Comercia cuando conteste.

| Entrega | Qué | Estado |
|---|---|---|
| **1** | **Número de operación en «Tarjeta (manual)»** y lista para cuadrar con el cierre del datáfono | Esta spec |
| 2 | Cobro integrado: `CardPaymentPort` (ADR 0003), intentos con la regla contra cobrar dos veces, pantalla que espera al datáfono, recuperación al arrancar, adaptadores falso y sandbox de SumUp | Después |
| 3 | Adaptador de Comercia | Cuando Comercia diga con qué terminal y cómo |

## 1. Objetivo

Hoy «Tarjeta (manual)» cierra la venta sin más dato que el importe: si el total de tarjeta del Z no cuadra con
el cierre del datáfono, no hay forma de saber qué cobro falta o sobra. Esta entrega guarda el **número de
operación del recibo del datáfono** en cada cobro con tarjeta y enseña, al cerrar caja, la lista de cobros con
tarjeta para compararla con el resumen del datáfono.

Antigoal: que apuntar el número **frene el cobro** en hora punta, o que una venta ya cerrada **cambie** después.

## 2. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Obligatorio | **Se pide siempre, con salida «Sin recibo»** que deja el cobro marcado para revisar en el cierre (decisión del usuario) |
| 2 | Con qué se cuadra | **Con el cierre del datáfono** (su total y su número de operaciones) (decisión del usuario) |
| 3 | Dónde se guarda | **Tabla aparte, solo inserciones** (decisión del usuario, opción 1): el pago y la venta no cambian nunca |
| 4 | Completar después | Un «Sin recibo» se puede completar al cerrar caja; un número ya puesto **no se cambia** |
| 5 | Alcance | Cobro de una cuenta con «Tarjeta (manual)» y saldar un fiado con «Tarjeta (manual)», en la tablet |
| 6 | Esquema | De la versión 15 a la 16, con una migración que no borra nada |

## 3. Al cobrar

- «Tarjeta (manual)» (en el cobro de la cuenta y al saldar un fiado) pide, antes de cobrar:

  ```
  Tarjeta (manual) · 23,50 €
  Nº de operación del recibo
  [ 123456          ]        (teclado numérico)
  [Sin recibo]   [Cancelar]   [Cobrar]
  ```

  - «Cobrar» solo se activa con un número válido: **solo dígitos, de 1 a 20**. Se guardan sin espacios.
  - «Sin recibo» cobra igual, sin número, y deja el cobro marcado.
  - El resto del cobro no cambia: mismo permiso, mismo PIN del encargado si hace falta, sin cajón, misma
    transacción. El número (si lo hay) se guarda **en la misma transacción** que la venta o el pago del fiado.
- Ticket: «Pagado con tarjeta · Op. 123456». Sin número: «Pagado con tarjeta». La reimpresión (COPIA) enseña el
  número que haya en ese momento.
- Justificante de saldar un fiado: lleva «Op. 123456» si se escribió al cobrar. Sus datos se congelan al
  guardarlo (la copia sale idéntica al original), así que un número completado después **no** aparece en su
  reimpresión; se ve en la lista del cierre.
- Registro: el evento del cobro (`COBRO_TARJETA_MANUAL` y el de saldar) lleva el número o «sin recibo».

## 4. Al cerrar caja

- Nuevo paso **«Cobros con tarjeta»** en «Cerrar caja», después del aviso de cuentas abiertas y **antes del
  recuento** del efectivo (que sigue a ciegas). Solo sale si en el turno hay algún cobro con «Tarjeta
  (manual)» (de cuentas o de fiados).

  ```
  Cobros con tarjeta del turno
  14 cobros · 412,30 €          ← para comparar con el cierre del datáfono

  Sin recibo (2)
    21:14  T-000123   23,50 €   [Añadir nº]
    22:02  Fiado Lola 15,00 €   [Añadir nº]
  Con número
    20:05  T-000118   12,00 €   Op. 482913
    …
                                [Volver]  [Seguir al recuento]
  ```

  - Arriba, el **número de cobros y el total**, para compararlos con el resumen del datáfono.
  - Los «Sin recibo» primero y destacados; después el resto por hora.
  - «Añadir nº» abre el mismo campo (solo dígitos, 1 a 20) y lo guarda con quién y cuándo, y su evento en el
    Registro. Un número ya puesto se ve pero no se cambia.
  - Puede añadirlo quien tenga el permiso **`COBRAR`** (el mismo que pudo escribirlo al cobrar). Si quien está en
    la caja no lo tiene, el botón no sale: no se pide PIN a mitad del cierre.
  - «Seguir al recuento» no exige completar nada: lo que quede sin número sale en el Z.
- **Z impreso**: el total de tarjeta como hoy y una línea «Sin nº de operación: 2» si queda alguno (sin la línea
  si son 0). El Informe X igual.

## 5. Datos

Esquema de la versión 15 a la 16, sin borrar nada:

- Tabla nueva `card_op_refs`: `id`, `origin` (`SALE` o `FIADO_PAYMENT`), `origin_id` (id de la venta o del
  movimiento de fiado), `op_ref` (texto, nulo = «Sin recibo»), `ts`, `employee_id`.
  - Al cobrar se inserta una fila: con número o con `op_ref` nulo.
  - «Añadir nº» inserta **otra** fila con el número para el mismo origen.
  - El número vigente de un cobro es el de la última fila con `op_ref` no nulo; si no hay, es «Sin recibo».
  - No se inserta una fila con número para un origen que ya tiene número (lo impide el caso de uso, en la
    transacción).
- `sales` y los movimientos de fiado no cambian. `SinBorradosTest` no admite borrados nuevos.
- Los cobros con «Tarjeta (manual)» anteriores a la versión 16 no tienen fila: cuentan como «Sin recibo» en la
  lista si son del turno abierto al instalar; los de turnos cerrados no se tocan.

## 6. Casos raros

| Caso | Qué pasa |
|---|---|
| Número con espacios o guiones | Se quitan los espacios; con cualquier otro carácter, no se activa «Cobrar» |
| Dos cobros con el mismo número | Se admite (puede ser otro día del datáfono); no se avisa en esta entrega |
| Completar un «Sin recibo» dos veces | La segunda vez el botón ya no está; si llegara a la vez, gana la primera |
| Cobro con tarjeta (manual) en un turno ya cerrado | No sale en el cierre; se ve en Tickets como hoy |
| Cancelar en el campo del número | No cobra; la cuenta sigue abierta |
| El móvil | Los móviles no cobran: nada cambia en ellos |

## 7. Pruebas

### 7.1 Automáticas

- Dominio: validación del número; número vigente con varias filas; recuento de cobros, total y «sin recibo»
  del turno.
- Casos de uso: cobrar y saldar con número y sin recibo (misma transacción, Registro); completar un «Sin recibo»
  (con permiso, Registro, no dos veces); el número ya puesto no se cambia.
- Datos: migración 15 → 16 y la cadena completa; ninguna sentencia de borrado nueva.
- Pantallas: el campo en el cobro y al saldar, «Cobrar» desactivado con número inválido, el paso del cierre con
  el total y los «Sin recibo» primero, el Z y el X con la línea nueva, el ticket con «Op.».

### 7.2 En el bar

Con la caja de pruebas. Cobrar imprime el ticket (sin abrir el cajón con tarjeta) y el cierre imprime el Z:
se avisa antes.

| # | Prueba |
|---|---|
| 1 | Cobrar una cuenta con «Tarjeta (manual)» y número: el ticket dice «Op. …» |
| 2 | Cobrar otra con «Sin recibo» y saldar un fiado con tarjeta y número |
| 3 | Cerrar caja: el paso enseña 3 cobros con su total, el «Sin recibo» primero; completarlo |
| 4 | El Z sin la línea «Sin nº de operación» (todo completado); repetir dejando uno sin número y ver la línea |
| 5 | Instalar encima de una caja con esquema 15 |

## 8. Documentación

`docs/runbook.md` (cobrar con tarjeta manual y el número; el paso del cierre; qué hacer si no cuadra),
`docs/modelo-datos.md` (esquema 16), `docs/funciones.md` y `docs/planificacion.md` (fase 6 en tres entregas;
esta, en curso).

## 9. Fuera de esta entrega

El cobro integrado (entrega 2) y Comercia (entrega 3); consultar cobros de días anteriores para cuadrar con el
banco; avisar de números repetidos; foto del recibo; cobro con tarjeta en el móvil.

## 10. Decisiones del asistente

- Campo de solo dígitos, de 1 a 20: los recibos del datáfono dan un número; el teclado numérico es más rápido.
- El paso del cierre va **antes del recuento**, para no mezclarlo con el recuento a ciegas del efectivo, y no
  bloquea: lo que falte sale en el Z.
- Los cobros manuales anteriores a la versión 16 del turno abierto cuentan como «Sin recibo», para que el
  primer cierre tras instalar no esconda nada.
- La reimpresión del ticket enseña el número vigente aunque se completara después del cobro; el justificante
  del fiado, no, porque sus datos se congelan para que la copia sea idéntica.
- «Añadir nº» con el permiso `COBRAR` y sin PIN a mitad del cierre: quien puede cobrar podía haberlo escrito al
  cobrar, y pedir PIN en medio del cierre complica el paso sin proteger nada.
