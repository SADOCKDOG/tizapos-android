# Fase 5, entrega 3: mermas y recuentos — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** apuntar las mermas (solas al anular lo que se gastó, y a mano desde la ficha), contar el almacén entero a ciegas y ajustar las diferencias con apuntes nuevos, y ver un informe de mermas.

**Architecture:** el dominio (`domain/inventario/`) gana los tipos `MERMA` y `RECUENTO`, los motivos de merma, el consumo de una anulación, las diferencias de un recuento y el informe. `stock_movements` gana `count_id`, `void_reason_id` y `order_id`; dos tablas nuevas, `stock_counts` y `stock_count_lines`, guardan el recuento. Un servicio `MermaDeAnulacion` se llama dentro de la transacción de `AnularLinea` y `AnularCuenta`. Los recuentos y el informe son casos de uso nuevos con sus pantallas en Gestión › Stock.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Room/SQLCipher (esquema de la versión 14 a la 15), JUnit 4, Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-20-fase5-inventario-3-mermas-recuentos-design.md`

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room de la versión 14 a la 15 con `MIGRACION_14_15`, que no borra nada; exportar `15.json` y copiar de él el SQL. Sin dependencias nuevas.
- Cantidades en **milésimas enteras** (`Milesimas`) y dinero en `Cents`. Ningún `Double`, `Float` ni `BigDecimal` nuevo.
- El libro solo admite inserciones: ningún `UPDATE` ni `DELETE` sobre `stock_movements`. `SinBorradosTest` no admite borrados nuevos. Las líneas de un recuento solo se actualizan mientras está `ABIERTO`.
- Merma automática: al anular (línea o cuenta) si `MotivoAnulacion.seGasto(estado)` y el formato tiene escandallo; **un movimiento `MERMA` por producto de stock y anulación**, en negativo, en la **misma transacción** que la anulación; escandallo vigente al anular; ingrediente de baja → se apunta igual.
- Merma a mano: solo el encargado, producto activo, cantidad > 0 con las reglas de la entrega 1, motivos fijos «Rotura», «Caducado o en mal estado», «Consumo del personal», «Otro» (nota obligatoria). No cambia el coste.
- `MERMA` y `RECUENTO` guardan el coste unitario del producto del momento; su valor es |cantidad| × coste / 1000, al céntimo con la mitad hacia arriba.
- Recuento: del almacén entero, **ciego**, uno abierto a la vez, borrador guardado al momento, descartable (queda `DESCARTADO`); sin escribir = no contado = no se ajusta; teórico **al confirmar**; aviso si hubo movimientos del producto después de escribir su cantidad; confirmar en una transacción con un `RECUENTO` por producto con diferencia ≠ 0; confirmado inalterable; solo el encargado; Registro.
- Informe de mermas: entre dos jornadas (por defecto, el mes en curso), total, por motivo (las automáticas bajo «Anulación» y dentro por motivo de anulación) y por producto; los `RECUENTO` no son mermas; coste 0 → «sin coste». Solo en pantalla.
- Nunca el nombre del cliente de barra en una merma: en barra la nota dice «Barra».
- Las comanderas no cambian sus pantallas.
- Sin IP real, MAC, SSID, número de serie, huella, PIN ni datos del titular en código, documentos, commits o PR.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest` y `./gradlew :app:assembleDebug`, en primer plano y nunca dos Gradle a la vez. No hay pruebas intermitentes conocidas: si una falla, se investiga, no se relanza.
- Commits con el pie exacto `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- No leer `keystore.properties` ni credenciales. Los subagentes no usan `adb`.

## Review Focus

1. **Anular una cuenta con dos líneas del mismo ingrediente, una pendiente y otra servida, con motivo «Según el estado»** → solo la servida apunta merma, en un único movimiento. (Task 1 y Task 3)
2. **Anulación que falla después de calcular la merma** (versión de la cuenta cambiada, PIN que faltaba) → no queda ningún `MERMA`. (Task 3)
3. **Recuento con un producto escrito como 0 y otro sin escribir** → el primero se ajusta a 0; el segundo no se toca. (Task 1 y Task 4)
4. **Venta de un producto ya contado antes de confirmar** → teórico del momento de confirmar y el producto marcado con aviso; uno contado después de la venta, sin aviso. (Task 1 y Task 4)
5. **Confirmar dos veces o escribir en un recuento ya confirmado o descartado** → error, sin movimientos nuevos. (Task 4)

## Contexto del código (comprobado)

Rutas bajo `app/src/main/java/es/laterraza/tpv/` (`P/`) y `app/src/test/java/es/laterraza/tpv/` (`T/`).

- **Stock:** `TipoMovimientoStock { INICIAL, ENTRADA, CORRECCION, VENTA }`, `MotivoCorreccionStock`, `MovimientoStock(id, productoId, ts, jornada, tipo, cantidad, costeUnitario, motivo, nota, porId, ventaId)`, `existencias`, `valor` en `P/domain/inventario/Stock.kt`. `Milesimas` y `leerCantidad` en `Cantidad.kt`.
- **Casos de uso de stock:** `StockRepository`, `EntradaDeMercancia`, `CorregirStock` (patrón a copiar: `tx.ejecutar`, `paraGestion(sesion, id)`, `exigirActivo()`, `lanzarSiHay`, `nuevoEvento`, `datosDe`) y `ConsultarStock` en `P/application/inventario/Stock.kt`. Eventos `TipoEvento.STOCK_*` en `P/application/Puertos.kt:239`.
- **Escandallos:** `EscandallosRepository.escandallo(formatoId)`, `DescontarVenta` (patrón del descuento) en `P/application/inventario/Escandallos.kt`; `consumoDeVenta` en `P/domain/inventario/Escandallo.kt:45`.
- **Anular:** `AnularLinea` y `AnularCuenta` en `P/application/cuenta/Anular.kt`, dentro de `EditorCuenta.editar` (ya es una transacción, `P/application/cuenta/EditorCuenta.kt`). `MotivoAnulacion.seGasto(estado)` en `P/domain/cuenta/MotivoAnulacion.kt`. `LineaCuenta(formatoId, cantidad, estado, anulacion…)`, `Cuenta(mesaId, nombre…)`; `CatalogRepository.mesa(id)` en `P/application/Puertos.kt:51`.
- **Datos:** `StockEntities.kt`, `Migraciones.kt` (`MIGRACION_13_14` en la línea 344), `PosDatabase.kt` (versión 14 en la línea 103; lista de migraciones en la 161). Pruebas: `T/data/db/MigracionTest.kt`, `RoomStockRepositoryTest.kt`, `SinBorradosTest.kt`.
- **Pantallas:** `P/ui/core/gestion/StockPantalla.kt`, `StockViewModel.kt`, `StockDialogos.kt` (ficha con Entrada, Corrección, libro, «Ver más», errores dentro de la ficha).

---

### Task 1: Dominio de mermas, recuentos e informe

**Files:**
- Modify: `P/domain/inventario/Stock.kt`
- Create: `P/domain/inventario/Mermas.kt`, `P/domain/inventario/Recuento.kt`
- Test: `T/domain/inventario/MermasTest.kt`, `T/domain/inventario/RecuentoTest.kt`, `T/domain/inventario/StockTest.kt`

**Interfaces:**
- Produces:
  - `TipoMovimientoStock { INICIAL, ENTRADA, CORRECCION, VENTA, MERMA, RECUENTO }`.
  - `enum class MotivoMermaStock(val texto: String, val pideNota: Boolean = false) { ROTURA("Rotura"), CADUCADO("Caducado o en mal estado"), PERSONAL("Consumo del personal"), OTRO("Otro", pideNota = true), ANULACION("Anulación") }`. `ANULACION` no se ofrece en la pantalla: `motivosMermaAMano = listOf(ROTURA, CADUCADO, PERSONAL, OTRO)`.
  - `MovimientoStock` gana `motivoMerma: MotivoMermaStock? = null`, `recuentoId: String? = null`, `motivoAnulacionId: String? = null`, `cuentaId: String? = null`.
  - `fun valorMovimiento(cantidad: Milesimas, coste: Cents?): Cents` — |cantidad| × coste / 1000, mitad hacia arriba; `Cents.ZERO` si el coste es nulo o 0.
  - `data class LineaAnulada(val formatoId: String, val cantidad: Int, val seGasto: Boolean)`.
  - `fun consumoDeAnulacion(lineas: List<LineaAnulada>, escandalloDe: (String) -> List<LineaEscandallo>): Map<String, Milesimas>` — suma por producto solo de las que `seGasto`; cantidades positivas (el caso de uso las niega).
  - `enum class EstadoRecuento { ABIERTO, CONFIRMADO, DESCARTADO }`.
  - `data class Recuento(val id: String, val estado: EstadoRecuento, val empezadoTs: Long, val empezadoPor: String, val cerradoTs: Long?, val cerradoPor: String?, val jornada: LocalDate)`.
  - `data class LineaRecuento(val recuentoId: String, val productoId: String, val contado: Milesimas?, val contadoTs: Long?, val teorico: Milesimas? = null, val costeUnitario: Cents? = null)`.
  - `data class DiferenciaRecuento(val productoId: String, val contado: Milesimas, val teorico: Milesimas, val diferencia: Milesimas, val valor: Cents, val cambioDuranteRecuento: Boolean)`; `valor` lleva el signo de la diferencia.
  - `fun diferencias(lineas: List<LineaRecuento>, teoricos: Map<String, Milesimas>, costes: Map<String, Cents>, ultimoMovimientoTs: Map<String, Long>): List<DiferenciaRecuento>` — solo las líneas con `contado != null`; `cambioDuranteRecuento = ultimoMovimientoTs[p] > contadoTs`.
  - `data class InformeMermas(val total: Cents, val porMotivo: List<TotalMerma>, val porProducto: List<TotalMerma>, val sinCoste: Set<String>)` y `data class TotalMerma(val clave: String, val texto: String, val cantidad: Milesimas?, val valor: Cents)`; `fun informeMermas(movimientos: List<MovimientoStock>, nombreProducto: (String) -> String, unidadDe: (String) -> UnidadStock, textoMotivoAnulacion: (String) -> String): InformeMermas` — solo `MERMA`; por motivo: los manuales por `motivoMerma.texto`, los de anulación como «Anulación · <texto del motivo de anulación>»; por producto con cantidad (en positivo) y valor; ordenados por valor de mayor a menor; `sinCoste` = productos con alguna merma de coste nulo o 0.

- [ ] **Step 1: Pruebas que fallan** en `MermasTest`, `RecuentoTest` y `StockTest`:
  - `valorMovimiento(Milesimas(-200), Cents(300)) == Cents(60)`; `valorMovimiento(Milesimas(-15), Cents(1240)) == Cents(19)` (18,6 → 19); coste nulo y 0 → `Cents.ZERO`.
  - `consumoDeAnulacion`: dos líneas del mismo formato (caña con 200 de barril), cantidad 2 gastada y cantidad 1 no gastada → `{barril: 400}`; formato sin escandallo → mapa vacío; dos formatos con el mismo ingrediente → suma.
  - `diferencias`: contado 28 000 frente a teórico 28 800 con coste 300 → diferencia −800, valor −240; contado 0 → diferencia = −teórico; línea con `contado = null` → no sale; `ultimoMovimientoTs` posterior a `contadoTs` → `cambioDuranteRecuento = true`; anterior o ausente → `false`.
  - `informeMermas`: una rotura manual de 200 a 300 y una anulación «Rotura o caída» de 400 a 300 → total 180, por motivo «Anulación · Rotura o caída» 120 y «Rotura» 60 en ese orden; por producto 600 y 180; un `RECUENTO` y una `VENTA` no cuentan; una merma con coste nulo → producto en `sinCoste`.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests '*inventario.MermasTest' --tests '*inventario.RecuentoTest'` → FAIL (no compila).
