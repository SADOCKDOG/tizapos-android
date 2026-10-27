# Fase 3 comanderas, entrega 1 («Empleados y emparejamiento»): plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Un móvil Android se empareja con el Core leyendo un QR, el camarero se identifica con su nombre y PIN, y el encargado puede revocar el móvil desde Gestión.

**Architecture:** Las reglas viven en casos de uso nuevos de `application/personal` (empleados y dispositivos) y `application/lan` (emparejamiento y sesiones), sin Android. Un servidor Ktor con TLS (certificado propio, generado con BouncyCastle y guardado en un PKCS12 cuya clave cifra el Keystore) expone esos casos en `/lan/v1`. La misma app arranca como Core o como Comandera según un rol que se elige una sola vez; la comandera habla con el Core por HTTPS fijando la huella del certificado que llegó en el QR.

**Tech Stack:** Kotlin 2.2.20, Room/SQLCipher, Hilt (KSP), Jetpack Compose, corrutinas, Ktor 3.2.3 (servidor Netty o CIO y cliente Android), kotlinx.serialization, BouncyCastle 1.80.2, ZXing core 3.5.3, escáner de códigos de Google Play Services 16.1.0, JUnit 4 + kotlinx-coroutines-test + Robolectric.

**Spec:** `docs/superpowers/specs/2026-10-23-fase3-comanderas-design.md` (§4 a §10).

## Global Constraints

- Rama `feat/comanderas-emparejamiento`, que sale de `main` (d8a44a9) con la spec ya en un commit (e78222c).
- Finales de línea LF. Textos, comentarios y KDoc en español, con su ortografía.
- Commits solo con la aprobación del usuario, con el pie `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Nada de amend, reset ni force push. No hacer push ni PR.
- Nada de Android en `domain/` ni en `application/` (se permite `java.security`, `javax.crypto` y `java.util`).
- Los textos de la UI y de los errores, exactos como vienen en el plan.
- Descargas autorizadas por el usuario el 2026-10-23: **Ktor 3.2.3** (servidor, cliente Android, content negotiation, status pages, kotlinx-json y `ktor-server-test-host` para pruebas) y **ZXing core 3.5.3**. BouncyCastle 1.80.2 y `play-services-code-scanner` 16.1.0 ya están en la caché. Ninguna otra dependencia nueva.
- PIN de empleado: las mismas reglas que el del encargado (`ReglasPin`: de 4 a 6 cifras). Bloqueo: `EstadoPin` (5 fallos seguidos).
- Puerto del servidor: **8443**. Rutas bajo `/lan/v1`. Errores siempre `{ "error": "...", "mensaje": "..." }`.
- Código del QR: 16 bytes aleatorios; vale una vez y 5 minutos. Token de dispositivo: 32 bytes aleatorios; el Core guarda solo su SHA-256. Sesión de empleado: 12 h, solo en memoria.
- En los tests, IPs 192.168.1.x y PIN «1234». La IP real de la impresora y la de la tablet no van al código, a los tests ni al chat.
- Antes de Gradle: `export JAVA_HOME="/c/Program Files/Java/jdk-21.0.12"`.
- Batería: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`.
- Abreviaturas de rutas: `M=app/src/main/java/es/laterraza/tpv`, `T=app/src/test/java/es/laterraza/tpv`.
- adb: con tablet y móvil conectados `adb -d` no sirve; se elige cada dispositivo por su modelo y **nunca se muestra un número de serie**. La release (`es.laterraza.tpv`) solo se instala encima y con confirmación del usuario.

---

### Task 1: Dependencias y prueba de viabilidad del servidor TLS

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Modify: `app/proguard-rules.pro`
- Create: `M/data/lan/CertificadoLan.kt`
- Create: `M/data/lan/ConfianzaFijada.kt`
- Create: `M/data/lan/ServidorLan.kt`
- Create: `M/data/lan/AlmacenClaveAndroid.kt`
- Create: `M/di/LanModule.kt`
- Modify: `M/LaTerrazaApp.kt`
- Modify: `docs/adr/0001-stack-tecnologico.md`, `docs/adr/0002-core-y-comanderas.md`
- Test: `T/data/lan/ServidorTlsTest.kt`

**Interfaces:**
- Produces:
  - `interface AlmacenClaveCertificado { fun leer(): CharArray?; fun guardar(clave: CharArray) }`
  - `data class CertificadoCore(val almacen: KeyStore, val clave: CharArray, val huella: String)` con `CertificadoCore.ALIAS = "core"`
  - `class CertificadoLan(fichero: File, claves: AlmacenClaveCertificado)` con `fun obtener(): CertificadoCore`
  - `fun huellaSha256(cert: X509Certificate): String` (64 caracteres hexadecimales en minúscula)
  - `class ConfianzaFijada(huella: String) : X509TrustManager` con `fun contexto(): SSLContext`
  - `const val PUERTO_LAN = 8443`
  - `class ServidorLan(certificados: CertificadoLan)` con `fun arrancar(puerto: Int = PUERTO_LAN, modulo: Application.() -> Unit)` y `fun detener()`
  - `fun Application.moduloPing()` (ruta `GET /lan/v1/ping` → `{"ok":true}`; la tarea 6 la sustituye)

- [ ] **Step 1: Añadir las dependencias**

En `gradle/libs.versions.toml`, en `[versions]` detrás de `androidxSqlite`:

```toml
# Fase 3 (comanderas). Ktor y ZXing se descargan: autorizado por el usuario el 2026-10-23.
# BouncyCastle y el escáner de Google ya estaban en la caché local.
ktor = "3.2.3"
zxing = "3.5.3"
bouncycastle = "1.80.2"
codeScanner = "16.1.0"
```

En `[libraries]`, al final de las de producción (antes de las de pruebas):

```toml
# --- Comanderas (fase 3) ---
ktor-server-core = { module = "io.ktor:ktor-server-core", version.ref = "ktor" }
ktor-server-netty = { module = "io.ktor:ktor-server-netty", version.ref = "ktor" }
ktor-server-cio = { module = "io.ktor:ktor-server-cio", version.ref = "ktor" }
ktor-server-content-negotiation = { module = "io.ktor:ktor-server-content-negotiation", version.ref = "ktor" }
ktor-server-status-pages = { module = "io.ktor:ktor-server-status-pages", version.ref = "ktor" }
ktor-serialization-kotlinx-json = { module = "io.ktor:ktor-serialization-kotlinx-json", version.ref = "ktor" }
ktor-client-core = { module = "io.ktor:ktor-client-core", version.ref = "ktor" }
ktor-client-android = { module = "io.ktor:ktor-client-android", version.ref = "ktor" }
ktor-client-content-negotiation = { module = "io.ktor:ktor-client-content-negotiation", version.ref = "ktor" }
ktor-server-test-host = { module = "io.ktor:ktor-server-test-host", version.ref = "ktor" }
bouncycastle-bcpkix = { module = "org.bouncycastle:bcpkix-jdk18on", version.ref = "bouncycastle" }
zxing-core = { module = "com.google.zxing:core", version.ref = "zxing" }
play-services-code-scanner = { module = "com.google.android.gms:play-services-code-scanner", version.ref = "codeScanner" }
```

En `app/build.gradle.kts`, dentro de `dependencies` detrás de `implementation(libs.kotlinx.serialization.json)`:

```kotlin
    // Comanderas (fase 3): servidor en el Core, cliente en el móvil, certificado y QR.
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.android)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.bouncycastle.bcpkix)
    implementation(libs.zxing.core)
    implementation(libs.play.services.code.scanner)
    testImplementation(libs.ktor.server.test.host)
```

Y dentro de `android { … }`, detrás de `buildTypes { … }`:

```kotlin
    // Netty y BouncyCastle traen ficheros META-INF repetidos que no hacen falta en el APK.
    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties",
                "META-INF/DEPENDENCIES",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            )
        }
    }
```

En `app/proguard-rules.pro`, al final:

```
# Fase 3: servidor Ktor (Netty) y certificado con BouncyCastle.
-keep class io.netty.** { *; }
-dontwarn io.netty.**
-dontwarn org.slf4j.**
-dontwarn reactor.blockhound.**
-dontwarn org.eclipse.jetty.**
-dontwarn com.aayushatharva.brotli4j.**
-dontwarn com.github.luben.zstd.**
-dontwarn com.jcraft.jzlib.**
-dontwarn lzma.sdk.**
-dontwarn net.jpountz.**
-dontwarn org.apache.log4j.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.jboss.marshalling.**
-dontwarn com.google.protobuf.**
-dontwarn com.ning.compress.**
-dontwarn com.oracle.svm.core.annotate.**
-dontwarn org.conscrypt.**
-dontwarn javax.naming.**
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
```

- [ ] **Step 2: Escribir el test que falla**

`T/data/lan/ServidorTlsTest.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import java.io.File
import java.net.ServerSocket
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ServidorTlsTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private class ClavesEnMemoria : AlmacenClaveCertificado {
        var clave: CharArray? = null
        override fun leer(): CharArray? = clave
        override fun guardar(clave: CharArray) { this.clave = clave }
    }

    private lateinit var claves: ClavesEnMemoria
    private lateinit var certificados: CertificadoLan
    private lateinit var servidor: ServidorLan
    private val puerto = ServerSocket(0).use { it.localPort }

    @Before
    fun preparar() {
        claves = ClavesEnMemoria()
        certificados = CertificadoLan(File(carpeta.root, "core.p12"), claves)
        servidor = ServidorLan(certificados)
        servidor.arrancar(puerto) { moduloPing() }
    }

    @After
    fun parar() = servidor.detener()

    private fun pedir(huella: String): Pair<Int, String> {
        val conexion = URL("https://127.0.0.1:$puerto/lan/v1/ping").openConnection() as HttpsURLConnection
        conexion.sslSocketFactory = ConfianzaFijada(huella).contexto().socketFactory
        conexion.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
        return conexion.responseCode to conexion.inputStream.bufferedReader().readText()
    }

    @Test
    fun `con la huella del certificado responde por TLS`() {
        val (codigo, cuerpo) = pedir(certificados.obtener().huella)
        assertEquals(200, codigo)
        assertEquals("{\"ok\":true}", cuerpo)
    }

    @Test(expected = SSLHandshakeException::class)
    fun `con otra huella no se conecta`() {
        pedir("0".repeat(64))
    }

    @Test
    fun `el certificado se guarda y se reutiliza`() {
        val primero = certificados.obtener().huella
        val otraVez = CertificadoLan(File(carpeta.root, "core.p12"), claves).obtener().huella
        assertEquals(primero, otraVez)
        assertEquals(64, primero.length)
        assertTrue(primero.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `sin la clave guardada se genera otro certificado`() {
        val primero = certificados.obtener().huella
        val otro = CertificadoLan(File(carpeta.root, "core.p12"), ClavesEnMemoria()).obtener().huella
        assertTrue(primero != otro)
    }
}
```

- [ ] **Step 3: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.ServidorTlsTest' -q`
Expected: FAIL al compilar: `Unresolved reference: CertificadoLan`, `ServidorLan`, `ConfianzaFijada`, `moduloPing`.

- [ ] **Step 4: Implementar**

`M/data/lan/CertificadoLan.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/** Dónde se guarda la contraseña del almacén del certificado (en Android, cifrada con el Keystore). */
interface AlmacenClaveCertificado {
    fun leer(): CharArray?
    fun guardar(clave: CharArray)
}

/** El certificado del Core listo para el servidor, con la huella que viaja en el QR. */
class CertificadoCore(val almacen: KeyStore, val clave: CharArray, val huella: String) {
    companion object {
        const val ALIAS = "core"
    }
}

/** SHA-256 del certificado en DER, en hexadecimal minúscula: 64 caracteres. */
fun huellaSha256(cert: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }

private const val VALIDEZ_MS = 20L * 365 * 24 * 60 * 60 * 1000

/**
 * El certificado propio del Core (spec §6.2): clave EC P-256 y autofirmado, válido
 * 20 años, en un PKCS12 en la carpeta privada de la app. Si falta el fichero o su
 * contraseña, o no se puede abrir, se genera otro: las comanderas tendrán que
 * emparejarse de nuevo.
 */
class CertificadoLan(private val fichero: File, private val claves: AlmacenClaveCertificado) {

    private var cargado: CertificadoCore? = null

    @Synchronized
    fun obtener(): CertificadoCore {
        cargado?.let { return it }
        val existente = claves.leer()?.let { clave -> runCatching { cargar(clave) }.getOrNull() }
        return (existente ?: generar()).also { cargado = it }
    }

    private fun cargar(clave: CharArray): CertificadoCore? {
        if (!fichero.isFile) return null
        val ks = KeyStore.getInstance("PKCS12").apply { fichero.inputStream().use { load(it, clave) } }
        val cert = ks.getCertificate(CertificadoCore.ALIAS) as? X509Certificate ?: return null
        return CertificadoCore(ks, clave, huellaSha256(cert))
    }

    private fun generar(): CertificadoCore {
        val par = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), SecureRandom()) }.generateKeyPair()
        val nombre = X500Name("CN=La Terraza Core")
        val ahora = System.currentTimeMillis()
        val firmante = JcaContentSignerBuilder("SHA256withECDSA").build(par.private)
        val cert = JcaX509CertificateConverter().getCertificate(
            JcaX509v3CertificateBuilder(
                nombre,
                BigInteger(64, SecureRandom()),
                Date(ahora - 60_000L),
                Date(ahora + VALIDEZ_MS),
                nombre,
                par.public,
            ).build(firmante),
        )
        val clave = CharArray(32).also { c ->
            val azar = SecureRandom()
            val letras = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            for (i in c.indices) c[i] = letras[azar.nextInt(letras.length)]
        }
        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry(CertificadoCore.ALIAS, par.private, clave, arrayOf(cert))
        }
        fichero.parentFile?.mkdirs()
        val temporal = File(fichero.parentFile, fichero.name + ".nuevo")
        temporal.outputStream().use { ks.store(it, clave) }
        check(temporal.renameTo(fichero) || (fichero.delete() && temporal.renameTo(fichero))) { "No se pudo guardar el certificado" }
        claves.guardar(clave)
        return CertificadoCore(ks, clave, huellaSha256(cert))
    }
}
```

`M/data/lan/ConfianzaFijada.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Solo acepta el certificado cuya huella llegó en el QR (spec §7.2). No se fía de
 * ninguna autoridad: el Core usa un certificado propio en una IP de la red local.
 */
class ConfianzaFijada(huella: String) : X509TrustManager {

    private val esperada = huella.lowercase().toByteArray()

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        val cert = chain.firstOrNull() ?: throw CertificateException("Sin certificado")
        if (!MessageDigest.isEqual(huellaSha256(cert).toByteArray(), esperada)) throw CertificateException("La caja no es la del QR")
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
        throw CertificateException("No se aceptan certificados de cliente")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    fun contexto(): SSLContext = SSLContext.getInstance("TLS").apply { init(null, arrayOf(this@ConfianzaFijada), SecureRandom()) }
}
```

`M/data/lan/ServidorLan.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import io.ktor.http.ContentType
import io.ktor.server.application.Application
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

/** El puerto del servidor de comanderas (spec §6.3). */
const val PUERTO_LAN = 8443

/** Comprobación mínima de que el servidor responde. La tarea 6 la sustituye por `moduloLan`. */
fun Application.moduloPing() {
    routing {
        get("/lan/v1/ping") { call.respondText("{\"ok\":true}", ContentType.Application.Json) }
    }
}

/** El servidor HTTPS del Core en la red local. Solo HTTPS: nada viaja en claro por el Wi-Fi. */
class ServidorLan(private val certificados: CertificadoLan) {

    private var servidor: EmbeddedServer<*, *>? = null

    @Synchronized
    fun arrancar(puerto: Int = PUERTO_LAN, modulo: Application.() -> Unit) {
        check(servidor == null) { "El servidor ya está en marcha" }
        val cert = certificados.obtener()
        servidor = embeddedServer(
            Netty,
            environment = applicationEnvironment(),
            configure = {
                sslConnector(
                    keyStore = cert.almacen,
                    keyAlias = CertificadoCore.ALIAS,
                    keyStorePassword = { cert.clave },
                    privateKeyPassword = { cert.clave },
                ) {
                    host = "0.0.0.0"
                    port = puerto
                }
            },
            module = modulo,
        ).also { it.start(wait = false) }
    }

    @Synchronized
    fun detener() {
        servidor?.stop(gracePeriodMillis = 200, timeoutMillis = 1_000)
        servidor = null
    }
}
```

**Comprobación CIO o Netty (spec §6.1).** Antes de seguir, prueba el motor CIO, que es el que eligió el ADR 0002: en `ServidorLan.kt` cambia `import io.ktor.server.netty.Netty` por `import io.ktor.server.cio.CIO`, `Netty` por `CIO` en `embeddedServer(...)`, y en `app/build.gradle.kts` `libs.ktor.server.netty` por `libs.ktor.server.cio`. Ejecuta el test del paso 5.
- Si los cuatro tests pasan con CIO, **quédate con CIO**: borra `ktor-server-netty` del catálogo, las líneas de Netty de `proguard-rules.pro` y la exclusión `META-INF/io.netty.versions.properties`.
- Si falla (CIO no admite `sslConnector`, o el handshake no termina), **vuelve a Netty** tal como está arriba y borra `ktor-server-cio` del catálogo.
Apunta en el informe qué motor quedó y por qué.

`M/data/lan/AlmacenClaveAndroid.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.data.gestion.Cifrador

/** La contraseña del PKCS12 del Core, cifrada con el Keystore, en sus propias preferencias. */
class AlmacenClaveAndroid(private val prefs: SharedPreferences, private val cifrador: Cifrador) : AlmacenClaveCertificado {

    override fun leer(): CharArray? = try {
        prefs.getString(CLAVE, null)?.let { String(cifrador.descifrar(Base64.decode(it, Base64.NO_WRAP))).toCharArray() }
    } catch (e: Exception) {
        null
    }

    override fun guardar(clave: CharArray) {
        val cifrada = cifrador.cifrar(String(clave).toByteArray())
        check(prefs.edit().putString(CLAVE, Base64.encodeToString(cifrada, Base64.NO_WRAP)).commit()) { "No se pudo guardar la clave del certificado" }
    }

    companion object {
        const val PREFERENCIAS = "terraza_lan"
        private const val CLAVE = "clave_certificado"
    }
}
```

`M/di/LanModule.kt`:

```kotlin
package es.laterraza.tpv.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.data.gestion.CifradorKeystore
import es.laterraza.tpv.data.lan.AlmacenClaveAndroid
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.data.lan.ServidorLan
import java.io.File
import javax.inject.Singleton

/** El servidor de comanderas y su certificado (spec §6). */
@Module
@InstallIn(SingletonComponent::class)
object LanModule {
    @Provides
    @Singleton
    fun certificado(@ApplicationContext context: Context, cifrador: CifradorKeystore): CertificadoLan = CertificadoLan(
        File(context.filesDir, "lan/core.p12"),
        AlmacenClaveAndroid(context.getSharedPreferences(AlmacenClaveAndroid.PREFERENCIAS, Context.MODE_PRIVATE), cifrador),
    )

    @Provides
    @Singleton
    fun servidor(certificado: CertificadoLan): ServidorLan = ServidorLan(certificado)
}
```

En `M/LaTerrazaApp.kt`:
- Imports: `es.laterraza.tpv.data.lan.ServidorLan` y `es.laterraza.tpv.data.lan.moduloPing`.
- Detrás de `lateinit var cola: Provider<ColaImpresion>`:

```kotlin
    /** Con `Provider`, el servidor (y su certificado, que usa el Keystore) se crea fuera del hilo principal. */
    @Inject
    lateinit var servidor: Provider<ServidorLan>
```

- Dentro de `alcance.launch { … }`, justo después del bloque `try { datosListos.await() } catch …` y antes del `launch { … consultarEstados() … }`:

```kotlin
            launch {
                try {
                    servidor.get().arrancar { moduloPing() }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e("ServidorLan", "No se ha podido arrancar el servidor de comanderas", e)
                }
            }
```

- [ ] **Step 5: Ver que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.ServidorTlsTest' -q`
Expected: PASS (4 tests). Haz aquí la comprobación CIO o Netty del paso 4.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q` y además `./gradlew :app:assembleRelease -q` (sin `keystore.properties` sale sin firmar).
Expected: PASS. Si R8 se queja de clases que faltan, añade el `-dontwarn` exacto que indique su mensaje (`missing_rules.txt` en `app/build/outputs/mapping/release/`) y apúntalo en el informe.

- [ ] **Step 6: Prueba en la tablet (la hace el controlador, no el implementador)**

El implementador **no** usa adb. Deja escrito en el informe que la comprobación en la tablet queda pendiente. El controlador:
1. Instala la debug en la tablet (elegida por modelo).
2. `adb -s <tablet> forward tcp:18443 tcp:8443` y `curl -sk https://127.0.0.1:18443/lan/v1/ping`.
Expected: `{"ok":true}`. Si el servidor no arranca en Android, se para y se decide con el usuario (spec §6.1).

- [ ] **Step 7: Documentación**

En `docs/adr/0001-stack-tecnologico.md`, al final de la tabla de versiones añade las filas:

```markdown
| Servidor y cliente LAN | Ktor (servidor <motor elegido>, cliente Android) | 3.2.3 |
| Certificado del Core | BouncyCastle (bcpkix-jdk18on) | 1.80.2 |
| QR | ZXing core · escáner de Google Play Services | 3.5.3 · 16.1.0 |
```

(cambia `<motor elegido>` por `Netty` o `CIO`), y debajo de la nota de la caché:

```markdown
> **Excepción (2026-10-23, fase 3):** Ktor 3.2.3 y ZXing core 3.5.3 no estaban en la
> caché y se descargaron de Maven Central con la autorización del usuario.
```

En `docs/adr/0002-core-y-comanderas.md`, en la tabla «Protocolo Core ↔ comandera», la fila «Transporte» pasa a: `HTTP/JSON sobre la LAN con TLS. Servidor embebido en el Core (Ktor, motor <motor elegido>: <una frase con el motivo>)`.

- [ ] **Step 8: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/proguard-rules.pro $M/data/lan $M/di/LanModule.kt $M/LaTerrazaApp.kt $T/data/lan docs/adr/0001-stack-tecnologico.md docs/adr/0002-core-y-comanderas.md
git commit -m "Comanderas: servidor TLS en el Core con certificado propio

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Empleados con nombre y PIN (dominio, Room y casos)

**Files:**
- Create: `M/domain/personal/Empleado.kt`
- Create: `M/application/personal/Puertos.kt`
- Create: `M/application/personal/Empleados.kt`
- Modify: `M/application/gestion/Pin.kt:16` (`validarNuevo` pasa a `internal`)
- Modify: `M/application/Puertos.kt` (`TipoEvento` y `TipoEntidad`)
- Create: `M/data/db/PersonalDao.kt`
- Modify: `M/data/db/PosDatabase.kt` (`abstract fun personal(): PersonalDao`)
- Create: `M/data/personal/CodificadorPinPbkdf2.kt`
- Create: `M/data/repo/RoomEmpleadosRepository.kt`
- Create: `M/di/PersonalModule.kt`
- Modify: `T/application/Fakes.kt` (`FakeEmpleados`, `FakeCodificadorPin` y campos del `Escenario`)
- Test: `T/application/personal/EmpleadosCasosTest.kt`, `T/data/RoomEmpleadosRepositoryTest.kt`, `T/data/personal/CodificadorPinPbkdf2Test.kt`

**Interfaces:**
- Consumes: `ReglasPin`, `validarNuevo(pin, repetido)` de `Pin.kt`, `SesionEncargado`, `exigirEncargado`, `nuevoEvento`.
- Produces:
  - `enum class RolEmpleado { ENCARGADO, CAMARERO }`
  - `data class Empleado(val id: String, val nombre: String, val rol: RolEmpleado, val activo: Boolean = true, val tienePin: Boolean = false)`
  - `const val NOMBRE_EMPLEADO_MAXIMO = 40`, `fun erroresNombreEmpleado(nombre: String, otrosActivos: List<Empleado>): List<ErrorCampo>`
  - `interface EmpleadosRepository { fun observar(): Flow<List<Empleado>>; suspend fun todos(): List<Empleado>; suspend fun empleado(id: String): Empleado?; suspend fun insertar(e: Empleado, pinHash: String); suspend fun actualizar(e: Empleado); suspend fun cambiarPin(id: String, pinHash: String); suspend fun pinHash(id: String): String? }`
  - `interface CodificadorPin { fun codificar(pin: String): String; fun comprueba(pin: String, guardado: String): Boolean }`
  - Casos: `ConsultarEmpleados` (`invoke(): Flow<List<Empleado>>`, `suspend fun activos(): List<Empleado>`), `AltaEmpleado` (`invoke(nombre, pin, repetido): String`), `CambiarPinEmpleado` (`invoke(id, pin, repetido)`), `BajaEmpleado` (`invoke(id)`), `RecuperarEmpleado` (`invoke(id)`), y `class CasosPersonal` que los agrupa.
  - `TipoEvento.EMPLEADO_CREADO = "EMPLOYEE_CREATED"`, `EMPLEADO_PIN_CAMBIADO = "EMPLOYEE_PIN_CHANGED"`, `EMPLEADO_BAJA = "EMPLOYEE_DEACTIVATED"`, `EMPLEADO_RECUPERADO = "EMPLOYEE_REACTIVATED"`, `EMPLEADO_PIN_FALLIDO = "EMPLOYEE_PIN_FAILED"`; `TipoEntidad.EMPLEADO = "employee"`.
  - `Escenario.empleados: FakeEmpleados`, `Escenario.codificadorPin: FakeCodificadorPin`, `Escenario.personal: CasosPersonal`.

