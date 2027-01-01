package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.cuenta.LineaBorrador
import es.laterraza.tpv.application.pantalla.cartaVigente
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.NotaRapida
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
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
    fun `un motivo de anulación va y vuelve por la red con todos sus campos`() {
        Ejemplos.MOTIVOS.forEach { m ->
            val texto = JSON_LAN.encodeToString(MotivoDto.serializer(), m.aDto())
            assertEquals(m, JSON_LAN.decodeFromString(MotivoDto.serializer(), texto).aDominio())
        }
    }

    @Test
    fun `un gastado que esta versión no conoce no rompe el mapeo`() {
        val m = Ejemplos.ROTURA.aDto().copy(gastado = "NUEVO")
        assertEquals(es.laterraza.tpv.domain.cuenta.Gastado.SEGUN_ESTADO, m.aDominio().gastado)
    }

    @Test
    fun `una sala antigua sin motivos se lee con la lista vacía`() {
        val sala = JSON_LAN.decodeFromString(SalaDto.serializer(), """{"zonas":[],"mesas":[],"abiertas":[],"pases":[]}""")
        assertTrue(sala.motivos.isEmpty())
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
        val v = cartaVigente(carta, sinCocina, e.catalogo.puestos(), setOf(Ejemplos.CANA.id), emptySet(), puedeMarcar = true)
        val vuelta = JSON_LAN.decodeFromString(CartaVigenteDto.serializer(), JSON_LAN.encodeToString(CartaVigenteDto.serializer(), v.aDto())).aDominio()
        assertEquals(v.carta, vuelta.carta)
        // El coste no viaja al móvil: se compara la carta completa sin él.
        val sinCoste = v.completa.copy(productos = v.completa.productos.map { p -> p.copy(formatos = p.formatos.map { it.copy(coste = null) }) })
        assertEquals(sinCoste, vuelta.completa)
        assertEquals(v.agotados, vuelta.agotados)
        assertEquals(v.cabecera, vuelta.cabecera)
        assertFalse("en el móvil no se marcan agotados", vuelta.puedeMarcarAgotado)
    }

    @Test
    fun `una línea del borrador del móvil llega a la caja como línea de dominio`() {
        val dto = LineaBorradorDto("l-1", "p", "f", 3, "poco hecho")
        assertEquals(LineaBorrador("l-1", "p", "f", 3, "poco hecho"), dto.aDominio())
    }

    @Test
    fun `los errores sin cuenta ni línea no cambian de forma`() {
        assertEquals("""{"error":"pin","mensaje":"PIN incorrecto"}""", JSON_LAN.encodeToString(ErrorDto.serializer(), ErrorDto("pin", "PIN incorrecto")))
        assertTrue(JSON_LAN.encodeToString(ErrorDto.serializer(), ErrorDto("mesa_ocupada", "x", cuentaId = "c-1")).contains("\"cuentaId\":\"c-1\""))
    }

    @Test
    fun `lo ofrecido hoy llega al móvil en su familia calculada, sin campos nuevos y con sus notas`() {
        val rabo = Ejemplos.SECRETO.copy(id = "rabo", nombre = "Rabo de toro", fueraDeCarta = true)
        val sinOfrecer = Ejemplos.SECRETO.copy(id = "cola", nombre = "Cola de toro", fueraDeCarta = true)
        val carta = Carta(
            familias = listOf(Familia("fam-bebidas", "Bebidas", 1), Familia("fam-carnes", "Carnes", 2)),
            productos = listOf(Ejemplos.CANA, Ejemplos.SECRETO, rabo, sinOfrecer),
            notas = listOf(
                NotaRapida("n-1", null, "Para llevar", 1), NotaRapida("n-2", "fam-carnes", "Poco hecho", 2), NotaRapida("n-3", "fam-bebidas", "Sin hielo", 3),
            ),
        )
        val v = cartaVigente(carta, Franja.FUERA_DE_SERVICIO.copy(conCocina = true), Ejemplos.PUESTOS, setOf(rabo.id), setOf(rabo.id), puedeMarcar = false)
        val texto = JSON_LAN.encodeToString(CartaVigenteDto.serializer(), v.aDtoEstable())
        val json = Json.parseToJsonElement(texto).jsonObject
        assertEquals(setOf("familias", "productos", "notas", "visibles", "agotados", "cabecera"), json.keys)
        assertTrue(json.getValue("familias").jsonArray.all { it.jsonObject.keys == setOf("id", "nombre", "orden") })
        val camposProducto = setOf("id", "familiaId", "nombre", "iva", "puestoId", "paseId", "formatos", "alergenos", "orden")
        assertTrue(json.getValue("productos").jsonArray.all { (it.jsonObject.keys - camposProducto).isEmpty() })

        val movil = JSON_LAN.decodeFromString(CartaVigenteDto.serializer(), texto).aDominio()
        assertEquals(listOf("Fuera de carta", "Bebidas", "Carnes"), movil.carta.familias.sortedBy { it.orden }.map { it.nombre })
        assertEquals(listOf(rabo.id), movil.carta.productosDe("fam-fuera-de-carta").map { it.id })
        assertEquals(listOf(Ejemplos.SECRETO.id), movil.carta.productosDe("fam-carnes").map { it.id })
        assertEquals(setOf(rabo.id), movil.agotados)
        // Lo que ya no se ofrece sigue en la completa, en su familia: una línea ya pedida lo busca ahí.
        assertEquals("fam-carnes", movil.completa.productos.first { it.id == sinOfrecer.id }.familiaId)
        val suya = movil.completa.productos.first { it.id == rabo.id }.familiaId
        assertEquals(listOf("Para llevar", "Poco hecho"), movil.completa.notasPara(suya).map { it.texto })
        assertEquals(movil.completa.notas.size, movil.completa.notas.map { it.id }.distinct().size)
    }
}
