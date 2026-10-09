# Diseño técnico — TPV Bar La Terraza

**Fecha:** 2026-10-09
**Estado:** Propuesta para revisión
**Alcance:** Aplicación TPV (punto de venta) para tablet Android con hardware ya comprado por el bar

---

## 1. Resumen ejecutivo

Bar La Terraza necesita un TPV (terminal punto de venta) que funcione **sin conexión a internet**, sobre una tablet Android conectada al hardware ya entregado, y que sincronice con la nube en segundo plano.

Este documento define la arquitectura completa: qué se reutiliza del prototipo existente, qué se reescribe, qué se elimina, el stack tecnológico, los flujos críticos, la seguridad, el despliegue y el plan de fases.

### Decisiones registradas

| # | Decisión | Motivo |
|---|---|---|
| D1 | Pantalla: **tablet Android** | El albarán incluye un soporte de iPad que queda sin uso |
| D2 | Escala: **1 local, 1 terminal** | Evita la sobreingeniería de microservicios |
| D3 | **Sin SumUp** — cobro con tarjeta mediante el SDK de otro proveedor | SumUp Air es un dispositivo cerrado, inservible para terceros |
| D4 | **Facturación propia** (SIF propio adaptado al RRSIF) | Requisito del cliente; exige certificación AEAT |
| D5 | Backend: **monolito modular** | Un solo despliegue con fronteras explícitas |
| D6 | **Impresión por ESC/POS directo** (TCP 9100) | No existe Printer SDK de SumUp; Epson no obliga a su SDK |

### Lo que este documento NO es

No es un plan de microservicios. Con un local y una terminal, siete servicios,
Kafka, Kong y Redis Cluster costarían más y apagarían más que el sistema que
reemplazan. Las fronteras de módulos que se describen aquí **son** la condición
para poder extraer microservicios el día que haya más locales; el diagrama no
cambia, solo cambia el despliegue.

---

## 2. Hardware (equipos comprados a Tiller Systems en 2023)

| Referencia | Dispositivo | Integración elegida |
|---|---|---|
| TI-C31CK50191 | Imprimante SumUp TMT30III (Epson TM-m30III) | **ESC/POS sobre TCP**, puerto 9100 |
| TI-ECD330B-BLK | Cajón portamonedas APG ECD330B (negro) | Pulso `ESC p` a través del puerto DKD de la impresora |
| TI-900602005 | SumUp Air, lector de tarjetas | **Fuera de alcance** — dispositivo cerrado, no reutilizable |
| TI-890020 | Soporte iPad SumUp | **Fuera de alcance** — el soporte de tablet ya existe por separado |

### 2.1 Impresora y cajón: un solo cable, un solo protocolo

El cajón APG **no tiene electrónica propia**: es un mecanismo electromecánico
que se acciona con un pulso de 24 V. El conector RJ-11 "kick" va a la
impresora, no a la tablet. Por tanto **no existe integración de cajón**: se abre
enviando el comando ESC/POS correspondiente al final del ticket de venta.

```
┌──────────────┐   USB/BT/Red    ┌────────────────────┐   RJ-11 24V   ┌──────────┐
│  TPV Android │ ──────────────► │ Epson TM-m30III    │ ────────────► │ APG      │
│  (cliente)   │   ESC/POS:9100  │ (impresora + DKD)  │   pulso       │ ECD330B  │
└──────────────┘                 └────────────────────┘                └──────────┘
```

Esto reduce la superficie de integración de tres periféricos a **un driver**.

Secuencia de una venta en efectivo:

```
TPV                    Impresora                  Cajón
 │                        │                        │
 │── ESC $ (init) ───────►│                        │
 │── texto del ticket ───►│  imprime               │
 │── GS V 66 0 (corte) ──►│  corta papel           │
 │── ESC p 0 25 250 ─────►│───── pulso 24V ──────►│  ABRE
 │◄───── ACK / estado ────│                        │
 │  "cobro cerrado"                              │
```

Los bytes del pulso (`0x1B 0x70 0x00 0x19 0xFA`) ya están identificados
correctamente en el prototipo; lo que falta es **enviarlos**.

---

## 3. Diagnóstico del prototipo `Propuesta bar la terraza`

Generado con Google AI Studio. ~5.400 líneas de Compose bien estructuradas, pero
**cero integración real de hardware y cero nube**. Verificado por inspección del
código fuente completo.

### 3.1 Lo que se conserva

| Elemento | Motivo |
|---|---|
| Estructura de paquetes `data/ model/ hardware/ sync/ viewmodel/ ui/` | Las fronteras están bien puestas |
| `model/Product.kt`, `model/Sale.kt` | Diseño de entidades sólido |
| `ProductDao`, `SaleDao`, `CashShiftDao` | Consultas parametrizadas; `deductStock` con guarda `AND stock >= :qty` evita stock negativo |
| `PosDatabase.kt` (patrón singleton + callback de semilla) | Correcto |
| Helpers de formato ESC/POS (`centerText`, `alignRight`, `formatTableRow`) | Reutilizables tal cual |
| `HardwareManager` como punto único de acceso al hardware | Decisión acertada |
| Compose + Material 3 + MVVM + StateFlow + Room | Stack adecuado para Android |

### 3.2 Lo que se reescribe

| Elemento | Problema detected |
|---|---|
| `SumUpAirDriver.kt` | **Simulación.** `executePayment()` genera `txId`, `authCode` y `last4` con `random()`. Sin SDK, sin BLE, sin cobro. Clase completa a eliminar |
| `EpsonPrinterDriver.kt` | **Simulación.** `printTicket()` hace `delay(600)` y escribe en un log en memoria. No hay ningún `java.net.Socket` en el proyecto |
| `ApgDrawerDriver.kt` | Los bytes del pulso se generan y **se descartan**: `printerDriver.getEscPosBytesForDrawerKick()` sin asignar destino |
| `CloudSyncManager.kt` | **Simulación.** Marca filas como sincronizadas con `delay(800)` y registra en log `✓ sincronizado con microservicio 'Sales-Service'`. Retrofit y OkHttp están declarados pero `grep` no encuentra ni una línea que los instancie |
| `QrScannerDialog.kt` | **No puede funcionar.** Las cuatro dependencias `camera2`, `camera-core`, `camera-lifecycle`, `camera-view` están comentadas en `build.gradle.kts` |
| `QrScannerDevice`, `StandDevice` en `model/Hardware.kt` | Dispositivos ficticios, incluidos BLE address y números de serie inventados |
| `SaleEntity` y todos los modelos monetarios | **`Double` para dinero** — ver §6.1 |

