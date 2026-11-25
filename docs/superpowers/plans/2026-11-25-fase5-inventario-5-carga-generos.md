# Fase 5, entrega 5: carga de géneros — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Un botón «Importar géneros» en Gestión › Stock que da de alta de una vez los géneros de un `generos.json`, con vista previa, y un script que genera ese fichero desde la base del titular aplicando su revisión.

**Architecture:** Un script Python (solo biblioteca estándar) convierte la base SQLite del titular y su revisión en `generos.json` (todo en `PRIVATE/`). En la app, una función pura lee el fichero y otra calcula la vista previa contra los géneros de la tablet; dos casos de uso (`PrevisualizarGeneros`, `ImportarGeneros`) leen el fichero por un puerto (`FuenteGeneros`) y dan de alta cada género nuevo con el `AltaProductoStock` que ya existe. La pantalla de Stock añade el botón y un diálogo.

**Tech Stack:** Kotlin, Compose M3, Hilt, Room/SQLCipher (sin cambios de esquema), kotlinx.serialization, JUnit/Robolectric; Python 3 (`sqlite3`, `json`, `unittest`).

**Spec:** `docs/superpowers/specs/2026-11-25-fase5-inventario-5-carga-generos-design.md`

## Global Constraints

- Esquema de base sin cambios: sigue en `version = 17`. Sin dependencias nuevas (tampoco de pruebas).
- Solo el encargado importa: `exigirEncargado(sesion, QUE_STOCK)`, la misma regla que el alta a mano.
- Cada alta usa `AltaProductoStock(nombre, unidad, Cents(0), Milesimas(0), null)`: coste 0, existencias 0, sin mínimo. Deja `STOCK_ALTA` en el Registro y el movimiento `INICIAL`, como hoy. Sin tipo de evento nuevo.
- Fichero en la tablet: `generos.json` en `getExternalFilesDir(null)` y, si es nulo, `filesDir`; igual en release y en debug.
- «Ya existe» = mismo nombre con `nombre.trim().lowercase()`, entre los géneros **activos y de baja**.
- Textos exactos: «Importar géneros», «Se darán de alta N géneros», «M ya existen y se saltan», «de baja», «en la tablet <u>, en el fichero <u>», «Importar», «Cancelar», «Importados N géneros», «Importados N géneros; no se pudieron dar de alta K», «No hay fichero de géneros en la tablet», «No hay géneros que importar». Con N o M igual a 1, en singular: «Se dará de alta 1 género», «1 ya existe y se salta», «Importado 1 género». Para las unidades se usa `UnidadStock.texto` («ud», «kg», «L»).
- Los datos del bar (nombres de géneros, revisión, `generos.json`) solo en `PRIVATE/`, nunca en git; el repositorio solo lleva el código, el script y sus pruebas con datos inventados.
- Textos y comentarios en español con tildes. Ficheros con LF.
- Pruebas (Git Bash): `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`. Nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (mensaje en fichero y `git commit -F`). Sin amend, reset, force push, push ni `git clean -x`. No tocar la rama `wip/agp9-android-studio`.
- Prohibido usar adb, leer `keystore.properties`, `local.properties`, `PRIVATE/` o `C:\BARLATERRAZA`, y descargar binarios.

## Review Focus

1. Fichero guardado desde un editor de Windows con BOM UTF-8 y finales CRLF: se lee igual que uno limpio (prueba en la tarea 2).
2. Unidad escrita a mano en minúsculas o con espacios («kg», « L »): se acepta (sin distinguir mayúsculas y recortando); «G» o «litro» es error (tarea 2).
3. Fichero con `"generos": []`: no se puede importar y dice «No hay géneros que importar» (tarea 2).
4. Nombre que solo difiere de uno de la tablet en mayúsculas o espacios de los extremos: «ya existe»; uno que difiere en una tilde («Azucar» / «Azúcar») es otro género, igual que en el alta a mano (tarea 2).
5. Un camarero (sin sesión de encargado) que llega al diálogo: la importación falla sin dar de alta nada (tarea 3).

