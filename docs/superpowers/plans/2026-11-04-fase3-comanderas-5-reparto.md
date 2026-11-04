# Fase 3, entrega 5: reparto de la app y versiones — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que un móvil nuevo instale la app desde la caja y siga funcionando tras una actualización, sin PC ni tienda de aplicaciones.

**Architecture:** la caja reparte su propio APK instalado: por un servidor HTTP aparte y temporal para la primera instalación, y por dos rutas nuevas del servidor TLS para las actualizaciones. El móvil decide qué hacer con una función pura (`decidirVersion`), descarga por el canal con huella fijada, comprueba tamaño y SHA-256 e instala con `PackageInstaller`.

**Tech Stack:** Kotlin 2.2.20, Jetpack Compose (Material 3), Hilt/KSP, Ktor 3.2.3 (servidor Netty y cliente `ktor-client-android`), ZXing (`QrImagen` ya existe), JUnit 4, Robolectric.

**Spec:** `docs/superpowers/specs/2026-11-04-fase3-comanderas-5-reparto-design.md`

## Global Constraints

- Todo el texto visible, los comentarios y los mensajes de commit, en español con tildes; ficheros en UTF-8 con LF.
- Esquema de Room sin cambios: la base sigue en `version = 8`.
- Sin dependencias nuevas.
- `versionCode = 2`, `versionName = "0.2.0"`, `PROTOCOLO_LAN = 1`. Esta entrega solo añade rutas: no cambia las que ya hay.
- Puerto del servidor de reparto: **8080**. Ventana: **5 minutos**. Solo sirve `GET /laterraza.apk`.
- Como mucho **2 descargas a la vez** por `/lan/v1/app.apk`; la tercera recibe 503.
- Nunca se intenta instalar un archivo sin comprobar tamaño y SHA-256.
- La pantalla de versión incompatible no toca el borrador. Una lectura de versión fallida no quita la banda ni la pantalla.
- La tablet se ve y se comporta igual que hoy, salvo el botón «Repartir la app» en Gestión › Dispositivos. El actualizador solo existe con rol de comandera.
- Sin IP real, MAC, SSID, número de serie ni huella real en código, documentos o commits; en ejemplos, 192.168.1.x.
- Pruebas: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"` y `./gradlew :app:testDebugUnitTest --tests '<patrón>'`. Antes de cada commit, la suite entera en debug y release (`./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest`), en primer plano y nunca dos Gradle a la vez.
- Commits con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push.
- No leer `keystore.properties` ni credenciales. Los subagentes no usan `adb`: los dispositivos los lleva el controlador.

## Estructura de ficheros

| Fichero | Responsabilidad |
|---|---|
| `domain/lan/Versiones.kt` (nuevo) | `PROTOCOLO_LAN`, `VersionCaja`, `ResultadoVersion`, `decidirVersion` |
| `data/lan/ApkPropio.kt` (nuevo) | `FuenteApk` y su versión Android: el archivo y su SHA-256 |
| `data/lan/RutasActualizacion.kt` (nuevo) | Las rutas `/version` y `/app.apk` y el límite de descargas |
| `data/lan/ServidorReparto.kt` (nuevo) | El servidor HTTP temporal |
| `data/lan/cliente/Actualizacion.kt` (nuevo) | `ServicioActualizacion` y `descargarComprobado` |
| `ui/comandera/InstaladorApk.kt` (nuevo) | `InstaladorApk` y su versión con `PackageInstaller` |
| `ui/comandera/ActualizacionViewModel.kt` (nuevo) | Estado de versión y de la actualización |
| `ui/comandera/ActualizacionMovil.kt` (nuevo) | Banda, pantalla completa y progreso |
| `ui/core/gestion/RepartoPantalla.kt` (nuevo) | El diálogo «Repartir la app» |

Todas las rutas de `main` cuelgan de `app/src/main/java/es/laterraza/tpv/`; las de prueba, de `app/src/test/java/es/laterraza/tpv/`.

---

### Task 1: Versiones y decisión

**Files:**
- Create: `domain/lan/Versiones.kt`
- Modify: `app/build.gradle.kts:36-37`
- Test: `domain/lan/VersionesTest.kt`

**Interfaces:**
- Produces: `const val PROTOCOLO_LAN: Int`; `data class VersionCaja(val versionCode: Int, val protocolo: Int)`; `enum class ResultadoVersion { SIN_CAMBIOS, HAY_NUEVA, ACTUALIZAR_MOVIL, ACTUALIZAR_CAJA }`; `fun decidirVersion(versionCodeMovil: Int, protocoloMovil: Int, caja: VersionCaja?): ResultadoVersion`

- [ ] **Step 1: Escribir la prueba que falla**

```kotlin
package es.laterraza.tpv.domain.lan

import org.junit.Assert.assertEquals
import org.junit.Test

class VersionesTest {
    private fun decide(caja: VersionCaja?) = decidirVersion(versionCodeMovil = 5, protocoloMovil = 2, caja = caja)

    @Test fun `sin leer la caja no cambia nada`() = assertEquals(ResultadoVersion.SIN_CAMBIOS, decide(null))
    @Test fun `misma versión`() = assertEquals(ResultadoVersion.SIN_CAMBIOS, decide(VersionCaja(5, 2)))
    @Test fun `móvil más nuevo y compatible`() = assertEquals(ResultadoVersion.SIN_CAMBIOS, decide(VersionCaja(4, 2)))
    @Test fun `caja más nueva y compatible`() = assertEquals(ResultadoVersion.HAY_NUEVA, decide(VersionCaja(6, 2)))
    @Test fun `protocolo de la caja mayor`() = assertEquals(ResultadoVersion.ACTUALIZAR_MOVIL, decide(VersionCaja(6, 3)))
    @Test fun `protocolo de la caja menor`() = assertEquals(ResultadoVersion.ACTUALIZAR_CAJA, decide(VersionCaja(4, 1)))
    @Test fun `el protocolo manda sobre la versión`() = assertEquals(ResultadoVersion.ACTUALIZAR_CAJA, decide(VersionCaja(9, 1)))
}
```

