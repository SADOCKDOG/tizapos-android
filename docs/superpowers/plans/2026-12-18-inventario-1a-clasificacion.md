# Carta e inventario, fase 1a: esquema 18 y clasificación del stock — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Subir la base a la versión 18 con todo el esquema de la spec y clasificar el stock (familias, tipo, proveedor,
ubicación), con importación v2 y un selector de referencia con buscador y agrupado por familia.

**Architecture:** Una sola migración aditiva `MIGRACION_17_18` crea las tablas y columnas de todas las fases (las fases
2–4 solo usan lo que ya existe). El dominio gana los maestros y la clasificación de `ProductoStock`; Gestión › Stock
agrupa y filtra por familia; el escandallo elige su producto con un buscador agrupado. La importación de géneros acepta
la versión 2 del fichero (familia y tipo) y reclasifica sin duplicar.

**Tech Stack:** Kotlin, Room + SQLCipher, Hilt, Jetpack Compose (M3), JUnit + Robolectric (sdk 34), Python 3.12 para
`tools/inventario`.

**Spec:** `docs/superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md` (v3).

## Global Constraints

- Esquema: **versión 18 única** para todo inventario; nunca `fallbackToDestructiveMigration`; migración probada en
  `MigracionTest` (17→18 y 9→18).
- **Nada se recrea**: solo `CREATE TABLE`, `ALTER TABLE ... ADD COLUMN` y `CREATE [UNIQUE] INDEX`.
- **Sin claves foráneas** en las columnas nuevas de `stock_products` ni en `stock_movements`; las tablas nuevas sí
  pueden llevarlas.
- Nada se borra: maestros con `is_active` (baja lógica); `SinBorradosTest` sigue en verde.
- Cantidades en `Milesimas`, dinero en `Cents`; nunca `Double`.
- Tipos de artículo guardados por nombre: `MATERIA_PRIMA`, `ELABORACION_PROPIA`, `MERCANCIA`; textos en pantalla
  «Materia prima», «Elaboración propia», «Mercancía».
- 15 familias sembradas, en este orden: Cervezas, Bebidas sin alcohol, Vinos, Licores y destilados, Cafetería,
  Aperitivos y snacks, Carnicería y casquería, Charcutería, Pescadería y marisco, Huerta, Huevos y lácteos, Panadería,
  Despensa y salsas, Congelados y elaborados, Consumibles y limpieza. Ubicaciones sembradas, en orden: Almacén,
  Cámara, Congelador, Barra.
- Nombres de pantalla de la 0.3.4: «producto» (carta), «referencia a inventario», «producto de inventario».
- Todo cambio de maestros y de clasificación es **solo del encargado** y queda en el Registro.
- Ficheros nuevos con finales de línea LF; textos en español con tildes.
- Datos del bar (la base de `C:\BARLATERRAZA`, `generos.json` reales) **nunca** en git: solo extractos inventados en las
  pruebas.
- Nunca dos Gradle a la vez. Pruebas: `./gradlew :app:testDebugUnitTest --tests "<clase>"`; al final, debug y release
  completas.
- La rama parte de `main`; la versión de la app sube a **0.4.0** (`versionCode` siguiente) con su nota en
  `docs/versiones.md`.

## Review Focus

1. Una tablet real con dos movimientos `VENTA` de la misma venta y producto: la migración no debe fallar al crear el
   índice único (Tarea 1).
2. Dar de baja una familia, proveedor o ubicación que usa un producto de stock activo: se rechaza diciendo cuál (Tarea 3).
3. Un `generos.json` v2 con una familia que no existe (p. ej. «Barra» o «Postres» sin repartir): la vista previa lo
   dice y no importa nada (Tarea 6).
4. Editar un producto de stock antiguo, sin familia, cambiando solo el coste: se guarda sin exigir familia (Tarea 4).
5. Importar una copia de seguridad hecha con la versión 17 en una app con la 18: abre y conserva libro, ventas y
   recetas (Tarea 1).

---

