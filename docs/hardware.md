# Hardware

## Equipos comprados a Tiller Systems (2023)

| Referencia | Dispositivo | Estado |
|---|---|---|
| TI-C31CK50191 | Imprimora Epson TM-m30III | **Integrado** |
| TI-ECD330B-BLK | Cajón portamonedas APG ECD330B (negro) | **Integrado** |
| TI-900602005 | SumUp Air, lector de tarjetas | Fuera de alcance |
| TI-890020 | Soporte iPad SumUp | Fuera de alcance |

**Por qué SumUp queda fuera:** es un dispositivo cerrado que no se puede integrar
con software de terceros. Y la decisión del cliente es explícita: sin terceros
para facturación ni cobro. El pago con tarjeta se hará con otro proveedor cuyo
SDK sí se pueda integrar.

**Por qué el soporte de iPad no se usa:** la pantalla es una tablet Android, y el
soporte de tablet ya existe por separado.

## Impresora y cajón: un solo cable

El cajón APG **no tiene electrónica propia**: es un mecanismo electromecánico que
se acciona con un pulso de 24 V. Su conector RJ-11 va a la impresora, no a la
tablet. **No existe integración de cajón separada**: se abre enviando el comando
ESC/POS al final del ticket.

```
┌──────────────┐   Wi-Fi, TCP 9100 ┌────────────────────┐   RJ-11 24V   ┌──────────┐
│  TPV Android │ ───────────────► │ Epson TM-m30III    │ ────────────► │ APG      │
│  (cliente)   │    ESC/POS:9100  │ (impresora + DKD)  │   pulso       │ ECD330B  │
└──────────────┘                   └────────────────────┘                └──────────┘
```

Esto reduce la integración de tres periféricos a **un driver**.

**El enlace es por Wi-Fi** (decidido por el cliente). No cambia el protocolo: el
ESC/POS sobre TCP 9100 ya estaba diseñado para red, así que el diseño original no
necesita cambios. Lo que sí exige es que **tablet e impresora estén en la misma
red** y que la impresora tenga **IP fija** para que el TPV sepa a dónde enviar.

## Secuencia de una venta en efectivo

```
TPV                    Impresora                  Cajón
 │                        │                        │
 │── ESC $ (init) ───────►│                        │
 │── texto del ticket ───►│  imprime               │
 │── GS V 66 0 (corte) ──►│  corta papel           │
 │── ESC p 0 25 250 ─────►───── pulso 24V ──────►│  ABRE
 │◄───── ACK / estado ────│                        │
 │  "cobro cerrado"                              │
```

## Detalles que importan

**Puerto.** 9100, el estándar de ESC/POS sobre TCP. La impresora y la tablet
tienen que estar **en la misma red**, con la impresora con **IP fija**.

**Codificación: CP437, no UTF-8.** Es el juego de caracteres original de las
impresoras térmicas. Enviar UTF-8 produce `Ã±` donde debería decir `niño`. No
falla en las pruebas hasta que un producto trae una `ñ`.

**Bytes del cajón.** `ESC p 0 25 250` = `0x1B 0x70 0x00 0x19 0xFA`.

**Corte de papel.** `GS V 66 0`.

## Reintentos de impresión

3 intentos con retroceso: 0 s, 2 s, 5 s. Tras el tercero, la venta **se conserva**
y el ticket queda pendiente de reimpresión manual.

**Regla:** si la impresión falla, la venta sigue siendo válida. Perder una venta
por un fallo de papel es peor que emitir un ticket de más.

## Diagnóstico

Configuración → **Imprimir de prueba**. Emite un ticket corto con la IP, el estado
de conexión y la versión de la impresora. Es la herramienta número uno de soporte.

## Cámara

La tablet usa su propia cámara trasera con CameraX + ML Kit Barcode **en el
dispositivo** (bundled), no Cloud Vision. Sin coste por escaneo, sin latencia y
**funciona sin conexión**, que es el requisito principal.

## Lo que hay que decidir antes de instalar

- [x] ~~¿En qué red está la impresora?~~ **Por Wi-Fi** (decidido)
- [ ] **¿Qué IP tiene la impresora?** (única decisión de red que queda)
- [ ] Asignar **IP fija** a la impresora antes del día de instalar
- [x] ~~Confirmar que la tablet y la impresora comparten red~~ **Sí: Wi-Fi**

De la conexión solo queda la **IP**. El resto está decidido.

Ver [Runbook](runbook.md) para diagnóstico de problemas de impresión.