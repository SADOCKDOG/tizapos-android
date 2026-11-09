# Fase 4, entrega 4: fiado — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** permitir cobrar «a cuenta» a clientes del bar, mantener su saldo pendiente y cobrarlo más tarde, sin que nada de ese dinero entre en la foto del cierre salvo como forma de pago en el Z.

**Architecture:** un dominio puro (`domain/cuenta/Fiado.kt`) define la cuenta de cliente, sus movimientos (alta de deuda y cobro posterior) y el saldo; no tiene Android ni Room. Un esquema nuevo (versión 11) guarda las cuentas de cliente y sus movimientos, y cada venta pagada «a cuenta» (`MetodoPago.A_CUENTA`) queda vinculada al cliente y a su movimiento de alta. Cobrar a cuenta reutiliza el camino de `CobrarEnEfectivo`: ticket, cierre de la cuenta de la mesa y apertura solo si hay efectivo. Saldar el saldo genera una venta normal (efectivo o tarjeta) con la que se liquida la deuda, sin tocar las ventas anteriores.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Room/SQLCipher (esquema de la versión 10 a la 11), JUnit 4, Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-09-fase4-caja-4-fiado-design.md` (pendiente de redacción tras aprobar este plan)

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room de la versión 10 a la 11 con `MIGRACION_10_11`, que no borra nada. Sin dependencias nuevas.
- El método `A_CUENTA` ya existe en `MetodoPago` (`domain/venta/Venta.kt:11`): no se añade otro.
- Un cobro «a cuenta» no suma en efectivo ni en tarjeta del cierre; sale en el Z, en «Por forma de pago» (como ya hace `ResumenCaja.kt:64`). No abre el cajón ni pide entregado/cambio.
- Cobrar a cuenta cierra la cuenta de mesa igual que cobrar: una sola transacción (venta, cierre, cola de impresión). Al cobrar cuenta, el ticket indica que es «A cuenta» y el cliente.
- Las deudas y los cobros quedan en el Registro (`audit_events`): alta del cliente, cobro «a cuenta» y cada pago del saldo.
- Las listas de clientes de Gestión y del diálogo de cobro son cerradas (alta a mano por el encargado); nada de texto libre en la UI, con la filosofía de «datos maestros editables» del proyecto.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest` y `./gradlew :app:assembleDebug`, en primer plano y nunca dos Gradle a la vez. `ComanderaViewModelTest > un fallo al cargar los empleados…` es intermitente conocida: si falla solo esa, relanzar una vez.
- Commits con el pie `Co-Authored-By: Claude Code <noreply@anthropic.com>` y `PR` con `🤖 Generated with [Claude Code](https://claude.com/claude-code)`. Nada de amend, reset ni force push. Squash sin borrar la rama remota (procedimiento histórico de este repo).
- No leer `keystore.properties` ni credenciales. Los subagentes no usan `adb`; la validación en el bar la hace el principal.

## Contexto del código (comprobado)

Rutas bajo `app/src/main/java/es/laterraza/tpv/` (`P/`) y `app/src/test/java/es/laterraza/tpv/` (`T/`).

- **Método ya reservado:** `MetodoPago.A_CUENTA` en `P/domain/venta/Venta.kt:11`; nombre «A cuenta» en `P/domain/caja/ResumenCaja.kt:64` y `P/ui/core/tickets/TicketsViewModel.kt:55`. Todo lo de «por forma de pago» ya lo lee por el nombre del enum; el fiado no entra en ninguna columna de caja (`P/data/repo/RoomTurnosRepository.kt:68`).
- **Cobro de referencia:** `CobrarEnEfectivo` (`P/application/cuenta/Cobrar.kt:39`) exige turno abierto y permiso `COBRAR`, crea `Venta.deCuenta` (con la comprobación pago == total), número de la serie `T`, trabajo de cajón + ticket, cierra la cuenta y registra `CobroAutormica`. `CobrarACuenta` reutiliza este esqueleto cambiando el `Pago` y sin cajón.
- **Venta y pago:** `P/domain/venta/Venta.kt`; `Pago(metodo, importe, entregado, cambio)`. Para «a cuenta», `entregado` y `cambio` son nulos; el ticket (`P/domain/impresion/Ticket.kt:31`, `maquetaTicket`) ya omite «Entregado/Cambio» cuando son nulos, pero no menciona «A cuenta» ni el cliente: hay que maquetarlo.
- **Cuenta de mesa:** `P/domain/cuenta/Cuenta.kt` (inmutable, versión, `cobrar(ventaId, ts)` cierra a COBRADA). No se reutiliza para la ficha del cliente: son dos conceptos (`Cuenta` = consumo del día; cuenta de cliente = ficha persistente del bar).
- **Migraciones:** `P/data/db/Migraciones.kt`, `PosDatabase.version` (hoy 10) y esquemas exportados en `app/schemas/.../10.json`; prueba de migración en `T/data/MigracionTest.kt`.
- **Gestión:** `GestionPantalla.kt` (`ScrollableTabRow`), patrón de pestañas con su ViewModel (`FichajesPantalla/ViewModel`, `VentasCamareroPantalla/ViewModel`). Registro en `RegistroViewModel.kt` (`queEs`, `nombreDeAjuste`, `linea`).
- **Auditoría:** tipos en `P/application/Puertos.kt` (`TipoEvento`, `TipoEntidad`), creación con `nuevoEvento(ids, ts, actor, tipo, entidad, id, datos)`.