- [ ] **Step 1: Escribir los tests que fallan**

`T/application/personal/EmpleadosCasosTest.kt`:

```kotlin
package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmpleadosCasosTest {

    private val e = Escenario().also { it.sesion.abrir() }

    @Test
    fun `alta de un camarero con nombre y PIN`() = runTest {
        val id = e.personal.alta("  Paco ", "1234", "1234")
        val paco = e.empleados.empleado(id)!!
        assertEquals("Paco", paco.nombre)
        assertEquals(RolEmpleado.CAMARERO, paco.rol)
        assertTrue(paco.activo)
        assertTrue(paco.tienePin)
        assertEquals("cod:1234", e.empleados.pinHash(id))
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.EMPLEADO_CREADO }
        assertEquals("Paco", ev.datos["nombre"])
        assertFalse(ev.datos.values.any { it.contains("1234") })
    }

    @Test
    fun `sin la sesión del encargado no se da de alta`() = runTest {
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { e.personal.alta("Paco", "1234", "1234") }
    }

    @Test
    fun `nombre vacío, largo o repetido entre los activos`() = runTest {
        e.personal.alta("Paco", "1234", "1234")
        val vacio = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta(" ", "1234", "1234") }
        assertEquals("Escribe el nombre", vacio.errores.single().texto)
        val largo = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta("x".repeat(41), "1234", "1234") }
        assertEquals("Como mucho 40 letras", largo.errores.single().texto)
        val repetido = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta("paco", "1234", "1234") }
        assertEquals("Ya hay un empleado activo con ese nombre", repetido.errores.single().texto)
    }

    @Test
    fun `el PIN sigue las reglas del encargado`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta("Paco", "12", "12") }
        assertEquals("pin", err.errores.single().campo)
        val distintos = esperaError<ErrorCuenta.DatosNoValidos> { e.personal.alta("Paco", "1234", "4321") }
        assertEquals("Los dos PIN no coinciden", distintos.errores.single().texto)
    }

    @Test
    fun `cambiar el PIN de un camarero`() = runTest {
        val id = e.personal.alta("Paco", "1234", "1234")
        e.personal.cambiarPin(id, "5678", "5678")
        assertEquals("cod:5678", e.empleados.pinHash(id))
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.EMPLEADO_PIN_CAMBIADO })
    }

    @Test
    fun `el encargado no se cambia ni se da de baja aquí`() = runTest {
        val cambio = esperaError<ErrorCuenta.TransicionInvalida> { e.personal.cambiarPin(SesionEncargado.ENCARGADO_ID, "5678", "5678") }
        assertEquals("El PIN del encargado se cambia en Permisos", cambio.message)
        val baja = esperaError<ErrorCuenta.TransicionInvalida> { e.personal.baja(SesionEncargado.ENCARGADO_ID) }
        assertEquals("El encargado no se puede dar de baja", baja.message)
    }

    @Test
    fun `baja y recuperar`() = runTest {
        val id = e.personal.alta("Paco", "1234", "1234")
        e.personal.baja(id)
        assertFalse(e.empleados.empleado(id)!!.activo)
        e.personal.alta("Paco", "1111", "1111")
        val choque = esperaError<ErrorCuenta.TransicionInvalida> { e.personal.recuperar(id) }
        assertEquals("Ya hay un empleado activo llamado Paco", choque.message)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.EMPLEADO_BAJA })
    }

    @Test
    fun `la lista no enseña al camarero genérico y los activos van primero`() = runTest {
        val b = e.personal.alta("Bea", "1234", "1234")
        e.personal.alta("Ana", "1234", "1234")
        e.personal.baja(b)
        val lista = e.personal.consultar().first()
        assertEquals(listOf("Ana", "Encargado", "Bea"), lista.map { it.nombre })
        assertFalse(lista.any { it.id == SesionEncargado.CAMARERO_ID })
        assertEquals(listOf("Ana", "Encargado"), e.personal.consultar.activos().map { it.nombre })
    }
}
```

`T/data/personal/CodificadorPinPbkdf2Test.kt`:

```kotlin
package es.laterraza.tpv.data.personal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodificadorPinPbkdf2Test {

    private val c = CodificadorPinPbkdf2(iteraciones = 1_000)

    @Test
    fun `comprueba el PIN bueno y rechaza el malo`() {
        val guardado = c.codificar("1234")
        assertTrue(c.comprueba("1234", guardado))
        assertFalse(c.comprueba("1235", guardado))
        assertFalse(guardado.contains("1234"))
    }

    @Test
    fun `cada vez lleva otra sal`() {
        assertNotEquals(c.codificar("1234"), c.codificar("1234"))
    }

    @Test
    fun `lo guardado roto cuenta como incorrecto`() {
        assertFalse(c.comprueba("1234", "basura"))
        assertFalse(c.comprueba("1234", "pbkdf2\$x\$y\$z"))
    }
}
```

`T/data/RoomEmpleadosRepositoryTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomEmpleadosRepository
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomEmpleadosRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomEmpleadosRepository

    @Before
    fun preparar() = runTest {
        db = baseEnMemoria()
        cargarFixture(db)
        repo = RoomEmpleadosRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `alta, PIN, cambios y lista ordenada`() = runTest {
        repo.insertar(Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO), "hash-1")
        val paco = repo.empleado("emp-paco")!!
        assertTrue(paco.tienePin)
        assertEquals(RolEmpleado.CAMARERO, paco.rol)
        assertEquals("hash-1", repo.pinHash("emp-paco"))
        repo.cambiarPin("emp-paco", "hash-2")
        assertEquals("hash-2", repo.pinHash("emp-paco"))
        repo.actualizar(paco.copy(activo = false))
        assertFalse(repo.empleado("emp-paco")!!.activo)
        assertEquals("emp-paco", repo.observar().first().last().id)
        assertNull(repo.empleado("emp-nadie"))
    }
}
```

(`baseEnMemoria()` y `cargarFixture(db)` ya existen en `T/data/BaseDePrueba.kt`; el fixture carga «Encargado» y «Camarero».)

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.personal.*' --tests 'es.laterraza.tpv.data.personal.*' --tests 'es.laterraza.tpv.data.RoomEmpleadosRepositoryTest' -q`
Expected: FAIL al compilar: `Unresolved reference: personal`, `Empleado`, `CodificadorPinPbkdf2`, `RoomEmpleadosRepository`.

- [ ] **Step 3: Implementar**

`M/domain/personal/Empleado.kt`:

```kotlin
package es.laterraza.tpv.domain.personal

import es.laterraza.tpv.domain.carta.ErrorCampo

/** Los dos roles de la fase 3; los permisos finos llegan en la fase 4. */
enum class RolEmpleado { ENCARGADO, CAMARERO }

/** Quien trabaja en el bar. El PIN no está aquí: solo si tiene uno. */
data class Empleado(
    val id: String,
    val nombre: String,
    val rol: RolEmpleado,
    val activo: Boolean = true,
    val tienePin: Boolean = false,
)

const val NOMBRE_EMPLEADO_MAXIMO = 40

/** El nombre es obligatorio, corto y único entre los activos (spec §4.2). */
fun erroresNombreEmpleado(nombre: String, otrosActivos: List<Empleado>): List<ErrorCampo> {
    val n = nombre.trim()
    val texto = when {
        n.isEmpty() -> "Escribe el nombre"
        n.length > NOMBRE_EMPLEADO_MAXIMO -> "Como mucho 40 letras"
        otrosActivos.any { it.nombre.equals(n, ignoreCase = true) } -> "Ya hay un empleado activo con ese nombre"
        else -> return emptyList()
    }
    return listOf(ErrorCampo("nombre", texto))
}
```

`M/application/personal/Puertos.kt`:

```kotlin
package es.laterraza.tpv.application.personal

import es.laterraza.tpv.domain.personal.Empleado
import kotlinx.coroutines.flow.Flow

/** Los empleados, en la tabla `employees`. Nunca se borran. */
interface EmpleadosRepository {
    /** Los activos primero; dentro, por nombre. */
    fun observar(): Flow<List<Empleado>>
    suspend fun todos(): List<Empleado>
    suspend fun empleado(id: String): Empleado?
    suspend fun insertar(e: Empleado, pinHash: String)

    /** Nombre, rol y activo; el PIN se cambia con [cambiarPin]. */
    suspend fun actualizar(e: Empleado)
    suspend fun cambiarPin(id: String, pinHash: String)
    suspend fun pinHash(id: String): String?
}

/** Hash del PIN con sal (PBKDF2). Nunca se guarda ni se registra el PIN en claro. */
interface CodificadorPin {
    fun codificar(pin: String): String
    fun comprueba(pin: String, guardado: String): Boolean
}
```

`M/application/personal/Empleados.kt`:

```kotlin
package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.gestion.validarNuevo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.erroresNombreEmpleado
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val QUE = "cambiar el personal"

/** El genérico «Camarero» firma lo que se hace en la tablet sin PIN: no es una persona. */
private fun Empleado.visible() = id != SesionEncargado.CAMARERO_ID

private val ORDEN = compareByDescending<Empleado> { it.activo }.thenBy { it.nombre.lowercase() }

class ConsultarEmpleados @Inject constructor(private val empleados: EmpleadosRepository) {
    operator fun invoke(): Flow<List<Empleado>> = empleados.observar().map { l -> l.filter { it.visible() }.sortedWith(ORDEN) }

    /** Los que pueden entrar en una comandera. */
    suspend fun activos(): List<Empleado> = empleados.todos().filter { it.visible() && it.activo }.sortedWith(ORDEN)
}

/** Alta de un camarero con su PIN. Devuelve el id. */
class AltaEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val codificador: CodificadorPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(nombre: String, pin: String, repetido: String): String = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val errores = erroresNombreEmpleado(nombre, empleados.todos().filter { it.visible() && it.activo })
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        validarNuevo(pin, repetido)
        val nuevo = Empleado(ids.nuevo(), nombre.trim(), RolEmpleado.CAMARERO, activo = true, tienePin = true)
        empleados.insertar(nuevo, codificador.codificar(pin))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_CREADO, TipoEntidad.EMPLEADO, nuevo.id, mapOf("nombre" to nuevo.nombre)))
        nuevo.id
    }
}

class CambiarPinEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val codificador: CodificadorPin,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, pin: String, repetido: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        if (id == SesionEncargado.ENCARGADO_ID) throw ErrorCuenta.TransicionInvalida("El PIN del encargado se cambia en Permisos")
        val e = empleados.empleado(id)?.takeIf { it.visible() } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        validarNuevo(pin, repetido)
        empleados.cambiarPin(id, codificador.codificar(pin))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_PIN_CAMBIADO, TipoEntidad.EMPLEADO, id, mapOf("nombre" to e.nombre)))
    }
}

/** Nunca se borra: lo que hizo sigue firmado con su id. Sus sesiones caen en la siguiente petición. */
class BajaEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        if (id == SesionEncargado.ENCARGADO_ID) throw ErrorCuenta.TransicionInvalida("El encargado no se puede dar de baja")
        val e = empleados.empleado(id)?.takeIf { it.visible() } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        if (!e.activo) return@ejecutar
        empleados.actualizar(e.copy(activo = false))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_BAJA, TipoEntidad.EMPLEADO, id, mapOf("nombre" to e.nombre)))
    }
}

class RecuperarEmpleado @Inject constructor(
    private val tx: Transaccion,
    private val empleados: EmpleadosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val e = empleados.empleado(id)?.takeIf { it.visible() } ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        if (e.activo) return@ejecutar
        if (empleados.todos().any { it.activo && it.visible() && it.nombre.equals(e.nombre, ignoreCase = true) }) {
            throw ErrorCuenta.TransicionInvalida("Ya hay un empleado activo llamado ${e.nombre}")
        }
        empleados.actualizar(e.copy(activo = true))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.EMPLEADO_RECUPERADO, TipoEntidad.EMPLEADO, id, mapOf("nombre" to e.nombre)))
    }
}

/** Lo que usa Gestión › Personal. */
class CasosPersonal @Inject constructor(
    val consultar: ConsultarEmpleados,
    val alta: AltaEmpleado,
    val cambiarPin: CambiarPinEmpleado,
    val baja: BajaEmpleado,
    val recuperar: RecuperarEmpleado,
)
```

En `M/application/gestion/Pin.kt`, la línea `private fun validarNuevo(pin: String, repetido: String) {` pasa a `internal fun validarNuevo(pin: String, repetido: String) {`.

En `M/application/Puertos.kt`, dentro de `object TipoEvento`, al final:

```kotlin
    const val EMPLEADO_CREADO = "EMPLOYEE_CREATED"
    const val EMPLEADO_PIN_CAMBIADO = "EMPLOYEE_PIN_CHANGED"
    const val EMPLEADO_BAJA = "EMPLOYEE_DEACTIVATED"
    const val EMPLEADO_RECUPERADO = "EMPLOYEE_REACTIVATED"
    const val EMPLEADO_PIN_FALLIDO = "EMPLOYEE_PIN_FAILED"
```

y dentro de `object TipoEntidad`, al final: `const val EMPLEADO = "employee"`.

`M/data/db/PersonalDao.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PersonalDao {
    @Query("SELECT * FROM employees ORDER BY is_active DESC, name")
    fun observeEmployees(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees ORDER BY is_active DESC, name")
    suspend fun employees(): List<EmployeeEntity>

    @Query("SELECT * FROM employees WHERE id = :id")
    suspend fun employee(id: String): EmployeeEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEmployee(row: EmployeeEntity)

    @Query("UPDATE employees SET name = :name, role = :role, is_active = :active WHERE id = :id")
    suspend fun updateEmployee(id: String, name: String, role: String, active: Boolean)

    @Query("UPDATE employees SET pin_hash = :hash WHERE id = :id")
    suspend fun updatePin(id: String, hash: String)
}
```

En `M/data/db/PosDatabase.kt`, detrás de `abstract fun printJobs(): PrintJobDao`: `abstract fun personal(): PersonalDao`. (La tabla `employees` ya existe: no cambia la versión.)

`M/data/repo/RoomEmpleadosRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.data.db.EmployeeEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun EmployeeEntity.aDominio() = Empleado(
    id = id,
    nombre = name,
    rol = if (role == RolEmpleado.ENCARGADO.name) RolEmpleado.ENCARGADO else RolEmpleado.CAMARERO,
    activo = isActive,
    tienePin = pinHash != null,
)

/** Las transacciones las abre el caso de uso. */
class RoomEmpleadosRepository @Inject constructor(db: PosDatabase) : EmpleadosRepository {
    private val dao = db.personal()

    override fun observar(): Flow<List<Empleado>> = dao.observeEmployees().map { l -> l.map { it.aDominio() } }
    override suspend fun todos(): List<Empleado> = dao.employees().map { it.aDominio() }
    override suspend fun empleado(id: String): Empleado? = dao.employee(id)?.aDominio()
    override suspend fun insertar(e: Empleado, pinHash: String) =
        dao.insertEmployee(EmployeeEntity(e.id, e.nombre, e.rol.name, pinHash, e.activo))
    override suspend fun actualizar(e: Empleado) = dao.updateEmployee(e.id, e.nombre, e.rol.name, e.activo)
    override suspend fun cambiarPin(id: String, pinHash: String) = dao.updatePin(id, pinHash)
    override suspend fun pinHash(id: String): String? = dao.employee(id)?.pinHash
}
```

`M/data/personal/CodificadorPinPbkdf2.kt`:

```kotlin
package es.laterraza.tpv.data.personal

import es.laterraza.tpv.application.personal.CodificadorPin
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject

/**
 * `pbkdf2$<iteraciones>$<sal>$<hash>` en Base64: el mismo PBKDF2 que el PIN del
 * encargado, pero en la base (cifrada con SQLCipher), porque hay uno por empleado.
 */
class CodificadorPinPbkdf2(private val iteraciones: Int) : CodificadorPin {

    @Inject
    constructor() : this(ITERACIONES)

    override fun codificar(pin: String): String {
        val sal = ByteArray(SAL).also { SecureRandom().nextBytes(it) }
        val b64 = Base64.getEncoder()
        return "pbkdf2\$$iteraciones\$${b64.encodeToString(sal)}\$${b64.encodeToString(derivar(pin, sal, iteraciones))}"
    }

    override fun comprueba(pin: String, guardado: String): Boolean = try {
        val partes = guardado.split('$')
        if (partes.size != 4 || partes[0] != "pbkdf2") {
            false
        } else {
            val b64 = Base64.getDecoder()
            MessageDigest.isEqual(derivar(pin, b64.decode(partes[2]), partes[1].toInt()), b64.decode(partes[3]))
        }
    } catch (e: IllegalArgumentException) {
        false
    }

    private fun derivar(pin: String, sal: ByteArray, n: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), sal, n, 256)).encoded

    private companion object {
        const val SAL = 16
        const val ITERACIONES = 120_000
    }
}
```

`M/di/PersonalModule.kt`:

```kotlin
package es.laterraza.tpv.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.personal.CodificadorPin
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.data.personal.CodificadorPinPbkdf2
import es.laterraza.tpv.data.repo.RoomEmpleadosRepository

/** Empleados y su PIN (fase 3). */
@Module
@InstallIn(SingletonComponent::class)
abstract class PersonalModule {
    @Binds abstract fun empleados(impl: RoomEmpleadosRepository): EmpleadosRepository
    @Binds abstract fun codificadorPin(impl: CodificadorPinPbkdf2): CodificadorPin
}
```

En `T/application/Fakes.kt`, detrás de `class FakeAlmacenPin`:

```kotlin
class FakeEmpleados : EmpleadosRepository {
    val flujo = MutableStateFlow(
        listOf(
            Empleado(SesionEncargado.ENCARGADO_ID, "Encargado", RolEmpleado.ENCARGADO),
            Empleado(SesionEncargado.CAMARERO_ID, "Camarero", RolEmpleado.CAMARERO),
        ),
    )
    val hashes = mutableMapOf<String, String>()
    override fun observar(): Flow<List<Empleado>> = flujo
    override suspend fun todos(): List<Empleado> = flujo.value
    override suspend fun empleado(id: String): Empleado? = flujo.value.firstOrNull { it.id == id }
    override suspend fun insertar(e: Empleado, pinHash: String) {
        check(flujo.value.none { it.id == e.id }) { "empleado repetido" }
        flujo.value = flujo.value + e.copy(tienePin = true)
        hashes[e.id] = pinHash
    }
    override suspend fun actualizar(e: Empleado) {
        flujo.value = flujo.value.map { if (it.id == e.id) e.copy(tienePin = it.tienePin) else it }
    }
    override suspend fun cambiarPin(id: String, pinHash: String) {
        hashes[id] = pinHash
        flujo.value = flujo.value.map { if (it.id == id) it.copy(tienePin = true) else it }
    }
    override suspend fun pinHash(id: String): String? = hashes[id]
}

/** «cod:<pin>»: basta para comprobar que el caso guarda el hash y no el PIN. */
class FakeCodificadorPin : CodificadorPin {
    override fun codificar(pin: String) = "cod:$pin"
    override fun comprueba(pin: String, guardado: String) = guardado == "cod:$pin"
}
```

(imports: `es.laterraza.tpv.application.personal.CodificadorPin`, `…EmpleadosRepository`, `es.laterraza.tpv.domain.personal.Empleado`, `…RolEmpleado`; `SesionEncargado`, `MutableStateFlow` y `Flow` ya están).

En `Escenario`, detrás de `val sesion = SesionEncargado(reloj, actor)`:

```kotlin
    val empleados = FakeEmpleados()
    val codificadorPin = FakeCodificadorPin()
```

y al final de los casos de `Escenario` (detrás de `val codificador = FakeCodificador()`):

```kotlin
    val personal = CasosPersonal(
        ConsultarEmpleados(empleados),
        AltaEmpleado(tx, empleados, codificadorPin, sesion, auditoria, reloj, FakeIds("emp")),
        CambiarPinEmpleado(tx, empleados, codificadorPin, sesion, auditoria, reloj, ids),
        BajaEmpleado(tx, empleados, sesion, auditoria, reloj, ids),
        RecuperarEmpleado(tx, empleados, sesion, auditoria, reloj, ids),
    )
```

(imports de `es.laterraza.tpv.application.personal.*` que hagan falta).

- [ ] **Step 4: Ver que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.personal.*' --tests 'es.laterraza.tpv.data.personal.*' --tests 'es.laterraza.tpv.data.RoomEmpleadosRepositoryTest' -q`
Expected: PASS.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS (Room valida las consultas nuevas al compilar; Hilt, los `@Binds`).

- [ ] **Step 5: Commit**

```bash
git add $M/domain/personal $M/application/personal $M/application/gestion/Pin.kt $M/application/Puertos.kt $M/data/db/PersonalDao.kt $M/data/db/PosDatabase.kt $M/data/personal $M/data/repo/RoomEmpleadosRepository.kt $M/di/PersonalModule.kt $T/application/Fakes.kt $T/application/personal $T/data/personal $T/data/RoomEmpleadosRepositoryTest.kt
git commit -m "Personal: empleados con nombre y PIN

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Gestión › Personal

**Files:**
- Create: `M/ui/core/gestion/PersonalGestionViewModel.kt`
- Create: `M/ui/core/gestion/PersonalGestionPantalla.kt`
- Modify: `M/ui/core/gestion/GestionPantalla.kt` (pestaña y parámetro)
- Modify: `M/ui/core/gestion/RegistroViewModel.kt` (textos de los eventos nuevos)
- Modify: `M/ui/core/CasosCore.kt` (`val personal: CasosPersonal`)
- Modify: `M/ui/core/MainActivity.kt` (crear el ViewModel y pasarlo)
- Test: `T/ui/core/gestion/PersonalGestionViewModelTest.kt`

**Interfaces:**
- Consumes: `CasosPersonal` y `Escenario.personal` (tarea 2).
- Produces:
  - `data class FichaEmpleado(val id: String?, val nombre: String, val pin: String = "", val repetido: String = "", val errores: List<ErrorCampo> = emptyList())`
  - `data class VistaPersonal(val empleados: List<Empleado> = emptyList(), val ficha: FichaEmpleado? = null, val cargada: Boolean = false)`
  - `class PersonalGestionViewModel(casos: CasosPersonal)` con `nuevo()`, `cambiarPin(e: Empleado)`, `cambiar(f: FichaEmpleado)`, `cerrarFicha()`, `guardar()`, `darDeBaja(e)`, `recuperar(e)`
  - `Pestana.PERSONAL("Personal")`
  - `CasosCore.personal: CasosPersonal`

- [ ] **Step 1: Escribir el test que falla**

`T/ui/core/gestion/PersonalGestionViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class PersonalGestionViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val e = Escenario().also { it.sesion.abrir() }
    private val vm by lazy { PersonalGestionViewModel(e.personal) }

    @Test
    fun `alta desde la ficha`() = runTest {
        vm.nuevo()
        vm.cambiar(vm.estado.value.ficha!!.copy(nombre = "Paco", pin = "1234", repetido = "1234"))
        vm.guardar()
        assertNull(vm.estado.value.ficha)
        assertEquals("Empleado añadido", vm.mensaje.value)
        assertEquals(listOf("Encargado", "Paco"), vm.estado.value.empleados.map { it.nombre })
    }

    @Test
    fun `los errores se quedan en la ficha`() = runTest {
        vm.nuevo()
        vm.cambiar(vm.estado.value.ficha!!.copy(nombre = "", pin = "1234", repetido = "1234"))
        vm.guardar()
        assertEquals("Escribe el nombre", vm.estado.value.ficha!!.errores.single().texto)
    }

    @Test
    fun `cambiar el PIN y dar de baja`() = runTest {
        val id = e.personal.alta("Paco", "1234", "1234")
        val paco = vm.estado.value.empleados.single { it.id == id }
        vm.cambiarPin(paco)
        assertEquals("Paco", vm.estado.value.ficha!!.nombre)
        vm.cambiar(vm.estado.value.ficha!!.copy(pin = "5678", repetido = "5678"))
        vm.guardar()
        assertEquals("PIN de Paco cambiado", vm.mensaje.value)
        assertEquals("cod:5678", e.empleados.hashes[id])
        vm.darDeBaja(paco)
        assertFalse(vm.estado.value.empleados.single { it.id == id }.activo)
    }
}
```

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.gestion.PersonalGestionViewModelTest' -q`
Expected: FAIL al compilar: `Unresolved reference: PersonalGestionViewModel`.

