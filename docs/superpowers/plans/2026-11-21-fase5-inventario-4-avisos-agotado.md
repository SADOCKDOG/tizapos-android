# Fase 5, entrega 4: avisos de stock y agotado propuesto — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Insignia «Avisos (N)» en la barra de la sala de la tablet con los productos sin existencias, bajo mínimo o que vuelven a tener, y botones para marcar o quitar el agotado de los platos que los gastan.

**Architecture:** Una función pura en `application/inventario/AvisosStock.kt` calcula los avisos a partir de las existencias, los escandallos, la carta y los agotados. Un ViewModel de la tablet la alimenta con los flujos que ya existen (`ConsultarStock.observar()`, `ConsultarEscandallos.observar()` y `PuertoCuentaLocal.observarCarta()`) y marca o quita agotados por `PuertoCuentaLocal`, igual que la cuenta de la tablet. Nada se guarda: sin esquema nuevo.

**Tech Stack:** Kotlin, Compose M3, Hilt, Room (sin cambios), JUnit y Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-21-fase5-inventario-4-avisos-agotado-design.md`

## Global Constraints

- Sin cambios de esquema: la base sigue en `version = 15`, sin migración nueva ni tablas nuevas.
- Sin dependencias nuevas.
- Textos de la interfaz en español, con tildes, exactamente como en la spec §3.2 y §3.3: «Avisos (N)», «Sin existencias», «Bajo mínimo», «Hay otra vez», «Marcar agotado: <plato>», «Quitar el agotado: <plato>», «Cerrar».
- Ficheros con finales de línea LF.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y después `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`. Nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`; sin amend, reset ni force push.
- Los subagentes no usan adb.
- El sistema nunca marca ni quita un agotado por su cuenta: solo al pulsar un botón.

## Review Focus

1. Producto a 0 que ningún plato gasta y sin mínimo → sin aviso (spec §3.1); con mínimo → «Sin existencias» sin botones. Test en la tarea 1.
2. Producto > 0, bajo mínimo **y** con un plato agotado → un solo aviso, «Hay otra vez», con el mínimo en el texto; la insignia cuenta 1. Test en la tarea 1.
3. Plato de baja, formato de baja o familia de baja (fuera de la carta activa) → no se propone; plato con dos formatos donde solo uno lleva el producto → sí se propone. Test en la tarea 1.
4. Existencias negativas → «Sin existencias», cantidad en rojo. Tests en las tareas 1 y 2.
5. Sin permiso para marcar agotados → aviso visible, sin botones. Test en la tarea 2.

---

## Ficheros

| Fichero | Qué hace |
|---|---|
| `app/src/main/java/es/laterraza/tpv/application/inventario/AvisosStock.kt` (nuevo) | Tipos y función pura `avisosDeStock` |
| `app/src/test/java/es/laterraza/tpv/application/inventario/AvisosStockTest.kt` (nuevo) | Pruebas de la función |
| `app/src/main/java/es/laterraza/tpv/ui/core/avisos/AvisosStockViewModel.kt` (nuevo) | Estado de la insignia, marcar y quitar |
| `app/src/main/java/es/laterraza/tpv/ui/core/avisos/AvisosStock.kt` (nuevo) | `InsigniaAvisosStock` y su diálogo |
| `app/src/test/java/es/laterraza/tpv/ui/core/avisos/AvisosStockPantallaTest.kt` (nuevo) | Pruebas de ViewModel y pantalla |
| `ui/core/sala/SalaPantalla.kt`, `ui/core/MainActivity.kt` | Insignia en la barra; un solo `PuertoCuentaLocal` compartido |
| `docs/runbook.md`, `docs/funciones.md`, `docs/modelo-datos.md`, `docs/planificacion.md` | Documentación |

---