---

### Task 1: Script que genera `generos.json` desde la base del titular

**Files:**
- Create: `tools/inventario/generar_generos.py`
- Create: `tools/inventario/test_generar_generos.py`

**Interfaces:**
- Produces: el formato de `generos.json` que lee la tarea 2:
  `{"version": 1, "generos": [{"nombre": "<texto>", "unidad": "UD"|"KG"|"L"}, …]}` en UTF-8 sin BOM, LF, `ensure_ascii=False`, indentado con 2 espacios, en el orden de la base (`rowid`).
- Revisión (entrada, JSON): `{"excluir": [id, …], "unir": {"id_que_queda": [id_que_desaparece, …]}, "unidad": {"id": "UD"|"KG"|"L"}}`; las tres claves opcionales.
- Base (entrada): tabla `productos_stock` con al menos `id`, `nombre`, `unidad`.

- [ ] **Step 1: Escribir las pruebas que fallan** en `test_generar_generos.py` (`unittest`; cada prueba crea una base SQLite temporal con datos inventados; el fichero añade su propia carpeta a `sys.path` para poder ejecutarse con `python -I`):
  - `test_sin_revision_saca_todos_en_orden`: base con `a/Aceite/L`, `b/Pan/UD` → `generar(base, {})` devuelve `[{"nombre":"Aceite","unidad":"L"},{"nombre":"Pan","unidad":"UD"}]`.
  - `test_excluir`: `{"excluir":["a"]}` → solo `Pan`.
  - `test_unir_conserva_el_que_queda`: base `p1/Pan de montao/UD`, `p2/Pan de serranito/UD`; `{"unir":{"p1":["p2"]}}` → solo `Pan de montao`.
  - `test_cambiar_unidad`: `{"unidad":{"b":"KG"}}` → `Pan` en `KG`.
  - `test_id_desconocido_falla`: un id que no está en la base en cualquiera de las tres claves → `ErrorRevision` cuyo mensaje nombra el id.
  - `test_nombre_repetido_falla`: dos géneros que quedan con el mismo nombre (sin distinguir mayúsculas ni extremos) → `ErrorRevision`.
  - `test_unidad_no_valida_falla`: unidad final fuera de `UD`, `KG`, `L` → `ErrorRevision`.
  - `test_base_se_abre_solo_lectura`: tras `generar`, el fichero de la base no ha cambiado (mismo hash).
  - `test_main_escribe_el_fichero_y_resume`: `main([base, revision, salida])` escribe el JSON del formato de arriba y devuelve 0; su salida dice cuántos géneros salen, cuántos se excluyen y cuántos se unen.

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `python -I tools/inventario/test_generar_generos.py -v`
Expected: FAIL (no existe `generar_generos`).

- [ ] **Step 3: Implementar** en `generar_generos.py`: `class ErrorRevision(Exception)`, `def generar(base: str, revision: dict) -> list[dict]` (abre con `sqlite3.connect(f"file:{ruta}?mode=ro", uri=True)`), `def main(argv: list[str]) -> int` (`argv = [base, revision, salida]`; con `ErrorRevision` imprime el motivo y devuelve 1) y `if __name__ == "__main__": sys.exit(main(sys.argv[1:]))`. Comentario de cabecera con el uso (§5.4 de la spec).

- [ ] **Step 4: Ejecutar y ver que pasan**

Run: `python -I tools/inventario/test_generar_generos.py -v`
Expected: OK.

- [ ] **Step 5: Commit** (`Inventario: script que genera generos.json desde la base del titular`).

---

