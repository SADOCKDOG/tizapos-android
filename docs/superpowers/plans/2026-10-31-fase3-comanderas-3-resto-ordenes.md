# Fase 3, entrega 3: el resto de órdenes desde el móvil — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que desde el móvil se pueda marchar, pedir precuenta, servir, anular, invitar, anular la cuenta, abrir cuentas de barra y marcar agotados, con el PIN del encargado cuando haga falta.

**Architecture:** la caja expone una ruta LAN por orden, que ejecuta los mismos casos de uso de la tablet con el empleado del móvil como actor y la versión de la cuenta como control de concurrencia. En el móvil, `PuertoCuentaRemoto` y `PuertoSalaRemoto` llaman a esas rutas y traducen los errores a `ErrorCuenta`, así el mismo `CuentaViewModel` y los mismos diálogos de la tablet funcionan sin cambios de lógica.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Room/SQLCipher (sin cambios de esquema), Ktor 3.2.3 (servidor Netty con TLS y cliente con huella fijada), kotlinx.serialization, JUnit 4, coroutines-test, Robolectric.

**Spec:** `docs/superpowers/specs/2026-10-31-fase3-comanderas-3-resto-ordenes-design.md`

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room sin cambios: la base sigue en `version = 8`.
- El PIN va solo en el cuerpo de la petición: nunca en la URL, en registros, en `toString()` ni en la auditoría. Todo DTO con `pin` sobrescribe `toString()` con `pin=***`.
- La caja decide el rol (ENCARGADO o CAMARERO) por la sesión LAN; nunca por un campo que mande el móvil.
- Tope de cuerpo de todas las rutas nuevas: `LIMITE_CUERPO_ENVIO` (32 KiB). Nota de anular: 140 caracteres como máximo.
- Los casos de uso no cambian su lógica para la tablet: el actor por llamada es un parámetro opcional `por: Actor? = null` (patrón de `AbrirCuentaMesa`).
- Cobrar no existe en el móvil (ADR 0002).
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, la suite entera en debug y release (`./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest`) sin fallos.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- No leer `keystore.properties` ni credenciales; no imprimir números de serie de dispositivos.

---

## Mapa de ficheros

| Fichero | Qué cambia | Tarea |
|---|---|---|
| `application/cuenta/Pedir.kt` | `por: Actor?` en `MarcharPase` y `PedirPrecuenta` | 1 |
| `application/cuenta/Anular.kt` | `por: Actor?` y `encargado: String?` en `AnularLinea`, `Invitar` y `AnularCuenta` | 1 |
| `application/cuenta/AbrirCuenta.kt` | `por: Actor?` en `AbrirCuentaBarra` | 1 |
| `application/gestion/Agotados.kt` | `por: Actor?` y `esEncargado` en `MarcarAgotado` y `QuitarAgotado` | 1 |
| `application/gestion/Pin.kt` | `por: Actor?` en `AutorizarEncargado` | 1 |
| `data/lan/Mensajes.kt`, `MensajesComanda.kt` | `rol` en `SesionDto`, `esperaMs` en `ErrorDto`, DTOs de órdenes | 2 |
| `data/lan/RutasLan.kt`, `CasosComanda.kt` | rutas nuevas, errores nuevos, rol | 2 |
| `data/lan/cliente/ClienteLan.kt`, `ErrorComandera.kt`, `ServicioComandera.kt` | llamadas nuevas, tipos de error nuevos | 3 |
| `application/pantalla/Puertos.kt`, `Locales.kt` | `conectado` y `autorizaSinPin()` | 4 |
| `data/lan/cliente/PuertosRemotos.kt` | órdenes remotas, traducción de errores, `conectado`, agotados al momento | 4 |
| `ui/core/cuenta/CuentaViewModel.kt` | `ocupado`, menores 1 y 2 | 5 |
| `ui/core/cuenta/DialogosCuenta.kt`, `ui/core/sala/SalaPantalla.kt` | `DialogoInvitar` con `pidePin`; `ListaBarra` y `DialogoNombre` internos | 6 |
| `ui/comandera/SalaMovil.kt` | pestaña Barra | 6 |
| `ui/comandera/CuentaMovil.kt` | hoja con marchar, `DialogoLinea`, «⋮ Cuenta», ⚠, agotados, sin red; menores 5 y 6 | 7 |
| `ui/comandera/ComanderaPantallas.kt`, `data/lan/MapeosLan.kt`, docs | menores 3, 7, 8 y 9; `api.md`, `runbook.md` | 8 |

(Todas las rutas de código bajo `app/src/main/java/es/laterraza/tpv/`; las pruebas, bajo `app/src/test/java/es/laterraza/tpv/`.)

---