### Task 1: Cálculo de los avisos

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/application/inventario/AvisosStock.kt`
- Test: `app/src/test/java/es/laterraza/tpv/application/inventario/AvisosStockTest.kt`

**Interfaces:**
- Consumes: `ProductoConExistencias` y `ProductoStock` (`application/inventario/Stock.kt`, `domain/inventario/Stock.kt`), `bajoMinimos(existencias, minimo)` (`domain/inventario/Stock.kt:93`), `LineaEscandallo` (`domain/inventario/Escandallo.kt`), `Carta`, `Producto`, `Formato` (`domain/carta/Carta.kt`).
- Produces:
  ```kotlin
  enum class TipoAvisoStock { SIN_EXISTENCIAS, BAJO_MINIMO, HAY_OTRA_VEZ }
  data class AvisoStock(val tipo: TipoAvisoStock, val producto: ProductoStock, val existencias: Milesimas, val platos: List<Producto>)
  fun avisosDeStock(
      productos: List<ProductoConExistencias>,
      escandallos: Map<String, List<LineaEscandallo>>, // formatoId → líneas
      carta: Carta,                                    // la carta activa, sin filtrar por franja
      agotados: Set<String>,                           // ids de plato con agotado vigente
  ): List<AvisoStock>
  ```

Reglas (spec §3.1), un aviso como mucho por producto, solo productos `activo`:
- Platos que gastan el producto P: los `Producto` de `carta.productos` con algún `Formato` cuyo escandallo (`escandallos[formato.id]`) tenga una línea con `productoStockId == P.id`.
- `existencias ≤ 0` y (algún plato lo gasta o `minimo != null`) → `SIN_EXISTENCIAS`, con `platos` = los que lo gastan y **no** están en `agotados`.
- `existencias > 0` y algún plato que lo gasta está en `agotados` → `HAY_OTRA_VEZ`, con `platos` = esos agotados (aunque además esté bajo mínimo).
- Si no, `existencias > 0` y `bajoMinimos(...)` → `BAJO_MINIMO`, `platos` vacío.
- Orden: por tipo (`SIN_EXISTENCIAS`, `BAJO_MINIMO`, `HAY_OTRA_VEZ`) y dentro por `producto.nombre`; `platos` por nombre.

- [ ] **Step 1: Write the failing tests** en `AvisosStockTest`, con una carta de prueba: «Caña» (formato «Caña» con 0,2 L de «Cerveza barril»), «Vino de la casa» (formatos «Copa» con 0,15 L de «Vino» y «Botella» sin escandallo) y «Agua» sin escandallo. Casos y aserciones:
  - `barril a 0 propone la Caña`: barril 0 → un `SIN_EXISTENCIAS` con `platos.map { it.nombre } == listOf("Caña")`.
  - `barril negativo es sin existencias`: −0,4 L → `SIN_EXISTENCIAS`.
  - `plato ya agotado no se propone`: barril 0, `agotados = setOf(caña.id)` → `SIN_EXISTENCIAS` con `platos` vacío.
  - `producto a 0 sin platos ni minimo no avisa`: «Harina» 0, sin mínimo, sin escandallo → lista vacía.
  - `producto a 0 con minimo y sin platos avisa sin botones`: «Aceite» 0, mínimo 1 L → `SIN_EXISTENCIAS`, `platos` vacío.
  - `bajo minimo`: «Aceite» 0,33 L, mínimo 1 L → `BAJO_MINIMO`.
  - `a 0 con minimo no sale dos veces`: «Aceite» 0, mínimo 1 L, lo gasta un plato → un solo aviso, `SIN_EXISTENCIAS`.
  - `hay otra vez`: barril 30 L, `agotados = setOf(caña.id)` → `HAY_OTRA_VEZ` con «Caña».
  - `hay otra vez gana a bajo minimo`: barril 0,5 L, mínimo 1 L, Caña agotada → un solo aviso, `HAY_OTRA_VEZ`.
  - `todo en orden no avisa`: barril 30 L, mínimo 1 L, nada agotado → vacío.
  - `producto de baja no avisa`: barril `activo = false` a 0 → vacío.
  - `plato con un solo formato que lo gasta se propone entero`: vino a 0 → `SIN_EXISTENCIAS` con «Vino de la casa».
  - `plato fuera de la carta no se propone`: barril a 0 con una carta sin «Caña» (de baja) → `SIN_EXISTENCIAS` sin platos (lo vigila el mínimo) o sin aviso si no tiene mínimo.
  - `orden`: tres productos de los tres tipos con nombres desordenados → tipos en el orden fijado y, dentro, por nombre.

- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests "*AvisosStockTest*"`. Expected: FAIL (no compila: `avisosDeStock` no existe).

- [ ] **Step 3: Implement** los tipos y `avisosDeStock` en `AvisosStock.kt`, con KDoc que cite la spec §3.1.

- [ ] **Step 4: Run** el mismo comando. Expected: PASS.

