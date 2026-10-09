# Documentación legal y normativa

> **Principio del proyecto:** toda afirmación normativa de este repositorio se
> cita desde la fuente oficial (AEAT, BOE). Si no está confirmado en fuente
> oficial, se marca como pregunta abierta en lugar de afirmarse.

## Veri*Factu / RRSIF

España implanta el **Régimen de Sistemas Informáticos de Facturación (RRSIF)**,
descrito en el **RD 1007/2023**. Los sistemas deben encadenar sus facturas mediante
huellas criptográficas y permitir al receptor comprobarlas ante la AEAT.

### Plazos de entrada en vigor obligatoria

**Verificados el 9 de octubre de 2026 contra la [FAQ de la AEAT](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes.html).**

| Obligado | Entrada en vigor obligatoria |
|---|---|
| Sociedades | **1 de enero de 2027** |
| Resto de obligados tributarios | **1 de julio de 2027** |

> Textuales de la AEAT: «entrará en vigor de forma obligatoria el 1 de enero de
> 2027» y «el 1 de julio de 2027 para el resto de obligados tributarios».
> Base: RD 1007/2023, disposición final cuarta y artículo 3.1.

**Este negocio es un autónomo**, confirmado por el cliente, así que le corresponde
la segunda fila: **1 de julio de 2027**.

### Lo que esto significa hoy

**Antes de esa fecha se está en *periodo de pruebas*,** y ahí se pueden usar
«sistemas antiguos no adaptados, mientras no tengan obligación».

**Hoy no existe ninguna obligación para este negocio.** Por eso la fase fiscal no
bloquea a ninguna de las fases anteriores.

## Los sistemas autonómicos no aplican

El negocio está en **Arroyomolinos de León (Huelva, Andalucía)**. Hay tres
regímenes de facturación electrónica con solapamiento aparente, y conviene
dejar claro cuál toca y cuál no.

| Régimen | Ámbito | ¿Aplica aquí? |
|---|---|---|
| **RRSIF / Veri*Factu** (RD 1007/2023) | **Estatal** | **Sí.** Es el único que obliga a todo el territorio |
| TicketBAI | País Vasco | No. No estamos en el País Vasco |
| SII (Suministro Inmediato de Información) | Andalucía | No, por volumen. Ver abajo |

### El SII es andaluz, pero no alcanza a un bar

El SII lo gestiona la Agencia Tributaria a través de su sede electrónica, con
un plazo de envío de cuatro días naturales. Obligados, según la AEAT:

- Grandes Empresas, con facturación **superior a 6 millones de €**
- Grupos de IVA
- Inscritos en el **REDEME**
- Titulares de depósitos fiscales de gasolinas, gasóleos o biocarburantes

Un bar de hostelería no está en ninguno de esos cuatro supuestos. **No es
obligado al SII**, y su liquidación de IVA sigue siendo el trimestral.

> El SII y el Veri*Factu **no son excluyentes entre sí**: una empresa puede
> estar en los dos a la vez. Que el bar no esté en el SII no le exime del
> Veri*Factu, que es estatal y sí le alcanza. Por eso lo que se planifica aquí
> es el RRSIF.

## Qué excluye este proyecto

El sistema **no** conecta con terceros para facturar. No usa SumUp ni ninguna otra
pasarela de facturación. La impresora se habla directamente por ESC/POS y el SIF
(sistema de información fiscal) es propio.

## Límite de lo verificado

> ⚠️ **Confirmado en fuente oficial:** fechas de entrada en vigor, periodo de
> pruebas, y que TicketBAI es específico del País Vasco.
>
> ⚠️ **NO confirmado, y por eso no se afirma en ningún sitio de este repositorio:**
> si un bar que emite sobre todo *tickets simplificados* queda dentro o fuera de
> la obligación, ni la distinción exacta entre factura, factura simplificada y
> ticket.
>
> Esa es la **primera** pregunta para el asesor fiscal, y la razón por la que la
> fase 7 sigue bloqueada. No se escribe ninguna interpretación propia sobre ese
> punto.

