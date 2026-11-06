# Fase 4, entrega 1: turno y arqueo

Fecha: 2026-11-05. Primera entrega de la fase 4 (caja y empleados) de `docs/planificacion.md`.

## 1. Objetivo

Cerrar la caja cada día con un recuento, un descuadre visible y explicado, y un informe Z que no se
puede cambiar. Es la base de las entregas siguientes de la fase.

## 2. Alcance

La fase 4 va en cuatro entregas, cada una con su spec y su PR:

| Entrega | Contenido |
|---|---|
| **1. Turno y arqueo** (esta) | Abrir con fondo, movimientos de caja, cierre con recuento ciego y descuadre, informes X y Z, jornada de negocio |
| 2. Roles y permisos | Qué puede hacer cada rol en la tablet y en el móvil; ventas por camarero |
| 3. Fichaje | Entrada y salida de la jornada, temporales con vigencia, correcciones con motivo, exportación |
| 4. Fiado | Cuentas de cliente, cobro «a cuenta» y saldo posterior |

Fuera de la fase 4: la factura rectificativa por devoluciones va con la fase fiscal (8).

## 3. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Turnos | **Uno por jornada**: se abre al empezar el día y se cierra al terminar |
| 2 | Fondo | **Fondo fijo**: al cerrar se retira lo recaudado y se deja siempre el mismo cambio, que fija el encargado |
| 3 | Cobrar sin caja | Al cobrar o abrir el cajón sin turno, la tablet **pide abrir la caja** en ese momento. Mesas, comandas, precuenta y comanderas funcionan sin caja abierta |
| 4 | Arqueo | **Ciego**: se cuenta sin ver lo esperado |
| 5 | Propinas | Van a un bote aparte: la caja no las trata |
| 6 | Cálculo | **Lo esperado se calcula de las ventas y los movimientos del turno** al pedirlo. Al cerrar se guarda una foto fija que ya no cambia |
| 7 | Cerrar | Solo el encargado, con su PIN |
| 8 | Caja olvidada | No se cobra hasta que el encargado la cierre, con su PIN |
| 9 | Ventas por camarero | Fuera de esta entrega (entrega 2) |

## 4. El día a día

### 4.1 Abrir la caja

- Se abre desde el botón **Caja** de la Sala, o sola al primer cobro o apertura del cajón sin turno.
- La tablet muestra el **fondo fijo** («Comprueba que hay 150,00 € de cambio») con **Es correcto**.
  Si no coincide, se escribe lo que hay y un motivo; queda apuntado y ese es el fondo del turno.
- Mientras el encargado no haya fijado el fondo, al abrir se escribe lo que hay, sin comparar.
- Abrir la caja lo puede hacer cualquiera; queda quién y cuándo.
- La **jornada de negocio** del turno es la fecha de su apertura, contando desde la **hora de inicio
  de jornada** (por defecto 06:00): un turno abierto a las 02:00 del día 5 es de la jornada del día 4.

### 4.2 Movimientos de caja

- Botón **Movimiento de caja** dentro de **Caja**: **Entrada** o **Salida**, importe y motivo de una
  lista fija, con nota si el motivo es «Otro». Abre el cajón.
- **Entradas:** Cambio, Reposición de fondo, Otro.
- **Salidas:** Pago a proveedor, Retirada a caja fuerte, Otro.
- Una **salida** pide el PIN del encargado. Una entrada, no.
- Abrir el cajón sin cobrar **no cambia**: pide el PIN del encargado y un motivo, y ahora además queda
  en el turno.
- Sin caja abierta, **Movimiento de caja** pide abrirla antes.

### 4.3 Informe X

**Caja › Informe X**, con el PIN del encargado: el mismo contenido que el Z (§5.3), a esa hora y sin
arqueo ni cierre. Se imprime en la impresora de caja y no se guarda.

## 5. Cerrar la caja

**Caja › Cerrar caja**, con el PIN del encargado.

### 5.1 Pasos

1. **Cuentas abiertas:** si hay mesas o cuentas de barra sin cobrar, se enumeran y se avisa. Se puede
   cerrar igualmente: esas cuentas no cuentan en este turno y se cobrarán en el siguiente.
2. **Recuento ciego:** se escribe lo contado por billetes y monedas (500, 200, 100, 50, 20, 10 y 5 €;
   2 y 1 €; 50, 20, 10, 5, 2 y 1 céntimos), o directamente el total. Todavía no se ve lo esperado.
3. **Resultado:** fondo + ventas en efectivo + entradas − salidas = esperado; contado; descuadre =
   contado − esperado, como «Sobran» o «Faltan». Con descuadre distinto de cero, **motivo obligatorio**
   de una lista fija (Cambio mal dado, Venta sin cobrar, Entrada o salida sin apuntar, Error al contar,
   Otro) y nota opcional, obligatoria con «Otro».
