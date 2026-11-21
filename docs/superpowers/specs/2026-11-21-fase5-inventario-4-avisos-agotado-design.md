# Fase 5, entrega 4: avisos de stock y agotado propuesto

Fecha: 2026-11-21. Cuarta y última entrega de la fase 5 (inventario) de `docs/planificacion.md`. Sigue a
`2026-11-20-fase5-inventario-3-mermas-recuentos-design.md` (mermas y recuentos, esquema 15).

## 1. Objetivo

Que quien está en la caja **se entere** cuando un producto de stock baja de su mínimo o se acaba, sin tener
que entrar en Gestión › Stock, y que pueda **marcar agotados** los platos que lo gastan con un toque.

Hoy el mínimo solo pinta «Bajo mínimos» en la lista de Gestión › Stock, y el agotado solo lo marca una
persona a mano desde la cuenta.

Antigoal: que el sistema **bloquee una venta por su cuenta**. Las existencias del TPV van con retraso (las
ventas descuentan al cobrar, no al pedir) y pueden estar mal si falta apuntar una entrada; la entrega 2
decidió que una venta nunca se bloquea por el stock. Por eso el sistema **propone** el agotado y una persona
lo confirma.

## 2. Decisiones

| # | Tema | Decisión |
|---|---|---|
| 1 | Agotado | **Propuesto, no automático**: el aviso propone «Marcar agotado» y alguien lo confirma (decisión del usuario, opción B) |
| 2 | Dónde | **Insignia «Avisos (N)» en la barra de la sala** de la tablet, que abre la lista (decisión del usuario, opción A). Los móviles no la tienen |
| 3 | Cómo | **Calculados al momento** a partir de existencias, mínimos, escandallos y agotados; no se guardan (decisión del usuario, opción 1) |
| 4 | Esquema | Sin cambios: sigue la versión 15 |
| 5 | Descartar | No se descartan: el aviso se va solo cuando deja de hacer falta |
| 6 | Platos propuestos | Todos los platos de la carta (activos, de familia activa, **sin mirar la franja**) con algún formato activo cuyo escandallo lleve el producto, aunque solo lo lleve un formato (el agotado es por plato). Formato → plato es directo: cada formato es de un plato |
| 7 | Quitar agotado | Si un producto vuelve a estar por encima de 0 y un plato que lo gasta está agotado, se propone «Quitar el agotado» |
| 8 | Quién | Ver la insignia: cualquiera con sesión en la caja. Marcar o quitar desde el aviso: los mismos que hoy marcan agotados |

## 3. Los avisos

Se recalculan cada vez que cambia el libro de movimientos, los productos de stock, los escandallos, la carta
o los agotados vigentes. Solo cuentan los productos de stock **activos**.

### 3.1 Tipos

- **Sin existencias**: existencias ≤ 0 en un producto **que se vigila**: lo gasta algún plato (decisión 6) o
  tiene mínimo. Un producto a 0 que ningún plato gasta y sin mínimo no da aviso (por ejemplo, uno recién dado
  de alta sin existencia inicial): nadie ha pedido vigilarlo. Lista los platos que lo gastan que **no** están
  agotados, cada uno con su botón «Marcar agotado». Si todos ya están agotados, o el producto solo se vigila
  por su mínimo, el aviso sigue saliendo (sin botones) mientras esté a 0: sirve para pedir mercancía.
- **Bajo mínimo**: hay mínimo, existencias por debajo del mínimo y **por encima de 0** (si está a 0 sale como
  «Sin existencias», no dos veces). Informa, sin botones.
- **Hay otra vez**: existencias > 0 y algún plato que lo gasta tiene un agotado vigente. Lista esos platos con
  «Quitar el agotado». El agotado puede venir de cualquiera (un camarero, el encargado o este aviso): si se
  marcó a mano por otra razón (por ejemplo, falta otro ingrediente que no lleva stock), quien lo vea decide
  no quitarlo; por eso no se quita solo. No se proponen los platos que gastan **otro** producto de stock activo
  con existencias ≤ 0 (seguirían sin poder hacerse); si no queda ninguno, el producto no da «Hay otra vez».

Un producto con existencias > 0, por encima del mínimo y sin platos agotados no da aviso.

### 3.2 Textos

```
Avisos (3)

Sin existencias
  Cerveza barril · 0 L            [Marcar agotado: Caña]
Bajo mínimo
  Aceite de oliva · 0,33 L (mínimo 1 L)
Hay otra vez
  Harina · 6,2 kg                 [Quitar el agotado: Chuletillas de cordero]
```

- La cantidad, con la unidad y el formato de la lista de Stock (existencias negativas en rojo).
- Un botón por plato, con el nombre del plato.
- Orden: Sin existencias, Bajo mínimo, Hay otra vez; dentro, por nombre del producto.

### 3.3 La insignia

- En la barra de la sala de la tablet, junto a «Tickets» y «Gestión»: **«Avisos (N)»**, con N = número de
  productos con aviso. Con N = 0 **no sale**.
- Destacada (color de aviso) cuando hay algún «Sin existencias»; normal si solo hay «Bajo mínimo» o «Hay otra
  vez».
