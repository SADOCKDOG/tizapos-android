# Fase 3, entrega 4: en vivo y robustez — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que un cambio en la caja o en un móvil se vea en los demás en menos de 1 s, que el móvil encuentre la caja si cambia de IP, y que el camarero vea el estado de la conexión y de las impresoras.

**Architecture:** la caja abre un canal SSE (`GET /lan/v1/eventos`) que solo avisa de qué ha cambiado; el móvil relee por las rutas de siempre, y el sondeo se queda como red de seguridad. El móvil busca la caja con NSD cuando la dirección guardada no responde, y la huella fijada decide si un candidato es de verdad la caja.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Room/SQLCipher (sin cambios de esquema), Ktor 3.2.3 (servidor Netty con TLS y cliente `ktor-client-android` con huella fijada), `android.net.nsd.NsdManager`, kotlinx.serialization, JUnit 4, coroutines-test, Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-03-fase3-comanderas-4-en-vivo-design.md`

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room sin cambios: la base sigue en `version = 8`.
- Sin dependencias nuevas: el canal SSE se escribe y se lee con lo que ya hay (`respondBytesWriter` en el servidor, `bodyAsChannel` en el cliente).
- Los eventos llevan solo `tipo` e `id`: nada de nombres, importes ni líneas.
- `GET /impresoras` no lleva la IP ni el último error técnico.
- Un candidato de NSD solo se acepta si pasa la fijación completa de la huella; si falla, se ignora sin avisar.
- Nunca se envía nada solo al volver la conexión: el camarero pulsa «Enviar».
- La tablet se ve y se comporta igual que hoy.
- Sin IP real, MAC, SSID, número de serie ni huella real en código, documentos o commits; en ejemplos, 192.168.1.x.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, la suite entera en debug y release (`./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest`), en primer plano y sin fallos. Nunca dos ejecuciones de Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- No leer `keystore.properties` ni credenciales. Los subagentes no usan `adb`: los dispositivos los lleva el controlador.

---

## Mapa de ficheros

| Fichero | Qué cambia | Tarea |
|---|---|---|
| `data/lan/EventosLan.kt` (nuevo) | Qué ha cambiado en la caja y el canal por dispositivo | 1 |
| `data/lan/RutasLan.kt`, `CasosComanda.kt`, `Mensajes*.kt` | `/eventos`, `/impresoras`, id en `/barra/abrir` | 1, 5, 7 |
| `data/lan/cliente/ClienteLan.kt`, `ServicioComandera.kt` | Leer el canal; probar y guardar una dirección; impresoras | 2, 4, 5 |
| `data/lan/cliente/CanalEventos.kt` (nuevo) | Reconexión, canal muerto, relectura | 2, 4 |
| `data/lan/cliente/PuertosRemotos.kt` | Sondeo que despierta con eventos | 2, 6, 7 |
| `ui/comandera/ComanderaPantallas.kt`, `ui/core/MainActivity.kt` | Canal en primer plano, bandas | 2, 6 |
| `data/lan/AnuncioNsd.kt`, `data/lan/cliente/BuscadorNsd.kt` (nuevos) | Anuncio y búsqueda con NSD | 4 |
| `application/impresion/Avisos.kt` (movido desde `ui/core/avisos/`) | Cálculo común de los avisos | 5 |
| `application/pantalla/EstadoConexion.kt` (nuevo) | Conectado, Buscando, Sin conexión | 6 |
| `ui/comandera/BandasMovil.kt` (nuevo) | Bandas de conexión e impresoras | 6 |
| `ui/core/cuenta/CuentaViewModel.kt`, `application/cuenta/AbrirCuenta.kt` | Aplazados | 7 |
| `ui/comandera/HojaCuentaMovil.kt` | Android 15, si se confirma | 8 |
| `docs/*` | API, runbook, spec de la fase, planificación | 9, 10 |

(Código bajo `app/src/main/java/es/laterraza/tpv/`; pruebas bajo `app/src/test/java/es/laterraza/tpv/`.)

---

### Task 1: Caja: eventos y canal `/eventos`

**Files:**
- Create: `data/lan/EventosLan.kt`
- Modify: `data/lan/RutasLan.kt`, `data/lan/CasosComanda.kt`
- Test: `data/lan/EventosLanTest.kt` (nuevo), `data/lan/RutasEventosTest.kt` (nuevo; preparación copiada de `RutasOrdenesTest`)
- Modify: las pruebas que construyen `CasosLan` o `CasosComanda` a mano

**Interfaces:**
- Produces:

```kotlin
@Serializable data class EventoLan(val tipo: String, val id: String? = null) {
    companion object {
        const val SALA = "sala"; const val CUENTA = "cuenta"; const val CARTA = "carta"
        const val IMPRESORAS = "impresoras"; const val SESION = "sesion"
    }
}

/** Compara dos fotos de las cuentas abiertas (id → versión). */
fun eventosDeCuentas(antes: Map<String, Long>, ahora: Map<String, Long>): List<EventoLan>