## Estructura de ficheros

- `P/domain/cuenta/Fiado.kt` (nuevo): `CuentaCliente`, `MovimientoFiado`, `TipoMovimientoFiado`, saldo y validaciones.
- `P/data/db/CuentaClienteEntities.kt` (nuevo): entidades y DAO; `PosDatabase.kt`: versión 11; `Migraciones.kt`: `MIGRACION_10_11`.
- `P/data/repo/RoomCuentasClienteRepository.kt` (nuevo).
- `P/application/cuenta/Clientes.kt` (nuevo): puerto `CuentasClienteRepository` y casos `AltaCliente`, `ConsultarClientes`, `CobrarACuenta`, `SaldarCliente`.
- `P/domain/impresion/Ticket.kt`: marca «A cuenta» en el ticket.
- `P/ui/core/cuenta/CuentaPantalla.kt` y `CuentaViewModel.kt` (nuevos): diálogo de cobro y pantalla de clientes; ajustes en `SalaPantalla`/`SalaViewModel` o en la pantalla de cuenta existente.
- `P/ui/core/gestion/ClientesPantalla.kt` y `ClientesViewModel.kt` (nuevos); cambios en `GestionPantalla`, `RegistroViewModel`.

---

### Task 1: Dominio del fiado

**Files:**
- Create: `P/domain/cuenta/Fiado.kt`
- Test: `T/domain/cuenta/FiadoTest.kt`

**Interfaces:**
- Produces:

```kotlin
enum class TipoMovimientoFiado { ALTA, PAGO }

data class CuentaCliente(val id: String, val nombre: String, val activa: Boolean)
data class MovimientoFiado(val id: String, val clienteId: String, val tipo: TipoMovimientoFiado, val importe: Cents, val ventaId: String?, val ts: Long, val empleadoId: String)
```

**Steps:**
- [ ] Red con tests: saldo por cliente (alta suma, pago resta), un pago no puede dejar saldo negativo, importe positivo, nombre no vacío.
- [ ] Green: entidades inmutables, saldo como función pura de movimientos.
- [ ] Refactor: sin dependencias Android/Room en `domain/`.
- [ ] Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.cuenta.FiadoTest'`
- [ ] Commit: `git commit -m "Fiado: dominio de cuentas de cliente y movimientos"`

### Task 2: Esquema 11, migración y repositorio

**Files:**
- Create: `P/data/db/CuentaClienteEntities.kt`, `P/data/repo/RoomCuentasClienteRepository.kt`
- Modify: `P/data/db/Migraciones.kt`, `P/data/db/PosDatabase.kt`
- Test: `T/data/MigracionTest.kt` (añadir caso 10 → 11 con cuentas y ventas)

**Steps:**
- [ ] Red: migración sobre una base v10 con empleados y ventas; esquemas exportados coinciden.
- [ ] Green: tablas `client_accounts`, `account_movements`; `MIGRACION_10_11` sin borrar nada.
- [ ] Repositorio Room con `observa`, `insertar`, `actualizar` y movimientos por cliente.
- [ ] Run y commit: `git commit -m "Fiado: esquema 11 con cuentas de cliente"`

### Task 3: Casos de uso de clientes y cobro «a cuenta»

**Files:**
- Create: `P/application/cuenta/Clientes.kt`
- Test: `T/application/cuenta/ClientesTest.kt`