- [ ] **Step 3:** implementar lo de **Interfaces**. `consumoDeAnulacion` reutiliza la misma agregación que `consumoDeVenta` (extraer la suma común en una función privada; `consumoDeVenta` no cambia de comportamiento).
- [ ] **Step 4:** las pruebas de `*inventario*` pasan, incluidas las de `EscandalloTest`.
- [ ] **Step 5: Commit** «Inventario: dominio de mermas, recuentos e informe».

### Task 2: Esquema 15 y repositorios

**Files:**
- Modify: `P/data/db/StockEntities.kt`, `P/data/db/Migraciones.kt`, `P/data/db/PosDatabase.kt`, el repositorio Room de stock y sus mapeos, `P/application/inventario/Stock.kt` (`StockRepository`)
- Create: `P/data/db/RecuentoEntities.kt` (entidades y DAO de `stock_counts` y `stock_count_lines`), `P/application/inventario/Recuentos.kt` (solo la interfaz `RecuentosRepository` en esta tarea), su implementación Room y el binding Hilt
- Create: `app/schemas/.../15.json` (exportado)
- Test: `T/data/db/MigracionTest.kt`, `T/data/db/RoomStockRepositoryTest.kt`, `T/data/db/RoomRecuentosTest.kt`, `T/data/db/SinBorradosTest.kt` (sin cambios: debe seguir pasando)