### Task 1: Casos de uso con actor por llamada y encargado de la sesión

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/application/cuenta/Pedir.kt` (`MarcharPase`, `PedirPrecuenta`)
- Modify: `app/src/main/java/es/laterraza/tpv/application/cuenta/Anular.kt` (`AnularLinea`, `Invitar`, `AnularCuenta`, `siHay`)
- Modify: `app/src/main/java/es/laterraza/tpv/application/cuenta/AbrirCuenta.kt` (`AbrirCuentaBarra`)
- Modify: `app/src/main/java/es/laterraza/tpv/application/gestion/Agotados.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/application/gestion/Pin.kt` (`AutorizarEncargado`, `verificar`)
- Test: `app/src/test/java/es/laterraza/tpv/application/cuenta/ActorPorLlamadaTest.kt` (nuevo)

**Interfaces:**
- Produces (las usan las tareas 2 y 4):
  - `MarcharPase.invoke(cuentaId: String, version: Long, paseId: String, por: Actor? = null): Cuenta`
  - `PedirPrecuenta.invoke(cuentaId: String, version: Long, por: Actor? = null): Precuenta`
  - `AnularLinea.invoke(cuentaId, version, lineaId, motivoId, nota, pin: String?, por: Actor? = null, encargado: String? = null): Cuenta`
  - `Invitar.invoke(cuentaId, version, lineaId, motivo, pin: String?, por: Actor? = null, encargado: String? = null): Cuenta`
  - `AnularCuenta.invoke(cuentaId, version, motivoId, nota, pin: String?, por: Actor? = null, encargado: String? = null): Cuenta`
  - `AbrirCuentaBarra.invoke(nombre: String, por: Actor? = null): Cuenta`
  - `MarcarAgotado.invoke(productoId: String, nombre: String, por: Actor? = null, esEncargado: Boolean = false)`
  - `QuitarAgotado.invoke(productoId: String, nombre: String, por: Actor? = null, esEncargado: Boolean = false)`
  - `AutorizarEncargado.invoke(pin: String, por: Actor? = null): String`
- `MarcarServida` no cambia: no audita ni guarda actor.

**Reglas:**
- `por == null` → todo como hoy (la tablet no cambia ni una llamada).
- `encargado != null` → es el id del empleado ENCARGADO de la sesión LAN, que autoriza sin PIN: `autorizadoPor = encargado ?: autorizar.siHay(pin, por)`. El PIN, si llega, se ignora.
- Agotados: con `por == null`, el permiso es el de hoy (`puedeMarcarAgotado(sesion, ajustes)`). Con `por != null` (LAN), el permiso es `esEncargado || ajustes.valor(Ajuste.CAMAREROS_MARCAN_AGOTADO) == "1"`: la sesión de encargado de la tablet nunca da permiso a un móvil. El actor del registro y de la auditoría es `por ?: sesion.actor()`.
  - Ruling: la spec dice «solo ENCARGADO»; se respeta además el ajuste existente «los camareros marcan agotados», que en la tablet ya da ese permiso a cualquiera. Así el móvil se comporta como la tablet.
- `AutorizarEncargado`: el evento `PIN_FALLIDO` se registra con `por ?: sesion.actor()`.

- [ ] **Step 1: Write the failing tests**

```kotlin
package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ActorPorLlamadaTest {

    private val e = Escenario()
    private val movil = Actor("emp-paco", "dev-1")

    private suspend fun mesaEnviada(): String {
        val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        val v1 = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", 1)
        val v2 = e.anadir(c.id, v1.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", 1)
        e.enviar(c.id, v2.version)
        return c.id
    }

    @Test
    fun `anular desde el móvil con PIN apunta al empleado del móvil`() = runTest {
        e.almacenPin.pin = "0000"
        val id = mesaEnviada()
        val c = e.cuenta(id)
        val linea = c.lineas.first()
        e.anularLinea(id, c.version, linea.id, Ejemplos.MOTIVOS.first().id, null, "0000", por = movil)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.LINEA_ANULADA }
        assertEquals("emp-paco", ev.empleadoId)
        assertEquals("dev-1", ev.dispositivoId)
        assertEquals(SesionEncargado.ENCARGADO_ID, ev.datos["autorizadoPor"])
        assertTrue(ev.datos.values.none { it.contains("0000") })
    }

    @Test
    fun `un encargado de la sesión autoriza sin PIN`() = runTest {
        val id = mesaEnviada()
        val c = e.cuenta(id)
        val linea = c.lineas.first()
        e.invitar(id, c.version, linea.id, "Cliente habitual", pin = null, por = movil, encargado = "emp-jefa")
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.INVITACION }
        assertEquals("emp-jefa", ev.datos["autorizadoPor"])
        assertEquals("emp-paco", ev.empleadoId)
    }

    @Test
    fun `sin PIN ni encargado sigue haciendo falta el PIN`() = runTest {
        val id = mesaEnviada()
        val c = e.cuenta(id)
        assertThrows(ErrorCuenta.PinNecesario::class.java) {
            kotlinx.coroutines.runBlocking { e.anularCuenta(id, c.version, Ejemplos.MOTIVOS.first().id, null, null, por = movil) }
        }
    }

    @Test
    fun `un PIN fallido desde el móvil queda a nombre del empleado del móvil`() = runTest {
        e.almacenPin.pin = "0000"
        runCatching { e.autorizar("9999", por = movil) }
        assertEquals("emp-paco", e.auditoria.eventos.single { it.tipo == TipoEvento.PIN_FALLIDO }.empleadoId)
    }

    @Test
    fun `marchar, precuenta y barra apuntan al empleado del móvil`() = runTest {
        e.configurarCaja()
        val id = mesaEnviada()
        val c = e.cuenta(id)
        val marchada = e.marchar(id, c.version, Ejemplos.SEGUNDOS.id, por = movil)
        assertTrue(marchada.lineas.all { it.estado == EstadoLinea.MARCHADA })
        val p = e.precuenta(id, marchada.version, por = movil)
        assertEquals("emp-paco", e.trabajos.flujo.value.last().empleadoId)
        assertEquals(id, p.cuenta.id)
        val barra = e.abrirBarra("Luis", por = movil)
        assertEquals("emp-paco", barra.abiertaPor.empleadoId)
    }

    @Test
    fun `desde la LAN, un camarero no marca agotados aunque la tablet tenga abierta la sesión de encargado`() = runTest {
        e.sesion.abrir()
        assertThrows(ErrorCuenta.SinPermiso::class.java) {
            kotlinx.coroutines.runBlocking { e.marcarAgotado(Ejemplos.CANA.id, "Caña", por = movil, esEncargado = false) }
        }
        e.marcarAgotado(Ejemplos.CANA.id, "Caña", por = movil, esEncargado = true)
        assertEquals("emp-paco", e.agotados.todos.value.single().marcadoPor)
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "1")
        e.quitarAgotado(Ejemplos.CANA.id, "Caña", por = movil, esEncargado = false)
    }
}
```

Nota para el implementador: los nombres de campos de `TrabajoImpresion` (`empleadoId`), de `Cuenta` (`abiertaPor`), de `Agotado` (`marcadoPor`) y de `EventoAuditoria` (`empleadoId`, `dispositivoId`, `datos`) son los que se usan hoy; si alguno difiere, usa el nombre real del dominio sin cambiar el modelo. Si `e.anadir` no tiene esa firma, usa la que tenga (`AnadirLinea.invoke`).

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*ActorPorLlamadaTest*'`
Expected: FAIL de compilación (parámetros `por`, `encargado` y `esEncargado` no existen).

- [ ] **Step 3: Implement**

`Pedir.kt`:

```kotlin
class MarcharPase @Inject constructor(
    private val editor: EditorCuenta,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    /** [por] es el empleado del móvil cuando la orden llega por la red; si no, el de la tablet. */
    suspend operator fun invoke(cuentaId: String, version: Long, paseId: String, por: Actor? = null): Cuenta =
        editor.editar(cuentaId, version) { it.marcharPase(paseId, reloj.ahora(), por ?: actor, ids::nuevo) }
}
```

En `PedirPrecuenta.invoke(cuentaId, version, por: Actor? = null)`, usa `(por ?: actor).empleadoId` en `TrabajoImpresion.deCaja`.

`AbrirCuenta.kt`: `AbrirCuentaBarra.invoke(nombre: String, por: Actor? = null)` y `Cuenta.deBarra(..., por ?: actor)`.

`Anular.kt`:

```kotlin
/**
 * Con PIN, se comprueba antes de tocar la cuenta y fuera de la transacción: el
 * fallo queda en la auditoría aunque el caso termine con error. Devuelve quién autorizó.
 */
private suspend fun AutorizarEncargado.siHay(pin: String?, por: Actor?): String? = pin?.let { this(it, por) }
```

En `AnularLinea`, `Invitar` y `AnularCuenta`, añade `por: Actor? = null, encargado: String? = null` al final de `invoke`; dentro:

```kotlin
val quien = por ?: actor
// Un encargado con sesión en el móvil autoriza él mismo (spec de la entrega 3, §3.2).
val autorizadoPor = encargado ?: autorizar.siHay(pin, por)
```

y sustituye cada uso de `actor` dentro del `invoke` por `quien` (en `cuenta.anularLinea(...)`, `cuenta.anular(...)` y en `evento(ids, ts, quien, ...)`).

`Pin.kt`: `verificar(pin, almacen, sesion, auditoria, reloj, ids, por: Actor? = null)` registra `PIN_FALLIDO` con `por ?: sesion.actor()`; `AutorizarEncargado.invoke(pin: String, por: Actor? = null)` se lo pasa. `ComprobarPin` y `CambiarPin` no cambian.

`Agotados.kt`:

```kotlin
/** Desde la red, la sesión de encargado de la tablet no cuenta: decide el rol del empleado del móvil. */
private suspend fun exigirPermisoAgotado(sesion: SesionEncargado, ajustes: AjustesRepository, por: Actor?, esEncargado: Boolean) {
    val puede = if (por == null) puedeMarcarAgotado(sesion, ajustes)
    else esEncargado || ajustes.valor(Ajuste.CAMAREROS_MARCAN_AGOTADO) == "1"
    if (!puede) throw ErrorCuenta.SinPermiso("marcar agotados")
}
```

`MarcarAgotado.invoke(productoId, nombre, por: Actor? = null, esEncargado: Boolean = false)` y lo mismo en `QuitarAgotado`; `val actor = por ?: sesion.actor()`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*ActorPorLlamadaTest*' --tests '*Anular*' --tests '*Agotado*' --tests '*Pin*'`
Expected: PASS.

