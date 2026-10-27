# Fase 3, entrega 2: mesas y comanda desde el móvil — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** un camarero abre una mesa desde su móvil, pide (borrador local cifrado) y al pulsar «Enviar» la comanda sale en cocina; además, emparejar con código (sirve para el emulador) y un botón atrás coherente.

**Architecture:** `SalaViewModel` y `CuentaViewModel` pasan a depender de dos ports (`PuertoSala`, `PuertoCuenta`). La tablet los implementa con los casos de uso de hoy (`PuertoSalaLocal`, `PuertoCuentaLocal`) y el móvil con llamadas HTTPS al Core más un borrador cifrado (`PuertoSalaRemoto`, `PuertoCuentaRemoto`). El Core gana el caso `EnviarDesdeComandera` (añadir + enviar en una transacción, idempotente por UUID) y cinco rutas en `/lan/v1`.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Room/SQLCipher (base v8, sin cambios de esquema), Ktor 3.2.3 (servidor Netty con TLS y cliente Android), kotlinx.serialization, JUnit 4 + kotlinx-coroutines-test + Robolectric.

**Spec:** [docs/superpowers/specs/2026-10-27-fase3-comanderas-2-mesas-comanda-design.md](../specs/2026-10-27-fase3-comanderas-2-mesas-comanda-design.md) (y la de la fase 3: [2026-10-23-fase3-comanderas-design.md](../specs/2026-10-23-fase3-comanderas-design.md)).

## Global Constraints

- Idioma de textos, comentarios y commits: **español con todas sus tildes**. Finales de línea **LF**.
- `M=app/src/main/java/es/laterraza/tpv`, `T=app/src/test/java/es/laterraza/tpv`. Antes de Gradle: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"`.
- Batería completa: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q` (las tareas que tocan red o serialización añaden `:app:assembleRelease`). Si los resultados binarios de Gradle se corrompen (`KryoException`), borrar `app/build/test-results` y repetir.
- Commits con el pie exacto `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Sin amend, reset, push ni force.
- La tablet sigue siendo la **única fuente de verdad**: precio, disponibilidad, franja y envío se deciden en el Core (spec §1, §3.3).
- **Nunca** se registran ni se muestran PIN, tokens, códigos de emparejamiento ni el texto del QR; las clases que los llevan enmascaran `toString()`.
- Errores de la API local siempre `{error, mensaje}` (más `cuentaId` o `lineaId` cuando la spec lo pide). Códigos nuevos: `mesa_ocupada` (409, con `cuentaId`), `cuenta_cerrada` (409), `no_disponible` (409, con `lineaId`).
- Tope de cuerpo: **32 KiB en `POST /cuentas/{id}/enviar`**, 4 KiB en el resto.
- Sondeo del móvil: **cada 5 s** sala y cuenta mientras están a la vista; carta cada 60 s con `ETag`.
- Borrador: **cifrado con el `Cifrador` del Keystore**, uno por cuenta, se borra al confirmar el envío, a las **12 h** de la última línea o si el móvil es revocado.
- Código de emparejamiento: **8 caracteres Base32 de Crockford** (`0123456789ABCDEFGHJKMNPQRSTVWXYZ`), mostrado `XXXX-XXXX`, un solo uso, 5 min, **invitación anulada tras 5 códigos malos**. Huella corta: **8 primeros hex del SHA-256 del certificado, en mayúsculas, `XXXX-XXXX`**.
- Atrás: en **Sala no hace nada** (tablet y móvil); en **Cuenta pide confirmación** y vuelve a la Sala en la pestaña de la zona de esa cuenta; los diálogos se cierran solos (Compose ya lo hace).
- La comandera no abre la base, el servidor, la cola ni `ServicioCore` (entrega 1): todo lo del móvil se construye en `MainActivity.Comandera()` sin el grafo de Hilt del Core.
- Prohibido: tocar `wip/agp9-android-studio`, `git clean -x`, descargar dependencias nuevas (todo lo necesario ya está en el catálogo).

## Estructura de ficheros

| Fichero | Responsabilidad | Tarea |
|---|---|---|
| `M/application/pantalla/Puertos.kt` (nuevo) | `PuertoSala`, `PuertoCuenta`, `CartaVigente`, `Referencia`, `cartaVigente(...)` | 1 |
| `M/application/pantalla/Locales.kt` (nuevo) | `PuertoSalaLocal`, `PuertoCuentaLocal`, `ExtrasCaja` | 1 |
| `M/ui/core/sala/SalaViewModel.kt`, `SalaPantalla.kt` | Sala con el port; zona elegida en el ViewModel | 1 |
| `M/ui/core/cuenta/CuentaViewModel.kt` | Cuenta con el port; `quitar`; `rechazos` | 1 |
| `M/ui/core/MainActivity.kt` | Cableado de ports; atrás del Core; comandera | 1, 9, 12 |
| `M/domain/cuenta/ErrorCuenta.kt` | `CuentaCerrada`, `LineaNoDisponible` | 2 |
| `M/application/cuenta/EnviarDesdeComandera.kt` (nuevo) | Añadir + enviar idempotente | 2 |
| `M/application/cuenta/AbrirCuenta.kt`, `Pedir.kt` | Actor por llamada; `registrarSiReabre` interno | 2 |
| `M/ui/core/gestion/RegistroViewModel.kt`, `GestionViewModel.kt` | Nombres de empleado y comandera en el Registro | 3 |
| `M/data/lan/MensajesComanda.kt`, `MapeosLan.kt` (nuevos) | DTOs y conversiones | 4 |
| `M/data/lan/RutasLan.kt`, `Mensajes.kt` | Rutas nuevas, `ErrorDto` ampliado, tope por ruta | 5 |
| `M/data/lan/CasosComanda.kt` (nuevo) | Lo que necesitan las rutas de comanda | 5 |
| `M/data/lan/cliente/ClienteLan.kt`, `ServicioComandera.kt`, `ErrorComandera.kt` | Cliente de las rutas nuevas | 6 |
| `M/data/lan/cliente/AlmacenBorradores.kt` (nuevo) | Borrador cifrado por cuenta | 7 |
| `M/data/lan/cliente/PuertosRemotos.kt` (nuevo) | `SesionRemota`, `PuertoSalaRemoto`, `PuertoCuentaRemoto` | 8 |
| `M/ui/comandera/SalaMovil.kt`, `CuentaMovil.kt` (nuevos), `ComanderaViewModel.kt`, `ComanderaPantallas.kt` | Pantallas del móvil e integración | 9 |
| `M/application/lan/Emparejamientos.kt`, `Secretos.kt`, `M/data/lan/SecretosSeguros.kt`, `M/domain/lan/CodigoEmparejamiento.kt` (nuevo), `M/ui/core/gestion/DispositivosGestion*.kt` | Código corto y huella corta en el Core | 10 |
| `M/data/lan/cliente/LeerHuella.kt` (nuevo), comandera | Emparejar con código en el móvil | 11 |
| `M/ui/core/MainActivity.kt`, `M/ui/core/Navegacion.kt`, `M/ui/core/cuenta/CuentaPantalla.kt` | Atrás en el Core | 12 |
| `docs/api.md`, `docs/runbook.md`, `docs/planificacion.md` | Documentación | 13 |

---

### Task 1: Ports delante de Sala y Cuenta (la tablet no cambia de comportamiento)

**Files:**
- Create: `M/application/pantalla/Puertos.kt`
- Create: `M/application/pantalla/Locales.kt`
- Modify: `M/ui/core/sala/SalaViewModel.kt`, `M/ui/core/sala/SalaPantalla.kt`
- Modify: `M/ui/core/cuenta/CuentaViewModel.kt`
- Modify: `M/ui/core/MainActivity.kt` (solo la creación de `sala` y `cuenta`)
- Modify: `T/ui/core/sala/SalaViewModelTest.kt`, `T/ui/core/cuenta/CuentaViewModelTest.kt` (solo cómo se construye el ViewModel)
- Test: `T/application/pantalla/PuertoCuentaLocalTest.kt`

**Interfaces:**
- Consumes: los casos de uso actuales (`AbrirCuentaMesa`, `AbrirCuentaBarra`, `CasosCuenta`, `GestionCuenta`, `ConsultarEmisor`, `AbrirCajon`, `PrintJobRepository`), `CatalogRepository`, `OrderRepository`.
- Produces:
  - `data class CartaVigente(val carta: Carta, val completa: Carta, val agotados: Set<String>, val cabecera: String, val puedeMarcarAgotado: Boolean)` con `CartaVigente.VACIA`
  - `data class Referencia(val motivos: List<MotivoAnulacion>, val pases: Map<String, Pase>)`
  - `fun cartaVigente(carta: Carta, franja: Franja, puestos: Map<String, Puesto>, agotados: Set<String>, puedeMarcar: Boolean): CartaVigente`
  - `interface PuertoSala { fun observarSala(): Flow<PlanoSala>; fun observarAbiertas(): Flow<List<Cuenta>>; fun observarPases(): Flow<Map<String, Pase>>; suspend fun abrirMesa(mesaId: String, comensales: Int?): Cuenta; suspend fun abrirBarra(nombre: String): Cuenta }`
  - `interface PuertoCuenta` (abajo, completo)
  - `class ExtrasCaja(val consultarEmisor: ConsultarEmisor, val abrirCajon: AbrirCajon, val trabajos: PrintJobRepository)`
  - `class PuertoSalaLocal(catalogo, cuentas, abrirMesa, abrirBarra) : PuertoSala`
  - `class PuertoCuentaLocal(catalogo, cuentas, casos: CasosCuenta, gestion: GestionCuenta, tic: Flow<Long>) : PuertoCuenta`
  - `SalaViewModel(puerto: PuertoSala, extras: ExtrasCaja?)` con `zonaElegida: StateFlow<String?>` y `fun elegirZona(id: String)`
  - `CuentaViewModel(puerto: PuertoCuenta)` con `fun quitar(lineaId: String)` y `VistaCuenta.rechazos: Map<String, String>`

- [ ] **Step 1: Escribir la prueba que falla**

`T/application/pantalla/PuertoCuentaLocalTest.kt`:

```kotlin
package es.laterraza.tpv.application.pantalla

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.cuenta.CasosCuenta
import es.laterraza.tpv.ui.core.cuenta.GestionCuenta
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PuertoCuentaLocalTest {

    private val e = Escenario()
    private val puerto = PuertoCuentaLocal(
        e.catalogo, e.cuentas,
        CasosCuenta(e.anadir, e.anotar, e.enviar, e.marchar, e.servir, e.precuenta, e.anularLinea, e.invitar, e.anularCuenta, e.cambiarCantidad),
        GestionCuenta(e.calendario, e.agotados, e.ajustes, e.sesion, e.reloj, e.zona, e.marcarAgotado, e.quitarAgotado),
        MutableStateFlow(e.reloj.ts),
    )

    @Test
    fun `añadir y enviar pasan por los casos de uso de siempre`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val con = puerto.anadir(c, Ejemplos.CANA.id, "fmt-cana", 2)
        assertEquals(1, con.lineas.size)
        val enviada = puerto.enviar(con)
        assertTrue(enviada.lineas.none { it.estado.name == "PENDIENTE" })
    }

    @Test
    fun `la carta vigente trae la cabecera de la franja y los platos visibles`() = runTest {
        val v = puerto.observarCarta().first()
        assertTrue(v.cabecera.isNotEmpty())
        assertEquals(v.completa.productos.size, e.catalogo.observarCarta().first().productos.size)
    }

    @Test(expected = ErrorCuenta.TransicionInvalida::class)
    fun `en la tablet quitar una línea sin enviar se hace anulándola`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val con = puerto.anadir(c, Ejemplos.CANA.id, "fmt-cana", 1)
        puerto.quitar(con, con.lineas.single().id)
    }

    @Test
    fun `sin rechazos en la tablet`() = runTest {
        assertEquals(emptyMap<String, String>(), puerto.observarRechazos().first())
    }
}
```

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.pantalla.*' -q`
Expected: FAIL de compilación (`Unresolved reference 'PuertoCuentaLocal'`).

- [ ] **Step 3: Los ports**

`M/application/pantalla/Puertos.kt`:

```kotlin
package es.laterraza.tpv.application.pantalla

import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Disponibilidad
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.disponibilidad
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import kotlinx.coroutines.flow.Flow

/**
 * La carta tal y como la ve el camarero ahora: [carta] solo con lo que se puede pedir en
 * la franja en curso (los agotados sí salen, tachados) y [completa] para buscar el plato
 * de una línea ya pedida.
 */
data class CartaVigente(
    val carta: Carta,
    val completa: Carta,
    val agotados: Set<String>,
    val cabecera: String,
    val puedeMarcarAgotado: Boolean,
) {
    companion object {
        val VACIA = CartaVigente(Carta.VACIA, Carta.VACIA, emptySet(), "", false)
    }
}

/** Motivos de anulación y pases: no cambian durante el servicio. */
data class Referencia(val motivos: List<MotivoAnulacion>, val pases: Map<String, Pase>)

/** Los motivos 1 a 3 (baja, sin cocina, no disponible en la franja) no salen; el agotado sí, tachado. */
fun cartaVigente(carta: Carta, franja: Franja, puestos: Map<String, Puesto>, agotados: Set<String>, puedeMarcar: Boolean): CartaVigente {
    val visibles: List<Producto> = carta.productos.filter { p ->
        disponibilidad(p, activo = true, franja, puestos, agotados = emptySet()) == Disponibilidad.Disponible
    }
    return CartaVigente(
        carta = carta.copy(
            productos = visibles,
            // Una familia sin platos que servir no sale en la rejilla.
            familias = carta.familias.filter { f -> visibles.any { it.familiaId == f.id } },
        ),
        completa = carta,
        agotados = agotados,
        cabecera = franja.cabecera(),
        puedeMarcarAgotado = puedeMarcar,
    )
}

/** Lo que la Sala necesita, venga de la base (tablet) o del Core (comandera). */
interface PuertoSala {
    fun observarSala(): Flow<PlanoSala>
    fun observarAbiertas(): Flow<List<Cuenta>>
    fun observarPases(): Flow<Map<String, Pase>>
    suspend fun abrirMesa(mesaId: String, comensales: Int?): Cuenta
    suspend fun abrirBarra(nombre: String): Cuenta
}

/**
 * Lo que la Cuenta necesita. Cada orden recibe la cuenta que la pantalla tiene delante
 * (con su versión) y devuelve la cuenta resultante.
 */
interface PuertoCuenta {
    fun observarCuenta(id: String): Flow<Cuenta?>
    fun observarSala(): Flow<PlanoSala>
    fun observarCarta(): Flow<CartaVigente>

    /** Líneas que el Core ha rechazado al enviar, con el motivo. En la tablet, siempre vacío. */
    fun observarRechazos(): Flow<Map<String, String>>
    suspend fun referencia(): Referencia
    suspend fun anadir(c: Cuenta, productoId: String, formatoId: String, cantidad: Int): Cuenta
    suspend fun anotar(c: Cuenta, lineaId: String, nota: String?): Cuenta
    suspend fun cambiarCantidad(c: Cuenta, lineaId: String, cantidad: Int): Cuenta

    /** Quita una línea sin enviar del borrador. En la tablet no existe: se anula. */
    suspend fun quitar(c: Cuenta, lineaId: String): Cuenta
    suspend fun enviar(c: Cuenta): Cuenta
    suspend fun marchar(c: Cuenta, paseId: String): Cuenta
    suspend fun servir(c: Cuenta, lineaId: String): Cuenta
    suspend fun precuenta(c: Cuenta): Cuenta
    suspend fun anularLinea(c: Cuenta, lineaId: String, motivoId: String, nota: String?, pin: String?): Cuenta
    suspend fun invitar(c: Cuenta, lineaId: String, motivo: String, pin: String?): Cuenta
    suspend fun anularCuenta(c: Cuenta, motivoId: String, nota: String?, pin: String?): Cuenta
    suspend fun marcarAgotado(p: Producto)
    suspend fun quitarAgotado(p: Producto)
}
```

- [ ] **Step 4: Las implementaciones de la tablet**

`M/application/pantalla/Locales.kt`:

```kotlin
package es.laterraza.tpv.application.pantalla

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.AbrirCuentaBarra
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.gestion.ConsultarEmisor
import es.laterraza.tpv.application.impresion.AbrirCajon
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.ui.core.cuenta.CasosCuenta
import es.laterraza.tpv.ui.core.cuenta.GestionCuenta
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/** Lo que solo tiene la caja en la Sala: emisor, cajón y su cola de impresión. */
class ExtrasCaja(val consultarEmisor: ConsultarEmisor, val abrirCajon: AbrirCajon, val trabajos: PrintJobRepository)

class PuertoSalaLocal(
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val abrirCuentaMesa: AbrirCuentaMesa,
    private val abrirCuentaBarra: AbrirCuentaBarra,
) : PuertoSala {
    override fun observarSala(): Flow<PlanoSala> = catalogo.observarSala()
    override fun observarAbiertas(): Flow<List<Cuenta>> = cuentas.observarAbiertas()
    override fun observarPases(): Flow<Map<String, Pase>> = catalogo.observarPases()
    override suspend fun abrirMesa(mesaId: String, comensales: Int?): Cuenta = abrirCuentaMesa(mesaId, comensales)
    override suspend fun abrirBarra(nombre: String): Cuenta = abrirCuentaBarra(nombre)
}

/** La Cuenta de la tablet: los casos de uso de siempre, contra la base. */
@OptIn(ExperimentalCoroutinesApi::class)
class PuertoCuentaLocal(
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val casos: CasosCuenta,
    private val gestion: GestionCuenta,
    private val tic: Flow<Long>,
) : PuertoCuenta {

    /** Los puestos (cocina o no) no cambian durante el servicio: se leen una vez. */
    private val puestos = flow { emit(catalogo.puestos()) }

    override fun observarCuenta(id: String): Flow<Cuenta?> = cuentas.observarCuenta(id)
    override fun observarSala(): Flow<PlanoSala> = catalogo.observarSala()

    /** Franja en curso, agotados vigentes y permiso, recalculados cada minuto. */
    override fun observarCarta(): Flow<CartaVigente> = puestos.flatMapLatest { puestos ->
        tic.flatMapLatest { ahora ->
            combine(
                catalogo.observarCarta(),
                gestion.calendario.observar(),
                gestion.agotados.observarVigentes(ahora),
                gestion.ajustes.observar(Ajuste.CAMAREROS_MARCAN_AGOTADO),
                // Al salir o caducar la sesión del encargado el permiso se pierde al instante.
                gestion.sesion.estaActiva,
            ) { carta, cal, agotados, permiso, encargado ->
                cartaVigente(
                    carta,
                    cal.enCurso(ahora, gestion.zona),
                    puestos,
                    agotados.filter { it.vigente(ahora) }.map { it.productoId }.toSet(),
                    puedeMarcar = encargado || permiso == "1",
                )
            }
        }
    }

    override fun observarRechazos(): Flow<Map<String, String>> = flowOf(emptyMap())

    override suspend fun referencia(): Referencia = Referencia(catalogo.motivosAnulacion(), catalogo.pases())

    override suspend fun anadir(c: Cuenta, productoId: String, formatoId: String, cantidad: Int): Cuenta =
        casos.anadir(c.id, c.version, productoId, formatoId, cantidad)

    override suspend fun anotar(c: Cuenta, lineaId: String, nota: String?): Cuenta = casos.anotar(c.id, c.version, lineaId, nota)

    override suspend fun cambiarCantidad(c: Cuenta, lineaId: String, cantidad: Int): Cuenta =
        casos.cambiarCantidad(c.id, c.version, lineaId, cantidad)

    override suspend fun quitar(c: Cuenta, lineaId: String): Cuenta =
        throw ErrorCuenta.TransicionInvalida("La cantidad es al menos 1: para quitarla, anúlala")

    override suspend fun enviar(c: Cuenta): Cuenta = casos.enviar(c.id, c.version)
    override suspend fun marchar(c: Cuenta, paseId: String): Cuenta = casos.marchar(c.id, c.version, paseId)
    override suspend fun servir(c: Cuenta, lineaId: String): Cuenta = casos.servir(c.id, c.version, lineaId)
    override suspend fun precuenta(c: Cuenta): Cuenta = casos.precuenta(c.id, c.version).cuenta

    override suspend fun anularLinea(c: Cuenta, lineaId: String, motivoId: String, nota: String?, pin: String?): Cuenta =
        casos.anularLinea(c.id, c.version, lineaId, motivoId, nota, pin)

    override suspend fun invitar(c: Cuenta, lineaId: String, motivo: String, pin: String?): Cuenta =
        casos.invitar(c.id, c.version, lineaId, motivo, pin)

    override suspend fun anularCuenta(c: Cuenta, motivoId: String, nota: String?, pin: String?): Cuenta =
        casos.anularCuenta(c.id, c.version, motivoId, nota, pin)

    override suspend fun marcarAgotado(p: Producto) = gestion.marcarAgotado(p.id, p.nombre)
    override suspend fun quitarAgotado(p: Producto) = gestion.quitarAgotado(p.id, p.nombre)
}
```

Notas para el implementador:
- Si `gestion.marcarAgotado(...)`/`quitarAgotado(...)` devuelven algo distinto de `Unit`, añade `.let { }` o `Unit` al final para que la firma `suspend fun marcarAgotado(p: Producto)` compile.
- `combine` con 5 flujos tiene sobrecarga tipada en kotlinx.coroutines; si la versión del proyecto no la tuviera, encadena dos `combine`.

- [ ] **Step 5: `CuentaViewModel` con el port**