- [ ] **Step 3: Implementar**

`M/ui/core/gestion/PersonalGestionViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.personal.CasosPersonal
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** Alta (id null) o cambio de PIN de un empleado ya dado de alta (el nombre no se toca). */
data class FichaEmpleado(
    val id: String?,
    val nombre: String,
    val pin: String = "",
    val repetido: String = "",
    val errores: List<ErrorCampo> = emptyList(),
)

data class VistaPersonal(
    val empleados: List<Empleado> = emptyList(),
    val ficha: FichaEmpleado? = null,
    val cargada: Boolean = false,
)

class PersonalGestionViewModel(private val casos: CasosPersonal) : VistaModeloBase() {

    private val ficha = MutableStateFlow<FichaEmpleado?>(null)

    val estado: StateFlow<VistaPersonal> = combine(casos.consultar(), ficha) { l, f -> VistaPersonal(l, f, cargada = true) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, VistaPersonal())

    fun nuevo() = ficha.update { FichaEmpleado(null, "") }

    fun cambiarPin(e: Empleado) = ficha.update { FichaEmpleado(e.id, e.nombre) }

    fun cambiar(f: FichaEmpleado) = ficha.update { f }

    fun cerrarFicha() = ficha.update { null }

    fun guardar() {
        val f = ficha.value ?: return
        lanzar {
            try {
                if (f.id == null) {
                    casos.alta(f.nombre, f.pin, f.repetido)
                    avisar("Empleado añadido")
                } else {
                    casos.cambiarPin(f.id, f.pin, f.repetido)
                    avisar("PIN de ${f.nombre} cambiado")
                }
                cerrarFicha()
            } catch (e: ErrorCuenta.DatosNoValidos) {
                ficha.update { it?.copy(errores = e.errores) }
            }
        }
    }

    fun darDeBaja(e: Empleado) = lanzar {
        casos.baja(e.id)
        avisar("${e.nombre} dado de baja")
    }

    fun recuperar(e: Empleado) = lanzar {
        casos.recuperar(e.id)
        avisar("${e.nombre} recuperado")
    }
}
```

`M/ui/core/gestion/PersonalGestionPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.ui.core.Cargando

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

@Composable
fun PersonalGestionPantalla(vm: PersonalGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    if (!v.cargada) return Cargando()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Cada camarero entra en su comandera con su nombre y su PIN.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = vm::nuevo, modifier = Modifier.height(56.dp)) { Text("Añadir empleado") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(v.empleados, key = { it.id }) { e -> TarjetaEmpleado(e, vm) }
        }
    }
    v.ficha?.let { FichaEmpleadoDialogo(it, vm) }
}

@Composable
private fun TarjetaEmpleado(e: Empleado, vm: PersonalGestionViewModel) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val titulo = buildString {
                append(e.nombre)
                append(if (e.rol == RolEmpleado.ENCARGADO) " · Encargado" else " · Camarero")
                if (!e.activo) append(" · Dado de baja")
                if (e.rol == RolEmpleado.CAMARERO && !e.tienePin) append(" · Sin PIN")
            }
            Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (e.rol == RolEmpleado.ENCARGADO) {
                Text("Su PIN se cambia en Permisos.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (e.activo) {
                        OutlinedButton(onClick = { vm.cambiarPin(e) }, modifier = Modifier.height(48.dp)) { Text("Cambiar PIN") }
                        OutlinedButton(onClick = { vm.darDeBaja(e) }, modifier = Modifier.height(48.dp)) { Text("Dar de baja") }
                    } else {
                        OutlinedButton(onClick = { vm.recuperar(e) }, modifier = Modifier.height(48.dp)) { Text("Recuperar") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CampoPin(etiqueta: String, valor: String, error: String?, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = { v -> alCambiar(v.filter { it.isDigit() }.take(ReglasPin.MAXIMO)) },
        label = { Text(etiqueta) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FichaEmpleadoDialogo(f: FichaEmpleado, vm: PersonalGestionViewModel) {
    AlertDialog(
        onDismissRequest = vm::cerrarFicha,
        title = { Text(if (f.id == null) "Empleado nuevo" else "PIN de ${f.nombre}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (f.id == null) {
                    Campo("Nombre", f.nombre, f.errores.de("nombre"), Modifier.fillMaxWidth()) { vm.cambiar(f.copy(nombre = it)) }
                }
                CampoPin("PIN", f.pin, f.errores.de("pin")) { vm.cambiar(f.copy(pin = it)) }
                CampoPin("Repetir PIN", f.repetido, f.errores.de("repetido")) { vm.cambiar(f.copy(repetido = it)) }
            }
        },
        confirmButton = { Button(onClick = vm::guardar) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::cerrarFicha) { Text("Cancelar") } },
    )
}
```

En `M/ui/core/gestion/GestionPantalla.kt`:
- El enum queda:

```kotlin
/** Las pestañas crecen con cada bloque. */
enum class Pestana(val titulo: String) { CARTA("Carta"), SALA("Sala"), CALENDARIO("Calendario"), PERMISOS("Permisos"), REGISTRO("Registro"), DATOS_BAR("Datos del bar"), IMPRESORAS("Impresoras"), PERSONAL("Personal") }
```

- La firma de `GestionPantalla` añade `personal: PersonalGestionViewModel,` detrás de `impresoras: ImpresorasGestionViewModel,`.
- Detrás de `MostrarMensaje(impresoras, avisos)`: `MostrarMensaje(personal, avisos)`.
- En el `when (pestana)`, detrás de `Pestana.IMPRESORAS -> …`: `Pestana.PERSONAL -> PersonalGestionPantalla(personal)`.

En `M/ui/core/gestion/RegistroViewModel.kt`, en el `when` de textos de evento, detrás de `TipoEvento.TICKET_REIMPRESO -> "Ticket reimpreso"`:

```kotlin
    TipoEvento.EMPLEADO_CREADO -> "Empleado nuevo"
    TipoEvento.EMPLEADO_PIN_CAMBIADO -> "PIN de empleado cambiado"
    TipoEvento.EMPLEADO_BAJA -> "Empleado dado de baja"
    TipoEvento.EMPLEADO_RECUPERADO -> "Empleado recuperado"
    TipoEvento.EMPLEADO_PIN_FALLIDO -> "PIN de empleado incorrecto"
```

En `M/ui/core/CasosCore.kt`: import `es.laterraza.tpv.application.personal.CasosPersonal` y, al final del constructor, `val personal: CasosPersonal,`.

En `M/ui/core/MainActivity.kt`, en `Core`:
- detrás de `val impresorasGestion = …`: `val personalGestion = remember { vistaModelo { PersonalGestionViewModel(casos.personal) } }`
- la llamada a `GestionPantalla(…)` pasa `personalGestion` detrás de `impresorasGestion`.
- import `es.laterraza.tpv.ui.core.gestion.PersonalGestionViewModel`.

- [ ] **Step 4: Ver que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.core.gestion.*' -q`
Expected: PASS.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/ui/core/gestion $M/ui/core/CasosCore.kt $M/ui/core/MainActivity.kt $T/ui/core/gestion/PersonalGestionViewModelTest.kt
git commit -m "Gestión: pestaña Personal con alta, PIN y bajas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 4: Dispositivos (dominio, tabla `devices` y casos de Gestión)

**Files:**
- Create: `M/domain/personal/Dispositivo.kt`
- Modify: `M/application/personal/Puertos.kt` (`DispositivosRepository`)
- Create: `M/application/personal/Dispositivos.kt`
- Modify: `M/application/Puertos.kt` (`TipoEvento`, `TipoEntidad`)
- Create: `M/data/db/PersonalEntities.kt` (`DeviceEntity`)
- Modify: `M/data/db/PersonalDao.kt`, `M/data/db/PosDatabase.kt` (entidad, versión 8, migración), `M/data/db/Migraciones.kt` (`MIGRACION_7_8`)
- Create: `M/data/repo/RoomDispositivosRepository.kt`
- Modify: `M/di/PersonalModule.kt`
- Modify: `T/application/Fakes.kt` (`FakeDispositivos`, `Escenario.dispositivos`)
- Create: `app/schemas/es.laterraza.tpv.data.db.PosDatabase/8.json` (lo genera la compilación)
- Test: `T/application/personal/DispositivosCasosTest.kt`, `T/data/RoomDispositivosRepositoryTest.kt`, `T/data/MigracionTest.kt`

**Interfaces:**
- Consumes: `EmpleadosRepository` (tarea 2).
- Produces:
  - `data class Dispositivo(val id: String, val nombre: String, val empleadoPorDefectoId: String, val creadoTs: Long, val ultimoContactoTs: Long? = null, val revocadoTs: Long? = null)` con `val activo: Boolean`
  - `const val NOMBRE_DISPOSITIVO_MAXIMO = 40`, `fun errorNombreDispositivo(nombre: String): String?`
  - `interface DispositivosRepository { fun observar(): Flow<List<Dispositivo>>; suspend fun dispositivo(id: String): Dispositivo?; suspend fun porTokenHash(hash: String): Dispositivo?; suspend fun insertar(d: Dispositivo, tokenHash: String); suspend fun actualizar(d: Dispositivo); suspend fun tocar(id: String, ts: Long) }`
  - Casos: `ConsultarDispositivos` (`invoke(): Flow<List<Dispositivo>>`), `RenombrarDispositivo` (`invoke(id, nombre)`), `CambiarEmpleadoDispositivo` (`invoke(id, empleadoId)`), `RevocarDispositivo` (`invoke(id)`)
  - `TipoEvento.DISPOSITIVO_EMPAREJADO = "DEVICE_PAIRED"`, `DISPOSITIVO_CAMBIADO = "DEVICE_UPDATED"`, `DISPOSITIVO_REVOCADO = "DEVICE_REVOKED"`, `EMPAREJAMIENTO_RECHAZADO = "DEVICE_PAIRING_REJECTED"`; `TipoEntidad.DISPOSITIVO = "device"`
  - `MIGRACION_7_8`; `PosDatabase` versión 8
  - `Escenario.dispositivos: FakeDispositivos`

- [ ] **Step 1: Escribir los tests que fallan**

`T/application/personal/DispositivosCasosTest.kt`:

```kotlin
package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DispositivosCasosTest {

    private val e = Escenario().also { it.sesion.abrir() }
    private val renombrar = RenombrarDispositivo(e.tx, e.dispositivos, e.sesion, e.auditoria, e.reloj, e.ids)
    private val cambiarEmpleado = CambiarEmpleadoDispositivo(e.tx, e.dispositivos, e.empleados, e.sesion, e.auditoria, e.reloj, e.ids)
    private val revocar = RevocarDispositivo(e.tx, e.dispositivos, e.sesion, e.auditoria, e.reloj, e.ids)

    private suspend fun movil(): Dispositivo =
        Dispositivo("dev-1", "Móvil de Paco", "emp-encargado", Ejemplos.T0).also { e.dispositivos.insertar(it, "hash-1") }

    @Test
    fun `renombrar con nombre válido`() = runTest {
        movil()
        renombrar("dev-1", "  Móvil 2 ")
        assertEquals("Móvil 2", e.dispositivos.dispositivo("dev-1")!!.nombre)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.DISPOSITIVO_CAMBIADO })
        val vacio = esperaError<ErrorCuenta.DatosNoValidos> { renombrar("dev-1", " ") }
        assertEquals("Escribe un nombre para el móvil", vacio.errores.single().texto)
    }

    @Test
    fun `el empleado por defecto tiene que estar activo`() = runTest {
        movil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        cambiarEmpleado("dev-1", paco)
        assertEquals(paco, e.dispositivos.dispositivo("dev-1")!!.empleadoPorDefectoId)
        e.personal.baja(paco)
        val err = esperaError<ErrorCuenta.TransicionInvalida> { cambiarEmpleado("dev-1", paco) }
        assertEquals("Elige un empleado activo", err.message)
    }

    @Test
    fun `revocar deja la fecha y no se deshace`() = runTest {
        movil()
        e.reloj.ts = Ejemplos.T0 + 1_000
        revocar("dev-1")
        val d = e.dispositivos.dispositivo("dev-1")!!
        assertFalse(d.activo)
        assertEquals(Ejemplos.T0 + 1_000, d.revocadoTs)
        val err = esperaError<ErrorCuenta.TransicionInvalida> { renombrar("dev-1", "Otro") }
        assertEquals("Esa comandera está revocada", err.message)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.DISPOSITIVO_REVOCADO })
    }

    @Test
    fun `sin la sesión del encargado no se toca nada`() = runTest {
        movil()
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { revocar("dev-1") }
        assertEquals(listOf("dev-1"), ConsultarDispositivos(e.dispositivos)().first().map { it.id })
    }
}
```

`T/data/RoomDispositivosRepositoryTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.repo.RoomDispositivosRepository
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.personal.Dispositivo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoomDispositivosRepositoryTest {

    private lateinit var db: PosDatabase
    private lateinit var repo: RoomDispositivosRepository

    @Before
    fun preparar() = runTest {
        db = baseEnMemoria()
        cargarFixture(db)
        repo = RoomDispositivosRepository(db)
    }

    @After
    fun cerrar() = db.close()

    @Test
    fun `alta, token, contacto, revocación y orden`() = runTest {
        val a = Dispositivo("dev-a", "Móvil A", "emp-encargado", Ejemplos.T0)
        val b = Dispositivo("dev-b", "Móvil B", "emp-encargado", Ejemplos.T0 + 1)
        repo.insertar(a, "hash-a")
        repo.insertar(b, "hash-b")
        assertEquals("dev-b", repo.porTokenHash("hash-b")!!.id)
        assertNull(repo.porTokenHash("otro"))
        repo.tocar("dev-a", Ejemplos.T0 + 50)
        assertEquals(Ejemplos.T0 + 50, repo.dispositivo("dev-a")!!.ultimoContactoTs)
        repo.actualizar(repo.dispositivo("dev-a")!!.copy(revocadoTs = Ejemplos.T0 + 60))
        assertEquals(listOf("dev-b", "dev-a"), repo.observar().first().map { it.id })
    }
}
```

En `T/data/MigracionTest.kt`, import `es.laterraza.tpv.data.db.MIGRACION_7_8` y, al final de la clase:

```kotlin
    @Test
    fun `de la 7 a la 8 crea la tabla de dispositivos vacía y deja los empleados`() {
        ayudante.createDatabase(nombre, 7).apply {
            execSQL("INSERT INTO employees (id, name, role, pin_hash, is_active) VALUES ('emp-encargado', 'Encargado', 'ENCARGADO', NULL, 1)")
            close()
        }

        val db = ayudante.runMigrationsAndValidate(nombre, 8, true, MIGRACION_7_8)

        fun texto(sql: String): List<String> = db.query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) ?: "NULL") } }
        assertEquals(listOf("emp-encargado:Encargado"), texto("SELECT id || ':' || name FROM employees"))
        assertEquals(listOf("0"), texto("SELECT COUNT(*) FROM devices"))
        db.close()
    }
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.personal.DispositivosCasosTest' --tests 'es.laterraza.tpv.data.RoomDispositivosRepositoryTest' --tests 'es.laterraza.tpv.data.MigracionTest' -q`
Expected: FAIL al compilar: `Unresolved reference: Dispositivo`, `MIGRACION_7_8`, `RoomDispositivosRepository`.

- [ ] **Step 3: Implementar**

`M/domain/personal/Dispositivo.kt`:

```kotlin
package es.laterraza.tpv.domain.personal

/** Un móvil emparejado como comandera (spec §5). El token no está aquí: solo su hash en la base. */
data class Dispositivo(
    val id: String,
    val nombre: String,
    val empleadoPorDefectoId: String,
    val creadoTs: Long,
    val ultimoContactoTs: Long? = null,
    val revocadoTs: Long? = null,
) {
    val activo: Boolean get() = revocadoTs == null
}

const val NOMBRE_DISPOSITIVO_MAXIMO = 40

fun errorNombreDispositivo(nombre: String): String? = when {
    nombre.isBlank() -> "Escribe un nombre para el móvil"
    nombre.trim().length > NOMBRE_DISPOSITIVO_MAXIMO -> "Como mucho 40 letras"
    else -> null
}
```

En `M/application/personal/Puertos.kt`, import `es.laterraza.tpv.domain.personal.Dispositivo` y al final:

```kotlin
/** Las comanderas emparejadas, en la tabla `devices`. Nunca se borran: se revocan. */
interface DispositivosRepository {
    /** Las activas primero; dentro, por fecha de alta. */
    fun observar(): Flow<List<Dispositivo>>
    suspend fun dispositivo(id: String): Dispositivo?
    suspend fun porTokenHash(hash: String): Dispositivo?
    suspend fun insertar(d: Dispositivo, tokenHash: String)

    /** Nombre, empleado por defecto y revocación. */
    suspend fun actualizar(d: Dispositivo)
    suspend fun tocar(id: String, ts: Long)
}
```

`M/application/personal/Dispositivos.kt`:

```kotlin
package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.errorNombreDispositivo
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

private const val QUE = "cambiar las comanderas"

private suspend fun DispositivosRepository.activo(id: String): Dispositivo {
    val d = dispositivo(id) ?: throw ErrorCuenta.NoEncontrado("esa comandera")
    if (!d.activo) throw ErrorCuenta.TransicionInvalida("Esa comandera está revocada")
    return d
}

class ConsultarDispositivos @Inject constructor(private val dispositivos: DispositivosRepository) {
    operator fun invoke(): Flow<List<Dispositivo>> = dispositivos.observar()
}

class RenombrarDispositivo @Inject constructor(
    private val tx: Transaccion,
    private val dispositivos: DispositivosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, nombre: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        errorNombreDispositivo(nombre)?.let { throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("nombre", it))) }
        val d = dispositivos.activo(id)
        val nuevo = nombre.trim()
        if (nuevo == d.nombre) return@ejecutar
        dispositivos.actualizar(d.copy(nombre = nuevo))
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.DISPOSITIVO_CAMBIADO, TipoEntidad.DISPOSITIVO, id, mapOf("nombre" to nuevo, "antes" to d.nombre, "despues" to nuevo)),
        )
    }
}

class CambiarEmpleadoDispositivo @Inject constructor(
    private val tx: Transaccion,
    private val dispositivos: DispositivosRepository,
    private val empleados: EmpleadosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, empleadoId: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val d = dispositivos.activo(id)
        val e = empleados.empleado(empleadoId)?.takeIf { it.activo && it.id != SesionEncargado.CAMARERO_ID }
            ?: throw ErrorCuenta.TransicionInvalida("Elige un empleado activo")
        if (d.empleadoPorDefectoId == empleadoId) return@ejecutar
        val antes = empleados.empleado(d.empleadoPorDefectoId)?.nombre ?: d.empleadoPorDefectoId
        dispositivos.actualizar(d.copy(empleadoPorDefectoId = empleadoId))
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.DISPOSITIVO_CAMBIADO, TipoEntidad.DISPOSITIVO, id, mapOf("nombre" to d.nombre, "antes" to "Empleado: $antes", "despues" to "Empleado: ${e.nombre}")),
        )
    }
}

/** El token deja de valer en la siguiente petición: el servidor lo busca cada vez (spec §5.2). */
class RevocarDispositivo @Inject constructor(
    private val tx: Transaccion,
    private val dispositivos: DispositivosRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val d = dispositivos.dispositivo(id) ?: throw ErrorCuenta.NoEncontrado("esa comandera")
        if (!d.activo) return@ejecutar
        val ts = reloj.ahora()
        dispositivos.actualizar(d.copy(revocadoTs = ts))
        auditoria.registrar(nuevoEvento(ids, ts, sesion.actor(), TipoEvento.DISPOSITIVO_REVOCADO, TipoEntidad.DISPOSITIVO, id, mapOf("nombre" to d.nombre)))
    }
}
```

En `M/application/Puertos.kt`, al final de `object TipoEvento`:

```kotlin
    const val DISPOSITIVO_EMPAREJADO = "DEVICE_PAIRED"
    const val DISPOSITIVO_CAMBIADO = "DEVICE_UPDATED"
    const val DISPOSITIVO_REVOCADO = "DEVICE_REVOKED"
    const val EMPAREJAMIENTO_RECHAZADO = "DEVICE_PAIRING_REJECTED"
```

y al final de `object TipoEntidad`: `const val DISPOSITIVO = "device"`.

`M/data/db/PersonalEntities.kt`:

```kotlin
package es.laterraza.tpv.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Comanderas emparejadas (versión 8). Solo el SHA-256 del token: el token en claro vive en el móvil. */
@Entity(tableName = "devices", indices = [Index(value = ["token_hash"], unique = true)])
data class DeviceEntity(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "default_employee_id") val defaultEmployeeId: String,
    @ColumnInfo(name = "token_hash") val tokenHash: String,
    @ColumnInfo(name = "created_ts") val createdTs: Long,
    @ColumnInfo(name = "last_seen_ts") val lastSeenTs: Long? = null,
    @ColumnInfo(name = "revoked_ts") val revokedTs: Long? = null,
)
```

En `M/data/db/PersonalDao.kt`, al final de la interfaz:

```kotlin
    @Query("SELECT * FROM devices ORDER BY (revoked_ts IS NOT NULL), created_ts")
    fun observeDevices(): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE id = :id")
    suspend fun device(id: String): DeviceEntity?

    @Query("SELECT * FROM devices WHERE token_hash = :hash")
    suspend fun deviceByToken(hash: String): DeviceEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDevice(row: DeviceEntity)

    @Query("UPDATE devices SET name = :name, default_employee_id = :employeeId, revoked_ts = :revokedTs WHERE id = :id")
    suspend fun updateDevice(id: String, name: String, employeeId: String, revokedTs: Long?)

    @Query("UPDATE devices SET last_seen_ts = :ts WHERE id = :id")
    suspend fun touchDevice(id: String, ts: Long)
```

En `M/data/db/PosDatabase.kt`:
- En `entities = [ … ]`, detrás de `PrintJobEntity::class,`:

```kotlin
        // Comanderas (versión 8)
        DeviceEntity::class,
```

- Detrás del comentario de la versión 7 añade `// Versión 8: comanderas emparejadas en `devices` (ver `MIGRACION_7_8`).` y cambia `version = 7` por `version = 8`.
- `.addMigrations(…, MIGRACION_6_7)` pasa a `.addMigrations(…, MIGRACION_6_7, MIGRACION_7_8)`.

En `M/data/db/Migraciones.kt`, al final:

```kotlin
/** Comanderas: la tabla de dispositivos, vacía. Los empleados no cambian. */
val MIGRACION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `devices` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `default_employee_id` TEXT NOT NULL, " +
                "`token_hash` TEXT NOT NULL, `created_ts` INTEGER NOT NULL, `last_seen_ts` INTEGER, `revoked_ts` INTEGER, PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_devices_token_hash` ON `devices` (`token_hash`)")
    }
}
```

`M/data/repo/RoomDispositivosRepository.kt`:

```kotlin
package es.laterraza.tpv.data.repo

import es.laterraza.tpv.application.personal.DispositivosRepository
import es.laterraza.tpv.data.db.DeviceEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.personal.Dispositivo
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun DeviceEntity.aDominio() = Dispositivo(id, name, defaultEmployeeId, createdTs, lastSeenTs, revokedTs)

/** Las transacciones las abre el caso de uso. */
class RoomDispositivosRepository @Inject constructor(db: PosDatabase) : DispositivosRepository {
    private val dao = db.personal()

    override fun observar(): Flow<List<Dispositivo>> = dao.observeDevices().map { l -> l.map { it.aDominio() } }
    override suspend fun dispositivo(id: String): Dispositivo? = dao.device(id)?.aDominio()
    override suspend fun porTokenHash(hash: String): Dispositivo? = dao.deviceByToken(hash)?.aDominio()
    override suspend fun insertar(d: Dispositivo, tokenHash: String) =
        dao.insertDevice(DeviceEntity(d.id, d.nombre, d.empleadoPorDefectoId, tokenHash, d.creadoTs, d.ultimoContactoTs, d.revocadoTs))
    override suspend fun actualizar(d: Dispositivo) = dao.updateDevice(d.id, d.nombre, d.empleadoPorDefectoId, d.revocadoTs)
    override suspend fun tocar(id: String, ts: Long) = dao.touchDevice(id, ts)
}
```

En `M/di/PersonalModule.kt`, imports y binding:

```kotlin
    @Binds abstract fun dispositivos(impl: RoomDispositivosRepository): DispositivosRepository