- Al tocarla se abre un diálogo con la lista y «Cerrar». Mientras está abierto se sigue recalculando: al
  marcar un agotado, su botón desaparece.
- No salta ni suena: solo cambia el número.

### 3.4 Marcar y quitar desde el aviso

- «Marcar agotado: X» hace lo mismo que «Marcar agotado» en la cuenta de la tablet: el mismo camino
  (`PuertoCuentaLocal.marcarAgotado`: a nombre de quien está en la tablet y con su rol), hasta las 6:00 siguientes, con el mismo
  permiso (`CartaVigente.puedeMarcarAgotado`: el encargado identificado en la tablet, o camareros si el ajuste lo permite) y el mismo
  evento en el Registro. Sin permiso, los botones **no salen** y el aviso se ve igual.
- «Quitar el agotado: X» llama a `PuertoCuentaLocal.quitarAgotado`, igual.
- Si el plato ya estaba agotado cuando se pulsa (otro lo marcó antes), no hace nada, como hoy.
- El agotado marcado así **no se quita solo** al entrar mercancía: lo propone el aviso «Hay otra vez».

## 4. Datos

Sin esquema nuevo. Los avisos se sacan de lo que ya hay:

- `StockRepository.observar()` (productos con existencias y mínimo).
- Escandallos por formato (`observar()`), con la carta (formato → plato, activos).
- Agotados vigentes (`observarVigentes`), que caducan a las 6:00: al cambiar de día se recalcula.

## 5. Casos raros

| Caso | Qué pasa |
|---|---|
| Producto sin mínimo con existencias > 0 | Sin aviso |
| Producto a 0 que no usa ningún plato | Sin mínimo, sin aviso (nadie lo vigila); con mínimo, «Sin existencias» sin botones |
| Existencias negativas | Como a 0: «Sin existencias», cantidad en rojo |
| Plato con dos formatos y solo uno lleva el producto | Se propone el plato entero; quien lo vea decide |
| Plato o formato de baja | No se propone |
| Producto de baja | Sin aviso |
| Plato agotado que gasta dos productos de stock: uno vuelve a > 0 y el otro sigue ≤ 0 | «Hay otra vez» no lo propone: sigue sin poder hacerse. Si no queda ningún plato que quitar, el producto sale como «Bajo mínimo» o sin aviso, según sus existencias (decisión del controlador en la revisión final) |
| Agotado vigente que caduca a las 6:00 | Desaparece de «Hay otra vez» y, si sigue a 0, vuelve a proponerse |
| Se marca el agotado desde la cuenta o un móvil | El aviso lo refleja al momento |
| Sin permiso para marcar agotados | Ve el aviso; el botón no está disponible |

## 6. Pruebas

### 6.1 Automáticas

- Dominio: cálculo de avisos (sin existencias, bajo mínimo, hay otra vez; sin duplicar; platos activos con
  formato activo; productos de baja fuera; orden).
- Caso de uso: se recalcula al cambiar existencias, escandallos y agotados; marcar y quitar con los permisos
  de hoy.
- Pantalla: insignia con N, sin insignia con 0, destacada con «Sin existencias», diálogo con botones, botón
  que desaparece al marcar.

### 6.2 En el bar

Con la caja de pruebas. Cobrar imprime el ticket y puede abrir el cajón: se avisa antes.

| # | Prueba |
|---|---|
| 1 | Bajar un producto por debajo de su mínimo (merma a mano): sale «Avisos (1)», «Bajo mínimo» |
| 2 | Llevar la cerveza de barril a 0 (merma o cobro): «Sin existencias», insignia destacada, «Marcar agotado: Caña»; marcarla y ver la Caña agotada en la cuenta |
| 3 | Entrada de mercancía: «Hay otra vez», quitar el agotado y ver la Caña disponible |
| 4 | Con todo en orden, la insignia no sale |

## 7. Documentación

`docs/runbook.md` (los avisos y qué hacer con cada uno; «Bajo mínimos» ya avisa), `docs/funciones.md`,
`docs/modelo-datos.md` (sin esquema nuevo; el agotado sigue siendo de una persona) y `docs/planificacion.md`
(entrega 3 hecha; esta, en curso; la fase 5 hecha al terminar).

## 8. Fuera de esta entrega

Agotado automático sin confirmación, avisos en los móviles, notificaciones del sistema o sonidos, historial
de avisos, pedidos a proveedores, aviso por consumo previsto (lo pedido sin cobrar) y mínimos por formato.

## 9. Decisiones del asistente

- Platos propuestos (decisión 6): el plato entero aunque solo un formato lleve el producto, porque el agotado
  es por plato; la persona decide.
- Sin botón de descartar (decisión 5): un aviso descartable acaba ignorado, y desaparece solo al resolverse.
- «Hay otra vez» propone, no quita solo, para no deshacer un agotado marcado a mano por otra razón.
- La insignia cuenta productos, no platos, y no salta ni suena: no corta el servicio.
- Solo se vigilan a 0 los productos que gasta algún plato o que tienen mínimo, para que un producto recién
  dado de alta sin existencias no llene la insignia.
- Los platos se proponen sin mirar la franja: si se acaba la cerveza a mediodía, la Caña de la cena también.
- Sin permiso para marcar agotados, los botones no salen (en vez de salir desactivados).
