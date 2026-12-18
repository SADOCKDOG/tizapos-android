# Carta e inventario, fase 1b: carta íntegra — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Que nada entre en la carta sin su referencia a inventario: alta de producto en un solo paso con la referencia en
cada formato, alta desde el inventario, lista de los que aún no la tienen y exportación de la carta.

**Architecture:** La referencia de cada formato pasa a formar parte del borrador de la ficha y se guarda con el producto, en
la misma transacción de `GuardarPlato`. Desaparece el guardado suelto (`GuardarEscandallo`): queda un solo camino. Los
pendientes se calculan de la carta y los escandallos; no se guardan. **Sin cambio de esquema**: la base sigue en la 18.

**Tech Stack:** Kotlin, Room + SQLCipher, Hilt, Jetpack Compose (M3), JUnit + Robolectric (sdk 34).

**Spec:** `docs/superpowers/specs/2026-12-18-inventario-clasificacion-elaboraciones-trazabilidad-design.md` (v3), §6.

## Global Constraints

- Base en la **versión 18**: ni migración ni cambios en `@Entity`.
- **No se puede guardar un producto nuevo con algún formato sin referencia.** Un **formato nuevo** en un producto que ya
  existe también la exige.
- Los productos actuales sin referencia **siguen vendiéndose** y se pueden editar (precio, nombre, puesto…) sin
  completarla. Recuperar uno dado de baja no la exige.
- La referencia va **por formato**. Mercancía = referencia de **1 ud**; no hay segunda vía de descuento.
- Nombres en pantalla: «producto» (carta), «referencia a inventario», «producto de inventario». Nunca «escandallo»,
  «plato» ni «ingrediente» en textos visibles.
- Todo, **solo del encargado** y en el Registro. Nada se borra.
- Cantidades en `Milesimas`, dinero en `Cents`; nunca `Double`.
- Textos en español con tildes; ficheros con LF. Datos reales del bar, nunca en git.
- Nunca dos Gradle a la vez. Versión **0.5.0**, `versionCode` siguiente al de `main`.

## Decisiones de este plan

1. **Un solo «Guardar».** La ventana de la referencia deja de guardar por su cuenta: su botón pasa a ser **«Aceptar»** y lo
   escrito queda en la ficha hasta que se guarda el producto. Vale igual para formatos nuevos y antiguos, y «Cancelar» la
   ficha descarta también la referencia. La ventana se mantiene (cabe la lista de productos y ya resuelve el teclado); la
   ficha enseña debajo de cada formato un resumen de lo que lleva.
2. **Una referencia puesta no se puede vaciar**, solo cambiar. Si no, la regla se saltaría quitándola después.
3. **Crear un producto de inventario desde la ficha lo guarda en el momento**, con existencias 0. Si luego se descarta la
   ficha, el producto de inventario se queda: es un alta válida de Stock.
4. **Un margen sin coste no es un margen.** Con algún componente a 0 €, la ficha dice qué falta en vez de enseñar un margen
   falso. Hoy los 98 géneros están a 0 €, así que es el caso normal al empezar.
5. **«Desde inventario» solo ofrece mercancía en unidades** (`MERCANCIA` y `UD`): 1 ud de algo en litros no tiene sentido.

## Review Focus

1. Subir solo el precio de un producto actual sin referencia, o de uno cuya referencia no se toca: se guarda (Task 1).
2. Quitar un formato y volver a añadirlo con el mismo nombre: es un formato nuevo y exige referencia (Task 1).
3. Un fallo al guardar la referencia deja el producto como estaba, sin formatos a medias (Task 1).
4. Crear un producto de inventario y añadirlo antes de que la lista de stock se refresque: entra a la primera (Task 3).
5. Un producto con referencia y coste 0 €: no enseña un margen del 100 % (Task 2).

---

### Task 1: Guardar el producto con sus referencias

**Files:**
- Modify: `domain/carta/EdicionCarta.kt` (`BorradorFormato`), `application/gestion/EdicionCarta.kt` (`GuardarPlato`),
  `application/inventario/Escandallos.kt`
- Test: `test/.../application/gestion/EdicionCartaCasosTest.kt`, `test/.../data/RepositoriosGestionTest.kt`; constructores de
  `GuardarPlato` en `PasesCasosTest`, `CasosDePrueba`, `RegistroViewModelTest`