### 3.3 Lo que se elimina

| Elemento | Motivo |
|---|---|
| `libs.firebase.ai` + plugin `google-services` + `secrets` | Sin uso: `grep` no encuentra `GenerativeModel` ni una sola llamada a Firebase. Solo infla el APK |
| `metadata.json` → `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` | Declara una capacidad inexistente |
| `ArchitectureData.kt`, `ArchitectureDocs.kt`, `ArchitectureDocsScreen.kt`, `FlowchartViewer.kt` | La "propuesta técnica" mostrada dentro de la app es contenido, no código |
| Referencias a Kafka, Kong, Redis Cluster, gRPC, WebSockets | No aplican a la escala real (D2) |
| Testigos `ExampleUnitTest`, `ExampleRobolectricTest`, `ExampleInstrumentedTest` | Plantillas de Android Studio sin assertions |

### 3.4 Correcciones obligatorias a la propuesta escrita

`ArchitectureData.kt` contiene una propuesta textual. Estos puntos son
**incorrectos** y se corrigen:

1. **"SumUp Merchant SDK para Android, cifrado P2PE certificado"** → eliminado.
   Sustituido por `CardPaymentPort` con adaptadores por proveedor (D3).
2. **"TicketBAI"** → eliminado. No aplica a Castilla y León: es el régimen
   del País Vasco. El aplicable aquí es VERI*FACTU (RRSIF). Ver §6.5.
3. **`[QR VERI*FACTU / TICKETBAI EMITIDO]` impreso como texto** → corregir. Ver §6.5.
---

## 4. Arquitectura

### 4.1 Vista de capas (tablet)

```
┌──────────────────────────────────────────────────────────────────────┐
│  CAPA DE PRESENTACIÓN — Jetpack Compose + Material 3                 │
│  Pantalla Venta · Inventario · Caja · Escáner QR · Configuración     │
│  Accesibilidad: TalkBack, objetivos ≥48dp, contraste AA               │
└───────────────────────────────┬──────────────────────────────────────┘
                                │  StateFlow (flujo unidireccional)
┌───────────────────────────────▼──────────────────────────────────────┐
│  CAPA DE DOMINIO — Kotlin puro, sin dependencias de Android          │
│                                                                       │
│  ┌──────────────┐ ┌──────────────┐ ┌──────────────┐ ┌──────────────┐ │
│  │ Venta        │ │ Inventario   │ │ Caja         │ │ Fiscal       │ │
│  │ Carrito,     │ │ Stock,       │ │ Turnos,      │ │ RRSIF: cadena │ │
│  │ totales, IVA │ │ alertas,     │ │ arqueo,      │ │ hash, QR,    │ │
│  │              │ │ movimientos  │ │ descuadres   │ │ firma        │ │
│  └──────────────┘ └──────────────┘ └──────────────┘ └──────────────┘ │
│                                                                       │
│  ┌──────────────────────────────────────────────────────────────────┐ │
│  │ PUERTOS (interfaces) — la frontera que hace portable el sistema  │ │
│  │  CardPaymentPort · ReceiptPrinterPort · CashDrawerPort           │ │
│  │  BarcodePort · FiscalPort · SyncPort                             │ │
│  └──────────────────────────────────────────────────────────────────┘ │
└───────────────────────────────┬──────────────────────────────────────┘
                                │
┌───────────────────────────────▼──────────────────────────────────────┐
│  CAPA DE ADAPTADORES — implementaciones Android                      │
│  PspAdapter(PROYECTOR) · EscPosTcpAdapter · DrawerViaPrinterAdapter  │
│  · CameraXBarcodeAdapter · RoomRepository · WorkManagerSyncAdapter   │
└───────────────────────────────┬──────────────────────────────────────┘
                                │
┌───────────────────────────────▼──────────────────────────────────────┐
│  PERSISTENCIA LOCAL — Room (SQLite cifrado con SQLCipher)           │
│  products · sales · sale_lines · cash_shifts · fiscal_chain · outbox │
└──────────────────────────────────────────────────────────────────────┘

══════════════════════ RED (opcional, nunca bloqueante) ══════════════
                    ▼
┌──────────────────────────────────────────────────────────────────────┐
│  BACKEND — monolito modular (NestJS / TypeScript) sobre Docker       │
│  ┌─────────┬───────────┬──────────┬───────────┬──────────────────┐  │
│  │ ventas  │ inventario │  caja   │  fiscal   │  sync (ingesta)  │  │
│  └─────────┴───────────┴──────────┴───────────┴──────────────────┘  │
│           ↓ los módulos se comunican por interfaces, no por SQL directo│
│  ┌──────────────────────────────────────────────────────────────────┐ │
│  │ PostgreSQL 16 · almacenamiento de objetos para imágenes/facturas │ │
│  └──────────────────────────────────────────────────────────────────┘ │
│  API REST + SSE para avisos.  Sin broker, sin gateway, sin Redis.    │
└──────────────────────────────────────────────────────────────────────┘
```

**El dominio no sabe nada de Android.** Eso permite ejecutar todos los tests de
lógica de venta e inventario en la JVM sin dispositivo, y reutilizar los casos
de prueba en el backend.

### 4.2 Por qué un monolito modular y no microservicios

Con 1 local y 1 terminal (D2), hay entre 3 y 5 usuarios concurrentes. La
alternativa pedida implicaría:

| Consecuencia | Microservicios | Monolito modular |
|---|---|---|
| Unidades de despliegue | 7 | 1 |
| Transacciones distribuidas entre venta e inventario | Necesarias | No |
| Superficie que puede fallar un martes a las 3:00 | 7 servicios | 1 |
| Coste mensual mínimo viable | 90–150 € (VM por servicio) | ~8 € (un VPS) |
| Latencia añadida al cobro | +2 saltos de red | 0 saltos internos |

El patrón de **puertos y adaptadores** es justamente lo que permite extraer un
módulo a microservicio más adelante sin reescribir el dominio: cuando
`inventario` crezca, se levanta un servicio detrás de `SyncPort` y el resto no
cambia.

> **Opción intermedia considerada:** 3 servicios (ventas, inventario, sync) es
> razonable *si hubiera varios locales desde el día 1*. Como no los hay, añade
> orquestación sin ganar nada. Si abres el segundo local, esta decisión se
> revisa con datos reales.

