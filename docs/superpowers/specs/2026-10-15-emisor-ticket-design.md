# Datos del bar: emisor real del ticket

| | |
|---|---|
| **Fecha** | 2026-10-15 |
| **Estado** | Aprobada |
| **Entregable** | El encargado escribe en Gestión los datos fiscales del bar; el ticket y la precuenta los imprimen, y cada venta conserva los de su momento |
| **Depende de** | Gestión › Sala (`2026-10-15-gestion-sala-zonas-mesas-design.md`), ya en `main` |
| **Rama** | `feat/emisor-ticket`, sacada de `main` |

## 1. Objetivo y principios

El ticket imprime hoy un emisor fijo en el código (`EMISOR_EJEMPLO`:
«Bar La Terraza» y «NIF pendiente», `ui/core/ticket/Maqueta.kt`). Es la
decisión abierta 4 del diseño general («NIF del negocio y datos fiscales del
titular») y el último bloqueante para usar un APK de release en el bar.

Requisito legal del emisor en la factura simplificada, según el RD 1619/2012,
art. 7.1.d) (BOE-A-2012-14696, consultado el 2026-10-15): NIF y nombre y
apellidos, razón o denominación social completa del obligado a expedirla. El
domicilio del expedidor **no** figura entre los datos obligatorios del art. 7.1.

Rigen los principios de las especificaciones anteriores:

- **Datos maestros editables desde Gestión.** El dueño los escribe en la tablet.
- **Nada se borra ni se sobrescribe.** Prohibidos en `data/db` `@Delete`,
  `@Query("DELETE` y `OnConflictStrategy.REPLACE` (salvo `OutboxDao.kt`).
- **El histórico no cambia.** Un ticket ya emitido se ve siempre con el emisor
  de su momento.
- `domain/` y `application/` no llevan Android, Hilt ni Room.
- **Datos privados.** Los datos reales del titular no van al código, a los tests,
  a la documentación ni a git: se escriben en la tablet. Los tests usan DNI
  inventados con letra correcta.

Decisiones tomadas con el usuario:

| Pregunta | Decisión |
|---|---|
| Origen de los datos | Ficha «Datos del bar» en Gestión, guardada en la base cifrada |
| Tipo de titular | Autónomo: el NIF es el DNI con su letra. Se aceptan DNI y NIE; sin CIF de sociedad |
| Sin datos fiscales | No bloquea el cobro; el ticket dice «Datos fiscales pendientes» y la Sala avisa |

## 2. Modelo y reglas (`domain/emisor`)

```kotlin
data class Emisor(
    val id: String,
    val nombreComercial: String?,   // opcional
    val titular: String,            // nombre y apellidos, obligatorio
    val nif: String,                // normalizado, obligatorio
    val direccion1: String?,
    val direccion2: String?,
    val telefono: String?,
    val ts: Long,
    val empleadoId: String,
)
```

| Campo | Obligatorio | Regla | Error |
|---|---|---|---|
| Nombre comercial | No | Recortado; hasta 40 caracteres; vacío = sin él | «El nombre comercial admite hasta 40 caracteres.» |
| Titular | Sí | Recortado; 1–60 caracteres | «Falta el nombre y apellidos del titular.» / «El titular admite hasta 60 caracteres.» |
| NIF | Sí | Normalizado (mayúsculas, sin espacios, guiones ni puntos); DNI o NIE válido | «Falta el NIF.» / «El NIF debe ser un DNI o un NIE.» / «La letra del NIF no corresponde al número.» |
| Dirección (2 líneas) | No | Recortadas; hasta 42 caracteres cada una | «Cada línea de la dirección admite hasta 42 caracteres.» |
| Teléfono | No | Solo cifras, espacios y un `+` inicial; 9–15 cifras | «El teléfono no es válido.» |

Validación del NIF (`validarNif(texto): ResultadoNif`):

- **DNI:** 8 cifras + letra. Letra = `"TRWAGMYFPDXBNJZSQVHLCKE"[número % 23]`.
- **NIE:** `X`, `Y` o `Z` + 7 cifras + letra. Se sustituye X→0, Y→1, Z→2 y se
  aplica la regla del DNI.
- Comprueba el formato y la letra, no que el NIF exista.