- [ ] **Step 5: Commit** `Inventario: cálculo de los avisos de stock`.

---

### Task 2: Insignia en la sala

**Files:**
- Create: `app/src/main/java/es/laterraza/tpv/ui/core/avisos/AvisosStockViewModel.kt`, `app/src/main/java/es/laterraza/tpv/ui/core/avisos/AvisosStock.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/sala/SalaPantalla.kt` (barra, líneas 138-147), `app/src/main/java/es/laterraza/tpv/ui/core/MainActivity.kt` (construcción de `CuentaViewModel`, líneas 265-281, y de la Sala)
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/avisos/AvisosStockPantallaTest.kt`

**Interfaces:**
- Consumes: `avisosDeStock`, `AvisoStock`, `TipoAvisoStock` (tarea 1); `ConsultarStock.observar()` (`application/inventario/Stock.kt:409`); `ConsultarEscandallos.observar()` (`application/inventario/Escandallos.kt:146`); `PuertoCuenta.observarCarta(): Flow<CartaVigente>` (usa `completa`, `agotados` y `puedeMarcarAgotado`), `PuertoCuenta.marcarAgotado(p: Producto)` y `quitarAgotado(p: Producto)`; `textoCantidad(cantidad, unidad)` (`domain/inventario/Cantidad.kt:72`); `AccionBarra`; el patrón de mensajes de `AvisosImpresionViewModel` y `MostrarMensaje`.
- Produces:
  ```kotlin
  data class VistaAvisosStock(val avisos: List<AvisoStock> = emptyList(), val puedeMarcar: Boolean = false) {
      val numero: Int get() = avisos.size
      val destacada: Boolean get() = avisos.any { it.tipo == TipoAvisoStock.SIN_EXISTENCIAS }
  }
  class AvisosStockViewModel(
      stock: Flow<List<ProductoConExistencias>>,
      escandallos: Flow<Map<String, List<LineaEscandallo>>>,
      carta: Flow<CartaVigente>,
      private val puerto: PuertoCuenta,
  ) : ViewModel {
      val estado: StateFlow<VistaAvisosStock>
      fun marcar(p: Producto)
      fun quitar(p: Producto)
  }
  @Composable fun InsigniaAvisosStock(vm: AvisosStockViewModel)
  ```

Comportamiento (spec §3.2 a §3.4):
- `estado` combina los tres flujos con `avisosDeStock(stock, escandallos, carta.completa, carta.agotados)` y `puedeMarcar = carta.puedeMarcarAgotado`. Un error al calcular se registra y se reintenta, como en `AvisosImpresionViewModel`.
- `marcar`/`quitar` llaman a `puerto.marcarAgotado`/`quitarAgotado`; un error (`ErrorCuenta.SinPermiso` u otro) sale como mensaje en la sala por `MostrarMensaje`.
- `InsigniaAvisosStock`: con `numero == 0` no pinta nada. Si no, `AccionBarra("Avisos (N)")`; con `destacada`, en el color de error del tema. Al tocarla abre un `AlertDialog` con título «Avisos (N)», las tres secciones (solo las que tengan avisos) con su cabecera, y «Cerrar».
- Línea de producto: «<nombre> · <textoCantidad(existencias)>», más « (mínimo <textoCantidad(minimo)>)» si `bajoMinimos`; con existencias < 0, la cantidad en rojo.
- Botones: por cada plato de un `SIN_EXISTENCIAS`, «Marcar agotado: <plato>»; de un `HAY_OTRA_VEZ`, «Quitar el agotado: <plato>». Solo si `puedeMarcar`.
- En `SalaPantalla`, la insignia va justo antes de `AccionBarra("Tickets")`.
- En `MainActivity`, el `PuertoCuentaLocal` que hoy se crea dentro de `CuentaViewModel` pasa a ser un `val` compartido por `CuentaViewModel` y `AvisosStockViewModel`, para que el permiso y el autor sean los mismos.
- Antes de usar `carta.completa` como «la carta activa», comprobar en `CatalogDao` que `observeFamilies`, `observeProducts` y `observeFormats` filtran `is_active = 1`. Si alguno no lo hace, filtrar en el ViewModel lo dado de baja y decirlo en el informe.

- [ ] **Step 1: Write the failing tests** en `AvisosStockPantallaTest` (Robolectric con Compose, con un `PuertoCuenta` falso y flujos en memoria):
  - `sin avisos no sale la insignia`: todo en orden → no existe ningún nodo con texto que empiece por «Avisos».
  - `insignia con el numero`: barril a 0 y aceite bajo mínimo → nodo «Avisos (2)»; `estado.value.destacada == true`.
  - `solo bajo minimo no destaca`: → `destacada == false`.
  - `dialogo con secciones y boton`: al tocar «Avisos (1)» salen «Sin existencias», «Cerveza barril · 0 L» y «Marcar agotado: Caña».
  - `negativo en rojo`: barril −0,4 L → el nodo de la cantidad lleva la etiqueta de prueba `ETIQUETA_NEGATIVAS` (reutilizar la de `StockPantalla.kt`).
  - `minimo en el texto`: aceite 0,33 L, mínimo 1 L → «Aceite de oliva · 0,33 L (mínimo 1 L)».
  - `marcar llama al puerto`: pulsar «Marcar agotado: Caña» → el puerto falso recibió `marcarAgotado` con la Caña; al emitir la carta con la Caña agotada, el botón desaparece.
  - `quitar llama al puerto`: «Quitar el agotado: Caña» → `quitarAgotado` con la Caña.
  - `sin permiso no hay botones`: `puedeMarcarAgotado = false` → sale el aviso y no hay ningún «Marcar agotado».
  - `error del puerto sale como mensaje`: el puerto lanza `ErrorCuenta.SinPermiso("marcar agotados")` → el ViewModel emite su mensaje.

- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests "*AvisosStockPantallaTest*"`. Expected: FAIL (no compila).