/** Escribe el canal de un móvil: eventos, latido y comprobación de la sesión. */
suspend fun canalEventos(
    eventos: Flow<EventoLan>,
    latidoMs: Long = LATIDO_MS,
    vigente: suspend () -> Boolean,
    escribir: suspend (String) -> Unit,
)
const val LATIDO_MS = 15_000L
```

- `class EventosLan @Inject constructor(comanda: CasosComanda, calendario: CalendarioRepository, agotados: AgotadosRepository, reloj: Clock)` con `fun observar(): Flow<EventoLan>`, compartido con `shareIn` en un ámbito propio (`SupervisorJob + Dispatchers.Default`), y `fun abrirCanal(dispositivoId: String, job: Job)`, que cancela el canal anterior de ese dispositivo.

**Reglas:**
- `eventosDeCuentas`: una cuenta nueva da `sala`; una versión distinta da `cuenta(id)` y `sala`; una cuenta que desaparece da `cuenta(id)` y `sala`. Dos fotos iguales no dan nada; `sala` sale una sola vez por comparación.
- `sala` también se lanza si cambian `catalogo.observarSala()` u `observarPases()` (con `distinctUntilChanged`).
- `carta`: combina `catalogo.observarCarta()`, `calendario.observar()`, `agotados.observarVigentes(...)` y `cadaMinuto(reloj)` (mueve `cadaMinuto` de `ui/core/Comun.kt` a `application/` si la capa lo pide), calcula `comanda.carta.ahora().aDto()` con `agotados` y `visibles` ordenados, aplica `distinctUntilChanged` y descarta el primer valor. Así la franja que cambia sola y un agotado que caduca también avisan, y un cambio sin efecto no lanza nada.
- Una excepción al observar se reintenta con `retryWhen` y una espera de 5 s: no puede tumbar el servidor.
- Formato: `data: {"tipo":"cuenta","id":"c1"}\n\n`. Latido: `: latido\n\n`.
- `canalEventos` escribe un latido al abrir, para que el móvil sepa enseguida que está conectado.

- [ ] **Step 1: Write the failing tests**

```kotlin
class EventosLanTest {
    @Test fun `dos fotos iguales no dan eventos`() =
        assertEquals(emptyList<EventoLan>(), eventosDeCuentas(mapOf("a" to 1), mapOf("a" to 1)))

    @Test fun `una cuenta nueva da sala`() =
        assertEquals(listOf(EventoLan(EventoLan.SALA)), eventosDeCuentas(emptyMap(), mapOf("a" to 1)))

    @Test fun `una versión distinta da la cuenta y sala`() = assertEquals(
        setOf(EventoLan(EventoLan.CUENTA, "a"), EventoLan(EventoLan.SALA)),
        eventosDeCuentas(mapOf("a" to 1), mapOf("a" to 2)).toSet(),
    )

    @Test fun `una cuenta que se cierra da la cuenta y sala`() = assertEquals(
        setOf(EventoLan(EventoLan.CUENTA, "a"), EventoLan(EventoLan.SALA)),
        eventosDeCuentas(mapOf("a" to 1), emptyMap()).toSet(),
    )

    @Test fun `el canal escribe el latido y, sin sesión vigente, sesion y cierra`() = runTest {
        val escrito = mutableListOf<String>()
        var vale = true
        val job = launch {
            canalEventos(emptyFlow(), latidoMs = 15_000, vigente = { vale }) { escrito += it }
        }
        runCurrent()
        assertEquals(": latido\n\n", escrito.single())
        vale = false
        advanceTimeBy(15_001); runCurrent()
        assertTrue(escrito.last().contains("\"tipo\":\"sesion\""))
        assertTrue(job.isCompleted)
    }

    @Test fun `el evento solo lleva tipo e id`() = runTest {
        val escrito = mutableListOf<String>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            canalEventos(flowOf(EventoLan(EventoLan.CUENTA, "c1")), vigente = { true }) { escrito += it }
        }
        assertEquals("data: {\"tipo\":\"cuenta\",\"id\":\"c1\"}\n\n", escrito[1])
        job.cancel()
    }
}
```

En `RutasEventosTest` (con `testApplication`, sobre `Escenario`, leyendo con `client.prepareGet(...).execute { it.bodyAsChannel() }`):
- sin sesión responde 401;
- abrir una mesa con `e.abrirMesa` hace llegar `sala` por el canal;
- cambiar una línea hace llegar `cuenta` con su id;
- marcar un agotado hace llegar `carta`;
- un segundo canal del mismo dispositivo cierra el primero.

Si el motor de pruebas de Ktor no entrega el flujo troceado, deja `canalEventos` probado aquí arriba, pruébalo por la ruta con un flujo finito y dilo en el informe.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*EventosLanTest*' --tests '*RutasEventosTest*'`
Expected: FAIL de compilación.

- [ ] **Step 3: Implement**

```kotlin
suspend fun canalEventos(eventos: Flow<EventoLan>, latidoMs: Long, vigente: suspend () -> Boolean, escribir: suspend (String) -> Unit) = coroutineScope {
    val mutex = Mutex()
    escribir(": latido\n\n")
    val colector = launch {
        eventos.collect { e -> mutex.withLock { escribir("data: ${JSON_LAN.encodeToString(EventoLan.serializer(), e)}\n\n") } }
    }
    while (true) {
        delay(latidoMs)
        if (!vigente()) {
            colector.cancel()
            mutex.withLock { escribir("data: ${JSON_LAN.encodeToString(EventoLan.serializer(), EventoLan(EventoLan.SESION))}\n\n") }
            return@coroutineScope
        }
        mutex.withLock { escribir(": latido\n\n") }
    }
}
```

La ruta, en `RutasLan.kt`:

```kotlin
get("/eventos") {
    val d = call.dispositivo(casos)
    val token = call.request.headers[CABECERA_SESION]
    casos.validarSesion(d, token)
    call.respondBytesWriter(contentType = ContentType.Text.EventStream) {
        casos.eventos.abrirCanal(d.id, coroutineContext[Job]!!)
        canalEventos(
            casos.eventos.observar(),
            vigente = { runCatching { casos.autenticar(call.token()); casos.validarSesion(d, token) }.isSuccess },
        ) { texto -> writeStringUtf8(texto); flush() }
    }
}
```

`CasosLan` gana `val eventos: EventosLan`. El `SharingStarted` del `shareIn` es `WhileSubscribed`: sin móviles conectados, no se observa nada.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*EventosLanTest*' --tests '*RutasEventosTest*' --tests '*Rutas*'`
Expected: PASS.

- [ ] **Step 5: Full suite and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
git add app/src/main/java/es/laterraza/tpv/data/lan app/src/test/java/es/laterraza/tpv
git commit -m "Caja: canal de eventos en vivo para las comanderas" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Móvil: canal de eventos y sondeo que despierta

**Files:**
- Create: `data/lan/cliente/CanalEventos.kt`
- Modify: `data/lan/cliente/ClienteLan.kt`, `data/lan/cliente/ServicioComandera.kt`, `data/lan/cliente/PuertosRemotos.kt`, `ui/core/MainActivity.kt`, `ui/comandera/ComanderaPantallas.kt`
- Test: `data/lan/cliente/CanalEventosTest.kt` (nuevo), `PuertosRemotosTest.kt`

**Interfaces:**
- Consumes (tarea 1): `EventoLan`, `GET /eventos`, formato SSE.
- Produces:

```kotlin
// ClienteLan, con un segundo HttpClient cuyo socketTimeout es CANAL_MUERTO_MS:
const val CANAL_MUERTO_MS = 35_000
fun eventos(token: String, sesion: String): Flow<EventoLan>   // lanza ErrorComandera al cortarse

// ServicioComandera:
fun eventos(s: SesionDto): Flow<EventoLan>

/** Lee una línea SSE: el evento, o null si es latido, vacía o no se entiende. */
fun lineaSse(linea: String): EventoLan?

class CanalEventos(private val sr: SesionRemota, private val esperar: suspend (Long) -> Unit = { delay(it) }) {
    val abierto: StateFlow<Boolean>
    val cambios: SharedFlow<EventoLan>           // incluye TODO al abrir o reabrir
    suspend fun ejecutar()                       // bucle; termina al cancelarlo
    companion object { val TODO = EventoLan("todo"); val ESPERAS_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L); const val ESPERA_FINAL_MS = 15_000L }
}
```

- `ejecutar()` lo lanza la pantalla mientras está en primer plano.

**Reglas:**
- `socketTimeout = 35_000` en el cliente largo: si en 35 s no llega nada, ni evento ni latido, salta la lectura y se reconecta. No hace falta un temporizador aparte.
- Lectura sin plugin: `http.prepareGet(url) { credenciales }.execute { r -> val c = r.bodyAsChannel(); while (true) { val l = c.readUTF8Line() ?: break; lineaSse(l)?.let { emit(it) } } }`. Comprueba el estado de la respuesta como hace `llamar`, con la misma traducción a `ErrorComandera`. El fin del flujo sin error también cuenta como corte.
- La primera línea (el latido de la caja) marca `abierto = true`: en `eventos`, emite un `EventoLan("abierto")` interno al recibir cualquier línea por primera vez; `CanalEventos` lo traduce a `abierto = true` y `TODO`.
- `SESION` en el canal: llama a `sr.alPerder(ErrorComandera(TipoErrorComandera.SESION, "Vuelve a entrar con tu PIN"))` y termina. Un `ErrorComandera` `REVOCADO` o `SESION` hace lo mismo a través de `sr.llamar`, igual que hoy.
- Tras un corte: `abierto = false` y espera según `ESPERAS_MS`, y después `ESPERA_FINAL_MS`; se reinicia al abrir de nuevo.
- **Sondeo:** `sondeo` gana un parámetro `despertar: Flow<Unit> = emptyFlow()`: la espera pasa a ser `withTimeoutOrNull(cadaMs()) { despertar.first() }` y, tras cada lectura, espera `AGRUPAR_MS = 200L` antes de volver a esperar, para que una ráfaga dé una sola lectura.
- `PuertoSalaRemoto`: espera `if (canal.abierto.value) 30_000 else 5_000`, y despierta con `sala` o `TODO`.
- `PuertoCuentaRemoto`: `observarCuenta(id)` igual, pero despierta con `cuenta` de ese id o `TODO`. La carta sigue con su reintento y sus 60 s, y despierta con `carta` o `TODO`.
- `PuertoSalaRemoto` y `PuertoCuentaRemoto` reciben el canal por el constructor; sin él (pruebas ya escritas), usa un parámetro con valores por defecto que mantenga los 5 s.
- `MainActivity.Comandera()` crea `CanalEventos(sesion)`. `Servicio` en `ComanderaPantallas.kt`, al entrar, lo ejecuta en primer plano:

```kotlin
val ciclo = LocalLifecycleOwner.current.lifecycle
LaunchedEffect(p.sesion.token) { ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) { canal.ejecutar() } }
```