### 4.3 Modos de operación

El sistema opera en dos modos y **el cobro nunca depende de ninguno**:

```
┌─────────────────────┐            ┌─────────────────────┐
│   MODO LOCAL        │   red OK   │  MODO CONECTADO     │
│                     │ ─────────► │                     │
│ Venta → Room DB     │            │ Venta → Room DB     │
│ Cola outbox acumula │            │ + POST al backend   │
│ Impresión local     │ ◄───────── │ + vaciado de outbox │
│ Ticket inmediato    │  sin red   │ Impresión local     │
└─────────────────────┘            └─────────────────────┘
     Un corte de fibra NO bloquea la caja.
```

`WorkManager` sincroniza cada 15 minutos, al recuperar la red, y al pulsar el
botón de sincronización manual. `ConnectivityManager` avisa del cambio de estado.

---

## 5. Componentes y responsabilidades

| Componente | Responsabilidad | No hace |
|---|---|---|
| **Dominio: Venta** | Carrito, líneas, descuentos, totales, IVA | No toca red, ni BD, ni Android |
| **Dominio: Inventario** | Stock, movimientos, alertas | No descuenta directamente; lo hace Venta |
| **Dominio: Caja** | Turnos, arqueo, descuadres | No registra ventas; las consume |
| **Dominio: Fiscal** | Cadena de hash, QR, firma (RRSIF) | No envía a la AEAT |
| **Room** | Persistencia local y cola `outbox` | No decide nada |
| **SyncAdapter** | Drena la outbox, reintenta con backoff | No reordena ni modifica ventas |
| **EscPosTcp** | Bytes ESC/POS por socket TCP | No formatea el ticket (eso es dominio) |
| **DrawerViaPrinter** | Envía el pulso `ESC p` | No sabe por qué se abre |
| **PspAdapter** | Cobra contra el proveedor | No registra la venta; devuelve el resultado |
| **Backend** | Consolida, valida, almacena, informa | No decide el precio de nada |

**Regla de oro:** los adaptadores traducen; el dominio decide. Un adaptador de
pago devuelve `PaymentResult`, y es el dominio quien, solo con ese resultado,
actualiza el stock y cierra la venta dentro de una transacción.

---

## 6. Modelo de datos

### 6.1 El dinero se guarda en céntimos enteros

**Esta es la corrección más importante del prototipo.** Hoy todo el sistema usa
`Double` para importes:

```kotlin
// ACTUAL — el prototipo
data class Product(val price: Double, val vatRate: Double = 0.21)
data class CartItem(...) { val lineTotal: Double get() = unitPriceWithDiscount * quantity }
```

`Double` no representa `0.10` de forma exacta. Con una bebida de 1,15 € y 4,90
€ en la misma venta, la suma acumula error de céntimo. En una caja que cuadra
al día, el descuadre aparece a mitad de semana y nadie sabe de dónde salió.

El modelo correcto:

```kotlin
// PROPUESTO — todo el dinero en céntimos (Long)
@JvmInline
value class Cents(val value: Long) : Comparable<Cents> {
    operator fun plus(other: Cents) = Cents(value + other.value)
    operator fun minus(other: Cents) = Cents(value - other.value)
    operator fun times(qty: Int) = Cents(value * qty)
    fun percent(p: Int): Cents = Cents(value * p / 100)   // redondeo explícito
    override fun compareTo(other: Cents) = value.compareTo(other.value)
    fun format(): String = "%d,%02d €".format(value / 100, abs(value % 100))
}
```

El tipo `value class` hace que no haya coste de boxing en el camino caliente, así
que el tipado fuerte no cuesta rendimiento.

En base de datos, **nunca `REAL` ni `FLOAT`**: columnas `NUMERIC(12,2)` en
PostgreSQL, y enteros en la entidad mapeada.

### 6.2 IVA: los precios en España se muestran con IVA incluido

Los precios de venta al público en España **incluyen el IVA**. El desglose del
ticket se calcula a posteriori:

```
Precio mostrado: 5,00 €  (IVA 21 % incluido)
  → Base imponible = 5,00 / 1,21 = 4,13 €
  → Cuota IVA      = 5,00 − 4,13   = 0,87 €
```

Con `Cents` esto es aritmética exacta: `500 * 100 / 121 = 413` céntimos. Nunca
`4.132231...`. La operación va en enteros y el redondeo es explícito.

Tipos de IVA a soportar en la tabla de productos:

| Tipo | Uso típico en hostelería |
|---|---|
| 21 % | General: bebidas, cerveza, comida preparada |
| 10 % | Reducida: ciertos alimentos, agua embotellada |
| 4 % | Superreducida: pan, leche, productos frescos sin elaborar |

La tabla de tipos de IVA será **configurable**, no un enum fijo: los tipos pueden
cambiar por normativa y un TPV que exige recompilar para subirlos no es operable.

### 6.3 Esquema de base de datos local (Room)

```
┌─────────────────────────────────────────────────────────────┐
│ products                                                     │
│   id TEXT PK · name · category · price_cents                 │
│   cost_cents · stock · min_stock_alert                       │
│   barcode · qr_code · vat_rate · is_active                   │
├─────────────────────────────────────────────────────────────┤
│ sale_lines                    ← NUEVO: el prototipo guardaba│
│   id TEXT PK                 las líneas como JSON en un      │
│   sale_id TEXT FK               campo de texto. Rompía las  │
│   product_id · name_snapshot    consultas de reporting.     │
│   qty · unit_price_cents        Se normaliza.               │
│   discount_pct · vat_rate · line_total_cents                 │
├─────────────────────────────────────────────────────────────┤
│ sales                                                     │
│   id TEXT PK · ticket_number · ts · subtotal_cents         │
│   vat_cents · total_cents · payment_method · status         │
│   operator_id · cash_given_cents · cash_change_cents       │
│   psp_tx_id · psp_auth_code · card_last4                    │
│   fiscal_record_id · sync_state                             │
├─────────────────────────────────────────────────────────────┤
│ cash_shifts                                                │
│   id TEXT PK · opened_ts · closed_ts · initial_cents        │
│   cash_sales_cents · card_sales_cents · qr_sales_cents      │
│   cash_in_cents · cash_out_cents · counted_cents            │
│   discrepancy_cents · notes                                 │
├─────────────────────────────────────────────────────────────┤
│ fiscal_records                          ← cadena RRSIF      │
│   id TEXT PK · invoice_id · huella · prev_huella            │
│   payload_json · qr_payload · signature · sent_at           │
│   aeat_status                                              │
├─────────────────────────────────────────────────────────────┤
│ outbox                                ← cola de sincroniz. │
│   id TEXT PK · entity_type · entity_id · payload_json      │
│   created_ts · attempts · next_attempt_ts · last_error      │
└─────────────────────────────────────────────────────────────┘
```

