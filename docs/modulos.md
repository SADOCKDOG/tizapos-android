# Módulos

Cada módulo tiene una responsabilidad y, sobre todo, una lista de cosas que
**no** hace. Saber dónde termina un módulo evita duplicar reglas en dos sitios.

> La app es **una sola** para el TPV Core (tablet de barra) y las comanderas
> (móviles de los camareros). El rol se fija al emparejar el dispositivo. Ver
> [ADR 0002](adr/0002-core-y-comanderas.md).

## Mapa

```
┌──────────────────────────────────────────────────────────────────┐
│  PRESENTACIÓN  (Compose, ViewModels)                             │
│  Core:      Sala · Cuenta · Cobro · Caja · Inventario · Gestión  │
│  Comandera: Sala · Comanda · Marcha                              │
└───────────────────────────────┬──────────────────────────────────┘
                                │ usa casos
┌───────────────────────────────▼──────────────────────────────────┐
│  APLICACIÓN  (casos de uso; en el Core o llamando al Core)       │
│  AbrirCuenta · AñadirLineas · MarcharPase · AnularLinea          │
│  Precuenta · Cobrar · DividirCuenta · CerrarTurno                │
│  EmparejarDispositivo · RegistrarMerma · Sincronizar             │
└───────────────────────────────┬──────────────────────────────────┘
                                │ puertos (interfaces)
┌───────────────────────────────▼──────────────────────────────────┐
│  DOMINIO  (Kotlin puro. Sin Android. Sin framework.)             │
│  Money · Cuenta · Linea · Pase · Venta · Pago · Turno · Stock    │
└───────────────────────────────┬──────────────────────────────────┘
                                │
┌───────────────────────────────▼──────────────────────────────────┐
│  ADAPTADORES                                                     │
│  Room · Servidor LAN (Ktor) · Cliente LAN · ESC/POS TCP          │
│  Comercia REST · SumUp Cloud · HTTP nube · Keystore · ML Kit     │
└──────────────────────────────────────────────────────────────────┘
```

**Por qué el dominio no importa nada de Android.** Una cuenta que se puede
construir y probar en la JVM en 10 ms no necesita emulador para verificar que una
división a partes iguales reparte bien los céntimos. Y el día que el hardware
cambie, el dominio no se toca.

## Qué se ejecuta dónde

| | TPV Core | Comandera |
|---|---|---|
| Base de datos (Room + SQLCipher) | **Sí**, la única | No |
| Casos de uso | Se ejecutan aquí | Los pide al Core por la LAN |
| Impresión | **Sí**, toda | No |
| Datáfono | **Sí** | No |
| Fiscal y outbox | **Sí** | No |
| Estado de mesas | Lo publica | Lo recibe en vivo |