- [ ] **Step 5: Full suite and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
git add app/src/main/java/es/laterraza/tpv/application app/src/test/java/es/laterraza/tpv/application/cuenta/ActorPorLlamadaTest.kt
git commit -m "Casos de uso: actor por llamada y encargado de la sesión" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Rutas de la caja para el resto de órdenes

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/data/lan/Mensajes.kt` (`SesionDto.rol`, `ErrorDto.esperaMs`)
- Modify: `app/src/main/java/es/laterraza/tpv/data/lan/MensajesComanda.kt` (DTOs de órdenes)
- Modify: `app/src/main/java/es/laterraza/tpv/data/lan/CasosComanda.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/lan/RutasLan.kt`
- Modify: el módulo de Hilt que construye `CasosComanda`, si no lo inyecta solo (`@Inject constructor` ya lo hace)
- Test: `app/src/test/java/es/laterraza/tpv/data/lan/RutasOrdenesTest.kt` (nuevo; copia la preparación de `RutasComandaTest`)
- Modify: `app/src/test/java/es/laterraza/tpv/data/lan/RutasComandaTest.kt` y `RutasLanTest.kt` (constructor de `CasosComanda`)

**Interfaces:**
- Consumes (tarea 1): las firmas con `por`, `encargado` y `esEncargado`.
- Produces (tarea 3): rutas y DTOs exactos:

```kotlin
@Serializable data class AbrirBarraDto(val nombre: String)
@Serializable data class VersionDto(val version: Long)
@Serializable data class MarcharDto(val version: Long, val paseId: String)
@Serializable data class AnularDto(val version: Long, val motivoId: String, val nota: String? = null, val pin: String? = null) {
    override fun toString() = "AnularDto(version=$version, motivoId=$motivoId, nota=$nota, pin=***)"
}
@Serializable data class InvitarDto(val version: Long, val motivo: String, val pin: String? = null) {
    override fun toString() = "InvitarDto(version=$version, motivo=$motivo, pin=***)"
}
```

- `SesionDto` gana `val rol: String = "CAMARERO"` (último campo, con valor por defecto: una sesión guardada sin él sigue leyéndose). `toString()` lo incluye.
- `ErrorDto` gana `val esperaMs: Long? = null` (solo con `bloqueado`).

| Ruta | Cuerpo | Respuesta |
|---|---|---|
| `POST /barra/abrir` | `AbrirBarraDto` | `CuentaDto` |
| `POST /cuentas/{id}/marchar` | `MarcharDto` | `CuentaDto` |
| `POST /cuentas/{id}/precuenta` | `VersionDto` | `CuentaDto` |
| `POST /cuentas/{id}/lineas/{lineaId}/servir` | `VersionDto` | `CuentaDto` |
| `POST /cuentas/{id}/lineas/{lineaId}/anular` | `AnularDto` | `CuentaDto` |
| `POST /cuentas/{id}/lineas/{lineaId}/invitar` | `InvitarDto` | `CuentaDto` |
| `POST /cuentas/{id}/anular` | `AnularDto` | `CuentaDto` |
| `POST /productos/{id}/agotado` | — | `OkDto` |
| `DELETE /productos/{id}/agotado` | — | `OkDto` |

Errores nuevos en `respuestaDe` (antes de la rama genérica `is ErrorCuenta`):

| Error | HTTP | `error` |
|---|---|---|
| `ErrorCuenta.CuentaModificada` | 409 | `cuenta_cambiada` |
| `ErrorCuenta.PinNecesario` | 403 | `pin_necesario` |
| `ErrorCuenta.PinSinCrear` | 409 | `pin_sin_crear` |
| `ErrorCuenta.SinPermiso` | 403 | `sin_permiso` |
| `ErrorCuenta.PinBloqueado` | 423 | `bloqueado`, con `esperaMs = e.esperaMs` |

**Reglas:**
- Cada ruta llama a `call.actor(casos)` y además obtiene el rol: `casos.esEncargado(actor.empleadoId)`, con `suspend fun esEncargado(id: String) = repoEmpleados.empleado(id)?.rol == RolEmpleado.ENCARGADO` en `CasosLan`.
- `encargado = actor.empleadoId.takeIf { esEncargado }`.
- Nota de anular: si `nota` pasa de 140 caracteres → `ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("nota", "Como mucho 140 letras")))` (400 `datos`).
- Agotado: el nombre sale de `casos.comanda.carta.ahora().completa.productos`; si no existe → `ErrorCuenta.NoEncontrado("ese plato")`.
- `POST /session` devuelve `rol` (`ENCARGADO` o `CAMARERO`).
- `CasosComanda` gana: `abrirBarra: AbrirCuentaBarra`, `marchar: MarcharPase`, `precuenta: PedirPrecuenta`, `servir: MarcarServida`, `anularLinea: AnularLinea`, `invitar: Invitar`, `anularCuenta: AnularCuenta`, `marcarAgotado: MarcarAgotado`, `quitarAgotado: QuitarAgotado`.

- [ ] **Step 1: Write the failing tests** (`RutasOrdenesTest.kt`; preparación igual que `RutasComandaTest`, con `CasosComanda` completo y una segunda sesión para el encargado)

```kotlin
// Preparación: copia de RutasComandaTest (Escenario, CasosLan, paco, prueba{}, credenciales()).
// Añade en la preparación: e.almacenPin.pin = "0000" y e.configurarCaja().

private suspend fun ApplicationTestBuilder.mesaEnviada(token: String, sesion: String): CuentaDto {
    val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
    val v1 = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", 1)
    e.enviar(c.id, v1.version)
    return JSON_LAN.decodeFromString(CuentaDto.serializer(), client.get("/lan/v1/cuentas/${c.id}") { credenciales(token, sesion) }.bodyAsText())
}

@Test
fun `marchar devuelve la cuenta y repetir con la versión vieja da cuenta_cambiada`() = prueba { token, sesion ->
    val c = mesaEnviada(token, sesion)
    val r = client.post("/lan/v1/cuentas/${c.id}/marchar") {
        credenciales(token, sesion); contentType(ContentType.Application.Json)
        setBody("""{"version":${c.version},"paseId":"${Ejemplos.SEGUNDOS.id}"}""")
    }
    assertEquals(HttpStatusCode.OK, r.status)
    val otra = client.post("/lan/v1/cuentas/${c.id}/marchar") {
        credenciales(token, sesion); contentType(ContentType.Application.Json)
        setBody("""{"version":${c.version},"paseId":"${Ejemplos.SEGUNDOS.id}"}""")
    }
    assertEquals(HttpStatusCode.Conflict, otra.status)
    assertTrue(otra.bodyAsText().contains("cuenta_cambiada"))
}

@Test
fun `anular algo enviado sin PIN da pin_necesario, con PIN malo pin y con el bueno la cuenta`() = prueba { token, sesion ->
    val c = mesaEnviada(token, sesion)
    val l = c.lineas.first().id
    fun cuerpo(pin: String?) = """{"version":${c.version},"motivoId":"${Ejemplos.MOTIVOS.first().id}"${pin?.let { ",\"pin\":\"$it\"" } ?: ""}}"""
    val sin = client.post("/lan/v1/cuentas/${c.id}/lineas/$l/anular") { credenciales(token, sesion); contentType(ContentType.Application.Json); setBody(cuerpo(null)) }
    assertEquals(HttpStatusCode.Forbidden, sin.status); assertTrue(sin.bodyAsText().contains("pin_necesario"))
    val malo = client.post("/lan/v1/cuentas/${c.id}/lineas/$l/anular") { credenciales(token, sesion); contentType(ContentType.Application.Json); setBody(cuerpo("9999")) }
    assertEquals(HttpStatusCode.Forbidden, malo.status); assertTrue(malo.bodyAsText().contains("\"pin\""))
    val bueno = client.post("/lan/v1/cuentas/${c.id}/lineas/$l/anular") { credenciales(token, sesion); contentType(ContentType.Application.Json); setBody(cuerpo("0000")) }
    assertEquals(HttpStatusCode.OK, bueno.status)
    assertTrue(e.auditoria.eventos.none { ev -> ev.datos.values.any { it.contains("0000") || it.contains("9999") } })
}

@Test
fun `el encargado con sesión en el móvil invita sin PIN`() = prueba { token, _ ->
    val s = client.post("/lan/v1/session") {
        header(HttpHeaders.Authorization, "Bearer $token"); contentType(ContentType.Application.Json)
        setBody("""{"empleadoId":"${SesionEncargado.ENCARGADO_ID}","pin":"0000"}""")
    }
    val dto = JSON_LAN.decodeFromString(SesionDto.serializer(), s.bodyAsText())
    assertEquals("ENCARGADO", dto.rol)
    val c = mesaEnviada(token, dto.token)
    val r = client.post("/lan/v1/cuentas/${c.id}/lineas/${c.lineas.first().id}/invitar") {
        credenciales(token, dto.token); contentType(ContentType.Application.Json)
        setBody("""{"version":${c.version},"motivo":"Cumpleaños"}""")
    }
    assertEquals(HttpStatusCode.OK, r.status)
}

@Test
fun `un camarero no marca agotados; el encargado sí`() = prueba { token, sesion ->
    val r = client.post("/lan/v1/productos/${Ejemplos.CANA.id}/agotado") { credenciales(token, sesion) }
    assertEquals(HttpStatusCode.Forbidden, r.status); assertTrue(r.bodyAsText().contains("sin_permiso"))
}

