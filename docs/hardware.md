# Hardware

> Los números de serie, de comercio y las fotos de los equipos están en `PRIVATE/`,
> que no se versiona. Aquí solo figuran modelos y referencias comerciales.

## Inventario

### Equipos comprados a Tiller Systems (2023)

| Referencia | Dispositivo | Estado |
|---|---|---|
| TI-C31CK50191 | Impresora Epson TM-m30III | **Integrado** (barra) |
| TI-ECD330B-BLK | Cajón portamonedas APG ECD330B (negro) | **Integrado** |
| TI-900602005 | SumUp Air, lector de tarjetas | Fuera de producción |
| TI-890020 | Soporte iPad SumUp | No se usa |

**Por qué el SumUp Air queda fuera de producción:** el dueño no tiene cuenta SumUp
y no quiere depender de SumUp para cobrar. No es un problema técnico: SumUp
publica un SDK de Android que admite el Air. Un lector SumUp solo cobra con una
cuenta SumUp; no se puede reutilizar con otro proveedor ni con otro firmware.
Ver [ADR 0003](adr/0003-cobro-con-tarjeta.md).

**Por qué el soporte de iPad no se usa:** el Core es una tablet Android, y el
soporte de tablet ya existe por separado.

### Otros equipos

| Dispositivo | Estado |
|---|---|
| Datáfono **Ingenico AXIUM DX4000** (CaixaBank, operado por Comercia Global Payments) | **Producción.** Integración con la InStore Payment API pendiente de la apiKey ([ADR 0003](adr/0003-cobro-con-tarjeta.md)) |
| Impresora de cocina **Epson TM-U220IIB (142)** | **Por comprar** |
| Tablet Android (TPV Core) | Existente |
| Móviles Android (comanderas) | Los que dé de alta el gerente |
| Router Wi-Fi del bar | Existente. Pasa a ser infraestructura crítica |
| SAI para router y Core | **Recomendado**, por decidir |

## Topología

El **TPV Core** (tablet de barra) es el único que habla con las impresoras y el
datáfono. Las comanderas solo hablan con el Core. Ver
[ADR 0002](adr/0002-core-y-comanderas.md).

```
 Comanderas ──Wi-Fi──► TPV Core ──TCP 9100──► Epson TM-m30III (barra) ──RJ-11──► Cajón APG
                          │
                          ├──TCP 9100──► Epson TM-U220IIB (cocina)
                          │
                          └──HTTPS :3000──► Datáfono DX4000
```

### Enrutado por puesto de preparación

Cada producto pertenece a un **puesto** (cocina o barra), y cada puesto tiene una
impresora principal y una de respaldo:

| Puesto | Imprime | Impresora | Respaldo |
|---|---|---|---|
| Cocina | Comandas de comida, por pase | TM-U220IIB | TM-m30III (barra) |
| Barra | Comandas de bebida, precuentas, tickets | TM-m30III | — |

Si la impresora de cocina no responde tras los reintentos, queda caída y el Core
manda sus comandas a la de barra, con la cabecera «RESPALDO · PARA COCINA».
Cuando vuelve a responder, el sondeo de cada 30 s la recupera sola.

### Rollo de 58 mm en la barra (TM-m30III)

La TM-m30III imprime sobre un cabezal de 80 mm. Con un rollo de 58 mm y su adaptador
(centrado en el carro) se elige **33 columnas** en Gestión → Impresoras. Con 33
columnas el codificador añade un margen izquierdo (`GS P 203 203` y `GS L 92 0`,
92 puntos) para que el texto quede centrado en el papel; sin él, la parte izquierda
caía fuera del rollo. El valor se midió con la impresora de pruebas y su adaptador:
si otro adaptador deja el rollo en otra posición, se retoca en `EscPosCodificador.kt`.
Con 48, 42 o 40 columnas no hay margen.

## Impresora de cocina: Epson TM-U220IIB (142)

| Característica | Valor |
|---|---|
| Tecnología | **Impacto** (matricial), no térmica |
| Interfaces | **Ethernet + USB** |
| Cortador | Automático |
| Papel | Rollo de **76 mm** (no el de 80 mm térmico de barra) |
| Color | Gris oscuro |
| Precio | 474,31 € con IVA (comparativa de Epson España) |

**Por qué de impacto:** el papel térmico se oscurece con el calor de la cocina y
los tickets se vuelven ilegibles. La de impacto aguanta calor, grasa y vapor.

**Por qué esta variante:**