### Tarea 1: Esquema 18 y migración

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/data/db/ClasificacionStockEntities.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/db/StockEntities.kt`, `EscandalloEntities.kt`, `Migraciones.kt`,
  `PosDatabase.kt`; `app/schemas/.../18.json` (generado)
- Test: `app/src/test/java/es/laterraza/tpv/data/MigracionTest.kt`, `data/copias/BaseImportadaTest.kt`,
  `data/SinBorradosTest.kt`

**Interfaces:**
- Produces: entidades `StockFamilyEntity`, `SupplierEntity`, `LocationEntity` (`id`, `name`, `sort_order`,
  `is_active`; tablas `stock_families`, `suppliers`, `locations`); `StockMovementDetailEntity` (tabla
  `stock_movement_details`: `id`, `movement_id` FK→`stock_movements`, `sale_line_id`, `order_line_id`, `format_id`,
  `stock_product_id` FK→`stock_products`, `qty_milli`, `unit_cost_cents`; índices en `movement_id`, `sale_line_id`,
  `order_line_id`, `stock_product_id`). `StockProductEntity` gana `familyId: String? (family_id)`,
  `kind: String = "MATERIA_PRIMA"`, `supplierId: String?`, `locationId: String?`, con índices simples, **sin**
  `ForeignKey`. `RecipeLineEntity` gana `rendimientoMilli: Long = 1000 (rendimiento_milli)`. `MIGRACION_17_18`.
  Ids sembrados: `fam-stock-01` … `fam-stock-15` en el orden de Global Constraints; ubicaciones `loc-almacen`,
  `loc-camara`, `loc-congelador`, `loc-barra`.

- [ ] **Step 1: Pruebas que fallan** en `MigracionTest`:
  - `de la 17 a la 18 crea los maestros sembrados y conserva el libro y las recetas`: tras migrar, `stock_families`
    tiene 15 filas en el orden fijado, `locations` cuatro en orden, `suppliers` y `stock_movement_details` vacías; los
    productos de stock existentes tienen `kind = 'MATERIA_PRIMA'` y `family_id` nulo; las `recipe_lines` tienen
    `rendimiento_milli = 1000`; el libro (`stock_movements`) tiene las mismas filas y suma.
  - `la 18 rechaza un segundo VENTA de la misma venta y producto`: insertar dos `VENTA` con igual `sale_id` y
    `product_id` lanza `SQLiteConstraintException`; dos `MERMA` iguales no.
  - `con dos VENTA repetidas en la 17, la migración termina y no crea el índice único`: siembra el duplicado, migra,
    la base abre y la validación de Room pasa.
  - `de la 9 a la 18 de una vez` (amplía la actual de 9→17).
  - En `BaseImportadaTest`: `una copia de la versión 17 se importa en la 18 y conserva libro, ventas y recetas`.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*MigracionTest" --tests "*BaseImportadaTest"` → fallan.
- [ ] **Step 3: Implementar** entidades, columnas y `MIGRACION_17_18` (en `Migraciones.kt`), `version = 18` y la
  migración en la lista de `PosDatabase`. El índice único es **parcial** y se crea a mano en la migración, no en
  `@Entity`: `CREATE UNIQUE INDEX IF NOT EXISTS uq_stock_movements_venta ON stock_movements (sale_id, product_id)
  WHERE kind = 'VENTA' AND sale_id IS NOT NULL`. Antes, `SELECT COUNT(*)` de duplicados; si hay alguno, **no** se crea y
  se escribe `Log.w` con el número. En una base nueva (`onCreate`) se crea igual con un `RoomDatabase.Callback`.
  **Comprobar primero** que la validación de esquema de Room acepta un índice que no está en `@Entity` (la prueba
  «la base abre y la validación de Room pasa» lo dice). Si no lo acepta, en lugar del índice se usa un **disparador**
  `BEFORE INSERT ON stock_movements` que aborta con `RAISE(ABORT, 'venta ya descontada')` si ya hay un `VENTA` con el
  mismo `sale_id` y `product_id` (Room no valida disparadores); las pruebas son las mismas.
- [ ] **Step 4:** las pruebas del Step 2 pasan; `--tests "*SinBorradosTest"` pasa (añadir `stock_movement_details`
  como libro y los tres maestros como tablas sin borrados).
- [ ] **Step 5: Commit** «Inventario: esquema 18 con clasificación, detalle de consumo y rendimiento».

### Tarea 2: Dominio y repositorio de la clasificación

**Files:**
- Modify: `domain/inventario/Stock.kt`, `data/repo/RoomStockRepository.kt`, `application/inventario/Stock.kt`
- Create: `domain/inventario/Clasificacion.kt`, `application/inventario/MaestrosStock.kt` (puerto),
  `data/repo/RoomMaestrosStockRepository.kt`; enlace en el módulo de Hilt de repositorios
- Test: `test/.../data/RepositoriosRoomTest.kt` (o uno nuevo `RoomMaestrosStockTest.kt`), `test/.../application/Fakes.kt`

