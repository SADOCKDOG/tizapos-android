# Módulos

Cada módulo tiene una responsabilidad y, sobre todo, una lista de cosas que
**no** hace. Saber dónde termina un módulo evita duplicar reglas en dos sitios.

## Mapa

```
┌──────────────────────────────────────────────────────────────┐
│  CAPA DE PRESENTACIÓN  (Android: Compose, ViewModels)        │
│  Venta · Inventario · Caja · Escáner · Configuración         │
└───────────────────────────┬──────────────────────────────────┘
                            │ usa casos
┌───────────────────────────▼──────────────────────────────────┐
│  DOMINIO  (Kotlin puro. Sin Android. Sin framework.)         │
│  Money · Cart · Venta · TurnoCaja · Producto                │
└───────────────────────────┬──────────────────────────────────┘
                            │ puertos (interfaces)
┌───────────────────────────▼──────────────────────────────────┐
│  APLICACIÓN  (Casos de uso. Orquesta puerto y adaptador.)   │
│  RegistrarVenta · CerrarTurno · EscanearCodigo · Sincronizar│
└───────────┬───────────────────────────┬──────────────────────┘
            │                           │
┌───────────▼─────────────┐ ┌───────────▼──────────────────────┐
│  ADAPTADORES            │ │  ADAPTADORES                     │
│  · Room (persistencia)  │ │  · ESC/POS TCP (impresora)       │
│  · HTTP (nube)          │ │  · ML Kit (cámara)               │
│  · Preferences (ajustes)│ │  · Proveedor de pago             │
└─────────────────────────┘ └──────────────────────────────────┘
```

**Por qué el dominio no importa nada de Android.** Un `Cart` que se puede
construir y probar en la JVM en 10 ms no necesita emulador para verificar que un
descuento se reparte bien. Y el día que el hardware cambie, el dominio no se
toca.

## Los módulos uno a uno

| Módulo | Hace | **No** hace |
|---|---|---|
| `money` | Céntimos enteros, IVA con reparto de redondeo | No sabe de la base de datos ni del formato local |
| `cart` | Líneas, cantidades, descuentos, totales | No cobra ni imprime |
| `venta` | Cierra una venta y produce el registro fiscal | No habla con la impresora |
| `turnocaja` | Apertura, arqueo, descuadre | No sabe qué es una venta en la nube |
| `inventario` | Stock, umbral de aviso, reposición | No descuenta stock por su cuenta: lo hace la venta |
| `escaneo` | antirrebote, modo continuo | No consulta el catálogo directamente: devuelve el código |
| `impresion` | Construye el ticket ESC/POS y lo envía | No decide si la venta es válida |
| `persistencia` | Room: entidades, DAOs, transacciones | No contiene reglas de negocio |
| `nube` | Sincroniza la `outbox` con reintentos | **Nunca bloquea el cobro** |
| `fiscal` | Cadena de huellas, QR, firma | **No emite** hasta que el asesor lo autorice |

## Los puertos

La frontera entre el dominio y el exterior son interfaces que declara el
dominio y que implementa la infraestructura. El dominio **no conoce** ninguna
clase concreta.

```kotlin
interface PrinterPort {
    suspend fun print(ticket: Ticket): PrintResult
    suspend fun openDrawer()
    suspend fun status(): PrinterStatus
}

interface FiscalPort {
    suspend fun record(sale: Sale): FiscalRecord   // Solo calcula y guarda
    // emit() se añade más adelante, tras la decisión del asesor fiscal
}
```

**Por qué los declara el dominio y no la infraestructura.** Si los declarase la
infraestructura, el dominio dependería de ella y la regla de la dependencia se
invierte: todo el proyecto acabaría importando Android. Es el mismo motivo por el
que una interfaz de dominio no se declara en el fichero que la usa.

## Por qué un monolito modular

| Criterio | Microservicios | Monolito modular |
|---|---|---|
| Unidades de despliegue | 7 | 1 |
| Usuarios previstos | 3-5 | 3-5 |
| Un ticket debe imprimirse | Coste de red entre servicios | Un `suspend` |
| Un fallo de red | Servicio caído | La venta ya está guardada |
| Operar en un bar | Meter 7 despliegues | Una app y un backend |

Con un solo local, los microservicios no aportan nada y cuestan latencia y
complejidad operativa en cada cobro. La modularidad se conserva **dentro** del
código, que es donde aporta valor: si algún día hiciera falta, un módulo se
extrae a un servicio sin tener que reescribir el dominio.

## Estructura de carpetas

```
app/src/main/java/es/laterraza/tpv/
├── domain/              Kotlin puro
│   ├── money/           Cents, VatRate
│   ├── cart/            Cart, CartLine
│   ├── venta/           Sale, SaleLine
│   ├── turno/           CashShift
│   └── producto/        Product
├── application/         Casos de uso
│   ├── puerto/          Interfaces (PrinterPort, FiscalPort, SyncPort…)
│   └── casos/           RegistrarVenta, CerrarTurno, EscanearCodigo
├── data/                Adaptadores
│   ├── db/              Room: entidades, DAOs, PosDatabase
│   ├── remoto/          Retrofit/Ktor, outbox
│   └── prefs/           Ajustes
└── ui/                  Compose
    ├── venta/           PantallaVenta, ViewModelVenta
    ├── inventario/
    ├── caja/
    ├── escaner/
    └── config/
```

## Módulos con dependencia externa

Se listan aparte porque son los únicos que no se pueden probar en la JVM.

| Adaptador | Depende de | Cómo se prueba |
|---|---|---|
| `EscPosTcpAdapter` | Impresora física | Ticket de prueba desde la app |
| `BarcodeAdapter` | Cámara | Escaneo real sobre el producto |
| `RemoteSyncAdapter` | Backend | Pruebas de contrato |
| `CardPaymentAdapter` | SDK del proveedor | Entorno de pruebas del proveedor |

Todo lo demás se prueba sin hardware, sin red y sin emulador.

Ver [Arquitectura](arquitectura.md) y [Diseño técnico](diseno/2026-10-09-terraza-tpv-design.md) §5.