En `M/ui/core/cuenta/CuentaViewModel.kt`:

1. Quita los imports que dejen de usarse (`AgotadosRepository`, `Ajuste`, `AjustesRepository`, `CalendarioRepository`, `CatalogRepository`, `OrderRepository`, `Disponibilidad`, `Franja`, `disponibilidad`, `Puesto`, `flatMapLatest` si sobra, `flow`). `CasosCuenta` y `GestionCuenta` se quedan en este fichero (los usan `MainActivity` y las pruebas).
2. Añade a `VistaCuenta`, tras `cartaCompleta`:

```kotlin
    /** Líneas que el Core rechazó al enviar desde el móvil, con el motivo (en rojo en la hoja). */
    val rechazos: Map<String, String> = emptyMap(),
```

3. Sustituye la clase `CuentaViewModel` entera por:

```kotlin
@OptIn(ExperimentalCoroutinesApi::class)
class CuentaViewModel(private val puerto: PuertoCuenta) : VistaModeloBase() {

    private val cuentaId = MutableStateFlow<String?>(null)

    /** Motivos y pases no cambian durante el servicio: se leen una vez. */
    private val referencia = flow { emit(puerto.referencia()) }

    val estado: StateFlow<VistaCuenta> = cuentaId.flatMapLatest { id ->
        if (id == null) {
            flowOf(VistaCuenta())
        } else {
            combine(
                puerto.observarCuenta(id),
                puerto.observarCarta(),
                puerto.observarSala(),
                referencia,
                puerto.observarRechazos(),
            ) { cuenta, v, sala, ref, rechazos ->
                VistaCuenta(
                    id, cuenta, tituloDe(cuenta, sala), v.carta,
                    ref.motivos, ref.pases,
                    cargada = true,
                    agotados = v.agotados,
                    cabeceraFranja = v.cabecera,
                    puedeMarcarAgotado = v.puedeMarcarAgotado,
                    cartaCompleta = v.completa,
                    rechazos = rechazos,
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCuenta())

    private val enFila = Mutex()

    /** Lo que devolvió la última operación; puede ir por delante del `Flow` de la base. */
    private var ultima: Cuenta? = null

    fun abrir(id: String) {
        if (cuentaId.value != id) ultima = null
        cuentaId.value = id
    }

    fun anadir(productoId: String, formatoId: String, cantidad: Int = 1) {
        val v = estado.value
        if (productoId in v.agotados) {
            val nombre = v.carta.productos.firstOrNull { it.id == productoId }?.nombre ?: productoId
            lanzar { throw ErrorCuenta.NoDisponible(nombre, MotivoNoDisponible.AGOTADO) }
            return
        }
        operar { puerto.anadir(it, productoId, formatoId, cantidad) }
    }

    fun marcarAgotado(p: Producto) = lanzar { puerto.marcarAgotado(p) }

    fun quitarAgotado(p: Producto) = lanzar { puerto.quitarAgotado(p) }

    fun cambiarCantidad(lineaId: String, cantidad: Int) = operar { puerto.cambiarCantidad(it, lineaId, cantidad) }

    fun anotar(lineaId: String, nota: String?) = operar { puerto.anotar(it, lineaId, nota) }

    /** Solo en la comandera: quita una línea del borrador. */
    fun quitar(lineaId: String) = operar { puerto.quitar(it, lineaId) }

    fun enviar() = operar { puerto.enviar(it) }

    fun marchar(paseId: String) = operar { puerto.marchar(it, paseId) }

    fun servir(lineaId: String) = operar { puerto.servir(it, lineaId) }

    /** El error del PIN del encargado, bajo su campo: el diálogo sigue abierto. */
    private val _errorPin = MutableStateFlow<String?>(null)
    val errorPin: StateFlow<String?> = _errorPin.asStateFlow()

    fun descartarErrorPin() {
        _errorPin.value = null
    }

    /** [alCerrar] cierra el diálogo: tras anular o con cualquier error que no sea del PIN. */
    fun anularLinea(lineaId: String, motivoId: String, nota: String?, pin: String?, alCerrar: () -> Unit) =
        operarConPin(alCerrar) { puerto.anularLinea(it, lineaId, motivoId, nota, pin) }

    fun invitar(lineaId: String, motivo: String, pin: String?, alCerrar: () -> Unit) =
        operarConPin(alCerrar) { puerto.invitar(it, lineaId, motivo, pin) }

    fun pedirPrecuenta() = operar { puerto.precuenta(it).also { avisar("Precuenta enviada a la impresora") } }

    /** [alAnular] vuelve a la sala tras anular; [alCerrar] cierra el diálogo, como en [anularLinea]. */
    fun anularCuenta(motivoId: String, nota: String?, pin: String?, alCerrar: () -> Unit, alAnular: () -> Unit) =
        operarConPin(alCerrar) { puerto.anularCuenta(it, motivoId, nota, pin).also { alAnular() } }

    /** Lo pendiente se envía o se anula antes de cobrar; se avisa sin salir de la cuenta. */
    fun irACobro(alIr: (String) -> Unit) = operar {
        val pendientes = it.lineas.count { l -> l.estado == EstadoLinea.PENDIENTE }
        if (pendientes > 0) throw ErrorCuenta.LineasSinEnviar(pendientes)
        if (it.lineasVivas.isEmpty()) throw ErrorCuenta.TransicionInvalida("La cuenta no tiene nada que cobrar")
        alIr(it.id)
        it
    }

    private fun operar(accion: suspend (Cuenta) -> Cuenta) = lanzar { enCola(accion) }

    private suspend fun enCola(accion: suspend (Cuenta) -> Cuenta) = enFila.withLock {
        val actual = masReciente() ?: return@withLock
        ultima = accion(actual)
    }

    /** Un error del PIN se queda en [errorPin] con el diálogo abierto; el resto va a `mensaje`. */
    private fun operarConPin(alCerrar: () -> Unit, accion: suspend (Cuenta) -> Cuenta) = lanzar {
        _errorPin.value = null
        try {
            enCola(accion)
        } catch (e: ErrorCuenta) {
            if (e.esDelPin()) {
                _errorPin.value = e.message
                return@lanzar
            }
            alCerrar()
            throw e
        }
        alCerrar()
    }

    private fun masReciente(): Cuenta? {
        val deLaBase = estado.value.cuenta?.takeIf { it.id == cuentaId.value }
        val propia = ultima?.takeIf { it.id == cuentaId.value }
        return listOfNotNull(deLaBase, propia).maxByOrNull { it.version }
    }

    private companion object {
        fun tituloDe(cuenta: Cuenta?, sala: PlanoSala): String = when {
            cuenta == null -> "Cuenta"
            cuenta.tipo == TipoCuenta.MESA ->
                "Mesa " + (cuenta.mesaNombre ?: sala.mesas.firstOrNull { it.id == cuenta.mesaId }?.nombre ?: "")
            else -> cuenta.nombre ?: "Barra"
        }
    }
}
```

Importa `es.laterraza.tpv.application.pantalla.PuertoCuenta`. Ojo con `masReciente()` en la comandera: la cuenta remota mezclada con el borrador no sube de versión al añadir; `PuertoCuentaRemoto` (tarea 8) devuelve la cuenta mezclada con la **misma** versión del Core, y como `maxByOrNull` con empate devuelve el primero (`deLaBase`), la tarea 8 hace que su `observarCuenta` emita el borrador al instante para que `deLaBase` ya lo lleve.

- [ ] **Step 6: `SalaViewModel` con el port y la zona elegida**

En `M/ui/core/sala/SalaViewModel.kt`, sustituye la cabecera de la clase y las funciones de apertura (de `class SalaViewModel(` hasta el final de `abrirBarra`) por:

```kotlin
class SalaViewModel(
    private val puerto: PuertoSala,
    /** null en la comandera: no hay emisor, cajón ni cola de impresión. */
    private val extras: ExtrasCaja?,
) : VistaModeloBase() {

    val estado: StateFlow<EstadoSala> =
        combine(puerto.observarSala(), puerto.observarAbiertas(), puerto.observarPases(), ::componer)
            .stateIn(viewModelScope, SharingStarted.Eagerly, EstadoSala())

    val emisor: StateFlow<EmisorVigente> = (extras?.consultarEmisor?.invoke() ?: flowOf(null))
        .map { EmisorVigente(it, cargado = true) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, EmisorVigente())

    /**
     * La pestaña de zona que se ve. Vive aquí y no en la pantalla para que, al volver de una
     * cuenta, la Sala abra en la zona de esa cuenta (spec §8). null = la primera.
     */
    private val _zonaElegida = MutableStateFlow<String?>(null)
    val zonaElegida: StateFlow<String?> = _zonaElegida.asStateFlow()

    fun elegirZona(id: String) {
        _zonaElegida.value = id
    }

    /** `comensales` es null si el camarero se salta la pregunta. */
    fun abrirMesa(mesaId: String, comensales: Int?, alAbrir: (String) -> Unit) = lanzar {
        alAbrir(puerto.abrirMesa(mesaId, comensales).id)
    }

    fun abrirBarra(nombre: String, alAbrir: (String) -> Unit) = lanzar {
        alAbrir(puerto.abrirBarra(nombre).id)
    }
```

y en `abrirCajon`, cambia las dos llamadas: `abrirCajon(pin)` → `(extras ?: return@lanzar).abrirCajon(pin)` y `trabajos.observarDe(id)` → `extras.trabajos.observarDe(id)` (dentro del mismo `lanzar`, tras el `return@lanzar`, `extras` ya es no nulo: usa `val ex = extras ?: return@lanzar` al principio del bloque y luego `ex.abrirCajon(pin)` y `ex.trabajos.observarDe(id)`).

Imports: añade `es.laterraza.tpv.application.pantalla.ExtrasCaja`, `es.laterraza.tpv.application.pantalla.PuertoSala`, `kotlinx.coroutines.flow.flowOf`; quita `CatalogRepository`, `OrderRepository`, `AbrirCuentaBarra`, `AbrirCuentaMesa`, `ConsultarEmisor`, `AbrirCajon`, `PrintJobRepository` si ya no se usan (mantén `CAJON_NO_ABIERTO`). Si `ConsultarEmisor.invoke()` devuelve `Flow<Emisor?>`, el `?: flowOf(null)` compila tal cual.

- [ ] **Step 7: `SalaPantalla` usa la zona del ViewModel**

En `M/ui/core/sala/SalaPantalla.kt`, sustituye `var zonaElegida by rememberSaveable { mutableStateOf<String?>(null) }` por:

```kotlin
    val zonaElegida by vm.zonaElegida.collectAsStateWithLifecycle()
```

(usa el nombre del parámetro del ViewModel de la Sala tal como esté en `SalaPantalla`), y cada asignación `zonaElegida = X` por `vm.elegirZona(X)`. Haz además `internal` la función `DialogoComensales` (la reutiliza el móvil en la tarea 9).

- [ ] **Step 8: Cableado en `MainActivity`**

En `Core(casos)`, sustituye la creación de `sala` y `cuenta` por:

```kotlin
        val sala = remember {
            vistaModelo {
                SalaViewModel(
                    PuertoSalaLocal(casos.catalogo, casos.cuentas, casos.abrirMesa, casos.abrirBarra),
                    ExtrasCaja(casos.gestion.consultarEmisor, casos.abrirCajon, casos.trabajos),
                )
            }
        }
        val cuenta = remember {
            vistaModelo {
                CuentaViewModel(
                    PuertoCuentaLocal(
                        casos.catalogo, casos.cuentas,
                        CasosCuenta(
                            casos.anadir, casos.anotar, casos.enviar, casos.marchar, casos.servir,
                            casos.precuenta, casos.anularLinea, casos.invitar, casos.anularCuenta,
                            casos.cambiarCantidad,
                        ),
                        casos.gestionCuenta,
                        cadaMinuto(casos.reloj),
                    ),
                )
            }
        }
```

con los imports de `PuertoSalaLocal`, `PuertoCuentaLocal`, `ExtrasCaja`.

- [ ] **Step 9: Las pruebas existentes construyen con el port**

`T/ui/core/cuenta/CuentaViewModelTest.kt`: sustituye el `private val vm by lazy { ... }` por

```kotlin
    private val vm by lazy {
        CuentaViewModel(
            PuertoCuentaLocal(
                e.catalogo, e.cuentas,
                CasosCuenta(
                    e.anadir, e.anotar, e.enviar, e.marchar, e.servir,
                    e.precuenta, e.anularLinea, e.invitar, e.anularCuenta, e.cambiarCantidad,
                ),
                GestionCuenta(e.calendario, e.agotados, e.ajustes, e.sesion, e.reloj, e.zona, e.marcarAgotado, e.quitarAgotado),
                tic,
            ),
        )
    }
```

`T/ui/core/sala/SalaViewModelTest.kt`: donde se construye `SalaViewModel(...)`, usa `SalaViewModel(PuertoSalaLocal(e.catalogo, e.cuentas, e.abrirMesa, e.abrirBarra), ExtrasCaja(<el ConsultarEmisor que ya usaba>, e.abrirCajon, e.trabajos))`. No cambies ninguna aserción. Añade al final de la clase:

```kotlin
    @Test
    fun `la zona elegida vive en el ViewModel`() {
        assertNull(vm.zonaElegida.value)
        vm.elegirZona("zona-terraza")
        assertEquals("zona-terraza", vm.zonaElegida.value)
    }
```

(con el nombre de la variable del ViewModel que use ese fichero y los imports de `assertNull`/`assertEquals` si faltan).

- [ ] **Step 10: Ver que todo pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.pantalla.*' --tests 'es.laterraza.tpv.ui.core.*' -q` → PASS.
Run: la batería completa → PASS, con el mismo número de pruebas que antes más las 5 nuevas.

- [ ] **Step 11: Commit**

```bash
git add $M/application/pantalla $M/ui/core/sala $M/ui/core/cuenta/CuentaViewModel.kt $M/ui/core/MainActivity.kt $T/application/pantalla $T/ui/core/sala $T/ui/core/cuenta/CuentaViewModelTest.kt
git commit -m "Sala y Cuenta trabajan con ports: la tablet igual, listos para la comandera

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: `EnviarDesdeComandera` y actor por llamada

**Files:**
- Modify: `M/domain/cuenta/ErrorCuenta.kt` (dos errores nuevos)
- Modify: `M/application/cuenta/AbrirCuenta.kt` (actor opcional en `AbrirCuentaMesa`)
- Modify: `M/application/cuenta/Pedir.kt` (`registrarSiReabre` pasa a `internal`)
- Create: `M/application/cuenta/EnviarDesdeComandera.kt`
- Modify: `T/application/Fakes.kt` (`Escenario.enviarDesdeComandera`)
- Test: `T/application/cuenta/EnviarDesdeComanderaTest.kt`

**Interfaces:**
- Consumes: `Transaccion`, `OrderRepository`, `CatalogRepository`, `Disponibles`, `PrintJobRepository`, `AuditLog`, `Clock`, `IdGenerator`, `Cuenta.anadirLinea`, `Cuenta.enviar`, `TrabajoImpresion.deComanda`.
- Produces:
  - `ErrorCuenta.CuentaCerrada(val estado: EstadoCuenta)` — mensaje «Esta mesa ya se ha cobrado o anulado»
  - `ErrorCuenta.LineaNoDisponible(val lineaId: String, detalle: String)` — mensaje = detalle
  - `data class LineaBorrador(val id: String, val productoId: String, val formatoId: String, val cantidad: Int, val nota: String?)`
  - `class EnviarDesdeComandera` con `suspend operator fun invoke(cuentaId: String, lineas: List<LineaBorrador>, actor: Actor): Cuenta`
  - `AbrirCuentaMesa.invoke(mesaId: String, comensales: Int?, por: Actor? = null): Cuenta`
  - `Escenario.enviarDesdeComandera`

- [ ] **Step 1: Escribir las pruebas que fallan**

`T/application/cuenta/EnviarDesdeComanderaTest.kt`:

```kotlin
package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class EnviarDesdeComanderaTest {

    private val e = Escenario()
    private val paco = Actor("emp-paco", "dev-movil")

    private fun cana(id: String, cantidad: Int = 2) = LineaBorrador(id, Ejemplos.CANA.id, "fmt-cana", cantidad, null)

    @Test
    fun `añade las líneas con su UUID y las envía en una sola operación`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-1"), LineaBorrador("l-2", Ejemplos.SECRETO.id, "fmt-secreto-racion", 1, "poco hecho")), paco)
        assertEquals(listOf("l-1", "l-2"), r.lineas.map { it.id })
        assertTrue(r.lineas.none { it.estado == EstadoLinea.PENDIENTE })
        assertEquals("poco hecho", r.lineas[1].nota)
        assertTrue(e.cuentas.comandas.isNotEmpty())
        assertTrue(e.trabajos.flujo.value.isNotEmpty())
    }

    @Test
    fun `el actor de las líneas y de la comanda es el camarero del móvil`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        assertEquals(paco, r.lineas.single().creadaPor)
        assertEquals(paco.empleadoId, e.cuentas.comandas.last().empleadoId)
    }

    @Test
    fun `repetir el mismo envío no duplica nada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        val comandas = e.cuentas.comandas.size
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        assertEquals(1, r.lineas.size)
        assertEquals(comandas, e.cuentas.comandas.size)
    }

    @Test
    fun `acepta aunque la cuenta haya cambiado mientras tanto`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        assertEquals(2, r.lineas.size)
        assertTrue(r.lineas.none { it.estado == EstadoLinea.PENDIENTE })
    }

    @Test
    fun `con la cuenta cobrada o anulada responde CuentaCerrada y no toca nada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (c.id to c.copy(estado = EstadoCuenta.ANULADA))
        try {
            e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
            fail()
        } catch (x: ErrorCuenta.CuentaCerrada) {
            assertEquals("Esta mesa ya se ha cobrado o anulado", x.message)
        }
        assertTrue(e.cuenta(c.id).lineas.isEmpty())
    }

    @Test
    fun `un plato agotado rechaza el bloque entero y dice qué línea`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.agotados.marcar(Agotado("ag-1", Ejemplos.SECRETO.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
        try {
            e.enviarDesdeComandera(c.id, listOf(cana("l-1"), LineaBorrador("l-2", Ejemplos.SECRETO.id, "fmt-secreto-racion", 1, null)), paco)
            fail()
        } catch (x: ErrorCuenta.LineaNoDisponible) {
            assertEquals("l-2", x.lineaId)
        }
        assertTrue(e.cuenta(c.id).lineas.isEmpty())
        assertTrue(e.cuentas.comandas.isEmpty())
    }

    @Test(expected = ErrorCuenta.TransicionInvalida::class)
    fun `una cantidad fuera de 1 a 99 no se acepta`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.enviarDesdeComandera(c.id, listOf(cana("l-1", cantidad = 0)), paco)
    }

    @Test
    fun `abrir mesa con el actor del móvil`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 3, por = paco)
        assertEquals(paco, c.abiertaPor)
    }
}
```

Notas: usa los nombres reales de `FakeAgotados` (método para marcar un agotado vigente; si se llama distinto, adapta solo esa línea), de `FakeTrabajos` (`flujo`) y de `ComandaPuesto` (`empleadoId`). El constructor de `Agotado` está en `M/domain/carta/Disponibilidad.kt`.

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.cuenta.EnviarDesdeComanderaTest' -q`
Expected: FAIL de compilación (`Unresolved reference 'LineaBorrador'`).

- [ ] **Step 3: Errores nuevos**

En `M/domain/cuenta/ErrorCuenta.kt`, dentro de la clase sellada (junto a `TransicionInvalida`):

```kotlin
    /** La comandera envía a una cuenta que ya se cobró o se anuló. */
    class CuentaCerrada(val estado: EstadoCuenta) : ErrorCuenta("Esta mesa ya se ha cobrado o anulado")

    /** Una línea del borrador del móvil ya no se puede pedir; [lineaId] es su UUID. */
    class LineaNoDisponible(val lineaId: String, detalle: String) : ErrorCuenta(detalle)
```

- [ ] **Step 4: Actor opcional al abrir mesa**

En `M/application/cuenta/AbrirCuenta.kt`, `AbrirCuentaMesa.invoke` pasa a:

```kotlin
    suspend operator fun invoke(mesaId: String, comensales: Int?, por: Actor? = null): Cuenta = tx.ejecutar {
        val mesa = catalogo.mesa(mesaId) ?: throw ErrorCuenta.NoEncontrado("la mesa $mesaId")
        if (catalogo.observarSala().first().mesas.none { it.id == mesaId }) {
            throw ErrorCuenta.TransicionInvalida("Esta mesa ya no está en la sala.")
        }
        if (cuentas.abiertaDeMesa(mesaId) != null) throw ErrorCuenta.MesaOcupada(mesa.nombre)
        Cuenta.deMesa(ids.nuevo(), mesa, comensales, reloj.ahora(), por ?: actor).also { cuentas.insertar(it) }
    }
```

Actualiza el KDoc para decir que `por` es el camarero de la comandera (null = la tablet).

En `M/application/cuenta/Pedir.kt`, `private suspend fun registrarSiReabre` pasa a `internal suspend fun registrarSiReabre`.

- [ ] **Step 5: El caso de uso**

`M/application/cuenta/EnviarDesdeComandera.kt`:

```kotlin
package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.carta.Disponibles
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import javax.inject.Inject

/** Una línea del borrador del móvil, con el UUID que le puso el móvil. */
data class LineaBorrador(val id: String, val productoId: String, val formatoId: String, val cantidad: Int, val nota: String?)

/**
 * «Enviar» desde la comandera (spec §3.3): añade las líneas del borrador y envía todo lo
 * pendiente de la cuenta en una sola transacción.
 *
 * - Solo añade: no exige la versión de la cuenta, y una línea cuyo UUID ya está se salta
 *   (repetir el envío tras un corte no duplica nada).
 * - Comprueba cada plato con la misma regla que `AnadirLinea`; si uno falla, no se añade
 *   ni se envía nada y se dice cuál.
 * - El actor es el camarero de la sesión, no la tablet.
 */
class EnviarDesdeComandera @Inject constructor(
    private val tx: Transaccion,
    private val cuentas: OrderRepository,
    private val catalogo: CatalogRepository,
    private val disponibles: Disponibles,
    private val trabajos: PrintJobRepository,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(cuentaId: String, lineas: List<LineaBorrador>, actor: Actor): Cuenta = tx.ejecutar {
        val actual = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
        if (!actual.estado.viva) throw ErrorCuenta.CuentaCerrada(actual.estado)
        val nuevas = lineas.filter { l -> actual.lineas.none { it.id == l.id } }
        val ts = reloj.ahora()
        var cuenta = actual
        for (l in nuevas) {
            if (l.cantidad !in 1..99) throw ErrorCuenta.TransicionInvalida("Cantidad no válida: ${l.cantidad}")
            val producto = catalogo.producto(l.productoId)
                ?: throw ErrorCuenta.LineaNoDisponible(l.id, "Un plato del pedido ya no está en la carta")
            try {
                disponibles.comprobar(producto)
            } catch (e: ErrorCuenta.NoDisponible) {
                throw ErrorCuenta.LineaNoDisponible(l.id, e.message.orEmpty())
            }
            val formato = producto.formatos.firstOrNull { it.id == l.formatoId }
                ?: throw ErrorCuenta.LineaNoDisponible(l.id, "${producto.nombre}: ese formato ya no existe")
            val familia = catalogo.familia(producto.familiaId)
            cuenta = cuenta.anadirLinea(LineaCuenta.nueva(l.id, producto, formato, l.cantidad, l.nota, ts, actor, familia))
        }
        // Nada nuevo ni nada pendiente: es un reintento de un envío que ya entró.
        if (cuenta.lineas.none { it.estado == EstadoLinea.PENDIENTE }) return@ejecutar actual
        if (nuevas.isNotEmpty()) registrarSiReabre(actual, ts, auditoria, ids, actor)
        val cambio = cuenta.enviar(catalogo.pases(), catalogo.puestos(), ts, actor, ids::nuevo)
        // Primero la cuenta y sus líneas: las comandas apuntan a ellas (como `EditorCuenta`).
        cuentas.actualizar(cambio.cuenta, actual.version)
        if (cambio.comandas.isNotEmpty()) {
            cuentas.insertarComandas(cambio.comandas)
            trabajos.insertar(cambio.comandas.map { TrabajoImpresion.deComanda(it, ids.nuevo()) })
        }
        cambio.cuenta
    }
}
```

Si `tx.ejecutar` no admite `return@ejecutar` (por la firma de la lambda), reescribe esa salida con un `if/else` que devuelva `actual` o el resultado del envío.

- [ ] **Step 6: El `Escenario`**

En `T/application/Fakes.kt`, dentro de `Escenario`, tras `val enviar = ...`:

```kotlin
    val enviarDesdeComandera = EnviarDesdeComandera(tx, cuentas, catalogo, disponibles, trabajos, auditoria, reloj, ids)
```

(con su import). Como `disponibles` se declara más abajo en `Escenario`, coloca esta línea **después** de `val disponibles = ...`.

- [ ] **Step 7: Ver que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.*' -q` → PASS. Batería completa → PASS.

- [ ] **Step 8: Commit**

```bash
git add $M/domain/cuenta/ErrorCuenta.kt $M/application/cuenta $T/application/Fakes.kt $T/application/cuenta/EnviarDesdeComanderaTest.kt
git commit -m "Core: enviar desde la comandera en un bloque idempotente y con el camarero como actor

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: El Registro dice qué empleado y qué comandera

**Files:**
- Modify: `M/ui/core/gestion/GestionViewModel.kt` (`CasosGestion` gana `empleados` y `dispositivos`)
- Modify: `M/ui/core/gestion/RegistroViewModel.kt`
- Modify: el sitio donde las pruebas construyen `CasosGestion` (búscalo con `grep -rn "CasosGestion(" $T`)
- Test: `T/ui/core/gestion/RegistroViewModelTest.kt` (añadir dos pruebas)

**Interfaces:**
- Consumes: `EmpleadosRepository.todos()`, `DispositivosRepository.observar()`, `DatosDeReferencia.DISPOSITIVO_CORE` (o la constante equivalente que use `ClockModule` para el dispositivo de la tablet), `EventoAuditoria.dispositivoId`.
- Produces: la firma del Registro: `"Paco"` y, si el evento viene de una comandera, `"Paco · xiaomi"`.

- [ ] **Step 1: Escribir las pruebas que fallan**

En `T/ui/core/gestion/RegistroViewModelTest.kt`, añade (adaptando la construcción del ViewModel y el escenario al patrón que ya usa el fichero):

```kotlin
    @Test
    fun `un evento de un empleado sale con su nombre`() = runTest {
        // Da de alta a Paco con el repositorio de empleados del escenario y registra un evento suyo desde la tablet.
        e.empleados.insertar(Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO), "cod:1234")
        e.auditoria.registrar(evento(empleadoId = "emp-paco", dispositivoId = DatosDeReferencia.DISPOSITIVO_CORE))
        vm.recargar()
        assertEquals("Paco", vm.lineas.value.first().quien)
    }

    @Test
    fun `un evento desde una comandera añade el nombre del móvil`() = runTest {
        e.empleados.insertar(Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO), "cod:1234")
        e.dispositivos.insertar(Dispositivo("dev-1", "xiaomi", "emp-paco", 0), "hash")
        e.auditoria.registrar(evento(empleadoId = "emp-paco", dispositivoId = "dev-1"))
        vm.recargar()
        assertEquals("Paco · xiaomi", vm.lineas.value.first().quien)
    }
```

Usa los constructores reales de `Empleado`, `RolEmpleado` y `Dispositivo` (en `M/domain/personal/`) y el campo real de `LineaRegistro` que lleva la firma (aquí `quien`). `evento(...)` es un ayudante local que crea un `EventoAuditoria` de cualquier tipo con texto (por ejemplo `TipoEvento.CUENTA_ANULADA` o el que el fichero ya use en otras pruebas) con esos dos campos.

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.gestion.RegistroViewModelTest' -q`
Expected: FAIL (la firma sale como `emp-paco`).

- [ ] **Step 3: Implementación**

En `CasosGestion` (`M/ui/core/gestion/GestionViewModel.kt`) añade al final del constructor:

```kotlin
    val empleados: EmpleadosRepository,
    val dispositivos: DispositivosRepository,
```

En `RegistroViewModel.recargar()`, antes de mapear:

```kotlin
        val nombresEmpleado = casos.empleados.todos().associate { it.id to it.nombre }
        val nombresDispositivo = casos.dispositivos.observar().first().associate { it.id to it.nombre }
```

y pásalos a `linea(...)`. En `linea`, la firma pasa a:

```kotlin
        val empleado = when (ev.empleadoId) {
            SesionEncargado.ENCARGADO_ID -> "Encargado"
            SesionEncargado.CAMARERO_ID -> "Camarero"
            EMPLEADO_ADB -> "Técnico (adb)"
            else -> nombresEmpleado[ev.empleadoId] ?: ev.empleadoId
        }
        // Lo hecho desde una comandera lleva también el nombre del móvil.
        val firma = nombresDispositivo[ev.dispositivoId]?.let { "$empleado · $it" } ?: empleado
```

(conserva el resto de `linea` igual; `quien` sigue construyéndose a partir de `firma`). Añade los imports de `EmpleadosRepository`, `DispositivosRepository` y `kotlinx.coroutines.flow.first`. Hilt inyecta los dos repositorios sin más (ya tienen `@Binds` en `PersonalModule`).

Actualiza cada construcción de `CasosGestion(...)` en las pruebas añadiendo `e.empleados, e.dispositivos` al final.

- [ ] **Step 4: Ver que pasan y commit**

Batería completa → PASS.

```bash
git add $M/ui/core/gestion $T/ui/core/gestion
git commit -m "Registro: nombre del empleado y de la comandera en vez del id

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 4: Mensajes de comanda y sus conversiones

**Files:**
- Create: `M/data/lan/MensajesComanda.kt`
- Create: `M/data/lan/MapeosLan.kt`
- Modify: `M/data/lan/Mensajes.kt` (`ErrorDto` con `cuentaId` y `lineaId` opcionales)
- Test: `T/data/lan/MapeosLanTest.kt`

**Interfaces:**
- Consumes: el dominio (`Cuenta`, `LineaCuenta`, `PlanoSala`, `Zona`, `Mesa`, `Pase`, `Carta`, `Familia`, `Producto`, `Formato`, `NotaRapida`, `Alergeno`, `Cents`, `VatRate`, `Actor`), `CartaVigente` y `LineaBorrador` (tareas 1 y 2), `JSON_LAN`.
- Produces (todo `@Serializable`, en el paquete `es.laterraza.tpv.data.lan`):
  - `ZonaDto`, `MesaDto`, `PaseDto`, `LineaDto`, `CuentaDto`, `SalaDto(zonas, mesas, abiertas: List<CuentaDto>, pases: List<PaseDto>)`
  - `FamiliaDto`, `FormatoDto`, `ProductoDto`, `NotaDto`, `CartaVigenteDto(familias, productos, notas, visibles: List<String>, agotados: List<String>, cabecera: String)`
  - `AbrirMesaDto(comensales: Int? = null)`, `LineaBorradorDto(id, productoId, formatoId, cantidad, nota)`, `EnviarDto(lineas)`
  - `ErrorDto(error, mensaje, cuentaId: String? = null, lineaId: String? = null)`
  - Conversiones: `Cuenta.aDto()`, `CuentaDto.aDominio()`, `PlanoSala.aDto(abiertas, pases)` → `SalaDto`, `SalaDto.plano()`, `SalaDto.cuentas()`, `SalaDto.pasesPorId()`, `CartaVigente.aDto()`, `CartaVigenteDto.aDominio()`, `LineaBorrador.aDto()`, `LineaBorradorDto.aDominio()`

- [ ] **Step 1: Escribir la prueba que falla**

`T/data/lan/MapeosLanTest.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.cuenta.LineaBorrador
import es.laterraza.tpv.application.pantalla.cartaVigente
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Franja
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapeosLanTest {

    private val e = Escenario()

    @Test
    fun `una cuenta va y vuelve por la red sin perder lo que ve el camarero`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val con = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", 2, "sin espuma")
        val enviada = e.enviar(con.id, con.version)
        val texto = JSON_LAN.encodeToString(CuentaDto.serializer(), enviada.aDto())
        val vuelta = JSON_LAN.decodeFromString(CuentaDto.serializer(), texto).aDominio()
        assertEquals(
            enviada.copy(lineas = enviada.lineas.map { it.copy(costeUnitario = null, nombreFamilia = null, nombreFormatoId = null, anulacion = null) }),
            vuelta,
        )
    }

    @Test
    fun `la sala lleva zonas, mesas, cuentas abiertas y pases`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val plano = e.catalogo.observarSala().first()
        val dto = plano.aDto(listOf(c), e.catalogo.pases())
        assertEquals(plano, dto.plano())
        assertEquals(listOf(c.id), dto.cuentas().map { it.id })
        assertEquals(e.catalogo.pases(), dto.pasesPorId())
    }

    @Test
    fun `la carta vigente separa lo visible de lo completo`() = runTest {
        val carta = e.catalogo.observarCarta().first()
        val sinCocina = Franja.FUERA_DE_SERVICIO
        val v = cartaVigente(carta, sinCocina, e.catalogo.puestos(), setOf(Ejemplos.CANA.id), puedeMarcar = true)
        val vuelta = JSON_LAN.decodeFromString(CartaVigenteDto.serializer(), JSON_LAN.encodeToString(CartaVigenteDto.serializer(), v.aDto())).aDominio()
        assertEquals(v.carta, vuelta.carta)
        assertEquals(v.completa, vuelta.completa)
        assertEquals(v.agotados, vuelta.agotados)
        assertEquals(v.cabecera, vuelta.cabecera)
        assertFalse("en el móvil no se marcan agotados", vuelta.puedeMarcarAgotado)
    }

    @Test
    fun `una línea del borrador va y vuelve`() {
        val l = LineaBorrador("l-1", "p", "f", 3, "poco hecho")
        assertEquals(l, l.aDto().aDominio())
    }

    @Test
    fun `los errores sin cuenta ni línea no cambian de forma`() {
        assertEquals("""{"error":"pin","mensaje":"PIN incorrecto"}""", JSON_LAN.encodeToString(ErrorDto.serializer(), ErrorDto("pin", "PIN incorrecto")))
        assertTrue(JSON_LAN.encodeToString(ErrorDto.serializer(), ErrorDto("mesa_ocupada", "x", cuentaId = "c-1")).contains("\"cuentaId\":\"c-1\""))
    }
}
```

Si la firma de `AnadirLinea` no admite `nota` como sexto argumento posicional, usa el nombre del parámetro (`nota = "sin espuma"`).

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.MapeosLanTest' -q`
Expected: FAIL de compilación.

- [ ] **Step 3: `ErrorDto` ampliado**

En `M/data/lan/Mensajes.kt`:

```kotlin
/** [cuentaId] va con `mesa_ocupada` y [lineaId] con `no_disponible`; el resto de errores no los llevan. */
@Serializable data class ErrorDto(val error: String, val mensaje: String, val cuentaId: String? = null, val lineaId: String? = null)
```

- [ ] **Step 4: Los mensajes**

`M/data/lan/MensajesComanda.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import kotlinx.serialization.Serializable

// Lo que viaja entre el Core y la comandera para la Sala y la Cuenta (spec de la entrega 2, §4).
// Los importes van en céntimos y el IVA en porcentaje entero, como en el dominio.

@Serializable data class ZonaDto(val id: String, val nombre: String, val tieneMesas: Boolean, val orden: Int)

@Serializable data class MesaDto(val id: String, val zonaId: String, val nombre: String, val plazas: Int, val orden: Int)

@Serializable data class PaseDto(val id: String, val nombre: String, val orden: Int, val marchaAlEnviar: Boolean, val avisoMinutos: Int? = null)

@Serializable data class LineaDto(
    val id: String,
    val productoId: String,
    val formatoId: String,
    val nombre: String,
    val nombreFormato: String,
    val cantidad: Int,
    val precioCents: Long,
    val iva: Int,
    val nota: String? = null,
    val paseId: String,
    val puestoId: String,
    val creadaTs: Long,
    val empleadoId: String,
    val dispositivoId: String,
    val estado: String,
    val esInvitacion: Boolean = false,
    val motivoInvitacion: String? = null,
    val enviadaTs: Long? = null,
    val marchadaTs: Long? = null,
    val familiaId: String? = null,
)

@Serializable data class CuentaDto(
    val id: String,
    val tipo: String,
    val mesaId: String? = null,
    val zonaId: String,
    val nombre: String? = null,
    val comensales: Int? = null,
    val estado: String,
    val version: Long,
    val abiertaTs: Long,
    val empleadoId: String,
    val dispositivoId: String,
    val primerEnvioTs: Long? = null,
    val precuentaTs: Long? = null,
    val mesaNombre: String? = null,
    val lineas: List<LineaDto> = emptyList(),
)

@Serializable data class SalaDto(val zonas: List<ZonaDto>, val mesas: List<MesaDto>, val abiertas: List<CuentaDto>, val pases: List<PaseDto>)

@Serializable data class FamiliaDto(val id: String, val nombre: String, val orden: Int)

@Serializable data class FormatoDto(val id: String, val nombre: String, val precioCents: Long, val orden: Int, val nombreId: String = "")

@Serializable data class ProductoDto(
    val id: String,
    val familiaId: String,
    val nombre: String,
    val iva: Int,
    val puestoId: String,
    val paseId: String,
    val formatos: List<FormatoDto>,
    val alergenos: List<String> = emptyList(),
    val orden: Int = 0,
)

@Serializable data class NotaDto(val id: String, val familiaId: String? = null, val texto: String, val orden: Int)

/** [productos] es la carta completa; [visibles], los que se pueden pedir en la franja en curso. */
@Serializable data class CartaVigenteDto(
    val familias: List<FamiliaDto>,
    val productos: List<ProductoDto>,
    val notas: List<NotaDto>,
    val visibles: List<String>,
    val agotados: List<String>,
    val cabecera: String,
)

@Serializable data class AbrirMesaDto(val comensales: Int? = null)

@Serializable data class LineaBorradorDto(val id: String, val productoId: String, val formatoId: String, val cantidad: Int, val nota: String? = null)

@Serializable data class EnviarDto(val lineas: List<LineaBorradorDto>)
```

- [ ] **Step 5: Las conversiones**

`M/data/lan/MapeosLan.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.cuenta.LineaBorrador
import es.laterraza.tpv.application.pantalla.CartaVigente
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.NotaRapida
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.TipoCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Zona

// Coste, anulación, venta y nombres de familia y formato maestro no viajan: el móvil no los enseña.

fun LineaCuenta.aDto() = LineaDto(
    id, productoId, formatoId, nombre, nombreFormato, cantidad, precioUnitario.value, iva.percent, nota, paseId, puestoId,
    creadaTs, creadaPor.empleadoId, creadaPor.dispositivoId, estado.name, esInvitacion, motivoInvitacion, enviadaTs, marchadaTs, familiaId,
)

fun LineaDto.aDominio() = LineaCuenta(
    id = id, productoId = productoId, formatoId = formatoId, nombre = nombre, nombreFormato = nombreFormato,
    cantidad = cantidad, precioUnitario = Cents(precioCents), costeUnitario = null, iva = VatRate(iva), nota = nota,
    paseId = paseId, puestoId = puestoId, creadaTs = creadaTs, creadaPor = Actor(empleadoId, dispositivoId),
    estado = EstadoLinea.valueOf(estado), esInvitacion = esInvitacion, motivoInvitacion = motivoInvitacion,
    enviadaTs = enviadaTs, marchadaTs = marchadaTs, familiaId = familiaId,
)

fun Cuenta.aDto() = CuentaDto(
    id, tipo.name, mesaId, zonaId, nombre, comensales, estado.name, version, abiertaTs,
    abiertaPor.empleadoId, abiertaPor.dispositivoId, primerEnvioTs, precuentaTs, mesaNombre, lineas.map { it.aDto() },
)

fun CuentaDto.aDominio() = Cuenta(
    id = id, tipo = TipoCuenta.valueOf(tipo), mesaId = mesaId, zonaId = zonaId, nombre = nombre, comensales = comensales,
    estado = EstadoCuenta.valueOf(estado), version = version, abiertaTs = abiertaTs, abiertaPor = Actor(empleadoId, dispositivoId),
    primerEnvioTs = primerEnvioTs, precuentaTs = precuentaTs, mesaNombre = mesaNombre, lineas = lineas.map { it.aDominio() },
)

fun Pase.aDto() = PaseDto(id, nombre, orden, marchaAlEnviar, avisoMinutos)

fun PaseDto.aDominio() = Pase(id, nombre, orden, marchaAlEnviar, activo = true, avisoMinutos = avisoMinutos)

fun PlanoSala.aDto(abiertas: List<Cuenta>, pases: Map<String, Pase>) = SalaDto(
    zonas.map { ZonaDto(it.id, it.nombre, it.tieneMesas, it.orden) },
    mesas.map { MesaDto(it.id, it.zonaId, it.nombre, it.plazas, it.orden) },
    abiertas.map { it.aDto() },
    pases.values.map { it.aDto() },
)

fun SalaDto.plano() = PlanoSala(
    zonas.map { Zona(it.id, it.nombre, it.tieneMesas, it.orden) },
    mesas.map { Mesa(it.id, it.zonaId, it.nombre, it.plazas, it.orden) },
)

fun SalaDto.cuentas(): List<Cuenta> = abiertas.map { it.aDominio() }

fun SalaDto.pasesPorId(): Map<String, Pase> = pases.associate { it.id to it.aDominio() }

private fun Producto.aDto() = ProductoDto(
    id, familiaId, nombre, iva.percent, puestoId, paseId,
    formatos.map { FormatoDto(it.id, it.nombre, it.precio.value, it.orden, it.nombreId) },
    alergenos.map { it.codigo }, orden,
)

private fun ProductoDto.aDominio() = Producto(
    id, familiaId, nombre, VatRate(iva), puestoId, paseId,
    formatos.map { Formato(it.id, id, it.nombre, Cents(it.precioCents), coste = null, orden = it.orden, nombreId = it.nombreId) },
    alergenos.map { Alergeno(it) }.toSet(), orden,
)

fun CartaVigente.aDto() = CartaVigenteDto(
    completa.familias.map { FamiliaDto(it.id, it.nombre, it.orden) },
    completa.productos.map { it.aDto() },
    completa.notas.map { NotaDto(it.id, it.familiaId, it.texto, it.orden) },
    carta.productos.map { it.id },
    agotados.toList(),
    cabecera,
)

/** En el móvil no se marcan agotados (entrega 2): `puedeMarcarAgotado` es falso. */
fun CartaVigenteDto.aDominio(): CartaVigente {
    val completa = Carta(
        familias.map { Familia(it.id, it.nombre, it.orden) },
        productos.map { it.aDominio() },
        notas.map { NotaRapida(it.id, it.familiaId, it.texto, it.orden) },
    )
    val visibles = completa.productos.filter { it.id in this.visibles }
    val carta = completa.copy(productos = visibles, familias = completa.familias.filter { f -> visibles.any { it.familiaId == f.id } })
    return CartaVigente(carta, completa, agotados.toSet(), cabecera, puedeMarcarAgotado = false)
}

fun LineaBorrador.aDto() = LineaBorradorDto(id, productoId, formatoId, cantidad, nota)

fun LineaBorradorDto.aDominio() = LineaBorrador(id, productoId, formatoId, cantidad, nota)
```

