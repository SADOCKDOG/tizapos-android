package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TODO_EL_DIA
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.OfertaDelDia
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.application.tarjeta.COBRO_TARJETA_EN_CURSO
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.tarjeta.pasarA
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

    @Test
    fun `un plato fuera de carta sin ofrecer se rechaza y ofrecido entra en su familia de verdad`() = runTest {
        val plato = Ejemplos.SECRETO.copy(fueraDeCarta = true)
        e.catalogo.carta.value = e.catalogo.carta.value.let { c -> c.copy(productos = c.productos.map { if (it.id == plato.id) plato else it }) }
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val pedido = listOf(LineaBorrador("l-1", plato.id, "fmt-secreto-racion", 1, null))
        try {
            e.enviarDesdeComandera(c.id, pedido, paco)
            fail()
        } catch (x: ErrorCuenta.LineaNoDisponible) {
            assertEquals("l-1", x.lineaId)
            assertEquals("Secreto ibérico no se ofrece hoy", x.message)
        }
        e.ofertas.marcar(OfertaDelDia("of-1", plato.id, e.reloj.ts, Long.MAX_VALUE, "emp-encargado"))
        assertEquals("fam-carnes", e.enviarDesdeComandera(c.id, pedido, paco).lineas.single().familiaId)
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

    @Test
    fun `ids repetidos en el mismo pedido se rechazan sin escribir nada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        try {
            e.enviarDesdeComandera(c.id, listOf(cana("l-1"), cana("l-1")), paco)
            fail()
        } catch (x: ErrorCuenta.TransicionInvalida) {
            assertEquals("El pedido trae líneas repetidas", x.message)
        }
        assertTrue(e.cuenta(c.id).lineas.isEmpty())
        assertTrue(e.cuentas.comandas.isEmpty())
    }

    @Test
    fun `un id que ya está en otra cuenta abierta se rechaza`() = runTest {
        val otra = e.abrirMesa(Ejemplos.I1.id, 2)
        e.enviarDesdeComandera(otra.id, listOf(cana("l-1")), paco)
        val barra = e.abrirBarra("Barra")
        assertLineaOtraCuenta(barra.id)
    }

    @Test
    fun `un id que ya está en otra cuenta cobrada se rechaza`() = runTest {
        val otra = e.abrirMesa(Ejemplos.I1.id, 2)
        e.enviarDesdeComandera(otra.id, listOf(cana("l-1")), paco)
        e.cuentas.cuentas.value = e.cuentas.cuentas.value + (otra.id to e.cuenta(otra.id).copy(estado = EstadoCuenta.COBRADA))
        val barra = e.abrirBarra("Barra")
        assertLineaOtraCuenta(barra.id)
    }

    private suspend fun assertLineaOtraCuenta(cuentaId: String) {
        val comandas = e.cuentas.comandas.size
        try {
            e.enviarDesdeComandera(cuentaId, listOf(cana("l-1")), paco)
            fail()
        } catch (x: ErrorCuenta.LineaNoDisponible) {
            assertEquals("l-1", x.lineaId)
        }
        assertTrue(e.cuenta(cuentaId).lineas.isEmpty())
        assertEquals(comandas, e.cuentas.comandas.size)
    }

    @Test
    fun `reintento con líneas pendientes de la tablet no envía nada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        val comandas = e.cuentas.comandas.size
        val trabajos = e.trabajos.flujo.value.size
        e.anadir(c.id, e.cuenta(c.id).version, Ejemplos.CANA.id, "fmt-cana")
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        assertEquals(1, r.lineas.count { it.estado == EstadoLinea.PENDIENTE })
        assertEquals(comandas, e.cuentas.comandas.size)
        assertEquals(trabajos, e.trabajos.flujo.value.size)
    }

    @Test
    fun `añadir con la precuenta pedida la reabre y queda registrado`() = runTest {
        e.configurarCaja()
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        e.precuenta(c.id, c.version)
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        assertEquals(EstadoCuenta.ABIERTA, r.estado)
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.PRECUENTA_REABIERTA }
        assertEquals(paco.empleadoId, ev.empleadoId)
    }

    @Test
    fun `un producto que ya no está en la carta rechaza la línea`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        try {
            e.enviarDesdeComandera(c.id, listOf(LineaBorrador("l-1", "no-existe", "fmt", 1, null)), paco)
            fail()
        } catch (x: ErrorCuenta.LineaNoDisponible) {
            assertEquals("l-1", x.lineaId)
        }
        assertTrue(e.cuenta(c.id).lineas.isEmpty())
    }

    @Test
    fun `un formato que ya no existe rechaza la línea`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        try {
            e.enviarDesdeComandera(c.id, listOf(LineaBorrador("l-1", Ejemplos.CANA.id, "fmt-nada", 1, null)), paco)
            fail()
        } catch (x: ErrorCuenta.LineaNoDisponible) {
            assertEquals("l-1", x.lineaId)
        }
        assertTrue(e.cuenta(c.id).lineas.isEmpty())
    }

    @Test
    fun `un plato fuera de la franja rechaza la línea`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.calendario.cambiarNoDisponible(TODO_EL_DIA.id, Ejemplos.CANA.id, true)
        try {
            e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
            fail()
        } catch (x: ErrorCuenta.LineaNoDisponible) {
            assertEquals("l-1", x.lineaId)
        }
        assertTrue(e.cuentas.comandas.isEmpty())
    }

    @Test
    fun `la nota se recorta y no puede pasar de 140 caracteres`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val ok = e.enviarDesdeComandera(c.id, listOf(LineaBorrador("l-1", Ejemplos.CANA.id, "fmt-cana", 1, "  " + "a".repeat(140) + "  ")), paco)
        assertEquals(140, ok.lineas.single().nota!!.length)
        try {
            e.enviarDesdeComandera(c.id, listOf(LineaBorrador("l-2", Ejemplos.CANA.id, "fmt-cana", 1, "a".repeat(141))), paco)
            fail()
        } catch (x: ErrorCuenta.TransicionInvalida) {
            assertEquals("La nota es demasiado larga", x.message)
        }
    }

    @Test
    fun `con un cobro con tarjeta pendiente no se envía nada y el reintento sigue sin cambiar nada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco)
        val actual = e.cuenta(c.id)
        val intento = IntentoCobroTarjeta(
            "int-1", c.id, actual.version, actual.total(), ProveedorTarjeta.FAKE, "ref-1", null, EstadoIntento.UNKNOWN,
            null, null, null, null, e.reloj.ts, e.reloj.ts, Ejemplos.ACTOR.empleadoId, null,
        )
        e.intentos.insertar(intento)
        val comandas = e.cuentas.comandas.size
        val trabajos = e.trabajos.flujo.value
        try {
            e.enviarDesdeComandera(c.id, listOf(cana("l-2")), paco)
            fail()
        } catch (x: ErrorCuenta.TransicionInvalida) {
            assertEquals(COBRO_TARJETA_EN_CURSO, x.message)
        }
        assertEquals(actual, e.cuenta(c.id))
        assertEquals(comandas, e.cuentas.comandas.size)
        assertEquals(trabajos, e.trabajos.flujo.value)
        // Repetir un envío que ya entró no cambia nada: contesta como siempre.
        assertEquals(actual, e.enviarDesdeComandera(c.id, listOf(cana("l-1")), paco))

        // Resuelto el cobro, vuelve a funcionar.
        e.intentos.actualizar(intento.pasarA(EstadoIntento.FAILED, e.reloj.ts))
        val r = e.enviarDesdeComandera(c.id, listOf(cana("l-2")), paco)
        assertEquals(listOf("l-1", "l-2"), r.lineas.map { it.id })
    }
}
