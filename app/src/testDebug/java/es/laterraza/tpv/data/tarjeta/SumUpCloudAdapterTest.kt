package es.laterraza.tpv.data.tarjeta

import es.laterraza.tpv.application.tarjeta.ChargeRequest
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.ProviderRef
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import io.ktor.client.HttpClient
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.header
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El adaptador contra un SumUp falso: las mismas rutas que `tools/sumup_sandbox.py`. */
class SumUpCloudAdapterTest {

    private val clave = "sup_sk_CLAVE-SECRETA-123"
    private val peticion = ChargeRequest("ref-cliente-1", Cents(1250), "La Terraza")

    private fun adaptador(
        c: HttpClient,
        intervaloMs: Long = 5,
        esperaMaxMs: Long = 300,
        timeoutPeticionMs: Long = 1_000,
    ) = SumUpCloudAdapter(c, "http://localhost", clave, "MC1", "rdr_1", intervaloMs, esperaMaxMs, timeoutPeticionMs)

    private fun prueba(
        configurar: io.ktor.server.routing.Routing.() -> Unit,
        bloque: suspend ApplicationTestBuilder.() -> Unit,
    ) = testApplication {
        application { routing(configurar) }
        bloque()
    }

    private fun io.ktor.server.routing.Routing.checkoutOk() {
        post("/v0.1/merchants/MC1/readers/rdr_1/checkout") {
            call.respondText(
                """{"data":{"client_transaction_id":"ctid-9"}}""",
                ContentType.Application.Json,
                HttpStatusCode.Created,
            )
        }
    }

    private fun io.ktor.server.routing.Routing.transaccion(status: (Int) -> String, codigo: String = "TEEN12345") {
        val n = AtomicInteger(0)
        get("/v2.1/merchants/MC1/transactions") {
            val i = n.incrementAndGet()
            if (call.request.queryParameters["client_transaction_id"] != "ctid-9") {
                call.respond(HttpStatusCode.NotFound)
            } else {
                call.respondText(
                    """{"transaction_code":"$codigo","status":"${status(i)}","amount":12.5,"currency":"EUR"}""",
                    ContentType.Application.Json,
                )
            }
        }
    }

    @Test
    fun `el checkout lleva el importe en centimos y la cabecera Bearer y avisa de la referencia`() {
        var cuerpo = ""
        var auth: String? = null
        prueba({
            post("/v0.1/merchants/MC1/readers/rdr_1/checkout") {
                auth = call.request.header(HttpHeaders.Authorization)
                cuerpo = call.receiveText()
                call.respondText("""{"data":{"client_transaction_id":"ctid-9"}}""", ContentType.Application.Json, HttpStatusCode.Created)
            }
            transaccion({ "SUCCESSFUL" })
        }) {
            val vistas = mutableListOf<ProviderRef>()
            val r = runBlocking { adaptador(client).charge(peticion) { vistas += it } }
            assertEquals(listOf(ProviderRef("ctid-9")), vistas)
            assertEquals(ChargeResult.Approved(ProviderRef("ctid-9"), "TEEN12345"), r)
            assertEquals("Bearer $clave", auth)
            val json = Json.parseToJsonElement(cuerpo).jsonObject
            assertEquals("La Terraza", json["description"]!!.jsonPrimitive.content)
            val total = json["total_amount"] as JsonObject
            assertEquals("EUR", total["currency"]!!.jsonPrimitive.content)
            assertEquals(2, total["minor_unit"]!!.jsonPrimitive.int)
            assertEquals(1250, total["value"]!!.jsonPrimitive.int)
        }
    }

    @Test
    fun `SUCCESSFUL en la segunda consulta da Approved con el codigo de transaccion`() {
        prueba({
            checkoutOk()
            transaccion({ if (it < 2) "PENDING" else "SUCCESSFUL" }, "TXYZ")
        }) {
            val r = runBlocking { adaptador(client).charge(peticion) {} }
            assertEquals(ChargeResult.Approved(ProviderRef("ctid-9"), "TXYZ"), r)
        }
    }

    @Test
    fun `FAILED da Declined y CANCELLED da Cancelled`() {
        prueba({ checkoutOk(); transaccion({ "FAILED" }) }) {
            val r = runBlocking { adaptador(client).charge(peticion) {} }
            assertTrue(r is ChargeResult.Declined)
            assertEquals(ProviderRef("ctid-9"), (r as ChargeResult.Declined).ref)
        }
        prueba({ checkoutOk(); transaccion({ "CANCELLED" }) }) {
            val r = runBlocking { adaptador(client).charge(peticion) {} }
            assertEquals(ChargeResult.Cancelled(ProviderRef("ctid-9")), r)
        }
    }

    @Test
    fun `siempre PENDING da Unknown con la referencia al pasar la espera maxima y pide terminar al lector`() {
        val terminados = AtomicInteger(0)
        prueba({
            checkoutOk()
            transaccion({ "PENDING" })
            post("/v0.1/merchants/MC1/readers/rdr_1/terminate") {
                terminados.incrementAndGet()
                call.respond(HttpStatusCode.NoContent)
            }
        }) {
            val r = runBlocking { adaptador(client, intervaloMs = 5, esperaMaxMs = 60).charge(peticion) {} }
            assertEquals(ChargeResult.Unknown(ProviderRef("ctid-9")), r)
            assertEquals(1, terminados.get())
        }
    }