- [ ] **Step 2: Comprobar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests '*VersionesTest'`. Expected: no compila, falta `decidirVersion`.

- [ ] **Step 3: Implementar**

```kotlin
package es.laterraza.tpv.domain.lan

/** Se sube a mano solo cuando un cambio rompe la compatibilidad entre móvil y caja (spec de la entrega 5, §3). */
const val PROTOCOLO_LAN = 1

data class VersionCaja(val versionCode: Int, val protocolo: Int)

enum class ResultadoVersion { SIN_CAMBIOS, HAY_NUEVA, ACTUALIZAR_MOVIL, ACTUALIZAR_CAJA }

/** [caja] es null si no se ha podido leer: lectura fallida o caja antigua sin la ruta. */
fun decidirVersion(versionCodeMovil: Int, protocoloMovil: Int, caja: VersionCaja?): ResultadoVersion = when {
    caja == null -> ResultadoVersion.SIN_CAMBIOS
    caja.protocolo > protocoloMovil -> ResultadoVersion.ACTUALIZAR_MOVIL
    caja.protocolo < protocoloMovil -> ResultadoVersion.ACTUALIZAR_CAJA
    caja.versionCode > versionCodeMovil -> ResultadoVersion.HAY_NUEVA
    else -> ResultadoVersion.SIN_CAMBIOS
}
```

En `app/build.gradle.kts`: `versionCode = 2` y `versionName = "0.2.0"`. Si `buildFeatures` no tiene `buildConfig = true`, añadirlo: las tareas siguientes usan `BuildConfig.VERSION_CODE` y `BuildConfig.VERSION_NAME`.

- [ ] **Step 4: Comprobar que pasa**. El mismo comando. Expected: 7 pruebas en verde.

- [ ] **Step 5: Commit** «Versiones: decidir qué hacer con una caja de otra versión».

---

### Task 2: Las rutas de la caja

**Files:**
- Create: `data/lan/ApkPropio.kt`, `data/lan/RutasActualizacion.kt`
- Modify: `data/lan/MensajesComanda.kt`, `data/lan/RutasLan.kt` (`CasosLan` y `moduloLan`), `di/LanModule.kt`
- Test: `data/lan/RutasActualizacionTest.kt`, y `data/lan/CasosLanDePrueba.kt`

**Interfaces:**
- Consumes: `PROTOCOLO_LAN` (Task 1); `ApplicationCall.dispositivo(casos)` de `RutasLan.kt:142`, que hoy es privada: pasa a `internal`.
- Produces: `@Serializable data class VersionAppDto(val versionCode: Int, val versionName: String, val protocolo: Int, val tamano: Long, val sha256: String)`; `interface FuenteApk { val versionCode: Int; val versionName: String; fun archivo(): File; suspend fun sha256(): String }`; `class FuenteApkAndroid(context: Context) : FuenteApk`; `val apk: FuenteApk` en `CasosLan`; `const val DESCARGAS_MAXIMAS = 2`.

- [ ] **Step 1: Escribir las pruebas que fallan**, con el patrón de `RutasEventosTest` (`testApplication`, `moduloLan`, dispositivo `dev-1` con `sha256("token-1")`), y una `FuenteApk` de prueba sobre un fichero temporal de 1 KB. Casos:

```kotlin
@Test fun `version no pide token y lleva tamaño y sha256`()  // 200; versionCode, protocolo == PROTOCOLO_LAN, tamano == 1024, sha256 del fichero
@Test fun `app_apk con móvil emparejado da el archivo`()     // 200; Authorization: Bearer token-1, SIN CABECERA_SESION; bytes iguales; Content-Length 1024
@Test fun `app_apk sin token da 401`()
@Test fun `app_apk de un móvil revocado da 401 revocado`()   // error == "revocado", como el resto de la API
@Test fun `la tercera descarga a la vez da 503`()            // FuenteApk cuyo archivo se lee con un fichero grande y dos prepareGet abiertos sin consumir
@Test fun `terminada una descarga queda sitio para otra`()
```

- [ ] **Step 2: Comprobar que fallan**. `./gradlew :app:testDebugUnitTest --tests '*RutasActualizacionTest'`.

- [ ] **Step 3: Implementar**

`data/lan/ApkPropio.kt`:

```kotlin
package es.laterraza.tpv.data.lan

/** El APK que se reparte: el instalado en esta tablet (spec de la entrega 5, §4.1). */
interface FuenteApk {
    val versionCode: Int
    val versionName: String
    fun archivo(): File
    suspend fun sha256(): String
}

class FuenteApkAndroid(private val context: Context) : FuenteApk {
    override val versionCode = BuildConfig.VERSION_CODE
    override val versionName: String = BuildConfig.VERSION_NAME
    override fun archivo() = File(context.applicationInfo.sourceDir)

    private val cerrojo = Mutex()
    private var calculado: String? = null

    /** Una vez por proceso y fuera del hilo principal: el APK no cambia sin reiniciar la app. */
    override suspend fun sha256(): String = cerrojo.withLock {
        calculado ?: withContext(Dispatchers.IO) { sha256DeArchivo(archivo()) }.also { calculado = it }
    }
}

