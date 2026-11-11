# Fase 4: correcciones y tarjeta manual — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que saldar un fiado sea un cobro con justificante y no una segunda venta, añadir «Tarjeta (manual)» a todos los cobros y cerrar los fallos importantes del fiado y del fichaje.

**Architecture:** el pago de un fiado es un movimiento `PAGO` del libro del cliente que lleva forma de pago, turno y número de justificante; el resumen de caja (`ResumenCaja`) gana el bloque «Cobros de fiado», y el esperado del cajón suma solo su efectivo. «Tarjeta (manual)» es un caso de uso de cobro hermano de `CobrarEnEfectivo` con `MetodoPago.TARJETA_MANUAL`. La venta «a cuenta» guarda el id del cliente y el nombre impreso va en el trabajo de impresión.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Room/SQLCipher (esquema de la versión 11 a la 12), JUnit 4, Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-11-fase4-correcciones-design.md`

**Revisiones de origen (fuera de git, con fichero:línea de cada hallazgo):** `.superpowers/sdd/revision-retroactiva-2026-11-11/fiado-review.md` y `fichaje-review.md`.

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room de la versión 11 a la 12 con `MIGRACION_11_12`, que no borra nada; exportar `12.json`. Sin dependencias nuevas.
- Saldar un fiado **no crea ninguna venta** ni pasa por la cola fiscal: es un `PAGO` en el libro con forma de pago, turno, quién, cuándo y número de justificante `P-000001`, `P-000002`…
- Formas de pago que ofrece la app: Efectivo, A cuenta y **Tarjeta (manual)** (`MetodoPago.TARJETA_MANUAL`). `MetodoPago.TARJETA` no se ofrece en ninguna pantalla hasta la fase 6.
- Tarjeta (manual): no abre el cajón, no pide entregado ni cambio, mismos permisos que cobrar (interruptor «Los camareros pueden cobrar» y PIN del encargado si está apagado) y exige la caja abierta de la jornada. Ticket: «Pagado con tarjeta».
- X y Z: «Tarjeta (manual)» en «Por forma de pago», fuera del esperado; bloque «Cobros de fiado» con número e importe por forma de pago; su efectivo **suma al esperado** del cajón; no suma en «Ventas» ni en el IVA. Los Z guardados antes se reimprimen igual.
- Datos del cliente: la venta, el libro y el Registro guardan el **id**; el nombre solo en la ficha y en el papel. El camarero elige cliente sin ver saldos.
- Lo ya emitido (ventas, tickets, Z) no cambia.
- Todo va al Registro, con quién lo pidió y, si hubo PIN, quién autorizó.
- Sin IP real, MAC, SSID, número de serie, huella, PIN ni datos del titular en código, documentos, commits o PR.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest` y `./gradlew :app:assembleDebug`, en primer plano y nunca dos Gradle a la vez. `ComanderaViewModelTest > un fallo al cargar los empleados…` es intermitente conocida: si falla solo esa, relanzar una vez.
- Commits con el pie exacto `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- No leer `keystore.properties` ni credenciales. Los subagentes no usan `adb`.

## Contexto del código (comprobado)

Rutas bajo `app/src/main/java/es/laterraza/tpv/` (`P/`) y `app/src/test/java/es/laterraza/tpv/` (`T/`).

- **Fiado:** dominio en `P/domain/cuenta/Fiado.kt` (`TipoMovimientoFiado { ALTA, PAGO }`, `CuentaCliente`, `MovimientoFiado`, `saldo(...)` que hoy lanza al leer un libro desordenado, `saldoDe`). Casos en `P/application/cuenta/Clientes.kt`: `CuentasClienteRepository` (:48), `AltaCliente` (:70), `BajaCliente` (:121), `RecuperarCliente` (:135), `ConsultarClientes` (:152), `CobrarACuenta` (:174), `SaldarCliente` (:254, hoy crea una venta en la serie T con `TARJETA` o efectivo: es lo que se rehace). Entidades en `P/data/db/CuentaClienteEntities.kt`. Pantallas `P/ui/core/gestion/ClientesPantalla.kt`/`ClientesViewModel.kt` y el diálogo de cobro a cuenta (`DialogoCobroACuenta.kt`, `CobroACuentaViewModel.kt`).
- **Cobro:** `CobrarEnEfectivo` en `P/application/cuenta/Cobrar.kt:39` (modelo para el cobro con tarjeta manual: caja abierta, permiso `Permiso.COBRAR` vía `ExigirPermiso`, una transacción con venta, cierre de cuenta, trabajo de impresión y Registro). Pantalla `P/ui/core/cobro/CobroPantalla.kt`/`CobroViewModel.kt`. `MetodoPago { EFECTIVO, TARJETA, TARJETA_MANUAL, A_CUENTA }` en `P/domain/venta/Venta.kt:11`; `Venta.clienteNombre` (:62) hoy no se guarda en la base.
- **Caja:** `ResumenCaja` (`P/domain/caja/ResumenCaja.kt`, `@Serializable`, textos de forma de pago en :62-63), `resumir(...)`, `calcularResumen` en `P/application/caja/CasosCaja.kt`, esperado en el cierre; `cardSales` en `P/data/repo/RoomTurnosRepository.kt:69` ya suma `TARJETA` y `TARJETA_MANUAL`. Maqueta del X/Z en `P/domain/impresion/Cierre.kt`.
- **Impresión:** `TipoTrabajo` en `P/domain/impresion/Trabajo.kt:7` (se guarda por nombre); `TrabajoImpresion.deCaja(...)`; maquetas al imprimir en `P/application/impresion/ColaImpresion.kt`.
- **Fichaje:** maqueta del papel en `P/domain/impresion/Fichajes.kt` (:41, :82), `ColaImpresion.kt:452`, `T/domain/impresion/FichajesMaquetaTest.kt:84-85`; Registro en `P/ui/core/gestion/RegistroViewModel.kt:177-180`; exportación en `P/application/personal/ExportarFichajes.kt`.
- **Pruebas:** la `Transaccion` falsa de `T/application/Fakes.kt` hoy no deshace nada; `Escenario`; `MigracionTest`.
- **Migraciones:** `P/data/db/Migraciones.kt`, `PosDatabase.kt` (`version = 11`).

## Estructura de ficheros

- `P/domain/cuenta/Fiado.kt`: forma de pago, turno y justificante en el pago; saldo robusto.
- `P/domain/venta/Venta.kt`: `clienteId`.
- `P/data/db/CuentaClienteEntities.kt`, ventas, trabajos de impresión, `Migraciones.kt`, `PosDatabase.kt`.
- `P/application/cuenta/Cobrar.kt`: `CobrarConTarjetaManual`.
- `P/application/cuenta/Clientes.kt`: `SaldarCliente` rehecho, `AnonimizarCliente`, permisos y Registro.
- `P/domain/caja/ResumenCaja.kt`, `P/application/caja/CasosCaja.kt`, `P/domain/impresion/Cierre.kt`: bloque «Cobros de fiado» y esperado.
- `P/domain/impresion/Justificante.kt` (nuevo) y `TipoTrabajo.JUSTIFICANTE`.
- Pantallas: `CobroPantalla`, `ClientesPantalla`, `DialogoCobroACuenta`, Sala (botón «Cobrar fiado»), diálogo de saldar común.

---

### Task 1: Dominio, esquema 12 y transacción de prueba que deshace

**Files:**
- Modify: `P/domain/cuenta/Fiado.kt`, `P/domain/venta/Venta.kt`, `P/data/db/CuentaClienteEntities.kt`, la entidad de ventas y su mapeo, la entidad de trabajos de impresión, `P/data/db/Migraciones.kt`, `P/data/db/PosDatabase.kt`, `T/application/Fakes.kt`
- Test: `T/domain/cuenta/FiadoTest.kt`, `T/data/MigracionTest.kt`, prueba Room del libro de clientes, prueba de la transacción falsa

**Interfaces:**
- Produces:

```kotlin
// MovimientoFiado gana (solo con tipo PAGO): formaPago: MetodoPago?, turnoId: String?, justificante: Long?
// Venta gana: clienteId: String? (solo en ventas A_CUENTA). clienteNombre deja de usarse para persistir.
// TrabajoImpresion gana: textoExtra: String? (nombre del cliente impreso en el original, para que la copia salga igual)