- `socketTimeout` del cliente normal sigue en 10 s: solo el canal usa el largo.

- [ ] **Step 1: Write the failing tests**

```kotlin
class CanalEventosTest {
    @Test fun `lineaSse entiende un evento e ignora el latido`() {
        assertEquals(EventoLan("cuenta", "c1"), lineaSse("data: {\"tipo\":\"cuenta\",\"id\":\"c1\"}"))
        assertNull(lineaSse(": latido"))
        assertNull(lineaSse(""))
        assertNull(lineaSse("data: no es json"))
    }

    @Test fun `al abrir queda abierto y pide releer todo`() = runTest { /* servicio falso cuyo eventos() emite el interno "abierto" y se queda abierto */
        val vistos = mutableListOf<EventoLan>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { canal.cambios.collect { vistos += it } }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { canal.ejecutar() }
        assertTrue(canal.abierto.value)
        assertEquals(CanalEventos.TODO, vistos.single())
    }

    @Test fun `tras un corte reintenta a 1, 2, 4 y 8 s y luego cada 15 s`() = runTest {
        val esperas = mutableListOf<Long>()
        // servicio falso que falla siempre con SIN_CONEXION; esperar anota y, a la sexta, cancela
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 15_000L), esperas)
        assertFalse(canal.abierto.value)
    }

    @Test fun `al reabrir vuelve a pedir releer todo y reinicia las esperas`() = runTest { /* un corte y otra apertura: dos TODO; la siguiente espera es 1_000 */ }

    @Test fun `el evento sesion avisa de la sesión perdida y termina`() = runTest { /* alPerder recibe SESION; ejecutar() acaba */ }
}
```

En `PuertosRemotosTest`:
- con el canal abierto, la sala se relee a los 30 s y no a los 5 s; con el canal cerrado, a los 5 s;
- un evento `sala` la relee sin esperar;
- un evento `cuenta` de otra cuenta no relee, y uno de esta sí;
- cinco eventos seguidos dan una lectura, no cinco.

Rellena los cuerpos con el `ServicioComandera` falso del fichero y el `sr` real.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*CanalEventosTest*' --tests '*PuertosRemotosTest*'`
Expected: FAIL.

- [ ] **Step 3: Implement** según las reglas.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*CanalEventosTest*' --tests '*PuertosRemotosTest*' --tests '*ComanderaViewModelTest*' --tests '*Cliente*'`
Expected: PASS.

- [ ] **Step 5: Full suite, release build and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease
git add app/src/main/java/es/laterraza/tpv app/src/test/java/es/laterraza/tpv
git commit -m "Comandera: canal de eventos y sondeo que despierta" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Comprobación en dispositivo del canal (controlador)

No es de un subagente. Es la primera comprobación de la spec, §8.1.

- [ ] **Step 1:** instalar debug en la tablet (caja) y release en el Xiaomi, sin desinstalar, parando antes la release real de la tablet con el permiso del usuario.
- [ ] **Step 2:** con una mesa abierta en el móvil, cambiarla en la tablet y medir con capturas si se ve en menos de 1 s. Dejar el móvil abierto 5 min sin tocarlo y comprobar que sigue al momento.
- [ ] **Step 3:** si el canal no aguanta, se para aquí y se avisa al usuario antes de seguir.

---

### Task 4: Encontrar la caja con NSD

**Files:**
- Create: `data/lan/AnuncioNsd.kt`, `data/lan/cliente/BuscadorNsd.kt`, `application/lan/BuscadorCaja.kt`
- Modify: `LaTerrazaApp.kt`, `data/lan/cliente/AlmacenComandera.kt` (si hace falta), `data/lan/cliente/ServicioComandera.kt`, `data/lan/cliente/CanalEventos.kt`, `ui/core/MainActivity.kt`
- Test: `data/lan/cliente/BusquedaCajaTest.kt` (nuevo), `ServicioComanderaLanTest.kt`, `CanalEventosTest.kt`

**Interfaces:**

```kotlin
const val SERVICIO_NSD = "_laterraza._tcp."
const val ATRIBUTO_HUELLA = "huella"

data class CandidatoCaja(val host: String, val puerto: Int, val huellaCorta: String)

/** Los anuncios que se van viendo. Sin datos que no sean de fiar en ningún otro sitio. */
interface BuscadorCaja { fun buscar(): Flow<CandidatoCaja> }

// ServicioComandera:
fun huellaGuardada(): String?
/** true si esa dirección responde a /ping con la huella fijada. Nunca lanza `CAJA_DISTINTA` hacia arriba. */
suspend fun probarDireccion(host: String, puerto: Int): Boolean
/** Guarda la dirección y descarta el cliente anterior. */
suspend fun cambiarDireccion(host: String, puerto: Int)

/** Busca hasta encontrar la caja. Devuelve true si cambió la dirección. */
suspend fun buscarCaja(buscador: BuscadorCaja, servicio: ServicioComandera, plazoMs: Long = 15_000): Boolean
```

