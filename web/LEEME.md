# La web de un bar

Portada, carta y aviso legal, en HTML, CSS y JavaScript sin dependencias. La carta se actualiza sola con lo que envía la caja.

| Dónde | Qué |
|---|---|
| `generar.py` | Genera la web de un bar a partir de una carpeta con sus datos |
| `carta/carta.js`, `carta/carta.css` | La carta al día. `generar.py` los mete dentro de `carta/index.html` |
| `carta/recibir.php`, `.htaccess`, `clave.ejemplo.php` | Lo que recibe la carta en el servidor |
| `herramientas/clave.py` | Crea la clave con la que firma la caja |
| `pruebas/` | Las pruebas, y `bar-inventado`, un bar de ejemplo completo |

## Generar

```
python web/generar.py CARPETA_DEL_BAR CARPETA_DE_SALIDA
```

Escribe `index.html`, `carta/index.html`, `aviso-legal/index.html` y la imagen de la portada. No sube nada ni toca los
ficheros del receptor. Si faltan datos del titular lo dice y sale con 3: esa web no se publica.

La dirección `/carta/` no se cambia: es la del QR impreso.

`carta/index.html` lleva dentro el hash de su propio código (CSP). Hay que subirla tal cual sale: si algo la modifica
(un plugin que minimiza, un editor), el navegador no ejecuta el JavaScript y queda la carta de reserva sin estilo.

## La carpeta del bar

Va fuera del repositorio. Ficheros en UTF-8.

### `bar.json`

| Campo | Para qué |
|---|---|
| `nombre`, `pueblo`, `lema` | Título y portada |
| `descripcion`, `descripcionCarta` | Lo que enseñan los buscadores, de la portada y de la carta |
| `calle`, `localidad` | Dirección, en dos líneas |
| `telefono`, `telefonoEnlace` | Como se lee y como se marca (`+34…`) |
| `mapa` | Dirección completa del enlace al mapa |
| `horario` | Horario del bar, por líneas. Sale en la portada y, con el bar cerrado, en la carta |
| `horarioPortada` | Opcional: más líneas, solo en la portada |
| `avisoCocina` | Las líneas fijas de encima de la carta |
| `alojamiento` | Quién aloja la web, para el aviso legal |
| `imagen` | Opcional: `fichero` (en esta carpeta), `alt`, `ancho` y `alto` |

Una línea es un texto, o `["Rótulo:", "texto"]` para que el rótulo salga en negrita.

### `reserva.json`

La carta que se ve cuando no hay otra: sin JavaScript, si la caja nunca ha enviado nada, si se ha apagado el envío o si
`carta.json` está dañada. Lleva precios y nunca dice qué hay disponible.

```json
{"fecha": "2026-12-31", "familias": [{
  "nombre": "Entrantes",
  "id": "entrantes", "corto": "Entrantes", "titulo": "Para ir abriendo boca",
  "nota": "Debajo del título.", "notaFinal": "Al final del apartado.",
  "productos": [{"nombre": "Croquetas", "descripcion": "De puchero",
                 "formatos": [{"nombre": "Tapa", "centimos": 400}]}]
}]}
```

- `fecha` es el día de los precios. Se ve arriba, antes de los platos, cuando la que hay a la vista es la de reserva:
  «Carta actualizada el 31/12/2026». Con la carta de la caja lleva también la hora del último envío. Es obligatoria, salvo en una `carta.json` recibida, que trae su propia hora en `generada`.
- Solo son obligatorios además `nombre` y `productos`, y en cada producto `nombre` y `formatos`.
- `nombre` tiene que ser **el mismo que en la caja**. Así, cuando llega la carta de la caja, ese apartado conserva su
  `titulo`, su nombre en el menú (`corto`), su `id` y sus notas. Una familia que no esté aquí sale con el nombre de la caja.
- Una `carta.json` recibida vale como reserva: se ignoran los estados, los alérgenos y lo de fuera de carta.
- Si dos familias se llaman igual, cada una necesita su `id`.
- Los alérgenos no salen en la reserva, porque nadie los mantiene al día: queda el aviso de consultar.

**Cuándo hay que rehacerla**, con su fecha nueva, y volver a subir `carta/index.html`:

- al cambiar precios o platos en la caja, para que quien vea la reserva no lea los de antes;
- antes de pulsar «Dejar de enviar» en la caja: desde ese momento la reserva es la única carta que se ve.

### `titular.txt`

Los datos del titular para el aviso legal, y solo aquí. Nunca en git.

```
Nombre completo: …
NIF: …
Correo: … (opcional)
```

## Cómo se ve la carta

| Situación | La página |
|---|---|
| Agotado, cocina cerrada, no es su hora | En gris y con texto: «Agotado hoy», «Cocina cerrada», «Ahora no» |
| Bar cerrado | «Ahora estamos cerrados» y el horario. Ningún plato marcado y sin sugerencias |
| Más de 15 minutos sin noticias de la caja | La última carta, con precios y la fecha y hora en que llegó, sin estados ni sugerencias y con «Consúltanos» en todos los alérgenos |
| Sin `carta.json`, apagada, dañada o de otra versión | La carta de reserva, con la fecha de sus precios |

- «Sugerencias del día» son los platos de la familia con `fueraDeCarta`, se llame como se llame.
- Los formatos Tapa, Plato y Ración salen en columnas si algún plato del apartado tiene más de uno y no hay otros. Si no, en lista.
  «Unidad» y «Plato» no se escriben cuando son el único formato.
- La antigüedad es la cabecera `Date` menos `Last-Modified`, no la hora del móvil. Si el servidor no manda alguna de
  las dos, la página no dice qué hay disponible.

## Probar

```
python web/pruebas/probar_pagina.py [--capturas CARPETA]
```

Necesita Chrome o Edge instalado. Genera el bar inventado en una carpeta temporal, lo sirve en 127.0.0.1 y abre un
navegador sin ventana y con perfil propio.