```

En `T/application/Fakes.kt`, detrás de `FakeCodificadorPin`:

```kotlin
class FakeDispositivos : DispositivosRepository {
    val flujo = MutableStateFlow<List<Dispositivo>>(emptyList())
    val hashes = mutableMapOf<String, String>()
    override fun observar(): Flow<List<Dispositivo>> = flujo.map { l -> l.sortedWith(compareBy<Dispositivo> { !it.activo }.thenBy { it.creadoTs }) }
    override suspend fun dispositivo(id: String) = flujo.value.firstOrNull { it.id == id }
    override suspend fun porTokenHash(hash: String) = hashes.entries.firstOrNull { it.value == hash }?.key?.let { dispositivo(it) }
    override suspend fun insertar(d: Dispositivo, tokenHash: String) {
        check(flujo.value.none { it.id == d.id }) { "dispositivo repetido" }
        flujo.value = flujo.value + d
        hashes[d.id] = tokenHash
    }
    override suspend fun actualizar(d: Dispositivo) {
        flujo.value = flujo.value.map { if (it.id == d.id) d.copy(ultimoContactoTs = it.ultimoContactoTs) else it }
    }
    override suspend fun tocar(id: String, ts: Long) {
        flujo.value = flujo.value.map { if (it.id == id) it.copy(ultimoContactoTs = ts) else it }
    }
}
```

(imports de `DispositivosRepository` y `Dispositivo`), y en `Escenario`, detrás de `val codificadorPin = FakeCodificadorPin()`: `val dispositivos = FakeDispositivos()`.

- [ ] **Step 4: Ver que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.personal.*' --tests 'es.laterraza.tpv.data.RoomDispositivosRepositoryTest' --tests 'es.laterraza.tpv.data.MigracionTest' -q`
Expected: PASS. La compilación genera `app/schemas/es.laterraza.tpv.data.db.PosDatabase/8.json`: compruébalo con `git status` y añádelo al commit.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/domain/personal/Dispositivo.kt $M/application/personal $M/application/Puertos.kt $M/data/db $M/data/repo/RoomDispositivosRepository.kt $M/di/PersonalModule.kt app/schemas $T/application/Fakes.kt $T/application/personal/DispositivosCasosTest.kt $T/data/RoomDispositivosRepositoryTest.kt $T/data/MigracionTest.kt
git commit -m "Personal: dispositivos emparejados en la tabla devices (versión 8)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Emparejamiento y sesiones de empleado (casos de uso)

**Files:**
- Create: `M/application/lan/Secretos.kt`
- Create: `M/application/lan/ErrorLan.kt`
- Create: `M/application/lan/Emparejamientos.kt`
- Create: `M/application/lan/SesionesLan.kt`
- Create: `M/data/lan/SecretosSeguros.kt`
- Modify: `M/di/LanModule.kt` (`Secretos`)
- Modify: `T/application/Fakes.kt` (`FakeSecretos` y campos del `Escenario`)
- Test: `T/application/lan/EmparejamientoTest.kt`, `T/application/lan/SesionesLanTest.kt`

**Interfaces:**
- Consumes: `EmpleadosRepository`, `CodificadorPin` (tarea 2); `DispositivosRepository`, `Dispositivo` (tarea 4); `AutorizarEncargado` (existente); `EstadoPin` (existente).
- Produces:
  - `interface Secretos { fun nuevo(bytes: Int): String }`, `fun sha256(texto: String): String`
  - `sealed class ErrorLan(mensaje: String) : Exception(mensaje)` con `DispositivoRevocado`, `SesionCaducada`, `CodigoCaducado`
  - `const val VIGENCIA_EMPAREJAMIENTO_MS = 5 * 60_000L`, `const val DURACION_SESION_MS = 12 * 60 * 60_000L`
  - `data class Invitacion(val codigo: String, val nombre: String, val empleadoId: String, val expiraTs: Long)`
  - `data class Solicitud(val id: String, val codigo: String, val nombre: String, val empleadoId: String, val modelo: String, val expiraTs: Long)`
  - `sealed interface EstadoEmparejamiento { Pendiente; Aceptado(dispositivoId, token); Rechazado; Caducado }`
  - `@Singleton class Emparejamientos` con `invitacion: StateFlow<Invitacion?>`, `solicitud: StateFlow<Solicitud?>`, `cancelar()`
  - Casos: `CrearInvitacion` (`invoke(nombre, empleadoId): Invitacion`), `PedirEmparejamiento` (`invoke(codigo, modelo): String`), `ConsultarEmparejamiento` (`invoke(solicitudId, codigo): EstadoEmparejamiento`), `AceptarEmparejamiento` (`invoke(solicitudId): Dispositivo`), `RechazarEmparejamiento` (`invoke(solicitudId)`)
  - `data class SesionLan(val token: String, val dispositivoId: String, val empleadoId: String, val expiraTs: Long)`
  - `@Singleton class SesionesLan`
  - Casos: `AutenticarDispositivo` (`invoke(token: String?): Dispositivo`), `AbrirSesionEmpleado` (`invoke(dispositivo, empleadoId, pin): SesionLan`), `ValidarSesion` (`invoke(dispositivo, token: String?): SesionLan`), `CerrarSesionEmpleado` (`invoke(token: String?)`)
  - `Escenario.secretos`, `Escenario.emparejamientos`, `Escenario.sesionesLan`

- [ ] **Step 1: Escribir los tests que fallan**

`T/application/lan/EmparejamientoTest.kt`:

```kotlin
package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmparejamientoTest {

    private val e = Escenario().also { it.sesion.abrir() }
    private val crear = CrearInvitacion(e.emparejamientos, e.empleados, e.secretos, e.sesion, e.reloj)
    private val pedir = PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj)
    private val consultar = ConsultarEmparejamiento(e.emparejamientos, e.reloj)
    private val aceptar = AceptarEmparejamiento(e.tx, e.emparejamientos, e.dispositivos, e.secretos, e.sesion, e.auditoria, e.reloj, e.ids)
    private val rechazar = RechazarEmparejamiento(e.emparejamientos, e.sesion, e.auditoria, e.reloj, e.ids)

    @Test
    fun `invitación, pedido, aceptación y token entregado una sola vez`() = runTest {
        val inv = crear("Móvil de Paco", "emp-encargado")
        assertEquals(Ejemplos.T0 + VIGENCIA_EMPAREJAMIENTO_MS, inv.expiraTs)
        val id = pedir(inv.codigo, "Xiaomi 22111317G")
        assertNull(e.emparejamientos.invitacion.value)
        assertEquals("Xiaomi 22111317G", e.emparejamientos.solicitud.value!!.modelo)
        assertEquals(EstadoEmparejamiento.Pendiente, consultar(id, inv.codigo))

        val d = aceptar(id)
        assertEquals("Móvil de Paco", d.nombre)
        assertEquals("emp-encargado", d.empleadoPorDefectoId)
        val aceptado = consultar(id, inv.codigo) as EstadoEmparejamiento.Aceptado
        assertEquals(d.id, aceptado.dispositivoId)
        assertEquals(sha256(aceptado.token), e.dispositivos.hashes[d.id])
        esperaError<ErrorLan.CodigoCaducado> { consultar(id, inv.codigo) }
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.DISPOSITIVO_EMPAREJADO })
    }

    @Test
    fun `el código vale una vez y caduca a los 5 minutos`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        esperaError<ErrorLan.CodigoCaducado> { pedir("otro", "Modelo") }
        pedir(inv.codigo, "Modelo")
        esperaError<ErrorLan.CodigoCaducado> { pedir(inv.codigo, "Modelo") }

        val otra = crear("Móvil", "emp-encargado")
        e.reloj.ts = otra.expiraTs
        esperaError<ErrorLan.CodigoCaducado> { pedir(otra.codigo, "Modelo") }
    }

    @Test
    fun `la solicitud caduca si nadie la acepta`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        val id = pedir(inv.codigo, "Modelo")
        e.reloj.ts = Ejemplos.T0 + VIGENCIA_EMPAREJAMIENTO_MS
        assertEquals(EstadoEmparejamiento.Caducado, consultar(id, inv.codigo))
        val err = esperaError<ErrorCuenta.NoEncontrado> { aceptar(id) }
        assertEquals("No existe esa solicitud", err.message)
    }

    @Test
    fun `rechazar avisa al móvil y no crea nada`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        val id = pedir(inv.codigo, "Modelo")
        rechazar(id)
        assertEquals(EstadoEmparejamiento.Rechazado, consultar(id, inv.codigo))
        assertTrue(e.dispositivos.flujo.value.isEmpty())
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.EMPAREJAMIENTO_RECHAZADO })
    }

    @Test
    fun `crear la invitación exige encargado, nombre y empleado activo`() = runTest {
        val vacio = esperaError<ErrorCuenta.DatosNoValidos> { crear(" ", "emp-encargado") }
        assertEquals("Escribe un nombre para el móvil", vacio.errores.single().texto)
        val sinEmpleado = esperaError<ErrorCuenta.TransicionInvalida> { crear("Móvil", "emp-camarero") }
        assertEquals("Elige un empleado activo", sinEmpleado.message)
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { crear("Móvil", "emp-encargado") }
    }
}
```

`T/application/lan/SesionesLanTest.kt`:

```kotlin
package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SesionesLanTest {

    private val e = Escenario().also { it.sesion.abrir() }
    private val autenticar = AutenticarDispositivo(e.dispositivos, e.reloj)
    private val abrir = AbrirSesionEmpleado(e.empleados, e.codificadorPin, e.autorizar, e.sesionesLan, e.secretos, e.auditoria, e.reloj, e.ids)
    private val validar = ValidarSesion(e.sesionesLan, e.empleados, e.reloj)
    private val cerrar = CerrarSesionEmpleado(e.sesionesLan)

    private suspend fun movil(): Dispositivo =
        Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0).also { e.dispositivos.insertar(it, sha256("token-1")) }

    @Test
    fun `el token identifica al dispositivo y apunta el contacto`() = runTest {
        movil()
        e.reloj.ts = Ejemplos.T0 + 120_000
        assertEquals("dev-1", autenticar("token-1").id)
        assertEquals(Ejemplos.T0 + 120_000, e.dispositivos.dispositivo("dev-1")!!.ultimoContactoTs)
        esperaError<ErrorLan.DispositivoRevocado> { autenticar("otro") }
        esperaError<ErrorLan.DispositivoRevocado> { autenticar(null) }
    }

    @Test
    fun `un dispositivo revocado no entra`() = runTest {
        val d = movil()
        e.dispositivos.actualizar(d.copy(revocadoTs = Ejemplos.T0 + 1))
        val err = esperaError<ErrorLan.DispositivoRevocado> { autenticar("token-1") }
        assertEquals("Este móvil se ha dado de baja: hay que emparejarlo otra vez", err.message)
    }

    @Test
    fun `sesión con el PIN del camarero, válida 12 horas`() = runTest {
        val d = movil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        val s = abrir(d, paco, "1234")
        assertEquals(paco, s.empleadoId)
        assertEquals(Ejemplos.T0 + DURACION_SESION_MS, s.expiraTs)
        assertEquals(s, validar(d, s.token))
        e.reloj.ts = s.expiraTs
        val caducada = esperaError<ErrorLan.SesionCaducada> { validar(d, s.token) }
        assertEquals("La sesión ha caducado: vuelve a meter el PIN", caducada.message)
    }

    @Test
    fun `PIN malo cuenta y a los 5 fallos bloquea`() = runTest {
        val d = movil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        repeat(4) { esperaError<ErrorCuenta.PinIncorrecto> { abrir(d, paco, "9999") } }
        esperaError<ErrorCuenta.PinBloqueado> { abrir(d, paco, "9999") }
        esperaError<ErrorCuenta.PinBloqueado> { abrir(d, paco, "1234") }
        assertEquals(5, e.auditoria.eventos.count { it.tipo == TipoEvento.EMPLEADO_PIN_FALLIDO })
        e.reloj.ts = Ejemplos.T0 + 60_000
        abrir(d, paco, "1234")
    }

    @Test
    fun `el encargado entra con su PIN de siempre`() = runTest {
        val d = movil()
        e.almacenPin.pin = "1234"
        assertEquals("emp-encargado", abrir(d, "emp-encargado", "1234").empleadoId)
        esperaError<ErrorCuenta.PinIncorrecto> { abrir(d, "emp-encargado", "9999") }
    }

    @Test
    fun `de baja o genérico no entra, y la baja corta la sesión`() = runTest {
        val d = movil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        val s = abrir(d, paco, "1234")
        e.personal.baja(paco)
        esperaError<ErrorLan.SesionCaducada> { validar(d, s.token) }
        esperaError<ErrorCuenta.NoEncontrado> { abrir(d, paco, "1234") }
        esperaError<ErrorCuenta.NoEncontrado> { abrir(d, "emp-camarero", "1234") }
    }

    @Test
    fun `la sesión es de su dispositivo y se puede cerrar`() = runTest {
        val d = movil()
        val otro = Dispositivo("dev-2", "Otro", "emp-encargado", Ejemplos.T0)
        val paco = e.personal.alta("Paco", "1234", "1234")
        val s = abrir(d, paco, "1234")
        esperaError<ErrorLan.SesionCaducada> { validar(otro, s.token) }
        cerrar(s.token)
        esperaError<ErrorLan.SesionCaducada> { validar(d, s.token) }
    }
}
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.lan.*' -q`
Expected: FAIL al compilar: `Unresolved reference: CrearInvitacion`, `sha256`, `ErrorLan`, `AbrirSesionEmpleado`.

- [ ] **Step 3: Implementar**

`M/application/lan/Secretos.kt`:

```kotlin
package es.laterraza.tpv.application.lan

import java.security.MessageDigest

/** Valores aleatorios para códigos y tokens, en texto (Base64 URL sin relleno). */
interface Secretos {
    fun nuevo(bytes: Int): String
}

/** SHA-256 en hexadecimal minúscula: así guarda el Core los tokens. */
fun sha256(texto: String): String =
    MessageDigest.getInstance("SHA-256").digest(texto.toByteArray()).joinToString("") { "%02x".format(it) }
```

`M/application/lan/ErrorLan.kt`:

```kotlin
package es.laterraza.tpv.application.lan

/** Errores propios de la red local. El mensaje es el que ve el camarero en el móvil. */
sealed class ErrorLan(mensaje: String) : Exception(mensaje) {
    class DispositivoRevocado : ErrorLan("Este móvil se ha dado de baja: hay que emparejarlo otra vez")
    class SesionCaducada : ErrorLan("La sesión ha caducado: vuelve a meter el PIN")
    class CodigoCaducado : ErrorLan("El código ha caducado: genera otro en la caja")
}
```

`M/application/lan/Emparejamientos.kt`:

```kotlin
package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.DispositivosRepository
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.errorNombreDispositivo
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** El QR vale 5 minutos; la solicitud que llega con él, otros 5 para que el encargado la acepte. */
const val VIGENCIA_EMPAREJAMIENTO_MS = 5 * 60_000L

/** Lo que muestra el QR del Core, salvo la dirección y la huella, que pone el servidor. */
data class Invitacion(val codigo: String, val nombre: String, val empleadoId: String, val expiraTs: Long)

/** Un móvil que ha leído el QR y espera el «Aceptar». */
data class Solicitud(val id: String, val codigo: String, val nombre: String, val empleadoId: String, val modelo: String, val expiraTs: Long)

sealed interface EstadoEmparejamiento {
    data object Pendiente : EstadoEmparejamiento
    data class Aceptado(val dispositivoId: String, val token: String) : EstadoEmparejamiento
    data object Rechazado : EstadoEmparejamiento
    data object Caducado : EstadoEmparejamiento
}

private fun iguales(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

/**
 * El emparejamiento en curso, solo en memoria (spec §5.2): una invitación y una
 * solicitud a la vez. Si el Core se reinicia, se vuelve a generar el QR.
 */
@Singleton
class Emparejamientos @Inject constructor() {
    private val cerrojo = Any()
    private val _invitacion = MutableStateFlow<Invitacion?>(null)
    val invitacion: StateFlow<Invitacion?> = _invitacion.asStateFlow()
    private val _solicitud = MutableStateFlow<Solicitud?>(null)
    val solicitud: StateFlow<Solicitud?> = _solicitud.asStateFlow()

    /** Resultado de cada solicitud resuelta, con su código; se entrega una vez. */
    private val resueltas = HashMap<String, Pair<String, EstadoEmparejamiento>>()

    internal fun invitar(i: Invitacion) = synchronized(cerrojo) {
        _invitacion.value = i
        _solicitud.value = null
    }

    fun cancelar() = synchronized(cerrojo) {
        _invitacion.value = null
        _solicitud.value = null
    }

    /** Gasta el código: vale una sola vez. */
    internal fun pedir(codigo: String, modelo: String, id: String, ahora: Long): Solicitud = synchronized(cerrojo) {
        val i = _invitacion.value
        if (i == null || !iguales(i.codigo, codigo) || ahora >= i.expiraTs) throw ErrorLan.CodigoCaducado()
        _invitacion.value = null
        Solicitud(id, codigo, i.nombre, i.empleadoId, modelo.trim().take(60), ahora + VIGENCIA_EMPAREJAMIENTO_MS).also { _solicitud.value = it }
    }

    internal fun estado(id: String, codigo: String, ahora: Long): EstadoEmparejamiento = synchronized(cerrojo) {
        resueltas[id]?.let { (c, e) ->
            if (!iguales(c, codigo)) throw ErrorLan.CodigoCaducado()
            resueltas.remove(id)
            return e
        }
        val s = _solicitud.value?.takeIf { it.id == id && iguales(it.codigo, codigo) } ?: throw ErrorLan.CodigoCaducado()
        if (ahora >= s.expiraTs) {
            _solicitud.value = null
            return EstadoEmparejamiento.Caducado
        }
        EstadoEmparejamiento.Pendiente
    }

    internal fun pendiente(id: String, ahora: Long): Solicitud? = synchronized(cerrojo) {
        _solicitud.value?.takeIf { it.id == id && ahora < it.expiraTs }
    }

    internal fun resolver(id: String, estado: EstadoEmparejamiento) = synchronized(cerrojo) {
        val s = _solicitud.value?.takeIf { it.id == id } ?: return
        resueltas[id] = s.codigo to estado
        _solicitud.value = null
    }
}

/** «Emparejar comandera» en el Core: genera el código del QR. */
class CrearInvitacion @Inject constructor(
    private val emparejamientos: Emparejamientos,
    private val empleados: EmpleadosRepository,
    private val secretos: Secretos,
    private val sesion: SesionEncargado,
    private val reloj: Clock,
) {
    suspend operator fun invoke(nombre: String, empleadoId: String): Invitacion {
        exigirEncargado(sesion, "emparejar comanderas")
        errorNombreDispositivo(nombre)?.let { throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("nombre", it))) }
        empleados.empleado(empleadoId)?.takeIf { it.activo && it.id != SesionEncargado.CAMARERO_ID }
            ?: throw ErrorCuenta.TransicionInvalida("Elige un empleado activo")
        return Invitacion(secretos.nuevo(16), nombre.trim(), empleadoId, reloj.ahora() + VIGENCIA_EMPAREJAMIENTO_MS)
            .also { emparejamientos.invitar(it) }
    }
}

/** El móvil ha leído el QR. Devuelve el id de la solicitud. */
class PedirEmparejamiento @Inject constructor(
    private val emparejamientos: Emparejamientos,
    private val ids: IdGenerator,
    private val reloj: Clock,
) {
    operator fun invoke(codigo: String, modelo: String): String = emparejamientos.pedir(codigo, modelo, ids.nuevo(), reloj.ahora()).id
}

class ConsultarEmparejamiento @Inject constructor(
    private val emparejamientos: Emparejamientos,
    private val reloj: Clock,
) {
    operator fun invoke(solicitudId: String, codigo: String): EstadoEmparejamiento = emparejamientos.estado(solicitudId, codigo, reloj.ahora())
}

class AceptarEmparejamiento @Inject constructor(
    private val tx: Transaccion,
    private val emparejamientos: Emparejamientos,
    private val dispositivos: DispositivosRepository,
    private val secretos: Secretos,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(solicitudId: String): Dispositivo {
        exigirEncargado(sesion, "emparejar comanderas")
        val ahora = reloj.ahora()
        val s = emparejamientos.pendiente(solicitudId, ahora) ?: throw ErrorCuenta.NoEncontrado("esa solicitud")
        val token = secretos.nuevo(32)
        val d = Dispositivo(ids.nuevo(), s.nombre, s.empleadoId, ahora)
        tx.ejecutar {
            dispositivos.insertar(d, sha256(token))
            auditoria.registrar(
                nuevoEvento(ids, ahora, sesion.actor(), TipoEvento.DISPOSITIVO_EMPAREJADO, TipoEntidad.DISPOSITIVO, d.id, mapOf("nombre" to d.nombre, "modelo" to s.modelo)),
            )
        }
        emparejamientos.resolver(solicitudId, EstadoEmparejamiento.Aceptado(d.id, token))
        return d
    }
}

class RechazarEmparejamiento @Inject constructor(
    private val emparejamientos: Emparejamientos,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(solicitudId: String) {
        exigirEncargado(sesion, "emparejar comanderas")
        val ahora = reloj.ahora()
        val s = emparejamientos.pendiente(solicitudId, ahora) ?: return
        emparejamientos.resolver(solicitudId, EstadoEmparejamiento.Rechazado)
        auditoria.registrar(
            nuevoEvento(ids, ahora, sesion.actor(), TipoEvento.EMPAREJAMIENTO_RECHAZADO, TipoEntidad.DISPOSITIVO, solicitudId, mapOf("nombre" to s.nombre, "modelo" to s.modelo)),
        )
    }
}
```

`M/application/lan/SesionesLan.kt`:

```kotlin
package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.application.personal.CodificadorPin
import es.laterraza.tpv.application.personal.DispositivosRepository
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.gestion.EstadoPin
import es.laterraza.tpv.domain.personal.Dispositivo
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val DURACION_SESION_MS = 12 * 60 * 60_000L

/** El último contacto de un móvil se apunta como mucho una vez por minuto. */
private const val CONTACTO_CADA_MS = 60_000L

data class SesionLan(val token: String, val dispositivoId: String, val empleadoId: String, val expiraTs: Long)

/**
 * Sesiones de empleado abiertas en comanderas y fallos de PIN por empleado.
 * Solo en memoria (spec §6.5): tras reiniciar el Core se vuelve a meter el PIN.
 */
@Singleton
class SesionesLan @Inject constructor() {
    internal val sesiones = ConcurrentHashMap<String, SesionLan>()
    internal val pines = HashMap<String, EstadoPin>()
    internal val cerrojo = Mutex()
}

/** El token del dispositivo, de la cabecera `Authorization`. Sin token o revocado: [ErrorLan.DispositivoRevocado]. */
class AutenticarDispositivo @Inject constructor(
    private val dispositivos: DispositivosRepository,
    private val reloj: Clock,
) {
    suspend operator fun invoke(token: String?): Dispositivo {
        if (token.isNullOrBlank()) throw ErrorLan.DispositivoRevocado()
        val d = dispositivos.porTokenHash(sha256(token))?.takeIf { it.activo } ?: throw ErrorLan.DispositivoRevocado()
        val ahora = reloj.ahora()
        if (ahora - (d.ultimoContactoTs ?: 0L) >= CONTACTO_CADA_MS) dispositivos.tocar(d.id, ahora)
        return d
    }
}

/**
 * Nombre + PIN en la comandera (spec §4.3). El encargado usa su PIN de siempre
 * ([AutorizarEncargado] cuenta sus fallos); los camareros, el suyo, con el mismo
 * bloqueo de [EstadoPin]. El genérico «Camarero» no puede entrar.
 */
class AbrirSesionEmpleado @Inject constructor(
    private val empleados: EmpleadosRepository,
    private val codificador: CodificadorPin,
    private val autorizarEncargado: AutorizarEncargado,
    private val sesiones: SesionesLan,
    private val secretos: Secretos,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(dispositivo: Dispositivo, empleadoId: String, pin: String): SesionLan {
        val e = empleados.empleado(empleadoId)?.takeIf { it.activo && it.id != SesionEncargado.CAMARERO_ID }
            ?: throw ErrorCuenta.NoEncontrado("ese empleado")
        if (e.id == SesionEncargado.ENCARGADO_ID) {
            autorizarEncargado(pin)
        } else {
            comprobarCamarero(dispositivo, e.id, e.nombre, pin)
        }
        val s = SesionLan(secretos.nuevo(32), dispositivo.id, e.id, reloj.ahora() + DURACION_SESION_MS)
        sesiones.sesiones[s.token] = s
        return s
    }

    private suspend fun comprobarCamarero(dispositivo: Dispositivo, id: String, nombre: String, pin: String) = sesiones.cerrojo.withLock {
        val ahora = reloj.ahora()
        val estado = (sesiones.pines[id] ?: EstadoPin()).normalizado(ahora)
        if (estado.bloqueado(ahora)) throw ErrorCuenta.PinBloqueado(estado.bloqueadoHasta - ahora)
        val guardado = empleados.pinHash(id) ?: throw ErrorCuenta.TransicionInvalida("$nombre no tiene PIN: pónselo en Gestión › Personal")
        if (codificador.comprueba(pin, guardado)) {
            sesiones.pines.remove(id)
            return@withLock
        }
        val nuevo = estado.fallo(ahora)
        sesiones.pines[id] = nuevo
        auditoria.registrar(
            nuevoEvento(ids, ahora, Actor(id, dispositivo.id), TipoEvento.EMPLEADO_PIN_FALLIDO, TipoEntidad.EMPLEADO, id, mapOf("nombre" to nombre, "bloqueos" to nuevo.bloqueos.toString())),
        )
        if (nuevo.bloqueado(ahora)) throw ErrorCuenta.PinBloqueado(nuevo.bloqueadoHasta - ahora)
        throw ErrorCuenta.PinIncorrecto()
    }
}

/** La sesión de la cabecera `X-Sesion`: de este dispositivo, sin caducar y con el empleado aún activo. */
class ValidarSesion @Inject constructor(
    private val sesiones: SesionesLan,
    private val empleados: EmpleadosRepository,
    private val reloj: Clock,
) {
    suspend operator fun invoke(dispositivo: Dispositivo, token: String?): SesionLan {
        val s = token?.let { sesiones.sesiones[it] } ?: throw ErrorLan.SesionCaducada()
        val valida = s.dispositivoId == dispositivo.id &&
            reloj.ahora() < s.expiraTs &&
            empleados.empleado(s.empleadoId)?.activo == true
        if (!valida) {
            if (s.dispositivoId == dispositivo.id) sesiones.sesiones.remove(s.token)
            throw ErrorLan.SesionCaducada()
        }
        return s
    }
}

class CerrarSesionEmpleado @Inject constructor(private val sesiones: SesionesLan) {
    operator fun invoke(token: String?) {
        token?.let { sesiones.sesiones.remove(it) }
    }
}
```

`M/data/lan/SecretosSeguros.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.lan.Secretos
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject

class SecretosSeguros @Inject constructor() : Secretos {
    private val azar = SecureRandom()
    override fun nuevo(bytes: Int): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(bytes).also { azar.nextBytes(it) })
}
```

En `M/di/LanModule.kt`, imports `es.laterraza.tpv.application.lan.Secretos`, `es.laterraza.tpv.data.lan.SecretosSeguros` y:

```kotlin
    @Provides
    fun secretos(): Secretos = SecretosSeguros()
```

En `T/application/Fakes.kt`, detrás de `FakeDispositivos`:

```kotlin
/** «secreto-1», «secreto-2»…: predecibles para los tests. */
class FakeSecretos : Secretos {
    private var n = 0
    override fun nuevo(bytes: Int) = "secreto-${++n}"
}
```

y en `Escenario`, detrás de `val dispositivos = FakeDispositivos()`:

```kotlin
    val secretos = FakeSecretos()
    val emparejamientos = Emparejamientos()
    val sesionesLan = SesionesLan()
```

(imports `es.laterraza.tpv.application.lan.Emparejamientos`, `…Secretos`, `…SesionesLan`).

- [ ] **Step 4: Ver que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.lan.*' -q`
Expected: PASS.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/application/lan $M/data/lan/SecretosSeguros.kt $M/di/LanModule.kt $T/application/Fakes.kt $T/application/lan
git commit -m "Comanderas: emparejamiento con QR y sesiones de empleado con PIN

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Rutas `/lan/v1`, arranque del servidor y servicio en primer plano

**Files:**
- Create: `M/application/lan/InfoServidor.kt`
- Create: `M/data/lan/Mensajes.kt`
- Create: `M/data/lan/RutasLan.kt`
- Create: `M/data/lan/DireccionLocal.kt`
- Modify: `M/data/lan/ServidorLan.kt` (estado, dirección; quita `moduloPing`)
- Modify: `M/di/LanModule.kt` (`InfoServidor`)
- Modify: `M/LaTerrazaApp.kt` (arranca `moduloLan`)
- Create: `M/ServicioCore.kt`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `M/ui/core/CasosCore.kt` (`val infoServidor: InfoServidor`)
- Modify: `M/ui/core/sala/SalaPantalla.kt` (banda del servidor), `M/ui/core/MainActivity.kt`
- Modify: `T/data/lan/ServidorTlsTest.kt` (usa `moduloLan`)
- Test: `T/data/lan/RutasLanTest.kt`

**Interfaces:**
- Consumes: casos de la tarea 5, `ConsultarEmpleados` (tarea 2), `CertificadoLan` y `ServidorLan` (tarea 1).
- Produces:
  - `data class DireccionServidor(val host: String, val puerto: Int, val huella: String)`
  - `sealed interface EstadoServidor { Parado; Escuchando(puerto: Int, huella: String); Fallo(motivo: String) }`
  - `interface InfoServidor { val estado: StateFlow<EstadoServidor>; fun direccion(): DireccionServidor? }` (lo implementa `ServidorLan`)
  - DTOs en `Mensajes.kt`: `OkDto`, `ErrorDto(error, mensaje)`, `PedirEmparejamientoDto(codigo, modelo)`, `SolicitudDto(solicitudId)`, `EstadoEmparejamientoDto(estado, dispositivoId?, token?)`, `EmpleadoDto(id, nombre)`, `EmpleadosDto(empleados, porDefectoId)`, `PedirSesionDto(empleadoId, pin)`, `SesionDto(token, empleadoId, nombre, expiraTs)`, `YoDto(dispositivoId, dispositivo, empleadoId, empleado)`; `val JSON_LAN: Json`; `CABECERA_SESION = "X-Sesion"`, `CABECERA_CODIGO = "X-Codigo"`
  - `class CasosLan` y `fun Application.moduloLan(casos: CasosLan)`
  - `fun ipv4Local(): String?`
  - `ServicioCore.arrancar(context: Context)`

- [ ] **Step 1: Escribir el test que falla**

`T/data/lan/RutasLanTest.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.personal.Dispositivo
import io.ktor.client.request.delete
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
import org.junit.Assert.assertEquals
import org.junit.Test

class RutasLanTest {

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
    )

    private fun prueba(bloque: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { moduloLan(casos) }
        bloque()
    }

    private suspend fun conMovil(): String {
        e.dispositivos.insertar(Dispositivo("dev-1", "Móvil de Paco", "emp-encargado", Ejemplos.T0), sha256("token-1"))
        return "token-1"
    }

    @Test
    fun `emparejar por la red`() = prueba {
        val inv = CrearInvitacion(e.emparejamientos, e.empleados, e.secretos, e.sesion, e.reloj)("Móvil", "emp-encargado")
        val r = client.post("/lan/v1/pair") {
            contentType(ContentType.Application.Json)
            setBody("""{"codigo":"${inv.codigo}","modelo":"Xiaomi"}""")
        }
        assertEquals(HttpStatusCode.OK, r.status)
        val id = JSON_LAN.decodeFromString(SolicitudDto.serializer(), r.bodyAsText()).solicitudId
        val estado = client.get("/lan/v1/pair/$id") { header(CABECERA_CODIGO, inv.codigo) }
        assertEquals("""{"estado":"pendiente"}""", estado.bodyAsText())
        val malo = client.post("/lan/v1/pair") {
            contentType(ContentType.Application.Json)
            setBody("""{"codigo":"otro","modelo":"Xiaomi"}""")
        }
        assertEquals(HttpStatusCode.Gone, malo.status)
        assertEquals("""{"error":"caducado","mensaje":"El código ha caducado: genera otro en la caja"}""", malo.bodyAsText())
    }

    @Test
    fun `sin token o con uno malo, 401`() = prueba {
        val r = client.get("/lan/v1/employees")
        assertEquals(HttpStatusCode.Unauthorized, r.status)
        assertEquals("revocado", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
        val otro = client.get("/lan/v1/employees") { header(HttpHeaders.Authorization, "Bearer otro") }
        assertEquals(HttpStatusCode.Unauthorized, otro.status)
    }

    @Test
    fun `empleados, sesión, quién soy y cerrar`() = prueba {
        val token = conMovil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        val lista = client.get("/lan/v1/employees") { header(HttpHeaders.Authorization, "Bearer $token") }
        val empleados = JSON_LAN.decodeFromString(EmpleadosDto.serializer(), lista.bodyAsText())
        assertEquals(listOf("Encargado", "Paco"), empleados.empleados.map { it.nombre })
        assertEquals("emp-encargado", empleados.porDefectoId)

        val malo = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"$paco","pin":"9999"}""")
        }
        assertEquals(HttpStatusCode.Forbidden, malo.status)
        assertEquals("PIN incorrecto", JSON_LAN.decodeFromString(ErrorDto.serializer(), malo.bodyAsText()).mensaje)

        val bueno = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"$paco","pin":"1234"}""")
        }
        val sesion = JSON_LAN.decodeFromString(SesionDto.serializer(), bueno.bodyAsText())
        assertEquals("Paco", sesion.nombre)

        val yo = client.get("/lan/v1/me") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(CABECERA_SESION, sesion.token)
        }
        assertEquals(YoDto("dev-1", "Móvil de Paco", paco, "Paco"), JSON_LAN.decodeFromString(YoDto.serializer(), yo.bodyAsText()))

        client.delete("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(CABECERA_SESION, sesion.token)
        }
        val tarde = client.get("/lan/v1/me") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(CABECERA_SESION, sesion.token)
        }
        assertEquals(HttpStatusCode.Unauthorized, tarde.status)
        assertEquals("sesion", JSON_LAN.decodeFromString(ErrorDto.serializer(), tarde.bodyAsText()).error)
    }

    @Test
    fun `bloqueado devuelve 423`() = prueba {
        val token = conMovil()
        val paco = e.personal.alta("Paco", "1234", "1234")
        repeat(5) {
            client.post("/lan/v1/session") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody("""{"empleadoId":"$paco","pin":"9999"}""")
            }
        }
        val r = client.post("/lan/v1/session") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody("""{"empleadoId":"$paco","pin":"1234"}""")
        }
        assertEquals(423, r.status.value)
        assertEquals("bloqueado", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }

    @Test
    fun `una petición mal formada es 400`() = prueba {
        val r = client.post("/lan/v1/pair") {
            contentType(ContentType.Application.Json)
            setBody("no es json")
        }
        assertEquals(HttpStatusCode.BadRequest, r.status)
        assertEquals("peticion", JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()).error)
    }
}
```

En `T/data/lan/ServidorTlsTest.kt`, `servidor.arrancar(puerto) { moduloPing() }` pasa a `servidor.arrancar(puerto) { moduloLan(casosVacios()) }`, con esta función en la clase:

```kotlin
    private fun casosVacios(): CasosLan {
        val e = es.laterraza.tpv.application.Escenario()
        return CasosLan(
            es.laterraza.tpv.application.lan.PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj),
            es.laterraza.tpv.application.lan.ConsultarEmparejamiento(e.emparejamientos, e.reloj),
            es.laterraza.tpv.application.lan.AutenticarDispositivo(e.dispositivos, e.reloj),
            es.laterraza.tpv.application.lan.AbrirSesionEmpleado(e.empleados, e.codificadorPin, e.autorizar, e.sesionesLan, e.secretos, e.auditoria, e.reloj, e.ids),
            es.laterraza.tpv.application.lan.ValidarSesion(e.sesionesLan, e.empleados, e.reloj),
            es.laterraza.tpv.application.lan.CerrarSesionEmpleado(e.sesionesLan),
            es.laterraza.tpv.application.personal.ConsultarEmpleados(e.empleados),
            e.empleados,
        )
    }
```

(con imports normales en vez de nombres completos, si se prefiere). La ruta `/lan/v1/ping` sigue existiendo en `moduloLan` y devuelve `{"ok":true}`.

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.*' -q`
Expected: FAIL al compilar: `Unresolved reference: CasosLan`, `moduloLan`, `JSON_LAN`.

- [ ] **Step 3: Implementar**

`M/application/lan/InfoServidor.kt`:

```kotlin
package es.laterraza.tpv.application.lan

import kotlinx.coroutines.flow.StateFlow

/** Lo que el QR necesita del servidor: dónde está y qué certificado presenta. */
data class DireccionServidor(val host: String, val puerto: Int, val huella: String)

sealed interface EstadoServidor {
    data object Parado : EstadoServidor
    data class Escuchando(val puerto: Int, val huella: String) : EstadoServidor
    data class Fallo(val motivo: String) : EstadoServidor
}

interface InfoServidor {
    val estado: StateFlow<EstadoServidor>

    /** null si el servidor no escucha o la tablet no tiene IP en la red local. */
    fun direccion(): DireccionServidor?
}
```

`M/data/lan/Mensajes.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** El JSON de la red local, el mismo en el Core y en la comandera. */
val JSON_LAN = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

const val CABECERA_SESION = "X-Sesion"
const val CABECERA_CODIGO = "X-Codigo"

@Serializable data class OkDto(val ok: Boolean = true)

@Serializable data class ErrorDto(val error: String, val mensaje: String)

@Serializable data class PedirEmparejamientoDto(val codigo: String, val modelo: String)

@Serializable data class SolicitudDto(val solicitudId: String)

/** `estado`: «pendiente», «aceptado», «rechazado» o «caducado». */
@Serializable data class EstadoEmparejamientoDto(val estado: String, val dispositivoId: String? = null, val token: String? = null)

@Serializable data class EmpleadoDto(val id: String, val nombre: String)

@Serializable data class EmpleadosDto(val empleados: List<EmpleadoDto>, val porDefectoId: String)

@Serializable data class PedirSesionDto(val empleadoId: String, val pin: String)

@Serializable data class SesionDto(val token: String, val empleadoId: String, val nombre: String, val expiraTs: Long)

@Serializable data class YoDto(val dispositivoId: String, val dispositivo: String, val empleadoId: String, val empleado: String)
```

`M/data/lan/RutasLan.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.ErrorLan
import es.laterraza.tpv.application.lan.EstadoEmparejamiento
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.personal.Dispositivo
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import javax.inject.Inject
import kotlinx.serialization.SerializationException

/** Lo que las rutas necesitan. Las reglas están en los casos de uso: aquí no hay ninguna. */
class CasosLan @Inject constructor(
    val pedir: PedirEmparejamiento,
    val consultar: ConsultarEmparejamiento,
    val autenticar: AutenticarDispositivo,
    val abrirSesion: AbrirSesionEmpleado,
    val validarSesion: ValidarSesion,
    val cerrarSesion: CerrarSesionEmpleado,
    val empleados: ConsultarEmpleados,
    private val repoEmpleados: EmpleadosRepository,
) {
    suspend fun nombreDe(empleadoId: String): String = repoEmpleados.empleado(empleadoId)?.nombre ?: empleadoId
}

private val BLOQUEADO = HttpStatusCode(423, "Locked")

private fun respuestaDe(e: Throwable): Triple<HttpStatusCode, String, String> = when (e) {
    is ErrorLan.DispositivoRevocado -> Triple(HttpStatusCode.Unauthorized, "revocado", e.message.orEmpty())
    is ErrorLan.SesionCaducada -> Triple(HttpStatusCode.Unauthorized, "sesion", e.message.orEmpty())
    is ErrorLan.CodigoCaducado -> Triple(HttpStatusCode.Gone, "caducado", e.message.orEmpty())
    is ErrorCuenta.PinBloqueado -> Triple(BLOQUEADO, "bloqueado", e.message.orEmpty())
    is ErrorCuenta.PinIncorrecto -> Triple(HttpStatusCode.Forbidden, "pin", e.message.orEmpty())
    is ErrorCuenta.NoEncontrado -> Triple(HttpStatusCode.NotFound, "no_encontrado", e.message.orEmpty())
    is ErrorCuenta.DatosNoValidos -> Triple(HttpStatusCode.BadRequest, "datos", e.errores.joinToString(". ") { it.texto })
    is ErrorCuenta -> Triple(HttpStatusCode.Conflict, "conflicto", e.message.orEmpty())
    is BadRequestException, is ContentTransformationException, is SerializationException ->
        Triple(HttpStatusCode.BadRequest, "peticion", "Petición no válida")
    else -> Triple(HttpStatusCode.InternalServerError, "interno", "Error en la caja: inténtalo de nuevo")
}

private fun ApplicationCall.token(): String? =
    request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()?.takeIf { it.isNotEmpty() }

private suspend fun ApplicationCall.dispositivo(casos: CasosLan): Dispositivo = casos.autenticar(token())

/** La API local de la entrega 1 (spec §6.4). */
fun Application.moduloLan(casos: CasosLan) {
    install(ContentNegotiation) { json(JSON_LAN) }
    install(StatusPages) {
        exception<Throwable> { call, causa ->
            val (codigo, error, mensaje) = respuestaDe(causa)
            if (codigo == HttpStatusCode.InternalServerError) call.application.log.error("Error en la API local", causa)
            call.respond(codigo, ErrorDto(error, mensaje))
        }
    }
    routing {
        route("/lan/v1") {
            get("/ping") { call.respond(OkDto()) }

            post("/pair") {
                val p = call.receive<PedirEmparejamientoDto>()
                call.respond(SolicitudDto(casos.pedir(p.codigo, p.modelo)))
            }
            get("/pair/{id}") {
                val id = call.parameters["id"].orEmpty()
                val codigo = call.request.headers[CABECERA_CODIGO] ?: throw ErrorLan.CodigoCaducado()
                val dto = when (val e = casos.consultar(id, codigo)) {
                    EstadoEmparejamiento.Pendiente -> EstadoEmparejamientoDto("pendiente")
                    is EstadoEmparejamiento.Aceptado -> EstadoEmparejamientoDto("aceptado", e.dispositivoId, e.token)
                    EstadoEmparejamiento.Rechazado -> EstadoEmparejamientoDto("rechazado")
                    EstadoEmparejamiento.Caducado -> EstadoEmparejamientoDto("caducado")
                }
                call.respond(dto)
            }

            get("/employees") {
                val d = call.dispositivo(casos)
                call.respond(EmpleadosDto(casos.empleados.activos().map { EmpleadoDto(it.id, it.nombre) }, d.empleadoPorDefectoId))
            }
            post("/session") {
                val d = call.dispositivo(casos)
                val p = call.receive<PedirSesionDto>()
                val s = casos.abrirSesion(d, p.empleadoId, p.pin)
                call.respond(SesionDto(s.token, s.empleadoId, casos.nombreDe(s.empleadoId), s.expiraTs))
            }
            delete("/session") {
                call.dispositivo(casos)
                casos.cerrarSesion(call.request.headers[CABECERA_SESION])
                call.respond(OkDto())
            }
            get("/me") {
                val d = call.dispositivo(casos)
                val s = casos.validarSesion(d, call.request.headers[CABECERA_SESION])
                call.respond(YoDto(d.id, d.nombre, s.empleadoId, casos.nombreDe(s.empleadoId)))
            }
        }
    }
}
```

`M/data/lan/DireccionLocal.kt`:

```kotlin
package es.laterraza.tpv.data.lan

import java.net.Inet4Address
import java.net.NetworkInterface

/** La IPv4 de la tablet en la red local (preferiblemente el Wi-Fi), o null si no tiene. */
fun ipv4Local(): String? {
    val candidatas = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        .filter { it.isUp && !it.isLoopback && !it.isVirtual }
        .flatMap { i -> i.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { i.name to it.hostAddress } }
    return (candidatas.firstOrNull { it.first.startsWith("wlan") } ?: candidatas.firstOrNull())?.second
}
```

`M/data/lan/ServidorLan.kt` queda así (sin `moduloPing`):

```kotlin
package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.lan.DireccionServidor
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.lan.InfoServidor
import io.ktor.server.application.Application
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** El puerto del servidor de comanderas (spec §6.3). */
const val PUERTO_LAN = 8443

/** El servidor HTTPS del Core en la red local. Solo HTTPS: nada viaja en claro por el Wi-Fi. */
class ServidorLan(private val certificados: CertificadoLan) : InfoServidor {

    private var servidor: EmbeddedServer<*, *>? = null
    private val _estado = MutableStateFlow<EstadoServidor>(EstadoServidor.Parado)
    override val estado: StateFlow<EstadoServidor> = _estado.asStateFlow()

    /** Si no puede (puerto ocupado, certificado roto), lo deja en [estado] y relanza. */
    @Synchronized
    fun arrancar(puerto: Int = PUERTO_LAN, modulo: Application.() -> Unit) {
        check(servidor == null) { "El servidor ya está en marcha" }
        try {
            val cert = certificados.obtener()
            servidor = embeddedServer(
                Netty,
                environment = applicationEnvironment(),
                configure = {
                    sslConnector(
                        keyStore = cert.almacen,
                        keyAlias = CertificadoCore.ALIAS,
                        keyStorePassword = { cert.clave },
                        privateKeyPassword = { cert.clave },
                    ) {
                        host = "0.0.0.0"
                        port = puerto
                    }
                },
                module = modulo,
            ).also { it.start(wait = false) }
            _estado.value = EstadoServidor.Escuchando(puerto, cert.huella)
        } catch (e: Exception) {
            _estado.value = EstadoServidor.Fallo(e.message ?: e.javaClass.simpleName)
            throw e
        }
    }

    @Synchronized
    fun detener() {
        servidor?.stop(gracePeriodMillis = 200, timeoutMillis = 1_000)
        servidor = null
        _estado.value = EstadoServidor.Parado
    }

    override fun direccion(): DireccionServidor? {
        val e = _estado.value as? EstadoServidor.Escuchando ?: return null
        return DireccionServidor(ipv4Local() ?: return null, e.puerto, e.huella)
    }
}
```

(Si en la tarea 1 quedó el motor CIO, aquí también: `io.ktor.server.cio.CIO` y `CIO` en vez de Netty.)

En `M/di/LanModule.kt`, import `es.laterraza.tpv.application.lan.InfoServidor` y:

```kotlin
    @Provides
    fun infoServidor(servidor: ServidorLan): InfoServidor = servidor
```

En `M/LaTerrazaApp.kt`:
- Imports: quita `moduloPing`; añade `es.laterraza.tpv.data.lan.CasosLan` y `es.laterraza.tpv.data.lan.moduloLan`.
- Detrás de `lateinit var servidor: Provider<ServidorLan>`:

```kotlin
    @Inject
    lateinit var casosLan: Provider<CasosLan>
```

- `servidor.get().arrancar { moduloPing() }` pasa a `servidor.get().arrancar { moduloLan(casosLan.get()) }`.

`M/ServicioCore.kt`:

```kotlin
package es.laterraza.tpv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Mantiene vivo el proceso del Core con la pantalla apagada, para que las
 * comanderas sigan llegando al servidor (spec §6.3). El servidor no vive aquí:
 * vive en [LaTerrazaApp]; esto solo pone la notificación fija.
 */
class ServicioCore : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val gestor = getSystemService(NotificationManager::class.java)
        gestor.createNotificationChannel(NotificationChannel(CANAL, "Servidor de comanderas", NotificationManager.IMPORTANCE_LOW))
        val aviso = Notification.Builder(this, CANAL)
            .setContentTitle("La Terraza")
            .setContentText("Atendiendo comanderas")
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(ID, aviso, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ID, aviso)
        }
        return START_STICKY
    }

    companion object {
        private const val CANAL = "servidor"
        private const val ID = 1

        /** Desde la actividad, con la app en primer plano: Android no deja arrancarlo desde el fondo. */
        fun arrancar(context: Context) {
            try {
                context.startForegroundService(Intent(context, ServicioCore::class.java))
            } catch (e: Exception) {
                Log.w("ServicioCore", "No se ha podido arrancar el servicio en primer plano", e)
            }
        }
    }
}
```

En `app/src/main/AndroidManifest.xml`, detrás de los dos `uses-permission`:

```xml
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
```