**Reglas:**
- `AnuncioNsd(contexto)`: `NsdManager.registerService` con `NsdServiceInfo`, `serviceType = SERVICIO_NSD`, puerto `PUERTO_LAN`, nombre `LaTerraza` (Android añade un sufijo si se repite) y `setAttribute(ATRIBUTO_HUELLA, huella.filter(Char::isLetterOrDigit).take(16))`. Se llama desde `LaTerrazaApp` justo después de `servidor.get().arrancar`, con la huella de `EstadoServidor.Escuchando`. Un fallo se registra con `Log.w` y se reintenta a los 30 s; nunca lanza.
- `BuscadorNsd(contexto)`: `discoverServices`, y por cada servicio `resolveService` de uno en uno (`NsdManager` no admite dos a la vez). Se cierra con `stopServiceDiscovery` en `awaitClose`. Lee el atributo de huella con `attributes[ATRIBUTO_HUELLA]`. Un fallo termina el flujo sin error.
- `buscarCaja`: `withTimeoutOrNull(plazoMs)`, filtra por huella (`huellaGuardada` normalizada empieza por `huellaCorta`, sin distinguir mayúsculas), `probarDireccion` y, si responde, `cambiarDireccion` y `true`. Un candidato que no responde o falla la fijación se ignora sin aviso.
- `CanalEventos`: tras **2 intentos fallidos seguidos**, lanza `buscarCaja` junto a los reintentos (una búsqueda a la vez); si devuelve `true`, reconecta sin esperar. Al recibir `ErrorComandera` con `CAJA_DISTINTA` de la dirección guardada, sigue como hoy: el aviso de la dirección guardada se mantiene.
- No hacen falta permisos nuevos con `NsdManager`. Si la tablet con Android 16 lo rechaza, lo verá el controlador en la tarea 5.
- En JVM se prueba `buscarCaja` con un `BuscadorCaja` falso. `AnuncioNsd` y `BuscadorNsd` solo se prueban en dispositivo: deja su lógica mínima y dilo en el informe.

- [ ] **Step 1: Write the failing tests**

```kotlin
class BusquedaCajaTest {
    private fun buscador(vararg c: CandidatoCaja) = object : BuscadorCaja { override fun buscar() = flowOf(*c) }

    @Test fun `ignora otra huella y se queda con la que responde`() = runTest {
        val s = ServicioFalso(huella = "AABBCCDD11223344FFFF", responde = setOf("192.168.1.20"))
        val ok = buscarCaja(buscador(
            CandidatoCaja("192.168.1.10", 8443, "0000000000000000"),
            CandidatoCaja("192.168.1.20", 8443, "AABBCCDD11223344"),
        ), s)
        assertTrue(ok)
        assertEquals("192.168.1.20" to 8443, s.guardada)
        assertEquals(listOf("192.168.1.20"), s.probadas)
    }

    @Test fun `un impostor con la huella copiada no pasa la fijación y no se guarda ni avisa`() = runTest {
        val s = ServicioFalso(huella = "AABBCCDD11223344FFFF", responde = emptySet())
        assertFalse(buscarCaja(buscador(CandidatoCaja("192.168.1.66", 8443, "AABBCCDD11223344")), s))
        assertNull(s.guardada)
    }

    @Test fun `sin anuncios termina al plazo`() = runTest {
        val s = ServicioFalso(huella = "AABBCCDD11223344FFFF", responde = emptySet())
        val nunca = object : BuscadorCaja { override fun buscar() = flow<CandidatoCaja> { awaitCancellation() } }
        assertFalse(buscarCaja(nunca, s, plazoMs = 15_000))
        assertEquals(15_000L, testScheduler.currentTime)
    }
}
```

En `ServicioComanderaLanTest`: `cambiarDireccion` guarda host y puerto y conserva token, huella e id. En `CanalEventosTest`: tras dos fallos se llama a la búsqueda, una sola vez aunque siga fallando mientras busca; si encuentra, reconecta sin esperar.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*BusquedaCajaTest*' --tests '*ServicioComanderaLanTest*' --tests '*CanalEventosTest*'`
Expected: FAIL.

- [ ] **Step 3: Implement** según las reglas.

- [ ] **Step 4: Run to verify they pass** con el mismo comando. Expected: PASS.

- [ ] **Step 5: Full suite, release build and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease
git add app/src/main/java/es/laterraza/tpv app/src/test/java/es/laterraza/tpv
git commit -m "Encontrar la caja con NSD: la huella fijada decide" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Comprobación de NSD en dispositivo (controlador)

No es de un subagente.

- [ ] **Step 1:** instalar en los dos dispositivos. Comprobar con `adb -t <id> logcat` (sin copiar IP ni MAC al chat) que el anuncio se registra en la tablet.
- [ ] **Step 2:** comprobar que el Xiaomi ve el anuncio y, si es posible sin tocar el router, forzarlo guardando una dirección errónea en una prueba o haciéndolo en el punto 7 de las pruebas del bar. No se cambia la IP de la tablet sin el usuario.
- [ ] **Step 3:** si el router o Android 16 lo bloquean, avisar al usuario: NSD se queda, y la solución es reservar la IP.

---

### Task 6: Impresoras en el móvil y bandas