fun sha256DeArchivo(f: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { entrada ->
        val trozo = ByteArray(64 * 1024)
        while (true) {
            val n = entrada.read(trozo)
            if (n < 0) break
            md.update(trozo, 0, n)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}
```

`data/lan/RutasActualizacion.kt`:

```kotlin
package es.laterraza.tpv.data.lan

const val DESCARGAS_MAXIMAS = 2

fun Route.rutasActualizacion(casos: CasosLan) {
    val descargas = Semaphore(DESCARGAS_MAXIMAS)
    get("/version") {
        val f = casos.apk
        call.respond(VersionAppDto(f.versionCode, f.versionName, PROTOCOLO_LAN, f.archivo().length(), f.sha256()))
    }
    // Solo el token del dispositivo: con versión incompatible no se llega a entrar con el PIN (spec §4.3).
    get("/app.apk") {
        call.dispositivo(casos)
        if (!descargas.tryAcquire()) {
            call.respond(HttpStatusCode.ServiceUnavailable, ErrorDto("ocupada", "La caja está ocupada: inténtalo en un momento"))
            return@get
        }
        try {
            val f = casos.apk.archivo()
            call.response.header(HttpHeaders.ContentLength, f.length().toString())
            call.respondOutputStream(ContentType("application", "vnd.android.package-archive")) {
                f.inputStream().use { it.copyTo(this) }
            }
        } finally {
            descargas.release()
        }
    }
}
```

Llamar a `rutasActualizacion(casos)` dentro del `route("/lan/v1")` de `moduloLan`. Añadir `val apk: FuenteApk` a `CasosLan` y `@Provides @Singleton fun fuenteApk(@ApplicationContext c: Context): FuenteApk = FuenteApkAndroid(c)` a `LanModule`. `CasosLanDePrueba` usa una fuente falsa por defecto. Si `respondOutputStream` con `ContentLength` choca con la negociación de Ktor, usar `OutgoingContent.WriteChannelContent` con `contentLength`.

- [ ] **Step 4: Comprobar que pasa**. El mismo comando y la suite entera.

- [ ] **Step 5: Commit** «Caja: rutas para consultar la versión y descargar el APK».

---

### Task 3: Repartir la app desde Gestión

**Files:**
- Create: `data/lan/ServidorReparto.kt`, `ui/core/gestion/RepartoPantalla.kt`
- Modify: `ui/core/gestion/DispositivosGestionViewModel.kt` (`CasosDispositivos`, `VistaDispositivos`), `ui/core/gestion/DispositivosGestionPantalla.kt:56,45`, `di/LanModule.kt`
- Test: `data/lan/ServidorRepartoTest.kt`, `ui/core/gestion/DispositivosGestionViewModelTest.kt`

**Interfaces:**
- Consumes: `FuenteApk` (Task 2); `ipv4Local()` de `DireccionLocal.kt`; `QrImagen`.
- Produces: `const val PUERTO_REPARTO = 8080`; `const val VENTANA_REPARTO_MS = 300_000L`; `class ServidorReparto(fuente: FuenteApk, puerto: Int = PUERTO_REPARTO) { fun abrir(); fun cerrar() }`; en la vista, `reparto: RepartoMostrado?` con `sealed interface RepartoMostrado { data class Abierto(val enlace: String, val expiraTs: Long); data class Fallo(val texto: String) }`; en el ViewModel, `abrirReparto()` y `cerrarReparto()`.

- [ ] **Step 1: Escribir las pruebas que fallan**

`ServidorRepartoTest`, con un servidor real en un puerto libre (`ServerSocket(0)`) y `HttpURLConnection`:

```kotlin
@Test fun `sirve el APK como descarga`()       // 200; bytes iguales; Content-Type application/vnd.android.package-archive; Content-Disposition attachment; filename=laterraza.apk
@Test fun `cualquier otra ruta da 404`()       // /, /lan/v1/version, /lan/v1/ping
@Test fun `solo GET`()                         // POST /laterraza.apk no da 200
@Test fun `al cerrar deja de responder`()      // ConnectException
@Test fun `con el puerto ocupado abrir lanza`() // ServerSocket(puerto) abierto: abrir() lanza; después, liberado, abrir() funciona
```

`DispositivosGestionViewModelTest`, con el reloj de pruebas y un `ServidorReparto` falso a través de una interfaz `Reparto { fun abrir(); fun cerrar() }` y `direccion: () -> String?`:

```kotlin
@Test fun `abrir enseña el enlace con el puerto`()   // http://192.168.1.50:8080/laterraza.apk
@Test fun `a los 5 minutos se cierra`()              // advanceTimeBy(VENTANA_REPARTO_MS): cerrar() llamado y reparto == null
@Test fun `sin red explica el fallo y no abre`()     // direccion = null: Fallo, abrir() no llamado
@Test fun `puerto ocupado explica el fallo`()        // abrir() lanza BindException: Fallo
@Test fun `cerrar a mano cierra el servidor`()
@Test fun `se puede volver a abrir`()
```

- [ ] **Step 2: Comprobar que fallan**. `./gradlew :app:testDebugUnitTest --tests '*ServidorRepartoTest' --tests '*DispositivosGestionViewModelTest'`.

- [ ] **Step 3: Implementar**

```kotlin
package es.laterraza.tpv.data.lan

const val PUERTO_REPARTO = 8080
const val VENTANA_REPARTO_MS = 300_000L

interface Reparto {
    /** Lanza si no puede abrir, por ejemplo con el puerto ocupado. */
    fun abrir()
    fun cerrar()
}

/**
 * El único servidor sin cifrar: solo da el APK y solo mientras la pantalla está abierta.
 * El riesgo está aceptado en el ADR 0002 (spec de la entrega 5, §2).
 */
class ServidorReparto(private val fuente: FuenteApk, private val puerto: Int = PUERTO_REPARTO) : Reparto {
    private var servidor: EmbeddedServer<*, *>? = null

    @Synchronized
    override fun abrir() {
        if (servidor != null) return
        val nuevo = embeddedServer(Netty, port = puerto, host = "0.0.0.0") {
            routing {
                get("/laterraza.apk") {
                    val f = fuente.archivo()
                    call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=laterraza.apk")
                    call.response.header(HttpHeaders.ContentLength, f.length().toString())
                    call.respondOutputStream(ContentType("application", "vnd.android.package-archive")) {
                        f.inputStream().use { it.copyTo(this) }
                    }
                }
            }
        }
        try {
            nuevo.start(wait = false)
            servidor = nuevo
        } catch (e: Throwable) {
            runCatching { nuevo.stop(0, 1_000) }
            throw e
        }
    }

    @Synchronized
    override fun cerrar() {
        servidor?.stop(gracePeriodMillis = 200, timeoutMillis = 1_000)
        servidor = null
    }
}
```

`abrir()` y `cerrar()` hacen E/S: el ViewModel las llama en `Dispatchers.IO` (inyectable para las pruebas). `abrirReparto()` lee la dirección; con null, `Fallo("La tablet no tiene red: revisa el Wi-Fi")`; si `abrir()` lanza, `Fallo("No se ha podido abrir: reinicia la app e inténtalo otra vez")`; si va bien, `Abierto("http://$ip:$PUERTO_REPARTO/laterraza.apk", ahora + VENTANA_REPARTO_MS)`, y lanza una corrutina que tras `VENTANA_REPARTO_MS` llama a `cerrarReparto()`. `onCleared` también cierra.

`DispositivosGestionPantalla.kt`: junto a «Emparejar comandera», `OutlinedButton(onClick = vm::abrirReparto, modifier = Modifier.height(56.dp)) { Text("Repartir la app") }`. El `DisposableEffect` de la línea 45 anula también el reparto al salir de la pestaña, pero **no al girar**, porque el servidor debe seguir:

```kotlin
val actividad = LocalContext.current as? Activity
DisposableEffect(Unit) {
    onDispose {
        vm.cancelarQr()
        if (actividad?.isChangingConfigurations != true) vm.cerrarReparto()
    }
}
```

`RepartoPantalla.kt`, un `AlertDialog` como el del QR:

```kotlin
@Composable
fun DialogoReparto(r: RepartoMostrado, ahora: Long, alCerrar: () -> Unit, alReintentar: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Instalar la app en un móvil") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (r) {
                    is RepartoMostrado.Fallo -> Text(r.texto, style = MaterialTheme.typography.bodyLarge)
                    is RepartoMostrado.Abierto -> {
                        val s = ((r.expiraTs - ahora) / 1_000L).coerceAtLeast(0)
                        QrImagen(r.enlace, Modifier.size(320.dp))
                        Text("Se cierra en %d:%02d".format(s / 60, s % 60), style = MaterialTheme.typography.titleMedium)
                        Text("Lee el QR con la cámara del móvil, descarga e instala. ¿Sin cámara? Escribe en el navegador: ${r.enlace}")
                    }
                }
            }
        },
        confirmButton = {
            if (r is RepartoMostrado.Fallo) TextButton(onClick = alReintentar) { Text("Reintentar") }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}
