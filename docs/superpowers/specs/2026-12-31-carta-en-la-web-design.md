# Carta en la web, al día desde la caja (diseño)

> **Estado:** aprobado el 2026-12-31 y programado: 0.11.0, esquema 19, pendiente de publicar ([plan](../plans/2026-12-31-carta-en-la-web.md)).
> La validación real, con la release en el emulador y una carpeta de pruebas del servidor, terminó a las 23:05 de ese día: la carta caduca a
> los 15 minutos, se recupera sola y «Dejar de enviar» funciona. **Sin probar:** la tablet real con la pantalla apagada.

## Para qué

Quien abre la carta con el QR ve los precios de la caja, qué está agotado y qué hay hoy fuera de carta. El encargado
no mantiene dos cartas: cambia la de TizaPOS y la web le sigue.

**No es objetivo:** pedir o pagar desde la web, reservas, enseñar existencias ni ver ventas desde fuera.

**Sería un fracaso** que el bar dejase de cobrar porque falla la web, que saliese un dato que no es de la carta, o que
un plato sin revisar pareciese no tener alérgenos.

## Lo decidido

| Tema | Decisión | Quién |
|---|---|---|
| Conexión | La caja envía la carta por HTTPS a la web del bar | Usuario |
| Agotados | Se ven en la carta, marcados | Usuario |
| Fuera de carta | La web enseña los platos fuera de carta disponibles | Usuario |
| Bebidas | No salen en la web de este bar | Usuario |

Descartado: subir por SSH (la clave de la tablet permitiría cambiar toda la web) y un servicio externo en tiempo real
(otra cuenta y otro proveedor).

**Por confirmar con el dueño:** en noviembre pidió «nada en la nube». Esto es una excepción limitada a datos que ya
están en la carta de papel.

## En la caja

### Fuera de carta
- Es un producto normal, con su familia, precio, IVA, puesto y pase. Así el ticket, la comanda, el stock y el registro
  fiscal funcionan sin nada especial.
- La ficha tiene **«Fuera de carta»**. Un producto así solo se puede pedir los días que se ofrece.
- **«Ofrecer hoy»** lo activa hasta las 6:00 siguientes, la misma regla que «Agotado». Al día siguiente no aparece
  solo: hay que volver a ofrecerlo. La ficha se conserva y no se vuelve a escribir.
- En la tablet y en los móviles salen los primeros, en una familia **«Fuera de carta»** que solo existe si hay alguno.
  La calcula la caja, así que no cambia el protocolo con los móviles.
- Lo ofrece el encargado. Se apunta en el Registro.

### Otros datos nuevos
- **Descripción** del producto, opcional: «Carne de buey, rulo de cabra…».
- **«Se ve en la web»** por familia.
- **«Alérgenos revisados»** por producto. Sin esa marca, la web dice «Consúltanos», nunca una lista vacía. Si después
  cambian los alérgenos, la marca se conserva porque quien los cambia los está revisando.

### Gestión › Carta en la web
Apagada de fábrica. Pide la dirección y la clave, prueba la conexión y enseña la última carta enviada con su hora.
«Dejar de enviar» retira de la web lo disponible y deja la carta fija. La clave va cifrada en el aparato, fuera de la
base y de las copias, como la del datáfono. **Un bar de ejemplo y la app de pruebas no pueden enviar.**

### Qué se envía
Nombre de familia y producto, descripción, formatos y precios, alérgenos revisados, si está disponible y por qué no
(agotado o cocina cerrada), los platos fuera de carta de hoy y la hora. **La lista es cerrada**: una prueba comprueba
que no salen costes, existencias, ventas, clientes, empleados ni identificadores internos.

### Cuándo
- Al cambiar algo de lo anterior, agrupando los cambios de 3 segundos.
- Cada 5 minutos aunque no cambie nada, para que la web sepa que la caja sigue viva.
- Si falla, reintenta con esperas crecientes y manda solo la última carta, no las intermedias.
- Va aparte del cobro: ningún error de la web para una venta, una comanda ni una impresión.

## En la web

Dos ficheros más junto a la carta: uno que recibe y otro con la clave, que no se puede leer desde fuera.

- Cada envío va firmado (HMAC-SHA256) con un número creciente: no se puede falsificar ni repetir uno antiguo.
- Se comprueban el tamaño y la forma de los datos antes de sustituir la carta, y se sustituye de una vez.
- La clave solo sirve para cambiar esa carta. Los textos se pintan siempre como texto, nunca como código.
- La página pregunta cada 30 segundos mientras está a la vista. Sin JavaScript, o si falla, queda la carta fija.

### Lo que ve el cliente

```
Fuera de carta hoy
  Rabo de toro en salsa            12,00 €
  Tarta de queso casera             4,00 €   Agotado hoy

Carnes                     Tapa  Plato  Ración
  Carne con tomate         4,00   8,00   16,00
  Secreto ibérico          Agotado hoy
```

| Situación | La web |
|---|---|
| Agotado | En gris y con el texto «Agotado hoy», no solo con el color |
| Cocina cerrada | Aviso arriba, y los platos de cocina marcados como no disponibles |
| Bar cerrado | «Ahora estamos cerrados», con el horario |
| Más de 15 minutos sin noticias de la caja | La última carta con precios y su fecha, sin decir qué hay, sin los de fuera de carta y con «Consúltanos» en los alérgenos |
| Nunca ha recibido nada | La carta fija de hoy |

## Base de datos (esquema 19)

Columnas nuevas, sin tocar datos: descripción, fuera de carta, ofrecido hasta y alérgenos revisados en productos; «se
ve en la web» en familias. Las copias de la 0.10.0 se tienen que poder importar.

## Pruebas que no pueden faltar
- La lista cerrada de datos enviados.
- Un corte de internet durante un cobro no lo retrasa ni lo cambia.
- Firma falsa, envío repetido y envío antiguo: rechazados.
- Agotado, cocina cerrada y fuera de carta caducado a las 6:00, con el cambio de hora.
- Migración del 18 al 19 y copia de la 0.10.0 importada, ensayadas en el emulador.

## Antes de conectarla en el bar
1. Sí del dueño a que esos datos salgan a la web.
2. Horario, precios y alérgenos de verdad en la tablet. Hoy hay datos de prueba.
3. Acceso al servidor para instalar los dos ficheros. Después ya no hace falta.
4. Avisar a quien lleva el servidor de que no borre esos ficheros.

## Orden propuesto
1. **Fuera de carta, descripción y alérgenos revisados** en la caja: sirve aunque no haya web.
2. **El envío y la parte del servidor**, probados con una web de prueba en el PC.
3. **La carta de la web**, con todas las situaciones de la tabla.
4. **Instalación en el servidor y en la tablet**, cada una con su confirmación.