**Files:**
- Move: `ui/core/avisos/Avisos.kt` → `application/impresion/Avisos.kt` (el cálculo; los colores y composables se quedan en `ui`)
- Create: `application/impresion/AvisosImpresion.kt`, `application/pantalla/EstadoConexion.kt`, `ui/comandera/BandasMovil.kt`
- Modify: `ui/core/avisos/AvisosImpresionViewModel.kt`, `data/lan/RutasLan.kt`, `data/lan/EventosLan.kt`, `data/lan/MensajesComanda.kt`, `data/lan/cliente/ClienteLan.kt`, `ServicioComandera.kt`, `PuertosRemotos.kt`, `ui/comandera/SalaMovil.kt`, `CuentaMovil.kt`, `ComanderaPantallas.kt`, `ComanderaViewModel.kt`
- Test: `AvisosImpresionTest.kt`, `RutasEventosTest.kt`, `EstadoConexionTest.kt`, `BandasMovilTest.kt` (nuevos)

**Interfaces:**

```kotlin
// application/impresion/AvisosImpresion.kt: lo que hoy calcula el ViewModel, sin Android.
class AvisosImpresion @Inject constructor(salud, impresoras, ajustes, catalogo, trabajos, sinImprimir, reloj) {
    fun observar(minutos: Flow<Long>): Flow<VistaAvisos>
}

@Serializable data class ImpresoraLanDto(val nombre: String, val texto: String, val tono: String, val pendientes: Int, val fallidos: Int)
@Serializable data class ImpresorasDto(val impresoras: List<ImpresoraLanDto>)

// application/pantalla/EstadoConexion.kt
enum class EstadoConexion { CONECTADO, BUSCANDO, SIN_CONEXION }

/** De si hay conexión al estado que se enseña: 3 s de margen y 15 s hasta «sin conexión». */
fun estadoConexion(hayConexion: Flow<Boolean>): Flow<EstadoConexion>

// PuertoCuenta y SalaMovil
val conexion: StateFlow<EstadoConexion>   // en la tablet, siempre CONECTADO
```

**Reglas:**
- `AvisosImpresionViewModel` usa `AvisosImpresion.observar` y conserva su `retryWhen`, sus acciones y su `stateIn`. La tablet se ve igual: las pruebas existentes de `Avisos` y del ViewModel siguen pasando con el import nuevo.
- `GET /impresoras`, con sesión: `avisos.observar(flowOf(reloj.ahora())).first()` a `ImpresorasDto`. **Sin** `ip` ni `ultimoError`.
- `EventosLan`: añade `impresoras`, con `avisos.observar(cadaMinuto)` reducido a `ImpresorasDto`, con `distinctUntilChanged`, descartando el primero.
- `estadoConexion`:

```kotlin
fun estadoConexion(hayConexion: Flow<Boolean>): Flow<EstadoConexion> = hayConexion.distinctUntilChanged().transformLatest { hay ->
    emit(EstadoConexion.CONECTADO)
    if (!hay) {
        delay(MARGEN_MS)          // 3_000
        emit(EstadoConexion.BUSCANDO)
        delay(HASTA_SIN_CONEXION_MS)  // 12_000: 15 s en total
        emit(EstadoConexion.SIN_CONEXION)
    }
}
```

- `hayConexion` en el móvil: `combine(canal.abierto, sr.ultimaLlamadaBien) { a, b -> a || b }`. `SesionRemota._conectado` se renombra `ultimaLlamadaBien`. `PuertoCuenta.conectado` desaparece: `CuentaViewModel.conectado` pasa a `conexion`, y `bloqueadas = ocupado || conexion != CONECTADO`.
- `PasoComandera.Inicio` pierde `conectado`. `vigilar` sigue, solo para revocado y sesión caducada: la conexión ya no sale de ahí. Es el aplazado «dos fuentes».
- `BandaConexion(estado)`: nada con `CONECTADO`; «Buscando la caja…» con `BUSCANDO`; «Sin conexión con la caja. Lo que añadas se guarda en el móvil» con `SIN_CONEXION`. Mismo estilo que la banda de `SalaMovil` de hoy, que se quita.
- `BandaImpresoras(lista)`: una fila por impresora con `tono != BIEN`. Texto: `"${nombre}: ${texto.lowercase()}"`, añadiendo ` · $fallidos sin imprimir` si `fallidos > 0` y el texto no lo dice ya. Al tocarla, un `AlertDialog` con el mismo texto, pendientes, y «Avisa en la caja para reimprimir», solo con «Cerrar».
  - Ruling de plan: el texto de estado es el de la tablet («Sin respuesta», «Sin papel») para que las dos digan lo mismo; los ejemplos de la spec se ajustan a eso.
- `SalaMovil` y `CuentaMovil` ganan el parámetro `bandas: @Composable () -> Unit`, dibujado justo bajo la barra superior. `Servicio` construye las dos y se las pasa.
- `ImpresorasRemotas(sr, canal, alcance)`: sondeo de `GET /impresoras` cada 30 s con canal abierto y 5 s sin él, que despierta con `impresoras` o `TODO`. Un fallo se salta y se queda la última lista.

- [ ] **Step 1: Write the failing tests**

```kotlin
class EstadoConexionTest {
    @Test fun `espera 3 s, busca y a los 15 s dice sin conexión`() = runTest {
        val hay = MutableStateFlow(true)
        val vistos = mutableListOf<EstadoConexion>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { estadoConexion(hay).collect { vistos += it } }
        assertEquals(listOf(EstadoConexion.CONECTADO), vistos)
        hay.value = false
        advanceTimeBy(2_999); runCurrent()
        assertEquals(EstadoConexion.CONECTADO, vistos.last())
        advanceTimeBy(2); runCurrent()
        assertEquals(EstadoConexion.BUSCANDO, vistos.last())
        advanceTimeBy(12_000); runCurrent()
        assertEquals(EstadoConexion.SIN_CONEXION, vistos.last())
    }

    @Test fun `un corte de 2 s no enseña nada`() = runTest {
        val hay = MutableStateFlow(true)
        val vistos = mutableListOf<EstadoConexion>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { estadoConexion(hay).collect { vistos += it } }
        hay.value = false; advanceTimeBy(2_000); hay.value = true; advanceTimeBy(20_000); runCurrent()
        assertTrue(vistos.all { it == EstadoConexion.CONECTADO })
    }
}
```