**Interfaces:**
- Produces:
  - `enum class TipoArticulo(val texto: String) { MATERIA_PRIMA("Materia prima"), ELABORACION_PROPIA("Elaboración propia"), MERCANCIA("Mercancía") }`
  - `enum class TipoMaestroStock(val texto: String) { FAMILIA("Familia"), PROVEEDOR("Proveedor"), UBICACION("Ubicación") }`
  - `data class MaestroStock(val id: String, val tipo: TipoMaestroStock, val nombre: String, val orden: Int, val activo: Boolean)`
  - `ProductoStock` gana `familiaId: String? = null`, `tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA`,
    `proveedorId: String? = null`, `ubicacionId: String? = null` (al final y con valor por defecto, para no tocar las
    llamadas actuales).
  - `interface MaestrosStockRepository { suspend fun todos(tipo: TipoMaestroStock): List<MaestroStock>; fun observar(tipo: TipoMaestroStock): Flow<List<MaestroStock>>; suspend fun insertar(m: MaestroStock); suspend fun actualizar(m: MaestroStock); suspend fun maestro(tipo: TipoMaestroStock, id: String): MaestroStock? }`
  - `FakeMaestrosStock` en `Fakes.kt`, sembrado como la migración, y `Escenario.maestrosStock`.

- [ ] **Step 1: Pruebas que fallan:** el repositorio Room guarda y lee familia, tipo, proveedor y ubicación de un
  producto; uno sin clasificar se lee con `familiaId = null` y `tipo = MATERIA_PRIMA`; `todos(FAMILIA)` devuelve las 15
  sembradas en orden; `actualizar` con `activo = false` no borra la fila.
- [ ] **Step 2:** ejecutarlas y verlas fallar.
- [ ] **Step 3: Implementar** los tipos y el repositorio (mapeo por nombre del enumerado; un nombre desconocido en
  `kind` se lee como `MATERIA_PRIMA`).
- [ ] **Step 4:** pasan.
- [ ] **Step 5: Commit.**

### Tarea 3: Casos de uso de los maestros (familias, proveedores, ubicaciones)

**Files:**
- Modify: `application/inventario/MaestrosStock.kt`, `application/Puertos.kt` (`TipoEvento`), `ui/core/gestion/RegistroViewModel.kt` (textos)
- Test: `test/.../application/inventario/MaestrosStockCasosTest.kt`

**Interfaces:**
- Consumes: `MaestrosStockRepository`, `StockRepository.todos()`, `exigirEncargado`, `SesionEncargado`.
- Produces: `class AltaMaestroStock { suspend operator fun invoke(tipo: TipoMaestroStock, nombre: String): String }`,
  `class RenombrarMaestroStock { suspend operator fun invoke(tipo, id: String, nombre: String) }`,
  `class BajaMaestroStock { suspend operator fun invoke(tipo, id: String) }`,
  `class RecuperarMaestroStock { suspend operator fun invoke(tipo, id: String) }`,
  `class OrdenarMaestroStock { suspend operator fun invoke(tipo, id: String, subir: Boolean) }`.
  `TipoEvento` gana `MAESTRO_STOCK_ALTA`, `MAESTRO_STOCK_CAMBIADO`, `MAESTRO_STOCK_BAJA`, `MAESTRO_STOCK_RECUPERADO`
  (datos: `tipo` = nombre del enumerado, `nombre`, y `antes`/`despues` al renombrar). Textos del Registro: «Familia de
  stock nueva», «Familia de stock cambiada»… según el tipo.

- [ ] **Step 1: Pruebas que fallan:**
  - sin la sesión del encargado, `ErrorCuenta.SinPermiso("cambiar el inventario")` y nada se guarda;
  - nombre vacío o repetido en el mismo tipo (sin distinguir mayúsculas, también contra los de baja) se rechaza con
    «Ya existe una familia con ese nombre» (o «un proveedor», «una ubicación»);
  - **dar de baja una familia que usa un producto de stock activo** se rechaza con
    `ErrorCuenta.TransicionInvalida("La usa 1 producto de inventario activo: <nombre>")` (plural con «productos»); de
    baja, sin productos activos, sí;
  - lo mismo para proveedor y ubicación;
  - cada cambio deja su evento en el Registro y el orden sube y baja sin huecos.
- [ ] **Step 2–4:** fallan, implementar en `MaestrosStock.kt`, pasan.
- [ ] **Step 5: Commit.**

### Tarea 4: Clasificar al dar de alta y al cambiar un producto de stock