### Task 2: Leer el fichero y calcular la vista previa

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/domain/inventario/ImportacionGeneros.kt` (modelo y vista previa, puros)
- Create: `app/src/main/java/es/laterraza/tpv/data/inventario/FicheroGeneros.kt` (lectura con kotlinx.serialization)
- Test: `app/src/test/java/es/laterraza/tpv/domain/inventario/ImportacionGenerosTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/inventario/FicheroGenerosTest.kt`

**Interfaces:**
- Consumes: `ProductoStock`, `UnidadStock`, `NOMBRE_STOCK_MAXIMO` (de `domain/inventario/Stock.kt` y `Cantidad.kt`).
- Produces:
  - `data class GeneroFichero(val nombre: String, val unidad: UnidadStock)` (nombre ya recortado).
  - `class FicheroGenerosNoValido(val errores: List<String>) : Exception()`.
  - `fun leerFicheroGeneros(texto: String): List<GeneroFichero>` — lanza `FicheroGenerosNoValido` con **todos** los errores juntos.
  - `data class GeneroExistente(val nombre: String, val deBaja: Boolean, val unidadTablet: UnidadStock, val unidadFichero: UnidadStock)` con `val otraUnidad: Boolean get() = unidadTablet != unidadFichero`.
  - `data class VistaPreviaGeneros(val nuevos: List<GeneroFichero>, val yaExisten: List<GeneroExistente>)`.
  - `fun vistaPreviaGeneros(fichero: List<GeneroFichero>, existentes: List<ProductoStock>): VistaPreviaGeneros` — «ya existe» con `trim().lowercase()` contra activos y de baja; mantiene el orden del fichero.

- [ ] **Step 1: Pruebas de lectura que fallan** (`FicheroGenerosTest`):
  - `fichero valido` → `[GeneroFichero("Aceite de oliva", L), GeneroFichero("Huevos", UD)]`.
  - `con BOM y CRLF se lee igual` (Review Focus 1).
  - `unidad sin distinguir mayusculas y recortada` («kg», « L ») se acepta; «G» y «litro» dan error que nombra el género (Review Focus 2).
  - `version desconocida` → error «Versión de fichero 2 desconocida: esta aplicación lee la 1».
  - `json roto` → un error que empieza por «El fichero no se puede leer».
  - `nombre vacio`, `nombre de 61 caracteres`, `nombre repetido dentro del fichero` (sin distinguir mayúsculas ni extremos) → un error por cada uno, todos juntos en el mismo `FicheroGenerosNoValido`.
  - `lista vacia` → error «No hay géneros que importar» (Review Focus 3).

- [ ] **Step 2: Pruebas de la vista previa que fallan** (`ImportacionGenerosTest`):
  - nuevo, activo con el mismo nombre en otras mayúsculas y con espacios, y de baja con el mismo nombre → 1 nuevo y 2 `GeneroExistente` (uno con `deBaja = true`).
  - existente en `KG` y fichero en `L` → `otraUnidad == true`.
  - «Azucar» en el fichero y «Azúcar» en la tablet → es nuevo (Review Focus 4).

- [ ] **Step 3: Ejecutarlas y ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "*FicheroGenerosTest" --tests "*ImportacionGenerosTest"`
Expected: FAIL (no compilan).

- [ ] **Step 4: Implementar** las dos funciones. La lectura sigue el patrón de `data/seed/FicheroCarta.kt` (`Json` que no admite claves desconocidas, `@Serializable` privados, versión `1`); quita el BOM (`\uFEFF`) antes de decodificar.

- [ ] **Step 5: Ejecutar y ver que pasan** (mismo comando). Expected: PASS.

- [ ] **Step 6: Commit** (`Inventario: lectura de generos.json y vista previa de la importación`).

---