@Test
fun `precuenta deja trabajo de impresión y la barra se abre a nombre del camarero`() = prueba { token, sesion ->
    val c = mesaEnviada(token, sesion)
    val r = client.post("/lan/v1/cuentas/${c.id}/precuenta") { credenciales(token, sesion); contentType(ContentType.Application.Json); setBody("""{"version":${c.version}}""") }
    assertEquals(HttpStatusCode.OK, r.status)
    assertTrue(e.trabajos.flujo.value.any { it.tipo == TipoTrabajo.PRECUENTA })
    val b = client.post("/lan/v1/barra/abrir") { credenciales(token, sesion); contentType(ContentType.Application.Json); setBody("""{"nombre":"Luis"}""") }
    assertEquals(HttpStatusCode.OK, b.status)
}

@Test
fun `una nota de más de 140 da datos`() = prueba { token, sesion ->
    val c = mesaEnviada(token, sesion)
    val r = client.post("/lan/v1/cuentas/${c.id}/anular") {
        credenciales(token, sesion); contentType(ContentType.Application.Json)
        setBody("""{"version":${c.version},"motivoId":"${Ejemplos.MOTIVOS.first().id}","nota":"${"x".repeat(141)}","pin":"0000"}""")
    }
    assertEquals(HttpStatusCode.BadRequest, r.status)
}
```

Añade también: `servir` devuelve 200 y la línea `SERVIDA`; un `bloqueado` (5 PIN malos) lleva `esperaMs`.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*RutasOrdenesTest*'`
Expected: FAIL (404 en las rutas nuevas; `rol` y `esperaMs` no existen).

- [ ] **Step 3: Implement**

En `RutasLan.kt`, dentro del mismo bloque autenticado que `/cuentas/{id}/enviar`, con este patrón para cada ruta:

```kotlin
post("/cuentas/{id}/lineas/{lineaId}/anular") {
    val actor = call.actor(casos)
    val p = call.recibir<AnularDto>(LIMITE_CUERPO_ENVIO)
    exigirNota(p.nota)
    val c = casos.comanda.anularLinea(
        call.parameters["id"].orEmpty(), p.version, call.parameters["lineaId"].orEmpty(),
        p.motivoId, p.nota, p.pin, por = actor, encargado = casos.encargadoDe(actor),
    )
    call.respond(c.aDto())
}
```

con, en `CasosLan`:

```kotlin
/** El id del empleado si es encargado: autoriza él mismo sin PIN (spec de la entrega 3, §3.2). */
suspend fun encargadoDe(actor: Actor): String? = actor.empleadoId.takeIf { esEncargado(it) }
suspend fun esEncargado(id: String): Boolean = repoEmpleados.empleado(id)?.rol == RolEmpleado.ENCARGADO
```

y en `RutasLan.kt`:

```kotlin
private const val NOTA_MAXIMA = 140

private fun exigirNota(nota: String?) {
    if (nota != null && nota.length > NOTA_MAXIMA) {
        throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("nota", "Como mucho 140 letras")))
    }
}
```

`precuenta` responde `casos.comanda.precuenta(...).cuenta.aDto()`. Agotados:

```kotlin
post("/productos/{id}/agotado") {
    val actor = call.actor(casos)
    val id = call.parameters["id"].orEmpty()
    casos.comanda.marcarAgotado(id, casos.comanda.nombrePlato(id), por = actor, esEncargado = casos.esEncargado(actor.empleadoId))
    call.respond(OkDto())
}
```

con `suspend fun nombrePlato(id: String): String = carta.ahora().completa.productos.firstOrNull { it.id == id }?.nombre ?: throw ErrorCuenta.NoEncontrado("ese plato")` en `CasosComanda`.

En `respuestaDe` añade, antes de `is ErrorCuenta ->`:

```kotlin
is ErrorCuenta.CuentaModificada -> r(HttpStatusCode.Conflict, "cuenta_cambiada", e.message.orEmpty())
is ErrorCuenta.PinNecesario -> r(HttpStatusCode.Forbidden, "pin_necesario", e.message.orEmpty())
is ErrorCuenta.PinSinCrear -> r(HttpStatusCode.Conflict, "pin_sin_crear", e.message.orEmpty())
is ErrorCuenta.SinPermiso -> r(HttpStatusCode.Forbidden, "sin_permiso", e.message.orEmpty())
```

y cambia la línea de `PinBloqueado` para llevar `esperaMs` (amplía `r(...)` con un parámetro `esperaMs: Long? = null`). En `POST /session`, rellena `rol = if (casos.esEncargado(s.empleadoId)) "ENCARGADO" else "CAMARERO"` en el `SesionDto` que devuelve.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*Rutas*'`
Expected: PASS.

- [ ] **Step 5: Full suite and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
git add app/src/main/java/es/laterraza/tpv/data/lan app/src/test/java/es/laterraza/tpv/data/lan
git commit -m "Caja: rutas LAN para el resto de órdenes de la cuenta" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Cliente del móvil para las órdenes nuevas

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/data/lan/cliente/ErrorComandera.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/lan/cliente/ClienteLan.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/lan/cliente/ServicioComandera.kt`
- Modify (fakes): `app/src/test/java/es/laterraza/tpv/data/lan/cliente/PuertosRemotosTest.kt`, `app/src/test/java/es/laterraza/tpv/ui/comandera/ComanderaViewModelTest.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/lan/cliente/ClienteComandaTest.kt`

**Interfaces:**
- Consumes (tarea 2): rutas y DTOs.
- Produces (tarea 4):

```kotlin
enum class TipoErrorComandera {
    SIN_CONEXION, CAJA_DISTINTA, REVOCADO, SESION, RECHAZO, MESA_OCUPADA, CUENTA_CERRADA, NO_DISPONIBLE,
    CUENTA_CAMBIADA, PIN, PIN_NECESARIO, BLOQUEADO, PIN_SIN_CREAR, SIN_PERMISO,
}

/** [ref]: cuenta abierta (`MESA_OCUPADA`) o línea rechazada (`NO_DISPONIBLE`). [esperaMs]: solo con `BLOQUEADO`. */
class ErrorComandera(val tipo: TipoErrorComandera, mensaje: String, val ref: String? = null, val esperaMs: Long? = null) : Exception(mensaje)
```

En `ServicioComandera` (y `ServicioComanderaLan`, con el mismo patrón `datosIO().let { clienteDe(it).x(it.token, s.token, ...) }`):

```kotlin
suspend fun abrirBarra(s: SesionDto, nombre: String): CuentaDto
suspend fun marchar(s: SesionDto, id: String, version: Long, paseId: String): CuentaDto
suspend fun precuenta(s: SesionDto, id: String, version: Long): CuentaDto
suspend fun servir(s: SesionDto, id: String, version: Long, lineaId: String): CuentaDto
suspend fun anularLinea(s: SesionDto, id: String, version: Long, lineaId: String, motivoId: String, nota: String?, pin: String?): CuentaDto
suspend fun invitar(s: SesionDto, id: String, version: Long, lineaId: String, motivo: String, pin: String?): CuentaDto
suspend fun anularCuenta(s: SesionDto, id: String, version: Long, motivoId: String, nota: String?, pin: String?): CuentaDto
suspend fun agotado(s: SesionDto, productoId: String, agotado: Boolean)
```

y en `ClienteLan` las mismas con `(token: String, sesion: String, ...)` delante.

- [ ] **Step 1: Write the failing tests** (en `ClienteComandaTest`, con el servidor de pruebas que ya usa ese fichero)

```kotlin
@Test
fun `los errores nuevos llegan con su tipo`() = runTest {
    // El servidor de prueba responde, según la ruta, cada ErrorDto: cuenta_cambiada, pin, pin_necesario,
    // bloqueado (esperaMs = 120000), pin_sin_crear y sin_permiso.
    val e = assertThrows(ErrorComandera::class.java) { runBlocking { cliente.marchar("t", "s", "c1", 3, "p") } }
    assertEquals(TipoErrorComandera.CUENTA_CAMBIADA, e.tipo)
    val b = assertThrows(ErrorComandera::class.java) { runBlocking { cliente.anularLinea("t", "s", "c1", 3, "l1", "m", null, "1111") } }
    assertEquals(TipoErrorComandera.BLOQUEADO, b.tipo)
    assertEquals(120_000L, b.esperaMs)
}