**Dos cambios estructurales frente al prototipo:**

1. **`sale_lines` en vez de `itemsJson`.** El prototipo serializaba las líneas
   del carrito a una cadena JSON dentro de `SaleEntity`. Con eso es imposible
   hacer "¿cuánto se vendió de la cerveza X este mes?" sin parsear cada fila en
   memoria. Se normaliza.
2. **`fiscal_records` con su propia tabla.** La cadena de hash del RRSIF necesita
   acceso al registro anterior de forma fiable y ordenable. Meterlo en el JSON de
   la venta lo haría frágil.

### 6.4 La outbox: cómo sobrevive una caída de red

El patrón **transactional outbox** es lo que garantiza que no se pierda ni una
venta. La escritura de la venta y la de su entrada en la cola ocurren en la
**misma transacción de Room**. O se guardan las dos, o no se guarda ninguna.

```
┌── TRANSACCIÓN ÚNICA DE ROOM ──────────────────────────────────┐
│                                                                │
│   1. INSERT sale        ┐                                       │
│   2. INSERT sale_lines  │  si algo falla → ROLLBACK completo  │
│   3. UPDATE products    │  no queda una venta sin línea ni      │
│      (descontar stock)  │  stock descontado sin venta           │
│   4. INSERT outbox      ┘                                       │
│                                                                │
└────────────────────────────────────────────────────────────────┘
              │
              │  red disponible
              ▼
   POST /sync  ──►  backend persiste  ──►  DELETE outbox row
```

Nunca se borra una fila de la `outbox` antes de que el backend confirme. Si el
POST falla, la venta sigue viva en local y se reintenta con backoff exponencial.

### 6.5 Cadena fiscal RRSIF (Veri*Factu)

Este es el módulo que requiere la decisión de (§1, D4) y la firma de tu asesor.
El diseño del dominio queda definido; **la emisión en firme no**.

**Plazos y alcance, verificados el 9 de octubre de 2026 contra la AEAT:**

| Obligado | Entrada en vigor obligatoria |
|---|---|
| Sociedades | **1 de enero de 2027** |
| Resto de obligados tributarios | **1 de julio de 2027** |

> Textuales de la [FAQ de la AEAT](https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes.html):
> «entrará en vigor de forma obligatoria el 1 de enero de 2027» y «el 1 de julio de
> 2027 para el resto de obligados tributarios». Base: RD 1007/2023, disposición
> final cuarta y artículo 3.1.

**Consecuencia práctica, y es la que tranquiliza:** antes de esa fecha se está
en *periodo de pruebas*, y ahí se pueden usar «sistemas antiguos no adaptados,
mientras no tengan obligación». **Hoy no existe ninguna obligación para este
negocio**, y por eso la fase 7 no bloquea a ninguna de las fases 1 a 5.

> ⚠️ **Límite de lo verificado.** He confirmado fechas y periodo de pruebas en
> fuente oficial. **No** he podido confirmar en la AEAT si un bar que emite
> sobre todo *tickets simplificados* queda dentro o fuera de la obligación, ni la
> distinción exacta entre factura, factura simplificada y ticket. Esa es la
> **primera** pregunta para el asesor fiscal, y la razón de que la fase 7 siga
> bloqueada detrás de esa consulta. No se escribe aquí ninguna interpretación
> propia sobre ese punto.

```
 Factura N-1                     Factura N                       Factura N+1
 ┌──────────────────┐           ┌──────────────────┐            ┌──────────────────┐
 │ Huella: A1B2...  │           │ Huella: C3D4...  │            │ Huella: E5F6...  │
 │                  │◄── prev ──│                  │◄── prev ──│                  │
 │                  │           │                  │            │                  │
 │ QR → AEAT        │           │ QR → AEAT        │            │ QR → AEAT        │
 └──────────────────┘           └──────────────────┘            └──────────────────┘
                                      │
                          ┌───────────▼────────────┐
                          │  hash = SHA-256(       │
                          │     prev_huella        │
                          │  ‖ campos_de_la_factura)│
                          │                        │
                          │  "‖" = concatenación    │
                          │  con separador concreto │
                          │  (fijado por el RRSIF)  │
                          └────────────────────────┘
```

**Qué hace el módulo fiscal, paso a paso:**

1. **Serializa** la factura al formato canónico que exige el RRSIF
   (concatenación ordenada de campos con separador fijo, sin JSON libre).
2. **Calcula** `huella = SHA-256(prev_huella ‖ serialización)`.
3. **Cadena**: guarda el registro con su huella y el identificador del anterior.
   Una factura sin su `prev_huella` válida se considera **omitida** — ese es
   exactamente el fraude que el sistema existe para detectar.
4. **QR de verificación**: URL que lleva la huella y los identificadores, para
   que el receptor compruebe la factura ante la AEAT.
5. **Firma** con el certificado del emisor.
6. **Envío** a la AEAT por el servicio VERI\*FACTU.

> ⚠️ **El formato canónico de serialización no se inventa.** Debe tomarse del
> esquema oficial (`XSD` publicado por la AEAT), no de este documento. Escribir
> una concatenación "razonable" produce hashes que la AEAT rechaza, y corregirlo
> después obliga a rehacer toda la cadena histórica.

**Modos de operación previstos:**

| Modo | Qué hace | Cuándo |
|---|---|---|
| `Lectura` | Calcula y guarda huellas; **no emite ni envía** | Desarrollo y pruebas |
| `Exportación` | Exporta el XML para un software de facturación existente | Si el asesor lo recomienda |
| `Emisión` | Genera QR, firma y remite a la AEAT | Solo tras la decisión del asesor |

El sistema arranca en `Lectura`. Cambiar de modo no requiere cambiar el dominio:
solo cambiar el adaptador `FiscalPort`.

---

## 7. Flujos críticos

### 7.1 Flujo de venta