**Steps:**
- [ ] Red: alta de cliente valida nombre y no duplica; cobrar «a cuenta» exige turno, permiso `COBRAR`, cliente activo, registra la venta `A_CUENTA` y el movimiento ALTA en una transacción, cierra la cuenta y hace cola del ticket (sin cajón).
- [ ] Green: `CobrarACuenta` sale de `CobrarEnEfectivo` cambiando solo el pago y saltando el cajón.
- [ ] Green: `SaldarCliente(clienteId, importe, metodo, entregado, pin)` genera una venta normal por el importe saldado y un movimiento PAGO; nunca negativo.
- [ ] Run y commit: `git commit -m "Fiado: alta de clientes, cobro a cuenta y saldar saldo"`

### Task 4: Ticket «A cuenta» e informes de caja

**Files:**
- Modify: `P/domain/impresion/Ticket.kt`
- Test: `T/domain/impresion/TicketTest.kt` (buscar el existente de maqueta de ticket)

**Steps:**
- [ ] Red: el ticket de una venta `A_CUENTA` lleva la línea «A cuenta» y el nombre del cliente; no lleva «Entregado/Cambio».
- [ ] Green: `maquetaTicket` recibe el nombre del cliente o lo lee de la venta si ya viaja en ella; el Z «Por forma de pago» lista «A cuenta» con su importe.
- [ ] Run y commit: `git commit -m "Fiado: ticket a cuenta e informes"`

### Task 5: Cobro en pantalla y fichas de clientes

**Files:**
- Create: `P/ui/core/cuenta/CuentaPantalla.kt`, `P/ui/core/cuenta/CuentaViewModel.kt`
- Test: `T/ui/core/cuenta/CuentaViewModelTest.kt`

**Steps:**
- [ ] Red: diálogo de cobro con método «A cuenta» pide elegir cliente de la lista; sin clientes dados de alta, muestra el aviso y no cobra.
- [ ] Green: cableado con los casos de la Task 3; errores del dominio como «sin turno», «sin permiso» o «cliente dado de baja» bajo el campo.
- [ ] Run y commit: `git commit -m "Fiado: cobrar a cuenta desde la pantalla"`

### Task 6: Gestión › Clientes, Registro y documentación

**Files:**
- Create: `P/ui/core/gestion/ClientesPantalla.kt`, `P/ui/core/gestion/ClientesViewModel.kt`
- Modify: `GestionPantalla.kt`, `RegistroViewModel.kt`, docs
- Test: `T/ui/core/gestion/ClientesViewModelTest.kt`

**Steps:**
- [ ] Red: alta/baja de cliente, saldo con sus movimientos y saldar desde Gestión.
- [ ] Green: pestaña nueva en Gestión; tipos de auditoría `CLIENTE_DADO_DE_ALTA`, `COBRO_A_CUENTA` y `PAGO_FIADO` en `RegistroViewModel`.
- [ ] Docs: `docs/funciones.md`, `docs/modelo-datos.md` (versión 11) y `docs/runbook.md`.
- [ ] Run completo (`testDebugUnitTest`, `testReleaseUnitTest`, `assembleDebug`) y commit: `git commit -m "Fiado: Gestión › Clientes, Registro y documentación"`

### Task 7: Validación en el bar (pruebas 9.2 de la fase 4)

- [ ] 1) Alta de un cliente y cobro a cuenta; el ticket sale «A cuenta» sin abrir el cajón.
- [ ] 2) Saldo visible en Gestión › Clientes; saldo parcial y saldo total con venta normal generada.
- [ ] 3) Z del día: los «a cuenta» salen en «Por forma de pago» y no en el recuento.
- [ ] 4) Saldo que queda a cero deja de listar como deudor; un pago mayor que el saldo se rechaza.
- [ ] 5) Repetir en Instalación limpia y sobre esquema 10 (migración): las ventas y fichajes anteriores se conservan.
- [ ] Evidencias en `PRIVATE/evidencias/.../fase4-caja4-fiado/`.

### Task 8: PR

- [ ] Abrir la PR de `feat/fiado` hacia `main` con descripción, fusionar con squash **sin** borrar la rama remota (procedimiento histórico).

## Self-Review

- Cobertura de requisitos: Task 3 cubre el alta de deuda y la venta `A_CUENTA`; Task 4 la presentación y los informes; Task 1 impide saldos negativos; Task 2 la migración; Task 5 y 6 las pantallas; Task 7 y 8 la validación y la PR.
- Sin placeholder: cada tarea referencia ficheros y tests existentes del repo; ninguna lista es de texto libre.