En `RutasEventosTest`: `GET /impresoras` responde con nombre, texto, pendientes y fallidos, y el cuerpo **no contiene** el host de la impresora ni el `ultimoError`; una impresora que cae hace llegar `impresoras` por el canal. En `AvisosImpresionTest`: `observar` da lo mismo que `avisos(...)` directo. En `BandasMovilTest` (Robolectric, ver `DialogoInvitarTest`): los tres estados de `BandaConexion`; con todo `BIEN`, `BandaImpresoras` no pinta nada; con `Cocina` «Sin papel» y dos fallidos, pinta el texto; al tocarla sale «Avisa en la caja para reimprimir» y no «Reimprimir» como botón. En `CuentaMovilTest`: con `BUSCANDO`, las órdenes salen desactivadas y la banda aparece.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*EstadoConexionTest*' --tests '*AvisosImpresionTest*' --tests '*BandasMovilTest*' --tests '*RutasEventosTest*'`
Expected: FAIL.

- [ ] **Step 3: Implement** según las reglas.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*Avisos*' --tests '*Bandas*' --tests '*EstadoConexion*' --tests '*CuentaMovilTest*' --tests '*SalaMovilTest*' --tests '*ComanderaViewModelTest*'`
Expected: PASS.

- [ ] **Step 5: Full suite, release build and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease
git add app/src/main/java/es/laterraza/tpv app/src/test/java/es/laterraza/tpv
git commit -m "Comandera: bandas de conexión e impresoras, con una sola fuente de conexión" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Aplazados de la entrega 3

**Files:**
- Modify: `data/lan/cliente/PuertosRemotos.kt`, `application/pantalla/Puertos.kt`, `Locales.kt`, `ui/core/cuenta/CuentaViewModel.kt`, `application/cuenta/AbrirCuenta.kt`, `data/lan/MensajesComanda.kt`, `data/lan/RutasLan.kt`, `data/lan/cliente/ClienteLan.kt`, `ServicioComandera.kt`
- Test: `PuertosRemotosTest.kt`, `CuentaViewModelTest.kt`, `RutasOrdenesTest.kt`, `application/cuenta/ActorPorLlamadaTest.kt`

**Reglas:**
1. **Borrador tras cerrar la cuenta (spec §7.1):** en `publicar`, si la cuenta ya no está viva (`!c.estado.viva`) y su borrador tiene líneas, se borra (memoria y disco) y se emite por `PuertoCuenta.avisos: Flow<String>` el texto `"Esta mesa ya se ha cobrado o anulado: lo que no se envió se ha descartado"`. En la tablet, `emptyFlow()`. `CuentaViewModel` lo recoge en su `init` y llama a `avisar`.
2. **Revocar (§7.3):** `olvidarBorradores` pone también `ultimaCarta = null` y `etag = null`.
3. **Barra duplicada (§7.4):**
   - `AbrirBarraDto(val nombre: String, val id: String? = null)`.
   - `AbrirCuentaBarra.invoke(nombre, por: Actor? = null, id: String? = null)`: si `id != null` y `cuentas.cuenta(id)` existe, la devuelve sin crear otra. Si no, `Cuenta.deBarra(id ?: ids.nuevo(), ...)`.
   - `ServicioComandera.abrirBarra(s, nombre, id)`.
   - `PuertoSalaRemoto` guarda `pendiente: Pair<String, String>?` (nombre, id): reutiliza el id si se repite el mismo nombre tras un fallo de red, y lo borra al acabar bien o con una respuesta de la caja.
4. **Dos órdenes solapadas (§7.6):** en `CuentaViewModel`, `private val enCurso = MutableStateFlow(0)`; `ocupado` es `enCurso.map { it > 0 }` con `stateIn(viewModelScope, Eagerly, false)`. `ocupadoMientras` hace `enCurso.update { it + 1 }` y, en `finally`, `it - 1`.

- [ ] **Step 1: Write the failing tests**