**Interfaces:**
- Consumes: Task 1 (`MovimientoStock`, `Recuento`, `LineaRecuento`, `EstadoRecuento`).
- Produces:
  - `stock_movements` + columnas `count_id TEXT`, `void_reason_id TEXT`, `order_id TEXT` (nulas). `reason` guarda `MotivoCorreccionStock.name` en `CORRECCION` y `MotivoMermaStock.name` en `MERMA`.
  - `stock_counts(id TEXT PK, state TEXT, started_ts INTEGER, started_by TEXT, closed_ts INTEGER NULL, closed_by TEXT NULL, business_date TEXT)`.
  - `stock_count_lines(count_id TEXT, product_id TEXT, counted_milli INTEGER NULL, counted_ts INTEGER NULL, expected_milli INTEGER NULL, unit_cost_cents INTEGER NULL, PK(count_id, product_id))`, claves ajenas a `stock_counts` y `stock_products`, índice por `product_id`.
  - `StockRepository` gana `suspend fun mermas(desde: LocalDate, hasta: LocalDate): List<MovimientoStock>` (tipo `MERMA`, jornadas inclusivas) y `suspend fun ultimoMovimientoTs(productoIds: Collection<String>): Map<String, Long>`.
  - `interface RecuentosRepository { suspend fun abierto(): Recuento?; suspend fun insertar(r: Recuento); suspend fun cerrar(id: String, estado: EstadoRecuento, ts: Long, porId: String); suspend fun lineas(recuentoId: String): List<LineaRecuento>; suspend fun guardarLinea(l: LineaRecuento); suspend fun confirmados(): List<Recuento>; suspend fun recuento(id: String): Recuento? }`. `cerrar` solo actualiza una fila en `ABIERTO` (`WHERE state = 'ABIERTO'`) y devuelve si cambió (`Boolean`); `guardarLinea` es un upsert que solo escribe si el recuento está `ABIERTO`.