```

- [ ] **Step 4: Comprobar que pasa**. El mismo comando y la suite entera.

- [ ] **Step 5: Commit** «Gestión: repartir la app con un QR».

---

### Task 4: Descarga comprobada en el móvil

**Files:**
- Create: `data/lan/cliente/Actualizacion.kt`
- Modify: `data/lan/cliente/ClienteLan.kt`, `data/lan/cliente/ServicioComandera.kt` (`ServicioComanderaLan`)
- Test: `data/lan/cliente/ActualizacionTest.kt`, `data/lan/cliente/ClienteLanTest.kt`

**Interfaces:**
- Consumes: `VersionAppDto` (Task 2).
- Produces:
  - `ClienteLan.version(): VersionAppDto?`, con 404 convertido en null; `ClienteLan.descargarApk(token: String, salida: OutputStream, alProgreso: (Long) -> Unit)`.
  - `interface ServicioActualizacion { suspend fun version(): VersionAppDto?; suspend fun descargarApk(salida: OutputStream, alProgreso: (Long) -> Unit) }`, implementada por `ServicioComanderaLan`. Es aparte de `ServicioComandera` para no tocar sus falsos de prueba.
  - `suspend fun descargarComprobado(servicio: ServicioActualizacion, esperada: VersionAppDto, destino: File, alProgreso: (Float) -> Unit)`.
  - `TipoErrorComandera.OCUPADA`, nuevo, con el error `"ocupada"`.
  - `class DescargaIncorrecta : Exception()` y `class SinEspacio : Exception()`.

- [ ] **Step 1: Escribir las pruebas que fallan**

En `ClienteLanTest`, con el servidor TLS de pruebas que ya usa (`cajaConCanal` como modelo): `version` devuelve el DTO; `version` con 404 da null; `descargarApk` deja los bytes; con 503 lanza `OCUPADA`; con 401 `revocado` lanza `REVOCADO`; una huella distinta lanza `CAJA_DISTINTA`.

En `ActualizacionTest`, con un `ServicioActualizacion` falso y `TemporaryFolder`:

```kotlin
@Test fun `correcta deja el archivo y avisa del progreso`()  // último progreso == 1f
@Test fun `tamaño distinto borra el archivo y lanza`()       // DescargaIncorrecta; !destino.exists()
@Test fun `sha256 distinto borra el archivo y lanza`()       // DescargaIncorrecta; !destino.exists()
@Test fun `un corte a medias borra el archivo y relanza`()   // ErrorComandera(SIN_CONEXION); !destino.exists()
@Test fun `cancelar borra el archivo`()
```

- [ ] **Step 2: Comprobar que fallan**. `./gradlew :app:testDebugUnitTest --tests '*ActualizacionTest' --tests '*ClienteLanTest'`.

- [ ] **Step 3: Implementar**

En `ClienteLan`, un tercer cliente con lectura larga y una descarga por flujo:

```kotlin
/** Para el APK: la misma fijación; la lectura salta solo si deja de llegar nada. */
private val httpDescarga = crearHttp(socketTimeoutMs = 30_000)