```
┌────────┐        ┌─────────────┐      ┌──────────────┐      ┌──────────┐
│Camarero│        │  Compose    │      │  Domain      │      │   Room   │
└───┬────┘        └──────┬──────┘      │  SaleUseCase │      └────┬─────┘
    │                    │             └──────┬───────┘           │
    │ toca producto ────►│                    │                   │
    │                    │─── addLine ────────►│                   │
    │                    │                    │                   │
    │                    │◄── StateFlow ───────│                   │
    │◄── recomposición ──│   (carrito, total) │                   │
    │                    │                    │                   │
    │ "cobrar" ─────────►│                    │                   │
    │                    │─── checkout ───────►│                   │
    │                    │                    │                   │
    │                    │        ┌───────────▼────────────────┐  │
    │                    │        │  TRANSACCIÓN (Room)       │  │
    │                    │        │  1. INSERT sale           │──►│
    │                    │        │  2. INSERT sale_lines     │  │
    │                    │        │  3. UPDATE stock          │  │
    │                    │        │  4. INSERT outbox         │  │
    │                    │        └────────────────────────────┘  │
    │                    │                    │                   │
    │                    │◄── ventaId ─────────┘                   │
    │                    │                                          │
    │                    │─── formatTicket (dominio, sin I/O) ──►  │
    │                    │                                          │
    │                    │─── printerPort.print(bytes)             │
    │                    │                    │                   │
    │                    │         ┌──────────▼──────────────┐     │
    │                    │         │  EscPosTcpAdapter        │     │
    │                    │         │  socket → IP:9100        │     │
    │                    │         └─────────────────────────┘     │
    │                    │                                          │
    │◄── "Venta #0042 cerrada" ──────────────────────────────────┘
```

**Punto crítico:** si la impresión falla, **la venta sigue siendo válida**. Se
registra y se ofrece reimprimir. Perder una venta por un fallo de papel es
peor que emitir un ticket de más.

### 7.2 Flujo de impresión y cajón

```
 Domain                 PrinterPort          Socket           Impresora        Cajón
   │                        │                   │                 │               │
   │──print(ticket)────────►│                   │                 │               │
   │                        │─ESC @ ───────────►│                 │               │
   │                        │─ESC a n (align) ──►│── bytes ───────►│               │
   │                        │─texto CP437 ──────►│                 │  imprime     │
   │                        │─GS V 66 0 (corte)─►│                 │  CORTA       │
   │                        │─ESC p 0 25 250 ───►│── pulso 24V ──────────────────►│ ABRE
   │◄────── PrintResult ────┤                   │                 │               │
   │                        │◄──── ACK/error ────│                 │               │
   │  (si falla → reintento con backoff + avisar al camarero)
```

**Codificación:** los textos van en **CP437**, el juego de caracteres original de
las impresoras térmicas. Enviar UTF-8 produce `Ã±` donde debería decir `niño`. Es
un detalle que no falla en las pruebas hasta que un producto trae una `ñ`.

**Reintentos:** 3 intentos con backoff (0 s, 2 s, 5 s). Tras el tercero, la
venta se conserva y el ticket queda pendiente de reimpresión manual.

**Diagnóstico:** un botón de "imprimir de prueba" en Configuración que emite un
ticket corto con IP, estado de conexión y versión de la impresora. Es la
herramienta número uno de soporte.

### 7.3 Flujo de pago con tarjeta

La pasarela concreta no está decidida (depende del contrato que firmes). La
arquitectura no cambia con ella.

```
┌────────┐   ┌──────────┐   ┌──────────────┐   ┌─────────────┐
│Camarero│   │ Payment  │   │ CardPayment  │   │  Pasarela   │
└───┬────┘   │  Modal   │   │    Port      │   │  (PSP)      │
    │        └────┬─────┘   └──────┬───────┘   └──────┬──────┘
    │             │                │                  │
    │─ tariffa───►│                │                  │
    │             │── startPayment─┤                  │
    │             │   (Cents)      │───HTTPS──────────►│
    │             │                │                  │
    │             │                │◄─── Resultado ───│
    │             │                │                  │
    │             │      ┌─────────▼──────────┐       │
    │             │      │ ¿aprobada?         │       │
    │             │      └────┬───────────┬────┘       │
    │             │      SÍ  │           │ NO          │
    │             │           ▼           ▼            │
    │             │   cerrar venta   NO se registra    │
    │             │   desc. stock    la venta          │
    │◄─ resultado ─┤   en 1 transacc.  (y NO baja stock)│
```

**La regla que no se negocia:** si el cobro **falla o se cancela, no se descuenta
stock ni se registra la venta**. Una venta que falla al cobrar y aun así consume
inventario destruye la fiabilidad del stock.

Cuando el resultado sea ambiguo (timeout, pérdida de conexión), el resultado debe
ser `UNKNOWN`, no `FAILED`. **Un timeout no es un fallo**: puede que el cargo se
haya hecho. En ese caso la venta queda en estado `PENDIENTE_DE_CONFIRMAR` y se
consulta con la pasarela antes de cerrar. Confundir ambos casos es la fuente
típica de disputas con clientes.

### 7.4 Flujo de lectura de códigos

```
┌──────────┐   ┌──────────┐   ┌───────────┐   ┌──────────┐
│ Cámara   │   │ ML Kit   │   │BarcodePort│   │ Carrito  │
│ CameraX  │   │ Barcode  │   │           │   │          │
└────┬─────┘   └────┬─────┘   └─────┬─────┘   └────┬─────┘
     │              │                │              │
     │── frames ───►│                │              │
     │              │── código ─────►│              │
     │              │   detectado    │── lookup ───►│
     │              │                │   (Room)     │
     │              │                │              │
     │              │                │   ¿existe?   │
     │              │                │   ┌────┴────┐ │
     │              │                │  SÍ       NO │
     │              │                │   │         │ │
     │              │                │   ▼         ▼ │
     │              │                │ addLine  beep+
     │              │                │          error
```

- ML Kit **en el dispositivo** (`barcode-scanning` bundled). Sin Cloud Vision:
  sin coste por escaneo, sin latencia y **funciona sin conexión**, que es el
  requisito principal.
- Antirrebote de 1,5 s por código: evita añadir 5 cervezas de un barrido
  accidental.
- Feedback sonoro y háptico por escaneo, configurable (puede molestar en un
  local ruidoso).
- Modo "escaneo continuo" para producto suelto.

### 7.5 Flujo de sincronización