- `MIGRACION_14_15` añade lo anterior con el SQL de `15.json`, sin tocar datos.

- [ ] **Step 1: Pruebas que fallan:**
  - `MigracionTest`: 14 → 15 conserva los movimientos (incluido un `VENTA` con `sale_id`) y crea las tablas vacías; la cadena 9 → 15 pasa sobre la base con datos de las fases 4 y 5.
  - `RoomStockRepositoryTest`: un `MERMA` con `motivoMerma`, `motivoAnulacionId`, `cuentaId` y coste se lee igual; `mermas(desde, hasta)` filtra por jornada y tipo; `ultimoMovimientoTs` devuelve el último por producto.
  - `RoomRecuentosTest`: insertar y leer el abierto; `guardarLinea` dos veces sobrescribe; `cerrar` pasa a `CONFIRMADO` una vez y la segunda devuelve `false`; `guardarLinea` en un cerrado no cambia nada.
- [ ] **Step 2:** las pruebas fallan.
- [ ] **Step 3:** entidades, DAO, migración, versión 15 en `PosDatabase` (comentario como el de la 14), mapeos, repositorio y binding.
- [ ] **Step 4:** pasan las nuevas, `SinBorradosTest` y toda la suite.
- [ ] **Step 5: Commit** «Inventario: esquema 15 con mermas y recuentos».