Notas: si `Alergeno` no tiene `codigo` como nombre de propiedad o `Formato` no tiene `nombreId`, usa los nombres reales (ver `M/domain/carta/Carta.kt`). Si `Cents` o `VatRate` no tienen constructor público, usa su función de fábrica.

- [ ] **Step 6: Ver que pasan y commit**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.*' -q` → PASS (las pruebas de rutas siguen pasando porque `ErrorDto` sin los campos nuevos serializa igual: `explicitNulls = false`). Batería completa → PASS.

```bash
git add $M/data/lan/MensajesComanda.kt $M/data/lan/MapeosLan.kt $M/data/lan/Mensajes.kt $T/data/lan/MapeosLanTest.kt
git commit -m "Red local: mensajes de sala, carta y cuenta para la comandera

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Rutas de sala, carta, mesa, cuenta y envío en el Core

**Files:**
- Create: `M/application/pantalla/CartaActual.kt`
- Create: `M/data/lan/CasosComanda.kt`
- Modify: `M/data/lan/RutasLan.kt`
- Modify: `T/data/lan/RutasLanTest.kt`, `T/data/lan/cliente/ClienteLanTest.kt`, `T/data/lan/ServidorTlsTest.kt` (solo la construcción de `CasosLan`)
- Test: `T/data/lan/RutasComandaTest.kt`

**Interfaces:**
- Consumes: `cartaVigente` (tarea 1), `EnviarDesdeComandera`, `LineaBorrador`, `ErrorCuenta.CuentaCerrada`, `ErrorCuenta.LineaNoDisponible`, `AbrirCuentaMesa(por = ...)` (tarea 2), DTOs y mapeos (tarea 4), `ValidarSesion`, `AutenticarDispositivo`.
- Produces:
  - `class CartaActual @Inject constructor(catalogo, calendario: CalendarioRepository, agotados: AgotadosRepository, reloj: Clock, zona: ZoneId)` con `suspend fun ahora(): CartaVigente`
  - `class CasosComanda @Inject constructor(catalogo: CatalogRepository, cuentas: OrderRepository, abrirMesa: AbrirCuentaMesa, enviar: EnviarDesdeComandera, carta: CartaActual)`
  - `CasosLan` gana `val comanda: CasosComanda` como **último** parámetro
  - Rutas: `GET /lan/v1/sala`, `GET /lan/v1/carta` (`ETag`/`If-None-Match`), `POST /lan/v1/mesas/{id}/abrir`, `GET /lan/v1/cuentas/{id}`, `POST /lan/v1/cuentas/{id}/enviar`
  - `const val LIMITE_CUERPO_ENVIO = 32 * 1024`

- [ ] **Step 1: Escribir las pruebas que fallan**

`T/data/lan/RutasComandaTest.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.application.pantalla.CartaActual
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RutasComandaTest {

    private val e = Escenario().also { it.sesion.abrir() }
    private val casos = CasosLan(
        PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj),
        ConsultarEmparejamiento(e.emparejamientos, e.reloj),
        AutenticarDispositivo(e.dispositivos, e.reloj),
        AbrirSesionEmpleado(e.empleados, e.codificadorPin, e.autorizar, e.sesionesLan, e.secretos, e.auditoria, e.reloj, e.ids),
        ValidarSesion(e.sesionesLan, e.empleados, e.reloj),
        CerrarSesionEmpleado(e.sesionesLan),
        ConsultarEmpleados(e.empleados),
        e.empleados,
        CasosComanda(e.catalogo, e.cuentas, e.abrirMesa, e.enviarDesdeComandera, CartaActual(e.catalogo, e.calendario, e.agotados, e.reloj, e.zona)),
    )

    private val paco = runBlocking { e.personal.alta("Paco", "1234", "1234") }

    private fun prueba(bloque: suspend ApplicationTestBuilder.(token: String, sesion: String) -> Unit) = testApplication {
        application { moduloLan(casos) }
        e.dispositivos.insertar(Dispositivo("dev-1", "xiaomi", paco, Ejemplos.T0), sha256("token-1"))
        val s = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer token-1")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"$paco","pin":"1234"}""")
        }
        val sesion = JSON_LAN.decodeFromString(SesionDto.serializer(), s.bodyAsText()).token
        bloque("token-1", sesion)
    }

    private fun io.ktor.client.request.HttpRequestBuilder.credenciales(token: String, sesion: String) {
        header(HttpHeaders.Authorization, "Bearer $token")
        header(CABECERA_SESION, sesion)
    }

    @Test
    fun `sin sesión, 401`() = prueba { token, _ ->
        val r = client.get("/lan/v1/sala") { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.Unauthorized, r.status)
        assertEquals("sesion", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }

    @Test
    fun `la sala trae zonas, mesas y cuentas abiertas`() = prueba { token, sesion ->
        e.abrirMesa(Ejemplos.I1.id, 2)
        val r = client.get("/lan/v1/sala") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.OK, r.status)
        val sala = JSON_LAN.decodeFromString(SalaDto.serializer(), r.bodyAsText())
        assertTrue(sala.mesas.any { it.id == Ejemplos.I1.id })
        assertEquals(listOf(Ejemplos.I1.id), sala.abiertas.map { it.mesaId })
    }

    @Test
    fun `la carta lleva ETag y responde 304 si no ha cambiado`() = prueba { token, sesion ->
        val r = client.get("/lan/v1/carta") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.OK, r.status)
        val etag = r.headers[HttpHeaders.ETag]!!
        val otra = client.get("/lan/v1/carta") {
            credenciales(token, sesion)
            header(HttpHeaders.IfNoneMatch, etag)
        }
        assertEquals(HttpStatusCode.NotModified, otra.status)
    }

    @Test
    fun `abrir mesa la abre a nombre del camarero; si ya está abierta, 409 con su cuenta`() = prueba { token, sesion ->
        val r = client.post("/lan/v1/mesas/${Ejemplos.I1.id}/abrir") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{"comensales":4}""")
        }
        assertEquals(HttpStatusCode.OK, r.status)
        val c = JSON_LAN.decodeFromString(CuentaDto.serializer(), r.bodyAsText())
        assertEquals(paco, c.empleadoId)
        assertEquals("dev-1", c.dispositivoId)
        val otra = client.post("/lan/v1/mesas/${Ejemplos.I1.id}/abrir") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{}""")
        }
        assertEquals(HttpStatusCode.Conflict, otra.status)
        val err = JSON_LAN.decodeFromString(ErrorDto.serializer(), otra.bodyAsText())
        assertEquals("mesa_ocupada", err.error)
        assertEquals(c.id, err.cuentaId)
    }

    @Test
    fun `enviar añade y envía; repetirlo no duplica`() = prueba { token, sesion ->
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val cuerpo = """{"lineas":[{"id":"l-1","productoId":"${Ejemplos.CANA.id}","formatoId":"fmt-cana","cantidad":2}]}"""
        val r = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(cuerpo)
        }
        assertEquals(HttpStatusCode.OK, r.status)
        val enviada = JSON_LAN.decodeFromString(CuentaDto.serializer(), r.bodyAsText())
        assertEquals(listOf("l-1"), enviada.lineas.map { it.id })
        assertTrue(enviada.lineas.none { it.estado == "PENDIENTE" })
        val otra = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(cuerpo)
        }
        assertEquals(1, JSON_LAN.decodeFromString(CuentaDto.serializer(), otra.bodyAsText()).lineas.size)
        val vista = client.get("/lan/v1/cuentas/${c.id}") { credenciales(token, sesion) }
        assertEquals(enviada.version, JSON_LAN.decodeFromString(CuentaDto.serializer(), vista.bodyAsText()).version)
    }

    @Test
    fun `enviar a una cuenta cerrada da 409 cuenta_cerrada`() = prueba { token, sesion ->
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (c.id to c.copy(estado = EstadoCuenta.COBRADA))
        val r = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{"lineas":[]}""")
        }
        assertEquals(HttpStatusCode.Conflict, r.status)
        assertEquals("cuenta_cerrada", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }

    @Test
    fun `un plato agotado da 409 no_disponible con la línea`() = prueba { token, sesion ->
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.agotados.marcar(Agotado("ag-1", Ejemplos.CANA.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
        val r = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{"lineas":[{"id":"l-9","productoId":"${Ejemplos.CANA.id}","formatoId":"fmt-cana","cantidad":1}]}""")
        }
        assertEquals(HttpStatusCode.Conflict, r.status)
        val err = JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText())
        assertEquals("no_disponible", err.error)
        assertEquals("l-9", err.lineaId)
    }

    @Test
    fun `enviar admite hasta 32 KiB; más, 413`() = prueba { token, sesion ->
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val linea = """{"id":"%s","productoId":"${Ejemplos.CANA.id}","formatoId":"fmt-cana","cantidad":1}"""
        val treinta = (1..30).joinToString(",") { linea.format("l-$it") }
        val ok = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{"lineas":[$treinta]}""")
        }
        assertEquals(HttpStatusCode.OK, ok.status)
        val grande = client.post("/lan/v1/cuentas/${c.id}/enviar") {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody("""{"lineas":[],"relleno":"${"x".repeat(33 * 1024)}"}""")
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, grande.status)
    }

    @Test
    fun `una cuenta que no existe da 404`() = prueba { token, sesion ->
        val r = client.get("/lan/v1/cuentas/no-existe") { credenciales(token, sesion) }
        assertEquals(HttpStatusCode.NotFound, r.status)
    }
}
```

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.RutasComandaTest' -q`
Expected: FAIL de compilación (`Unresolved reference 'CasosComanda'`).

- [ ] **Step 3: `CartaActual` y `CasosComanda`**

`M/application/pantalla/CartaActual.kt`:

```kotlin
package es.laterraza.tpv.application.pantalla

import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** La carta vigente en este momento, para la comandera (en la tablet la calcula `PuertoCuentaLocal`). */
class CartaActual @Inject constructor(
    private val catalogo: CatalogRepository,
    private val calendario: CalendarioRepository,
    private val agotados: AgotadosRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    suspend fun ahora(): CartaVigente {
        val t = reloj.ahora()
        val vigentes = agotados.observarVigentes(t).first().filter { it.vigente(t) }.map { it.productoId }.toSet()
        return cartaVigente(catalogo.observarCarta().first(), calendario.calendario().enCurso(t, zona), catalogo.puestos(), vigentes, puedeMarcar = false)
    }
}
```

`M/data/lan/CasosComanda.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.cuenta.EnviarDesdeComandera
import es.laterraza.tpv.application.pantalla.CartaActual
import javax.inject.Inject

/** Lo que necesitan las rutas de Sala y Cuenta (entrega 2). Las reglas siguen en los casos de uso. */
class CasosComanda @Inject constructor(
    val catalogo: CatalogRepository,
    val cuentas: OrderRepository,
    val abrirMesa: AbrirCuentaMesa,
    val enviar: EnviarDesdeComandera,
    val carta: CartaActual,
)
```

- [ ] **Step 4: Las rutas**

En `M/data/lan/RutasLan.kt`:

1. `CasosLan` gana, como último parámetro, `val comanda: CasosComanda,`.
2. Sustituye el bloque del tope de cuerpo y `recibir` por:

```kotlin
/** Las peticiones de la API local son diminutas; más de esto no es de una comandera. */
private const val LIMITE_CUERPO = 4 * 1024

/** «Enviar» lleva el borrador entero: una mesa grande ronda las 30 líneas (spec de la entrega 2, §4). */
const val LIMITE_CUERPO_ENVIO = 32 * 1024

private class CuerpoDemasiadoGrande : Exception("La petición es demasiado grande")

/**
 * Lee el cuerpo con tope antes de deserializar (también si llega troceado, sin
 * `Content-Length`): `POST /pair` no lleva token y no puede llenar la memoria de la caja.
 */
private suspend inline fun <reified T> ApplicationCall.recibir(limite: Int = LIMITE_CUERPO): T {
    val bytes = receiveChannel().readRemaining(limite + 1L).readByteArray()
    if (bytes.size > limite) throw CuerpoDemasiadoGrande()
    return JSON_LAN.decodeFromString<T>(bytes.decodeToString())
}
```

3. `respuestaDe` devuelve también los campos opcionales. Sustitúyela por:

```kotlin
private data class Respuesta(val codigo: HttpStatusCode, val dto: ErrorDto)

private fun respuestaDe(e: Throwable): Respuesta {
    fun r(codigo: HttpStatusCode, error: String, mensaje: String, lineaId: String? = null) = Respuesta(codigo, ErrorDto(error, mensaje, lineaId = lineaId))
    return when (e) {
        is ErrorLan.DispositivoRevocado -> r(HttpStatusCode.Unauthorized, "revocado", e.message.orEmpty())
        is ErrorLan.SesionCaducada -> r(HttpStatusCode.Unauthorized, "sesion", e.message.orEmpty())
        is ErrorLan.CodigoCaducado -> r(HttpStatusCode.Gone, "caducado", e.message.orEmpty())
        is ErrorCuenta.PinBloqueado -> r(BLOQUEADO, "bloqueado", e.message.orEmpty())
        is ErrorCuenta.PinIncorrecto -> r(HttpStatusCode.Forbidden, "pin", e.message.orEmpty())
        is ErrorCuenta.NoEncontrado -> r(HttpStatusCode.NotFound, "no_encontrado", e.message.orEmpty())
        is ErrorCuenta.DatosNoValidos -> r(HttpStatusCode.BadRequest, "datos", e.errores.joinToString(". ") { it.texto })
        is ErrorCuenta.CuentaCerrada -> r(HttpStatusCode.Conflict, "cuenta_cerrada", e.message.orEmpty())
        is ErrorCuenta.LineaNoDisponible -> r(HttpStatusCode.Conflict, "no_disponible", e.message.orEmpty(), lineaId = e.lineaId)
        is ErrorCuenta -> r(HttpStatusCode.Conflict, "conflicto", e.message.orEmpty())
        is CuerpoDemasiadoGrande -> r(HttpStatusCode.PayloadTooLarge, "peticion", "Petición demasiado grande")
        is BadRequestException, is ContentTransformationException, is SerializationException ->
            r(HttpStatusCode.BadRequest, "peticion", "Petición no válida")
        else -> r(HttpStatusCode.InternalServerError, "interno", "Error en la caja: inténtalo de nuevo")
    }
}
```

y en `StatusPages`:

```kotlin
        exception<Throwable> { call, causa ->
            if (causa is CancellationException) throw causa
            val r = respuestaDe(causa)
            if (r.codigo == HttpStatusCode.InternalServerError) call.application.log.error("Error en la API local", causa)
            call.respond(r.codigo, r.dto)
        }
```

4. Un ayudante para las rutas con sesión, junto a `dispositivo(...)`:

```kotlin
/** Móvil emparejado y empleado con sesión: el actor de lo que se haga es ese empleado en ese móvil. */
private suspend fun ApplicationCall.actor(casos: CasosLan): Actor {
    val d = dispositivo(casos)
    val s = casos.validarSesion(d, request.headers[CABECERA_SESION])
    return Actor(s.empleadoId, d.id)
}
```

5. Dentro de `route("/lan/v1") { ... }`, tras `get("/me")`, las rutas nuevas:

```kotlin
            get("/sala") {
                call.actor(casos)
                val c = casos.comanda
                call.respond(c.catalogo.observarSala().first().aDto(c.cuentas.abiertas(), c.catalogo.pases()))
            }
            get("/carta") {
                call.actor(casos)
                val texto = JSON_LAN.encodeToString(CartaVigenteDto.serializer(), casos.comanda.carta.ahora().aDto())
                val etag = "\"" + sha256(texto).take(16) + "\""
                if (call.request.headers[HttpHeaders.IfNoneMatch] == etag) {
                    call.respond(HttpStatusCode.NotModified)
                } else {
                    call.response.header(HttpHeaders.ETag, etag)
                    call.respondText(texto, ContentType.Application.Json)
                }
            }
            post("/mesas/{id}/abrir") {
                val actor = call.actor(casos)
                val mesaId = call.parameters["id"].orEmpty()
                val p = call.recibir<AbrirMesaDto>()
                try {
                    call.respond(casos.comanda.abrirMesa(mesaId, p.comensales, por = actor).aDto())
                } catch (e: ErrorCuenta.MesaOcupada) {
                    // El móvil entra en la cuenta que ya existe (spec de la entrega 2, §4).
                    val abierta = casos.comanda.cuentas.abiertaDeMesa(mesaId)?.id
                    call.respond(HttpStatusCode.Conflict, ErrorDto("mesa_ocupada", e.message.orEmpty(), cuentaId = abierta))
                }
            }
            get("/cuentas/{id}") {
                call.actor(casos)
                val id = call.parameters["id"].orEmpty()
                val c = casos.comanda.cuentas.cuenta(id) ?: throw ErrorCuenta.NoEncontrado("la cuenta $id")
                call.respond(c.aDto())
            }
            post("/cuentas/{id}/enviar") {
                val actor = call.actor(casos)
                val p = call.recibir<EnviarDto>(LIMITE_CUERPO_ENVIO)
                val c = casos.comanda.enviar(call.parameters["id"].orEmpty(), p.lineas.map { it.aDominio() }, actor)
                call.respond(c.aDto())
            }
```

Imports nuevos: `es.laterraza.tpv.application.lan.sha256`, `es.laterraza.tpv.domain.cuenta.Actor`, `io.ktor.http.ContentType`, `io.ktor.server.response.header`, `io.ktor.server.response.respondText`, `kotlinx.coroutines.flow.first`. Cambia el KDoc de `moduloLan` a «La API local (spec de la fase 3 §6.4 y de la entrega 2 §4)».

Ojo: la ruta `/cuentas/{id}/enviar` con `{"lineas":[],"relleno":"..."}` de 33 KiB debe dar 413 antes de deserializar: por eso el `recibir` va con el tope antes de leer el JSON.

- [ ] **Step 5: El resto de pruebas construyen `CasosLan` con el parámetro nuevo**

En `T/data/lan/RutasLanTest.kt`, `T/data/lan/cliente/ClienteLanTest.kt` y `T/data/lan/ServidorTlsTest.kt` (la función `casosVacios()` o como se llame), añade como último argumento de `CasosLan(...)`:

```kotlin
        CasosComanda(e.catalogo, e.cuentas, e.abrirMesa, e.enviarDesdeComandera, CartaActual(e.catalogo, e.calendario, e.agotados, e.reloj, e.zona)),
```

(con los imports). Si `ServidorTlsTest` no tiene `Escenario`, créalo ahí igual que en las otras.

- [ ] **Step 6: Ver que pasan y commit**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.*' -q` → PASS. Batería completa con `:app:assembleRelease` → PASS.

```bash
git add $M/application/pantalla/CartaActual.kt $M/data/lan $T/data/lan
git commit -m "Core: rutas de sala, carta, abrir mesa, cuenta y enviar para la comandera

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: El cliente de la comandera habla con las rutas nuevas

**Files:**
- Modify: `M/data/lan/cliente/ErrorComandera.kt`
- Modify: `M/data/lan/cliente/ClienteLan.kt`
- Modify: `M/data/lan/cliente/ServicioComandera.kt`
- Test: `T/data/lan/cliente/ClienteComandaTest.kt`

**Interfaces:**
- Consumes: rutas y DTOs (tareas 4 y 5), `SesionDto`.
- Produces:
  - `TipoErrorComandera` gana `MESA_OCUPADA`, `CUENTA_CERRADA`, `NO_DISPONIBLE`
  - `class ErrorComandera(val tipo: TipoErrorComandera, mensaje: String, val ref: String? = null)` — `ref` = `cuentaId` (mesa ocupada) o `lineaId` (no disponible)
  - `ClienteLan`: `sala(token, sesion): SalaDto`, `carta(token, sesion, etag: String?): CartaRespuesta`, `abrirMesa(token, sesion, mesaId, comensales): CuentaDto`, `cuenta(token, sesion, id): CuentaDto`, `enviar(token, sesion, id, lineas: List<LineaBorradorDto>): CuentaDto`
  - `data class CartaRespuesta(val etag: String?, val carta: CartaVigenteDto?)` — `carta` null si el Core respondió 304
  - `ServicioComandera` gana: `suspend fun sala(s: SesionDto): SalaDto`, `suspend fun carta(s: SesionDto, etag: String?): CartaRespuesta`, `suspend fun abrirMesa(s: SesionDto, mesaId: String, comensales: Int?): CuentaDto`, `suspend fun cuenta(s: SesionDto, id: String): CuentaDto`, `suspend fun enviar(s: SesionDto, id: String, lineas: List<LineaBorradorDto>): CuentaDto`, `fun dispositivoId(): String?`

- [ ] **Step 1: Escribir la prueba que falla**

`T/data/lan/cliente/ClienteComandaTest.kt` monta el servidor TLS real como `ClienteLanTest` (copia su `@Before`/`@After`, el `Escenario`, el certificado temporal, `servidor.arrancar(puerto) { moduloLan(casos) }` y la `huella`), con `CasosLan(..., CasosComanda(...))` como en la tarea 5, y un móvil `dev-1` con token `token-1` y el empleado Paco con PIN 1234. Pruebas:

```kotlin
    @Test
    fun `sala, carta con ETag, abrir mesa, enviar y leer la cuenta`() = runBlocking {
        cliente().use { c ->
            val s = c.abrirSesion("token-1", paco, "1234")
            val sala = c.sala("token-1", s.token)
            assertTrue(sala.mesas.isNotEmpty())
            val carta = c.carta("token-1", s.token, null)
            assertNotNull(carta.carta)
            assertNull(c.carta("token-1", s.token, carta.etag).carta)
            val cuenta = c.abrirMesa("token-1", s.token, Ejemplos.I1.id, 2)
            val enviada = c.enviar("token-1", s.token, cuenta.id, listOf(LineaBorradorDto("l-1", Ejemplos.CANA.id, "fmt-cana", 1)))
            assertEquals(listOf("l-1"), enviada.lineas.map { it.id })
            assertEquals(enviada.version, c.cuenta("token-1", s.token, cuenta.id).version)
        }
    }

    @Test
    fun `mesa ocupada trae la cuenta; plato agotado trae la línea; cuenta cerrada se distingue`() = runBlocking {
        cliente().use { c ->
            val s = c.abrirSesion("token-1", paco, "1234")
            val cuenta = c.abrirMesa("token-1", s.token, Ejemplos.I1.id, 2)
            val ocupada = runCatching { c.abrirMesa("token-1", s.token, Ejemplos.I1.id, null) }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.MESA_OCUPADA, ocupada.tipo)
            assertEquals(cuenta.id, ocupada.ref)

            e.agotados.marcar(Agotado("ag-1", Ejemplos.CANA.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
            val agotado = runCatching {
                c.enviar("token-1", s.token, cuenta.id, listOf(LineaBorradorDto("l-9", Ejemplos.CANA.id, "fmt-cana", 1)))
            }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.NO_DISPONIBLE, agotado.tipo)
            assertEquals("l-9", agotado.ref)

            e.cuentas.cuentas.value = e.cuentas.cuentas.value + (cuenta.id to e.cuenta(cuenta.id).copy(estado = EstadoCuenta.COBRADA))
            val cerrada = runCatching { c.enviar("token-1", s.token, cuenta.id, emptyList()) }.exceptionOrNull() as ErrorComandera
            assertEquals(TipoErrorComandera.CUENTA_CERRADA, cerrada.tipo)
            assertEquals("Esta mesa ya se ha cobrado o anulado", cerrada.message)
        }
    }
```

(`cliente()` igual que en `ClienteLanTest`; `paco` = `e.personal.alta("Paco", "1234", "1234")` hecho en `@Before`; `e.sesion.abrir()` antes del alta.)

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.cliente.ClienteComandaTest' -q` → FAIL de compilación.

- [ ] **Step 3: Errores**

`M/data/lan/cliente/ErrorComandera.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

/** Lo que puede salir mal hablando con el Core. El mensaje es el que ve el camarero. */
enum class TipoErrorComandera { SIN_CONEXION, CAJA_DISTINTA, REVOCADO, SESION, RECHAZO, MESA_OCUPADA, CUENTA_CERRADA, NO_DISPONIBLE }

/** [ref] es el id de la cuenta abierta (`MESA_OCUPADA`) o de la línea rechazada (`NO_DISPONIBLE`). */
class ErrorComandera(val tipo: TipoErrorComandera, mensaje: String, val ref: String? = null) : Exception(mensaje)
```

- [ ] **Step 4: `ClienteLan`**

En `llamar`, el reparto de códigos pasa a:

```kotlin
            val err = runCatching { JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()) }.getOrNull()
            val tipo = when (err?.error) {
                "revocado" -> TipoErrorComandera.REVOCADO
                "sesion" -> TipoErrorComandera.SESION
                "mesa_ocupada" -> TipoErrorComandera.MESA_OCUPADA
                "cuenta_cerrada" -> TipoErrorComandera.CUENTA_CERRADA
                "no_disponible" -> TipoErrorComandera.NO_DISPONIBLE
                else -> TipoErrorComandera.RECHAZO // incluye 413 y los códigos que no conocemos
            }
            throw ErrorComandera(tipo, err?.mensaje ?: "Error en la caja (${r.status.value})", err?.cuentaId ?: err?.lineaId)
```

Y al final de la clase, antes de `close()`:

```kotlin
    private fun HttpRequestBuilder.credenciales(token: String, sesion: String) {
        dispositivo(token)
        header(CABECERA_SESION, sesion)
    }

    suspend fun sala(token: String, sesion: String): SalaDto =
        llamar({ http.get(url("/sala")) { credenciales(token, sesion) } }) { it.body() }

    /** Con [etag] de la última carta: si no ha cambiado, el Core responde 304 y [CartaRespuesta.carta] es null. */
    suspend fun carta(token: String, sesion: String, etag: String?): CartaRespuesta = llamar({
        http.get(url("/carta")) {
            credenciales(token, sesion)
            if (etag != null) header(HttpHeaders.IfNoneMatch, etag)
        }
    }) { r -> CartaRespuesta(r.headers[HttpHeaders.ETag] ?: etag, if (r.status == HttpStatusCode.NotModified) null else r.body()) }

    suspend fun abrirMesa(token: String, sesion: String, mesaId: String, comensales: Int?): CuentaDto = llamar({
        http.post(url("/mesas/$mesaId/abrir")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(AbrirMesaDto(comensales))
        }
    }) { it.body() }

    suspend fun cuenta(token: String, sesion: String, id: String): CuentaDto =
        llamar({ http.get(url("/cuentas/$id")) { credenciales(token, sesion) } }) { it.body() }

    suspend fun enviar(token: String, sesion: String, id: String, lineas: List<LineaBorradorDto>): CuentaDto = llamar({
        http.post(url("/cuentas/$id/enviar")) {
            credenciales(token, sesion)
            contentType(ContentType.Application.Json)
            setBody(EnviarDto(lineas))
        }
    }) { it.body() }
```

Ojo: `isSuccess()` es falso para 304. Cambia la primera línea útil de `llamar` a `if (r.status.isSuccess() || r.status == HttpStatusCode.NotModified) return convertir(r)`.

Y fuera de la clase:

```kotlin
/** La carta y su `ETag`; [carta] null = no ha cambiado desde [etag]. */
data class CartaRespuesta(val etag: String?, val carta: CartaVigenteDto?)
```

Imports: `AbrirMesaDto`, `CartaVigenteDto`, `CuentaDto`, `EnviarDto`, `LineaBorradorDto`, `SalaDto`, `io.ktor.http.HttpStatusCode`.

- [ ] **Step 5: `ServicioComandera`**

En la interfaz, añade:

```kotlin
    /** El id de este móvil en la caja, o null si no está emparejado. Lee el almacén: E/S. */
    fun dispositivoId(): String?
    suspend fun sala(s: SesionDto): SalaDto
    suspend fun carta(s: SesionDto, etag: String?): CartaRespuesta
    suspend fun abrirMesa(s: SesionDto, mesaId: String, comensales: Int?): CuentaDto
    suspend fun cuenta(s: SesionDto, id: String): CuentaDto
    suspend fun enviar(s: SesionDto, id: String, lineas: List<LineaBorradorDto>): CuentaDto
```

y en `ServicioComanderaLan`:

```kotlin
    override fun dispositivoId(): String? = almacen.leer()?.dispositivoId

    override suspend fun sala(s: SesionDto): SalaDto = datosIO().let { clienteDe(it).sala(it.token, s.token) }

    override suspend fun carta(s: SesionDto, etag: String?): CartaRespuesta = datosIO().let { clienteDe(it).carta(it.token, s.token, etag) }

    override suspend fun abrirMesa(s: SesionDto, mesaId: String, comensales: Int?): CuentaDto =
        datosIO().let { clienteDe(it).abrirMesa(it.token, s.token, mesaId, comensales) }

    override suspend fun cuenta(s: SesionDto, id: String): CuentaDto = datosIO().let { clienteDe(it).cuenta(it.token, s.token, id) }

    override suspend fun enviar(s: SesionDto, id: String, lineas: List<LineaBorradorDto>): CuentaDto =
        datosIO().let { clienteDe(it).enviar(it.token, s.token, id, lineas) }
```

Cualquier `FakeServicioComandera` de las pruebas (`T/ui/comandera/ComanderaViewModelTest.kt`) debe implementar los métodos nuevos: añádelos con `TODO("no se usa en esta prueba")` salvo `dispositivoId()` (`"dev-1"`).

- [ ] **Step 6: Ver que pasan y commit**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.cliente.*' --tests 'es.laterraza.tpv.ui.comandera.*' -q` → PASS. Batería completa con `:app:assembleRelease` → PASS.

```bash
git add $M/data/lan/cliente $T/data/lan/cliente $T/ui/comandera
git commit -m "Comandera: el cliente pide sala, carta y cuentas, abre mesas y envía

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: El borrador cifrado en el móvil

**Files:**
- Create: `M/data/lan/cliente/AlmacenBorradores.kt`
- Test: `T/data/lan/cliente/AlmacenBorradoresTest.kt`

**Interfaces:**
- Consumes: `Cifrador` (`M/data/gestion/Cifrador.kt`: `cifrar(ByteArray): ByteArray`, `descifrar(ByteArray): ByteArray`), `JSON_LAN`.
- Produces:
  - `@Serializable data class LineaGuardada(val id: String, val productoId: String, val formatoId: String, val cantidad: Int, val nota: String? = null, val ts: Long)`
  - `@Serializable data class Borrador(val cuentaId: String, val lineas: List<LineaGuardada>, val actualizadoTs: Long)`
  - `class AlmacenBorradores(carpeta: File, cifrador: Cifrador, ahora: () -> Long)` con `fun leer(cuentaId: String): Borrador?`, `fun guardar(b: Borrador)`, `fun borrar(cuentaId: String)`, `fun borrarTodos()`
  - `const val VIDA_BORRADOR_MS = 12 * 60 * 60_000L`

- [ ] **Step 1: Escribir la prueba que falla**

`T/data/lan/cliente/AlmacenBorradoresTest.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.gestion.Cifrador
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AlmacenBorradoresTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    /** Cifrado de juguete: basta para comprobar que no se guarda en claro. */
    private val cifrador = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun descifrar(datos: ByteArray) = cifrar(datos)
    }

    private var ahora = 1_000L
    private val almacen by lazy { AlmacenBorradores(carpeta.root, cifrador) { ahora } }

    private fun borrador(id: String = "c-1") = Borrador(id, listOf(LineaGuardada("l-1", "p-cana", "fmt-cana", 2, "sin espuma", ahora)), ahora)

    @Test
    fun `guarda y lee el borrador de una cuenta`() {
        almacen.guardar(borrador())
        assertEquals(borrador(), almacen.leer("c-1"))
        assertNull(almacen.leer("c-2"))
    }

    @Test
    fun `no se guarda en claro`() {
        almacen.guardar(borrador())
        val bytes = carpeta.root.listFiles()!!.single().readBytes()
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("sin espuma"))
    }

    @Test
    fun `a las 12 horas caduca y se borra`() {
        almacen.guardar(borrador())
        ahora += VIDA_BORRADOR_MS + 1
        assertNull(almacen.leer("c-1"))
        assertEquals(0, carpeta.root.listFiles()!!.size)
    }

    @Test
    fun `borrar uno y borrar todos`() {
        almacen.guardar(borrador("c-1"))
        almacen.guardar(borrador("c-2"))
        almacen.borrar("c-1")
        assertNull(almacen.leer("c-1"))
        almacen.borrarTodos()
        assertNull(almacen.leer("c-2"))
    }

    @Test
    fun `un fichero roto se descarta`() {
        almacen.guardar(borrador())
        carpeta.root.listFiles()!!.single().writeBytes(byteArrayOf(1, 2, 3))
        assertNull(almacen.leer("c-1"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un id con caracteres raros no se usa como nombre de fichero`() {
        almacen.leer("../fuera")
    }
}
```

Si la interfaz `Cifrador` tiene otros nombres de método, adapta solo el objeto de juguete.

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.cliente.AlmacenBorradoresTest' -q` → FAIL de compilación.

- [ ] **Step 3: Implementación**

`M/data/lan/cliente/AlmacenBorradores.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.data.lan.JSON_LAN
import java.io.File
import kotlinx.serialization.Serializable

/** Pasado este tiempo desde la última línea, un borrador sin enviar se descarta (spec de la entrega 2, §5). */
const val VIDA_BORRADOR_MS = 12 * 60 * 60_000L

@Serializable data class LineaGuardada(
    val id: String,
    val productoId: String,
    val formatoId: String,
    val cantidad: Int,
    val nota: String? = null,
    val ts: Long,
)

@Serializable data class Borrador(val cuentaId: String, val lineas: List<LineaGuardada>, val actualizadoTs: Long)

/**
 * Las líneas sin enviar de cada cuenta, cifradas con el Keystore en la carpeta privada de
 * la app: sobreviven a que Android cierre la app o a un reinicio del móvil.
 * Hace E/S: no llamarlo desde el hilo principal.
 */
class AlmacenBorradores(private val carpeta: File, private val cifrador: Cifrador, private val ahora: () -> Long) {

    private fun fichero(cuentaId: String): File {
        require(cuentaId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Id de cuenta no válido" }
        return File(carpeta, "borrador-$cuentaId.bin")
    }

    @Synchronized
    fun leer(cuentaId: String): Borrador? {
        val f = fichero(cuentaId)
        if (!f.isFile) return null
        val b = try {
            JSON_LAN.decodeFromString(Borrador.serializer(), String(cifrador.descifrar(f.readBytes())))
        } catch (e: Exception) {
            // Roto o de otra clave (reinstalación): no hay forma de recuperarlo.
            f.delete()
            return null
        }
        if (ahora() - b.actualizadoTs > VIDA_BORRADOR_MS) {
            f.delete()
            return null
        }
        return b
    }

    @Synchronized
    fun guardar(b: Borrador) {
        carpeta.mkdirs()
        val f = fichero(b.cuentaId)
        val tmp = File(carpeta, f.name + ".tmp")
        tmp.writeBytes(cifrador.cifrar(JSON_LAN.encodeToString(Borrador.serializer(), b).toByteArray()))
        if (!tmp.renameTo(f)) {
            f.delete()
            check(tmp.renameTo(f)) { "No se pudo guardar el borrador" }
        }
    }

    @Synchronized
    fun borrar(cuentaId: String) {
        fichero(cuentaId).delete()
    }

    @Synchronized
    fun borrarTodos() {
        carpeta.listFiles()?.filter { it.name.startsWith("borrador-") }?.forEach { it.delete() }
    }
}
```

- [ ] **Step 4: Ver que pasan y commit**

Batería completa → PASS.

```bash
git add $M/data/lan/cliente/AlmacenBorradores.kt $T/data/lan/cliente/AlmacenBorradoresTest.kt
git commit -m "Comandera: borrador cifrado por cuenta que caduca a las 12 horas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Sala y Cuenta remotas (ports del móvil)

**Files:**
- Create: `M/data/lan/cliente/PuertosRemotos.kt`
- Test: `T/data/lan/cliente/PuertosRemotosTest.kt`

**Interfaces:**
- Consumes: `PuertoSala`, `PuertoCuenta`, `CartaVigente`, `Referencia` (tarea 1), mapeos (tarea 4), `ServicioComandera` y `ErrorComandera` (tarea 6), `AlmacenBorradores` (tarea 7), `LineaCuenta.nueva`, `ErrorCuenta`.
- Produces:
  - `class SesionRemota(val servicio: ServicioComandera, val sesion: () -> SesionDto?, val alPerder: (ErrorComandera) -> Unit)` con `suspend fun <T> llamar(bloque: suspend ServicioComandera.(SesionDto) -> T): T`
  - `class PuertoSalaRemoto(sr: SesionRemota, alcance: CoroutineScope, cadaMs: Long = 5_000) : PuertoSala`
  - `class PuertoCuentaRemoto(sr: SesionRemota, borradores: AlmacenBorradores, alcance: CoroutineScope, reloj: () -> Long, nuevoId: () -> String, io: CoroutineDispatcher, cadaMs: Long = 5_000, cartaCadaMs: Long = 60_000) : PuertoCuenta`
  - Textos: «No se ha podido enviar: el pedido sigue guardado en el móvil», «Esa línea se pidió en la caja: cámbiala allí», «Desde el móvil todavía no se puede: hazlo en la caja».

Reglas (spec de la entrega 2, §3–§5 y §9):
- La sala se pide cada `cadaMs` mientras alguien la observa (`shareIn` con `WhileSubscribed`); un fallo de red se ignora (la banda la pone `ComanderaViewModel`).
- La cuenta: cada `cadaMs` `GET /cuentas/{id}`, mezclada con el borrador: las líneas del borrador se añaden como `LineaCuenta` `PENDIENTE` (con la carta para el nombre y el precio, y el actor = empleado de la sesión en este móvil). La versión es la del Core: el borrador no la cambia. Cada cambio del borrador emite al instante (un `MutableStateFlow` por cuenta).
- `anadir`: si ya hay en el borrador una línea del mismo producto y formato sin nota, sube su cantidad; si no, una línea nueva con `nuevoId()`. Guarda el borrador en disco (en `io`).
- `anotar`, `cambiarCantidad`, `quitar`: solo sobre líneas del borrador; si la línea no está en el borrador → `ErrorCuenta.TransicionInvalida("Esa línea se pidió en la caja: cámbiala allí")`.
- `enviar`: manda el borrador (puede ir vacío si solo hay pendientes de la caja). Bien → borra el borrador y los rechazos y devuelve la cuenta del Core. `NO_DISPONIBLE` → apunta `lineaId → mensaje` en los rechazos y lanza `ErrorCuenta.TransicionInvalida(mensaje)`. `CUENTA_CERRADA` → `ErrorCuenta.CuentaCerrada`, el borrador se queda. `SIN_CONEXION` → `ErrorCuenta.TransicionInvalida("No se ha podido enviar: el pedido sigue guardado en el móvil")`. Otros → `ErrorCuenta.TransicionInvalida(mensaje)`.
- `SESION` o `REVOCADO` en cualquier llamada → `alPerder(e)` y se lanza como `ErrorCuenta.TransicionInvalida(mensaje)`.
- `abrirMesa`: `MESA_OCUPADA` con `ref` → devuelve la cuenta `ref` (`GET /cuentas/{ref}`).
- Lo que el móvil no hace todavía (marchar, servir, precuenta, anular, invitar, anular cuenta, marcar o quitar agotado, abrir barra) → `ErrorCuenta.TransicionInvalida("Desde el móvil todavía no se puede: hazlo en la caja")`.

- [ ] **Step 1: Escribir las pruebas que fallan**

`T/data/lan/cliente/PuertosRemotosTest.kt` (sin red: un `ServicioComandera` falso que guarda las cuentas en memoria):

```kotlin
package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.pantalla.cartaVigente
import es.laterraza.tpv.data.gestion.Cifrador
import es.laterraza.tpv.data.lan.CartaVigenteDto
import es.laterraza.tpv.data.lan.CuentaDto
import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.SalaDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.YoDto
import es.laterraza.tpv.data.lan.aDominio
import es.laterraza.tpv.data.lan.aDto
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.lan.DatosQr
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.backgroundScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class PuertosRemotosTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val e = Escenario()
    private val paco = Actor("emp-paco", "dev-1")
    private val sesion = SesionDto("tok-s", "emp-paco", "Paco", Long.MAX_VALUE)
    private var perdida: ErrorComandera? = null

    /** El Core simulado: usa los casos de uso del Escenario y el mismo mapeo que la red. */
    private inner class CoreFalso : ServicioComandera {
        var fallo: ErrorComandera? = null
        val envios = mutableListOf<List<LineaBorradorDto>>()
        override fun emparejada() = true
        override fun dispositivoId() = "dev-1"
        override suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String) = TODO()
        override suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String) = TODO()
        override suspend fun empleados(): EmpleadosDto = TODO()
        override suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto = TODO()
        override suspend fun cerrarSesion(sesion: SesionDto) = Unit
        override suspend fun comprobar(sesion: SesionDto): YoDto = TODO()
        override fun olvidar() = Unit
        override suspend fun sala(s: SesionDto): SalaDto {
            fallo?.let { throw it }
            return e.catalogo.observarSala().first().aDto(e.cuentas.abiertas(), e.catalogo.pases())
        }
        override suspend fun carta(s: SesionDto, etag: String?): CartaRespuesta {
            val v = cartaVigente(e.catalogo.observarCarta().first(), Franja.FUERA_DE_SERVICIO.copy(conCocina = true), e.catalogo.puestos(), emptySet(), false)
            return CartaRespuesta("e1", v.aDto())
        }
        override suspend fun abrirMesa(s: SesionDto, mesaId: String, comensales: Int?): CuentaDto = try {
            e.abrirMesa(mesaId, comensales, por = paco).aDto()
        } catch (x: ErrorCuenta.MesaOcupada) {
            throw ErrorComandera(TipoErrorComandera.MESA_OCUPADA, x.message.orEmpty(), e.cuentas.abiertaDeMesa(mesaId)!!.id)
        }
        override suspend fun cuenta(s: SesionDto, id: String): CuentaDto {
            fallo?.let { throw it }
            return e.cuenta(id).aDto()
        }
        override suspend fun enviar(s: SesionDto, id: String, lineas: List<LineaBorradorDto>): CuentaDto {
            fallo?.let { throw it }
            envios += lineas
            return try {
                e.enviarDesdeComandera(id, lineas.map { it.aDominio() }, paco).aDto()
            } catch (x: ErrorCuenta.LineaNoDisponible) {
                throw ErrorComandera(TipoErrorComandera.NO_DISPONIBLE, x.message.orEmpty(), x.lineaId)
            }
        }
    }

    private val core = CoreFalso()
    private val cifrador = object : Cifrador {
        override fun cifrar(datos: ByteArray) = datos
        override fun descifrar(datos: ByteArray) = datos
    }
    private val borradores by lazy { AlmacenBorradores(carpeta.root, cifrador) { e.reloj.ts } }
    private var n = 0

    private fun kotlinx.coroutines.test.TestScope.puertoCuenta() = PuertoCuentaRemoto(
        SesionRemota(core, { sesion }) { perdida = it }, borradores, backgroundScope,
        { e.reloj.ts }, { "b-${++n}" }, UnconfinedTestDispatcher(testScheduler),
    )

    @Test
    fun `añadir va al borrador, se ve como sin enviar y se guarda en disco`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val vista = p.observarCuenta(c.id).first { it != null }!!
        val con = p.anadir(vista, Ejemplos.CANA.id, "fmt-cana", 1)
        val otra = p.anadir(con, Ejemplos.CANA.id, "fmt-cana", 1)
        val l = otra.lineas.single()
        assertEquals(2, l.cantidad)
        assertEquals(EstadoLinea.PENDIENTE, l.estado)
        assertEquals(c.version, otra.version)
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)
        assertTrue("la caja no sabe nada aún", e.cuenta(c.id).lineas.isEmpty())
    }

    @Test
    fun `enviar manda el borrador con sus UUID y lo borra`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val con = p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 2)
        val enviada = p.enviar(con)
        assertEquals(listOf("b-1"), core.envios.single().map { it.id })
        assertTrue(enviada.lineas.none { it.estado == EstadoLinea.PENDIENTE })
        assertEquals(null, borradores.leer(c.id))
    }

    @Test
    fun `sin conexión al enviar el borrador se queda`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val con = p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        core.fallo = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        try {
            p.enviar(con)
            fail()
        } catch (x: ErrorCuenta.TransicionInvalida) {
            assertEquals("No se ha podido enviar: el pedido sigue guardado en el móvil", x.message)
        }
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)
    }

    @Test
    fun `un plato no disponible queda marcado y no se envía nada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.agotados.marcar(es.laterraza.tpv.domain.carta.Agotado("ag-1", Ejemplos.CANA.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
        val p = puertoCuenta()
        val con = p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        runCatching { p.enviar(con) }
        assertEquals(setOf("b-1"), p.observarRechazos().first().keys)
        assertEquals(1, borradores.leer(c.id)!!.lineas.size)
    }

    @Test
    fun `quitar y cambiar cantidad solo valen para el borrador`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val enCaja = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val p = puertoCuenta()
        val vista = p.observarCuenta(c.id).first { it != null && it.lineas.isNotEmpty() }!!
        try {
            p.quitar(vista, enCaja.lineas.single().id)
            fail()
        } catch (x: ErrorCuenta.TransicionInvalida) {
            assertEquals("Esa línea se pidió en la caja: cámbiala allí", x.message)
        }
        val con = p.anadir(vista, Ejemplos.SECRETO.id, "fmt-secreto-racion", 1)
        val mia = con.lineas.last()
        val mas = p.cambiarCantidad(con, mia.id, 3)
        assertEquals(3, mas.lineas.last().cantidad)
        val sin = p.quitar(mas, mia.id)
        assertEquals(1, sin.lineas.size)
    }

    @Test
    fun `sesión caducada avisa para volver a quién eres`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val p = puertoCuenta()
        val con = p.anadir(p.observarCuenta(c.id).first { it != null }!!, Ejemplos.CANA.id, "fmt-cana", 1)
        core.fallo = ErrorComandera(TipoErrorComandera.SESION, "La sesión ha caducado")
        runCatching { p.enviar(con) }
        assertEquals(TipoErrorComandera.SESION, perdida?.tipo)
        assertEquals("el borrador no se pierde", 1, borradores.leer(c.id)!!.lineas.size)
    }

    @Test
    fun `abrir una mesa ya abierta entra en su cuenta`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val sala = PuertoSalaRemoto(SesionRemota(core, { sesion }) { perdida = it }, backgroundScope)
        assertEquals(c.id, sala.abrirMesa(Ejemplos.I1.id, null).id)
    }

    @Test
    fun `la sala trae las cuentas abiertas`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val sala = PuertoSalaRemoto(SesionRemota(core, { sesion }) { perdida = it }, backgroundScope)
        assertEquals(listOf(c.id), sala.observarAbiertas().first { it.isNotEmpty() }.map { it.id })
    }
}
```

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.cliente.PuertosRemotosTest' -q` → FAIL de compilación.

- [ ] **Step 3: Implementación**

`M/data/lan/cliente/PuertosRemotos.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.pantalla.CartaVigente
import es.laterraza.tpv.application.pantalla.PuertoCuenta
import es.laterraza.tpv.application.pantalla.PuertoSala
import es.laterraza.tpv.application.pantalla.Referencia
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.SalaDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.aDominio
import es.laterraza.tpv.data.lan.cuentas
import es.laterraza.tpv.data.lan.pasesPorId
import es.laterraza.tpv.data.lan.plano
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext

private const val NO_EN_MOVIL = "Desde el móvil todavía no se puede: hazlo en la caja"
private const val DE_LA_CAJA = "Esa línea se pidió en la caja: cámbiala allí"
private const val SIN_ENVIAR = "No se ha podido enviar: el pedido sigue guardado en el móvil"

/**
 * La sesión del camarero en la caja. Una sesión caducada o un móvil revocado se avisan con
 * [alPerder] (los recoge `ComanderaViewModel`) y llegan a la pantalla como un `ErrorCuenta`.
 */
class SesionRemota(val servicio: ServicioComandera, val sesion: () -> SesionDto?, val alPerder: (ErrorComandera) -> Unit) {

    suspend fun <T> llamar(bloque: suspend ServicioComandera.(SesionDto) -> T): T {
        val s = sesion() ?: throw ErrorCuenta.TransicionInvalida("Vuelve a entrar con tu PIN")
        return try {
            servicio.bloque(s)
        } catch (e: ErrorComandera) {
            if (e.tipo == TipoErrorComandera.SESION || e.tipo == TipoErrorComandera.REVOCADO) alPerder(e)
            throw e
        }
    }

    /** El actor de lo que se anota en el móvil: el camarero de la sesión en este móvil. */
    fun actor(): Actor = Actor(sesion()?.empleadoId.orEmpty(), servicio.dispositivoId().orEmpty())
}

/** Repite [pedir] cada [cadaMs] mientras alguien escucha; un fallo de red se salta (la banda la pone la comandera). */
private fun <T> sondeo(cadaMs: Long, pedir: suspend () -> T): Flow<T> = flow {
    while (true) {
        try {
            emit(pedir())
        } catch (e: ErrorComandera) {
            // Nada: se reintenta en el siguiente ciclo.
        } catch (e: ErrorCuenta) {
            // Sin sesión todavía: lo mismo.
        }
        delay(cadaMs)
    }
}

class PuertoSalaRemoto(private val sr: SesionRemota, alcance: CoroutineScope, cadaMs: Long = 5_000) : PuertoSala {

    private val sala: Flow<SalaDto> = sondeo(cadaMs) { sr.llamar { sala(it) } }
        .shareIn(alcance, SharingStarted.WhileSubscribed(0), replay = 1)

    override fun observarSala(): Flow<PlanoSala> = sala.map { it.plano() }
    override fun observarAbiertas(): Flow<List<Cuenta>> = sala.map { it.cuentas() }
    override fun observarPases(): Flow<Map<String, Pase>> = sala.map { it.pasesPorId() }

    override suspend fun abrirMesa(mesaId: String, comensales: Int?): Cuenta = try {
        sr.llamar { abrirMesa(it, mesaId, comensales) }.aDominio()
    } catch (e: ErrorComandera) {
        val otra = e.ref
        if (e.tipo == TipoErrorComandera.MESA_OCUPADA && otra != null) sr.llamar { cuenta(it, otra) }.aDominio()
        else throw ErrorCuenta.TransicionInvalida(e.message.orEmpty())
    }

    override suspend fun abrirBarra(nombre: String): Cuenta = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
}

@OptIn(ExperimentalCoroutinesApi::class)
class PuertoCuentaRemoto(
    private val sr: SesionRemota,
    private val borradores: es.laterraza.tpv.data.lan.cliente.AlmacenBorradores,
    private val alcance: CoroutineScope,
    private val reloj: () -> Long,
    private val nuevoId: () -> String,
    private val io: CoroutineDispatcher,
    private val cadaMs: Long = 5_000,
    cartaCadaMs: Long = 60_000,
) : PuertoCuenta {

    private var etag: String? = null
    private var ultimaCarta: CartaVigente? = null

    private val carta: Flow<CartaVigente> = sondeo(cartaCadaMs) {
        val r = sr.llamar { carta(it, etag) }
        etag = r.etag
        r.carta?.aDominio()?.also { ultimaCarta = it } ?: ultimaCarta ?: CartaVigente.VACIA
    }.shareIn(alcance, SharingStarted.WhileSubscribed(0), replay = 1)

    /** El borrador de cada cuenta en memoria; cada cambio se guarda en disco y emite al instante. */
    private val enMemoria = HashMap<String, MutableStateFlow<Borrador>>()

    private val _rechazos = MutableStateFlow<Map<String, String>>(emptyMap())

    private suspend fun borrador(cuentaId: String): MutableStateFlow<Borrador> = synchronized(enMemoria) { enMemoria[cuentaId] }
        ?: withContext(io) { borradores.leer(cuentaId) }.let { leido ->
            synchronized(enMemoria) {
                enMemoria.getOrPut(cuentaId) { MutableStateFlow(leido ?: Borrador(cuentaId, emptyList(), reloj())) }
            }
        }

    private suspend fun guardar(b: Borrador) {
        borrador(b.cuentaId).value = b
        withContext(io) { if (b.lineas.isEmpty()) borradores.borrar(b.cuentaId) else borradores.guardar(b) }
    }

    /** La cuenta del Core más las líneas del borrador como pendientes. La versión es la del Core. */
    private fun mezclar(core: Cuenta, b: Borrador, v: CartaVigente): Cuenta {
        val actor = sr.actor()
        val propias = b.lineas.mapNotNull { g ->
            if (core.lineas.any { it.id == g.id }) return@mapNotNull null
            val p = v.completa.productos.firstOrNull { it.id == g.productoId } ?: return@mapNotNull null
            val f = p.formatos.firstOrNull { it.id == g.formatoId } ?: return@mapNotNull null
            LineaCuenta.nueva(g.id, p, f, g.cantidad, g.nota, g.ts, actor, v.completa.familias.firstOrNull { it.id == p.familiaId })
        }
        return core.copy(lineas = core.lineas + propias)
    }

    override fun observarCuenta(id: String): Flow<Cuenta?> = flow {
        val b = borrador(id)
        emitAll(
            combine(sondeo(cadaMs) { sr.llamar { cuenta(it, id) }.aDominio() }, b, carta) { core, bor, v -> mezclar(core, bor, v) },
        )
    }

    override fun observarSala(): Flow<PlanoSala> = flowOf(PlanoSala(emptyList(), emptyList()))
    override fun observarCarta(): Flow<CartaVigente> = carta
    override fun observarRechazos(): Flow<Map<String, String>> = _rechazos.asStateFlow()

    override suspend fun referencia(): Referencia = Referencia(emptyList(), sr.llamar { sala(it) }.pasesPorId())

    private suspend fun cartaActual(): CartaVigente = ultimaCarta ?: carta.first()

    override suspend fun anadir(c: Cuenta, productoId: String, formatoId: String, cantidad: Int): Cuenta {
        val b = borrador(c.id).value
        val igual = b.lineas.lastOrNull { it.productoId == productoId && it.formatoId == formatoId && it.nota == null }
        val lineas = if (igual != null) {
            b.lineas.map { if (it.id == igual.id) it.copy(cantidad = (it.cantidad + cantidad).coerceAtMost(99)) else it }
        } else {
            b.lineas + LineaGuardada(nuevoId(), productoId, formatoId, cantidad, null, reloj())
        }
        return cambiarBorrador(c, b.copy(lineas = lineas, actualizadoTs = reloj()))
    }

    /** Quita de [c] las líneas del borrador anterior y vuelve a mezclar con el nuevo. */
    private suspend fun cambiarBorrador(c: Cuenta, nuevo: Borrador): Cuenta {
        val viejo = borrador(c.id).value
        guardar(nuevo)
        val delCore = c.copy(lineas = c.lineas.filter { l -> viejo.lineas.none { it.id == l.id } })
        return mezclar(delCore, nuevo, cartaActual())
    }

    private suspend fun editar(c: Cuenta, lineaId: String, cambio: (LineaGuardada) -> LineaGuardada?): Cuenta {
        val b = borrador(c.id).value
        if (b.lineas.none { it.id == lineaId }) throw ErrorCuenta.TransicionInvalida(DE_LA_CAJA)
        val lineas = b.lineas.mapNotNull { if (it.id == lineaId) cambio(it) else it }
        _rechazos.value = _rechazos.value - lineaId
        return cambiarBorrador(c, b.copy(lineas = lineas, actualizadoTs = reloj()))
    }

    override suspend fun anotar(c: Cuenta, lineaId: String, nota: String?): Cuenta =
        editar(c, lineaId) { it.copy(nota = nota?.trim()?.takeIf { n -> n.isNotEmpty() }) }

    override suspend fun cambiarCantidad(c: Cuenta, lineaId: String, cantidad: Int): Cuenta {
        if (cantidad !in 1..99) throw ErrorCuenta.TransicionInvalida("La cantidad es al menos 1: para quitarla, quítala")
        return editar(c, lineaId) { it.copy(cantidad = cantidad) }
    }

    override suspend fun quitar(c: Cuenta, lineaId: String): Cuenta = editar(c, lineaId) { null }

    override suspend fun enviar(c: Cuenta): Cuenta {
        val b = borrador(c.id).value
        val lineas = b.lineas.map { LineaBorradorDto(it.id, it.productoId, it.formatoId, it.cantidad, it.nota) }
        val enviada = try {
            sr.llamar { enviar(it, c.id, lineas) }.aDominio()
        } catch (e: ErrorComandera) {
            throw when (e.tipo) {
                TipoErrorComandera.NO_DISPONIBLE -> {
                    e.ref?.let { _rechazos.value = _rechazos.value + (it to e.message.orEmpty()) }
                    ErrorCuenta.TransicionInvalida(e.message.orEmpty())
                }
                TipoErrorComandera.CUENTA_CERRADA -> ErrorCuenta.CuentaCerrada(es.laterraza.tpv.domain.cuenta.EstadoCuenta.COBRADA)
                TipoErrorComandera.SIN_CONEXION -> ErrorCuenta.TransicionInvalida(SIN_ENVIAR)
                else -> ErrorCuenta.TransicionInvalida(e.message.orEmpty())
            }
        }
        guardar(Borrador(c.id, emptyList(), reloj()))
        _rechazos.value = emptyMap()
        return enviada
    }

    override suspend fun marchar(c: Cuenta, paseId: String): Cuenta = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun servir(c: Cuenta, lineaId: String): Cuenta = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun precuenta(c: Cuenta): Cuenta = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun anularLinea(c: Cuenta, lineaId: String, motivoId: String, nota: String?, pin: String?): Cuenta =
        throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun invitar(c: Cuenta, lineaId: String, motivo: String, pin: String?): Cuenta =
        throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun anularCuenta(c: Cuenta, motivoId: String, nota: String?, pin: String?): Cuenta =
        throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun marcarAgotado(p: Producto) = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
    override suspend fun quitarAgotado(p: Producto) = throw ErrorCuenta.TransicionInvalida(NO_EN_MOVIL)
}
```

Notas para el implementador:
- Importa `kotlinx.coroutines.flow.emitAll` (lo usa `observarCuenta`) y quita los imports que sobren (`StateFlow`, `filterNotNull`).
- `PuertoSalaRemoto.abrirMesa` y `PuertoCuentaRemoto.referencia` usan `sr.llamar`, que lanza `ErrorComandera`; envuélvelos para que cualquier `ErrorComandera` salga como `ErrorCuenta.TransicionInvalida(mensaje)` (en `enviar` ya lo hace el `when`). Así `VistaModeloBase.lanzar` lo enseña como aviso y no como fallo inesperado. `SESION`/`REVOCADO` ya han avisado antes con `alPerder`.
- El tipo de `borradores` es `AlmacenBorradores` (mismo paquete): quita el nombre completo del constructor.

- [ ] **Step 4: Ver que pasan y commit**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.cliente.*' -q` → PASS. Batería completa → PASS.

```bash
git add $M/data/lan/cliente/PuertosRemotos.kt $T/data/lan/cliente/PuertosRemotosTest.kt
git commit -m "Comandera: Sala y Cuenta remotas con borrador local y envío en bloque

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 9: Sala y Cuenta en el móvil

**Files:**
- Create: `M/ui/comandera/SalaMovil.kt`
- Create: `M/ui/comandera/CuentaMovil.kt`
- Modify: `M/ui/comandera/ComanderaViewModel.kt` (`sesionPerdida`, `alOlvidar`)
- Modify: `M/ui/comandera/ComanderaPantallas.kt` (Inicio → Sala/Cuenta)
- Modify: `M/ui/core/sala/SalaPantalla.kt` (`TarjetaMesa` pasa a `internal`)
- Modify: `M/ui/core/MainActivity.kt` (`Comandera()`)
- Test: `T/ui/comandera/ComanderaViewModelTest.kt` (añadir pruebas)

**Interfaces:**
- Consumes: `SalaViewModel(puerto, extras = null)`, `zonaElegida`, `elegirZona`, `CuentaViewModel(puerto)`, `quitar`, `VistaCuenta.rechazos` (tarea 1); `DialogoComensales` (`internal`, tarea 1); `PuertoSalaRemoto`, `PuertoCuentaRemoto`, `SesionRemota` (tarea 8); `AlmacenBorradores` (tarea 7); `Cents.format()`; `minutosDesde`; `BarraSuperior`, `MostrarMensaje`, `Cargando` (`M/ui/core/Comun.kt`).
- Produces:
  - `ComanderaViewModel(..., alOlvidar: () -> Unit = {})` como **último** parámetro; `fun sesionPerdida(e: ErrorComandera)`
  - `@Composable fun ComanderaRaiz(vm: ComanderaViewModel, sala: SalaViewModel, cuenta: CuentaViewModel)`
  - `@Composable fun SalaMovil(vm: SalaViewModel, nombre: String, conectado: Boolean, alAbrirCuenta: (String) -> Unit, alCerrarSesion: () -> Unit)`
  - `@Composable fun CuentaMovil(vm: CuentaViewModel, cuentaId: String, alPedirVolver: () -> Unit)`
  - Textos: «Cerrar sesión», «Libre», «Precuenta», «sin enviar», «Enviar», «Nada pendiente», «Nota», «Quitar», «¿Volver a la sala?», «Hay %d líneas sin enviar: se quedan guardadas en el móvil.», «Volver», «Seguir aquí», «Elige el formato».

- [ ] **Step 1: Escribir las pruebas que fallan**

En `T/ui/comandera/ComanderaViewModelTest.kt`, añade (con el patrón del fichero para construir el ViewModel y llevarlo a `Inicio`):

```kotlin
    @Test
    fun `sesión caducada desde la Sala vuelve a quién eres`() = runTest {
        val vm = enInicio()   // ayudante del fichero que deja el ViewModel en PasoComandera.Inicio
        vm.sesionPerdida(ErrorComandera(TipoErrorComandera.SESION, "La sesión ha caducado"))
        assertTrue(vm.paso.value is PasoComandera.QuienEres)
        vm.cerrarSesion()     // para que runTest no se quede esperando a `vigilar`
    }

    @Test
    fun `revocado desde la Sala olvida el emparejamiento y los borradores`() = runTest {
        var olvidados = 0
        val vm = enInicio(alOlvidar = { olvidados++ })
        vm.sesionPerdida(ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja"))
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        assertEquals(1, olvidados)
    }

    @Test
    fun `una sesión perdida fuera de Inicio no hace nada`() = runTest {
        val vm = nuevo()      // el ayudante que crea el ViewModel sin entrar
        val antes = vm.paso.value
        vm.sesionPerdida(ErrorComandera(TipoErrorComandera.SESION, "x"))
        assertEquals(antes, vm.paso.value)
    }
```

Si el fichero no tiene ayudantes `enInicio`/`nuevo`, créalos con el `FakeServicio` que ya usa (que devuelva una `SesionDto` al abrir sesión y empleados al pedirlos), pasando `alOlvidar` al constructor.

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.comandera.*' -q` → FAIL de compilación (`sesionPerdida`).

- [ ] **Step 3: `ComanderaViewModel`**

Añade `private val alOlvidar: () -> Unit = {},` como último parámetro del constructor (KDoc: «Borra lo que el móvil guarda de esa caja además del emparejamiento: los borradores»). En `volverAEmparejar`, cuando `olvidar` es verdadero: `withContext(io) { servicio.olvidar(); alOlvidar() }`; y lo mismo en `emparejarDeNuevo`. Añade:

```kotlin
    /**
     * La Sala o la Cuenta remotas han visto la sesión caducada o el móvil revocado
     * (spec de la entrega 2, §9). El borrador no se toca salvo si el móvil ya no es de la caja.
     */
    fun sesionPerdida(e: ErrorComandera) {
        if (_paso.value !is PasoComandera.Inicio) return
        relanzar {
            when (e.tipo) {
                TipoErrorComandera.REVOCADO -> volverAEmparejar(e.message.orEmpty(), olvidar = true)
                else -> {
                    avisar(e.message.orEmpty())
                    cargarEmpleadosYa()
                }
            }
        }
    }
```

- [ ] **Step 4: `SalaMovil`**

En `M/ui/core/sala/SalaPantalla.kt`, `private fun TarjetaMesa` pasa a `internal fun TarjetaMesa`.

`M/ui/comandera/SalaMovil.kt`:

```kotlin
package es.laterraza.tpv.ui.comandera

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.sala.DialogoComensales
import es.laterraza.tpv.ui.core.sala.SalaViewModel
import es.laterraza.tpv.ui.core.sala.TarjetaMesa
import kotlinx.coroutines.delay

/** La Sala del camarero: solo zonas con mesas (las cuentas de barra llegan en la entrega 3). */
@Composable
fun SalaMovil(vm: SalaViewModel, nombre: String, conectado: Boolean, alAbrirCuenta: (String) -> Unit, alCerrarSesion: () -> Unit) {
    // En la Sala, atrás no hace nada (spec de la entrega 2, §8): para salir, el botón de inicio de Android.
    BackHandler(enabled = true) {}
    val estado by vm.estado.collectAsStateWithLifecycle()
    val elegida by vm.zonaElegida.collectAsStateWithLifecycle()
    val ahora by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    var pidiendo by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(nombre, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = alCerrarSesion) { Text("Cerrar sesión") }
        }
        if (!conectado) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text("Sin conexión con la caja", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        val zonas = estado.zonas.filter { it.zona.tieneMesas }
        when {
            !estado.cargada -> Cargando()
            zonas.isEmpty() -> Text("No hay mesas dadas de alta en la caja.")
            else -> {
                val actual = zonas.firstOrNull { it.zona.id == elegida } ?: zonas.first()
                ScrollableTabRow(selectedTabIndex = zonas.indexOf(actual), edgePadding = 0.dp) {
                    zonas.forEach { z ->
                        Tab(selected = z == actual, onClick = { vm.elegirZona(z.zona.id) }, text = { Text(z.zona.nombre) })
                    }
                }
                LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f)) {
                    items(actual.mesas, key = { it.mesa.id }) { m ->
                        TarjetaMesa(m, aviso = null, ahora = ahora) {
                            val c = m.cuenta
                            if (c != null) alAbrirCuenta(c.id) else pidiendo = m.mesa.id to m.mesa.nombre
                        }
                    }
                }
            }
        }
    }
    pidiendo?.let { (id, mesa) ->
        DialogoComensales(
            mesa,
            alElegir = { n ->
                pidiendo = null
                vm.abrirMesa(id, n, alAbrirCuenta)
            },
            alCancelar = { pidiendo = null },
        )
    }
}
```

`rememberSaveable` de un `Pair<String, String>` funciona en Compose (es `Serializable`). Si el compilador protesta, guarda dos `String?` por separado.

- [ ] **Step 5: `CuentaMovil`**

`M/ui/comandera/CuentaMovil.kt`:

```kotlin
package es.laterraza.tpv.ui.comandera

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.ui.core.BarraSuperior
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.cuenta.CuentaViewModel

/**
 * La Cuenta del camarero (spec de la entrega 2, §6.2): la carta a pantalla completa y una
 * barra fija con lo pendiente y «Enviar»; al tocarla sube la hoja con la cuenta entera.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CuentaMovil(vm: CuentaViewModel, cuentaId: String, alPedirVolver: () -> Unit) {
    LaunchedEffect(cuentaId) { vm.abrir(cuentaId) }
    val v by vm.estado.collectAsStateWithLifecycle()
    var familia by rememberSaveable(cuentaId) { mutableStateOf<String?>(null) }
    var formatosDe by rememberSaveable { mutableStateOf<String?>(null) }
    var hoja by rememberSaveable { mutableStateOf(false) }
    var notaDe by rememberSaveable { mutableStateOf<String?>(null) }

    val cuenta = v.cuenta
    if (!v.cargada || v.cuentaId != cuentaId) return Cargando()

    Column(Modifier.fillMaxSize()) {
        val comensales = cuenta?.comensales?.let { " · $it pers." }.orEmpty()
        BarraSuperior(v.titulo + comensales, alVolver = alPedirVolver)
        if (cuenta == null) {
            Text("Esta cuenta ya no existe.", Modifier.padding(16.dp))
            return@Column
        }
        if (v.cabeceraFranja.isNotEmpty()) Text(v.cabeceraFranja, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
        val familias = v.carta.familias.sortedBy { it.orden }
        val actual = familias.firstOrNull { it.id == familia } ?: familias.firstOrNull()
        LazyRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(familias, key = { it.id }) { f ->
                FilterChip(selected = f == actual, onClick = { familia = f.id }, label = { Text(f.nombre) })
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(actual?.let { v.carta.productosDe(it.id) }.orEmpty(), key = { it.id }) { p ->
                FilaPlato(p, agotado = p.id in v.agotados, pendientes = v.pendientePorProducto[p.id] ?: 0) {
                    val unico = p.formatoUnico
                    if (unico != null) vm.anadir(p.id, unico.id) else formatosDe = p.id
                }
                HorizontalDivider()
            }
        }
        Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (v.pendientes > 0) "${v.pendientes} sin enviar · ${cuenta.total().format()}" else "Nada pendiente · ${cuenta.total().format()}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).clickable { hoja = true }.padding(vertical = 8.dp),
                )
                Button(onClick = vm::enviar, enabled = v.pendientes > 0, modifier = Modifier.height(56.dp)) { Text("Enviar") }
            }
        }
    }

    formatosDe?.let { id ->
        val p = v.carta.productos.firstOrNull { it.id == id }
        if (p == null) {
            formatosDe = null
        } else {
            AlertDialog(
                onDismissRequest = { formatosDe = null },
                title = { Text("Elige el formato") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        p.formatos.sortedBy { it.orden }.forEach { f ->
                            OutlinedButton(onClick = {
                                formatosDe = null
                                vm.anadir(p.id, f.id)
                            }, modifier = Modifier.fillMaxWidth()) { Text("${f.nombre} · ${f.precio.format()}") }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { formatosDe = null }) { Text("Cancelar") } },
            )
        }
    }

    if (hoja && cuenta != null) {
        ModalBottomSheet(onDismissRequest = { hoja = false }) {
            LazyColumn(Modifier.padding(bottom = 24.dp)) {
                items(cuenta.lineas, key = { it.id }) { l ->
                    FilaLineaMovil(
                        l, rechazo = v.rechazos[l.id],
                        alMenos = { if (l.cantidad > 1) vm.cambiarCantidad(l.id, l.cantidad - 1) },
                        alMas = { vm.cambiarCantidad(l.id, l.cantidad + 1) },
                        alNota = { notaDe = l.id },
                        alQuitar = { vm.quitar(l.id) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    notaDe?.let { id ->
        val l = cuenta?.lineas?.firstOrNull { it.id == id }
        var texto by rememberSaveable(id) { mutableStateOf(l?.nota.orEmpty()) }
        AlertDialog(
            onDismissRequest = { notaDe = null },
            title = { Text("Nota") },
            text = { OutlinedTextField(texto, { texto = it.take(80) }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    notaDe = null
                    vm.anotar(id, texto)
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { notaDe = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun FilaPlato(p: Producto, agotado: Boolean, pendientes: Int, alTocar: () -> Unit) {
    val precio = p.formatoUnico?.precio?.format() ?: "desde ${p.formatos.minOf { it.precio.value }.let { es.laterraza.tpv.domain.money.Cents(it) }.format()}"
    ListItem(
        headlineContent = {
            Text(p.nombre, textDecoration = if (agotado) TextDecoration.LineThrough else null)
        },
        supportingContent = { Text(if (agotado) "Agotado" else precio) },
        trailingContent = { if (pendientes > 0) Text("×$pendientes", style = MaterialTheme.typography.titleMedium) },
        modifier = Modifier.clickable(onClick = alTocar),
    )
}

@Composable
private fun FilaLineaMovil(l: LineaCuenta, rechazo: String?, alMenos: () -> Unit, alMas: () -> Unit, alNota: () -> Unit, alQuitar: () -> Unit) {
    val pendiente = l.estado == EstadoLinea.PENDIENTE
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            "${l.cantidad} × ${l.nombre}" + (if (l.nombreFormato != l.nombre) " (${l.nombreFormato})" else ""),
            style = MaterialTheme.typography.titleMedium,
            color = if (pendiente) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        l.nota?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text(
            when (l.estado) {
                EstadoLinea.PENDIENTE -> "Sin enviar"
                EstadoLinea.EN_ESPERA -> "En espera"
                EstadoLinea.MARCHADA -> "Marchado"
                EstadoLinea.SERVIDA -> "Servido"
                EstadoLinea.ANULADA -> "Anulado"
            },
            style = MaterialTheme.typography.bodySmall,
        )
        rechazo?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (pendiente) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = alMenos) { Text("−") }
                OutlinedButton(onClick = alMas) { Text("+") }
                TextButton(onClick = alNota) { Text("Nota") }
                TextButton(onClick = alQuitar) { Text("Quitar") }
            }
        }
    }
}
```

Notas: si `Cents.format()` es una extensión con otro nombre o import, usa la misma que `TarjetaMesa` (`c.total().format()`). Importa `Cents` arriba en vez del nombre completo en `FilaPlato`.

- [ ] **Step 6: `ComanderaRaiz` con Sala y Cuenta**

En `M/ui/comandera/ComanderaPantallas.kt`:

1. La firma pasa a `fun ComanderaRaiz(vm: ComanderaViewModel, sala: SalaViewModel, cuenta: CuentaViewModel)` y, junto a `MostrarMensaje(vm, avisos)`, añade `MostrarMensaje(sala, avisos)` y `MostrarMensaje(cuenta, avisos)`.
2. La rama `is PasoComandera.Inicio -> Inicio(p, vm)` pasa a `is PasoComandera.Inicio -> Servicio(p, vm, sala, cuenta)`, y la función `Inicio` se sustituye por:

```kotlin
/** Ya identificado: la Sala y, al tocar una mesa, su Cuenta (spec de la entrega 2, §6). */
@Composable
private fun Servicio(p: PasoComandera.Inicio, vm: ComanderaViewModel, sala: SalaViewModel, cuenta: CuentaViewModel) {
    var abierta by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmando by rememberSaveable { mutableStateOf(false) }
    val id = abierta
    if (id == null) {
        SalaMovil(sala, p.sesion.nombre, p.conectado, alAbrirCuenta = { abierta = it }, alCerrarSesion = vm::cerrarSesion)
        return
    }
    BackHandler { confirmando = true }
    CuentaMovil(cuenta, id, alPedirVolver = { confirmando = true })
    if (confirmando) {
        val v by cuenta.estado.collectAsStateWithLifecycle()
        AlertDialog(
            onDismissRequest = { confirmando = false },
            title = { Text("¿Volver a la sala?") },
            text = { if (v.pendientes > 0) Text("Hay ${v.pendientes} líneas sin enviar: se quedan guardadas en el móvil.") },
            confirmButton = {
                Button(onClick = {
                    confirmando = false
                    v.cuenta?.let { sala.elegirZona(it.zonaId) }
                    abierta = null
                }) { Text("Volver") }
            },
            dismissButton = { TextButton(onClick = { confirmando = false }) { Text("Seguir aquí") } },
        )
    }
}
```

Imports: `SalaViewModel`, `CuentaViewModel`. El `Box(...padding(16.dp))` de `ComanderaRaiz` deja márgenes también a la Cuenta; para la Cuenta quítalos: en la rama de `Inicio`, envuelve con `Box(Modifier.padding(relleno).fillMaxSize())` sin el `padding(16.dp)` y añade `padding(16.dp)` solo dentro de `SalaMovil` (su `Column`). Ajusta los demás pasos para que sigan con su margen de 16 dp.

- [ ] **Step 7: `MainActivity.Comandera()`**

Sustitúyela por:

```kotlin
    /** La comandera no abre la base ni usa el grafo del Core: sus ViewModel se arman aquí. */
    @Composable
    private fun Comandera() {
        val vms = remember {
            val prefs = applicationContext.getSharedPreferences(AlmacenComandera.PREFERENCIAS, Context.MODE_PRIVATE)
            val servicio = ServicioComanderaLan(AlmacenComandera(prefs, CifradorKeystore()))
            val borradores = AlmacenBorradores(File(filesDir, "borradores"), CifradorKeystore()) { System.currentTimeMillis() }
            val vm = vistaModelo {
                ComanderaViewModel(servicio, "${Build.MANUFACTURER} ${Build.MODEL}", alOlvidar = borradores::borrarTodos)
            }
            val sr = SesionRemota(servicio, { (vm.paso.value as? PasoComandera.Inicio)?.sesion }, vm::sesionPerdida)
            val sala = vistaModelo { SalaViewModel(PuertoSalaRemoto(sr, vm.viewModelScope), extras = null) }
            val cuenta = vistaModelo {
                CuentaViewModel(
                    PuertoCuentaRemoto(sr, borradores, vm.viewModelScope, System::currentTimeMillis, { UUID.randomUUID().toString() }, Dispatchers.IO),
                )
            }
            Triple(vm, sala, cuenta)
        }
        ComanderaRaiz(vms.first, vms.second, vms.third)
    }
```

Imports: `AlmacenBorradores`, `SesionRemota`, `PuertoSalaRemoto`, `PuertoCuentaRemoto`, `PasoComandera`, `androidx.lifecycle.viewModelScope`, `java.io.File`, `java.util.UUID`, `kotlinx.coroutines.Dispatchers`. `ComanderaViewModel(servicio, modelo, alOlvidar = ...)` usa el nombre del parámetro porque el resto lleva valores por defecto.

- [ ] **Step 8: Ver que pasan y commit**

Batería completa con `:app:assembleRelease` → PASS.

```bash
git add $M/ui/comandera $M/ui/core/sala/SalaPantalla.kt $M/ui/core/MainActivity.kt $T/ui/comandera
git commit -m "Comandera: Sala y Cuenta en el móvil con la carta a pantalla completa

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: Emparejar con código — el Core

**Files:**
- Create: `M/domain/lan/CodigoEmparejamiento.kt`
- Modify: `M/application/lan/Secretos.kt`, `M/data/lan/SecretosSeguros.kt`
- Modify: `M/application/lan/Emparejamientos.kt` (`Invitacion.codigoCorto`, intentos)
- Modify: `M/ui/core/gestion/DispositivosGestionViewModel.kt`, `M/ui/core/gestion/DispositivosGestionPantalla.kt`
- Modify: `T/application/Fakes.kt` (`FakeSecretos.codigoCorto`)
- Test: `T/domain/lan/CodigoEmparejamientoTest.kt`, `T/application/lan/EmparejamientoCodigoTest.kt`

**Interfaces:**
- Consumes: `Emparejamientos`, `CrearInvitacion`, `PedirEmparejamiento`, `DatosQr`, `InfoServidor.direccion()`.
- Produces:
  - `object CodigoEmparejamiento { const val ALFABETO; const val LONGITUD = 8; fun nuevo(azar: (Int) -> Int): String; fun mostrar(c: String): String; fun normalizar(texto: String): String }`
  - `fun huellaCorta(huella: String): String`
  - `Secretos.codigoCorto(): String`
  - `Invitacion(codigo, nombre, empleadoId, expiraTs, codigoCorto: String = "")`
  - `const val FALLOS_CODIGO = 5`
  - `QrMostrado(texto, expiraTs, direccion: String, codigo: String, huella: String)`

- [ ] **Step 1: Escribir las pruebas que fallan**

`T/domain/lan/CodigoEmparejamientoTest.kt`:

```kotlin
package es.laterraza.tpv.domain.lan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodigoEmparejamientoTest {

    @Test
    fun `ocho caracteres del alfabeto de Crockford`() {
        var i = 0
        val c = CodigoEmparejamiento.nuevo { tope -> (i++ * 7) % tope }
        assertEquals(8, c.length)
        assertTrue(c.all { it in CodigoEmparejamiento.ALFABETO })
    }

    @Test
    fun `se muestra en dos grupos de cuatro`() {
        assertEquals("K7M4-Q2XP", CodigoEmparejamiento.mostrar("K7M4Q2XP"))
    }

    @Test
    fun `lo tecleado se normaliza: minúsculas, guion, espacios y letras que se confunden`() {
        assertEquals("K7M4Q2XP", CodigoEmparejamiento.normalizar(" k7m4-q2xp "))
        assertEquals("0011", CodigoEmparejamiento.normalizar("oOiL"))
    }

    @Test
    fun `la huella corta son los ocho primeros hexadecimales en mayúsculas`() {
        assertEquals("3F9A-21C7", huellaCorta("3f9a21c7" + "0".repeat(56)))
    }
}
```

`T/application/lan/EmparejamientoCodigoTest.kt`:

```kotlin
package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.Escenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.coroutines.test.runTest

class EmparejamientoCodigoTest {

    private val e = Escenario().also { it.sesion.abrir() }
    private val crear = CrearInvitacion(e.emparejamientos, e.empleados, e.secretos, e.sesion, e.reloj)
    private val pedir = PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj)

    @Test
    fun `la invitación trae un código corto y vale tecleado con guion y en minúsculas`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        assertEquals("K7M4Q2XP", inv.codigoCorto)
        val id = pedir("k7m4-q2xp", "Emulador")
        assertEquals(id, e.emparejamientos.solicitud.value?.id)
    }

    @Test
    fun `el código corto es de un solo uso`() = runTest {
        crear("Móvil", "emp-encargado")
        pedir("K7M4Q2XP", "Emulador")
        try {
            pedir("K7M4Q2XP", "Otro")
            throw AssertionError("tenía que fallar")
        } catch (x: ErrorLan.CodigoCaducado) {
        }
    }

    @Test
    fun `cinco códigos malos anulan la invitación`() = runTest {
        crear("Móvil", "emp-encargado")
        repeat(FALLOS_CODIGO) { runCatching { pedir("AAAAAAAA", "Intruso") } }
        assertNull(e.emparejamientos.invitacion.value)
        try {
            pedir("K7M4Q2XP", "Emulador")
            throw AssertionError("tenía que fallar")
        } catch (x: ErrorLan.CodigoCaducado) {
        }
    }

    @Test
    fun `cuatro fallos no la anulan`() = runTest {
        crear("Móvil", "emp-encargado")
        repeat(FALLOS_CODIGO - 1) { runCatching { pedir("AAAAAAAA", "Intruso") } }
        pedir("K7M4Q2XP", "Emulador")
    }
}
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.lan.*' --tests 'es.laterraza.tpv.application.lan.*' -q` → FAIL de compilación.

- [ ] **Step 3: El código**

`M/domain/lan/CodigoEmparejamiento.kt`:

```kotlin
package es.laterraza.tpv.domain.lan

/**
 * El código para emparejar sin cámara (spec de la entrega 2, §7): 8 caracteres del alfabeto
 * Base32 de Crockford, que no tiene ni O ni I ni L para que no se confundan con 0 y 1.
 */
object CodigoEmparejamiento {
    const val ALFABETO = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val LONGITUD = 8

    /** [azar] devuelve un entero en `[0, tope)`. */
    fun nuevo(azar: (Int) -> Int): String = (1..LONGITUD).map { ALFABETO[azar(ALFABETO.length)] }.joinToString("")

    fun mostrar(codigo: String): String = codigo.chunked(4).joinToString("-")

    /** Lo que teclea el camarero, en la forma en que se guardó: mayúsculas, sin guiones ni espacios, O→0 e I/L→1. */
    fun normalizar(texto: String): String = texto.uppercase()
        .filter { it != '-' && !it.isWhitespace() }
        .map {
            when (it) {
                'O' -> '0'
                'I', 'L' -> '1'
                else -> it
            }
        }
        .joinToString("")
}

/** Los 8 primeros hexadecimales de la huella, para compararla a ojo en la tablet y en el móvil. */
fun huellaCorta(huella: String): String = huella.take(8).uppercase().chunked(4).joinToString("-")
```

- [ ] **Step 4: `Secretos`**

`M/application/lan/Secretos.kt`: la interfaz gana

```kotlin
    /** El código de 8 caracteres para emparejar tecleando (`CodigoEmparejamiento`). */
    fun codigoCorto(): String
```

`M/data/lan/SecretosSeguros.kt`:

```kotlin
    override fun codigoCorto(): String = CodigoEmparejamiento.nuevo { tope -> azar.nextInt(tope) }
```

`T/application/Fakes.kt`, en `FakeSecretos`: `override fun codigoCorto() = "K7M4Q2XP"`.

- [ ] **Step 5: `Emparejamientos`**

1. `Invitacion` gana `val codigoCorto: String = ""` al final, y su `toString` enmascara también ese campo (`codigoCorto=***`).
2. En la clase `Emparejamientos`, junto a `reclamada`:

```kotlin
    /** Códigos malos contra la invitación vigente; a los [FALLOS_CODIGO] se anula. */
    private var fallos = 0
```

y `const val FALLOS_CODIGO = 5` arriba del fichero, junto a `VIGENCIA_EMPAREJAMIENTO_MS`.
3. `invitar` pone `fallos = 0`.
4. `pedir` pasa a:

```kotlin
    /** Gasta el código: vale una sola vez. Vale el del QR o el corto tecleado. */
    internal fun pedir(codigo: String, modelo: String, id: String, ahora: Long): Solicitud = synchronized(cerrojo) {
        val i = _invitacion.value
        if (i == null || ahora >= i.expiraTs) throw ErrorLan.CodigoCaducado()
        val vale = iguales(i.codigo, codigo) ||
            (i.codigoCorto.isNotEmpty() && iguales(i.codigoCorto, CodigoEmparejamiento.normalizar(codigo)))
        if (!vale) {
            // Ocho caracteres se pueden adivinar a fuerza de intentos: a los cinco, otra invitación.
            if (++fallos >= FALLOS_CODIGO) _invitacion.value = null
            throw ErrorLan.CodigoCaducado()
        }
        _invitacion.value = null
        Solicitud(id, codigo, i.nombre, i.empleadoId, modelo.trim().take(60), ahora + VIGENCIA_EMPAREJAMIENTO_MS).also { _solicitud.value = it }
    }
```

(conserva lo que hubiera después de la última línea en la versión actual).
5. `CrearInvitacion` crea `Invitacion(secretos.nuevo(16), nombre.trim(), empleadoId, reloj.ahora() + VIGENCIA_EMPAREJAMIENTO_MS, secretos.codigoCorto())`.

- [ ] **Step 6: La tablet lo enseña**

`DispositivosGestionViewModel.kt`:

```kotlin
/** El QR y, para emparejar sin cámara, la dirección, el código y la huella corta. El código no sale en el texto. */
data class QrMostrado(val texto: String, val expiraTs: Long, val direccion: String = "", val codigo: String = "", val huella: String = "") {
    override fun toString() = "QrMostrado(texto=***, expiraTs=$expiraTs, direccion=$direccion, codigo=***, huella=$huella)"
}
```

y donde se construye (`val qr = if (inv != null && l.qrTexto != null) QrMostrado(l.qrTexto, inv.expiraTs) else null`):

```kotlin
        val datos = l.qrTexto?.let { DatosQr.leer(it) }
        val qr = if (inv != null && l.qrTexto != null && datos != null) {
            QrMostrado(
                l.qrTexto, inv.expiraTs,
                direccion = "${datos.host}:${datos.puerto}",
                codigo = CodigoEmparejamiento.mostrar(inv.codigoCorto),
                huella = huellaCorta(datos.huella),
            )
        } else {
            null
        }
```

`DispositivosGestionPantalla.kt`, en el diálogo del QR, tras el texto de «Caduca en…»:

```kotlin
                    if (qr.codigo.isNotEmpty()) {
                        Text(
                            "¿Sin cámara? Dirección ${qr.direccion} · Código ${qr.codigo} · Huella ${qr.huella}",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
```

Añade a `T/ui/core/gestion/DispositivosGestionViewModelTest.kt` una prueba: tras `generarQr()`, `estado.value.qr!!.codigo == "K7M4-Q2XP"` y `huella` tiene la forma `XXXX-XXXX`; y `toString()` del QR no contiene `K7M4`.

- [ ] **Step 7: Ver que pasan y commit**

Batería completa → PASS.

```bash
git add $M/domain/lan $M/application/lan $M/data/lan/SecretosSeguros.kt $M/ui/core/gestion $T/domain/lan $T/application $T/ui/core/gestion
git commit -m "Core: código corto y huella para emparejar sin cámara

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 11: Emparejar con código — el móvil

**Files:**
- Create: `M/data/lan/cliente/LeerHuella.kt`
- Modify: `M/data/lan/cliente/ServicioComandera.kt` (`huellaDe`)
- Modify: `M/ui/comandera/ComanderaViewModel.kt`, `M/ui/comandera/ComanderaPantallas.kt`
- Test: `T/ui/comandera/ComanderaViewModelTest.kt` (añadir), `T/data/lan/cliente/LeerHuellaTest.kt`

**Interfaces:**
- Consumes: `CodigoEmparejamiento.normalizar`, `huellaCorta` (tarea 10), `DatosQr`, el flujo de `leido(...)` de la entrega 1, `PUERTO_LAN`.
- Produces:
  - `suspend fun leerHuella(host: String, puerto: Int): String` (SHA-256 hex en minúsculas del certificado del servidor; `ErrorComandera(SIN_CONEXION)` si no conecta)
  - `ServicioComandera.huellaDe(host: String, puerto: Int): String`
  - `PasoComandera.Codigo(error: String? = null)`, `PasoComandera.ConfirmarHuella(host: String, puerto: Int, huella: String, codigo: String)` (con `toString` que enmascara `codigo`)
  - `ComanderaViewModel`: `abrirCodigo()`, `comprobarCodigo(direccion: String, codigo: String)`, `confirmarHuella()`, `huellaNoCoincide()`, `volverDeCodigo()`
  - Textos: «Emparejar con código», «Dirección de la caja», «Código», «Seguir», «Huella de la caja: %s. ¿Es la misma que se ve en la tablet?», «Sí, es la misma», «No coincide», «No es la caja: no se conecta», «Revisa la dirección: 192.168.1.20 o 192.168.1.20:8443», «El código son 8 letras y números».

- [ ] **Step 1: Escribir las pruebas que fallan**

`T/data/lan/cliente/LeerHuellaTest.kt`: monta el servidor TLS como `ClienteLanTest` (`ServidorLan` + `CertificadoLan` temporal) y comprueba:

```kotlin
    @Test
    fun `lee la huella del certificado de la caja sin fijarla antes`() = runBlocking {
        assertEquals(huella, leerHuella("127.0.0.1", puerto))
    }

    @Test
    fun `sin nadie escuchando es SIN_CONEXION`() = runBlocking {
        val libre = java.net.ServerSocket(0).use { it.localPort }
        val e = runCatching { leerHuella("127.0.0.1", libre) }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SIN_CONEXION, e.tipo)
    }
```

En `T/ui/comandera/ComanderaViewModelTest.kt` (el `FakeServicio` gana `huellaDe` → `"3f9a21c7" + "0".repeat(56)` y apunta lo que recibe `pedirEmparejamiento`):

```kotlin
    @Test
    fun `con código: dirección y código, se enseña la huella y al confirmar se pide el emparejamiento`() = runTest {
        val vm = nuevo()
        vm.abrirCodigo()
        vm.comprobarCodigo("192.168.1.20", "k7m4-q2xp")
        val p = vm.paso.value as PasoComandera.ConfirmarHuella
        assertEquals("192.168.1.20", p.host)
        assertEquals(PUERTO_LAN, p.puerto)
        assertEquals("K7M4Q2XP", p.codigo)
        vm.confirmarHuella()
        assertEquals("K7M4Q2XP", servicio.ultimoQr!!.codigo)
        assertEquals(p.huella, servicio.ultimoQr!!.huella)
        assertTrue(vm.paso.value is PasoComandera.Esperando)
        vm.cancelarEspera()
    }

    @Test
    fun `si la huella no coincide no se envía nada`() = runTest {
        val vm = nuevo()
        vm.abrirCodigo()
        vm.comprobarCodigo("192.168.1.20:8443", "K7M4Q2XP")
        vm.huellaNoCoincide()
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        assertNull(servicio.ultimoQr)
    }

    @Test
    fun `dirección o código mal escritos se dicen sin conectar`() = runTest {
        val vm = nuevo()
        vm.abrirCodigo()
        vm.comprobarCodigo("caja", "K7M4Q2XP")
        assertEquals("Revisa la dirección: 192.168.1.20 o 192.168.1.20:8443", (vm.paso.value as PasoComandera.Codigo).error)
        vm.comprobarCodigo("192.168.1.20", "K7M")
        assertEquals("El código son 8 letras y números", (vm.paso.value as PasoComandera.Codigo).error)
    }

    @Test
    fun `el código no sale en el texto del estado`() = runTest {
        val p = PasoComandera.ConfirmarHuella("192.168.1.20", 8443, "ab".repeat(32), "K7M4Q2XP")
        assertFalse(p.toString().contains("K7M4"))
    }
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.comandera.*' --tests 'es.laterraza.tpv.data.lan.cliente.LeerHuellaTest' -q` → FAIL de compilación.

- [ ] **Step 3: Leer la huella**

`M/data/lan/cliente/LeerHuella.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

import java.io.IOException
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Conecta por TLS **sin fijar** nada solo para leer el certificado que presenta esa dirección
 * (spec de la entrega 2, §7.2). No se envía ningún dato: el camarero compara la huella corta
 * con la de la tablet y solo entonces se empareja, ya con la huella fijada.
 */
suspend fun leerHuella(host: String, puerto: Int): String = withContext(Dispatchers.IO) {
    var vista: X509Certificate? = null
    val anotar = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            vista = chain.firstOrNull()
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    try {
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(anotar), null) }
        (ctx.socketFactory.createSocket() as SSLSocket).use { s ->
            s.soTimeout = 5_000
            s.connect(InetSocketAddress(host, puerto), 5_000)
            s.startHandshake()
        }
    } catch (e: IOException) {
        throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "No hay ninguna caja en esa dirección")
    }
    val cert = vista ?: throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "No hay ninguna caja en esa dirección")
    MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }
}
```

Comprueba que la huella sale igual que la de `CertificadoLan` (minúsculas, sin separadores): si `CertificadoLan` la calcula de otra forma, usa su misma función.

`ServicioComandera` gana `suspend fun huellaDe(host: String, puerto: Int): String` y `ServicioComanderaLan` la implementa con `leerHuella(host, puerto)`. Añádela también al `CoreFalso` de `PuertosRemotosTest` (`TODO()`).

- [ ] **Step 4: El ViewModel**

En `PasoComandera`:

```kotlin
    /** Pide la dirección y el código. */
    data class Codigo(val error: String? = null) : PasoComandera

    /** El camarero compara la huella corta con la de la tablet. El código no sale en el texto del estado. */
    data class ConfirmarHuella(val host: String, val puerto: Int, val huella: String, val codigo: String) : PasoComandera {
        override fun toString() = "ConfirmarHuella(host=$host, puerto=$puerto, huella=$huella, codigo=***)"
    }
```

En `ComanderaViewModel`:

```kotlin
    fun abrirCodigo() {
        if (_paso.value == PasoComandera.Emparejar) _paso.value = PasoComandera.Codigo()
    }

    /** Atrás desde el código o la huella: vuelve a la pantalla de emparejar. */
    fun volverDeCodigo() {
        if (_paso.value is PasoComandera.Codigo || _paso.value is PasoComandera.ConfirmarHuella) {
            trabajo?.cancel()
            _paso.value = PasoComandera.Emparejar
        }
    }

    fun comprobarCodigo(direccion: String, codigo: String) {
        val d = direccion.trim()
        val host = d.substringBefore(':')
        val puerto = if (':' in d) d.substringAfter(':').toIntOrNull() else PUERTO_LAN
        val valida = host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}""")) && puerto != null && puerto in 1..65_535
        if (!valida) {
            _paso.value = PasoComandera.Codigo("Revisa la dirección: 192.168.1.20 o 192.168.1.20:8443")
            return
        }
        val limpio = CodigoEmparejamiento.normalizar(codigo)
        if (limpio.length != CodigoEmparejamiento.LONGITUD || limpio.any { it !in CodigoEmparejamiento.ALFABETO }) {
            _paso.value = PasoComandera.Codigo("El código son 8 letras y números")
            return
        }
        relanzar(alFallar = { e -> _paso.value = PasoComandera.Codigo(e.message) }) {
            val huella = servicio.huellaDe(host, puerto!!)
            _paso.value = PasoComandera.ConfirmarHuella(host, puerto, huella, limpio)
        }
    }

    fun confirmarHuella() {
        val p = _paso.value as? PasoComandera.ConfirmarHuella ?: return
        emparejar(DatosQr(p.host, p.puerto, p.huella, p.codigo))
    }

    fun huellaNoCoincide() {
        if (_paso.value !is PasoComandera.ConfirmarHuella) return
        _paso.value = PasoComandera.Emparejar
        avisar("No es la caja: no se conecta")
    }
