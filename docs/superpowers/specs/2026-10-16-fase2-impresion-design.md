# Fase 2: impresión

| | |
|---|---|
| **Fecha** | 2026-10-16 |
| **Estado** | Aprobada |
| **Entregable** | Las comandas salen por la impresora de su puesto, el ticket al cobrar, la precuenta en papel, el cajón se abre al cobrar o con el PIN del encargado, y si la cocina cae sus comandas salen por la barra con aviso |
| **Depende de** | Fase 1 en `main` (PR #1 a #12) |
| **Ramas** | Una por entrega (§9), sacadas de `main` |

## 1. Objetivo y alcance

La fase 1 genera las comandas por puesto (`station_tickets`) y maqueta en
pantalla el ticket y la precuenta, pero no imprime nada. Esta fase lo lleva a
papel por ESC/POS sobre TCP 9100.

**Alcance completo, probado en barra:**
- Dos impresoras: barra (TM-m30III, Wi-Fi, 48 columnas, cajón por RJ-11) y
  cocina (TM-U220IIB, de impacto, Ethernet, 33 o 40 columnas, **aún sin
  comprar**). Mientras no exista, el puesto Cocina apunta a la TM-m30III.
- Respaldo automático de cocina a barra, desvío, ancho de cocina y cajón.

**Decisiones de producto:**

| Tema | Decisión |
|---|---|
| Ticket | Se imprime siempre, solo, al cobrar |
| Precuenta | Imprime y se queda en la cuenta con un aviso; desaparece la pantalla de maqueta |
| Respaldo | Automático, con aviso en rojo |
| Cajón sin venta | Botón con el PIN del encargado y evento en el registro |
| Cobro | Nunca espera a la impresora |

**Fuera de alcance:** la factura completa, el registro fiscal de las copias (lo
dirá el asesor, decisión 2), los KDS, el pago con tarjeta y el inventario.

## 2. Enfoque

Cola persistente en Room y un worker en el proceso del Core (enfoque A).

- Cada orden de impresión es una fila en `print_jobs`, escrita **en la misma
  transacción** que su origen (enviar comanda, cobrar, etc.), igual que
  `outbox`. Si la transacción falla, no queda trabajo; si la impresora falla,
  el trabajo espera.
- Un worker (corrutina en un `CoroutineScope` de aplicación inyectado con Hilt)
  lee los PENDIENTE y los envía.
- Los bytes **no se guardan**: se generan al enviar, a partir del origen.

Descartados: imprimir directamente desde el caso de uso (pierde trabajos si la
impresora está caída) y WorkManager (latencia y restricciones de ejecución que
no encajan con una comanda que tiene que salir en segundos).

## 3. Arquitectura

| Capa | Contenido |
|---|---|
| `domain/impresion/` | `Documento`; las maquetas (`maquetaTicket`, `maquetaPrecuenta`, `maquetaComanda`, `maquetaPrueba`); `Impresora`; `TrabajoImpresion`; las reglas puras de reintento, desvío y estado |
| `application/impresion/` | `PrinterPort`; `PrintJobRepository`; `PrinterRepository`; `ColaImpresion` (el worker); `ImprimirPrecuenta`, `Reimprimir`, `AbrirCajon`, `ImprimirPrueba`, `GuardarImpresora` |
| `data/` | `EscPosCodificador` (puro); `EscPosTcpAdapter`; entidades, DAO y migración de Room 6 → 7; el arranque del worker |
| `ui/` | Indicador en la barra superior; Gestión › Impresoras; impresoras de cada puesto; «Abrir cajón»; estado de impresión del ticket; Reimprimir y «Sin imprimir» en Tickets |

`domain/` y `application/` siguen sin Android, Hilt ni Room.

### 3.1 `Documento`

Lista de bloques independiente de ESC/POS:

- `Texto(texto, estilo)`, con estilo combinable: normal, negrita, doble alto,
  doble ancho y centrado.
- `Raya`, `Salto`, `Corte` y `Cajon`.

Las maquetas que hoy viven en `ui/core/ticket/Maqueta.kt` bajan a
`domain/impresion`, reciben el ancho en columnas y devuelven un `Documento`. La
pantalla del ticket lo pinta en monoespaciada; el codificador lo pasa a bytes.
Desaparece la constante `ANCHO_PAPEL = 42`: el ancho es el de la impresora.

### 3.2 Puertos

```kotlin
interface PrinterPort {
    suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio
    suspend fun estado(impresora: Impresora): EstadoImpresora   // DLE EOT
}
```

`ResultadoEnvio` es tipado: `Ok`, `NoConecta`, `TiempoAgotado`, `Cortado`,
`SinPapel`, `TapaAbierta`, `ConError`. `EstadoImpresora` incluye `SinRespuesta`.
`ConError` es el bit 6 de `DLE EOT 2` (error del cortador u otro); si `DLE EOT 2`
ya dice tapa abierta, sin papel o error, no se pide `DLE EOT 4`.

### 3.3 Casos de uso que cambian

- `EditorCuenta.editar`: tras `insertarComandas`, crea un trabajo COMANDA por
  cada comanda de puesto, o ANULACION si es una anulación de línea marchada.
- `CobrarEnEfectivo`: crea CAJON y después TICKET.
- `PedirPrecuenta` / `ImprimirPrecuenta`: crea PRECUENTA.

## 4. Datos (Room 6 → 7)

### 4.1 `printers`

| Columna | Tipo | Notas |
|---|---|---|
| `id` | TEXT PK | UUID |
| `name` | TEXT | «Barra», «Cocina» |
| `host` | TEXT | IPv4 |
| `port` | INTEGER | 9100 por defecto |
| `columns` | INTEGER | 48, 42, 40 o 33 |
| `has_drawer` | INTEGER | 0/1 |
| `is_active` | INTEGER | 0/1 |
| `created_ts` | INTEGER | |

No se borra nunca: se desactiva.

### 4.2 `print_jobs`

| Columna | Tipo | Notas |
|---|---|---|
| `id` | TEXT PK | UUID |
| `kind` | TEXT | COMANDA, ANULACION, PRECUENTA, TICKET, PRUEBA, CAJON |
| `source_id` | TEXT | COMANDA y ANULACION: `station_tickets.id`; PRECUENTA: `orders.id`; TICKET: `sales.id`; CAJON: `sales.id` al cobrar o el id del evento `DRAWER_OPENED`; PRUEBA: `printers.id` |
| `station_id` | TEXT? | Solo COMANDA y ANULACION |
| `is_copy` | INTEGER | 1 en una reimpresión |
| `status` | TEXT | PENDIENTE, IMPRESO, FALLIDO |
| `attempts` | INTEGER | |
| `next_attempt_ts` | INTEGER | |
| `last_error` | TEXT? | |
| `diverted` | INTEGER | 1 si salió por la de respaldo |
| `printed_on_printer_id` | TEXT? | |
| `created_ts` | INTEGER | |
| `printed_ts` | INTEGER? | |
| `created_by_employee_id` | TEXT | |

Índices: `(status, next_attempt_ts)` y `(source_id)`. Sin `@Delete` ni
`REPLACE`.

`prep_stations.printer_id` y `backup_printer_id` ya existen (fase 1) y pasan
a referenciar `printers.id`. `station_tickets.printed_ts` se rellena al
imprimir la comanda.

### 4.3 Ajuste nuevo: impresora de caja

De ella salen el ticket, la precuenta y el cajón. Al dar de alta la primera
impresora queda como de caja. No se puede desactivar la de caja sin elegir
antes otra.

### 4.4 Destino de cada trabajo

Se resuelve **al enviar**, no al crear:

| `kind` | Principal | Respaldo |
|---|---|---|
| COMANDA, ANULACION | La del puesto; si no tiene, la de caja | `backup_printer_id` del puesto |
| TICKET, PRECUENTA, CAJON | La de caja | Ninguno |
| PRUEBA | La que se prueba | Ninguno |

Un trabajo sin ninguna impresora posible queda en FALLIDO con «Sin impresora
configurada» y no se imprime solo más tarde.

### 4.5 Migración

Solo crea `printers` y `print_jobs`. No crea trabajos para las comandas ya
existentes en la base.

## 5. Flujos

### 5.1 Dónde nacen los trabajos

| Acción | Trabajo |
|---|---|
| Enviar o marchar un pase | COMANDA por puesto |
| Anular una línea ya marchada | ANULACION |
| Cobrar | CAJON y después TICKET |
| «Precuenta» | PRECUENTA, con el aviso «Precuenta enviada a la impresora» |
| «Abrir cajón» con PIN | CAJON y el evento `DRAWER_OPENED` |
| «Imprimir de prueba» | PRUEBA |
| «Reimprimir» | Trabajo nuevo con `is_copy = 1` («COPIA») |

`notify_bar_orders` no cambia de comportamiento.

### 5.2 Worker

- Envía en serie por impresora, en orden de `created_ts`. Las impresoras son
  independientes: una caída no frena a la otra.
- Intentos a 0 s, 2 s y 5 s; tiempo límite de 3 s para conectar y 5 s para
  escribir.
- Tras el tercer fallo en la principal, desvía al respaldo (`diverted = 1`,
  cabecera «RESPALDO · PARA COCINA») con otros 3 intentos. Si no hay respaldo
  o también falla: FALLIDO.
- La principal caída queda marcada en memoria; los trabajos nuevos van directos
  al respaldo hasta que se recupere.
- Consulta `DLE EOT` cada 30 s a las impresoras marcadas como caídas para
  detectar la recuperación.
- Al reiniciar la app, los PENDIENTE siguen. Un trabajo que estaba en pleno
  envío se reintenta entero; se acepta un posible duplicado en papel.

### 5.3 Estado de cada impresora

| Color | Cuándo | Texto |
|---|---|---|
| Verde | El último envío o consulta fue bien | «Lista» |
| Ámbar | Reintentando, sin papel, tapa abierta o con error | «Reintentando», «Sin papel», «Tapa abierta», «Con error» |
| Rojo | Desviada o con trabajos fallidos | «Sin respuesta», «N sin imprimir» |

El color nunca va solo: siempre lleva texto e icono.

### 5.4 Cobro

El cobro no espera a la impresora. Si el ticket falla, queda en Tickets › «Sin
imprimir» y la pantalla del ticket lo dice.

## 6. Bytes y errores

### 6.1 Codificación

- Inicio `ESC @` y tabla de caracteres **PC858** (`ESC t 19`), que tiene €, ñ,
  ¿, ¡ y las vocales acentuadas en mayúscula y minúscula. CP437 no tiene € ni
  Á, É, Í, Ó, Ú.
- Lo que no esté en PC858 se translitera (€ → EUR si hiciera falta, comillas
  tipográficas → rectas, etc.). PC858 se verifica en papel con la prueba (§8.2).
- Estilos solo con `ESC !`. El doble ancho divide las columnas por dos.
- Corte `GS V 66 0`. Cajón `ESC p 0 25 250` = `1B 70 00 19 FA`.

### 6.2 Maquetación

- **Comanda:** doble alto; mesa y pase grandes. Nunca corta texto: parte la
  línea.
- **Ticket y precuenta:** cortan con «…» lo que no cabe.
- **COPIA:** el ticket reimpreso lleva «COPIA» y el mismo número. No genera
  registro fiscal.

### 6.3 Cajón

Va en un trabajo CAJON aparte, encolado **antes** del TICKET, para que el cajón
se abra aunque el ticket se atasque. Ni los reintentos del ticket ni las
reimpresiones vuelven a abrirlo.

### 6.4 Errores

| Situación | Tratamiento |
|---|---|
| No conecta, o no acepta datos a tiempo | Reintento |
| Sin papel, tapa abierta o con error | Ámbar; reintenta sin gastar intentos hasta 2 minutos; después desvío o FALLIDO |
| No responde a `DLE EOT` | Se envía igualmente |
| Conexión cortada a mitad | Se reintenta el trabajo entero |

### 6.5 Validaciones de impresora

IPv4 válida; puerto 1–65535; no puede haber dos activas con la misma IP y
puerto; la de caja no se desactiva sin elegir otra.

### 6.6 Eventos nuevos en `TipoEvento`

`DRAWER_OPENED`, `PRINTER_CREATED`, `PRINTER_UPDATED`, `PRINTER_DEACTIVATED`,
`PRINTER_REACTIVATED` y `TICKET_REPRINTED`.

## 7. Pantallas

### 7.1 Barra superior del Core

- Un chip por impresora activa: icono, nombre y estado («Barra · Lista»,
  «Cocina · Sin respuesta»).
- Al tocarlo, un panel con estado, IP, último error, trabajos pendientes y
  fallidos, y «Reintentar ahora» y «Reimprimir».
- Junto a los chips, **«Abrir cajón»**: pide el PIN con `AutorizarEncargado`,
  crea CAJON y el evento. Si la impresora de caja está caída, avisa de que se
  use la llave.

### 7.2 Aviso de desvío en la Sala

Banda no bloqueante: «Cocina no responde: las comandas salen por Barra». Se
quita al recuperarse.

### 7.3 Gestión › Impresoras

- Lista con nombre, IP, columnas, estado en vivo y la marca «Caja».
- Alta y edición: nombre, IP, puerto (9100), columnas (48, 42, 40, 33) y
  «Tiene cajón».
- «Imprimir de prueba» en cada fila. La prueba lleva nombre, IP y puerto,
  estado de `DLE EOT`, puestos que la usan, fecha, la línea `€ ñ Ñ ¿ ¡ á é í ó
  ú Á É Í Ó Ú ü` y una regla de columnas.
- Elegir la de caja. Desactivar y reactivar; nunca borrar.

### 7.4 Gestión › Sala › Puestos

Cada puesto elige impresora principal y de respaldo entre las activas, o
«Ninguna». Sin principal, usa la de caja.

### 7.5 Cuenta

«Precuenta» imprime y se queda en la cuenta con el aviso. Se retiran
`PrecuentaPantalla` y `Destino.Precuenta`. Sin impresora de caja: aviso «Sin
impresora configurada» y no se crea nada.

### 7.6 Ticket y Tickets

- Tras cobrar, la pantalla del ticket sigue igual y añade una línea de estado:
  «Imprimiendo…», «Impreso» o «No se ha impreso · Reimprimir».
- En Tickets, cada ticket tiene «Reimprimir» (COPIA).
- Filtro «Sin imprimir»: trabajos FALLIDO de cualquier tipo, con su error y
  «Reimprimir».

## 8. Pruebas

### 8.1 Automáticas (JVM, batería de debug y release)

- **Dominio:** las maquetas devuelven el `Documento` esperado (comanda, marcha,
  anulación, ticket, precuenta, prueba, COPIA, RESPALDO); partir y cortar con
  «…» a 48, 42, 40 y 33 columnas; reglas de reintento, desvío, límite de 2
  minutos sin papel y estados.
- **`EscPosCodificador`, byte a byte:** `ESC @`, `ESC t 19`, cada estilo de
  `ESC !`, `GS V 66 0`, `1B 70 00 19 FA`, la tabla PC858 y la
  transliteración.
- **`ColaImpresion`** con `PrinterPort` y reloj falsos: serie por impresora e
  independencia entre impresoras; reintentos, desvío, FALLIDO y «Sin impresora
  configurada»; recuperación por `DLE EOT`; reinicio con PENDIENTE; el cajón no
  se reabre al reintentar.
- **Casos de uso con fakes:** `EditorCuenta` crea COMANDA o ANULACION en la
  misma transacción y no deja trabajo si la transacción falla;
  `CobrarEnEfectivo` crea CAJON y luego TICKET; Precuenta; `AbrirCajon` con
  PIN correcto e incorrecto y su evento; Reimprimir; validaciones de
  `GuardarImpresora`.
- **`EscPosTcpAdapter`** contra un servidor TCP falso en localhost con puerto
  aleatorio: graba los bytes, responde a `DLE EOT` con el estado pedido, se
  queda callado (tiempo límite) y corta a mitad; dos instancias para barra y
  cocina.
- **Room:** migración 6 → 7 (solo crea tablas, conserva los datos); los DAO
  nuevos pasan las reglas de arquitectura existentes.

### 8.2 Manuales

- **CrossEscPos**, opcional, instalado por el usuario en su PC, en los puertos
  9100 y 9101 para ver barra y cocina a la vez.
- **TM-m30III real con la debug en la tablet** (la release no se toca):
  1. Imprimir de prueba: PC858 y regla de 48 columnas en papel.
  2. Comanda a doble alto, precuenta, cobro (cajón y ticket), «Abrir cajón» con
     PIN y Reimprimir con COPIA.
  3. Cocina apuntando a una IP inexistente: reintentos, aviso y desvío a barra;
     al corregir la IP, recuperación.
  4. Sin papel y tapa abierta: ámbar y reanudación.

## 9. Orden de entrega

Cuatro PR, cada una con la batería en verde:

1. **Llegar al papel:** `Documento` y codificador; tabla `printers` y la
   migración 6 → 7 completa; `EscPosTcpAdapter`; Gestión › Impresoras;
   «Imprimir de prueba». Valida PC858 en la TM-m30III.
2. **Cola y comandas:** `print_jobs` en uso, `ColaImpresion` con reintentos;
   COMANDA y ANULACION desde `EditorCuenta`; impresora de cada puesto;
   `printed_ts`.
3. **Caja:** TICKET al cobrar con CAJON primero; precuenta impresa (se retira
   `PrecuentaPantalla`); «Abrir cajón» con PIN; Reimprimir y COPIA.
4. **Respaldo y avisos:** desvío, `DLE EOT` cada 30 s, chips de la barra
   superior, aviso en la Sala, filtro «Sin imprimir»; actualizar
   `docs/hardware.md` (PC858 en lugar de CP437), el diseño general (§7.1 y
   §7.2) y `docs/planificacion.md`.

## 10. Pendientes externos

- Decisión 10: comprar la TM-U220IIB. Hasta entonces, Cocina usa la TM-m30III.
- Decisión 2: el asesor dirá si la COPIA necesita algo fiscal.
- Decisión 13: SAI.