### Task 3: Casos de uso y fuente del fichero

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/application/inventario/ImportarGeneros.kt`
- Create: `app/src/main/java/es/laterraza/tpv/data/inventario/FuenteGenerosFichero.kt`
- Create: `app/src/main/java/es/laterraza/tpv/di/GenerosModule.kt`
- Test: `app/src/test/java/es/laterraza/tpv/application/inventario/ImportarGenerosTest.kt`

**Interfaces:**
- Consumes: Task 2 (`leerFicheroGeneros`, `vistaPreviaGeneros`, `GeneroFichero`, `VistaPreviaGeneros`, `FicheroGenerosNoValido`); `StockRepository.todos()`, `AltaProductoStock`, `SesionEncargado`, `exigirEncargado`, `QUE_STOCK`.
- Produces:
  - `interface FuenteGeneros { fun leer(): String? }` (`null` = no hay fichero).
  - `class FuenteGenerosFichero(private val fichero: File) : FuenteGeneros`; `NOMBRE = "generos.json"`.
  - `GenerosModule` (en `main`, vale para las dos compilaciones): `@Provides fun fuente(@ApplicationContext c: Context): FuenteGeneros = FuenteGenerosFichero(File(c.getExternalFilesDir(null) ?: c.filesDir, FuenteGenerosFichero.NOMBRE))`.
  - `sealed interface ResultadoVistaPrevia { data object SinFichero; data class NoValido(val errores: List<String>); data class Lista(val vista: VistaPreviaGeneros) }`.
  - `class PrevisualizarGeneros @Inject constructor(fuente: FuenteGeneros, stock: StockRepository, sesion: SesionEncargado)` con `suspend operator fun invoke(): ResultadoVistaPrevia` (exige encargado; no escribe nada).
  - `data class ResumenImportacion(val importados: Int, val fallidos: List<Pair<String, String>>)` (nombre → motivo).
  - `class ImportarGeneros @Inject constructor(alta: AltaProductoStock, sesion: SesionEncargado)` con `suspend operator fun invoke(nuevos: List<GeneroFichero>): ResumenImportacion` — exige encargado **antes** del primer alta; cada alta en su propia llamada a `AltaProductoStock`; un fallo (`ErrorStock`, `IllegalArgumentException` o la excepción que lance el alta por validación) se apunta en `fallidos` y sigue con los demás.

- [ ] **Step 1: Pruebas que fallan** (`ImportarGenerosTest`, con los fakes de repositorio y sesión que ya usan las pruebas de `Stock`):
  - sin fichero → `SinFichero`; fichero roto → `NoValido` con los errores de la tarea 2; fichero válido → `Lista` con nuevos y ya existentes.
  - importar 3 nuevos → 3 productos con coste 0, sin mínimo, existencias 0 (un `INICIAL` de 0 cada uno) y 3 eventos `STOCK_ALTA`.
  - después de importar, `avisosDeStock` (fase 5, entrega 4) no devuelve ningún aviso para los géneros importados (sin escandallos ni mínimos).
  - importar dos veces el mismo fichero (vista previa → importar → vista previa) → la segunda vista previa no tiene nuevos y no hay altas de más.
  - un nombre que ya existe cuando se confirma (creado entre la vista previa y la importación) → `fallidos` con ese nombre y el motivo; los demás sí se dan de alta.
  - sin sesión de encargado → la importación lanza el mismo error que el alta a mano y no da de alta ninguno; la vista previa también lo exige (Review Focus 5).

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "*ImportarGenerosTest"`
Expected: FAIL.

- [ ] **Step 3: Implementar** las clases, la fuente y el módulo.

- [ ] **Step 4: Ejecutar y ver que pasan** (mismo comando). Expected: PASS.

- [ ] **Step 5: Commit** (`Inventario: casos de uso de la importación de géneros`).

---

### Task 4: Botón y diálogo en Gestión › Stock

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/GestionViewModel.kt` (`CasosGestion`: añadir `previsualizarGeneros: PrevisualizarGeneros` e `importarGeneros: ImportarGeneros`)
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/StockViewModel.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/StockPantalla.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/gestion/StockDialogos.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/gestion/ImportarGenerosPantallaTest.kt` (y lo que haga falta en las pruebas de `StockViewModel` que ya existen)