### Task 3: Mermas al anular y a mano

**Files:**
- Modify: `P/application/cuenta/Anular.kt`, `P/application/inventario/Stock.kt`, `P/application/inventario/Escandallos.kt`, `P/application/Puertos.kt` (eventos)
- Test: `T/application/inventario/StockCasosTest.kt`, `T/application/inventario/MermasCasosTest.kt`, las pruebas existentes de anular (`T/application/cuenta/`)

**Interfaces:**
- Consumes: Task 1 y Task 2.
- Produces:
  - `class MermaDeAnulacion @Inject constructor(stock: StockRepository, escandallos: EscandallosRepository, catalogo: CatalogRepository, ids: IdGenerator) { suspend operator fun invoke(cuenta: Cuenta, lineas: List<LineaAnulada>, motivo: MotivoAnulacion, ts: Long, jornada: LocalDate, porId: String) }` — en `Escandallos.kt`. Un `MERMA` por producto con `Milesimas(-consumo)`, `costeUnitario` = coste actual del producto, `motivoMerma = ANULACION`, `motivoAnulacionId = motivo.id`, `cuentaId = cuenta.id`, nota «<texto del motivo> · <nombre de la mesa>» (con `catalogo.mesa(cuenta.mesaId)`) o «<texto del motivo> · Barra» si no hay mesa. **Nunca** `cuenta.nombre`.
  - `AnularLinea` y `AnularCuenta` llaman a `MermaDeAnulacion` **dentro** del bloque de `editor.editar`, después de calcular el cambio, con `seGasto = motivo.seGasto(estadoPrevio)` de cada línea (en la cuenta, de cada línea viva antes de anular). La jornada sale de `JornadaDeNegocio.de(ts)`.
  - `class MermaDeStock @Inject constructor(...)` en `Stock.kt`, con el patrón de `CorregirStock`: `suspend operator fun invoke(productoId: String, cantidad: Milesimas, motivo: MotivoMermaStock, nota: String?): String`. Solo encargado, producto activo, `cantidad > 0` y sin decimales en «ud», `motivo != ANULACION`, nota obligatoria con `OTRO`; apunta `Milesimas(-cantidad)` con el coste actual; no cambia el coste; Registro con `TipoEvento.STOCK_MERMA`.
  - `TipoEvento.STOCK_MERMA = "STOCK_MERMA"`; `datosDe` incluye `motivoMerma` y el valor.

- [ ] **Step 1: Pruebas que fallan** (`MermasCasosTest` usa los dobles de las pruebas de anular y de `EscandallosCasosTest`):
  - anular una caña servida con un motivo `SI` → un `MERMA` −200 del barril, coste 300, `motivoAnulacionId`, `cuentaId`, nota «Rotura o caída · I1»;
  - con un motivo `NO`, o una línea pendiente con `SEGUN_ESTADO` → ningún movimiento;
  - formato sin escandallo → ninguno;
  - anular una cuenta con dos cañas servidas y una pendiente, motivo `SEGUN_ESTADO` → un solo `MERMA` −400;
  - cuenta de barra con nombre «Lola» → la nota dice «Barra» y no contiene «Lola»;
  - anulación que falla por versión o por PIN → ningún `MERMA` (comprobado sobre una transacción real o el doble que deshace, como en `EscandallosCasosTest`);
  - ingrediente de baja → se apunta;
  - `MermaDeStock`: «Caducado» de 0,25 kg → −250 con coste y Registro; cantidad 0, ud con decimales, `OTRO` sin nota, `ANULACION`, producto de baja y un camarero → error sin movimiento.
- [ ] **Step 2:** fallan.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** pasan, junto con todas las pruebas de anular existentes y las de la comandera.
- [ ] **Step 5: Commit** «Inventario: mermas al anular y desde la ficha».