sealed interface EstadoSaldo { data class Correcto(val saldo: Cents) : EstadoSaldo; data object PorRevisar : EstadoSaldo }
/** Suma de altas menos pagos, sin depender del orden por hora; PorRevisar si da negativo. Nunca lanza. */
fun estadoSaldo(movimientos: List<MovimientoFiado>): EstadoSaldo

// CuentasClienteRepository gana: suspend fun siguienteJustificante(): Long  (correlativo, dentro de la transacción)
```

- [ ] **Step 1: Pruebas.**
  - **`FiadoTest`:**
    - El saldo es el mismo con los movimientos en cualquier orden.
    - Si el saldo sale negativo, devuelve `PorRevisar` y no lanza.
    - Los pagos guardan su forma de pago, el turno y el justificante.
  - **`MigracionTest` de 11 → 12:**
    - Parte de una base con clientes, altas, pagos y ventas «a cuenta», y nada se pierde.
    - Las columnas nuevas quedan a null en lo antiguo.
    - El primer justificante después de migrar es 1.
  - **Prueba Room del libro:** guarda y lee un pago con todos sus campos, y `siguienteJustificante` es correlativo.
  - **Transacción falsa (`Fakes.kt`):**
    - Si el bloque lanza, los cambios hechos en los repositorios falsos dentro de él se deshacen.
    - Basta con una instantánea y su restauración en los falsos que participan en el fiado y el cobro: ventas, cuentas, libro y trabajos.
- [ ] **Step 2:** comprobar que fallan.
- [ ] **Step 3: Implementar.**
  - Escribir `MIGRACION_11_12` con el SQL copiado de `12.json`.
  - Pasar a `version = 12`.
  - Cambiar las llamadas a `saldo(...)` por `estadoSaldo(...)`.
- [ ] **Step 4:** suite entera y `assembleDebug`.
- [ ] **Step 5: Commit** «Fiado: pagos con forma de pago y turno, saldo robusto y esquema 12».

---

### Task 2: Tarjeta (manual) en el cobro

**Files:**
- Modify: `P/application/cuenta/Cobrar.kt`, `P/ui/core/cobro/CobroPantalla.kt`, `CobroViewModel.kt`, la maqueta del ticket (forma de pago), el módulo Hilt o `CasosCore` si hace falta
- Test: `T/application/cuenta/CobrarConTarjetaManualTest.kt`, pruebas de `CobroPantalla`/`CobroViewModel`, prueba de la maqueta del ticket

**Interfaces:**
- Consumes: el patrón de `CobrarEnEfectivo` (permisos, caja abierta, transacción).
- Produces: `class CobrarConTarjetaManual { suspend operator fun invoke(cuentaId: String, version: Long, pin: String? = null): Venta }`.

- [ ] **Step 1: Pruebas.**
  - **La venta:** cierra la cuenta con una sola venta `TARJETA_MANUAL` y deja su trabajo de ticket y su evento en el Registro, todo en una transacción. Si falla, no queda nada.
  - **Caja:** no abre el cajón (no hay trabajo `CAJON`). Exige la caja abierta de la jornada; sin caja, pide abrirla, como el efectivo.
  - **Permisos:** con el interruptor de cobrar apagado, el camarero necesita el PIN del encargado y el encargado no.
  - **Ticket:** dice «Pagado con tarjeta».
  - **Pantalla:** el botón **Tarjeta (manual)** aparece junto a **Efectivo** y **A cuenta**. No pide importe entregado y confirma con «¿Cobrado en el terminal de tarjeta?».
- [ ] **Step 2: Implementar.**
- [ ] **Step 3: Suite entera** y `assembleDebug`.
- [ ] **Step 4: Commit** «Cobro: tarjeta manual».

---

### Task 3: Saldar un fiado como cobro, con justificante

**Files:**
- Modify: `P/application/cuenta/Clientes.kt` (`SaldarCliente`), `P/domain/caja/ResumenCaja.kt`, `P/application/caja/CasosCaja.kt` (resumen y esperado), `P/domain/impresion/Cierre.kt`, `P/domain/impresion/Trabajo.kt` (`TipoTrabajo.JUSTIFICANTE`), `P/application/impresion/ColaImpresion.kt`
- Create: `P/domain/impresion/Justificante.kt`
- Test: `T/application/cuenta/SaldarClienteTest.kt`, `T/domain/caja/ResumenCajaTest.kt`, `T/domain/impresion/CierreTest.kt`, `T/domain/impresion/JustificanteTest.kt`, `T/application/caja/` (esperado y cierre)

**Interfaces:**
- Consumes: Task 1 (`MovimientoFiado` con forma de pago, turno y justificante; `siguienteJustificante`; `estadoSaldo`).
- Produces:

```kotlin
class SaldarCliente {
    /** Pago de [importe] (≤ saldo) en [forma] (EFECTIVO o TARJETA_MANUAL); efectivo con [entregado]. Devuelve el número de justificante. */
    suspend operator fun invoke(clienteId: String, importe: Cents, forma: MetodoPago, entregado: Cents?, pin: String? = null): Long
}
class ReimprimirJustificante { suspend operator fun invoke(clienteId: String, justificante: Long) }
// ResumenCaja gana: cobrosFiado: List<LineaResumen> = emptyList()  (por forma de pago: número e importe); efectivoFiado: Cents = 0
```

- [ ] **Step 1: Pruebas.**
  - **El pago:** guarda un `PAGO` con forma de pago, turno de hoy, quién, cuándo y justificante correlativo. **No crea ninguna venta** ni nada en la cola fiscal. Va en una transacción con su trabajo `JUSTIFICANTE` y su evento en el Registro.
    - Si es en efectivo: pide entregado, calcula el cambio y abre el cajón.
    - Si es con tarjeta manual: no abre el cajón.
  - **Rechazos:**
    - un importe mayor que el saldo;
    - un cliente con «Saldo por revisar»;
    - la caja cerrada (pide abrirla);
    - una caja de otra jornada (como al cobrar).
  - **Permisos:** los mismos que cobrar (`Permiso.COBRAR`).
  - **Cliente dado de baja con saldo:** puede saldar.
  - **Resumen:**
    - El bloque «Cobros de fiado» trae el número y el importe por forma de pago.
    - El esperado del cajón suma solo el efectivo de los cobros de fiado.
    - «Ventas», los tickets y el IVA no cambian.
    - La venta «a cuenta» de origen sigue saliendo en «Por forma de pago» como «A cuenta».
    - Un Z guardado sin `cobrosFiado` se reimprime igual.
  - **Papel:** el bloque «Cobros de fiado» va en el X y el Z. El justificante lleva el texto de la spec §4, incluido «Justificante de pago (no es factura)» y `P-000001`.
  - **Reimpresión:** la copia sale igual que el original, con la marca «COPIA».
- [ ] **Step 2: Implementar.**
- [ ] **Step 3: Suite entera** y `assembleDebug`.
- [ ] **Step 4: Commit** «Fiado: saldar es un cobro con justificante, sin venta».

---

### Task 4: Fiado en pantalla, datos del cliente y Registro

**Files:**
- Modify: `P/application/cuenta/Clientes.kt` (`CobrarACuenta` con `clienteId`, permisos y Registro de baja/recuperar, `AnonimizarCliente`), `DialogoCobroACuenta.kt`, `CobroACuentaViewModel.kt`, `ClientesPantalla.kt`, `ClientesViewModel.kt`, la Sala (botón «Cobrar fiado»), la maqueta del ticket («A cuenta: NOMBRE»), `RegistroViewModel.kt`
- Create: un diálogo de saldar común a Gestión y la Sala
- Test: pruebas de los casos y de las pantallas afectadas

**Interfaces:**
- Consumes: Tasks 1–3 (`SaldarCliente`, `ReimprimirJustificante`, `estadoSaldo`, `TarjetaManual`).
- Produces: `class AnonimizarCliente { suspend operator fun invoke(clienteId: String) }`.

- [ ] **Step 1: Pruebas.**
  - **Venta «a cuenta»:**
    - Guarda el `clienteId`.
    - El ticket impreso dice «A cuenta: NOMBRE», con el nombre de la ficha en el momento de imprimir el original, guardado en el trabajo.
    - La copia sale igual aunque la ficha se haya renombrado o anonimizado.
  - **Diálogo de «A cuenta» en la Sala:**
    - Muestra solo los nombres de los clientes activos, sin saldos.
    - Un cliente con «Saldo por revisar» no se puede elegir y lleva el aviso.
  - **Sala › Cobrar fiado:**
    - Sirve a cualquiera que pueda cobrar.
    - Se elige el cliente y luego se ve **su** saldo.
    - Usa el diálogo común: importe, Efectivo o Tarjeta (manual), y entregado en efectivo.
    - Sale «Justificante P-000001 impreso».
  - **Gestión › Clientes:**
    - Saldar abre el mismo diálogo.
    - La ficha lista los pagos con su justificante, con **Reimprimir**.
    - **Anonimizar** solo funciona con saldo 0; en otro caso, sale un mensaje y no se cambia nada.
    - Baja, recuperar, renombrar y anonimizar exigen al encargado y quedan en el Registro (por id).
  - **Registro:**
    - No guarda el nombre del cliente, solo su id.
    - Muestra el nombre actual de la ficha, que tras anonimizar pasa a ser «Cliente NNNN».
- [ ] **Step 2: Implementar.**
- [ ] **Step 3: Suite entera** y `assembleDebug`.
- [ ] **Step 4: Commit** «Fiado: cobrar fiado desde la Sala, nombre en el ticket y anonimizar».

---

### Task 5: Correcciones del fichaje

**Files:**
- Modify: `P/domain/impresion/Fichajes.kt`, `P/application/impresion/ColaImpresion.kt`, `P/ui/core/gestion/RegistroViewModel.kt`, `P/ui/core/gestion/FichajesPantalla.kt`/`FichajesViewModel.kt`, `P/application/personal/ExportarFichajes.kt`
- Test: `T/domain/impresion/FichajesMaquetaTest.kt`, `T/ui/core/gestion/RegistroViewModelTest.kt`, pruebas de Fichajes y de exportar

- [ ] **Step 1: Pruebas.**
  - **Totales del papel:** el total de cada empleado dice «Total NOMBRE» y la cabecera dice «Empleado: NOMBRE» o «Todos».
  - **Marcas y horas:** un anulado sale como «Anulado» y un tramo con aviso de reloj como «Reloj dudoso». Los totales van en «7 h 30 min».
  - **Registro:** «Fichajes exportados» muestra el formato (CSV o papel), las fechas y el fichero.
  - **Botones:** Imprimir y Guardar CSV se desactivan mientras trabajan; una segunda pulsación no hace nada.
  - **Fuera de la transacción:** el fichero CSV se escribe fuera de la transacción de la base, y el evento del Registro, después de guardarlo.
  - **Corrección doble:** un tramo corregido dos veces exporta la original de la primera versión y los datos de la última.
- [ ] **Step 2: Implementar.**
- [ ] **Step 3: Suite entera** y `assembleDebug`.
- [ ] **Step 4: Commit** «Fichaje: totales del papel, Registro de exportaciones y doble pulsación».

---

### Task 6: Documentación

**Files:** `docs/runbook.md`, `docs/funciones.md`, `docs/modelo-datos.md`, `docs/planificacion.md`.

- [ ] **Step 1:** Escribir en el runbook:
  - **Tarjeta (manual):** cómo cobrar en el terminal de Comercia y luego en el TPV, y cómo comparar al cerrar con el cierre del terminal.
  - **Fiado:** saldar desde la Sala y desde Gestión, los justificantes y su reimpresión, anonimizar y «Saldo por revisar».
  - **Fichaje:** cambiar «día de la migración» por «jornada de negocio en curso» y explicar cómo sacar el CSV por cable.
- [ ] **Step 2:** Actualizar `funciones.md` y `modelo-datos.md` al esquema 12, con los pagos, el `clienteId` de las ventas y los justificantes. En `planificacion.md`, dejar el estado de la fase 4 coherente, con esta corrección en curso.
- [ ] **Step 3: Commit** «Documentación: tarjeta manual, cobros de fiado y correcciones».

---

### Task 7: Pruebas en el bar (controlador)

La lleva el controlador con el usuario, siguiendo la tabla del §9.2 de la spec, en la caja de pruebas y su impresora. **Imprime y abre el cajón**, así que hay que avisar antes. La prueba 7 instala encima de una caja con esquema 9 (como la real) y de una con esquema 11.

**Atención:** la caja de pruebas (`es.laterraza.tpv.debug`) tiene hoy la base de la rama `feat/inventario`, que usa una versión 12 distinta de esta. Si se instala esta rama encima, Room fallará, porque ve la misma versión con otro esquema. Antes de las pruebas hay dos caminos, y los dos necesitan la confirmación del usuario:

- borrar los datos de la app de pruebas (`pm clear es.laterraza.tpv.debug`), instalar una compilación de main con esquema 9 o 11, crear datos y luego instalar esta rama encima;
- o usar otro dispositivo.

La tablet real (`es.laterraza.tpv`) no se toca nunca así.