## Cómo funciona la cadena

```
 Factura N-1                     Factura N                       Factura N+1
 ┌──────────────────┐           ┌──────────────────┐            ┌──────────────────┐
 │ Huella: A1B2...  │           │ Huella: C3D4...  │            │ Huella: E5F6...  │
 │                  │◄── prev ──│                  │◄── prev ──│                  │
 │ QR → AEAT        │           │ QR → AEAT        │            │ QR → AEAT        │
 └──────────────────┘           └──────────────────┘            └──────────────────┘
                                      │
                          ┌───────────▼────────────┐
                          │  hash = SHA-256(       │
                          │     prev_huella        │
                          │  ‖ campos_de_la_factura)│
                          └────────────────────────┘
```

Una factura sin su `prev_huella` válida se considera **omitida** — ese es
exactamente el fraude que el sistema existe para detectar.

> ⚠️ **El formato canónico de serialización no se inventa.** Debe tomarse del
> esquema oficial (`XSD` publicado por la AEAT). Escribir una concatenación
> "razonable" produce hashes que la AEAT rechaza, y corregirlo después obliga a
> rehacer toda la cadena histórica.

## Modos de operación del módulo fiscal

| Modo | Qué hace | Cuándo |
|---|---|---|
| `Lectura` | Calcula y guarda huellas; **no emite ni envía** | Desarrollo y pruebas |
| `Exportación` | Exporta el XML para un software de facturación existente | Si el asesor lo recomienda |
| `Emisión` | Genera QR, firma y remite a la AEAT | Solo tras la decisión del asesor |

El sistema arranca en `Lectura`. Cambiar de modo no requiere cambiar el dominio:
solo cambiar el adaptador `FiscalPort`.

## Datos de tarjeta: alcance PCI

Este punto se resuelve **por arquitectura**, no por configuración:

- El **PAN nunca pasa por nuestra app** ni se almacena en el dispositivo.
- La tarjeta se lee **en el datáfono** (DX4000 de Comercia o lector de SumUp).
  La app solo le pide un importe y recibe el resultado, así que nunca ve los datos
  de la tarjeta. Ver [ADR 0003](adr/0003-cobro-con-tarjeta.md).
- Solo se persisten `card_last4`, `provider_tx_id` y `auth_code`.
- Las **claves API** de los proveedores no se versionan: en desarrollo van en
  `local.properties` y en el Core, cifradas con el Android Keystore.
- Los logs **nunca** incluyen datos de tarjeta. Se aplica un filtro explícito en
  el interceptor de red, no por disciplina del desarrollador.

## Preguntas abiertas para el asesor fiscal

1. ~~¿La empresa es SL o autónomo?~~ **Resuelto: es un autónomo.** La fecha límite
   es el **1 de julio de 2027**, no el 1 de enero de 2027.
2. ¿Autoriza el asesor software de facturación propio, o hay que usar un
   software existente?
3. ¿Un bar que emite sobre todo tickets simplificados queda dentro de la
   obligación?
4. NIF del negocio y datos fiscales del titular.
5. ¿Es válida una **precuenta** (ticket informativo con la leyenda "NO ES
   FACTURA") antes del cobro, o debe generar registro fiscal?
6. Al **dividir una cuenta por platos**, ¿basta con una factura simplificada por
   comensal?
7. ¿Cómo deben registrarse las **anulaciones** de líneas ya servidas y las
   invitaciones?

## Fuentes

- [AEAT — Sistemas Informáticos de Facturación y VERI*FACTU](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu.html)
- [AEAT — Preguntas frecuentes](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes.html)
- [RD 1007/2023 en el BOE](https://www.boe.es/buscar/doc.php?id=BOE-A-2023-22678)
- [Epson TM-m30III Technical Reference Guide (ESC/POS)](https://files.support.epson.com/pdf/pos/bulk/tm-m30iii_trg_en_revb.pdf)

Ver [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §6.5.