package es.laterraza.tpv.data.tarjeta

import es.laterraza.tpv.application.tarjeta.COBRO_NO_ENVIADO
import es.laterraza.tpv.application.tarjeta.ChargeRequest
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.ProviderRef
import es.laterraza.tpv.application.tarjeta.PruebaConexion
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.header
import io.ktor.server.request.receiveText
import io.ktor.server.request.uri
import io.ktor.server.response.respondText
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val ID = "2dd2b804-5226-4df3-b357-0f65134ef419"
private const val CLAVE = "clave-inventada-123"
private const val TARJETA = "4548810000000003"

/** El adaptador contra un datáfono guionizado, con las rutas de la InStore Payment REST API 1.9.4. */
class ComerciaRestAdapterTest {

    private val ref = ProviderRef(ID)
    private val peticion = ChargeRequest("ref-cliente-1", Cents(1250), "Bar Ejemplo")

    private class Contestacion(val cuerpo: String, val estado: Int = 200, val esperaMs: Long = 0)

    private class Llamada(val ruta: String, val clave: String?, val cuerpo: String)

    private val llamadas = CopyOnWriteArrayList<Llamada>()

    private fun conDatafono(
        vararg rutas: Pair<String, Contestacion>,
        app: String = "comercia",
        esperaCobroMs: Long = 2_000,
        bloque: suspend (ComerciaRestAdapter) -> Unit,
    ) = testApplication {
        val guion = mapOf("createTransaction" to Contestacion("""{"transactionId":"$ID"}""")) + rutas
        application {
            routing {
                route("/v1/{op}") {
                    handle {
                        val op = call.parameters["op"]!!
                        llamadas += Llamada(op, call.request.header("x-apikey"), call.receiveText())
                        val c = guion[op] ?: Contestacion("", 404)
                        delay(c.esperaMs)
                        call.respondText(c.cuerpo, ContentType.Application.Json, HttpStatusCode.fromValue(c.estado))
                    }
                }
            }
        }
        bloque(ComerciaRestAdapter(client, "http://localhost", CLAVE, app, esperaCobroMs, timeoutPeticionMs = 1_000))
    }