y dentro de `<application>`, detrás del `<receiver …>`:

```xml
        <service
            android:name=".ServicioCore"
            android:exported="false"
            android:foregroundServiceType="specialUse">
            <property
                android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="Servidor local de las comanderas del bar" />
        </service>
```

En `M/ui/core/CasosCore.kt`: import `es.laterraza.tpv.application.lan.InfoServidor` y, al final del constructor, `val infoServidor: InfoServidor,`.

En `M/ui/core/sala/SalaPantalla.kt`:
- Imports: `es.laterraza.tpv.application.lan.EstadoServidor` y `kotlinx.coroutines.flow.StateFlow`.
- Firma: detrás de `impresion: AvisosImpresionViewModel,` añade `servidor: StateFlow<EstadoServidor>,`.
- Al principio del cuerpo, con los demás `collectAsStateWithLifecycle`: `val estadoServidor by servidor.collectAsStateWithLifecycle()`.
- Justo detrás de `BandaCaidas(impresion)`:

```kotlin
            if (estadoServidor is EstadoServidor.Fallo) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Las comanderas no pueden conectarse",
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
```

En `M/ui/core/MainActivity.kt`, en `Core`:
- Al principio: `LaunchedEffect(Unit) { ServicioCore.arrancar(applicationContext) }` (imports `androidx.compose.runtime.LaunchedEffect` si falta y `es.laterraza.tpv.ServicioCore`).
- En la llamada a `SalaPantalla(…)`, detrás del argumento `impresion`, pasa `casos.infoServidor.estado`.

- [ ] **Step 4: Ver que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.*' -q`
Expected: PASS (RutasLanTest y ServidorTlsTest).

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/application/lan/InfoServidor.kt $M/data/lan $M/di/LanModule.kt $M/LaTerrazaApp.kt $M/ServicioCore.kt app/src/main/AndroidManifest.xml $M/ui/core/CasosCore.kt $M/ui/core/sala/SalaPantalla.kt $M/ui/core/MainActivity.kt $T/data/lan
git commit -m "Comanderas: API local de emparejamiento y sesión, y servicio en primer plano

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---
### Task 7: Gestión › Dispositivos (QR, aceptar, revocar)

**Files:**
- Create: `M/domain/lan/QrEmparejamiento.kt`
- Create: `M/ui/core/gestion/DispositivosGestionViewModel.kt` (con `CasosDispositivos`)
- Create: `M/ui/core/gestion/DispositivosGestionPantalla.kt`
- Create: `M/ui/core/gestion/QrImagen.kt`
- Modify: `M/ui/core/gestion/GestionPantalla.kt`, `M/ui/core/gestion/RegistroViewModel.kt`, `M/ui/core/CasosCore.kt`, `M/ui/core/MainActivity.kt`
- Test: `T/domain/lan/QrEmparejamientoTest.kt`, `T/ui/core/gestion/DispositivosGestionViewModelTest.kt`

**Interfaces:**
- Consumes: casos de dispositivos (tarea 4), emparejamiento (tarea 5), `InfoServidor` y `DireccionServidor` (tarea 6), `ConsultarEmpleados` (tarea 2).
- Produces:
  - `data class DatosQr(val host: String, val puerto: Int, val huella: String, val codigo: String)` con `fun texto(): String` y `DatosQr.leer(texto: String): DatosQr?`. Formato: `terraza:1?h=<host>&p=<puerto>&f=<huella>&c=<código>`
  - `class CasosDispositivos`
  - `class DispositivosGestionViewModel(casos: CasosDispositivos)` con `emparejar()`, `cambiarFormulario(f)`, `generarQr()`, `cancelarQr()`, `aceptar()`, `rechazar()`, `editar(d)`, `cambiarEdicion(e)`, `guardarEdicion()`, `cerrarEdicion()`, `pedirRevocar(d)`, `confirmarRevocar()`, `cancelarRevocar()`, `val reloj: Clock`
  - `Pestana.DISPOSITIVOS("Dispositivos")`, `CasosCore.dispositivos: CasosDispositivos`

- [ ] **Step 1: Escribir los tests que fallan**

`T/domain/lan/QrEmparejamientoTest.kt`:

```kotlin
package es.laterraza.tpv.domain.lan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrEmparejamientoTest {

    private val huella = "ab".repeat(32)

    @Test
    fun `ida y vuelta`() {
        val qr = DatosQr("192.168.1.10", 8443, huella, "c0d1g0-_x")
        assertEquals("terraza:1?h=192.168.1.10&p=8443&f=$huella&c=c0d1g0-_x", qr.texto())
        assertEquals(qr, DatosQr.leer(qr.texto()))
    }

    @Test
    fun `lo que no es un QR de la caja no se lee`() {
        assertNull(DatosQr.leer("https://ejemplo.es"))
        assertNull(DatosQr.leer("terraza:1?h=192.168.1.10&p=0&f=$huella&c=x"))
        assertNull(DatosQr.leer("terraza:1?h=192.168.1.10&p=8443&f=corta&c=x"))
        assertNull(DatosQr.leer("terraza:1?h=192.168.1.10&p=8443&f=$huella"))
        assertNull(DatosQr.leer("terraza:2?h=192.168.1.10&p=8443&f=$huella&c=x"))
    }
}
```

`T/ui/core/gestion/DispositivosGestionViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AceptarEmparejamiento
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.DireccionServidor
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.lan.InfoServidor
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.RechazarEmparejamiento
import es.laterraza.tpv.application.personal.CambiarEmpleadoDispositivo
import es.laterraza.tpv.application.personal.ConsultarDispositivos
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.application.personal.RenombrarDispositivo
import es.laterraza.tpv.application.personal.RevocarDispositivo
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class DispositivosGestionViewModelTest {

    @get:Rule
    val main = ReglaMain()

    private val huella = "ab".repeat(32)

    private class Servidor(var direccion: DireccionServidor?) : InfoServidor {
        override val estado: StateFlow<EstadoServidor> = MutableStateFlow(EstadoServidor.Parado)
        override fun direccion() = direccion
    }

    private val e = Escenario().also { it.sesion.abrir() }
    private val servidor = Servidor(DireccionServidor("192.168.1.10", 8443, huella))
    private val casos = CasosDispositivos(
        ConsultarDispositivos(e.dispositivos),
        ConsultarEmpleados(e.empleados),
        RenombrarDispositivo(e.tx, e.dispositivos, e.sesion, e.auditoria, e.reloj, e.ids),
        CambiarEmpleadoDispositivo(e.tx, e.dispositivos, e.empleados, e.sesion, e.auditoria, e.reloj, e.ids),
        RevocarDispositivo(e.tx, e.dispositivos, e.sesion, e.auditoria, e.reloj, e.ids),
        CrearInvitacion(e.emparejamientos, e.empleados, e.secretos, e.sesion, e.reloj),
        AceptarEmparejamiento(e.tx, e.emparejamientos, e.dispositivos, e.secretos, e.sesion, e.auditoria, e.reloj, e.ids),
        RechazarEmparejamiento(e.emparejamientos, e.sesion, e.auditoria, e.reloj, e.ids),
        e.emparejamientos,
        servidor,
        e.reloj,
    )
    private val vm by lazy { DispositivosGestionViewModel(casos) }
    private val pedir by lazy { PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj) }

    @Test
    fun `generar el QR, recibir la solicitud y aceptarla`() = runTest {
        vm.emparejar()
        assertEquals("emp-encargado", vm.estado.value.formulario!!.empleadoId)
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil de Paco"))
        vm.generarQr()
        val qr = DatosQr.leer(vm.estado.value.qr!!.texto)!!
        assertEquals("192.168.1.10", qr.host)
        assertEquals(huella, qr.huella)
        assertNull(vm.estado.value.formulario)

        pedir(qr.codigo, "Xiaomi")
        assertNull(vm.estado.value.qr)
        assertEquals("Xiaomi", vm.estado.value.solicitud!!.modelo)
        vm.aceptar()
        assertEquals("«Móvil de Paco» emparejada", vm.mensaje.value)
        assertEquals(listOf("Móvil de Paco"), vm.estado.value.dispositivos.map { it.nombre })
        assertNull(vm.estado.value.solicitud)
    }

    @Test
    fun `sin servidor no hay QR`() = runTest {
        servidor.direccion = null
        vm.emparejar()
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil"))
        vm.generarQr()
        assertNull(vm.estado.value.qr)
        assertEquals("El servidor de comanderas no está en marcha", vm.mensaje.value)
    }

    @Test
    fun `los errores del formulario se quedan en él`() = runTest {
        vm.emparejar()
        vm.generarQr()
        assertEquals("Escribe un nombre para el móvil", vm.estado.value.formulario!!.errores.single().texto)
    }

    @Test
    fun `renombrar y revocar con confirmación`() = runTest {
        vm.emparejar()
        vm.cambiarFormulario(vm.estado.value.formulario!!.copy(nombre = "Móvil"))
        vm.generarQr()
        pedir(DatosQr.leer(vm.estado.value.qr!!.texto)!!.codigo, "Xiaomi")
        vm.aceptar()
        val d = vm.estado.value.dispositivos.single()
        vm.editar(d)
        vm.cambiarEdicion(vm.estado.value.edicion!!.copy(nombre = "Móvil 2"))
        vm.guardarEdicion()
        assertEquals("Móvil 2", vm.estado.value.dispositivos.single().nombre)
        vm.pedirRevocar(vm.estado.value.dispositivos.single())
        vm.confirmarRevocar()
        assertFalse(vm.estado.value.dispositivos.single().activo)
        assertEquals("«Móvil 2» revocada", vm.mensaje.value)
    }
}
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.lan.*' --tests 'es.laterraza.tpv.ui.core.gestion.DispositivosGestionViewModelTest' -q`
Expected: FAIL al compilar: `Unresolved reference: DatosQr`, `CasosDispositivos`, `DispositivosGestionViewModel`.

- [ ] **Step 3: Implementar**

`M/domain/lan/QrEmparejamiento.kt`:

```kotlin
package es.laterraza.tpv.domain.lan

/**
 * Lo que lleva el QR del Core (spec §5.2): dónde está, qué certificado presenta y
 * el código de un solo uso. Texto plano para que el QR sea pequeño.
 */
data class DatosQr(val host: String, val puerto: Int, val huella: String, val codigo: String) {

    fun texto(): String = "$PREFIJO?h=$host&p=$puerto&f=$huella&c=$codigo"

    companion object {
        private const val PREFIJO = "terraza:1"

        fun leer(texto: String): DatosQr? {
            if (!texto.startsWith("$PREFIJO?")) return null
            val campos = texto.removePrefix("$PREFIJO?").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val host = campos["h"]?.takeIf { it.isNotBlank() } ?: return null
            val puerto = campos["p"]?.toIntOrNull()?.takeIf { it in 1..65_535 } ?: return null
            val huella = campos["f"]?.takeIf { f -> f.length == 64 && f.all { it in '0'..'9' || it in 'a'..'f' } } ?: return null
            val codigo = campos["c"]?.takeIf { it.isNotBlank() } ?: return null
            return DatosQr(host, puerto, huella, codigo)
        }
    }
}
```

`M/ui/core/gestion/DispositivosGestionViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.lan.AceptarEmparejamiento
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.Emparejamientos
import es.laterraza.tpv.application.lan.InfoServidor
import es.laterraza.tpv.application.lan.RechazarEmparejamiento
import es.laterraza.tpv.application.lan.Solicitud
import es.laterraza.tpv.application.personal.CambiarEmpleadoDispositivo
import es.laterraza.tpv.application.personal.ConsultarDispositivos
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.application.personal.RenombrarDispositivo
import es.laterraza.tpv.application.personal.RevocarDispositivo
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.ui.core.VistaModeloBase
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** Lo que usa Gestión › Dispositivos. */
class CasosDispositivos @Inject constructor(
    val consultar: ConsultarDispositivos,
    val empleados: ConsultarEmpleados,
    val renombrar: RenombrarDispositivo,
    val cambiarEmpleado: CambiarEmpleadoDispositivo,
    val revocar: RevocarDispositivo,
    val crearInvitacion: CrearInvitacion,
    val aceptar: AceptarEmparejamiento,
    val rechazar: RechazarEmparejamiento,
    val emparejamientos: Emparejamientos,
    val infoServidor: InfoServidor,
    val reloj: Clock,
)

data class FormularioEmparejar(val nombre: String = "", val empleadoId: String, val errores: List<ErrorCampo> = emptyList())

data class EdicionDispositivo(val dispositivo: Dispositivo, val nombre: String, val empleadoId: String, val errores: List<ErrorCampo> = emptyList())

data class QrMostrado(val texto: String, val expiraTs: Long)

data class VistaDispositivos(
    val dispositivos: List<Dispositivo> = emptyList(),
    /** Todos los visibles, para poner nombre al empleado por defecto aunque esté de baja. */
    val empleados: List<Empleado> = emptyList(),
    val formulario: FormularioEmparejar? = null,
    val qr: QrMostrado? = null,
    val solicitud: Solicitud? = null,
    val edicion: EdicionDispositivo? = null,
    val revocando: Dispositivo? = null,
    val cargada: Boolean = false,
)

private data class LocalDispositivos(
    val formulario: FormularioEmparejar? = null,
    val qrTexto: String? = null,
    val edicion: EdicionDispositivo? = null,
    val revocando: Dispositivo? = null,
)

class DispositivosGestionViewModel(private val casos: CasosDispositivos) : VistaModeloBase() {

    val reloj: Clock get() = casos.reloj

    private val local = MutableStateFlow(LocalDispositivos())

    val estado: StateFlow<VistaDispositivos> = combine(
        casos.consultar(),
        casos.empleados(),
        casos.emparejamientos.invitacion,
        casos.emparejamientos.solicitud,
        local,
    ) { d, emp, inv, sol, l ->
        val qr = if (inv != null && l.qrTexto != null) QrMostrado(l.qrTexto, inv.expiraTs) else null
        VistaDispositivos(d, emp, l.formulario, qr, sol, l.edicion, l.revocando, cargada = true)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaDispositivos())

    private fun primerEmpleado(): String = estado.value.empleados.firstOrNull { it.activo }?.id ?: "emp-encargado"

    fun emparejar() = local.update { it.copy(formulario = FormularioEmparejar(empleadoId = primerEmpleado())) }

    fun cambiarFormulario(f: FormularioEmparejar) = local.update { it.copy(formulario = f) }

    fun cerrarFormulario() = local.update { it.copy(formulario = null) }

    fun generarQr() {
        val f = local.value.formulario ?: return
        lanzar {
            try {
                val inv = casos.crearInvitacion(f.nombre, f.empleadoId)
                val dir = casos.infoServidor.direccion()
                if (dir == null) {
                    casos.emparejamientos.cancelar()
                    avisar("El servidor de comanderas no está en marcha")
                    return@lanzar
                }
                val texto = DatosQr(dir.host, dir.puerto, dir.huella, inv.codigo).texto()
                local.update { it.copy(formulario = null, qrTexto = texto) }
            } catch (e: ErrorCuenta.DatosNoValidos) {
                local.update { it.copy(formulario = it.formulario?.copy(errores = e.errores)) }
            }
        }
    }

    fun cancelarQr() {
        casos.emparejamientos.cancelar()
        local.update { it.copy(qrTexto = null) }
    }

    fun aceptar() {
        val s = estado.value.solicitud ?: return
        lanzar {
            casos.aceptar(s.id)
            local.update { it.copy(qrTexto = null) }
            avisar("«${s.nombre}» emparejada")
        }
    }

    fun rechazar() {
        val s = estado.value.solicitud ?: return
        lanzar {
            casos.rechazar(s.id)
            local.update { it.copy(qrTexto = null) }
            avisar("Emparejamiento rechazado")
        }
    }

    fun editar(d: Dispositivo) = local.update { it.copy(edicion = EdicionDispositivo(d, d.nombre, d.empleadoPorDefectoId)) }

    fun cambiarEdicion(e: EdicionDispositivo) = local.update { it.copy(edicion = e) }

    fun cerrarEdicion() = local.update { it.copy(edicion = null) }

    fun guardarEdicion() {
        val ed = local.value.edicion ?: return
        lanzar {
            try {
                casos.renombrar(ed.dispositivo.id, ed.nombre)
                if (ed.empleadoId != ed.dispositivo.empleadoPorDefectoId) casos.cambiarEmpleado(ed.dispositivo.id, ed.empleadoId)
                cerrarEdicion()
                avisar("Comandera guardada")
            } catch (e: ErrorCuenta.DatosNoValidos) {
                local.update { it.copy(edicion = it.edicion?.copy(errores = e.errores)) }
            }
        }
    }

    fun pedirRevocar(d: Dispositivo) = local.update { it.copy(revocando = d) }

    fun cancelarRevocar() = local.update { it.copy(revocando = null) }

    fun confirmarRevocar() {
        val d = local.value.revocando ?: return
        lanzar {
            casos.revocar(d.id)
            cancelarRevocar()
            avisar("«${d.nombre}» revocada")
        }
    }
}
```

`M/ui/core/gestion/QrImagen.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/** El QR de emparejamiento, en blanco y negro, del tamaño que pida [modifier]. */
@Composable
fun QrImagen(texto: String, modifier: Modifier = Modifier) {
    val imagen = remember(texto) {
        val m = QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, 512, 512, mapOf(EncodeHintType.MARGIN to 1))
        val pixeles = IntArray(m.width * m.height) { i -> if (m[i % m.width, i / m.width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
        Bitmap.createBitmap(pixeles, m.width, m.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Image(imagen, contentDescription = "Código QR para emparejar una comandera", modifier = modifier)
}
```

`M/ui/core/gestion/DispositivosGestionPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.core.gestion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.ui.core.Cargando
import es.laterraza.tpv.ui.core.ahoraCada

private fun List<ErrorCampo>.de(campo: String) = firstOrNull { it.campo == campo }?.texto

private fun contacto(d: Dispositivo, ahora: Long): String {
    val ts = d.ultimoContactoTs ?: return "Aún no se ha conectado"
    val min = (ahora - ts) / 60_000L
    return if (min < 1) "Último contacto: ahora mismo" else "Último contacto: hace $min min"
}

@Composable
fun DispositivosGestionPantalla(vm: DispositivosGestionViewModel) {
    val v by vm.estado.collectAsStateWithLifecycle()
    val ahora by ahoraCada(vm.reloj, 1_000L)
    if (!v.cargada) return Cargando()
    val nombres = v.empleados.associate { it.id to it.nombre }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Las comanderas son los móviles de los camareros. Se emparejan leyendo un QR de esta tablet.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = vm::emparejar, modifier = Modifier.height(56.dp)) { Text("Emparejar comandera") }
        }
        if (v.dispositivos.isEmpty()) Text("Aún no hay comanderas emparejadas.", style = MaterialTheme.typography.bodyLarge)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(v.dispositivos, key = { it.id }) { d ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            d.nombre + if (d.activo) "" else " · Revocada",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text("Empleado por defecto: ${nombres[d.empleadoPorDefectoId] ?: d.empleadoPorDefectoId}", style = MaterialTheme.typography.bodyMedium)
                        Text(contacto(d, ahora), style = MaterialTheme.typography.bodyMedium)
                        if (d.activo) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { vm.editar(d) }, modifier = Modifier.height(48.dp)) { Text("Editar") }
                                OutlinedButton(onClick = { vm.pedirRevocar(d) }, modifier = Modifier.height(48.dp)) { Text("Revocar") }
                            }
                        }
                    }
                }
            }
        }
    }
    val activos = v.empleados.filter { it.activo }.map { it.id to it.nombre }
    v.formulario?.let { f ->
        AlertDialog(
            onDismissRequest = vm::cerrarFormulario,
            title = { Text("Emparejar comandera") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("Nombre del móvil", f.nombre, f.errores.de("nombre"), Modifier.fillMaxWidth()) { vm.cambiarFormulario(f.copy(nombre = it)) }
                    Elegir("Empleado por defecto", activos, f.empleadoId, null, Modifier.fillMaxWidth()) { vm.cambiarFormulario(f.copy(empleadoId = it)) }
                }
            },
            confirmButton = { Button(onClick = vm::generarQr) { Text("Mostrar QR") } },
            dismissButton = { TextButton(onClick = vm::cerrarFormulario) { Text("Cancelar") } },
        )
    }
    v.qr?.let { qr ->
        val segundos = ((qr.expiraTs - ahora) / 1_000L).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Escanéalo con la comandera") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    QrImagen(qr.texto, Modifier.size(320.dp))
                    Text(
                        if (segundos > 0) "Caduca en %d:%02d".format(segundos / 60, segundos % 60) else "Ha caducado: genera otro",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            },
            confirmButton = { TextButton(onClick = vm::cancelarQr) { Text("Cancelar") } },
        )
    }
    v.solicitud?.let { s ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("¿Emparejar «${s.nombre}» (${s.modelo})?") },
            text = { Text("Empleado por defecto: ${nombres[s.empleadoId] ?: s.empleadoId}") },
            confirmButton = { Button(onClick = vm::aceptar) { Text("Aceptar") } },
            dismissButton = { TextButton(onClick = vm::rechazar) { Text("Rechazar") } },
        )
    }
    v.edicion?.let { ed ->
        AlertDialog(
            onDismissRequest = vm::cerrarEdicion,
            title = { Text("Editar comandera") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Campo("Nombre del móvil", ed.nombre, ed.errores.de("nombre"), Modifier.fillMaxWidth()) { vm.cambiarEdicion(ed.copy(nombre = it)) }
                    Elegir("Empleado por defecto", activos, ed.empleadoId, null, Modifier.fillMaxWidth()) { vm.cambiarEdicion(ed.copy(empleadoId = it)) }
                }
            },
            confirmButton = { Button(onClick = vm::guardarEdicion) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = vm::cerrarEdicion) { Text("Cancelar") } },
        )
    }
    v.revocando?.let { d ->
        AlertDialog(
            onDismissRequest = vm::cancelarRevocar,
            title = { Text("¿Revocar «${d.nombre}»?") },
            text = { Text("Ese móvil dejará de poder usarse hasta que se empareje otra vez.") },
            confirmButton = { Button(onClick = vm::confirmarRevocar) { Text("Revocar") } },
            dismissButton = { TextButton(onClick = vm::cancelarRevocar) { Text("Cancelar") } },
        )
    }
}
```

En `M/ui/core/gestion/GestionPantalla.kt`:
- El enum añade `DISPOSITIVOS("Dispositivos")` detrás de `PERSONAL("Personal")`.
- La firma añade `dispositivos: DispositivosGestionViewModel,` detrás de `personal: PersonalGestionViewModel,`.
- `MostrarMensaje(dispositivos, avisos)` detrás de `MostrarMensaje(personal, avisos)`.
- En el `when (pestana)`: `Pestana.DISPOSITIVOS -> DispositivosGestionPantalla(dispositivos)`.

En `M/ui/core/gestion/RegistroViewModel.kt`, detrás de las líneas de empleados de la tarea 3:

```kotlin
    TipoEvento.DISPOSITIVO_EMPAREJADO -> "Comandera emparejada"
    TipoEvento.DISPOSITIVO_CAMBIADO -> "Comandera cambiada"
    TipoEvento.DISPOSITIVO_REVOCADO -> "Comandera revocada"
    TipoEvento.EMPAREJAMIENTO_RECHAZADO -> "Emparejamiento rechazado"
```

En `M/ui/core/CasosCore.kt`: import `es.laterraza.tpv.ui.core.gestion.CasosDispositivos` y, al final del constructor, `val dispositivos: CasosDispositivos,`.

En `M/ui/core/MainActivity.kt`, en `Core`: detrás de `val personalGestion = …`, `val dispositivosGestion = remember { vistaModelo { DispositivosGestionViewModel(casos.dispositivos) } }`; la llamada a `GestionPantalla(…)` pasa `dispositivosGestion` detrás de `personalGestion`; import del ViewModel.

- [ ] **Step 4: Ver que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.domain.lan.*' --tests 'es.laterraza.tpv.ui.core.gestion.*' -q`
Expected: PASS.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/domain/lan $M/ui/core/gestion $M/ui/core/CasosCore.kt $M/ui/core/MainActivity.kt $T/domain/lan $T/ui/core/gestion/DispositivosGestionViewModelTest.kt
git commit -m "Gestión: pestaña Dispositivos con QR, aceptación y revocación

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: Cliente de la comandera

**Files:**
- Create: `M/data/lan/cliente/ErrorComandera.kt`
- Create: `M/data/lan/cliente/ClienteLan.kt`
- Create: `M/data/lan/cliente/AlmacenComandera.kt`
- Create: `M/data/lan/cliente/ServicioComandera.kt` (interfaz e implementación)
- Test: `T/data/lan/cliente/ClienteLanTest.kt`