**Interfaces:**
- Produces:
  - `BorradorFormato` gana al final `referencia: List<LineaEscandallo>? = null`. `null` = «no se ha tocado».
  - `GuardarPlato` recibe además `escandallos: EscandallosRepository` y `stock: StockRepository`.
  - En `EdicionCarta.kt` (application): `const val FALTA_REFERENCIA = "Falta la referencia a inventario"` y
    `const val REFERENCIA_NO_SE_QUITA = "No se puede dejar sin referencia a inventario"`. Campo del error:
    `formato.<i>.referencia`.

Reglas, por formato. «Nuevo» es el que no está entre los formatos del producto guardado (sin id, o con uno que no es suyo):

| Formato | `referencia` | Resultado |
|---|---|---|
| nuevo | `null` o vacía | error `FALTA_REFERENCIA` |
| guardado | `null`, o igual a la guardada | no se toca ni se valida |
| guardado, con referencia | vacía | error `REFERENCIA_NO_SE_QUITA` |
| guardado, sin referencia | vacía | no se toca: sigue pendiente |
| cualquiera | con líneas distintas | se valida con `erroresEscandallo` y se guarda |

- [ ] **Step 1: Pruebas que fallan** en `EdicionCartaCasosTest`:
  - `un producto nuevo con un formato sin referencia no se guarda`: dos formatos, el segundo sin referencia →
    `DatosNoValidos` con `ErrorCampo("formato.1.referencia", FALTA_REFERENCIA)`; ni producto, ni escandallo, ni evento;
  - `un producto nuevo se guarda con la referencia de cada formato`: `escandallos.escandallo(id)` de cada formato devuelve
    sus líneas; un `PRODUCTO_CREADO` y un `ESCANDALLO_CAMBIADO` por formato, con `antes` vacío y los mismos datos que hoy;
  - `cambiar el precio de un producto sin referencia se guarda y sigue sin ella`;
  - `cambiar el precio no valida una referencia que no se toca`, con su producto de inventario dado de baja;
  - `un formato nuevo en un producto existente exige la referencia`, y `quitar un formato y volver a añadirlo la exige`;
  - `una referencia puesta no se puede vaciar`;
  - `cambiar solo la referencia se guarda`: deja `ESCANDALLO_CAMBIADO` y **no** `PRODUCTO_CAMBIADO`; sin cambios, ninguno;
  - los errores de `erroresEscandallo` salen en `formato.<i>.referencia`, unidos con un espacio;
  - los errores de precio y los de referencia salen **juntos**, no en dos intentos;
  - sin sesión del encargado, `SinPermiso` y nada se guarda.

  En `RepositoriosGestionTest`, con Room: `si falla la referencia no queda el producto` (un `EscandallosRepository` que lanza en
  `guardar`): tras el fallo no hay producto ni formatos.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests "*EdicionCartaCasosTest" --tests "*RepositoriosGestionTest"` → fallan.
- [ ] **Step 3: Implementar.** Las referencias se comprueban antes de escribir y se guardan después de `gestion.guardarPlato(p)`:
  `recipe_lines` apunta al formato. `p.formatos[i]` corresponde a `b.formatos[i]`. El atajo «sin cambios» tiene que mirar también
  las referencias. El evento `ESCANDALLO_CAMBIADO` se construye en una función de `Escandallos.kt` que comparten los dos casos
  de uso hasta que la Task 2 quite `GuardarEscandallo`.
- [ ] **Step 4:** pasan. Las pruebas actuales que dan de alta productos o formatos llevan ya su referencia; ninguna se borra.
- [ ] **Step 5: Commit** «Carta: el producto se guarda con la referencia a inventario de cada formato».

### Task 2: La referencia dentro de la ficha

**Files:**
- Modify: `ui/core/gestion/CartaGestionViewModel.kt`, `CartaGestionPantalla.kt`, `GestionViewModel.kt` (`CasosGestion`),
  `domain/inventario/Escandallo.kt`, `application/inventario/Escandallos.kt` (se borra `GuardarEscandallo`)
- Test: `CartaGestionEscandalloTest.kt`, `CartaGestionEscandalloCicloTest.kt`, `CartaGestionPantallaTest.kt`,
  `EscandallosCasosTest.kt`, `RegistroViewModelTest.kt`, `test/.../domain/inventario/` (la de `Escandallo`)

**Interfaces:**
- Consumes: Task 1.
- Produces:
  - `EdicionEscandallo.formatoId: String` pasa a `indice: Int` (la posición del formato en el borrador: uno nuevo no tiene id);
    pierde `guardando`.
  - `fun abrirEscandallo(indice: Int)` y `fun aceptarEscandallo()`, que sustituye a `guardarEscandallo()`.
  - `VistaCartaGestion.costeCalculado(f: BorradorFormato): Cents?` (antes por id); `admiteEscandallo` desaparece.
  - `fun sinCoste(lineas: List<LineaEscandallo>, costeDe: (String) -> Cents?): List<String>` en `domain/inventario/Escandallo.kt`:
    ids de los productos cuyo coste falta o es 0, en el orden de las líneas.

- [ ] **Step 1: Pruebas que fallan:**
  - al abrir la ficha, cada formato trae la referencia guardada; abrir y cerrar sin tocar nada **no** pregunta por descartar;
  - en un producto nuevo, el botón «Referencia a inventario» sale en cada formato, también en uno recién añadido;
  - «Aceptar» deja la referencia en la ficha sin escribir en la base; «Guardar» la guarda; «Cancelar» la ficha con una
    referencia cambiada pregunta por descartar y no escribe nada;
  - «Aceptar» con una cantidad mal escrita dice «Cantidad no válida» en su fila y no cierra;
  - «Aceptar» sin filas en un formato que tenía referencia dice `REFERENCIA_NO_SE_QUITA` y no cierra;
  - bajo cada formato, el resumen: «Pan 0,1 kg · Jamón 0,05 kg», o «Sin referencia a inventario»;
  - guardar sin la de un formato nuevo enseña `FALTA_REFERENCIA` junto a ese formato y la ficha sigue abierta;
  - reordenar (↑) o quitar formatos lleva cada referencia con su formato;
  - con algún componente a 0 €: «Coste sin completar: falta el de Pan» (varios, separados por comas) **en lugar** del coste y
    el margen, en la ficha y en la ventana; con todos puestos, como hoy;
  - el coste manual solo sale en los formatos guardados que siguen sin referencia;
  - un doble toque en «Guardar» de la ficha guarda una sola vez (pasa aquí la prueba del ciclo, con un producto nuevo).
- [ ] **Step 2:** fallan.
- [ ] **Step 3: Implementar.** `editar()` rellena `referencia` desde `escandallos`. Se conserva el control del foco al volver de la
  ventana. `guardar()` gana la marca «guardando» que tenía la ventana: un doble toque en un alta crearía dos productos.
- [ ] **Step 4:** pasan. Borrar `GuardarEscandallo`, su enlace en `CasosGestion` y sus pruebas, tras comprobar que cada regla suya
  (permiso, producto de baja, repetido, Registro) queda cubierta en `EdicionCartaCasosTest`.
- [ ] **Step 5: Commit** «Carta: la referencia a inventario se rellena en la ficha, también en el alta».

### Task 3: Crear un producto de inventario sin salir de la ficha

**Files:**
- Modify: `CartaGestionPantalla.kt` (`SelectorProductoInventario`), `CartaGestionViewModel.kt`, `StockDialogos.kt` (los campos
  reutilizables pasan a `internal`)
- Test: `CartaGestionPantallaTest.kt`, `CartaGestionViewModelTest.kt`

**Interfaces:**
- Consumes: `casos.altaProductoStock` (inicial `Milesimas(0)`, mínimo `null`, proveedor y ubicación `null`).
- Produces: `data class AltaInventario(val nombre: String, val familiaId: String? = null, val tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA, val unidad: UnidadStock = UnidadStock.UD, val coste: String = "", val errores: List<ErrorCampo> = emptyList(), val guardando: Boolean = false)`
  en `VistaCartaGestion.altaInventario`; `abrirAltaInventario(nombre: String)`, `cambiarAltaInventario(a: AltaInventario)`,
  `guardarAltaInventario()`, `cerrarAltaInventario()`.

- [ ] **Step 1: Pruebas que fallan:**
  - el selector lleva siempre **«+ Crear producto de inventario»**, también sin resultados o con el almacén vacío (hoy
    «Añadir producto de inventario» se desactiva si no hay opciones: deja de hacerlo);
  - el nombre viene con lo que se había buscado; los campos son nombre, familia, tipo, unidad y coste por unidad;
  - al guardar, el producto queda en Stock con existencias 0 y **añadido a la referencia**, y vuelve a ella con el selector
    cerrado; también si la lista de stock aún no se ha refrescado (repositorio de prueba que retrasa su `observar()`);
  - sin familia, «Elige la familia»; con un nombre que ya existe, el error en su campo; en los dos, sin perder lo escrito;
  - el coste en blanco se guarda como 0 y la ficha avisa de que falta (Task 2); uno mal escrito lo dice en su campo;
  - un doble toque crea uno solo.
- [ ] **Step 2–4.** `anadirIngrediente` descarta los id que no están en la lista: para el recién creado se espera a que
  `estado` lo traiga (`estado.first { … }`) antes de añadir la fila.
- [ ] **Step 5: Commit** «Carta: crear un producto de inventario desde la referencia».

### Task 4: «Desde inventario»: dar de alta la mercancía

**Files:**
- Modify: `CartaGestionPantalla.kt`, `CartaGestionViewModel.kt`
- Test: `CartaGestionViewModelTest.kt`, `CartaGestionPantallaTest.kt`

**Interfaces:**
- Consumes: Task 2; la lista agrupada con buscador del selector, que pasa a recibir sus opciones y qué hacer al elegir.
- Produces: `fun nuevoDesdeInventario(productoStockId: String)`; `VistaCartaGestion.mercanciaAgrupada(busqueda: String)`, con los
  productos activos de tipo `MERCANCIA` y unidad `UD`.

- [ ] **Step 1: Pruebas que fallan:**
  - junto a «+ Nuevo producto» hay **«+ Desde inventario»**, solo con la familia activa;
  - ofrece solo mercancía activa en unidades, por familia y con buscador; sin ninguna, dice «No hay mercancía en unidades en el
    inventario. Se marca en Gestión › Stock, en el tipo del producto»;
  - al elegir «Refresco de cola» se abre «Nuevo producto» con ese nombre, la familia de carta elegida, el mismo puesto, pase e
    IVA que propone hoy un producto nuevo, y un formato con su referencia de **1 ud** y el **precio en blanco**;
  - al poner el precio y guardar queda en la carta con su referencia; cancelar sin tocar nada no pregunta por descartar;
  - si ese producto de inventario ya está en la referencia de un producto activo de la carta, la fila dice «Ya en la carta:
    Refresco» y se puede elegir igualmente.
- [ ] **Step 2–4.**
- [ ] **Step 5: Commit** «Carta: producto nuevo desde el inventario».

### Task 5: Productos sin referencia

**Files:**
- Create: `domain/inventario/SinReferencia.kt`
- Modify: `CartaGestionPantalla.kt`, `CartaGestionViewModel.kt`
- Test: `test/.../domain/inventario/SinReferenciaTest.kt`, `CartaGestionPantallaTest.kt`

**Interfaces:**
- Produces: `data class SinReferencia(val producto: Producto, val formatos: List<Formato>)` y
  `fun productosSinReferencia(productos: List<Producto>, conReferencia: Set<String>): List<SinReferencia>`: los productos con algún
  formato fuera de `conReferencia`, con esos formatos en su orden. Recibe solo productos activos y con formatos activos.

- [ ] **Step 1: Pruebas que fallan:**
  - un producto con un formato con referencia y otro sin ella sale, y solo con el que le falta; uno completo no sale; los
    dados de baja y los que tienen todos sus formatos de baja tampoco;
  - en la lista de la carta, la fila de un pendiente lleva «Sin referencia» debajo del nombre;
  - en la columna izquierda, **«Sin referencia (12)»** abre la lista de todos, por familia de la carta, con los formatos que
    faltan; sin ninguno, el botón no sale;
  - tocar uno abre su ficha; al guardar o cancelar **se vuelve a la lista**, ya sin él si quedó completo; al completar el
    último, la lista se cierra.
- [ ] **Step 2–4.**
- [ ] **Step 5: Commit** «Carta: lista de productos sin referencia a inventario».

### Task 6: Exportar la carta

**Files:**
- Create: `application/gestion/ExportarCarta.kt`, `application/Csv.kt`
- Modify: `application/personal/ExportarFichajes.kt` (usa `Csv.kt`), `application/Puertos.kt` (`TipoEvento.CARTA_EXPORTADA =
  "MENU_EXPORTED"`), `RegistroViewModel.kt` («Carta exportada», con el nombre del fichero), `GestionViewModel.kt`,
  `CartaGestionPantalla.kt`, `CartaGestionViewModel.kt`
- Test: `test/.../application/gestion/ExportarCartaTest.kt`, `RegistroViewModelTest.kt`, `CartaGestionPantallaTest.kt`

**Interfaces:**
- Produces: `fun csv(cabecera: String, filas: List<List<String>>): ByteArray` (BOM UTF-8, `;`, CRLF y comillas como el de fichajes) y
  `class ExportarCarta { suspend fun guardarCsv(): String }`, que devuelve el nombre final.
- Fichero `carta_2026-12-18.csv` (la jornada de hoy). Cabecera exacta:
  `Familia;Producto;Formato;Precio;IVA;Puesto;Pase;Estado;Producto de inventario;Cantidad;Unidad;Coste por unidad`.

- [ ] **Step 1: Pruebas que fallan:**
  - una fila por cada producto de inventario de cada formato; un formato sin referencia, una sola fila con `Estado` =
    «Sin referencia» y las cuatro últimas columnas vacías; con ella, «Con referencia»;
  - solo productos y formatos activos, en el orden de familias, productos y formatos de la carta;
  - importes y cantidades con coma y sin símbolo (`1,50`; `0,25`), IVA `10`, y un nombre con `;` o comillas entrecomillado;
  - el CSV de fichajes sale **byte a byte igual** (sus pruebas actuales, sin tocarlas);
  - solo el encargado; si falla el guardado, «No se pudo guardar el CSV: …» y ningún evento; si va bien, un `CARTA_EXPORTADA`
    con `fichero`;
  - el botón **«Exportar carta»** de la columna izquierda avisa «Guardado en Descargas: carta_2026-12-18.csv».
- [ ] **Step 2–4.** Se lee en una transacción y el fichero se escribe fuera de ella, como en `ExportarFichajes`.
- [ ] **Step 5: Commit** «Carta: exportar la carta con sus referencias».

### Task 7: Versión, manuales y suites

**Files:**
- Modify: `app/build.gradle.kts` (0.5.0), `docs/versiones.md`, `docs/runbook.md`, `docs/funciones.md`, `docs/planificacion.md`

- [ ] **Step 1:** runbook: el alta de producto, «Desde inventario», la lista de pendientes, exportar la carta, la sección
  «Referencias a inventario» (ya no se guarda sola ni se puede vaciar) y la nota «Todavía no está hecho». Añadir **«Separar por
  marcas»** (spec §14.5) paso a paso: un producto de inventario por marca, un formato de carta por marca con 1 ud, y dar de baja
  el formato genérico.
- [ ] **Step 2:** `python -I tools/check_enlaces.py` sin rotos y las pruebas de Python en verde.
- [ ] **Step 3:** `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease --continue`, con **0 fallos en los
  XML** de las dos variantes (el código de salida no basta).
- [ ] **Step 4:** capturas de la ficha, la ventana, el selector, los pendientes y «Desde inventario» a 1280 × 752 dp (letra normal y
  grande): nada aplastado ni cortado.
- [ ] **Step 5: Commit** «Versión 0.5.0: carta íntegra (fase 1b)» y PR en borrador contra `main`.

---

## En el bar, después de instalar

1. «Desde inventario» con un refresco, y venderlo: baja 1 ud en Stock. Los cobros de prueba, con el titular.
2. Completar un producto de la lista «Sin referencia» y ver que sale de ella.
3. Separar «Refresco» por marcas con los pasos del runbook: son datos, no código.

## Fuera de esta fase

- Rendimiento, precio medio ponderado y coste congelado (fase 2); elaboraciones (fase 3); detalle del consumo y cuadre (fase 4).
- Importar las referencias pendientes de medir (spec §8.4): se miden plato a plato.
- La carga inicial de `carta-sala.json` solo actúa con la base sin productos y no lleva referencias: lo que cargue sale en la
  lista de pendientes.