```
┌────────────┐    ┌──────────┐    ┌───────────┐    ┌─────────────┐
│ WorkManager│    │  outbox  │    │  Backend  │    │ PostgreSQL  │
└─────┬──────┘    └────┬─────┘    └─────┬─────┘    └──────┬──────┘
      │                 │                │                 │
      │ cada 15 min     │                │                 │
      │ o al recuperar  │                │                 │
      │ la red ────────►│                │                 │
      │                 │── POST /sync ─►│                 │
      │                 │  (lote)        │── INSERT ──────►│
      │                 │                │                 │
      │                 │◄── 200 + ack ──│                 │
      │                 │                │                 │
      │                 │── DELETE ────────── solo lo confirmado
      │                 │
      │   si falla → backoff exponencial (5s, 30s, 2min, 10min, máx 30min)
```

**Idempotencia:** cada venta lleva un UUID generado en el dispositivo. Si el
servidor ya tiene ese UUID, lo ignora y devuelve OK. Esto hace que **reintentar
nunca duplique una venta** — la propiedad más importante de todo el sistema de
sincronización.

**Por qué no WebSocket ni cola de mensajes:** con una terminal no hay a quién
empujar datos en tiempo real. La tablet **extrae**; no recibe. Un `GET` cada 15
minutos resuelve el caso de uso y es trivial de operar. Si algún día hay tres
terminales, se añade SSE para avisos — sin rehacer nada.

---

## 8. Stack tecnológico

### 8.1 Tablet (Android)

| Capa | Elección | Nota |
|---|---|---|
| Lenguaje | **Kotlin** + Coroutines | Se mantiene del prototipo |
| UI | **Jetpack Compose** + Material 3 | Se mantiene |
| Arquitectura | MVVM + UDF con `StateFlow` | Se mantiene |
| Inyección | **Hilt** | Nuevo. Sustituye la instanciación manual de `HardwareManager` |
| Persistencia | **Room + SQLCipher** | Room se mantiene; se cifra el fichero |
| Serialización | **kotlinx.serialization** | Sustituye a Moshi (menos plugins de KSP) |
| Red | **Retrofit + OkHttp** | Ya declarados; se usan de verdad |
| Cámara | **CameraX + ML Kit Barcode** | Descomentar del `build.gradle.kts` |
| Segundo plano | **WorkManager** | Nuevo. Sustituye al `CloudSyncManager` inventado |
| Ajustes | **DataStore** | Nuevo. Sustituye a `SharedPreferences` |
| Pruebas | JUnit 5 + Turbine + MockK | Nuevo. Hoy solo hay plantillas |

```kotlin
// minSdk sube de 24 a 26
// Motivo: BLE para lectores y suelo de seguridad razonable para una app
// que maneja datos fiscales y de pago. API 26 = Android 8.0 (2017).
defaultConfig {
    minSdk = 26
    targetSdk = 36
}
```

**Se elimina del `build.gradle.kts`:** `firebase-ai`, `firebase-appcheck-*`,
plugin `google-services`, `moshi-*` y `accompanist-permissions`.

**Identidad de la app:** `applicationId` deja de ser
`com.aistudio.sumuptpv.kzqp` y pasa a `es.laterraza.tpv`. El `namespace` deja de
ser `com.example`. Ese namespace no debe existir en el código que se distribuya.

### 8.2 Backend (monolito modular)

| Capa | Elección | Motivo |
|---|---|---|
| Lenguaje | **TypeScript + Node LTS** | Un solo lenguaje en todo el proyecto |
| Framework | **NestJS** | Módulos nativos: encaja con la decisión D5 |
| ORM | **Prisma** | Migraciones versionadas y tipado seguro |
| Base de datos | **PostgreSQL 16** | ACID, `NUMERIC` exacto, una sola fuente de verdad |
| Validación | class-validator | Frontera de confianza |
| Despliegue | **Docker Compose** en un VPS | Un comando, un estado, reversible |
| Alojamiento | Hetzner CX22 (unos 4 €/mes) + Cloudflare Tunnel | Sin puertos abiertos |

**Lo que se descarta de la propuesta original:** Keycloak, Kong Gateway, Redis,
RabbitMQ o Kafka, gRPC, WebSocket, y la mezcla de Go + Spring Boot + NestJS.
Ninguno tiene trabajo que hacer con un usuario.

```
┌───────── VPS Hetzner (unos 4 €/mes) ─────────────────────────┐
│                                                             │
│  ┌──────────── Cloudflare Tunnel ─────────────┐             │
│  │   tpv.laterraza.es ──► localhost:3000       │             │
│  │   Sin ningún puerto abierto en el firewall  │             │
│  └─────────────────────────────────────────────┘             │
│                                                             │
│  docker compose                                             │
│    ├── api        NestJS  :3000                              │
│    └── postgres   PostgreSQL 16  (volumen cifrado)          │
│                                                             │
└─────────────────────────────────────────────────────────────┘
```

El túnel de Cloudflare es lo que hace esto seguro sin tocar el firewall: el VPS
no expone ningún puerto a internet.

---

## 9. Seguridad

### 9.1 Datos de tarjeta: minimización del alcance PCI

Este es el punto de seguridad más importante de todo el diseño, y se resuelve
por arquitectura, no por configuración.

```
┌────────────┐        ┌──────────────┐        ┌─────────────┐
│  nuestra   │  HTTPS │  nuestra     │        │  PSP        │
│  tablet    │───────►│  app         │        │  (remoto)   │
│            │        │              │        │             │
│  conserva  │        │  NUNCA ve    │───────►│  ve el PAN  │
│  solo los  │        │  el PAN      │  SDK   │             │
│  4 últimos │        │              │  alojado│             │
└────────────┘        └──────────────┘        └─────────────┘
     │                        │                       │
     │                        │                       └── fuera de PCI
     │                        └── fuera de PCI            (cifrado y
     └── nunca almacena el PAN                          tokenizado por
                                                          el proveedor)
```

**Reglas:**

1. El PAN **nunca** pasa por nuestra app ni se almacena en el dispositivo.
2. Se usa el **SDK alojado** del proveedor. Con un navegador embebido nuestra
   app entraría de lleno en el alcance PCI-DSS.
3. Solo se persisten `last4`, `psp_tx_id` y `psp_auth_code`.
4. Los logs **nunca** incluyen datos de tarjeta. Se aplica un filtro explícito en
   el interceptor de OkHttp, no por disciplina del desarrollador.

### 9.2 Resto de medidas