```

y extrae el cuerpo de `leido(...)` desde `relanzar {` a una función privada `emparejar(qr: DatosQr)` que use `leido` (tras validar el QR) y `confirmarHuella`. `PUERTO_LAN` está en `es.laterraza.tpv.data.lan`.

- [ ] **Step 5: Pantallas**

En `ComanderaPantallas.kt`:

1. En `Emparejar(vm)`, bajo el botón de escanear: `OutlinedButton(onClick = vm::abrirCodigo, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Emparejar con código") }`.
2. Ramas nuevas en el `when (p)`:

```kotlin
                is PasoComandera.Codigo -> CodigoPantalla(p, vm)
                is PasoComandera.ConfirmarHuella -> ConfirmarHuellaPantalla(p, vm)
```

3. `BackHandler(enabled = p is PasoComandera.Codigo || p is PasoComandera.ConfirmarHuella) { vm.volverDeCodigo() }` junto a los otros.
4. Las dos pantallas:

```kotlin
@Composable
private fun CodigoPantalla(p: PasoComandera.Codigo, vm: ComanderaViewModel) {
    var direccion by rememberSaveable { mutableStateOf("") }
    var codigo by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Text("Emparejar con código", style = MaterialTheme.typography.headlineSmall)
        Text("En la tablet, bajo el QR, salen la dirección, el código y la huella.", style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(direccion, { direccion = it.take(21) }, label = { Text("Dirección de la caja") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(codigo, { codigo = it.take(9) }, label = { Text("Código") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth())
        p.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = { vm.comprobarCodigo(direccion, codigo) }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Seguir") }
    }
}

@Composable
private fun ConfirmarHuellaPantalla(p: PasoComandera.ConfirmarHuella, vm: ComanderaViewModel) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Text("Huella de la caja: ${huellaCorta(p.huella)}. ¿Es la misma que se ve en la tablet?", style = MaterialTheme.typography.titleMedium)
        Button(onClick = vm::confirmarHuella, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Sí, es la misma") }
        OutlinedButton(onClick = vm::huellaNoCoincide, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("No coincide") }
    }
}
```

(imports: `OutlinedTextField`, `KeyboardOptions`, `KeyboardType`, `KeyboardCapitalization`, `huellaCorta`). Si la versión de Compose no tiene `autoCorrectEnabled`, usa `autoCorrect = false`.

- [ ] **Step 6: Ver que pasan y commit**

Batería completa con `:app:assembleRelease` → PASS.

```bash
git add $M/data/lan/cliente $M/ui/comandera $T/ui/comandera $T/data/lan/cliente
git commit -m "Comandera: emparejar tecleando dirección y código, confirmando la huella

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 12: Atrás en la tablet

**Files:**
- Modify: `M/ui/core/Navegacion.kt`
- Modify: `M/ui/core/MainActivity.kt`
- Test: `T/ui/core/NavegacionTest.kt`

**Interfaces:**
- Consumes: `Destino`, `Navegacion`, `SalaViewModel.elegirZona` (tarea 1), `CuentaViewModel.estado`.
- Produces: `Navegacion.enCuenta: Boolean` (si el destino actual es una cuenta); la regla de atrás vive en `MainActivity`.

Reglas (spec de la entrega 2, §8): en la Sala, atrás **no hace nada** (antes cerraba la app); dentro de una Cuenta, atrás pide «¿Volver a la sala?» (con «Hay N líneas sin enviar: se quedan guardadas en la cuenta.» si hay pendientes) y al confirmar vuelve a la Sala **en la pestaña de la zona de esa cuenta**; en el resto (Tickets, Ticket desde la lista, Gestión, Cobro) vuelve atrás como hasta ahora. Los diálogos de Gestión (Formatos, Pases, fichas) ya se cierran con atrás porque son `AlertDialog`: no hay que tocarlos.

- [ ] **Step 1: Escribir la prueba que falla**

`T/ui/core/NavegacionTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavegacionTest {

    @Test
    fun `sabe si se está dentro de una cuenta`() {
        val n = Navegacion()
        assertFalse(n.enCuenta)
        n.ir(Destino.Cuenta("c-1"))
        assertTrue(n.enCuenta)
        n.volver()
        assertEquals(Destino.Sala, n.actual.value)
    }

    @Test
    fun `desde la Sala, volver no hace nada`() {
        val n = Navegacion()
        n.volver()
        assertEquals(Destino.Sala, n.actual.value)
    }
}
```

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.NavegacionTest' -q` → FAIL (`enCuenta`).

- [ ] **Step 3: Implementación**

En `Navegacion`:

```kotlin
    /** Atrás dentro de una cuenta pide confirmación (spec de la entrega 2, §8). */
    val enCuenta: Boolean get() = _actual.value is Destino.Cuenta
```

En `MainActivity.Core`, sustituye `BackHandler(enabled = destino != Destino.Sala) { navegacion.volver() }` por:

```kotlin
        var confirmandoVolver by rememberSaveable { mutableStateOf(false) }
        // En la Sala atrás no hace nada: la caja no se cierra por un toque sin querer (para salir, «Salir»).
        BackHandler {
            when {
                destino == Destino.Sala -> Unit
                navegacion.enCuenta -> confirmandoVolver = true
                else -> navegacion.volver()
            }
        }
        if (confirmandoVolver) {
            val v by cuenta.estado.collectAsStateWithLifecycle()
            AlertDialog(
                onDismissRequest = { confirmandoVolver = false },
                title = { Text("¿Volver a la sala?") },
                text = { if (v.pendientes > 0) Text("Hay ${v.pendientes} líneas sin enviar: se quedan guardadas en la cuenta.") },
                confirmButton = {
                    Button(onClick = {
                        confirmandoVolver = false
                        v.cuenta?.let { sala.elegirZona(it.zonaId) }
                        navegacion.volver()
                    }) { Text("Volver") }
                },
                dismissButton = { TextButton(onClick = { confirmandoVolver = false }) { Text("Seguir aquí") } },
            )
        }
```

y el `alVolver` de `CuentaPantalla` pasa de `navegacion::volver` a `{ confirmandoVolver = true }` (la flecha de la barra hace lo mismo que el botón atrás). `alAnular` sigue siendo `navegacion::aLaSala`, pero antes elige la zona: `alAnular = { cuenta.estado.value.cuenta?.let { sala.elegirZona(it.zonaId) }; navegacion.aLaSala() }`. Imports: `AlertDialog`, `Button`, `TextButton`, `mutableStateOf`, `rememberSaveable`, `setValue`.

- [ ] **Step 4: Ver que pasan y commit**

Batería completa → PASS.

```bash
git add $M/ui/core/Navegacion.kt $M/ui/core/MainActivity.kt $T/ui/core/NavegacionTest.kt
git commit -m "Tablet: atrás no cierra la caja y salir de una cuenta pide confirmación

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 13: Documentación y pruebas en el bar

**Files:**
- Modify: `docs/api.md`, `docs/runbook.md`, `docs/planificacion.md`

- [ ] **Step 1: Documentación**

- `docs/api.md`: en la sección de la API local, las rutas `GET /sala`, `GET /carta` (con `ETag` e `If-None-Match` → 304), `POST /mesas/{id}/abrir` (`{comensales?}`; 409 `mesa_ocupada` con `cuentaId`), `GET /cuentas/{id}` y `POST /cuentas/{id}/enviar` (`{lineas:[{id, productoId, formatoId, cantidad, nota}]}`; idempotente por `id`; 409 `cuenta_cerrada`; 409 `no_disponible` con `lineaId`; tope 32 KiB). Todas con token y `X-Sesion`. En la tabla de errores, los tres códigos nuevos. En emparejamiento: el código corto (8 caracteres Crockford, `XXXX-XXXX`, un solo uso, 5 min, invitación anulada a los 5 fallos) y la huella corta.
- `docs/runbook.md`: «Emparejar con código» (en la tablet, bajo el QR; en el móvil, «Emparejar con código», dirección, código y comparar la huella) y «Probar con el emulador» (el emulador llega a la tablet por la IP del Wi-Fi a través del ordenador; se empareja con código).
- Ningún dato real: IP de ejemplo `192.168.1.x`, sin números de serie ni huellas reales.

Commit:

```bash
git add docs/api.md docs/runbook.md
git commit -m "Docs: API de sala, carta y comanda; emparejar con código y con el emulador

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 2: Pruebas en el bar (las lanza el controlador por adb; el usuario revisa)**

Cada dispositivo se elige por su modelo; nunca se muestra un número de serie. Sigue la spec de la entrega 2, §10.2:
1. Debug en la tablet (se instala encima) y en el emulador (limpia): emparejar el **emulador con código**.
2. Abrir una mesa desde el móvil: se ve abierta en la tablet, a nombre del camarero.
3. Pedir y enviar desde el móvil: **sale la comanda en cocina** (o en la impresora de respaldo).
4. Cortar el Wi-Fi del móvil a mitad de un envío y reintentar: no sale duplicada.
5. Cobrar la mesa en la tablet con borrador en el móvil: el móvil avisa de cuenta cerrada.
6. Atrás en la tablet: en la Sala no hace nada; dentro de una cuenta pide confirmación y vuelve a su zona.
7. La release de la tablet: solo si el usuario lo confirma, instalar encima; sigue siendo caja y conserva sus datos.

- [ ] **Step 3: Planificación**

Solo cuando el usuario confirme las pruebas: en `docs/planificacion.md`, sección «Estado de la fase 3», marca la entrega 2 como hecha (con enlace a este plan y una línea de qué trae) y en la tabla de fases cambia «entrega 1 de 4 hecha» por «entregas 1 y 2 de 4 hechas». Commit «Planificación: fase 3, entrega 2 hecha».