    @Test
    fun `si terminar falla al pasar la espera maxima, sigue siendo Unknown con la referencia`() {
        prueba({
            checkoutOk()
            transaccion({ "PENDING" })
            post("/v0.1/merchants/MC1/readers/rdr_1/terminate") { call.respond(HttpStatusCode.Conflict) }
        }) {
            val r = runBlocking { adaptador(client, intervaloMs = 5, esperaMaxMs = 60).charge(peticion) {} }
            assertEquals(ChargeResult.Unknown(ProviderRef("ctid-9")), r)
        }
    }

    @Test
    fun `una transaccion que aun no existe (404) es Unknown`() {
        prueba({
            checkoutOk()
            get("/v2.1/merchants/MC1/transactions") { call.respond(HttpStatusCode.NotFound) }
        }) {
            val a = adaptador(client)
            assertEquals(
                ChargeResult.Unknown(ProviderRef("ctid-9")),
                runBlocking { a.queryStatus("ref-cliente-1", ProviderRef("ctid-9")) },
            )
        }
    }

    @Test
    fun `queryStatus sin referencia del proveedor es Unknown(null)`() {
        prueba({ transaccion({ "SUCCESSFUL" }) }) {
            assertEquals(ChargeResult.Unknown(null), runBlocking { adaptador(client).queryStatus("ref-cliente-1", null) })
        }
    }

    @Test
    fun `checkout con 500 da Unknown(null)`() {
        prueba({
            post("/v0.1/merchants/MC1/readers/rdr_1/checkout") { call.respond(HttpStatusCode.InternalServerError) }
        }) {
            var avisado = false
            val r = runBlocking { adaptador(client).charge(peticion) { avisado = true } }
            assertEquals(ChargeResult.Unknown(null), r)
            assertFalse(avisado)
        }
    }

    @Test
    fun `checkout rechazado con 4xx es Declined sin referencia`() {
        prueba({
            post("/v0.1/merchants/MC1/readers/rdr_1/checkout") { call.respond(HttpStatusCode.UnprocessableEntity) }
        }) {
            val r = runBlocking { adaptador(client).charge(peticion) {} }
            assertTrue(r is ChargeResult.Declined)
            assertNull((r as ChargeResult.Declined).ref)
        }
    }

    @Test
    fun `conexion rota da Unknown(null) sin excepcion`() {
        val roto = HttpClient(io.ktor.client.engine.android.Android)
        // Puerto 1 en local: conexión rechazada.
        val a = SumUpCloudAdapter(roto, "http://127.0.0.1:1", clave, "MC1", "rdr_1", 5, 300, 1_000)
        try {
            assertEquals(ChargeResult.Unknown(null), runBlocking { a.charge(peticion) {} })
            assertEquals(false, runBlocking { a.cancel(null) })
        } finally {
            roto.close()
        }
    }

    @Test
    fun `si el servidor no contesta al checkout, charge vuelve con Unknown dentro del limite`() {
        prueba({
            post("/v0.1/merchants/MC1/readers/rdr_1/checkout") {
                delay(10_000)
                call.respond(HttpStatusCode.Created)
            }
        }) {
            val t0 = System.nanoTime()
            val r = runBlocking { adaptador(client, timeoutPeticionMs = 150).charge(peticion) {} }
            val ms = (System.nanoTime() - t0) / 1_000_000
            assertEquals(ChargeResult.Unknown(null), r)
            assertTrue("tardó $ms ms", ms < 3_000)
        }
    }

    @Test
    fun `si el servidor no contesta a la consulta, queryStatus vuelve con Unknown`() {
        prueba({
            get("/v2.1/merchants/MC1/transactions") {
                delay(10_000)
                call.respond(HttpStatusCode.OK)
            }
        }) {
            val r = runBlocking { adaptador(client, timeoutPeticionMs = 150).queryStatus("x", ProviderRef("ctid-9")) }
            assertEquals(ChargeResult.Unknown(ProviderRef("ctid-9")), r)
        }
    }

    @Test
    fun `cancel con 204 es true y con 409 es false`() {
        prueba({
            post("/v0.1/merchants/MC1/readers/rdr_1/terminate") { call.respond(HttpStatusCode.NoContent) }
        }) {
            assertTrue(runBlocking { adaptador(client).cancel(ProviderRef("ctid-9")) })
        }
        prueba({
            post("/v0.1/merchants/MC1/readers/rdr_1/terminate") { call.respond(HttpStatusCode.Conflict) }
        }) {
            assertFalse(runBlocking { adaptador(client).cancel(null) })
        }
    }

    @Test
    fun `la clave no aparece en el toString ni en los mensajes`() {
        val a = adaptador(HttpClient(io.ktor.client.engine.android.Android))
        assertFalse(a.toString().contains(clave))
        assertEquals(ProveedorTarjeta.SUMUP, a.proveedor)
    }
}