    private fun resultado(
        result: Int,
        status: Int,
        importe: String = "1250.0",
        numero: String? = "26228",
        id: String = ID,
        extra: String = "",
    ) = Contestacion(
        """{"transactionId":"$id","transactionType":"SALE","amount":$importe,"currencyCode":"EUR","result":$result,"status":$status""" +
            (numero?.let { ""","transactionNumber":"$it"""" } ?: "") + extra +
            ""","additionalData":{"transactionData":{"card":"$TARJETA"}}}""",
    )

    private fun error(codigo: Int, estado: Int = 400) = Contestacion("""{"errCode":$codigo,"errDescription":"x $TARJETA"}""", estado)

    private suspend fun ComerciaRestAdapter.cobrar(refs: MutableList<ProviderRef> = mutableListOf()) = charge(peticion) { refs += it }

    @Test
    fun `aprobado con su numero y su importe`() = conDatafono("payment" to resultado(100, -1001)) {
        assertEquals(ChargeResult.Approved(ref, "26228", Cents(1250)), it.cobrar())
        assertEquals(ProveedorTarjeta.COMERCIA, it.proveedor)
    }

    @Test
    fun `el numero de operacion tambien vale sin comillas`() = conDatafono(
        "payment" to Contestacion("""{"transactionId":"$ID","amount":1250,"result":100,"status":-1001,"transactionNumber":26228}"""),
    ) { assertEquals(ChargeResult.Approved(ref, "26228", Cents(1250)), it.cobrar()) }

    @Test
    fun `aprobado sin numero queda desconocido`() =
        conDatafono("payment" to resultado(100, -1001, numero = null)) { assertEquals(ChargeResult.Unknown(ref), it.cobrar()) }

    @Test
    fun `aprobado con otro importe queda desconocido`() =
        conDatafono("payment" to resultado(100, -1001, importe = "1251")) { assertEquals(ChargeResult.Unknown(ref), it.cobrar()) }

    @Test
    fun `aprobado de otra transaccion queda desconocido`() =
        conDatafono("payment" to resultado(100, -1001, id = "otra")) { assertEquals(ChargeResult.Unknown(ref), it.cobrar()) }

    @Test
    fun `un aprobado de mentira no vale para un cobro de verdad`() =
        conDatafono("payment" to resultado(100, -1001, extra = ""","paymentApp":"dummy"""")) { assertEquals(ChargeResult.Unknown(ref), it.cobrar()) }

    @Test
    fun `cancelado en el datafono o por tiempo`() {
        for (s in listOf(-1020, -1021)) {
            conDatafono("payment" to resultado(101, s)) { assertEquals("$s", ChargeResult.Cancelled(ref), it.cobrar()) }
        }
    }

    @Test
    fun `lo que no aclara si se cobro queda desconocido`() {
        val dudosos = listOf(
            resultado(101, -1), resultado(101, -1022), resultado(101, -1023), resultado(101, -1024),
            resultado(101, -1036), resultado(101, -1038),
            resultado(0, -1), Contestacion("no es json"), Contestacion("{}"), Contestacion("", 500), Contestacion("", 401), Contestacion("", 404),
            error(-5), error(-9), error(-10), error(-11), error(-13), error(-14), error(-15), error(-99), error(-4, estado = 500),
        )
        for (c in dudosos) conDatafono("payment" to c) { assertEquals(c.cuerpo, ChargeResult.Unknown(ref), it.cobrar()) }
    }

    @Test
    fun `denegado dice el motivo en español y sin datos de tarjeta`() {
        for (s in listOf(-1010, -1011, -1030, -1031, -1032, -1033, -1034, -1035, -1037, -1039)) {
            conDatafono("payment" to resultado(101, s)) {
                val r = it.cobrar() as ChargeResult.Declined
                assertEquals(ref, r.ref)
                assertTrue("$s: ${r.motivo}", !r.motivo.isNullOrBlank() && TARJETA !in r.motivo!!)
            }
        }
    }

    @Test
    fun `un error antes de empezar es denegado`() {
        for (c in listOf(-1, -2, -3, -4, -6, -7, -8, -12)) {
            conDatafono("payment" to error(c)) {
                val r = it.cobrar()
                assertTrue("$c: $r", r is ChargeResult.Declined)
                assertFalse(r.toString().contains(TARJETA))
            }
        }
    }

    @Test
    fun `si no se crea la transaccion no se cobra nada`() {
        for (c in listOf(error(-4), Contestacion("", 500), Contestacion("{}"), Contestacion("""{"transactionId":""}"""), Contestacion("", 200, esperaMs = 1_500))) {
            llamadas.clear()
            conDatafono("createTransaction" to c) {
                val refs = mutableListOf<ProviderRef>()
                val r = it.cobrar(refs)
                assertTrue("$r", r is ChargeResult.Declined && r.ref == null)
                assertTrue(refs.isEmpty())
            }
            assertEquals(listOf("createTransaction"), llamadas.map { it.ruta })
        }
    }

    @Test
    fun `la referencia se guarda antes de cobrar y no se mandan mas datos que el importe`() = conDatafono("payment" to resultado(100, -1001)) { a ->
        var antes = emptyList<String>()
        a.charge(peticion) { antes = llamadas.map { l -> l.ruta } }
        assertEquals(listOf("createTransaction"), antes)
        val pago = llamadas.single { it.ruta == "payment" }
        assertEquals(CLAVE, pago.clave)
        val cuerpo = Json.parseToJsonElement(pago.cuerpo).jsonObject
        assertEquals(
            Json.parseToJsonElement(
                """{"transactionId":"$ID","paymentApp":"comercia","amount":1250,"currencyCode":"EUR","otherData":{"printReceipt":0}}""",
            ),
            cuerpo as JsonObject,
        )
    }

    @Test
    fun `si no se puede guardar la referencia no se cobra`() = conDatafono("payment" to resultado(100, -1001)) { a ->
        val r = a.charge(peticion) { error("sin sitio") }
        assertTrue("$r", r is ChargeResult.Declined)
        assertTrue(llamadas.none { it.ruta == "payment" })
    }

    @Test
    fun `si se acaba la espera pide cancelar y queda desconocido`() = conDatafono(
        "payment" to Contestacion("", esperaMs = 5_000),
        "cancelTransaction" to Contestacion("""{"result":1}"""),
        esperaCobroMs = 200,
    ) {
        assertEquals(ChargeResult.Unknown(ref), it.cobrar())
        assertEquals("cancelTransaction", llamadas.last().ruta)
    }

    @Test
    fun `consultar aplica la misma tabla y nunca da por no cobrado lo que no encuentra`() {
        conDatafono("getTransaction" to resultado(100, -1001)) {
            assertEquals(ChargeResult.Approved(ref, "26228", Cents(1250)), it.queryStatus("x", ref))
            assertEquals("""{"transactionId":"$ID"}""", llamadas.single().cuerpo)
        }
        conDatafono("getTransaction" to resultado(101, -1010)) { assertTrue(it.queryStatus("x", ref) is ChargeResult.Declined) }
        conDatafono("getTransaction" to resultado(101, -1020)) { assertEquals(ChargeResult.Cancelled(ref), it.queryStatus("x", ref)) }
        val dudosos = listOf(
            Contestacion("", 404), resultado(101, -1036), resultado(101, -1037), resultado(101, -1039), resultado(101, -1010, id = "otra"),
            error(-4), error(-7), error(-12), resultado(100, -1001, numero = null),
        )
        for (c in dudosos) conDatafono("getTransaction" to c) { assertEquals(c.cuerpo, ChargeResult.Unknown(ref), it.queryStatus("x", ref)) }
    }

    @Test
    fun `una tarjeta leída o un aprobado a medias no es un cobro`() {
        val dudosos = listOf(
            resultado(100, -1003), resultado(100, -1010), resultado(100, -1),
            Contestacion("""{"amount":1250,"result":100,"status":-1001,"transactionNumber":"1"}"""),
            Contestacion("""{"transactionId":"$ID","transactionType":"REFUND","amount":1250,"result":100,"status":-1001,"transactionNumber":"1"}"""),
        )
        for (c in dudosos) {
            conDatafono("payment" to c) { assertEquals(c.cuerpo, ChargeResult.Unknown(ref), it.cobrar()) }
            conDatafono("getTransaction" to c) { assertEquals(c.cuerpo, ChargeResult.Unknown(ref), it.queryStatus("x", ref)) }
        }
    }

    @Test
    fun `cancelar un cobro viejo no para el que está ahora en el datáfono`() = conDatafono(
        "payment" to resultado(100, -1001), "cancelTransaction" to Contestacion("""{"result":1}"""),
    ) {
        it.cobrar()
        assertFalse(it.cancel(ProviderRef("de-otra-cuenta")))
        assertTrue(llamadas.none { l -> l.ruta == "cancelTransaction" })
        assertTrue(it.cancel(ref))
    }

    @Test
    fun `lo que no llegó a pedir la tarjeta no se llama denegada`() {
        for (c in listOf(error(-4), error(-12), resultado(101, -1039))) {
            conDatafono("payment" to c) { assertTrue((it.cobrar() as ChargeResult.Declined).motivo!!.startsWith(COBRO_NO_ENVIADO)) }
        }
        conDatafono("createTransaction" to Contestacion("", 500)) { assertTrue((it.cobrar() as ChargeResult.Declined).motivo!!.startsWith(COBRO_NO_ENVIADO)) }
        conDatafono("payment" to resultado(101, -1010)) { assertFalse((it.cobrar() as ChargeResult.Declined).motivo!!.startsWith(COBRO_NO_ENVIADO)) }
    }

    @Test
    fun `sin referencia no pregunta`() = conDatafono {
        assertEquals(ChargeResult.Unknown(null), it.queryStatus("x", null))
        assertTrue(llamadas.isEmpty())
    }

    @Test
    fun `cancelar solo es cierto con el resultado 1`() {
        conDatafono("cancelTransaction" to Contestacion("""{"result":1}""")) { assertTrue(it.cancel(ref)) }
        for (n in 2..5) conDatafono("cancelTransaction" to Contestacion("""{"result":$n}""")) { assertFalse(it.cancel(ref)) }
        conDatafono("cancelTransaction" to error(-15)) { assertFalse(it.cancel(ref)) }
        conDatafono("cancelTransaction" to Contestacion("""{"result":1}""", 500)) { assertFalse(it.cancel(ref)) }
    }

    @Test
    fun `la prueba de conexion distingue la clave mala de lo que no es un datafono`() {
        conDatafono("getVersion" to Contestacion("""{"api-version":"1.9.4"}""")) { assertEquals(PruebaConexion.Ok("1.9.4"), it.version()) }
        conDatafono("getVersion" to error(-4)) { assertEquals(PruebaConexion.ClaveMala, it.version()) }
        conDatafono("getVersion" to Contestacion("", 401)) { assertEquals(PruebaConexion.ClaveMala, it.version()) }
        conDatafono("getVersion" to Contestacion("<html>", 200)) { assertEquals(PruebaConexion.NoEsUnDatafono, it.version()) }
        conDatafono { assertEquals(PruebaConexion.NoEsUnDatafono, it.version()) }
        conDatafono("getVersion" to Contestacion("", esperaMs = 1_500)) { assertEquals(PruebaConexion.SinRespuesta, it.version()) }
    }

    @Test
    fun `el modelo sin el numero de serie`() {
        conDatafono("getDeviceConfig" to Contestacion("""{"deviceConfig":{"model":"DX4000","serialNo":"S1"}}""")) { assertEquals("DX4000", it.modelo()) }
        conDatafono { assertEquals(null, it.modelo()) }
    }

    @Test
    fun `no enseña la clave`() = conDatafono { assertFalse(it.toString().contains(CLAVE)) }
}