suspend fun version(): VersionAppDto? = traducir {
    val r = http.get(url("/version"))
    when {
        r.status == HttpStatusCode.NotFound -> null   // caja antigua
        r.status.isSuccess() -> r.body<VersionAppDto>()
        else -> throw errorDe(r)
    }
}

suspend fun descargarApk(token: String, salida: OutputStream, alProgreso: (Long) -> Unit) = traducir {
    httpDescarga.prepareGet(url("/app.apk")) { dispositivo(token) }.execute { r ->
        if (!r.status.isSuccess()) throw errorDe(r)
        val canal = r.bodyAsChannel()
        val trozo = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = canal.readAvailable(trozo)
            if (n < 0) break
            if (n > 0) {
                withContext(Dispatchers.IO) { salida.write(trozo, 0, n) }
                total += n
                alProgreso(total)
            }
        }
    }
}
```

Cerrar `httpDescarga` en `close()`. En `errorDe`, `"ocupada" -> TipoErrorComandera.OCUPADA`. `ServicioComanderaLan` obtiene cliente y token como `empleados()`.

`Actualizacion.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

interface ServicioActualizacion {
    /** null si la caja es antigua y no tiene la ruta. Lanza [ErrorComandera] si no se ha podido leer. */
    suspend fun version(): VersionAppDto?
    suspend fun descargarApk(salida: OutputStream, alProgreso: (Long) -> Unit)
}

class DescargaIncorrecta : Exception("La descarga no es correcta")
class SinEspacio : Exception("No hay espacio en el móvil")