**Files:**
- Modify: `application/inventario/Stock.kt` (`AltaProductoStock`, `CambiarProductoStock`, `erroresDeDatos`)
- Test: `test/.../application/inventario/StockCasosTest.kt`

**Interfaces:**
- Produces: `AltaProductoStock.invoke(nombre, unidad, coste, inicial, minimo, familiaId: String?, tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA, proveedorId: String? = null, ubicacionId: String? = null): String`
  y `CambiarProductoStock` con los mismos cuatro campos opcionales. Errores de campo: `familia`, `proveedor`,
  `ubicacion`.

- [ ] **Step 1: Pruebas que fallan:**
  - el alta **sin familia** da `ErrorCampo("familia", "Elige la familia")`;
  - una familia, proveedor o ubicación de baja o inexistente se rechaza en su campo;
  - el alta guarda los cuatro valores y el Registro (`STOCK_ALTA`) lleva `familia` y `tipo`;
  - **cambiar solo el coste de un producto antiguo sin familia se guarda** (la familia solo se exige si estaba puesta
    o se cambia); quitar la familia de uno que la tenía se rechaza;
  - cambiar familia, tipo, proveedor o ubicación deja el antes y el después en `STOCK_CAMBIADO`.
- [ ] **Step 2–4.**
- [ ] **Step 5: Commit.**

### Tarea 5: Gestión › Stock agrupada por familia, con buscador y maestros

**Files:**
- Modify: `ui/core/gestion/StockPantalla.kt`, `StockViewModel.kt`, `StockDialogos.kt`, `CasosGestion` (o donde se
  reúnen los casos de Gestión)
- Test: `test/.../ui/core/gestion/StockPantallaTest.kt`, `StockViewModelTest.kt`

**Interfaces:**
- Consumes: Tareas 2–4.
- Produces: `fun agruparPorFamilia(productos: List<ProductoConExistencias>, familias: List<MaestroStock>): List<Pair<String, List<ProductoConExistencias>>>`
  en `StockViewModel.kt`: grupos en el orden de las familias, solo los que tienen productos, y al final «Sin familia».
  Filtro de texto: contiene, sin distinguir mayúsculas ni tildes.

- [ ] **Step 1: Pruebas que fallan:**
  - `agruparPorFamilia` ordena por familia, omite las vacías y pone «Sin familia» al final;
  - el buscador «cola» encuentra «Refresco de cola» y «Refresco de cola sin azúcar»; «azucar» (sin tilde) también;
  - en la pantalla, cada grupo lleva su cabecera y un chip por familia filtra;
  - el alta tiene los selectores Familia (obligatorio), Tipo (por defecto «Materia prima»), Proveedor y Ubicación
    (opcionales, «Ninguno»);
  - los botones **«Familias»**, **«Proveedores»** y **«Ubicaciones»** abren su lista con «+ Nueva …», «Cambiar
    nombre», «Dar de baja», «Recuperar», «↑» y «↓» (el mismo patrón que Formatos y Pases de la carta).
- [ ] **Step 2–4.**
- [ ] **Step 5: Commit.**

### Tarea 6: Importación de géneros v2 (familia y tipo) y reclasificación

**Files:**
- Modify: `domain/inventario/ImportacionGeneros.kt`, `data/inventario/FicheroGeneros.kt`,
  `application/inventario/ImportarGeneros.kt`, `ui/core/gestion` (vista previa), `tools/inventario/generar_generos.py`,
  `tools/inventario/test_generar_generos.py`
- Test: `test/.../domain/inventario/ImportacionGenerosTest.kt`, `test/.../data/inventario/FicheroGenerosTest.kt`,
  `test/.../application/inventario/ImportarGenerosTest.kt`

**Interfaces:**
- Produces: `GeneroFichero(nombre, unidad, familia: String? = null, tipo: TipoArticulo? = null, ubicacion: String? = null)`;
  `VistaPreviaGeneros` gana `aReclasificar: List<GeneroExistente>` (mismo nombre y unidad, con familia o tipo que
  cambian) y `familiasDesconocidas: List<String>`. Fichero `generos.json` **versión 2**:
  `{"version":2,"generos":[{"nombre":"…","unidad":"UD|KG|L","familia":"…","tipo":"MATERIA_PRIMA|ELABORACION_PROPIA|MERCANCIA","ubicacion":"…"}]}`;
  la versión 1 se sigue aceptando igual que hoy.