La comandera **no decide nada**: envía la intención ("añade estas líneas a la mesa
T4, versión 7") y muestra lo que el Core responde.

## Los módulos uno a uno

| Módulo | Hace | **No** hace |
|---|---|---|
| `money` | Céntimos enteros, IVA con reparto de redondeo | No sabe de la base de datos ni del formato local |
| `sala` | Zonas, mesas, ocupación | No sabe lo que se ha pedido |
| `cuenta` | Cuentas abiertas, líneas, versión, precuenta | No cobra ni imprime |
| `pases` | Pases configurables y marcha | No decide qué impresora usar |
| `venta` | Convierte una cuenta (o parte) en venta y produce el registro fiscal | No habla con la impresora ni con el datáfono |
| `pago` | `CardPaymentPort`, intentos de cobro, efectivo, pagos mixtos | No cierra la cuenta: solo devuelve el resultado |
| `turno` | Apertura, arqueo, descuadre | No sabe qué es una venta en la nube |
| `gestion` | Adelantado a la fase 1 (2026-10-11): alta y edición de platos, familias y precios; calendario de franjas y no disponibles; agotados; PIN del encargado; registro de cambios | No cobra ni cuenta nada: solo decide qué se puede pedir ahora. El PIN no se guarda en claro |
| `inventario` | Movimientos, escandallos, recuentos, mermas | No descuenta por su cuenta: lo hace la marcha |
| `personal` | Empleados, roles, PIN, dispositivos, emparejamiento | No guarda PIN ni tokens en claro |
| `impresion` | Cola, comandas por puesto, ticket, precuenta, respaldo | No decide si la venta es válida |
| `lan` | Servidor en el Core y cliente en la comandera, eventos en vivo | No contiene reglas de negocio |
| `persistencia` | Room: entidades, DAOs, transacciones | No contiene reglas de negocio |
| `nube` | Sincroniza la `outbox` con reintentos | **Nunca bloquea el servicio** |
| `fiscal` | Cadena de huellas, QR, firma | **No emite** hasta que el asesor lo autorice |

## Los puertos

La frontera entre el dominio y el exterior son interfaces que declara el
dominio y que implementa la infraestructura. El dominio **no conoce** ninguna
clase concreta.

```kotlin
interface PrinterPort {
    suspend fun print(printer: PrinterId, job: ByteArray): PrintResult
    suspend fun openDrawer(printer: PrinterId)
    suspend fun status(printer: PrinterId): PrinterStatus
}

interface CardPaymentPort {           // ver ADR 0003
    suspend fun charge(request: ChargeRequest): ChargeResult
    suspend fun queryStatus(attemptRef: ProviderRef): ChargeResult
    suspend fun cancel(attemptRef: ProviderRef): Boolean
}

interface FiscalPort {
    suspend fun record(sale: Sale): FiscalRecord   // Solo calcula y guarda
    // emit() se añade más adelante, tras la decisión del asesor fiscal
}
```

**Por qué los declara el dominio y no la infraestructura.** Si los declarase la
infraestructura, el dominio dependería de ella y la regla de la dependencia se
invierte: todo el proyecto acabaría importando Android.

## Por qué un monolito modular

| Criterio | Microservicios | Monolito modular |
|---|---|---|
| Unidades de despliegue | 7 | Una app y un backend |
| Usuarios previstos | 3-5 | 3-5 |
| Una comanda debe imprimirse | Coste de red entre servicios | Un `suspend` en el Core |
| Un fallo de red | Servicio caído | La cuenta ya está guardada en el Core |

Con un solo local, los microservicios no aportan nada y cuestan latencia y
complejidad operativa. La modularidad se conserva **dentro** del código, que es
donde aporta valor. El servidor LAN del Core no es un microservicio: es la misma
app exponiendo sus casos de uso a las comanderas.

## Estructura de carpetas

Lo marcado como implementado existe al cerrar la fase 1; el resto está previsto.

```
app/src/main/java/es/laterraza/tpv/
├── domain/              Kotlin puro
│   ├── money/           Cents, VatRate          (implementado)
│   ├── cart/            Cart, CartLine          (implementado; base de Cuenta)
│   ├── carta/           Familias, productos, formatos, franjas, disponibilidad (implementado)
│   ├── gestion/         Formato del PIN y espera tras fallos  (implementado)
│   ├── sala/            Zonas, mesas, pases, puestos (implementado)
│   ├── cuenta/          Cuenta, líneas, comandas    (implementado)
│   ├── venta/           Venta, pagos, desglose IVA  (implementado)
│   ├── turno/           CashShift
│   └── inventario/      StockItem, Recipe, StockMovement
├── application/         Casos de uso y puertos      (implementado: cuenta/, gestion/)
├── di/                  Módulos Hilt                (implementado)
├── data/                Adaptadores
│   ├── db/              Room: entidades, DAOs, PosDatabase   (implementado)
│   ├── repo/            Repositorios Room de los puertos     (implementado)
│   ├── seed/            Datos de referencia                  (implementado)
│   ├── lan/             Servidor (Core) y cliente (comandera)
│   ├── impresion/       EscPosTcpAdapter, cola
│   ├── pago/            ComerciaRestAdapter, SumUpCloudAdapter, FakeCardPayment
│   └── remoto/          Nube, outbox
└── ui/
    ├── core/            Sala, cuenta, cobro, ticket, gestión (implementado); caja, inventario
    └── comandera/       Sala, comanda, marcha
```

## Módulos con dependencia externa

Se listan aparte porque son los únicos que no se pueden probar en la JVM.

| Adaptador | Depende de | Cómo se prueba |
|---|---|---|
| `EscPosTcpAdapter` | Impresoras físicas | Ticket de prueba desde la app |
| Servidor y cliente LAN | Red local | Pruebas de integración en la JVM con el servidor en un puerto local; después, en el bar |
| `SumUpCloudAdapter` | API de SumUp | **Sandbox de SumUp** con el lector virtual Solo |
| `ComerciaRestAdapter` | Datáfono DX4000 | Terminal o simulador de Comercia, cuando llegue la apiKey |
| `RemoteSyncAdapter` | Backend | Pruebas de contrato |
| `BarcodeAdapter` (opcional) | Cámara | Escaneo real sobre el producto |

Todo lo demás se prueba sin hardware, sin red y sin emulador. El cobro con
tarjeta se prueba siempre primero contra `FakeCardPayment`, que simula también el
resultado desconocido.

## Impacto de la gestión de la carta en las fases siguientes

- La carta se gestiona desde la fase 1 (adelantado el 2026-10-11), no en la 2.
- Cuando lleguen comanderas y cocina con dispositivo propio, cocina podrá marcar
  agotado con el mismo caso `MarcarAgotado`; los empleados con nombre sustituirán
  al camarero genérico y al PIN único, y la comanda podrá avisar si un plato se
  agota con líneas pendientes.
- El agotado por existencias no es automático: lo propone el aviso de stock
  (fase 5, entrega 4) y lo marca una persona con `MarcarAgotado`; el escandallo
  calculará el coste del formato, que hoy se edita a mano en Gestión.
- El aviso de reloj de Gestión y `ultimaVentaTs` sirven también para el cierre
  de caja.
- `domain/` y `application/` de esta funcionalidad no dependen de Android, salvo
  el almacén del PIN: el core de Windows tendrá su propia implementación.

Ver [Arquitectura](arquitectura.md) y [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §5.