**Interfaces:**
- Consumes: `ConfianzaFijada`, `ServidorLan`, `CertificadoLan` (tarea 1); DTOs, `JSON_LAN`, `CABECERA_*`, `moduloLan`, `CasosLan` (tarea 6); `DatosQr` (tarea 7); `Cifrador` (existente).
- Produces:
  - `enum class TipoErrorComandera { SIN_CONEXION, CAJA_DISTINTA, REVOCADO, SESION, RECHAZO }`, `class ErrorComandera(val tipo: TipoErrorComandera, mensaje: String) : Exception(mensaje)`
  - `class ClienteLan(host: String, puerto: Int, huella: String)` con `pedirEmparejamiento(codigo, modelo): String`, `estadoEmparejamiento(solicitudId, codigo): EstadoEmparejamientoDto`, `empleados(token): EmpleadosDto`, `abrirSesion(token, empleadoId, pin): SesionDto`, `cerrarSesion(token, sesion)`, `yo(token, sesion): YoDto`, `close()`
  - `data class DatosCore(val host: String, val puerto: Int, val huella: String, val dispositivoId: String, val token: String)`, `class AlmacenComandera(prefs, cifrador)` con `leer(): DatosCore?`, `guardar(d)`, `borrar()`
  - `interface ServicioComandera { fun emparejada(): Boolean; suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String): String; suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String; suspend fun empleados(): EmpleadosDto; suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto; suspend fun cerrarSesion(sesion: SesionDto); suspend fun comprobar(sesion: SesionDto): YoDto; fun olvidar() }` y `class ServicioComanderaLan(almacen: AlmacenComandera)`

- [ ] **Step 1: Escribir el test que falla**

`T/data/lan/cliente/ClienteLanTest.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.lan.sha256
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.data.lan.AlmacenClaveCertificado
import es.laterraza.tpv.data.lan.CasosLan
import es.laterraza.tpv.data.lan.CertificadoLan
import es.laterraza.tpv.data.lan.ServidorLan
import es.laterraza.tpv.data.lan.moduloLan
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.personal.Dispositivo
import java.io.File
import java.net.ServerSocket
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ClienteLanTest {

    @get:Rule
    val carpeta = TemporaryFolder()

    private val e = Escenario().also { it.sesion.abrir() }
    private val puerto = ServerSocket(0).use { it.localPort }
    private lateinit var servidor: ServidorLan
    private lateinit var huella: String

    @Before
    fun arrancar() {
        val claves = object : AlmacenClaveCertificado {
            var c: CharArray? = null
            override fun leer() = c
            override fun guardar(clave: CharArray) { c = clave }
        }
        val certificados = CertificadoLan(File(carpeta.root, "core.p12"), claves)
        huella = certificados.obtener().huella
        val casos = CasosLan(
            PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj),
            ConsultarEmparejamiento(e.emparejamientos, e.reloj),
            AutenticarDispositivo(e.dispositivos, e.reloj),
            AbrirSesionEmpleado(e.empleados, e.codificadorPin, e.autorizar, e.sesionesLan, e.secretos, e.auditoria, e.reloj, e.ids),
            ValidarSesion(e.sesionesLan, e.empleados, e.reloj),
            CerrarSesionEmpleado(e.sesionesLan),
            ConsultarEmpleados(e.empleados),
            e.empleados,
        )
        servidor = ServidorLan(certificados)
        servidor.arrancar(puerto) { moduloLan(casos) }
    }

    @After
    fun parar() = servidor.detener()

    private fun cliente(h: String = huella) = ClienteLan("127.0.0.1", puerto, h)

    @Test
    fun `emparejar, entrar con PIN y preguntar quién soy`() = runTest {
        val inv = CrearInvitacion(e.emparejamientos, e.empleados, e.secretos, e.sesion, e.reloj)("Móvil", "emp-encargado")
        val c = cliente()
        val id = c.pedirEmparejamiento(inv.codigo, "Xiaomi")
        assertEquals("pendiente", c.estadoEmparejamiento(id, inv.codigo).estado)

        e.dispositivos.insertar(Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0), sha256("token-1"))
        val paco = e.personal.alta("Paco", "1234", "1234")
        assertEquals(listOf("Encargado", "Paco"), c.empleados("token-1").empleados.map { it.nombre })
        val s = c.abrirSesion("token-1", paco, "1234")
        assertEquals("Paco", c.yo("token-1", s.token).empleado)
        c.cerrarSesion("token-1", s.token)
        val err = runCatching { c.yo("token-1", s.token) }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SESION, err.tipo)
        c.close()
    }

    @Test
    fun `con otra huella no se conecta`() = runTest {
        val err = runCatching { cliente("0".repeat(64)).empleados("token-1") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.CAJA_DISTINTA, err.tipo)
        assertEquals("La caja no es la del QR: no se conecta", err.message)
    }

    @Test
    fun `revocado y sin conexión`() = runTest {
        val revocado = runCatching { cliente().empleados("nadie") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.REVOCADO, revocado.tipo)
        assertEquals("Este móvil se ha dado de baja: hay que emparejarlo otra vez", revocado.message)
        servidor.detener()
        val caida = runCatching { cliente().empleados("token-1") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.SIN_CONEXION, caida.tipo)
        assertEquals("Sin conexión con la caja", caida.message)
    }

    @Test
    fun `PIN malo llega con el texto del Core`() = runTest {
        e.dispositivos.insertar(Dispositivo("dev-1", "Móvil", "emp-encargado", Ejemplos.T0), sha256("token-1"))
        val paco = e.personal.alta("Paco", "1234", "1234")
        val err = runCatching { cliente().abrirSesion("token-1", paco, "9999") }.exceptionOrNull() as ErrorComandera
        assertEquals(TipoErrorComandera.RECHAZO, err.tipo)
        assertEquals("PIN incorrecto", err.message)
    }
}
```

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.cliente.*' -q`
Expected: FAIL al compilar: `Unresolved reference: ClienteLan`, `ErrorComandera`.

- [ ] **Step 3: Implementar**

`M/data/lan/cliente/ErrorComandera.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

/** Lo que puede salir mal hablando con el Core. El mensaje es el que ve el camarero. */
enum class TipoErrorComandera { SIN_CONEXION, CAJA_DISTINTA, REVOCADO, SESION, RECHAZO }

class ErrorComandera(val tipo: TipoErrorComandera, mensaje: String) : Exception(mensaje)
```

`M/data/lan/cliente/ClienteLan.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.CABECERA_CODIGO
import es.laterraza.tpv.data.lan.CABECERA_SESION
import es.laterraza.tpv.data.lan.ConfianzaFijada
import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.ErrorDto
import es.laterraza.tpv.data.lan.EstadoEmparejamientoDto
import es.laterraza.tpv.data.lan.JSON_LAN
import es.laterraza.tpv.data.lan.PedirEmparejamientoDto
import es.laterraza.tpv.data.lan.PedirSesionDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.SolicitudDto
import es.laterraza.tpv.data.lan.YoDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.io.Closeable
import java.io.IOException
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException

/** Habla con el Core por HTTPS fijando la huella del QR (spec §7.2). */
class ClienteLan(private val host: String, private val puerto: Int, huella: String) : Closeable {

    private val contexto = ConfianzaFijada(huella).contexto()

    private val http = HttpClient(Android) {
        engine {
            connectTimeout = 5_000
            socketTimeout = 10_000
            sslManager = { conexion ->
                conexion.sslSocketFactory = contexto.socketFactory
                conexion.hostnameVerifier = HostnameVerifier { _, _ -> true }
            }
        }
        install(ContentNegotiation) { json(JSON_LAN) }
        expectSuccess = false
    }

    private fun url(ruta: String) = "https://$host:$puerto/lan/v1$ruta"

    private fun HttpRequestBuilder.dispositivo(token: String) = header(HttpHeaders.Authorization, "Bearer $token")

    private suspend fun llamar(peticion: suspend () -> HttpResponse): HttpResponse {
        val r = try {
            peticion()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SSLException) {
            throw ErrorComandera(TipoErrorComandera.CAJA_DISTINTA, "La caja no es la del QR: no se conecta")
        } catch (e: IOException) {
            throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        }
        if (r.status.isSuccess()) return r
        val err = runCatching { JSON_LAN.decodeFromString(ErrorDto.serializer(), r.bodyAsText()) }.getOrNull()
        val tipo = when (err?.error) {
            "revocado" -> TipoErrorComandera.REVOCADO
            "sesion" -> TipoErrorComandera.SESION
            else -> TipoErrorComandera.RECHAZO
        }
        throw ErrorComandera(tipo, err?.mensaje ?: "Error en la caja (${r.status.value})")
    }

    suspend fun pedirEmparejamiento(codigo: String, modelo: String): String = llamar {
        http.post(url("/pair")) {
            contentType(ContentType.Application.Json)
            setBody(PedirEmparejamientoDto(codigo, modelo))
        }
    }.body<SolicitudDto>().solicitudId

    suspend fun estadoEmparejamiento(solicitudId: String, codigo: String): EstadoEmparejamientoDto =
        llamar { http.get(url("/pair/$solicitudId")) { header(CABECERA_CODIGO, codigo) } }.body()

    suspend fun empleados(token: String): EmpleadosDto = llamar { http.get(url("/employees")) { dispositivo(token) } }.body()

    suspend fun abrirSesion(token: String, empleadoId: String, pin: String): SesionDto = llamar {
        http.post(url("/session")) {
            dispositivo(token)
            contentType(ContentType.Application.Json)
            setBody(PedirSesionDto(empleadoId, pin))
        }
    }.body()

    suspend fun cerrarSesion(token: String, sesion: String) {
        llamar {
            http.delete(url("/session")) {
                dispositivo(token)
                header(CABECERA_SESION, sesion)
            }
        }
    }

    suspend fun yo(token: String, sesion: String): YoDto = llamar {
        http.get(url("/me")) {
            dispositivo(token)
            header(CABECERA_SESION, sesion)
        }
    }.body()

    override fun close() = http.close()
}
```

`M/data/lan/cliente/AlmacenComandera.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

import android.content.SharedPreferences
import android.util.Base64
import es.laterraza.tpv.data.gestion.Cifrador

/** Con qué Core está emparejada esta comandera. El token va cifrado con el Keystore (spec §7.2). */
data class DatosCore(val host: String, val puerto: Int, val huella: String, val dispositivoId: String, val token: String)

class AlmacenComandera(private val prefs: SharedPreferences, private val cifrador: Cifrador) {

    fun leer(): DatosCore? = try {
        val token = prefs.getString(TOKEN, null)?.let { String(cifrador.descifrar(Base64.decode(it, Base64.NO_WRAP))) }
        val host = prefs.getString(HOST, null)
        val huella = prefs.getString(HUELLA, null)
        val id = prefs.getString(DISPOSITIVO, null)
        if (token == null || host == null || huella == null || id == null) null else DatosCore(host, prefs.getInt(PUERTO, 0), huella, id, token)
    } catch (e: Exception) {
        null
    }

    fun guardar(d: DatosCore) {
        val token = Base64.encodeToString(cifrador.cifrar(d.token.toByteArray()), Base64.NO_WRAP)
        val ok = prefs.edit()
            .putString(HOST, d.host).putInt(PUERTO, d.puerto).putString(HUELLA, d.huella)
            .putString(DISPOSITIVO, d.dispositivoId).putString(TOKEN, token)
            .commit()
        check(ok) { "No se pudo guardar el emparejamiento" }
    }

    fun borrar() {
        prefs.edit().clear().commit()
    }

    companion object {
        const val PREFERENCIAS = "terraza_comandera"
        private const val HOST = "host"
        private const val PUERTO = "puerto"
        private const val HUELLA = "huella"
        private const val DISPOSITIVO = "dispositivo"
        private const val TOKEN = "token"
    }
}
```

`M/data/lan/cliente/ServicioComandera.kt`:

```kotlin
package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.YoDto
import es.laterraza.tpv.domain.lan.DatosQr

/** Lo que la comandera pide al Core. El ViewModel solo conoce esto. */
interface ServicioComandera {
    fun emparejada(): Boolean
    suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String): String

    /** «pendiente», «aceptado», «rechazado» o «caducado». Al aceptarse, guarda el emparejamiento. */
    suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String
    suspend fun empleados(): EmpleadosDto
    suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto
    suspend fun cerrarSesion(sesion: SesionDto)
    suspend fun comprobar(sesion: SesionDto): YoDto

    /** Revocado: se borra el emparejamiento y hay que volver a escanear. */
    fun olvidar()
}

class ServicioComanderaLan(private val almacen: AlmacenComandera) : ServicioComandera {

    private var cliente: Pair<DatosCore, ClienteLan>? = null

    private fun datos(): DatosCore = almacen.leer() ?: throw ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil no está emparejado con la caja")

    @Synchronized
    private fun clienteDe(d: DatosCore): ClienteLan {
        cliente?.takeIf { it.first == d }?.let { return it.second }
        cliente?.second?.close()
        return ClienteLan(d.host, d.puerto, d.huella).also { cliente = d to it }
    }

    override fun emparejada(): Boolean = almacen.leer() != null

    override suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String): String =
        ClienteLan(qr.host, qr.puerto, qr.huella).use { it.pedirEmparejamiento(qr.codigo, modelo) }

    override suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String {
        val e = ClienteLan(qr.host, qr.puerto, qr.huella).use { it.estadoEmparejamiento(solicitudId, qr.codigo) }
        if (e.estado == "aceptado" && e.token != null && e.dispositivoId != null) {
            almacen.guardar(DatosCore(qr.host, qr.puerto, qr.huella, e.dispositivoId, e.token))
        }
        return e.estado
    }

    override suspend fun empleados(): EmpleadosDto = datos().let { clienteDe(it).empleados(it.token) }

    override suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto = datos().let { clienteDe(it).abrirSesion(it.token, empleadoId, pin) }

    override suspend fun cerrarSesion(sesion: SesionDto) = datos().let { clienteDe(it).cerrarSesion(it.token, sesion.token) }

    override suspend fun comprobar(sesion: SesionDto): YoDto = datos().let { clienteDe(it).yo(it.token, sesion.token) }

    @Synchronized
    override fun olvidar() {
        cliente?.second?.close()
        cliente = null
        almacen.borrar()
    }
}
```

- [ ] **Step 4: Ver que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.data.lan.cliente.*' -q`
Expected: PASS. El motor `Android` de Ktor usa `HttpURLConnection`, que existe en la JVM de los tests. Si aun así falla al crear el cliente, para y apunta el error exacto en el informe (no cambies de motor por tu cuenta).

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/data/lan/cliente $T/data/lan/cliente
git commit -m "Comanderas: cliente HTTPS con la huella fijada y emparejamiento guardado

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: Pantallas de la comandera

**Files:**
- Create: `M/ui/comandera/ComanderaViewModel.kt`
- Create: `M/ui/comandera/ComanderaPantallas.kt`
- Test: `T/ui/comandera/ComanderaViewModelTest.kt`

**Interfaces:**
- Consumes: `ServicioComandera`, `ErrorComandera`, `TipoErrorComandera` (tarea 8); DTOs (tarea 6); `DatosQr` (tarea 7); `VistaModeloBase` (existente).
- Produces:
  - `sealed interface PasoComandera { Cargando; Emparejar; Esperando(qr, solicitudId); QuienEres(empleados, elegido, pin, error, entrando); Inicio(sesion, conectado) }`
  - `class ComanderaViewModel(servicio: ServicioComandera, modelo: String, esperaMs: Long = 2_000L, comprobarMs: Long = 30_000L)` con `paso: StateFlow<PasoComandera>`, `leido(texto: String?)`, `falloEscaner()`, `reintentar()`, `elegir(id)`, `teclear(cifra: Char)`, `borrar()`, `entrar()`, `cerrarSesion()`
  - `@Composable fun ComanderaRaiz(vm: ComanderaViewModel)`

- [ ] **Step 1: Escribir el test que falla**

`T/ui/comandera/ComanderaViewModelTest.kt`:

```kotlin
package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.data.lan.EmpleadoDto
import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.YoDto
import es.laterraza.tpv.data.lan.cliente.ErrorComandera
import es.laterraza.tpv.data.lan.cliente.ServicioComandera
import es.laterraza.tpv.data.lan.cliente.TipoErrorComandera
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ComanderaViewModelTest {

    private val programador = TestCoroutineScheduler()

    @get:Rule
    val main = ReglaMain(UnconfinedTestDispatcher(programador))

    private val qrTexto = DatosQr("192.168.1.10", 8443, "ab".repeat(32), "codigo").texto()
    private val sesionPaco = SesionDto("ses-1", "emp-paco", "Paco", 0L)

    private class Falso : ServicioComandera {
        var emparejado = false
        var estados = ArrayDeque(listOf("pendiente", "aceptado"))
        var errorSesion: ErrorComandera? = null
        var errorComprobar: ErrorComandera? = null
        var olvidado = false
        val empleadosDto = EmpleadosDto(listOf(EmpleadoDto("emp-encargado", "Encargado"), EmpleadoDto("emp-paco", "Paco")), "emp-paco")
        override fun emparejada() = emparejado
        override suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String) = "sol-1"
        override suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String =
            estados.removeFirst().also { if (it == "aceptado") emparejado = true }
        override suspend fun empleados() = empleadosDto
        override suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto {
            errorSesion?.let { throw it }
            return SesionDto("ses-1", empleadoId, "Paco", 0L)
        }
        override suspend fun cerrarSesion(sesion: SesionDto) {}
        override suspend fun comprobar(sesion: SesionDto): YoDto {
            errorComprobar?.let { throw it }
            return YoDto("dev-1", "Móvil", sesion.empleadoId, "Paco")
        }
        override fun olvidar() {
            olvidado = true
            emparejado = false
        }
    }

    private val servicio = Falso()
    private val vm by lazy { ComanderaViewModel(servicio, "Xiaomi", esperaMs = 2_000L, comprobarMs = 30_000L) }

    @Test
    fun `sin emparejar pide el QR, espera la aceptación y pasa a quién eres`() = runTest(UnconfinedTestDispatcher(programador)) {
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        vm.leido(qrTexto)
        assertTrue(vm.paso.value is PasoComandera.Esperando)
        advanceTimeBy(2_001); runCurrent()
        assertTrue(vm.paso.value is PasoComandera.Esperando)
        advanceTimeBy(2_000); runCurrent()
        val q = vm.paso.value as PasoComandera.QuienEres
        assertEquals("emp-paco", q.elegido)
        assertEquals(listOf("Encargado", "Paco"), q.empleados.map { it.nombre })
    }

    @Test
    fun `un QR que no es de la caja avisa`() = runTest(UnconfinedTestDispatcher(programador)) {
        vm.leido("https://ejemplo.es")
        assertEquals("Ese QR no es el de la caja", vm.mensaje.value)
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
    }

    @Test
    fun `rechazado vuelve a emparejar con el aviso`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.estados = ArrayDeque(listOf("rechazado"))
        vm.leido(qrTexto)
        advanceTimeBy(2_001); runCurrent()
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        assertEquals("La caja ha rechazado el emparejamiento", vm.mensaje.value)
    }

    @Test
    fun `entrar con el PIN, vigilar la conexión y cerrar sesión`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        "1234".forEach { vm.teclear(it) }
        vm.entrar()
        val inicio = vm.paso.value as PasoComandera.Inicio
        assertEquals("Paco", inicio.sesion.nombre)
        assertTrue(inicio.conectado)

        servicio.errorComprobar = ErrorComandera(TipoErrorComandera.SIN_CONEXION, "Sin conexión con la caja")
        advanceTimeBy(30_001); runCurrent()
        assertEquals(false, (vm.paso.value as PasoComandera.Inicio).conectado)
        servicio.errorComprobar = null
        advanceTimeBy(30_000); runCurrent()
        assertEquals(true, (vm.paso.value as PasoComandera.Inicio).conectado)

        vm.cerrarSesion()
        assertTrue(vm.paso.value is PasoComandera.QuienEres)
    }

    @Test
    fun `PIN malo deja el error y limpia el PIN`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        servicio.errorSesion = ErrorComandera(TipoErrorComandera.RECHAZO, "PIN incorrecto")
        "9999".forEach { vm.teclear(it) }
        vm.entrar()
        val q = vm.paso.value as PasoComandera.QuienEres
        assertEquals("PIN incorrecto", q.error)
        assertEquals("", q.pin)
    }

    @Test
    fun `revocado borra el emparejamiento y vuelve al QR`() = runTest(UnconfinedTestDispatcher(programador)) {
        servicio.emparejado = true
        "1234".forEach { vm.teclear(it) }
        vm.entrar()
        servicio.errorComprobar = ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil se ha dado de baja: hay que emparejarlo otra vez")
        advanceTimeBy(30_001); runCurrent()
        assertTrue(servicio.olvidado)
        assertEquals(PasoComandera.Emparejar, vm.paso.value)
        assertEquals("Este móvil se ha dado de baja: hay que emparejarlo otra vez", vm.mensaje.value)
    }
}
```

- [ ] **Step 2: Ver que falla**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.comandera.*' -q`
Expected: FAIL al compilar: `Unresolved reference: ComanderaViewModel`, `PasoComandera`.

- [ ] **Step 3: Implementar**

`M/ui/comandera/ComanderaViewModel.kt`:

```kotlin
package es.laterraza.tpv.ui.comandera

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.data.lan.EmpleadoDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.cliente.ErrorComandera
import es.laterraza.tpv.data.lan.cliente.ServicioComandera
import es.laterraza.tpv.data.lan.cliente.TipoErrorComandera
import es.laterraza.tpv.domain.gestion.ReglasPin
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface PasoComandera {
    data object Cargando : PasoComandera
    data object Emparejar : PasoComandera
    data class Esperando(val qr: DatosQr, val solicitudId: String) : PasoComandera
    data class QuienEres(
        val empleados: List<EmpleadoDto>,
        val elegido: String?,
        val pin: String = "",
        val error: String? = null,
        val entrando: Boolean = false,
    ) : PasoComandera
    data class Inicio(val sesion: SesionDto, val conectado: Boolean = true) : PasoComandera
}

/** La comandera de la entrega 1: emparejar, identificarse y saber si hay conexión (spec §7.3). */
class ComanderaViewModel(
    private val servicio: ServicioComandera,
    private val modelo: String,
    private val esperaMs: Long = 2_000L,
    private val comprobarMs: Long = 30_000L,
) : VistaModeloBase() {

    private val _paso = MutableStateFlow<PasoComandera>(PasoComandera.Cargando)
    val paso: StateFlow<PasoComandera> = _paso.asStateFlow()

    private var trabajo: Job? = null

    init {
        if (servicio.emparejada()) cargarEmpleados() else _paso.value = PasoComandera.Emparejar
    }

    /** Lo que trae el escáner. */
    fun leido(texto: String?) {
        val qr = texto?.let { DatosQr.leer(it) }
        if (qr == null) {
            avisar("Ese QR no es el de la caja")
            return
        }
        relanzar {
            val id = servicio.pedirEmparejamiento(qr, modelo)
            _paso.value = PasoComandera.Esperando(qr, id)
            while (isActive) {
                delay(esperaMs)
                when (servicio.estadoEmparejamiento(qr, id)) {
                    "aceptado" -> return@relanzar cargarEmpleados()
                    "rechazado" -> return@relanzar volverAEmparejar("La caja ha rechazado el emparejamiento")
                    "caducado" -> return@relanzar volverAEmparejar("El código ha caducado: genera otro en la caja")
                }
            }
        }
    }

    fun falloEscaner() = avisar("No se ha podido abrir el escáner")

    /** Desde la pantalla de espera, si al arrancar no había conexión con la caja. */
    fun reintentar() {
        if (servicio.emparejada()) cargarEmpleados() else _paso.value = PasoComandera.Emparejar
    }

    fun elegir(id: String) {
        val q = _paso.value as? PasoComandera.QuienEres ?: return
        _paso.value = q.copy(elegido = id, error = null)
    }

    fun teclear(cifra: Char) {
        val q = _paso.value as? PasoComandera.QuienEres ?: return
        if (!cifra.isDigit() || q.pin.length >= ReglasPin.MAXIMO) return
        _paso.value = q.copy(pin = q.pin + cifra, error = null)
    }

    fun borrar() {
        val q = _paso.value as? PasoComandera.QuienEres ?: return
        _paso.value = q.copy(pin = q.pin.dropLast(1))
    }

    fun entrar() {
        val q = _paso.value as? PasoComandera.QuienEres ?: return
        val id = q.elegido ?: return
        if (q.entrando || q.pin.isEmpty()) return
        _paso.value = q.copy(entrando = true)
        relanzar(
            alFallar = { e ->
                if (e.tipo == TipoErrorComandera.REVOCADO) {
                    volverAEmparejar(e.message.orEmpty(), olvidar = true)
                } else {
                    _paso.value = q.copy(pin = "", error = e.message, entrando = false)
                }
            },
        ) {
            val s = servicio.abrirSesion(id, q.pin)
            _paso.value = PasoComandera.Inicio(s)
            vigilar(s)
        }
    }

    fun cerrarSesion() {
        val i = _paso.value as? PasoComandera.Inicio ?: return
        trabajo?.cancel()
        viewModelScope.launch { runCatching { servicio.cerrarSesion(i.sesion) } }
        cargarEmpleados()
    }

    /** Comprueba la conexión cada [comprobarMs]: sin red, banda; revocado o sesión caducada, fuera. */
    private suspend fun vigilar(s: SesionDto) {
        while (true) {
            delay(comprobarMs)
            try {
                servicio.comprobar(s)
                _paso.value = PasoComandera.Inicio(s, conectado = true)
            } catch (e: ErrorComandera) {
                when (e.tipo) {
                    TipoErrorComandera.REVOCADO -> return volverAEmparejar(e.message.orEmpty(), olvidar = true)
                    TipoErrorComandera.SESION -> {
                        avisar(e.message.orEmpty())
                        return cargarEmpleados()
                    }
                    else -> _paso.value = PasoComandera.Inicio(s, conectado = false)
                }
            }
        }
    }

    private fun cargarEmpleados() {
        _paso.value = PasoComandera.Cargando
        relanzar {
            val lista = servicio.empleados()
            _paso.value = PasoComandera.QuienEres(lista.empleados, lista.porDefectoId.takeIf { id -> lista.empleados.any { it.id == id } })
        }
    }

    private fun volverAEmparejar(mensaje: String, olvidar: Boolean = false) {
        if (olvidar) servicio.olvidar()
        _paso.value = PasoComandera.Emparejar
        avisar(mensaje)
    }

    /**
     * Cancela lo que estuviera en marcha y lanza [bloque]. Los errores de red se
     * enseñan con su texto; revocado vuelve al QR.
     */
    private fun relanzar(alFallar: ((ErrorComandera) -> Unit)? = null, bloque: suspend () -> Unit) {
        trabajo?.cancel()
        trabajo = viewModelScope.launch {
            try {
                bloque()
            } catch (e: ErrorComandera) {
                when {
                    alFallar != null -> alFallar(e)
                    e.tipo == TipoErrorComandera.REVOCADO -> volverAEmparejar(e.message.orEmpty(), olvidar = true)
                    else -> {
                        // Sin conexión esperando la aceptación: se vuelve a escanear. Cargando se queda con «Reintentar».
                        if (_paso.value is PasoComandera.Esperando) _paso.value = PasoComandera.Emparejar
                        avisar(e.message.orEmpty())
                    }
                }
            }
        }
    }
}
```