| Ámbito | Medida |
|---|---|
| Base local | SQLCipher, clave generada en el **Android Keystore**, no extraíble |
| Transporte | TLS 1.3 en todas las conexiones |
| Credenciales | Tokens en el Keystore, nunca en `SharedPreferences` |
| Pantalla | Bloqueo automático tras inactividad configurable |
| Dependencias | Versiones fijadas con verificación de dependencias y aviso de CVE en CI |
| Compilación | Sin secretos en el repositorio; firma de release con clave fuera del árbol |
| Registros | Redacción de importes y referencias en modo debug |

---

## 10. Rendimiento y escalabilidad

### 10.1 El objetivo de rendimiento no es el caudal

Con unos pocos usuarios, el servidor es el punto: son unas decenas de peticiones
por minuto. El cuello de botella real **no está en la nube**: está en el táctil
de la tablet y en los 200 ms que tarda la impresora. Optimizar el backend sería
medir lo que no importa.

Las métricas que sí importan, con su presupuesto:

| Interacción | Presupuesto | Cómo se mide |
|---|---|---|
| Abrir la pantalla de venta | < 300 ms | Traza de navegación |
| Añadir un producto al carrito | < 50 ms | Actualización optimista del estado |
| Calcular el total con 30 líneas | < 10 ms | Prueba de referencia del dominio |
| Enviar el ticket e imprimir | < 1,5 s | Cronómetro ESC/POS |
| Cerrar la venta completa | < 2 s | Del "cobrar" al "cerrado" |

### 10.2 Escalar cuando haga falta

Hoy: un VPS. El camino de crecimiento está planeado, no implementado:

```
1 local, 1 terminal        →  VPS único                     (hoy)
2 a 5 locales              →  mismo código, un VPS más detrás
                             de un balanceador; la tablet no cambia
Más de 50 terminales       →  réplicas de lectura de PostgreSQL;
                             los módulos se extraen a servicios
                             usando las fronteras ya definidas
```

Cada paso no exige reescribir el cliente: la tablet habla con una API, y la API
escala por detrás.

---

## 11. Despliegue continuo

```
┌──────────────────── Cada push a main ──────────────────────┐
│                                                            │
│  1. Pruebas ─────► JUnit 5: dominio, adaptadores, DAO      │
│  2. Lint ────────► Detekt + ktlint                         │
│  3. Compilación ► APK firmado y versionado                 │
│  4. Publicación ─► artefacto con registro de cambios       │
│  5. Distribución ► canal interno de Play                   │
│                                                            │
│  Fallo en cualquiera de los pasos → no se publica          │
└────────────────────────────────────────────────────────────┘
```

**La tablet recibe las actualizaciones desde el canal interno de Play.** Una
sola tablet en un bar no merece un sistema de actualización propio: Play ya
resuelve la descarga, la verificación de integridad y la reversión.

**Reversión:** Play permite volver a una versión anterior desde la misma consola.
Un TPV que se queda sin herramienta de reversión es un TPV parado.

**La nube se despliega igual:** `main` → GitHub Actions → pruebas → `docker
compose pull && up -d` en el VPS. Si el healthcheck falla, la versión anterior
sigue en pie.

---

## 12. Monitorización

### 12.1 Qué se observa

| Ámbito | Señal | Dónde |
|---|---|---|
| **Negocio** | Ticket medio, ventas por hora | Panel en la app |
| **Caja** | Descuadre por método de pago | App → backend, cada día |
| **Hardware** | Estado de impresora y cajón | App y healthcheck |
| **Sincronización** | Profundidad de `outbox`, reintentos fallidos | App y backend |
| **Backend** | Latencia, errores 5xx, tamaño de la base | Sentry y registros |
| **Terminal** | Si la tablet sigue enviando latidos | Monitor externo de disponibilidad |

### 12.2 Alertas que merecen la pena

No todas las métricas merecen alerta. Estas sí, porque indican pérdida de
dinero o imposibilidad de cobrar:

```
AVISO     Cola de sincronización con más de 50 ventas pendientes de más de 1 hora
AVISO     Descuadre de caja superior a 5 € en un turno
AVISO     Impresora inaccesible durante más de 15 minutos
CRÍTICA   Terminal sin latido durante más de 30 minutos
CRÍTICA   Backend caído
```

El resto se consulta en el panel y no interrumpe a nadie.

### 12.3 Latido de la terminal

La tablet envía un latido al backend cada 5 minutos. Si pasan 30 minutos sin
recibir ninguno, salta la alerta crítica. Esto detecta el caso más grave y más
frecuente en un TPV de un solo local: **la tablet está apagada y nadie lo sabe
hasta que un cliente pide pagar.**

---

## 13. Documentación

| Documento | Para quién | Cuándo se actualiza |
|---|---|---|
| **ADRs** (`docs/adr/`) | Futuros desarrolladores | Con cada decisión estructural |
| **OpenAPI** (`/api/docs`) | Integradores | Se genera del código |
| **Runbook** | Cuando algo se rompe a las 3:00 | Tras cada incidente |
| **Manual de uso** | El camarero | Cuando cambia un flujo de pantalla |
| **Diagrama de arquitectura** | Todos | Con cada cambio de frontera |

**El Runbook es el documento más importante de la lista.** Un TPV no tiene
desarrollador de guardia. Si la impresora deja de responder, la respuesta debe
estar escrita: *"si el ticket no sale, comprueba (1) que tiene papel, (2) que la
luz de red parpadea, (3) pulsa Imprimir de prueba"*. Sin eso, cada incidencia se
convierte en una llamada a un amigo técnico.

---

## 14. Accesibilidad y usabilidad

Un TPV no es una aplicación de oficina. La usa alguien de pie, durante horas,
con las manos ocupadas y a veces con ruido de fondo. Eso cambia los criterios
de diseño.

| Requisito | Criterio concreto |
|---|---|
| Objetivos táctiles | Mínimo 48 dp; los productos de la pantalla de venta, 64 dp o más |
| TalkBack | Etiqueta en todos los elementos; el cobro se completa entero sin mirar la pantalla |
| Contraste | 4,5:1 para texto normal, 3:1 para texto grande |
| Color | Nunca es la única señal: el estado de impresora y cajón se marca con icono más texto |
| Tamaño de texto | Escalado del sistema hasta el 200 % sin cortar precios ni botones |
| Foco | Orden lógico; los diálogos atrapan el foco y lo devuelven |
| Formato | Castellano; fechas y moneda europeas (`dd/MM/aaaa`, `1.234,56 €`) |
| Velocidad | Un toque añade el producto. Sin diálogos de confirmación en el camino crítico |