- [ ] **Step 3: Implement** el ViewModel, la insignia con su diálogo, el cableado en `SalaPantalla` (parámetro nuevo `avisosStock: AvisosStockViewModel`) y en `MainActivity`. Adaptar las pruebas que construyen `SalaPantalla`.

- [ ] **Step 4: Run** la batería completa: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`. Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit** `Sala: avisos de stock con agotado propuesto`.

---

### Task 3: Documentación

**Files:**
- Modify: `docs/runbook.md` (sección «Bajo mínimos», línea ~994, y una sección nueva «Avisos de stock»), `docs/funciones.md` (línea ~340), `docs/modelo-datos.md` (línea ~296), `docs/planificacion.md` (estado de la fase 5, líneas ~200-245)

- [ ] **Step 1:** `runbook.md`: qué es «Avisos (N)», los tres avisos y qué hacer con cada uno (pedir mercancía, marcar agotado, quitarlo cuando vuelva), que el sistema nunca marca solo, que quien no puede marcar agotados ve el aviso sin botones y que el agotado sigue durando hasta las 6:00. En «Bajo mínimos», quitar «El aviso llega en la entrega 4» y remitir a la sección nueva.
- [ ] **Step 2:** `funciones.md`: la línea de la entrega 4 pasa a describir la insignia y el agotado propuesto. `modelo-datos.md`: el agotado lo marca siempre una persona; los avisos no se guardan; sin esquema nuevo.
- [ ] **Step 3:** `planificacion.md`: la entrega 3 pasa a hecha (fusionada con squash en PR #30, 7237ed0; release en la tablet real el 2026-11-21, esquema 15) y «Qué hay instalado» dice esquema 15; la entrega 4 en curso con enlaces a este plan y a la spec; la fila 4 de la lista cambia a «Avisos y agotado propuesto».
- [ ] **Step 4: Commit** `Documentación: avisos de stock y agotado propuesto`.

---

### Task 4: Pruebas en el bar (las hace el controlador)

Con la caja de pruebas en la tablet (parar antes la caja real con `am force-stop`). Cobrar imprime el ticket y puede abrir el cajón: avisar antes. Spec §6.2:

1. Merma a mano que deje un producto bajo su mínimo → «Avisos (1)», «Bajo mínimo».
2. Llevar la cerveza de barril a 0 → «Sin existencias», insignia destacada, «Marcar agotado: Caña»; marcarla y ver la Caña agotada en la cuenta.
3. Entrada de mercancía → «Hay otra vez», «Quitar el agotado: Caña»; la Caña vuelve a estar disponible.
4. Con todo en orden, la insignia no sale.

Al terminar, en `docs/planificacion.md`, la entrega 4 y la fase 5 pasan a hechas.
