# Arquitectura

## Idea central

El cobro **nunca depende de la red**. Esa es la restricción que ordena todo lo
demás. Todo el sistema está construido alrededor de que la venta se guarda en el
dispositivo antes de intentar hablar con nadie.

## Capas

```
┌──────────────────────────────────────────────────────────────────────┐
│  PRESENTACIÓN — Jetpack Compose + Material 3                         │
│  Venta · Inventario · Caja · Escáner · Configuración                 │
│  Accesibilidad: TalkBack, objetivos ≥48dp, contraste AA               │
└───────────────────────────────┬──────────────────────────────────────┘
                                │  StateFlow (flujo unidireccional)
┌───────────────────────────────▼──────────────────────────────────────┐
│  DOMINIO — Kotlin puro, sin dependencias de Android                  │
│                                                                       │
│  Venta · Inventario · Caja · Fiscal                                  │
│                                                                       │
│  PUERTOS (interfaces):                                               │
│  CardPaymentPort · ReceiptPrinterPort · CashDrawerPort               │
│  BarcodePort · FiscalPort · SyncPort                                 │
└───────────────────────────────┬──────────────────────────────────────┘
                                │
┌───────────────────────────────▼──────────────────────────────────────┐
│  ADAPTADORES — implementaciones Android                              │
│  PspAdapter · EscPosTcpAdapter · DrawerViaPrinterAdapter             │
│  CameraXBarcodeAdapter · RoomRepository · WorkManagerSyncAdapter     │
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

## Monolito modular, no microservicios

Un local, una terminal, entre 3 y 5 usuarios concurrentes.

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
en la **misma transacción de Room**:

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

## Ver también

- [Módulos](modulos.md) — responsabilidades de cada parte
- [Modelo de datos](modelo-datos.md) — esquema y tipos
- [Diseño técnico completo](diseno/2026-10-09-terraza-tpv-design.md) §4