**El criterio que más se olvida:** cobrar debe poder hacerse entero con TalkBack
activo. No es una casualidad: la misma interfaz que se usa rápido con las manos
ocupadas es la que necesita leer bien cuando hay prisa y luz de sol.

**Diseño para el ruido y la luz:** los estados de error se comunican con icono
y sonido, no solo con color, porque una pantalla junto a una cafetera a pleno
sol no se lee bien.

---

## 15. Plan de fases

Cada fase deja el sistema en un estado usable. Nada de esperar al final para
tener algo que probar en el bar.

| Fase | Contenido | Depende de | Entregable verificable |
|---|---|---|---|
| **0. Cimientos** | Proyecto limpio en `es.laterraza.tpv`, Hilt, dominio puro, `Cents`, esquema Room con `sale_lines` | — | Pruebas del dominio en verde en la JVM |
| **1. Venta e inventario** | Pantalla de venta, carrito, totales, IVA, stock | Fase 0 | **Se vende sin hardware** |
| **2. Impresión y cajón** | `EscPosTcpAdapter`, corte, pulso de cajón, reintentos | Fase 1 | **Ticket real y cajón que abre** |
| **3. QR y cámara** | CameraX + ML Kit, antirrebote, búsqueda por código | Fase 1 | Escaneo real de un código de producto |
| **4. Caja** | Turnos, arqueo, descuadres | Fase 1 | Cierre de caja con descuadre visible |
| **5. Nube y CI/CD** | Backend, `outbox`, idempotencia, despliegue, alertas | Fase 1 | Sincronización real y alerta que suena |
| **6. Pago con tarjeta** | `CardPaymentPort` y adaptador del proveedor | **Contrato firmado** | Cobro real contra tarjeta |
| **7. Fiscal** | Cadena RRSIF, QR, firma, modo lectura | **Asesor fiscal** | Hashes encadenados verificables |

**Las fases 1 a 5 no dependen de ninguna decisión externa:** se pueden empezar
mañana. Las fases 6 y 7 están bloqueadas por un contrato y por un asesor, y por
eso van al final.

**El orden no es arbitrario.** La fase 2 entrega más valor por hora de trabajo
que ninguna otra: convierte el prototipo en algo que imprime de verdad y
demuestra que la integración ESC/POS funciona sobre el hardware real, antes de
que haya nada más construido encima.

---

## 16. Riesgos

| Riesgo | Impacto | Mitigación |
|---|---|---|
| El formato RRSIF se implementa mal | Cadena inválida, facturas rechazadas | Partir del XSD oficial de la AEAT, no deducirlo. Validar con el asesor antes de emitir |
| El proveedor de pago tarda o no se contrata | Fase 6 bloqueada | `CardPaymentPort` permite cobrar en efectivo mientras tanto; las fases 1 a 5 no se ven afectadas |
| La impresora no está en red el día de la instalación | Fase 2 bloqueada | Diagnóstico previo y dirección IP fija antes del día de instalar |
| La tablet se queda sin batería o se apaga | Se para el local | Bloqueo de pantalla con tiempo de espera largo y aviso de carga |
| `fallbackToDestructiveMigration()` en producción | **Borrado de datos** en una actualización | Se elimina en la fase 0; migraciones explícitas |

El último merece énfasis: `PosDatabase` usa `fallbackToDestructiveMigration()`, que
**borra la base de datos** si el esquema no coincide. En desarrollo es cómodo. En
un TPV con ventas registradas es una pérdida de datos y de registros fiscales.
Se elimina en la fase 0.

Añado un riesgo que no estaba en la lista original y que me parece el más
probable de todos:

| **Que el Prototipo se interprete como producto terminado** | Se instala en el bar y falla el primer día | Este documento existe para evitarlo. Los tres drivers son `delay()`, la nube no existe y el QR fiscal es texto impreso |

---

## 17. Decisiones abiertas

Estas necesitan respuesta antes de construir:

| # | Pregunta | Bloquea | Cuándo |
|---|---|---|---|
| 1 | ¿Qué proveedor de pagos? Necesitamos SDK y contrato | Fase 6 | Antes de empezar la 6 |
| 2 | ¿El asesor fiscal autoriza software propio? | Fase 7 | Antes de empezar la 7 |
| 2b | **¿La empresa es SL o autónomo?** Cambia la fecha límite: 2027-01-01 o 2027-07-01 | Fase 7 | Inmediato, no cuesta nada saberlo |
| 3 | ¿En qué red está la impresora y qué IP tiene? | Fase 2 | Antes de la instalación |
| 4 | NIF del negocio y datos fiscales del titular | Fases 1 y 7 | Antes de emitir |
| 5 | ¿Qué roles de usuario habrá? (camarero, encargado) | Fase 4 | Antes de la 4 |
| 6 | Carta de productos y precios para la carga inicial | Fase 1 | Antes de la 1 |

Ninguna de las seis bloquea las fases 1 a 5.

---

## 18. Siguiente paso

Aprobado este documento, el orden de trabajo es:

1. **Fase 0** — proyecto limpio en `es.laterraza.tpv`, dominio puro, dinero en
   céntimos, esquema Room normalizado. Sin esto, todo lo demás arrastra los
   errores del prototipo.
2. **Fases 1 y 2** — venta, inventario e impresión real. En pocas semanas hay
   algo que cobra e imprime de verdad sobre el hardware que ya tienes.

Lo que **no** se empieza todavía: la pasarela de pago (falta contrato) y el
módulo fiscal (falta asesor). Ambos están diseñados aquí y listos para cuando
decidas.

---

## Fuentes consultadas

- AEAT — Sistemas Informáticos de Facturación y VERI\*FACTU:
  <https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu.html>
- AEAT — Preguntas frecuentes sobre el régimen:
  <https://sede.agenciatributaria.gob.es/Sede/iva/sistemas-informaticos-facturacion-verifactu/preguntas-frecuentes.html>
- RD 1007/2023, Reglamento del régimen de sistemas informáticos de facturación (RRSIF):
  <https://www.boe.es/buscar/doc.php?id=BOE-A-2023-22678>
- Epson TM-m30III Technical Reference Guide (ESC/POS):
  <https://files.support.epson.com/pdf/pos/bulk/tm-m30iii_trg_en_revb.pdf>

---

*Fin del documento. Pendiente de tu revisión antes de redactar el plan de
implementación detallado.*</new_string>