/** Deja el APK en [destino] solo si coincide con lo que dice la caja; si no, no queda nada (spec §5.3). */
suspend fun descargarComprobado(servicio: ServicioActualizacion, esperada: VersionAppDto, destino: File, alProgreso: (Float) -> Unit) {
    var bien = false
    try {
        withContext(Dispatchers.IO) {
            destino.parentFile?.let { dir -> if (dir.usableSpace < esperada.tamano) throw SinEspacio() }
            destino.outputStream().use { salida ->
                servicio.descargarApk(salida) { hecho -> alProgreso((hecho.toFloat() / esperada.tamano).coerceAtMost(1f)) }
            }
            if (destino.length() != esperada.tamano || sha256DeArchivo(destino) != esperada.sha256) throw DescargaIncorrecta()
        }
        bien = true
    } finally {
        if (!bien) destino.delete()
    }
}
```

- [ ] **Step 4: Comprobar que pasa**. El mismo comando y la suite entera.

- [ ] **Step 5: Commit** «Comandera: consultar la versión y descargar el APK comprobado».

---

### Task 5: Actualizar desde el móvil

**Files:**
- Create: `ui/comandera/InstaladorApk.kt`, `ui/comandera/ActualizacionViewModel.kt`, `ui/comandera/ActualizacionMovil.kt`
- Modify: `app/src/main/AndroidManifest.xml`, `ui/comandera/ComanderaPantallas.kt` (`ComanderaRaiz`, `Servicio`), `ui/core/MainActivity.kt` (`PiezasComandera`)
- Test: `ui/comandera/ActualizacionViewModelTest.kt`, `ui/comandera/ActualizacionMovilTest.kt`

**Interfaces:**
- Consumes: `decidirVersion`, `ResultadoVersion`, `PROTOCOLO_LAN` (Task 1); `ServicioActualizacion`, `descargarComprobado`, `DescargaIncorrecta`, `SinEspacio` (Task 4); `CanalEventos.abierto: StateFlow<Boolean>`; `ComanderaViewModel.paso`; `CuentaViewModel.envio`.
- Produces:
  - `interface InstaladorApk { fun puedeInstalar(): Boolean; fun pedirPermiso(); suspend fun instalar(apk: File): ResultadoInstalacion }`, con `enum class ResultadoInstalacion { CANCELADA, RECHAZADA }`. Si la instalación va bien, Android cierra la app y no se vuelve de `instalar`.
  - `sealed interface PasoActualizacion { Nada; PidiendoPermiso; Descargando(val progreso: Float); Instalando; Error(val texto: String) }`.
  - `class ActualizacionViewModel(servicio, carpeta: File, versionCode: Int, protocolo: Int, comprobarIncompatibleMs: Long = 30_000L, io) : VistaModeloBase()`, con `var instalador: InstaladorApk?`, `resultado: StateFlow<ResultadoVersion>`, `paso: StateFlow<PasoActualizacion>`, `comprobar()`, `actualizar()`, `alVolverDeAjustes()`, `limpiarError()`.
  - `@Composable BandaActualizacion(alPulsar)` en `BandasMovil.kt`; `@Composable PantallaActualizar(resultado, paso, ocupado, alActualizar, alReintentar)` y `@Composable DialogoActualizacion(paso, alCerrar, alReintentar)` en `ActualizacionMovil.kt`.

- [ ] **Step 1: Escribir las pruebas que fallan**

`ActualizacionViewModelTest`, con servicio e instalador falsos y `TemporaryFolder`:

```kotlin
@Test fun `comprobar con caja más nueva da HAY_NUEVA`()
@Test fun `una lectura fallida no quita lo que había`()        // HAY_NUEVA; version() lanza SIN_CONEXION; sigue HAY_NUEVA
@Test fun `caja antigua sin la ruta da SIN_CAMBIOS`()          // version() == null
@Test fun `incompatible vuelve a comprobar solo`()             // ACTUALIZAR_CAJA; advanceTimeBy(30_000) con la caja ya compatible: SIN_CAMBIOS
@Test fun `sin permiso lo pide y sigue al volver`()            // puedeInstalar false: pedirPermiso(), PidiendoPermiso; true y alVolverDeAjustes(): descarga
@Test fun `al volver sin permiso no descarga`()                // Nada; la descarga no se ha llamado
@Test fun `correcta llega a instalar`()                        // instalar() recibe un archivo con los bytes correctos
@Test fun `sha256 distinto no instala y avisa`()               // instalar() no llamado; Error("La descarga no es correcta")
@Test fun `corte avisa y deja reintentar`()                    // Error("No se ha podido descargar"); actualizar() de nuevo funciona
@Test fun `sin espacio avisa`()                                // Error("No hay espacio en el móvil")
@Test fun `caja ocupada avisa`()                               // Error("La caja está ocupada: inténtalo en un momento")
@Test fun `cancelar vuelve a donde estaba y borra el archivo`() // CANCELADA: Nada; resultado igual; sin archivo
@Test fun `Android la rechaza`()                               // RECHAZADA: Error("No se ha podido instalar: avisa al encargado"); sin archivo
@Test fun `al arrancar borra un APK que quedó de antes`()
@Test fun `dos pulsaciones no lanzan dos descargas`()
```

`ActualizacionMovilTest`, con `createComposeRule` y el patrón de `BandasMovilTest`:

```kotlin
@Test fun `la banda dice que hay versión nueva y responde al toque`()
@Test fun `ACTUALIZAR_MOVIL enseña el botón`()                 // «Hay que actualizar», «Actualizar», «Cuando termine, vuelve a abrir la app»
@Test fun `ACTUALIZAR_CAJA no enseña botón`()                  // «Hay que actualizar la caja», sin «Actualizar»
@Test fun `recuerda que lo no enviado se conserva`()           // «Lo que no has enviado se conserva», en los dos resultados
@Test fun `con un envío en camino el botón está desactivado`()
@Test fun `descargando enseña el progreso`()
@Test fun `el error ofrece reintentar`()
```

- [ ] **Step 2: Comprobar que fallan**. `./gradlew :app:testDebugUnitTest --tests '*Actualizacion*Test'`.

- [ ] **Step 3: Implementar el instalador**

En el manifiesto: `<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />`.

```kotlin
package es.laterraza.tpv.ui.comandera

enum class ResultadoInstalacion { CANCELADA, RECHAZADA }

interface InstaladorApk {
    fun puedeInstalar(): Boolean
    fun pedirPermiso()
    /** Si va bien, Android cierra la app y esto no vuelve. */
    suspend fun instalar(apk: File): ResultadoInstalacion
}

class InstaladorAndroid(private val actividad: ComponentActivity) : InstaladorApk {
    override fun puedeInstalar() = actividad.packageManager.canRequestPackageInstalls()

    override fun pedirPermiso() {
        actividad.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${actividad.packageName}")))
    }