`Emisor.lineasCabecera(ancho)` devuelve las líneas centradas del encabezado:
nombre comercial (si hay), titular (partido por palabras si pasa del ancho),
`NIF: …`, dirección (si hay), `Tel. …` (si hay). Sin emisor:
«Datos fiscales pendientes».

## 3. Datos (`data/db`, migración 4→5)

Tabla nueva **`issuer_versions`**, solo de inserción (ABORT):

| Columna | Tipo |
|---|---|
| `id` | TEXT PK |
| `ts` | INTEGER NOT NULL |
| `employee_id` | TEXT NOT NULL |
| `trade_name` | TEXT NULL |
| `holder_name` | TEXT NOT NULL |
| `nif` | TEXT NOT NULL |
| `address_line1`, `address_line2`, `phone` | TEXT NULL |

Índice sobre `ts`. El emisor vigente es la fila de mayor `ts`.

**`sales`** gana `issuer_id TEXT NULL` con índice, sin clave foránea (como
`order_id`). Las ventas anteriores a la migración quedan en NULL y se ven como
«Datos fiscales pendientes», que es lo que imprimían.

La migración solo crea la tabla, añade la columna y el índice; no toca datos.
Se exporta `5.json`. La tabla `settings` no se usa: guarda un valor por clave y
aquí hace falta el histórico completo.

## 4. Casos de uso (`application/gestion/EdicionEmisor.kt`)

- **`ConsultarEmisor`**: `Flow<Emisor?>` con el vigente.
- **`GuardarEmisor(sesion, borrador)`**: `exigirEncargado(sesion, "cambiar los datos del bar")`;
  valida; si no cambia nada respecto al vigente, no hace nada; si cambia, inserta
  una versión nueva y registra `EMISOR_CAMBIADO` (`TipoEntidad.EMISOR`) con
  `antes`/`despues` y `nombre` = titular, todo en la misma `tx.ejecutar`.
- **Cobro** (`CobrarEnEfectivo`, hoy el único que crea ventas; el futuro cobro
  con tarjeta seguirá la misma regla): lee el emisor vigente dentro de la
  transacción del cobro y lo pone en `Venta.emisorId` (`null` si no hay);
  `VentaRepository.registrar` lo guarda en `sales.issuer_id`.
- **Tickets** (`ConsultarTickets` y la venta que llega a `TicketPantalla`): la
  venta trae su `Emisor?` por `issuer_id`.

## 5. Interfaz

- **Gestión › Datos del bar**: pestaña nueva al final, tras Registro. Ficha con
  los campos de §2, «Guardar» y los errores bajo cada campo, como en Sala. El NIF
  se ve normalizado al guardar. Debajo, una vista previa del encabezado del
  ticket con `lineasCabecera`.
- **Registro**: texto para `EMISOR_CAMBIADO`: «Datos del bar cambiados».
- **Ticket**: `maquetaTicket` usa el emisor de la venta; `maquetaPrecuenta` usa
  el vigente. Se elimina `EMISOR_EJEMPLO`.
- **Sala**: si no hay emisor vigente, una franja «Faltan los datos fiscales del
  bar» que abre Gestión (tras el PIN) en la pestaña Datos del bar.

## 6. Pruebas

- `validarNif`: DNI y NIE válidos (con espacios, guiones, minúsculas), letra
  incorrecta, longitud mala, prefijo de NIE no válido, CIF rechazado.
- Reglas de cada campo y `lineasCabecera` (con y sin opcionales, titular largo,
  sin emisor).
- `GuardarEmisor`: sin permiso, errores de validación, sin cambios (no inserta
  ni registra), cambio (inserta y registra con antes/después).
- Migración 4→5 sobre una base 4 con ventas: columna NULL, tabla vacía.
- Room de extremo a extremo: guardar emisor A, cobrar, guardar emisor B, cobrar;
  cada ticket muestra su emisor.
- `RegistroViewModel`: texto del evento nuevo (ajustar el umbral del test de
  constantes si hace falta).

## 7. Fuera de esta entrega

- CIF de sociedad y datos fiscales del cliente (factura completa).
- Pie libre del ticket.
- Veri\*Factu (fase 7): el emisor de esta tabla será el que firme, pero la
  firma, la huella y el QR no entran aquí.