- La **(141)** es idéntica pero blanca, y en cocina se ensucia enseguida.
- La **102P0** tiene interfaz paralela y no tiene cortador.

**Red:** ninguna de las variantes de la comparativa tiene Wi-Fi. Se conecta por
**cable Ethernet** desde el router hasta la cocina (decidido). Se descartó un
puente Wi-Fi a Ethernet: es más fácil de instalar, pero añade un aparato que puede
fallar.

La impresora necesita **IP fija**.

**Codificación:** la TM-U220 también habla ESC/POS, así que comparte driver con la
de barra. Su ancho de línea es menor (33 o 40 caracteres según la fuente, frente a
los 48 de la de barra), y el formateador de comandas lo tiene que tener en cuenta.

## Impresora de barra y cajón: un solo cable

El cajón APG **no tiene electrónica propia**: es un mecanismo electromecánico que
se acciona con un pulso de 24 V. Su conector RJ-11 va a la impresora, no a la
tablet. **No existe integración de cajón separada**: se abre enviando el comando
ESC/POS al final del ticket.

```
┌──────────────┐   Wi-Fi, TCP 9100 ┌────────────────────┐   RJ-11 24V   ┌──────────┐
│  TPV Core    │ ───────────────► │ Epson TM-m30III    │ ────────────► │ APG      │
│  (tablet)    │    ESC/POS:9100  │ (impresora + DKD)  │   pulso       │ ECD330B  │
└──────────────┘                   └────────────────────┘                └──────────┘
```

**El enlace es por Wi-Fi** (decidido por el cliente). No cambia el protocolo:
ESC/POS sobre TCP 9100 ya funciona en red. Lo que exige es que **el Core y la
impresora estén en la misma red** y que la impresora tenga **IP fija**.

## Secuencia de una venta en efectivo

```
TPV                    Impresora                  Cajón
 │                        │                        │
 │── ESC @ (init) ───────►│                        │
 │── texto del ticket ───►│  imprime               │
 │── GS V 66 0 (corte) ──►│  corta papel           │
 │── ESC p 0 25 250 ─────►───── pulso 24V ──────►│  ABRE
 │◄───── ACK / estado ────│                        │
 │  "cobro cerrado"                              │
```

## Detalles que importan

**Puerto.** 9100, el estándar de ESC/POS sobre TCP, en las dos impresoras.

**Codificación: PC858 (`ESC t 19`), no UTF-8.** Tiene €, ñ, ¿, ¡ y las vocales
acentuadas; CP437 no tiene € ni las mayúsculas acentuadas. Enviar UTF-8 produce
`Ã±` donde debería decir `niño`. Lo que no está en PC858 se translitera.

**Bytes del cajón.** `ESC p 0 25 250` = `0x1B 0x70 0x00 0x19 0xFA`.

**Corte de papel.** `GS V 66 0`.

## Reintentos de impresión

3 intentos con retroceso: 0 s, 2 s, 5 s. Tras el tercero, la impresora queda
caída: las comandas salen por el respaldo del puesto si lo tiene y, si no, el
papel queda en «Sin imprimir» para reimprimirlo a mano. La venta **se conserva**.
El sondeo cada 30 s recupera la impresora sola cuando vuelve a responder.

**Regla:** si la impresión falla, la venta sigue siendo válida. Perder una venta
por un fallo de papel es peor que emitir un ticket de más.

## Diagnóstico

Gestión › Impresoras → **Imprimir de prueba**, para cada impresora. Emite un ticket corto
con la IP, el estado de conexión y el puesto. Es la herramienta número uno de
soporte.

## Cámara (opcional)

Si se usa, la tablet usa su propia cámara trasera con CameraX + ML Kit Barcode
**en el dispositivo** (bundled), no Cloud Vision. Sin coste por escaneo, sin
latencia y **funciona sin conexión**.

## Lo que hay que decidir antes de instalar

- [x] ~~¿En qué red está la impresora de barra?~~ **Por Wi-Fi** (decidido)
- [x] ~~¿Cómo se fijan las IP?~~ **Reserva DHCP en el router** (decidido)
- [ ] **Reservar la IP** de la impresora de barra
- [ ] **Comprar la TM-U220IIB (142)** para cocina
- [x] ~~Red de la cocina: cable Ethernet o puente Wi-Fi~~ **Cable Ethernet** (decidido)
- [ ] **Reservar la IP** de la impresora de cocina
- [ ] **Reservar la IP** del Core y del datáfono
- [ ] **SAI** para router y Core

Ver [Runbook](runbook.md) para diagnóstico de problemas de impresión.