@Test
fun `anular manda el PIN en el cuerpo y nunca en la URL`() = runTest {
    cliente.anularLinea("t", "s", "c1", 3, "l1", "m1", "nota", "4321")
    val pedida = peticiones.single()
    assertFalse(pedida.url.contains("4321"))
    assertTrue(pedida.cuerpo.contains("\"pin\":\"4321\""))
}
```

Adapta el servidor y la captura de peticiones al arnés que ya tiene `ClienteComandaTest` (mismo motor y misma huella que hoy).

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*ClienteComandaTest*'`
Expected: FAIL de compilación.

- [ ] **Step 3: Implement**

En `ClienteLan.llamar`, amplía el `when`:

```kotlin
"cuenta_cambiada" -> TipoErrorComandera.CUENTA_CAMBIADA
"pin" -> TipoErrorComandera.PIN
"pin_necesario" -> TipoErrorComandera.PIN_NECESARIO
"bloqueado" -> TipoErrorComandera.BLOQUEADO
"pin_sin_crear" -> TipoErrorComandera.PIN_SIN_CREAR
"sin_permiso" -> TipoErrorComandera.SIN_PERMISO
```

y pasa `esperaMs = err?.esperaMs` al construir `ErrorComandera`. Cada llamada nueva sigue el patrón de `enviar`:

```kotlin
suspend fun anularLinea(token: String, sesion: String, id: String, version: Long, lineaId: String, motivoId: String, nota: String?, pin: String?): CuentaDto = llamar({
    http.post(url("/cuentas/$id/lineas/$lineaId/anular")) {
        credenciales(token, sesion)
        contentType(ContentType.Application.Json)
        setBody(AnularDto(version, motivoId, nota, pin))
    }
}) { it.body() }

suspend fun agotado(token: String, sesion: String, productoId: String, agotado: Boolean) {
    llamar({
        if (agotado) http.post(url("/productos/$productoId/agotado")) { credenciales(token, sesion) }
        else http.delete(url("/productos/$productoId/agotado")) { credenciales(token, sesion) }
    }) { }
}
```

Implementa los métodos nuevos en los fakes de `ServicioComandera` de las pruebas (`PuertosRemotosTest`, `ComanderaViewModelTest`): por defecto `error("no usado")`, salvo donde la tarea 4 los necesite.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*Cliente*' --tests '*Servicio*'`
Expected: PASS.

- [ ] **Step 5: Full suite and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
git add app/src/main/java/es/laterraza/tpv/data/lan/cliente app/src/test/java/es/laterraza/tpv
git commit -m "Comandera: cliente para el resto de órdenes" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Puertos remotos: órdenes, errores, conexión y rol

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/application/pantalla/Puertos.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/application/pantalla/Locales.kt`
- Modify: `app/src/main/java/es/laterraza/tpv/data/lan/cliente/PuertosRemotos.kt`
- Test: `app/src/test/java/es/laterraza/tpv/data/lan/cliente/PuertosRemotosTest.kt`

**Interfaces:**
- Consumes (tarea 3): métodos de `ServicioComandera` y `ErrorComandera`.
- Produces (tareas 5 a 7), en `PuertoCuenta`:

```kotlin
/** Si hay conexión con la caja. En la tablet, siempre verdadero. */
val conectado: StateFlow<Boolean>

/** Verdadero si quien tiene la sesión es encargado: anular e invitar no piden PIN. En la tablet, falso. */
fun autorizaSinPin(): Boolean
```

- `PuertoCuentaLocal`: `override val conectado = MutableStateFlow(true).asStateFlow()` y `override fun autorizaSinPin() = false`.
- `SesionRemota` gana `val conectado: StateFlow<Boolean>` (empieza en `true`; pasa a `true` tras cualquier `llamar` correcto y a `false` con `SIN_CONEXION`) y `fun esEncargado(): Boolean = sesion()?.rol == "ENCARGADO"`.
- `PuertoCuentaRemoto.conectado = sr.conectado`; `autorizaSinPin() = sr.esEncargado()`.
- `CartaVigente.puedeMarcarAgotado` en el móvil: `sr.esEncargado()` (al mapear la carta en el sondeo: `aDominio().copy(puedeMarcarAgotado = sr.esEncargado())`).
- `PuertoSalaRemoto.abrirBarra(nombre)` llama a `abrirBarra` y traduce los errores con `ErrorCuenta.TransicionInvalida(mensaje)`.

**Traducción de errores de las órdenes directas** (función privada de `PuertoCuentaRemoto`):

```kotlin
private const val SIN_RED_ORDEN = "Sin conexión con la caja: inténtalo cuando vuelva"

/** Ejecuta una orden directa: publica la cuenta devuelta y traduce los errores a los de la tablet. */
private suspend fun orden(c: Cuenta, llamada: suspend ServicioComandera.(SesionDto) -> CuentaDto): Cuenta {
    val nueva = try {
        sr.llamar(llamada).dominioSeguro()
    } catch (e: ErrorComandera) {
        throw when (e.tipo) {
            TipoErrorComandera.PIN -> ErrorCuenta.PinIncorrecto()
            TipoErrorComandera.PIN_NECESARIO -> ErrorCuenta.PinNecesario()
            TipoErrorComandera.BLOQUEADO -> ErrorCuenta.PinBloqueado(e.esperaMs ?: 60_000L)
            TipoErrorComandera.PIN_SIN_CREAR -> ErrorCuenta.PinSinCrear()
            TipoErrorComandera.CUENTA_CERRADA -> ErrorCuenta.CuentaCerrada(EstadoCuenta.COBRADA)
            TipoErrorComandera.CUENTA_CAMBIADA -> {
                // Se trae la cuenta de ahora para que la hoja enseñe lo que ha cambiado.
                val actual = runCatching { sr.llamar { cuenta(it, c.id) }.dominioSeguro() }.getOrNull()
                actual?.let { publicar(it) }
                ErrorCuenta.CuentaModificada(c.version, actual?.version ?: c.version)
            }
            TipoErrorComandera.SIN_CONEXION -> ErrorCuenta.TransicionInvalida(SIN_RED_ORDEN)
            else -> ErrorCuenta.TransicionInvalida(e.message.orEmpty())
        }
    }
    publicar(nueva)
    return nueva
}
```

Las órdenes:

```kotlin
override suspend fun marchar(c: Cuenta, paseId: String) = orden(c) { marchar(it, c.id, c.version, paseId) }
override suspend fun servir(c: Cuenta, lineaId: String) = orden(c) { servir(it, c.id, c.version, lineaId) }
override suspend fun precuenta(c: Cuenta) = orden(c) { precuenta(it, c.id, c.version) }
override suspend fun anularLinea(c: Cuenta, lineaId: String, motivoId: String, nota: String?, pin: String?) =
    orden(c) { anularLinea(it, c.id, c.version, lineaId, motivoId, nota, pin) }
override suspend fun invitar(c: Cuenta, lineaId: String, motivo: String, pin: String?) =
    orden(c) { invitar(it, c.id, c.version, lineaId, motivo, pin) }
override suspend fun anularCuenta(c: Cuenta, motivoId: String, nota: String?, pin: String?) =
    orden(c) { anularCuenta(it, c.id, c.version, motivoId, nota, pin) }
```

**Importante:** la `c` que llega al puerto remoto es la mezcla de la cuenta del Core con el borrador. La versión es la del Core (así la construye `mezclar`), y las órdenes directas solo actúan sobre líneas que ya están en la caja: no hay que filtrar nada.

**Agotados al momento:** `observarCarta()` pasa a ser `merge(carta, cartaLocal)` donde `cartaLocal = MutableSharedFlow<CartaVigente>(extraBufferCapacity = 1)`. Tras marcar o quitar con éxito:

```kotlin
override suspend fun marcarAgotado(p: Producto) = cambiarAgotado(p, true)
override suspend fun quitarAgotado(p: Producto) = cambiarAgotado(p, false)