### Task 4: Recuentos e informe de mermas

**Files:**
- Modify: `P/application/inventario/Recuentos.kt`, `P/application/inventario/Stock.kt` (consultas), `P/application/Puertos.kt` (eventos)
- Test: `T/application/inventario/RecuentosCasosTest.kt`, `T/application/inventario/InformeMermasCasosTest.kt`

**Interfaces:**
- Consumes: Task 1 y Task 2.
- Produces (todos con `SesionEncargado`: solo encargado):
  - `class AbrirRecuento { suspend operator fun invoke(): Recuento }` — devuelve el abierto o crea uno (en `tx`); Registro `STOCK_RECUENTO_ABIERTO` solo al crearlo.
  - `class AnotarRecuento { suspend operator fun invoke(recuentoId: String, productoId: String, cantidad: Milesimas?) }` — `null` borra lo escrito (vuelve a «no contado»); valida ≥ 0 y sin decimales en «ud»; guarda `contadoTs = reloj.ahora()`; error si el recuento no está abierto.
  - `class DescartarRecuento { suspend operator fun invoke(recuentoId: String) }` — `DESCARTADO`, Registro.
  - `class DiferenciasRecuento { suspend operator fun invoke(recuentoId: String): ResumenRecuento }` con `data class ResumenRecuento(val diferencias: List<DiferenciaRecuento>, val noContados: List<String>, val total: Cents)`; teóricos y costes actuales; solo productos activos; `noContados` = activos sin cantidad.
  - `class ConfirmarRecuento { suspend operator fun invoke(recuentoId: String): ResumenRecuento }` — en una transacción: recalcula las diferencias, guarda en cada línea contada `teorico` y `costeUnitario`, apunta un `RECUENTO` con `recuentoId` y el coste por cada diferencia ≠ 0, cierra a `CONFIRMADO` (si `cerrar` devuelve `false`, error y nada se apunta) y Registro `STOCK_RECUENTO` con contados, ajustados y valor total.
  - `class ConsultarRecuentos { suspend fun confirmados(): List<Recuento>; suspend fun detalle(id: String): List<LineaRecuento> }`.
  - `class InformeDeMermas { suspend operator fun invoke(desde: LocalDate, hasta: LocalDate): InformeMermas }` — usa `StockRepository.mermas`, los nombres y unidades del stock y los textos de los motivos de anulación del catálogo.
  - `TipoEvento.STOCK_RECUENTO_ABIERTO`, `STOCK_RECUENTO_DESCARTADO`, `STOCK_RECUENTO`.

- [ ] **Step 1: Pruebas que fallan:**
  - abrir dos veces → el mismo id; tras confirmar, abrir crea otro;
  - anotar 28,0 L con teórico 28,8 L → diferencia −0,8 L, valor −2,40 €; anotar 0 de otro → ajuste a 0; uno sin anotar → en `noContados` y sin movimiento;
  - anotar, luego una venta del producto (movimiento con `ts` posterior) → `cambioDuranteRecuento`; volver a anotar → ya no;
  - confirmar → un `RECUENTO` por diferencia ≠ 0, ninguno si todo cuadra, líneas con teórico y coste, Registro; confirmar otra vez, anotar o descartar un confirmado → error sin movimientos nuevos;
  - descartar → `DESCARTADO`, sin movimientos; un camarero no puede abrir, anotar, confirmar ni ver el informe;
  - producto de baja con línea escrita → no se ajusta;
  - informe del mes con mermas manuales y de anulación en el rango y una fuera del rango → totales de Task 1 solo con las del rango.
- [ ] **Step 2:** fallan.
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** pasan con toda la suite.
- [ ] **Step 5: Commit** «Inventario: recuentos a ciegas e informe de mermas».

### Task 5: Pantallas

**Files:**
- Modify: `P/ui/core/gestion/StockPantalla.kt`, `StockViewModel.kt`, `StockDialogos.kt`
- Create: `P/ui/core/gestion/RecuentoPantalla.kt`, `RecuentoViewModel.kt`, `MermasPantalla.kt` (informe y recuentos pasados; un ViewModel si hace falta)
- Test: `T/ui/core/gestion/StockPantallaTest.kt`, `StockViewModelTest.kt`, `RecuentoViewModelTest.kt`, `RecuentoPantallaTest.kt`, `MermasPantallaTest.kt`