- [ ] **Step 1: Pruebas que fallan:**
  - v1 sigue igual (todas las pruebas actuales en verde);
  - v2: un género nuevo entra con su familia (por nombre, sin distinguir mayúsculas) y su tipo;
  - un género existente con la **misma unidad** se **reclasifica** (familia y tipo) sin tocar coste, existencias ni
    nombre; repetir la importación no cambia nada más (idempotente);
  - uno existente con **otra unidad** sale marcado y no se toca;
  - una **familia que no existe** sale en `familiasDesconocidas` y **no se importa nada** hasta corregirlo;
  - en Python: `generar_generos.py` escribe la v2; `categoria` se traduce con el mapa de consolidación
    de la spec §5.1 (`Aperitivos y destilados` → `Licores y destilados`, `Aperitivos` → `Aperitivos y snacks`,
    hielo → `Consumibles y limpieza`, cobertura → `Despensa y salsas`, gofre y helado → `Congelados y elaborados`);
    una categoría sin traducción hace fallar el script diciendo cuál; la revisión puede forzar la familia de un
    género (`"familias": {"<género>": "<familia>"}`); los géneros usados en un escandallo «Una unidad por venta»
    salen como `MERCANCIA` y el resto como `MATERIA_PRIMA` (ninguno como elaboración propia); cada género lleva la
    `ubicacion` por defecto de su familia (spec §5.1).
- [ ] **Step 2–4.** Los datos de prueba son inventados; la base real no entra en git.
- [ ] **Step 5: Commit.**

### Tarea 7: Selector de referencia con buscador, agrupado por familia

**Files:**
- Modify: `ui/core/gestion/CartaGestionPantalla.kt` (`AnadirIngrediente`), `CartaGestionViewModel.kt`
- Test: `test/.../ui/core/gestion/CartaGestionPantallaTest.kt`

**Interfaces:**
- Consumes: `agruparPorFamilia` (Tarea 5) y el filtro de texto.
- Produces: el botón «Añadir producto de inventario» abre un diálogo **«Elegir producto de inventario»** con un campo
  «Buscar» y la lista agrupada por familia (cabeceras; «Sin familia» al final). Solo productos activos que aún no
  están en la referencia. Tocar uno lo añade y cierra.

- [ ] **Step 1: Pruebas que fallan:** el diálogo muestra las cabeceras de familia; escribir «cerveza» deja solo los que
  la contienen; elegir uno lo añade a la referencia; los ya añadidos no salen.
- [ ] **Step 2–4.**
- [ ] **Step 5: Commit.**

### Tarea 8: Versión, manuales y suites

**Files:**
- Modify: `app/build.gradle.kts` (`versionCode` siguiente, `versionName = "0.4.0"`), `docs/versiones.md`,
  `docs/runbook.md` (Stock: familias, tipo, proveedores, ubicaciones; importación v2; tabla de versiones),
  `docs/funciones.md`, `docs/modelo-datos.md` (esquema 18), `docs/planificacion.md`

- [ ] **Step 1:** documentación al día; `python -I tools/check_enlaces.py` sin rotos.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease --continue` en verde.
- [ ] **Step 3: Commit** «Versión 0.4.0: inventario clasificado (fase 1a)» y PR en borrador contra `main`.

---

## Fases siguientes (esbozo; cada una tendrá su plan)

- **1b — Carta íntegra** (spec §6): referencia obligatoria por formato en productos nuevos y formatos nuevos; alta
  rehecha con la referencia en la ficha y creación de producto de inventario sin salir; atajo de mercancía (1 ud);
  lista de pendientes «sin referencia» en Gestión › Carta; exportar la carta.
- **2 — Valoración** (spec §5.4–5.5): rendimiento en la referencia; PMP desde el libro con la regla de existencias
  ≤ 0 y la de entradas sin coste propio; `unit_cost_cents` congelado en `VENTA`, `MERMA`, `RECUENTO`, `CORRECCION`;
  `CosteCalculado` pasa a PMP sin cambiar su contrato.
- **3 — Elaboraciones** (spec §5.3): `TipoMovimientoStock.PRODUCCION`; pantalla de producción; baja bloqueada en uso.
- **4 — Trazabilidad y cuadre** (spec §5.6 y §7): `stock_movement_details` al cobrar y anular; informe de cuadre
  (esperado frente a contado) por género y por familia, con las invitaciones como consumo.

Las decisiones del §14 de la spec están tomadas (18/12). La separación por marcas (refrescos, cervezas envasadas,
aguas, zumos y combinados por destilado) es trabajo de datos de la fase 1b: altas de referencias y formatos en
Gestión, no código nuevo.