private suspend fun cambiarAgotado(p: Producto, agotado: Boolean) {
    try {
        sr.llamar { agotado(it, p.id, agotado) }
    } catch (e: ErrorComandera) {
        throw ErrorCuenta.TransicionInvalida(if (e.tipo == TipoErrorComandera.SIN_CONEXION) SIN_RED_ORDEN else e.message.orEmpty())
    }
    ultimaCarta?.let { v ->
        val nueva = v.copy(agotados = if (agotado) v.agotados + p.id else v.agotados - p.id)
        ultimaCarta = nueva
        cartaLocal.emit(nueva)
    }
}
```

**Menor 4:** `olvidarBorradores()` pone también `ultimaReferencia = null`.

- [ ] **Step 1: Write the failing tests** (en `PuertosRemotosTest`, con su `ServicioComandera` falso)

```kotlin
@Test
fun `marchar publica la cuenta devuelta al momento`() = runTest {
    // El fake devuelve en marchar una cuenta con version+1 y las líneas MARCHADA.
    val c = puerto.observarCuenta("c1").first()
    val r = puerto.marchar(c, "pase-segundos")
    assertEquals(c.version + 1, r.version)
    assertEquals(r.version, puerto.observarCuenta("c1").first().version)
}

@Test
fun `cuenta_cambiada trae la cuenta de ahora y lanza CuentaModificada`() = runTest {
    servicio.errorEn["marchar"] = ErrorComandera(TipoErrorComandera.CUENTA_CAMBIADA, "cambió")
    servicio.cuentas["c1"] = cuentaDto(version = 9)
    val c = puerto.observarCuenta("c1").first()
    assertThrows(ErrorCuenta.CuentaModificada::class.java) { runBlocking { puerto.marchar(c, "p") } }
    assertEquals(9L, puerto.observarCuenta("c1").first().version)
}

@Test
fun `los errores del PIN llegan como los de la tablet`() = runTest {
    val c = puerto.observarCuenta("c1").first()
    servicio.errorEn["anularLinea"] = ErrorComandera(TipoErrorComandera.PIN_NECESARIO, "x")
    assertThrows(ErrorCuenta.PinNecesario::class.java) { runBlocking { puerto.anularLinea(c, "l1", "m", null, null) } }
    servicio.errorEn["anularLinea"] = ErrorComandera(TipoErrorComandera.BLOQUEADO, "x", esperaMs = 120_000)
    val b = assertThrows(ErrorCuenta.PinBloqueado::class.java) { runBlocking { puerto.anularLinea(c, "l1", "m", null, "1") } }
    assertEquals(120_000L, b.esperaMs)
}

@Test
fun `sin red conectado pasa a falso y vuelve con la siguiente llamada buena`() = runTest {
    servicio.sinRed = true
    runCatching { puerto.precuenta(puerto.observarCuenta("c1").first()) }
    assertFalse(puerto.conectado.value)
    servicio.sinRed = false
    puerto.precuenta(puerto.observarCuenta("c1").first())
    assertTrue(puerto.conectado.value)
}

@Test
fun `con sesión de encargado autoriza sin PIN y puede marcar agotados`() = runTest {
    sesionActual = sesionActual.copy(rol = "ENCARGADO")
    assertTrue(puerto.autorizaSinPin())
    assertTrue(puerto.observarCarta().first { it != CartaVigente.VACIA }.puedeMarcarAgotado)
}

@Test
fun `marcar agotado se ve al momento en este móvil`() = runTest {
    sesionActual = sesionActual.copy(rol = "ENCARGADO")
    val carta = puerto.observarCarta().first { it != CartaVigente.VACIA }
    val p = carta.carta.productos.first()
    val vistas = mutableListOf<CartaVigente>()
    val job = launch { puerto.observarCarta().collect { vistas += it } }
    runCurrent()
    puerto.marcarAgotado(p)
    runCurrent()
    assertTrue(p.id in vistas.last().agotados)
    job.cancel()
}

@Test
fun `revocar olvida también la referencia`() = runTest {
    puerto.referencia()
    puerto.olvidarBorradores()
    servicio.salaSiguiente = salaConOtroPase()
    assertTrue("pase-nuevo" in puerto.referencia().pases)
}
```

Amplía el `ServicioComandera` falso del fichero con lo que estas pruebas usan (`errorEn`, `cuentas`, `sinRed`, `salaSiguiente`, las órdenes nuevas). Los nombres de los ayudantes (`cuentaDto`, `sesionActual`, `salaConOtroPase`) adáptalos a los que ya tenga el fichero.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*PuertosRemotosTest*'`
Expected: FAIL.

- [ ] **Step 3: Implement** lo descrito arriba. Borra la constante `NO_EN_MOVIL` si ya no la usa nadie.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*PuertosRemotosTest*' --tests '*CuentaViewModelTest*' --tests '*Sala*'`
Expected: PASS.

- [ ] **Step 5: Full suite and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
git add app/src/main/java/es/laterraza/tpv/application/pantalla app/src/main/java/es/laterraza/tpv/data/lan/cliente app/src/test/java/es/laterraza/tpv
git commit -m "Comandera: el resto de órdenes por la red, con PIN y conexión" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: CuentaViewModel: ocupado, conexión, rol y envío sin estados falsos

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/cuenta/CuentaViewModel.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/core/cuenta/CuentaViewModelTest.kt`

**Interfaces:**
- Consumes (tarea 4): `PuertoCuenta.conectado`, `PuertoCuenta.autorizaSinPin()`.
- Produces (tarea 7):

```kotlin
/** Hay una orden en camino: la pantalla del móvil enseña la espera y no deja lanzar otra. */
val ocupado: StateFlow<Boolean>
val conectado: StateFlow<Boolean>      // = puerto.conectado
fun autorizaSinPin(): Boolean          // = puerto.autorizaSinPin()
```

**Reglas:**
- `operar` y `operarConPin` ponen `ocupado` a `true` mientras corre la acción (en un `try/finally`). `enviarConEstado` no lo toca (tiene su propia ventana).
- Con `autorizaSinPin()` el diálogo no pide PIN, pero el ViewModel no cambia: el `pin` llega `null` y la caja autoriza por la sesión.
- **Menor 1:** `enCola` devuelve `Boolean` (si ejecutó la acción). Si `enviarConEstado` no la ejecutó, `_envio = Fallo("Esta cuenta ya no está abierta")`.
- **Menor 2:** en `abrir(id)`, si cambia la cuenta y `_envio.value != EstadoEnvio.Enviando`, `_envio.value = EstadoEnvio.Nada`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test
fun `una orden marca ocupado mientras corre`() = runTest {
    val puerta = CompletableDeferred<Unit>()
    val lento = object : PuertoCuenta by puertoLocal {
        override suspend fun precuenta(c: Cuenta): Cuenta { puerta.await(); return puertoLocal.precuenta(c) }
    }
    e.configurarCaja()
    val v = vmCon(lento)
    v.abrir(e.abrirMesa(Ejemplos.I1.id, comensales = 2).id)
    v.anadir(Ejemplos.CANA.id, "fmt-cana"); v.enviar()
    v.pedirPrecuenta()
    assertTrue(v.ocupado.value)
    puerta.complete(Unit)
    assertFalse(v.ocupado.value)
}

@Test
fun `enviar sin cuenta no dice Enviada`() = runTest {
    val v = vmCon(puertoLocal)
    v.abrir("no-existe")
    v.enviarConEstado()
    assertTrue(v.envio.value is EstadoEnvio.Fallo)
}

@Test
fun `al cambiar de mesa se olvida el Fallo de la anterior`() = runTest {
    val falla = object : PuertoCuenta by puertoLocal {
        override suspend fun enviar(c: Cuenta): Cuenta = throw ErrorCuenta.TransicionInvalida("Sin conexión con la caja")
    }
    val v = vmCon(falla)
    val a = e.abrirMesa(Ejemplos.I1.id, comensales = 2).id
    v.abrir(a); v.anadir(Ejemplos.CANA.id, "fmt-cana"); v.enviarConEstado()
    assertTrue(v.envio.value is EstadoEnvio.Fallo)
    v.abrir(e.abrirMesa(Ejemplos.I2.id, comensales = 2).id)
    assertEquals(EstadoEnvio.Nada, v.envio.value)
}

@Test
fun `conectado y autorizaSinPin vienen del puerto`() = runTest {
    val con = MutableStateFlow(false)
    val remoto = object : PuertoCuenta by puertoLocal {
        override val conectado = con
        override fun autorizaSinPin() = true
    }
    val v = vmCon(remoto)
    assertFalse(v.conectado.value)
    assertTrue(v.autorizaSinPin())
}
```

