# Arquitectura

## Idea central

El cobro **nunca depende de la red**. Esa es la restricción que ordena todo lo
demás. Todo el sistema está construido alrededor de que la venta se guarda en el
dispositivo antes de intentar hablar con nadie.

## Capas

```
┌──────────────────────────────────────────────────────────────────────┐
│  PRESENTACIÓN — Jetpack Compose + Material 3                         │
│  Core: Sala · Cuenta · Cobro · Caja · Inventario · Gestión           │
│  Comandera: Sala · Comanda · Mesa                                    │
│  Accesibilidad: TalkBack, objetivos ≥48dp, contraste AA               │
└───────────────────────────────┬──────────────────────────────────────┘
                                │  StateFlow (flujo unidireccional)
┌───────────────────────────────▼──────────────────────────────────────┐
│  DOMINIO — Kotlin puro, sin dependencias de Android                  │
│                                                                       │
│  Sala · Cuenta · Pases · Venta · Pago · Caja · Inventario · Fiscal   │
│                                                                       │
│  PUERTOS (interfaces):                                               │
│  CardPaymentPort · PrinterPort · FiscalPort · SyncPort · BarcodePort │
└───────────────────────────────┬──────────────────────────────────────┘
                                │
┌───────────────────────────────▼──────────────────────────────────────┐
│  ADAPTADORES — implementaciones Android                              │
│  ComerciaRestAdapter · SumUpCloudAdapter · EscPosTcpAdapter          │
│  Servidor y cliente LAN (Ktor) · RoomRepository · WorkManagerSync    │
└───────────────────────────────┬──────────────────────────────────────┘
                                │
┌───────────────────────────────▼──────────────────────────────────────┐
│  PERSISTENCIA LOCAL — Room (SQLite cifrado con SQLCipher)           │
└───────────────────────────────┬──────────────────────────────────────┘
                                │ red (opcional)
┌───────────────────────────────▼──────────────────────────────────────┐
│  BACKEND — monolito modular (NestJS / TypeScript) sobre Docker       │
│  ventas · inventario · caja · fiscal · sync                          │
│  PostgreSQL 16                                                        │
└──────────────────────────────────────────────────────────────────────┘
```

## Por qué puertos y adaptadores

El dominio no sabe qué es Android ni qué es una base de datos. Eso permite:

- Ejecutar los tests de venta e inventario en la JVM, sin emulador.
- Sustituir un proveedor de pago sin tocar la lógica de cobro.
- Extraer un módulo a microservicio el día que haya más locales, sin reescribir
  el dominio: basta con levantar otro adaptador detrás del mismo puerto.

**Regla de oro:** los adaptadores traducen; el dominio decide. Un adaptador de
pago devuelve `PaymentResult` y el dominio, solo con ese resultado, actualiza el
stock y cierra la venta en una transacción.

## TPV Core y comanderas

En el bar hay **un TPV Core** (la tablet de barra) y **varias comanderas** (móviles
de los camareros), todos con la misma app. Ver
[ADR 0002](adr/0002-core-y-comanderas.md).

- **El Core es la única fuente de verdad:** guarda la base de datos, sirve una API
  HTTP en la red local, gestiona la cola de impresión, habla con el datáfono y
  lleva la cadena fiscal y la outbox.
- **Las comanderas son clientes ligeros:** envían comandas al Core y reciben el
  estado de las mesas en vivo. No guardan ventas ni datos fiscales.
- **El servicio nunca depende de internet:** todo ocurre en la LAN del bar. El backend de
  este documento está aparcado: hoy no hay servidor propio. Lo único que sale del bar, si
  el encargado lo activa, es la [carta para la web](#la-carta-en-la-web).

## Monolito modular, no microservicios

Un local, un Core y unas pocas comanderas, entre 3 y 5 usuarios concurrentes.

| | Microservicios | Monolito modular |
|---|---|---|
| Unidades de despliegue | 7 | 1 |
| Transacciones distribuidas entre venta e inventario | Necesarias | No |
| Coste mensual mínimo | 90–150 € | ~4–8 € |
| Latencia añadida al cobro | +2 saltos | 0 saltos internos |

Las fronteras de módulos son justo la condición para poder extraer microservicios
más adelante. El diagrama no cambia, solo el despliegue.

## Dos modos, un cobro

```
┌─────────────────────┐            ┌─────────────────────┐
│   MODO LOCAL        │   red OK   │  MODO CONECTADO     │
│                     │ ─────────► │                     │
│ Venta → Room        │            │ Venta → Room        │
│ Cola outbox acumula │            │ + POST al backend   │
│ Ticket inmediato    │ ◄───────── │ + vaciado de outbox │
└─────────────────────┘  sin red   └─────────────────────┘
     Un corte de fibra NO bloquea la caja.
```

`WorkManager` sincroniza cada 15 minutos, al recuperar la red y al pulsar el
botón de sincronización manual.

## La outbox: por qué no se pierde una venta

El patrón **transactional outbox**. La venta y su entrada en la cola se escriben
en la **misma transacción de Room**.

> Con el modelo de hostelería, el stock se descuenta **al marchar** la comanda,
> no al cobrar ([modelo de datos](modelo-datos.md)). El paso 3 del esquema
> siguiente pasa a la transacción de la marcha; el principio es el mismo.

```
┌── TRANSACCIÓN ÚNICA DE ROOM ──────────────────────────────────┐
│   1. INSERT sale        ┐                                       │
│   2. INSERT sale_lines  │  si algo falla → ROLLBACK completo  │
│   3. UPDATE products    │  no queda una venta sin línea ni      │
│      (descontar stock)  │  stock descontado sin venta           │
│   4. INSERT outbox      ┘                                       │
└────────────────────────────────────────────────────────────────┘
              │ red disponible
              ▼
   POST /sync ──► backend persiste ──► DELETE fila de la outbox
```

Nunca se borra una fila de la outbox antes de que el backend confirme.

**Idempotencia:** cada venta lleva un UUID generado en el dispositivo. Si el
servidor ya tiene ese UUID, lo ignora y devuelve OK. Reintentar nunca duplica una
venta, que es la propiedad más importante del sistema de sincronización.

## La carta en la web

Desde la 0.11.0 la caja puede enviar **su carta, y solo su carta**, a la web del bar. Apagada de fábrica.

```
Room ──► ArmarCartaPublica ──► PublicadorCarta ──► CarteroHttp ──HTTPS, firmada──► recibir.php ──► carta.json
         (lista cerrada         (agrupa, late y     (sin redirecciones,             (web del bar)      ▲
          de campos)             reintenta)          10 s como mucho)                                 │ cada 30 s
                                                                                         página de la carta
```

- **Va siempre de la caja a la web.** La web no pide nada a la caja ni puede cambiarla: no se abre ningún puerto en el bar.
- **No usa la outbox.** De una venta importan todas; de la carta, solo la última. Si no hay red, las intermedias se pierden a propósito.
- **No toca el cobro.** Corre aparte, con sus propios hilos. Una web colgada no retrasa una venta.
- **El campo que no está en `CartaPublica` no sale.** No se envían los objetos del dominio.

Detalle: [manual técnico](manual-tecnico.md#24-la-carta-en-la-web).

## Ver también

- [Módulos](modulos.md) — responsabilidades de cada parte
- [Modelo de datos](modelo-datos.md) — esquema y tipos
- [Diseño técnico completo](diseno/2026-10-09-terraza-tpv-design.md) §4