**Interfaces:**
- Consumes: Task 3 (`PrevisualizarGeneros`, `ImportarGeneros`, `ResultadoVistaPrevia`, `ResumenImportacion`).
- Produces (en `StockViewModel`): `fun importarGeneros()` (abre el diálogo con la vista previa), `fun confirmarImportacion()`, `fun cerrarImportacion()`; en `VistaStock`, `importacion: ImportacionDialogo?` con la vista previa o el resumen. Al terminar con altas, la lista de Stock se recarga.

- [ ] **Step 1: Pruebas que fallan** (Compose + `StockViewModel`, con los textos exactos de Global Constraints):
  - el botón «Importar géneros» está en la lista de Stock.
  - sin fichero: el diálogo dice «No hay fichero de géneros en la tablet» y solo deja «Cancelar».
  - con errores: enseña la lista de errores y no deja «Importar».
  - con vista previa: «Se darán de alta 2 géneros», «1 ya existe y se salta», la fila del de baja con «de baja» y la de otra unidad con «en la tablet kg, en el fichero L».
  - sin nuevos (todos ya existen): «Importar» desactivado.
  - al importar: «Importados 2 géneros» y la lista de Stock enseña los dos nuevos; con un fallo, «Importado 1 género; no se pudieron dar de alta 1» y su nombre.

- [ ] **Step 2: Ejecutarlas y ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "*ImportarGenerosPantallaTest"`
Expected: FAIL.

- [ ] **Step 3: Implementar** el botón (junto a los de alta y recuentos de la pantalla de Stock), el diálogo en `StockDialogos.kt` con el mismo estilo que los diálogos de Stock que ya existen, y los métodos del ViewModel usando `lanzar`/`VistaModeloBase` como el resto.

- [ ] **Step 4: Batería completa**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL, sin fallos.

- [ ] **Step 5: Commit** (`Inventario: botón «Importar géneros» en Gestión › Stock`).

---

### Task 5: Documentación

**Files:**
- Modify: `docs/runbook.md` (sección de inventario: el procedimiento de §5.4 de la spec, con dónde dejar `generos.json` en la tablet y el orden importar → recuento → escandallos)
- Modify: `docs/planificacion.md` (estado de la fase 5: entrega 5 en curso, con enlaces a la spec y al plan; decisión abierta 14: queda resuelta por esta entrega)
- Modify: la guía de funciones de Gestión que describe la pantalla de Stock (buscar dónde se documentan «Nuevo producto» y «Recuento» en `docs/`), con el botón «Importar géneros»

- [ ] **Step 1:** Escribir los cambios, sin datos del bar (ni nombres de géneros reales: ejemplos inventados).
- [ ] **Step 2:** `python -I tools/check_enlaces.py` (si existe en la batería de docs) y la batería de la tarea 4. Expected: sin enlaces rotos, en verde.
- [ ] **Step 3: Commit** (`Documentación: importar géneros (fase 5, entrega 5)`).

---

### Task 6: Pruebas en el bar (las hace el controlador)

No es para un subagente. Con permiso del titular, en este orden:

1. El controlador escribe `PRIVATE/inventario/revision-generos.json` con la revisión del 2026-11-25 (12 fuera, pan de montao + serranito unidos con el id del de montao, pan de molde y pan para tostas en `UD`), lee la base del titular solo para sacar los ids y ejecuta el script: deben salir **98** géneros.
2. Compilar e instalar la app de pruebas; copiar `generos.json` a su carpeta (`/sdcard/Android/data/es.laterraza.tpv.debug/files/`).
3. En la tablet de pruebas: vista previa con 98 nuevos (o los que falten si ya había alguno), importar, ver los 98 en Stock, **ninguna insignia de avisos**, repetir (0 nuevos) y un recuento de prueba de un par de géneros.
4. PR, squash, release encima en la tablet real (cerrando antes la app de pruebas) y, con confirmación, copiar `generos.json` a `/sdcard/Android/data/es.laterraza.tpv/files/`; la importación real la hace el titular con su PIN.