**Interfaces:**
- Consumes: Task 3 (`MermaDeStock`) y Task 4.
- Textos exactos:
  - Ficha: botón «Merma» junto a «Entrada de mercancía» y «Corrección»; diálogo «Merma» con cantidad, los cuatro motivos de `motivosMermaAMano` sin ninguno marcado por defecto, nota («Nota» obligatoria con «Otro»), «Cancelar» y «Apuntar». Errores dentro del diálogo, como la corrección.
  - Libro: «Merma · Rotura · −0,2 L · 0,60 €», «Merma · Anulación · Rotura o caída · I1 · −0,2 L · 0,60 €» (la nota del movimiento), «Recuento · +0,4 L · 1,20 €».
  - Lista de stock: botones «Recuento», «Recuentos» y «Mermas» junto a «Añadir producto».
  - Recuento: título «Recuento del almacén», buscador, por producto su nombre, unidad y un campo de cantidad **sin existencias**; cada cambio se guarda al salir del campo; «Ver diferencias», «Descartar recuento» (confirmación «¿Descartar el recuento? Lo escrito se pierde.»).
  - Diferencias: por producto contado, contado, teórico, diferencia (en rojo si es negativa) y valor; aviso «Ha cambiado mientras contabas: cuéntalo otra vez o confirma»; «No contados: N» con la lista; total; «Volver a contar» y «Confirmar» (confirmación «Se apuntarán N ajustes por X €.»).
  - Recuentos: lista con fecha, quién, ajustados y valor; al tocar, el detalle.
  - Mermas: «Desde» y «Hasta» (por defecto el mes en curso), total, «Por motivo» y «Por producto»; «sin coste» junto a los productos de `sinCoste`.
- Ninguna pantalla nueva consulta nada hasta abrirse.

- [ ] **Step 1: Pruebas que fallan:** el diálogo de merma apunta y deja el error dentro; el libro muestra los tres textos; la lista del recuento no contiene las existencias de ningún producto; escribir y salir del campo llama a `AnotarRecuento`; las diferencias muestran el aviso y «No contados»; confirmar llama a `ConfirmarRecuento` y vuelve a Stock; el informe muestra total, por motivo, por producto y «sin coste».
- [ ] **Step 2:** fallan.
- [ ] **Step 3:** implementar con los componentes de las pantallas de stock existentes.
- [ ] **Step 4:** pasan con toda la suite y `assembleDebug`.
- [ ] **Step 5: Commit** «Gestión: merma, recuento e informe de mermas».

### Task 6: Documentación

**Files:** `docs/modelo-datos.md`, `docs/runbook.md`, `docs/funciones.md`, `docs/planificacion.md`

- [ ] **Step 1:** `modelo-datos.md`: esquema 15, columnas y tablas nuevas, tipos `MERMA` y `RECUENTO`, inalterabilidad del recuento confirmado.
- [ ] **Step 2:** `runbook.md`: merma a mano; merma automática al anular y qué motivos la apuntan; recuento paso a paso (contar a ciegas, «no contado», volver a contar, aviso, confirmar, descartar); recuentos pasados; informe; la corrección ya no es para roturas (quitar el punto «Hasta la entrega de mermas…» y la nota de «Lo anulado no descuenta» que remite a una entrega posterior).
- [ ] **Step 3:** `funciones.md` y `planificacion.md`: entrega 2 **hecha** (PR #29, release en la tablet real el 2026-11-20, esquema 14), entrega 3 en curso con su plan y su spec; «Qué hay instalado» al día.
- [ ] **Step 4: Commit** «Documentación: mermas y recuentos».

### Task 7: Pruebas en el bar (controlador)

No la hace un subagente: el controlador con el usuario, en la caja de pruebas, según §8.2 de la spec. Avisar antes de anular líneas enviadas: el puesto puede imprimir «NO PREPARAR».