4. **Retirada:** «Retira X € y deja el fondo de 150,00 €». Si lo contado no llega al fondo, lo avisa.
5. **Confirmar:** se guarda el cierre entero de una vez (turno, recuento, motivo y Z) y se imprime el Z.
   Volver atrás antes de confirmar no guarda nada.

### 5.2 Lo que no cambia después

El turno cerrado, su recuento y su Z **no se pueden modificar ni borrar**. Un error se explica en el
motivo o se corrige en el turno siguiente con un movimiento.

### 5.3 Contenido del Z

- Número de Z correlativo (**Z-0001**, Z-0002…), jornada, apertura y cierre (hora y quién).
- Ventas: total, número de tickets, primer y último ticket, desglose del IVA.
- Por forma de pago (hoy solo efectivo; la tarjeta llegará en la fase 6), por familia y por zona.
- Invitaciones (número e importe a precio de carta) y anulaciones (número e importe).
- Aperturas del cajón sin cobro, con su motivo.
- Entradas y salidas, con su motivo.
- Arqueo: fondo, esperado, contado, descuadre y motivo.

### 5.4 Consulta

**Tickets › Cierres**: lista de los Z por jornada, para ver uno y **Reimprimir**.

## 6. Casos raros

| Caso | Qué pasa |
|---|---|
| Caja abierta de otra jornada | Al cobrar o abrir el cajón: «Hay una caja sin cerrar del día 4: ciérrala antes». No se cobra hasta que el encargado la cierre. Su Z es de su jornada |
| Tablet reiniciada | El turno sigue abierto. Un recuento a medias se pierde |
| Corte de luz al cerrar | El cierre se guarda entero o no se guarda |
| Impresora caída al imprimir el Z | El Z ya está guardado; se reimprime desde Tickets › Cierres |
| Ventas anteriores a esta versión | Siguen sin turno y no entran en ningún Z |
| Cobro de una cuenta abierta antes de cerrar la caja | Cuenta en el turno en el que se cobra |

## 7. Gestión

Pestaña nueva **Caja**, con el PIN del encargado como el resto de Gestión:
- **Fondo fijo**, en euros.
- **Hora de inicio de jornada**, por defecto 06:00.

Cada cambio queda en el Registro.

## 8. Datos

Esquema de Room de la versión 8 a la 9, con una migración que no borra nada:
- `cash_shifts`: jornada de negocio, quién abre y quién cierra, número de Z, motivo y nota del descuadre.
  Las columnas de totales que ya existen guardan la foto del cierre.
- Tablas nuevas: movimientos de caja (tipo, importe, motivo, nota, quién, cuándo, turno), recuento del
  cierre (por denominación) y el Z guardado (su contenido, para reimprimir igual).
- `sales.shift_id`: cada venta nueva apunta a su turno. Un cobro sin turno abierto no es posible.
- Ajustes nuevos: fondo fijo y hora de inicio de jornada.
- Los motivos son listas fijas de la app, como los de anulación.

Todo lo de la caja va al Registro: abrir, movimientos, aperturas del cajón, X, cierre y reimpresiones.

## 9. Pruebas

### 9.1 Automáticas

- Cálculo de lo esperado y del descuadre, con ventas, entradas y salidas; ventas de otros turnos fuera.
- Jornada de negocio con la hora de inicio (madrugada y cambio de hora).
- No abrir dos turnos; no cobrar sin turno; caja de otra jornada bloquea el cobro.
- Cierre atómico: todo o nada.
- Migración 8 → 9 sobre una base con ventas, sin perder datos.
- Contenido del X y del Z, numeración correlativa del Z.
- Recuento por denominaciones y por total.
- Pantallas: apertura, movimiento, recuento ciego (sin cifra esperada visible), resultado y retirada.

### 9.2 En el bar

Con la caja de pruebas y su impresora. **Imprime y abre el cajón**: se avisa antes.

| # | Prueba |
|---|---|
| 1 | Abrir la caja al primer cobro, con el fondo correcto y con uno distinto |
| 2 | Cobrar, una entrada y una salida con PIN |
| 3 | Informe X impreso |
| 4 | Cerrar con descuadre: recuento ciego, motivo, retirada y Z impreso |
| 5 | Caja sin cerrar al día siguiente: bloquea el cobro hasta cerrarla |
| 6 | Reimprimir un Z desde Tickets › Cierres |

## 10. Documentación

- `docs/modelo-datos.md`: tablas y columnas nuevas.
- `docs/runbook.md`: abrir y cerrar la caja, movimientos, caja olvidada, descuadres.
- `docs/funciones.md`: turno y arqueo.
- `docs/planificacion.md`: estado de la fase 4.