(Si `Ejemplos.I2` no existe, usa otra mesa de `Ejemplos`.)

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*CuentaViewModelTest*'`
Expected: FAIL.

- [ ] **Step 3: Implement**

```kotlin
private val _ocupado = MutableStateFlow(false)
val ocupado: StateFlow<Boolean> = _ocupado.asStateFlow()
val conectado: StateFlow<Boolean> get() = puerto.conectado
fun autorizaSinPin(): Boolean = puerto.autorizaSinPin()

private fun operar(accion: suspend (Cuenta) -> Cuenta) = lanzar { ocupadoMientras { enCola(accion) } }

private suspend fun <T> ocupadoMientras(bloque: suspend () -> T): T {
    _ocupado.value = true
    try { return bloque() } finally { _ocupado.value = false }
}

/** Devuelve si la acción llegó a ejecutarse (sin cuenta delante no se ejecuta). */
private suspend fun enCola(accion: suspend (Cuenta) -> Cuenta): Boolean = enFila.withLock {
    val actual = masReciente() ?: return@withLock false
    ultima = accion(actual)
    true
}
```

En `operarConPin`, envuelve `enCola(accion)` con `ocupadoMientras`. En `enviarConEstado`, si `enCola` devuelve `false`, `_envio.value = EstadoEnvio.Fallo("Esta cuenta ya no está abierta")`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*CuentaViewModelTest*'`
Expected: PASS.

- [ ] **Step 5: Full suite and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
git add app/src/main/java/es/laterraza/tpv/ui/core/cuenta/CuentaViewModel.kt app/src/test/java/es/laterraza/tpv/ui/core/cuenta/CuentaViewModelTest.kt
git commit -m "Cuenta: espera de las órdenes, conexión y envío sin estados falsos" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Diálogos compartidos y pestaña Barra en el móvil

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/cuenta/DialogosCuenta.kt` (`DialogoInvitar`)
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/cuenta/CuentaPantalla.kt` (la llamada a `DialogoInvitar`)
- Modify: `app/src/main/java/es/laterraza/tpv/ui/core/sala/SalaPantalla.kt` (`ListaBarra` y `DialogoNombre` pasan a `internal`)
- Modify: `app/src/main/java/es/laterraza/tpv/ui/comandera/SalaMovil.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/comandera/SalaMovilTest.kt` (nuevo, Robolectric con `createComposeRule`, como los de pantalla que ya existen)

**Interfaces:**
- `DialogoInvitar(linea, pidePin: Boolean = true, errorPin, alInvitar: (motivo: String, pin: String?) -> Unit, alCancelar)`: con `pidePin = false` no enseña `CampoPinEncargado` y llama con `pin = null`. La tablet pasa `pidePin = true`: no cambia.
- `SalaMovil(vm, nombre, conectado, alAbrirCuenta, alCerrarSesion)` sin cambiar la firma.

**Reglas de `SalaMovil`:**
- Las pestañas son todas las zonas (`estado.zonas`), no solo las que tienen mesas. Para una zona sin mesas, el contenido es `ListaBarra(actual.cuentas, estado.pases, ahora, alAbrir = alAbrirCuenta, alNueva = { pidiendoNombre = true })`.
- El botón «+ Nueva cuenta» de `ListaBarra` gana un parámetro `nuevaActiva: Boolean = true`; el móvil pasa `conectado`.
- `DialogoNombre(alAceptar = { vm.abrirBarra(it, alAbrirCuenta) }, alCancelar = ...)`.
- `zonas.isEmpty()` → «No hay zonas dadas de alta en la caja.».

- [ ] **Step 1: Write the failing tests**

```kotlin
@RunWith(RobolectricTestRunner::class)
class SalaMovilTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `la pestaña Barra lista sus cuentas y abre una nueva con nombre`() {
        // SalaViewModel con un PuertoSala falso: zonas Terraza (con mesas) y Barra (sin mesas), una cuenta «Luis».
        compose.setContent { SalaMovil(vm, "Paco", conectado = true, alAbrirCuenta = { abierta = it }, alCerrarSesion = {}) }
        compose.onNodeWithText("Barra").performClick()
        compose.onNodeWithText("Luis", substring = true).assertExists()
        compose.onNodeWithText("+ Nueva cuenta").performClick()
        compose.onNodeWithText("Nueva cuenta de barra").assertExists()
    }

    @Test
    fun `sin conexión no se abre cuenta de barra`() {
        compose.setContent { SalaMovil(vm, "Paco", conectado = false, alAbrirCuenta = {}, alCerrarSesion = {}) }
        compose.onNodeWithText("Barra").performClick()
        compose.onNodeWithText("+ Nueva cuenta").assertIsNotEnabled()
    }
}
```

y en `DialogosCuentaTest` (o el fichero de pruebas de diálogos que exista): `DialogoInvitar` con `pidePin = false` no enseña «PIN del encargado» e invita con `pin = null`.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*SalaMovilTest*' --tests '*Dialogo*'`
Expected: FAIL.

- [ ] **Step 3: Implement** según las reglas.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*SalaMovilTest*' --tests '*Dialogo*' --tests '*Sala*'`
Expected: PASS.

