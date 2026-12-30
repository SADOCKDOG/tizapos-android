# Documentación legal y normativa

> **Principio del proyecto:** toda afirmación normativa de este repositorio se
> cita desde la fuente oficial (AEAT, BOE). Si no está confirmado en fuente
> oficial, se marca como pregunta abierta en lugar de afirmarse.

## Veri*Factu / RRSIF

España implanta el **Régimen de Sistemas Informáticos de Facturación (RRSIF)**,
descrito en el **RD 1007/2023**. Los sistemas deben encadenar sus facturas mediante
huellas criptográficas y permitir al receptor comprobarlas ante la AEAT.

### Plazos de entrada en vigor obligatoria

**Verificados el 25 de noviembre de 2026** contra el [Real Decreto-ley 15/2025 en el BOE](https://www.boe.es/buscar/doc.php?id=BOE-A-2025-24446)
y la [nota informativa de la AEAT sobre la ampliación del plazo](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/nota-informativa-ampliacion-plazo-adaptacion-facturacion.html).
Las fechas las fija el RDL 15/2025, que modifica la disposición final cuarta del RD 1007/2023.

| Obligado | Entrada en vigor obligatoria |
|---|---|
| Sociedades | **1 de enero de 2027** |
| Resto de obligados tributarios (autónomos) | **1 de julio de 2027** |

**Este negocio es un autónomo**, confirmado por el cliente, así que le corresponde
la segunda fila: **1 de julio de 2027**.

### Lo que esto significa hoy

**Antes de esa fecha se está en *periodo de pruebas*,** y ahí se pueden usar
«sistemas antiguos no adaptados, mientras no tengan obligación».

**Hoy no existe ninguna obligación para este negocio.** Por eso la fase fiscal no
bloquea a ninguna de las fases anteriores.

### Lo verificado en fuentes oficiales (25 de noviembre de 2026)

- **Los tickets (facturas simplificadas) están sometidos al RRSIF** y llevan QR
  ([FAQ de procedimientos de facturación](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/procedimientos-facturacion.html)).
- **Dos modalidades, de elección voluntaria:** VERI*FACTU (cada registro se remite a
  la AEAT) y NO VERI*FACTU (cada registro se firma y se conserva). Quien opte por
  VERI*FACTU antes de la fecha obligatoria la mantiene al menos hasta el final del año
  natural del primer envío efectivo; durante el periodo de pruebas voluntario, sin
  obligación, los envíos de prueba no obligan a mantenerla
  ([FAQ «Sistemas VERI*FACTU»](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/sistemas-verifactu.html)).
- **Software propio:** también se certifica, con una **declaración responsable** del
  productor que debe constar en el propio sistema. Si lo desarrolla el propio negocio,
  el productor es el negocio. TizaPOS está pensado para varios
  bares: quién es aquí el productor está pendiente en la [consulta al asesor](fiscal/consulta-asesor.md)
  ([FAQ de la declaración responsable](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/certificacion-sistemas-informaticos-declaracion-responsable.html)).
- **Precuentas:** se permiten documentos proforma o sin validez fiscal si después se
  sustituyen por la factura o factura simplificada oficial y esta se entrega al
  cliente (misma FAQ de procedimientos de facturación).
- **Huella:** especificación oficial de la AEAT, versión 0.1.2. Ver
  [La huella](#la-huella).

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
> pruebas, que TicketBAI es específico del País Vasco, que los tickets entran en
> el RRSIF, las dos modalidades, la declaración responsable y las precuentas
> (ver arriba).
>
> ⚠️ **NO confirmado, y por eso no se afirma en ningún sitio de este repositorio:**
> la modalidad que conviene, y todo lo que recoge la
> [consulta al asesor](fiscal/consulta-asesor.md).
>
> La fase 8 sigue bloqueada en lo que depende de esas respuestas (envío o firma).
> La cadena de ensayo no depende de ellas. No se escribe ninguna interpretación
> propia sobre esos puntos.

## Cómo funciona la cadena

El esquema siguiente es una vista de conjunto. El cálculo real es el de
[La huella](#la-huella).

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

> ⚠️ **El formato canónico de serialización no se inventa.** Se toma de la
> especificación oficial de la AEAT. Escribir una concatenación "razonable"
> produce hashes que la AEAT rechaza, y corregirlo después obliga a rehacer toda
> la cadena histórica.

### La huella

Fuentes: [especificación de la AEAT, versión 0.1.2](https://www.agenciatributaria.es/static_files/AEAT_Desarrolladores/EEDD/IVA/VERI-FACTU/Veri-Factu_especificaciones_huella_hash_registros.pdf)
y [FAQ de la huella](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/huella-hash.html).

- SHA-256 sobre la cadena UTF-8 `nombre=valor&nombre=valor&…`, con el resultado en
  hexadecimal en mayúsculas (64 caracteres).
- En el registro de **alta**, los campos van en este orden: `IDEmisorFactura`,
  `NumSerieFactura`, `FechaExpedicionFactura`, `TipoFactura`, `CuotaTotal`,
  `ImporteTotal`, `Huella` (la del registro anterior) y `FechaHoraHusoGenRegistro`.
- Los valores son los del XML sin espacios en los extremos. En los numéricos da
  igual uno o dos decimales. Un campo sin valor se escribe solo como `nombre=`. En
  el primer registro del sistema, `Huella=` va vacío.
- Cuando se genere el XML (entrega 2), cada valor debe ser exactamente el texto guardado
  en `payload_json`, para que la huella siga coincidiendo.
- Los sistemas NO VERI*FACTU deben ofrecer la comprobación de la cadena y verificar
  el registro anterior antes de generar uno nuevo.
- Los dos ejemplos oficiales de la especificación son las pruebas del cálculo; el
  detalle está en la [especificación de la entrega](superpowers/specs/2026-11-25-fase8-fiscal-1-cadena-ensayo-design.md).

## Estado del módulo fiscal

Desde la entrega 1 de la fase 8 el TPV mantiene una **cadena de ensayo**:

- Cada ticket genera un registro de alta con la huella oficial encadenada a la
  anterior, en la misma transacción que la venta. Se guarda en `fiscal_records` con
  el estado `rehearsal`; la app no lo edita ni lo borra.
- **No se envía a la AEAT, no se firma y no sale en el ticket** (sin QR ni leyenda).
- Nunca bloquea un cobro: si el registro falla, la venta se cierra igual y la
  comprobación la cuenta como venta sin registro.
- El encargado la comprueba en Gestión › Fiscal. Ver [Funciones](funciones.md#gestión-solo-gerente)
  y el [runbook](runbook.md#la-cadena-fiscal-de-ensayo).
- Cuando se elija la modalidad con el asesor, se añade el envío (VERI*FACTU) o la
  firma (NO VERI*FACTU) sobre esta cadena. Si empieza una cadena nueva o sigue la de
  ensayo es una pregunta para el asesor.

Los modos del módulo, para cuando llegue ese momento, son estos y no cambian el
dominio, solo el adaptador `FiscalPort`:

| Modo | Qué hace | Cuándo |
|---|---|---|
| `Lectura` | Calcula y guarda huellas; **no emite ni envía** | Hoy: la cadena de ensayo |
| `Exportación` | Exporta el XML para un software de facturación existente | Si el asesor lo recomienda |
| `Emisión` | Genera QR, firma y remite a la AEAT | Solo tras la decisión del asesor |

## Copias de seguridad y datos personales

La copia de seguridad (fase 7, entrega 1) contiene **toda la base de la caja**, y por tanto datos personales:
los empleados (con sus fichajes y los PIN, guardados solo como huella `pin_hash`), los clientes del fiado
(nombre y saldo) y el NIF y los datos del titular. Por eso:

- **Va cifrada** (SQLCipher) con la **contraseña de las copias**, que fija el encargado. Solo una cabecera
  mínima queda en claro (marca de la app, formato y versión de esquema); ningún dato del bar.
- **La app no envía nada por red.** El fichero lo escribe Android en la carpeta que elige el encargado con
  «Guardar como», y **queda en una carpeta del propietario** (su Drive, un pendrive o la tablet).
- **No hay servidor ni proveedor del proyecto** que reciba la copia. Pero si el propietario la guarda en
  **Google Drive**, es Google quien almacena el fichero cifrado por cuenta del negocio (sin la contraseña,
  que Google no tiene). Conviene consultar con el asesor fiscal o jurídico si es adecuado usar una cuenta
  personal de Google para esto. Un **pendrive** es la opción sin terceros.
- La contraseña y la fecha de la última copia no viajan en el fichero, y la contraseña nunca queda en claro en
  la tablet, los registros ni el Registro de Gestión.
- Quien guarda copias es responsable de **dónde** las guarda y de quién tiene acceso a esa carpeta. Una copia
  sigue siendo un dato personal mientras exista: si un cliente se anonimiza, las copias anteriores conservan
  el dato; conviene retirar las copias viejas que ya no hagan falta. Restaurar una copia antigua (entrega 2)
  traería de vuelta esos datos.

Ver [Funciones](funciones.md#copias-de-seguridad) y el [runbook](runbook.md#copias-de-seguridad).

## Datos de tarjeta: alcance PCI

Este punto se resuelve **por arquitectura**, no por configuración:

- El **PAN nunca pasa por nuestra app** ni se almacena en el dispositivo.
- La tarjeta se lee **en el datáfono** (DX4000 de Comercia o lector de SumUp).
  La app solo le pide un importe y recibe el resultado, así que nunca ve los datos
  de la tarjeta. Ver [ADR 0003](adr/0003-cobro-con-tarjeta.md).
- La app **no guarda ningún dato de tarjeta**. Solo persiste el número de operación
  del recibo y, en el cobro integrado, la referencia del proveedor.
- Las **claves API** de los proveedores no se versionan: en desarrollo van en
  `local.properties` y en el Core, cifradas con el Android Keystore.
- Los logs **nunca** incluyen datos de tarjeta. Se aplica un filtro explícito en
  el interceptor de red, no por disciplina del desarrollador.

## Preguntas del asesor fiscal: resueltas y abiertas

Resueltas:

1. ~~¿La empresa es SL o autónomo?~~ **Resuelto: es un autónomo.** La fecha límite
   es el **1 de julio de 2027**, no el 1 de enero de 2027.
2. ~~¿Autoriza el asesor software de facturación propio?~~ **Resuelto en la
   AEAT:** el software propio también se certifica, con declaración responsable
   del productor (ver arriba). Queda abierto quién es el productor de TizaPOS, quién la firma y con qué contenido.
3. ~~¿Un bar que emite sobre todo tickets simplificados queda dentro de la
   obligación?~~ **Resuelto: sí.** Los tickets están sometidos al RRSIF y llevan QR.
4. ~~NIF del negocio y datos fiscales del titular.~~ **Resuelto:** los escribe el
   encargado en Gestión › Datos del bar; este repositorio no los guarda.
5. ~~¿Es válida una **precuenta** antes del cobro?~~ **Resuelto: sí**, como
   documento proforma o sin validez fiscal, si después se sustituye por el ticket
   oficial y este se entrega al cliente.

Abiertas (modalidad, cadena real, declaración responsable, invitaciones y
anulaciones, dividir la cuenta, facturas de proveedores y certificado): ver la
[consulta al asesor](fiscal/consulta-asesor.md).

## Fuentes

- [AEAT — Sistemas Informáticos de Facturación y VERI*FACTU](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu.html)
- [AEAT — Preguntas frecuentes](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes.html)
- [RD 1007/2023 en el BOE](https://www.boe.es/buscar/doc.php?id=BOE-A-2023-22678)
- [RDL 15/2025 en el BOE](https://www.boe.es/buscar/doc.php?id=BOE-A-2025-24446) y la
  [nota de la AEAT sobre el nuevo plazo](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/nota-informativa-ampliacion-plazo-adaptacion-facturacion.html)
- [AEAT — Procedimientos de facturación](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/procedimientos-facturacion.html)
- [AEAT — Declaración responsable](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/certificacion-sistemas-informaticos-declaracion-responsable.html)
- [AEAT — Huella](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes/huella-hash.html) y la
  [especificación de la huella (v0.1.2)](https://www.agenciatributaria.es/static_files/AEAT_Desarrolladores/EEDD/IVA/VERI-FACTU/Veri-Factu_especificaciones_huella_hash_registros.pdf)
- [Epson TM-m30III Technical Reference Guide (ESC/POS)](https://files.support.epson.com/pdf/pos/bulk/tm-m30iii_trg_en_revb.pdf)

Ver [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §6.5.