    override suspend fun instalar(apk: File): ResultadoInstalacion = suspendCancellableCoroutine { cont ->
        val accion = "${actividad.packageName}.INSTALACION"
        val receptor = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (val estado = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION")
                        (i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))?.let { actividad.startActivity(it) }
                    }
                    else -> {
                        actividad.unregisterReceiver(this)
                        if (cont.isActive) cont.resume(if (estado == PackageInstaller.STATUS_FAILURE_ABORTED) ResultadoInstalacion.CANCELADA else ResultadoInstalacion.RECHAZADA)
                    }
                }
            }
        }
        ContextCompat.registerReceiver(actividad, receptor, IntentFilter(accion), ContextCompat.RECEIVER_NOT_EXPORTED)
        cont.invokeOnCancellation { runCatching { actividad.unregisterReceiver(receptor) } }
        val instalador = actividad.packageManager.packageInstaller
        val parametros = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val id = instalador.createSession(parametros)
        instalador.openSession(id).use { sesion ->
            apk.inputStream().use { entrada ->
                sesion.openWrite("laterraza", 0, apk.length()).use { salida ->
                    entrada.copyTo(salida)
                    sesion.fsync(salida)
                }
            }
            val pendiente = PendingIntent.getBroadcast(
                actividad, id, Intent(accion).setPackage(actividad.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            sesion.commit(pendiente.intentSender)
        }
    }
}
```

Escribir la sesión hace E/S: el ViewModel llama a `instalar` en `io`. Este fichero no se prueba con Robolectric: lo comprueba la prueba en el bar.

- [ ] **Step 4: Implementar el ViewModel**

```kotlin
class ActualizacionViewModel(
    private val servicio: ServicioActualizacion,
    private val carpeta: File,
    private val versionCode: Int = BuildConfig.VERSION_CODE,
    private val protocolo: Int = PROTOCOLO_LAN,
    private val comprobarIncompatibleMs: Long = 30_000L,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : VistaModeloBase() {
    /** Guarda la Activity: `MainActivity` lo pone en `onCreate` y lo quita en `onDestroy`, para no retenerla al girar. */
    var instalador: InstaladorApk? = null

    private val _resultado = MutableStateFlow(ResultadoVersion.SIN_CAMBIOS)
    val resultado: StateFlow<ResultadoVersion> = _resultado.asStateFlow()
    private val _paso = MutableStateFlow<PasoActualizacion>(PasoActualizacion.Nada)
    val paso: StateFlow<PasoActualizacion> = _paso.asStateFlow()
    private var version: VersionAppDto? = null
    private val archivo get() = File(carpeta, "actualizacion.apk")

    init {
        viewModelScope.launch(io) { archivo.delete() }
        viewModelScope.launch {
            // La pantalla completa para el canal: sin esto no se enteraría de que ya es compatible.
            _resultado.collectLatest { r ->
                while (r == ResultadoVersion.ACTUALIZAR_MOVIL || r == ResultadoVersion.ACTUALIZAR_CAJA) {
                    delay(comprobarIncompatibleMs)
                    leer()
                }
            }
        }
    }

    fun comprobar() { viewModelScope.launch { leer() } }

    /** Una lectura fallida no toca lo que ya se sabe (spec §5.1). */
    private suspend fun leer() {
        try {
            val v = servicio.version()
            version = v
            _resultado.value = decidirVersion(versionCode, protocolo, v?.let { VersionCaja(it.versionCode, it.protocolo) })
        } catch (e: ErrorComandera) {
            if (e.tipo == TipoErrorComandera.REVOCADO) return
        }
    }

    fun actualizar() {
        if (_paso.value is PasoActualizacion.Descargando || _paso.value is PasoActualizacion.Instalando) return
        val i = instalador ?: return
        if (!i.puedeInstalar()) {
            _paso.value = PasoActualizacion.PidiendoPermiso
            i.pedirPermiso()
            return
        }
        descargarEInstalar()
    }

    fun alVolverDeAjustes() {
        if (_paso.value !is PasoActualizacion.PidiendoPermiso) return
        val i = instalador ?: return
        if (i.puedeInstalar()) descargarEInstalar() else _paso.value = PasoActualizacion.Nada
    }

    fun limpiarError() { if (_paso.value is PasoActualizacion.Error) _paso.value = PasoActualizacion.Nada }

    private fun descargarEInstalar() {
        val v = version ?: return
        _paso.value = PasoActualizacion.Descargando(0f)
        viewModelScope.launch {
            try {
                descargarComprobado(servicio, v, archivo) { _paso.value = PasoActualizacion.Descargando(it) }
                _paso.value = PasoActualizacion.Instalando
                val i = instalador ?: run { _paso.value = PasoActualizacion.Nada; return@launch }
                val r = withContext(io) { i.instalar(archivo) }
                withContext(io) { archivo.delete() }
                _paso.value = if (r == ResultadoInstalacion.CANCELADA) PasoActualizacion.Nada
                else PasoActualizacion.Error("No se ha podido instalar: avisa al encargado")
            } catch (e: CancellationException) {
                throw e
            } catch (e: DescargaIncorrecta) {
                _paso.value = PasoActualizacion.Error("La descarga no es correcta")
            } catch (e: SinEspacio) {
                _paso.value = PasoActualizacion.Error("No hay espacio en el móvil")
            } catch (e: ErrorComandera) {
                _paso.value = PasoActualizacion.Error(
                    if (e.tipo == TipoErrorComandera.OCUPADA) "La caja está ocupada: inténtalo en un momento" else "No se ha podido descargar",
                )
            }
        }
    }
}
```

`VistaModeloBase` puede ya dar un alcance propio: usar el mismo que `ComanderaViewModel`. Un `REVOCADO` en la descarga lo recoge la comprobación de sesión de siempre al volver a llamar a la caja.

- [ ] **Step 5: Implementar la interfaz**

`ActualizacionMovil.kt`, con estos textos exactos:

- `BandaActualizacion`: reutiliza `Banda` de `BandasMovil.kt` con «Hay una versión nueva: toca para actualizar».
- `PantallaActualizar`: título «Hay que actualizar» o «Hay que actualizar la caja»; con `ACTUALIZAR_MOVIL`, botón **Actualizar**, y debajo «Cuando termine, vuelve a abrir la app»; con `ACTUALIZAR_CAJA`, «Esta app es más nueva que la de la caja. Avisa al encargado»; en los dos, «Lo que no has enviado se conserva»; con `ocupado`, botón desactivado.
- `DialogoActualizacion`: para `HAY_NUEVA`, un `AlertDialog` que explica lo mismo y con el progreso; `Descargando` enseña `LinearProgressIndicator(progress = { p.progreso })`; `Instalando` enseña «Sigue los pasos de Android. Cuando termine, vuelve a abrir la app»; `PidiendoPermiso` enseña «Activa “Permitir de esta fuente” y vuelve»; `Error` enseña el texto y **Reintentar**. Mientras descarga, `LocalView.current.keepScreenOn = true`, restaurado en `onDispose`.

En `ComanderaRaiz`, antes del `when (p)`:

```kotlin
val versionR by actualizacion.resultado.collectAsStateWithLifecycle()
val pasoAct by actualizacion.paso.collectAsStateWithLifecycle()
LaunchedEffect(Unit) { actualizacion.comprobar() }
LaunchedEffect(p is PasoComandera.Inicio) { if (p is PasoComandera.Inicio) actualizacion.comprobar() }
LifecycleResumeEffect(Unit) { actualizacion.alVolverDeAjustes(); onPauseOrDispose { } }
val abierto by canal.abierto.collectAsStateWithLifecycle()
LaunchedEffect(abierto) { if (abierto) actualizacion.comprobar() }
```

Y dentro del `Scaffold`: si `versionR` es `ACTUALIZAR_MOVIL` o `ACTUALIZAR_CAJA`, **y el móvil está emparejado** (`p` no es `Emparejar`, `Codigo`, `ConfirmarHuella` ni `Esperando`), `PantallaActualizar` sustituye al `when (p)`. Sin emparejar no hay token para descargar, y la comprobación no aplica. El borrador no se toca porque `PantallaActualizar` no recibe nada que lo cambie.

En `Servicio`, `bandas` solo se pasa a `CuentaMovil` tal cual; a `SalaMovil` se le pasa con `BandaActualizacion` delante si `versionR == HAY_NUEVA`:

```kotlin
val bandasSala: @Composable () -> Unit = {
    if (versionR == ResultadoVersion.HAY_NUEVA) BandaActualizacion(actualizacion::actualizar)
    bandas()
}
```

`ocupado` es verdadero con un envío en camino: `cuenta.ocupado` (orden en curso) o `cuenta.envio` en un estado distinto del de reposo; mirar `EstadoEnvio` en `CuentaViewModel.kt`. La pantalla completa no puede enumerar borradores de otras mesas: enseña siempre «Lo que no has enviado se conserva», y el parámetro `sinEnviar` de `PantallaActualizar` se quita. Ajustar su prueba: el texto sale siempre con `ACTUALIZAR_MOVIL` y `ACTUALIZAR_CAJA`.

`Banda` es privada en `BandasMovil.kt:25`: `BandaActualizacion` se escribe en ese mismo fichero, no en `ActualizacionMovil.kt`.

En `MainActivity`, `PiezasComandera` añade `actualizacion = vistaModelo { ActualizacionViewModel(servicio, cacheDir) }`, y la Activity asigna `actualizacion.instalador = InstaladorAndroid(this)` al componer y lo pone a `null` en `onDestroy`. Añadir una prueba de que sin instalador `actualizar()` no lanza nada.

- [ ] **Step 6: Comprobar que pasa**. `./gradlew :app:testDebugUnitTest --tests '*Actualizacion*Test'` y la suite entera en debug y release. Comprobar que `ComanderaRaiz` sigue compilando en las pruebas que la usen.

- [ ] **Step 7: Commit** «Comandera: avisar de versión nueva, actualizar y bloquear si es incompatible».

---

### Task 6: Documentación

**Files:**
- Modify: `docs/api.md`, `docs/runbook.md`, `docs/adr/0002-core-y-comanderas.md`

**Interfaces:** ninguna. Solo documentación.

- [ ] **Step 1: `docs/api.md`.** En la tabla de rutas, `GET /version` (ninguna) y `GET /app.apk` (solo token de dispositivo), con el JSON de la spec §4.3. Sección nueva «Servidor de reparto»: puerto 8080, HTTP sin cifrar, solo `GET /laterraza.apk`, 5 minutos, sin rutas de la API. Corregir la frase «Solo HTTPS» si la hay, dejando claro que la API sigue siendo solo HTTPS. `PROTOCOLO_LAN` y qué hace subirlo.
- [ ] **Step 2: `docs/runbook.md`.** Secciones: «Instalar la app en un móvil nuevo» (sustituye al paso 1 de la línea 68), «Actualizar un móvil», «Publicar una versión nueva» (subir `versionCode` siempre; subir `PROTOCOLO_LAN` solo si se rompe la compatibilidad; instalar encima en la tablet por USB; los móviles lo ven al reconectar) y «Si Android rechaza la instalación». Los móviles con `versionCode` 1 pasan a la 2 por USB.
- [ ] **Step 3: `docs/adr/0002-core-y-comanderas.md`.** Decisión: HTTP sin cifrar en la primera instalación, riesgo aceptado y por qué no HTTPS (spec §2). Nuevo permiso `REQUEST_INSTALL_PACKAGES`.
- [ ] **Step 4: Commit** «Documentación: reparto de la app y versiones».

---

### Task 7: Revisar el APK y pruebas en el bar (controlador)

No la hace un subagente: necesita `adb` y al usuario.

**Files:**
- Modify: `docs/planificacion.md:142-144`, al terminar

**Interfaces:** ninguna.

- [ ] **Step 1: Sin secretos en el APK.** Con la release compilada, buscar en el zip `sup_sk_`, `BEGIN PRIVATE KEY`, `keystore.properties` y las rutas de `PRIVATE/`. Expected: ninguna coincidencia.
- [ ] **Step 2: Avisar antes** de lo que imprima o abra el cajón. Nada de esta tarea debería hacerlo.
- [ ] **Step 3: Las siete pruebas de la spec §6.2**, en ese orden, con evidencias en `PRIVATE/evidencias/2026-11-XX-fase3-entrega5/`. Si la 1 o la 2 muestran que el navegador no deja descargar por HTTP, parar y volver a la spec.
- [ ] **Step 4: Compilación de prueba** de `versionCode` mayor para la prueba 3 y de `PROTOCOLO_LAN` cambiado para la 6: cambios locales que **no se confirman**. Comprobar con `git status` que no queda ninguno antes de seguir.
- [ ] **Step 5: `docs/planificacion.md`**: entrega 5 hecha, con enlace a este plan. Commit «Planificación: fase 3, entrega 5 hecha».