- [ ] **Step 5: Full suite and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
git add app/src/main/java/es/laterraza/tpv/ui app/src/test/java/es/laterraza/tpv/ui
git commit -m "Comandera: pestaña Barra y diálogos de la tablet compartidos" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Cuenta del móvil con todas las órdenes

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/ui/comandera/CuentaMovil.kt`
- Test: `app/src/test/java/es/laterraza/tpv/ui/comandera/CuentaMovilTest.kt` (nuevo, Robolectric)

**Interfaces:**
- Consumes: `vm.ocupado`, `vm.conectado`, `vm.autorizaSinPin()`, `vm.marchar(paseId)`, `vm.servir(lineaId)`, `vm.pedirPrecuenta()`, `vm.anularLinea(...)`, `vm.invitar(...)`, `vm.anularCuenta(...)`, `vm.marcarAgotado(p)`, `vm.quitarAgotado(p)`, `vm.errorPin`, `vm.descartarErrorPin()`; `DialogoLinea`, `DialogoAnular`, `DialogoInvitar(pidePin)`, `pideEncargado`, `anularPideEncargado`.
- `CuentaMovil(vm, cuentaId, alPedirVolver, alAnulada: () -> Unit)`: el parámetro nuevo `alAnulada` vuelve a la Sala tras anular la cuenta. Actualiza su llamada en `MainActivity.kt` (o donde se componga la comandera) para volver a la Sala como hace hoy el atrás confirmado.

**Reglas:**
- **Carta:** `FilaPlato` enseña ⚠ (el mismo `IconoAlergenos` de la tablet; hazlo `internal` si es privado) cuando `p.alergenos.isNotEmpty()`. Con `v.puedeMarcarAgotado`, `combinedClickable(onLongClick = { menuAgotado = p.id })` abre un `DropdownMenu` con «Marcar agotado» o «Quitar agotado» según `p.id in v.agotados`.
- **Hoja:**
  - Arriba, por cada `v.pasesEnEspera`, un botón «Marchar ${pase.nombre}» → `vm.marchar(pase.id)`.
  - Líneas: las de `esDelBorrador()` siguen con `FilaLineaMovil` (− / +, nota, quitar). Las demás, con `FilaLineaEnviada(l, conAlergenos, alTocar = { lineaAbierta = l.id })`: nombre, cantidad, estado en texto gris y ⚠ si tiene alérgenos.
  - Abajo, `TextButton("⋮ Cuenta")` abre un `DropdownMenu` con «Precuenta» (`vm.pedirPrecuenta()`) y «Anular cuenta» (`anulandoCuenta = true`).
- **Diálogos:** los mismos bloques que `CuentaPantalla.kt:177-245`, con estos cambios:
  - `DialogoLinea`: `alCambiarCantidad = {}` sin botón para líneas enviadas (`DialogoLinea` ya decide por estado; si enseña «Cambiar cantidad» para una enviada, no pasa: solo lo hace con PENDIENTE).
  - `pidePin = pideEncargado(l) && !vm.autorizaSinPin()` en `DialogoAnular` de línea; `c.anularPideEncargado() && !vm.autorizaSinPin()` en el de cuenta; `pidePin = !vm.autorizaSinPin()` en `DialogoInvitar`.
- **Espera y sin red:** `val bloqueadas = ocupado || !conectado`. Con `bloqueadas`, los botones de marchar, el menú «⋮ Cuenta», los botones de `DialogoLinea` que no sean nota y el menú de agotados salen desactivados (pasa `enabled` o no abras el diálogo). Con `ocupado`, un `LinearProgressIndicator` a lo ancho encima de la barra de abajo. Añadir y Enviar siguen como hoy.
- **Menor 5 de la spec (degradado):** en `BarraFamilias`, desplaza solo si el chip elegido no se ve entero (`estado.layoutInfo.visibleItemsInfo`), y entonces `animateScrollToItem(indice, -anchoDegradadoPx)`. Lee `canScrollBackward/Forward` dentro de `drawWithContent`.
- **Menor 6 de la spec (400 ms):** `visibleDesde` se recuerda después de la salida por `Cargando()`: `val visibleDesde = remember(v.cargada, cuentaId) { SystemClock.uptimeMillis() }` colocado tras el `return`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@RunWith(RobolectricTestRunner::class)
class CuentaMovilTest {
    @get:Rule val compose = createComposeRule()

    // CuentaViewModel con PuertoCuentaLocal sobre Escenario (como CuentaViewModelTest) y una mesa con
    // una Caña marchada y un Secreto en espera (enviados), más un plato con alérgenos en la carta.

    @Test
    fun `la hoja ofrece marchar los Segundos y no ofrece cobrar`() {
        abrirHoja()
        compose.onNodeWithText("Marchar Segundos").assertExists()
        compose.onNodeWithText("⋮ Cuenta").performClick()
        compose.onNodeWithText("Precuenta").assertExists()
        compose.onNodeWithText("Anular cuenta").assertExists()
        compose.onAllNodesWithText("Cobrar", substring = true).assertCountEquals(0)
    }

    @Test
    fun `tocar una línea enviada abre el diálogo con sus alérgenos`() {
        abrirHoja()
        compose.onNodeWithText("Secreto", substring = true).performClick()
        compose.onNodeWithText("Alérgenos", substring = true).assertExists()
        compose.onNodeWithText("Anular").assertExists()
    }

    @Test
    fun `con sesión de encargado invitar no pide PIN`() {
        // PuertoCuenta delegado con autorizaSinPin() = true.
        abrirHoja()
        compose.onNodeWithText("Secreto", substring = true).performClick()
        compose.onNodeWithText("Invitar").performClick()
        compose.onAllNodesWithText("PIN del encargado", substring = true).assertCountEquals(0)
    }

    @Test
    fun `sin conexión marchar y el menú de la cuenta salen desactivados`() {
        // PuertoCuenta delegado con conectado = MutableStateFlow(false).
        abrirHoja()
        compose.onNodeWithText("Marchar Segundos").assertIsNotEnabled()
        compose.onNodeWithText("⋮ Cuenta").assertIsNotEnabled()
    }

    @Test
    fun `un camarero no tiene menú de agotados con pulsación larga`() {
        compose.onNodeWithText("Caña").performTouchInput { longClick() }
        compose.onAllNodesWithText("Marcar agotado").assertCountEquals(0)
    }
}
```

(Los textos exactos de pases, platos y del campo del PIN son los de `Ejemplos` y `CampoPinEncargado`; ajústalos a los reales.)

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*CuentaMovilTest*'`
Expected: FAIL.

- [ ] **Step 3: Implement** según las reglas.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*CuentaMovilTest*' --tests '*CantidadMovilTest*' --tests '*LineasSinEnviarTest*'`
Expected: PASS.

- [ ] **Step 5: Full suite, release build and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease
git add app/src/main/java/es/laterraza/tpv/ui app/src/test/java/es/laterraza/tpv/ui
git commit -m "Comandera: marchar, precuenta, servir, anular, invitar y agotados en la cuenta" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Menores restantes y documentación

**Files:**
- Modify: `app/src/main/java/es/laterraza/tpv/data/lan/cliente/PuertosRemotos.kt` (menor 3: `SIN_ENVIAR`)
- Modify: `app/src/main/java/es/laterraza/tpv/ui/comandera/ComanderaPantallas.kt` (menor 7: diálogo «Emparejar de nuevo»)
- Modify: `app/src/main/java/es/laterraza/tpv/data/lan/MapeosLan.kt` (menor 9: borra `LineaBorrador.aDto()`)
- Modify: `docs/superpowers/specs/2026-10-23-fase3-comanderas-design.md` (menor 8: §7.1 y §7.2, huella de 16 hex)
- Modify: `docs/api.md`, `docs/runbook.md`

**Reglas:**
- **Menor 3:** `SIN_ENVIAR = "Sin conexión con la caja. El pedido sigue guardado en el móvil"` (sin repetir «No se ha podido enviar», que ya es el título de la ventana). El runbook cita ese texto tal cual.
- **Menor 7:** el texto del diálogo de «Emparejar de nuevo» añade la frase «Los pedidos sin enviar de este móvil se borran.».
- **Menor 8:** en la spec de la entrega 1, el ejemplo `3F9A-21C7` pasa a `3F9A-21C7-8B04-D15E` y «los 8 primeros caracteres hexadecimales» a «los 16 primeros», con una línea: «Se subió de 8 a 16 en la entrega 2: 32 bits se fuerzan sin red en horas; 64, no.». No pongas ninguna huella real.
- **Menor 9:** borra `LineaBorrador.aDto()` y su import si queda huérfano; comprueba con `grep -rn "aDto()" app/src` que nadie lo usaba.
- **`docs/api.md`:** las rutas de la tarea 2 con su cuerpo y respuesta, la tabla de errores nuevos (`cuenta_cambiada`, `pin_necesario`, `pin_sin_crear`, `sin_permiso`, `esperaMs` en `bloqueado`) y `rol` en la respuesta de `POST /session`. Recuerda que el PIN va solo en el cuerpo.
- **`docs/runbook.md`**, en la sección de la comandera:
  - «Anular, invitar o anular cuenta desde el móvil»: sale el PIN del encargado; si entra el Encargado en el móvil, no se pide.
  - «Sin conexión»: marchar, precuenta, servir, anular, invitar y la cuenta de barra no funcionan; añadir platos sí, y se envían al volver.
  - «La cuenta ha cambiado desde otro sitio»: alguien la tocó a la vez (tablet u otro móvil); la hoja ya enseña lo nuevo: revisar y repetir.
  - Actualiza el ejemplo del fallo de envío al texto nuevo de `SIN_ENVIAR`.

- [ ] **Step 1: Write the failing test** (en `PuertosRemotosTest`)

```kotlin
@Test
fun `sin red al enviar el motivo no repite el título`() = runTest {
    servicio.sinRed = true
    val e = assertThrows(ErrorCuenta::class.java) { runBlocking { puerto.enviar(cuentaConBorrador()) } }
    assertEquals("Sin conexión con la caja. El pedido sigue guardado en el móvil", e.message)
}
```

- [ ] **Step 2: Run it to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests '*PuertosRemotosTest*'`
Expected: FAIL (texto viejo).

- [ ] **Step 3: Implement** los menores y la documentación.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java docs app/src/test/java
git commit -m "Comandera: menores de la entrega 2 y documentación de las órdenes" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: Pruebas en el bar y cierre

Esta tarea la hace el controlador con el usuario: no es de un subagente.

- [ ] **Step 1:** instalar la debug encima en la tablet (caja) y la release encima en el Xiaomi (comandera) por `adb -t <transport_id>`, sin desinstalar.
- [ ] **Step 2:** pasar con el usuario las diez pruebas de la spec §7.2 y guardar las evidencias en `PRIVATE/evidencias/` (fuera de git).
- [ ] **Step 3:** cuando el usuario las dé por buenas, en `docs/planificacion.md`, «Estado de la fase 3»: marcar la entrega 3 como hecha con enlace a este plan y una línea de lo que trae; en la tabla, «entregas 1 a 3 de 4 hechas». Commit «Planificación: fase 3, entrega 3 hecha».