```kotlin
// PuertosRemotosTest
@Test fun `una cuenta cerrada borra el borrador y avisa`() = runTest { /* borrador con una línea; el sondeo trae la cuenta COBRADA; el borrador queda vacío en memoria y disco, y avisos emite el texto exacto */ }
@Test fun `una cuenta cerrada sin borrador no avisa`() = runTest { /* avisos no emite */ }
@Test fun `revocar olvida la carta y su etag`() = runTest { /* tras olvidarBorradores, la siguiente carta se pide con etag null */ }
@Test fun `reintentar la barra tras un fallo de red usa el mismo id`() = runTest { /* primera llamada lanza SIN_CONEXION; la segunda con el mismo nombre manda el mismo id; un nombre distinto, otro id */ }

// ActorPorLlamadaTest
@Test fun `abrir barra dos veces con el mismo id devuelve la misma cuenta`() = runTest {
    val a = e.abrirBarra("Luis", id = "barra-1")
    val b = e.abrirBarra("Luis", id = "barra-1")
    assertEquals(a.id, b.id)
    assertEquals(1, e.cuentas.cuentas.value.size)
}

// CuentaViewModelTest
@Test fun `con dos órdenes solapadas ocupado sigue hasta acabar la última`() = runTest {
    val puerta = CompletableDeferred<Unit>()
    val lento = object : PuertoCuenta by puertoLocal {
        override suspend fun precuenta(c: Cuenta): Cuenta { puerta.await(); return puertoLocal.precuenta(c) }
    }
    e.configurarCaja()
    val v = vmCon(lento)
    v.abrir(e.abrirMesa(Ejemplos.I1.id, comensales = 2).id)
    v.anadir(Ejemplos.CANA.id, "fmt-cana"); v.enviar()
    v.pedirPrecuenta(); v.pedirPrecuenta()
    assertTrue(v.ocupado.value)
    puerta.complete(Unit)
    assertFalse(v.ocupado.value)
}
```

Rellena los comentarios con el `ServicioComandera` falso de `PuertosRemotosTest`. En `RutasOrdenesTest`: `POST /barra/abrir` repetido con el mismo id devuelve la misma cuenta.

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*PuertosRemotosTest*' --tests '*ActorPorLlamadaTest*' --tests '*CuentaViewModelTest*' --tests '*RutasOrdenesTest*'`
Expected: FAIL.

- [ ] **Step 3: Implement** según las reglas.

- [ ] **Step 4: Run to verify they pass** con el mismo comando. Expected: PASS.

- [ ] **Step 5: Full suite and commit**

```bash
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
git add app/src/main/java/es/laterraza/tpv app/src/test/java/es/laterraza/tpv
git commit -m "Comandera: aplazados de la entrega 3" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Android 15 con la hoja a media altura

- [ ] **Step 1 (controlador):** arrancar un emulador con Android 15 o superior (hay AVD `Medium_Phone`; comprobar su API con `adb shell getprop ro.build.version.sdk`) y abrir la hoja de una cuenta larga. Mirar con capturas si los iconos de la barra se ven.
- [ ] **Step 2:** si se ven, no hay nada que arreglar: se anota y se cierra la tarea.
- [ ] **Step 3 (subagente, solo si no se ven):** la spec pide anclar la franja al pie de la ventana, pero `ModalBottomSheet` mueve todo su contenido y no tiene sitio fuera de él. Se usa el arreglo equivalente: mientras la hoja está abierta en API 35 o superior, los iconos de su ventana pasan a oscuros, sobre la hoja clara:

```kotlin
// Dentro del contenido de la hoja, solo con Build.VERSION.SDK_INT >= 35
val vista = LocalView.current
DisposableEffect(Unit) {
    val ventana = (vista.parent as? DialogWindowProvider)?.window
    ventana?.let { WindowCompat.getInsetsController(it, vista).isAppearanceLightNavigationBars = true }
    onDispose { }
}
```

La franja no se dibuja en esa versión, para que la hoja se vea igual a media altura y expandida. La ventana de la hoja se destruye al cerrarla: la Activity no cambia.

- [ ] **Step 4:** comprobar con capturas en el emulador y en el Xiaomi (que no cambia). Commit: «Comandera: barra visible con la hoja abierta en Android 15».

---

### Task 9: Documentación

**Files:** `docs/api.md`, `docs/runbook.md`, `docs/superpowers/specs/2026-10-23-fase3-comanderas-design.md`, `docs/planificacion.md`

- [ ] **Step 1:** `docs/api.md`: `GET /eventos` (formato, tipos, latido de 15 s, un canal por dispositivo, sin datos del negocio); `GET /impresoras` (campos, sin IP); `POST /barra/abrir` con `id`.
- [ ] **Step 2:** `docs/runbook.md`: las bandas y qué significan; las bandas de impresora y que se reimprime en la caja; reservar la IP de la tablet; si un router bloquea NSD (aislamiento de clientes), reservar la IP o emparejar de nuevo; al reiniciar la caja, cada móvil pide el PIN.
- [ ] **Step 3:** en la spec de la fase 3, §3: WebSocket pasa a SSE, con la razón (el motor Android no lo soporta), y una fila nueva, «5. Reparto de la app». En `docs/planificacion.md`, «Estado de la fase 3»: separa la lista: la entrega 4 sin el reparto y una entrega 5 con él, y «la fila sigue Pendiente hasta la quinta». En la tabla, «de 5».
- [ ] **Step 4:** comprueba con `grep` que no hay ninguna IP que no sea 192.168.1.x. Commit: «Documentación: en vivo, NSD e impresoras en el móvil».

---

### Task 10: Pruebas en el bar y cierre (controlador)

- [ ] **Step 1:** debug en la tablet (caja), release en el Xiaomi y, si se puede, un emulador como segunda comandera.
- [ ] **Step 2:** las diez pruebas de la spec §8.3, con capturas en `PRIVATE/evidencias/`. La 7 (cambiar la IP) y la 4 (apagar una impresora) las hace el usuario.
- [ ] **Step 3:** cuando las dé por buenas, en `docs/planificacion.md`, entrega 4 hecha con enlace a este plan. Commit «Planificación: fase 3, entrega 4 hecha».