`M/ui/comandera/ComanderaPantallas.kt`:

```kotlin
package es.laterraza.tpv.ui.comandera

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import es.laterraza.tpv.ui.core.MostrarMensaje

@Composable
fun ComanderaRaiz(vm: ComanderaViewModel) {
    val paso by vm.paso.collectAsStateWithLifecycle()
    val avisos = remember { SnackbarHostState() }
    MostrarMensaje(vm, avisos)
    Scaffold(snackbarHost = { SnackbarHost(avisos) }) { relleno ->
        Box(Modifier.padding(relleno).fillMaxSize().padding(16.dp)) {
            when (val p = paso) {
                PasoComandera.Cargando -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    OutlinedButton(onClick = vm::reintentar) { Text("Reintentar") }
                }
                PasoComandera.Emparejar -> Emparejar(vm)
                is PasoComandera.Esperando -> Centrado("Esperando a que el encargado acepte en la caja…")
                is PasoComandera.QuienEres -> QuienEres(p, vm)
                is PasoComandera.Inicio -> Inicio(p, vm)
            }
        }
    }
}

@Composable
private fun Centrado(texto: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Text(texto, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Emparejar(vm: ComanderaViewModel) {
    val contexto = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Este móvil todavía no está emparejado con la caja.", style = MaterialTheme.typography.titleMedium)
        Text("En la tablet: Gestión › Dispositivos › Emparejar comandera.", style = MaterialTheme.typography.bodyMedium)
        Button(
            onClick = {
                val opciones = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                GmsBarcodeScanning.getClient(contexto, opciones).startScan()
                    .addOnSuccessListener { vm.leido(it.rawValue) }
                    .addOnFailureListener { vm.falloEscaner() }
            },
            modifier = Modifier.fillMaxWidth().height(64.dp),
        ) { Text("Escanear el QR de la caja") }
    }
}

@Composable
private fun QuienEres(p: PasoComandera.QuienEres, vm: ComanderaViewModel) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("¿Quién eres?", style = MaterialTheme.typography.headlineSmall)
        LazyColumn(Modifier.weight(1f)) {
            items(p.empleados, key = { it.id }) { e ->
                Row(
                    Modifier.fillMaxWidth().clickable { vm.elegir(e.id) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = e.id == p.elegido, onClick = { vm.elegir(e.id) })
                    Text(e.nombre, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Text(
            "PIN: " + "•".repeat(p.pin.length),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        p.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val filas = listOf("123", "456", "789")
        filas.forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fila.forEach { c ->
                    OutlinedButton(onClick = { vm.teclear(c) }, modifier = Modifier.weight(1f).height(56.dp)) { Text(c.toString()) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::borrar, modifier = Modifier.weight(1f).height(56.dp)) { Text("Borrar") }
            OutlinedButton(onClick = { vm.teclear('0') }, modifier = Modifier.weight(1f).height(56.dp)) { Text("0") }
            Button(
                onClick = vm::entrar,
                enabled = p.elegido != null && p.pin.isNotEmpty() && !p.entrando,
                modifier = Modifier.weight(1f).height(56.dp),
            ) { Text("Entrar") }
        }
    }
}

@Composable
private fun Inicio(p: PasoComandera.Inicio, vm: ComanderaViewModel) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (!p.conectado) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text("Sin conexión con la caja", modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        Text("Hola, ${p.sesion.nombre}", style = MaterialTheme.typography.headlineSmall)
        Text(if (p.conectado) "Conectado a la caja" else "Reintentando…", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = vm::cerrarSesion, modifier = Modifier.height(56.dp)) { Text("Cerrar sesión") }
    }
}
```

- [ ] **Step 4: Ver que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.ui.comandera.*' -q`
Expected: PASS.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/ui/comandera $T/ui/comandera
git commit -m "Comandera: pantallas de emparejar, quién eres e inicio

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: El rol de la app (Core o Comandera)

**Files:**
- Create: `M/application/Rol.kt`
- Create: `M/data/sistema/AlmacenRol.kt`
- Create: `M/ui/rol/ElegirRolPantalla.kt`
- Modify: `M/data/db/PosDatabase.kt` (`NOMBRE_BASE` público)
- Modify: `M/LaTerrazaApp.kt` (se reescribe entero; abajo va completo)
- Modify: `M/ui/core/MainActivity.kt`
- Test: `T/application/RolTest.kt`, `T/data/AlmacenRolTest.kt`

**Interfaces:**
- Consumes: `ComanderaViewModel`, `ComanderaRaiz` (tarea 9); `ServicioComanderaLan`, `AlmacenComandera` (tarea 8); `CasosLan`, `moduloLan`, `ServidorLan` (tarea 6); `ServicioCore` (tarea 6); `CifradorKeystore` (existente).
- Produces:
  - `enum class Rol { CORE, COMANDERA }`, `fun rolInicial(guardado: Rol?, hayBase: Boolean): Rol?`
  - `class AlmacenRol(prefs: SharedPreferences)` con `leer(): Rol?`, `guardar(r: Rol)`, `PREFERENCIAS = "terraza_rol"`
  - `LaTerrazaApp.rol: StateFlow<Rol?>`, `LaTerrazaApp.elegirRol(r: Rol)`, `LaTerrazaApp.datosListos: Deferred<Unit>`
  - `PosDatabase.NOMBRE_BASE` (`const val`, público)

- [ ] **Step 1: Escribir los tests que fallan**

`T/application/RolTest.kt`:

```kotlin
package es.laterraza.tpv.application

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RolTest {

    @Test
    fun `una instalación con base es el Core sin preguntar`() {
        assertEquals(Rol.CORE, rolInicial(null, hayBase = true))
    }

    @Test
    fun `una instalación nueva pregunta`() {
        assertNull(rolInicial(null, hayBase = false))
    }

    @Test
    fun `lo elegido manda`() {
        assertEquals(Rol.COMANDERA, rolInicial(Rol.COMANDERA, hayBase = false))
        assertEquals(Rol.CORE, rolInicial(Rol.CORE, hayBase = false))
    }
}
```

`T/data/AlmacenRolTest.kt`:

```kotlin
package es.laterraza.tpv.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import es.laterraza.tpv.application.Rol
import es.laterraza.tpv.data.sistema.AlmacenRol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AlmacenRolTest {

    @Test
    fun `guarda y lee el rol`() {
        val prefs = ApplicationProvider.getApplicationContext<Application>().getSharedPreferences(AlmacenRol.PREFERENCIAS, Context.MODE_PRIVATE)
        val almacen = AlmacenRol(prefs)
        assertNull(almacen.leer())
        almacen.guardar(Rol.COMANDERA)
        assertEquals(Rol.COMANDERA, AlmacenRol(prefs).leer())
    }
}
```

- [ ] **Step 2: Ver que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.RolTest' --tests 'es.laterraza.tpv.data.AlmacenRolTest' -q`
Expected: FAIL al compilar: `Unresolved reference: Rol`, `rolInicial`, `AlmacenRol`.

- [ ] **Step 3: Implementar**

`M/application/Rol.kt`:

```kotlin
package es.laterraza.tpv.application

/** Una sola app con dos papeles (ADR 0002). Se elige una vez y no se cambia desde la app. */
enum class Rol { CORE, COMANDERA }

/** Una instalación que ya tiene base de datos es el Core: la tablet del bar nunca pregunta (spec §7.1). */
fun rolInicial(guardado: Rol?, hayBase: Boolean): Rol? = guardado ?: if (hayBase) Rol.CORE else null
```

`M/data/sistema/AlmacenRol.kt`:

```kotlin
package es.laterraza.tpv.data.sistema

import android.content.SharedPreferences
import es.laterraza.tpv.application.Rol

/** El rol elegido. No es secreto: preferencias en claro, con `commit()`. */
class AlmacenRol(private val prefs: SharedPreferences) {

    fun leer(): Rol? = prefs.getString(ROL, null)?.let { r -> Rol.entries.firstOrNull { it.name == r } }

    fun guardar(r: Rol) {
        check(prefs.edit().putString(ROL, r.name).commit()) { "No se pudo guardar el rol" }
    }

    companion object {
        const val PREFERENCIAS = "terraza_rol"
        private const val ROL = "rol"
    }
}
```

En `M/data/db/PosDatabase.kt`, `private const val NOMBRE_BASE = "terraza.db"` pasa a `const val NOMBRE_BASE = "terraza.db"`.

`M/LaTerrazaApp.kt` entero:

```kotlin
package es.laterraza.tpv

import android.app.Application
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import es.laterraza.tpv.application.Rol
import es.laterraza.tpv.application.impresion.ColaImpresion
import es.laterraza.tpv.application.rolInicial
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.lan.CasosLan
import es.laterraza.tpv.data.lan.ServidorLan
import es.laterraza.tpv.data.lan.moduloLan
import es.laterraza.tpv.data.seed.Inicializador
import es.laterraza.tpv.data.sistema.AlmacenRol
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@HiltAndroidApp
class LaTerrazaApp : Application() {

    /**
     * Con `Provider`, Hilt no crea el inicializador en `super.onCreate()`: crearlo
     * abre la base, que pide la clave al Keystore, y eso no debe pasar en el hilo
     * principal. Una comandera no lo pide nunca: no tiene base.
     */
    @Inject
    lateinit var inicializador: Provider<Inicializador>

    /** Con `Provider`, Hilt no construye la cola (ni abre la base) antes de que los datos estén listos. */
    @Inject
    lateinit var cola: Provider<ColaImpresion>

    /** Con `Provider`, el servidor (y su certificado, que usa el Keystore) se crea fuera del hilo principal. */
    @Inject
    lateinit var servidor: Provider<ServidorLan>

    @Inject
    lateinit var casosLan: Provider<CasosLan>

    /** Vive lo que vive el proceso: la Application no se destruye antes. */
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var almacenRol: AlmacenRol
    private val _rol = MutableStateFlow<Rol?>(null)

    /** null mientras no se haya elegido (instalación nueva, sin base). */
    val rol: StateFlow<Rol?> = _rol.asStateFlow()

    private val datos = CompletableDeferred<Unit>()

    /**
     * Serie, motivos, encargado y, en debug, la carta de ejemplo. Solo en el Core.
     * Al terminar, la base ya está abierta y el grafo se puede pedir desde el hilo
     * principal sin tocar el Keystore. Si falla, el error queda en el registro y en el `await`.
     */
    val datosListos: Deferred<Unit> get() = datos

    private val coreArrancado = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        almacenRol = AlmacenRol(getSharedPreferences(AlmacenRol.PREFERENCIAS, MODE_PRIVATE))
        val guardado = almacenRol.leer()
        val r = rolInicial(guardado, getDatabasePath(PosDatabase.NOMBRE_BASE).exists())
        if (r != null && guardado == null) almacenRol.guardar(r)
        _rol.value = r
        if (r == Rol.CORE) arrancarCore()
    }

    /** Desde la pantalla de la primera vez. El rol no se cambia después. */
    fun elegirRol(r: Rol) {
        if (_rol.value != null) return
        almacenRol.guardar(r)
        _rol.value = r
        if (r == Rol.CORE) arrancarCore()
    }

    private fun arrancarCore() {
        if (!coreArrancado.compareAndSet(false, true)) return
        alcance.launch {
            try {
                inicializador.get().asegurarDatos()
                datos.complete(Unit)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("LaTerrazaApp", "No se han podido preparar los datos", e)
                datos.completeExceptionally(e)
            }
        }
        // La cola y el servidor necesitan la base abierta. Si se paran, queda en el log: la caja sigue.
        alcance.launch {
            try {
                datos.await()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                return@launch // Ya está en el registro.
            }
            launch {
                try {
                    servidor.get().arrancar { moduloLan(casosLan.get()) }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e("ServidorLan", "No se ha podido arrancar el servidor de comanderas", e)
                }
            }
            launch {
                try {
                    cola.get().consultarEstados()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.w("ColaImpresion", "No se ha podido consultar el estado de las impresoras", e)
                }
            }
            while (isActive) {
                try {
                    cola.get().arrancar { e -> Log.w("ColaImpresion", "Error en la cola de impresión; se reintenta", e) }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e("LaTerrazaApp", "La cola de impresión se ha parado; se vuelve a arrancar", e)
                }
                delay(ESPERA_AVERIA_MS)
            }
        }
    }
}
```

`M/ui/rol/ElegirRolPantalla.kt`:

```kotlin
package es.laterraza.tpv.ui.rol

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.laterraza.tpv.application.Rol

/** La primera vez en una instalación nueva (spec §7.1). */
@Composable
fun ElegirRolPantalla(alElegir: (Rol) -> Unit) {
    var confirmarCore by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("¿Cómo se va a usar este dispositivo?", style = MaterialTheme.typography.headlineSmall)
        Button(onClick = { alElegir(Rol.COMANDERA) }, modifier = Modifier.fillMaxWidth().height(64.dp)) { Text("Comandera") }
        OutlinedButton(onClick = { confirmarCore = true }, modifier = Modifier.fillMaxWidth().height(64.dp)) { Text("Caja (Core)") }
    }
    if (confirmarCore) {
        AlertDialog(
            onDismissRequest = { confirmarCore = false },
            title = { Text("¿Usar este dispositivo como caja?") },
            text = { Text("En el bar solo hay una caja. Para cambiarlo después habría que borrar los datos de la app.") },
            confirmButton = { Button(onClick = { alElegir(Rol.CORE) }) { Text("Usar como caja") } },
            dismissButton = { TextButton(onClick = { confirmarCore = false }) { Text("Cancelar") } },
        )
    }
}
```

En `M/ui/core/MainActivity.kt`:
- Imports nuevos: `android.content.Context`, `android.os.Build`, `es.laterraza.tpv.application.Rol`, `es.laterraza.tpv.data.gestion.CifradorKeystore`, `es.laterraza.tpv.data.lan.cliente.AlmacenComandera`, `es.laterraza.tpv.data.lan.cliente.ServicioComanderaLan`, `es.laterraza.tpv.ui.comandera.ComanderaRaiz`, `es.laterraza.tpv.ui.comandera.ComanderaViewModel`, `es.laterraza.tpv.ui.rol.ElegirRolPantalla`.
- Dentro de `setContent { TemaTerraza { … } }`, el bloque desde `val arranque by produceState…` hasta el cierre del `Box(Modifier.fillMaxSize().imePadding()) { … }` se sustituye por:

```kotlin
                val app = application as LaTerrazaApp
                val rol by app.rol.collectAsStateWithLifecycle()
                // Con edge-to-edge, adjustResize ya no encoge la ventana: el teclado taparía
                // los campos. Se encoge aquí, para toda la app; los Scaffold de dentro ven el
                // teclado como consumido y no suman otra vez la barra de navegación.
                Box(Modifier.fillMaxSize().imePadding()) {
                    when (rol) {
                        null -> ElegirRolPantalla(app::elegirRol)
                        Rol.CORE -> ArranqueCore(app)
                        Rol.COMANDERA -> Comandera()
                    }
                }
```

- Y se añaden estas dos funciones a la clase (el cuerpo de `ArranqueCore` es el bloque que había antes, sin cambios):

```kotlin
    @Composable
    private fun ArranqueCore(app: LaTerrazaApp) {
        val arranque by produceState<Arranque>(Arranque.Esperando) {
            value = try {
                app.datosListos.await()
                Arranque.Listo(
                    EntryPointAccessors.fromApplication(applicationContext, DependenciasCore::class.java).casos(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Arranque.Fallo(e.message ?: e.javaClass.simpleName)
            }
        }
        when (val a = arranque) {
            Arranque.Esperando -> Cargando()
            is Arranque.Fallo -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "No se ha podido arrancar. ${a.motivo}",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            is Arranque.Listo -> Core(a.casos)
        }
    }

    /** La comandera no abre la base ni usa el grafo del Core: su ViewModel se arma aquí. */
    @Composable
    private fun Comandera() {
        val vm = remember {
            vistaModelo {
                val prefs = applicationContext.getSharedPreferences(AlmacenComandera.PREFERENCIAS, Context.MODE_PRIVATE)
                ComanderaViewModel(ServicioComanderaLan(AlmacenComandera(prefs, CifradorKeystore())), "${Build.MANUFACTURER} ${Build.MODEL}")
            }
        }
        ComanderaRaiz(vm)
    }
```

(Si `collectAsStateWithLifecycle`, `remember` o `produceState` no estaban importados, impórtalos.)

- [ ] **Step 4: Ver que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests 'es.laterraza.tpv.application.RolTest' --tests 'es.laterraza.tpv.data.AlmacenRolTest' -q`
Expected: PASS.

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q` y `./gradlew :app:assembleRelease -q`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add $M/application/Rol.kt $M/data/sistema/AlmacenRol.kt $M/ui/rol $M/data/db/PosDatabase.kt $M/LaTerrazaApp.kt $M/ui/core/MainActivity.kt $T/application/RolTest.kt $T/data/AlmacenRolTest.kt
git commit -m "Comanderas: la app arranca como caja o como comandera

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 11: Documentación, batería y pruebas en el bar

**Files:**
- Modify: `docs/api.md`, `docs/modelo-datos.md`, `docs/runbook.md`

**Interfaces:**
- Consumes: todo lo anterior.
- Produces: nada de código.

- [ ] **Step 1: Documentación**

`docs/api.md`, sección «API local (Core ↔ comanderas)»:
- En «Descubrimiento y transporte», añade al principio: `Puerto **8443**, solo HTTPS. En la entrega 1 la comandera usa la IP que viene en el QR; el NSD llega en la entrega 4.`
- Sustituye el bloque de «Emparejamiento» por los 6 pasos de la spec §5.2 y la tabla de rutas de la spec §6.4.
- Añade un apartado «Errores» con la forma `{ "error": "...", "mensaje": "..." }` y esta tabla:

```markdown
| HTTP | `error` | Cuándo |
|---|---|---|
| 400 | `peticion`, `datos` | JSON mal formado o datos no válidos |
| 401 | `revocado` | Sin token, token desconocido o dispositivo revocado |
| 401 | `sesion` | Sesión de empleado caducada, cerrada o de otro dispositivo |
| 403 | `pin` | PIN incorrecto |
| 404 | `no_encontrado` | Empleado o solicitud que no existe |
| 409 | `conflicto` | Otro error de negocio |
| 410 | `caducado` | Código del QR caducado o ya usado |
| 423 | `bloqueado` | Demasiados intentos de PIN |
| 500 | `interno` | Fallo inesperado en el Core |
```

`docs/modelo-datos.md`: añade la tabla `devices` (columnas de la spec §5.1, índice único en `token_hash`, versión 8) y, en `employees`, que `pin_hash` guarda `pbkdf2$<iteraciones>$<sal>$<hash>` desde la fase 3.

`docs/runbook.md`, nueva sección «Comanderas»:
- **Reservar la IP de la tablet en el router** (opción de DHCP del router): si la IP cambia, las comanderas de la entrega 1 tienen que emparejarse otra vez.
- **Reinstalar el Core** cambia su certificado: hay que revocar y volver a emparejar todas las comanderas.
- **Móvil perdido:** Gestión › Dispositivos › Revocar.
- **El escáner de QR** de Google se descarga la primera vez que se usa en cada móvil: ese móvil necesita internet una vez.

- [ ] **Step 2: Batería**

Run: `./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug -q` y `./gradlew :app:assembleRelease -q`
Expected: PASS. Totales:

```bash
for v in Debug Release; do awk -F'"' -v v=$v '/<testsuite /{for(i=1;i<NF;i++){if($i~/ tests=$/) s+=$(i+1); if($i~/ failures=$/) f+=$(i+1)}} END{print v, s, "fallos", f}' app/build/test-results/test${v}UnitTest/*.xml; done
```

Expected: más de 783 en debug y de 769 en release, 0 fallos.

- [ ] **Step 3: Commit de la documentación**

```bash
git add docs/api.md docs/modelo-datos.md docs/runbook.md
git commit -m "Docs: API local, tabla devices y runbook de comanderas

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 4: Pruebas en el bar (las lanza el controlador por adb; el usuario revisa)**

Cada dispositivo se elige por su modelo; nunca se muestra un número de serie. Sigue la spec §9.2:
1. Instalar la debug en la tablet: arranca como Core sin preguntar, sale la notificación «Atendiendo comanderas» y `curl -sk https://127.0.0.1:18443/lan/v1/ping` (con `adb forward`) da `{"ok":true}`.
2. Gestión › Personal: alta de un camarero de prueba con PIN «1234».
3. Instalar la debug en el móvil: pregunta el rol; elegir «Comandera».
4. Gestión › Dispositivos › Emparejar comandera: QR; escanearlo con el móvil; «Aceptar» en la tablet.
5. En el móvil: elegir al camarero, PIN «1234» → «Hola, …». Probar 5 PIN malos → «Demasiados intentos. Espera 1 min».
6. Apagar el Wi-Fi del móvil: a los 30 s, banda «Sin conexión con la caja»; al volver, desaparece.
7. Revocar en la tablet: en ≤30 s el móvil vuelve a Emparejar con «Este móvil se ha dado de baja: hay que emparejarlo otra vez».
8. La release de la tablet: solo si el usuario lo confirma, instalar encima; debe seguir siendo Core sin preguntar y conservar sus datos.

- [ ] **Step 5: Planificación**

Solo cuando el usuario confirme las pruebas: en `docs/planificacion.md`, en la sección de la fase 3, apunta la entrega 1 como hecha (la fila de la fase sigue «Pendiente» hasta la entrega 4) y haz el commit «Planificación: fase 3, entrega 1 hecha» con el pie Co-Authored-By.

---

## Fuera de esta entrega

Sala y Cuenta en el móvil, órdenes de comanda, eventos en vivo, NSD, permisos finos por rol, turnos y arqueo (entregas 2 a 4 y fase 4). En el Registro, las acciones hechas desde una comandera aparecerán con el id del empleado en vez de su nombre hasta que la entrega 2 traiga los nombres al Registro.
