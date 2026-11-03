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
        val v = cartaVigente(carta, sinCocina, e.catalogo.puestos(), setOf(Ejemplos.CANA.id), puedeMarcar = true)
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
}
