# Funciones

Comportamiento por pantalla: qué hace, qué pasa en los bordes y qué no puede
fallar. Un TPV se juzga por los casos raros, no por el camino feliz.

## Venta

### Abrir venta

Al abrir la pantalla se carga el turno activo. Si no hay ninguno, se puede
cobrar igual pero queda **marcado como venta sin turno** y aparece un aviso:
sin turno no hay arqueo posterior.

### Añadir producto

- Un toque en la carta añade una unidad.
- Tocar de nuevo **suma otra unidad** en lugar de crear una segunda línea. Nadie
  quiere tres líneas de "1 cerveza".
- El precio y el tipo de IVA vienen del producto **en el momento de añadirlo** y
  quedan congelados en la línea.

### Cambiar cantidad

- `+` y `−` sobre la línea.
- A `−` en cantidad 1 se **elimina la línea**, con opción de deshacer.
- Editar cantidad desde el teclado solo para cifras grandes; el `+`/`−` cubre el
  95 % de los casos y es más rápido.

### Descuento

- Descuento por línea o a toda la venta.
- El reparto del descuento entre líneas **redondea a céntimos y la diferencia va
  a la última línea**. Si no, el total del carrito no coincide con la suma de sus
  líneas, y ese descuadre aparece en el arqueo.

### Cobrar

```
1. El usuario pulsa COBRAR
2. Se elige el método de pago
3. Si es efectivo → importe recibido → cálculo del cambio
4. En una sola transacción de Room:
     · se insertan la venta y sus líneas
     · se descuenta el stock
     · se escribe la fila en la outbox
5. Se imprime
6. Se muestra el cambio y se limpia el carrito
```

**El paso 4 es una sola transacción.** Si el stock se descuenta y la venta no se
guarda, aparece un producto fantasma que alguien tiene que corregir a mano. Si la
venta se guarda y el stock no, se puede vender producto que no hay. Las dos
cosas o ninguna.

### Si falla la impresión

La venta **ya está guardada**. Se ofrece reimprimir desde el menú de tickets
pendientes. Un ticket de más es un problema menor; una venta perdida no se
recupera.

### Venta anulada

Solo con el turno abierto y antes del cierre fiscal. Se marca `status =
ANULLED`, **no se borra**: el histórico tiene que mostrar que existió.

## Escáner

- Antirrebote de 1,5 s por código.
- Código desconocido → aviso con sonido, **no** texto en pantalla. El error tiene que
  notarse sin mirar la pantalla.
- Modo continuo para producto suelto.
- El escaneo **no cobra**: añade al carrito como un toque más.

## Inventario

- Lista con búsqueda por nombre y por código.
- Ajuste de stock con motivo (entrada, merma, corrección). **Toda corrección
  deja rastro** con usuario y hora.
- Aviso cuando `stock <= min_stock_alert`.
- Desactivar un producto no lo borra: los tickets antiguos deben seguir
  teniendo sentido.

## Caja

- Un solo turno abierto a la vez. Abrir un segundo devuelve error explícito.
- Cierre: se cuentan las monedas, se compara con el esperado y **el descuadre se
  muestra siempre**, aunque sea cero. Un cierre sin descuadre visible no sirve
  para detectar que el arqueo no se está haciendo.
- Entradas y salidas de caja con motivo obligatorio.
- El turno se puede reabrir si se cerró por error, dejando constancia.

## Configuración

- Datos del negocio (para el ticket).
- IP y puerto de la impresora. **Imprimir de prueba** es la herramienta número uno.
- Volumen y activar/desactivar del sonido de escaneo.
- Estado de la nube y de la cola de sincronización.
- **Nunca** se edita a mano una venta ni un registro fiscal desde aquí.

## Estados de hardware

Se muestran en la barra superior de todas las pantallas, siempre visibles:

| Indicador | Significado | Qué hacer |
|---|---|---|
| Impresora verde | Conectada y responde | Nada |
| Impresora ámbar | No responde, se reintentará | Avisar al cliente del retraso |
| Impresora roja | Inaccesible | Se cobra igual, se reimprime luego |
| Nube verde | Sincronizando | Nada |
| Nube ámbar | Con cola pendiente | Normal si dura poco |
| Nube roja | Sin conexión | **El bar sigue vendiendo** |

## La regla que atraviesa toda la aplicación

> **Ninguna operación puede impedir cobrar.** Fallar la impresión, la nube o la
> cámara degrada la información o la comodidad. Nunca el cobro.

Ver [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §7 y §14.