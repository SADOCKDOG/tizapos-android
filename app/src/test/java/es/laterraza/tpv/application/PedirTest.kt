package es.laterraza.tpv.application

import es.laterraza.tpv.application.impresion.SIN_IMPRESORA_CAJA
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.MotivoNoDisponible
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PedirTest {

    private val e = Escenario()

    @Test
    fun `abrir una mesa la deja ocupada`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        assertEquals(c, e.cuentas.abiertaDeMesa(Ejemplos.I1.id))
        val error = esperaError<ErrorCuenta.MesaOcupada> { e.abrirMesa(Ejemplos.I1.id, comensales = 3) }
        assertEquals("I1", error.mesa)
    }

    @Test
    fun `una mesa dada de baja no se abre`() = runTest {
        val e = Escenario(FakeCatalogo(mesasDeBaja = listOf(Ejemplos.I1.copy(id = "mesa-baja", nombre = "I9"))))
        val error = esperaError<ErrorCuenta.TransicionInvalida> { e.abrirMesa("mesa-baja", 2) }
        assertEquals("Esta mesa ya no está en la sala.", error.message)
    }

    @Test
    fun `la línea nueva guarda la familia y el maestro del formato`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        val s = Ejemplos.SECRETO
        val despues = e.anadir(c.id, c.version, s.id, s.formatos[0].id)
        val l = despues.lineas.single()
        assertEquals(s.familiaId, l.familiaId)
        assertEquals(s.familiaId, l.nombreFamilia) // el FakeCatalogo nombra la familia con su id
        assertEquals("fn-plato", l.nombreFormatoId)
    }

    @Test
    fun `una mesa que no existe no se abre`() = runTest {
        esperaError<ErrorCuenta.NoEncontrado> { e.abrirMesa("mesa-x", null) }
    }

    @Test
    fun `la cuenta de barra va a la zona sin mesas`() = runTest {
        val c = e.abrirBarra("Paco")
        assertEquals(Ejemplos.BARRA.id, c.zonaId)
        assertNull(c.mesaId)
    }

    @Test
    fun `añadir copia el formato elegido y sube la versión`() = runTest {
        val c0 = e.abrirMesa(Ejemplos.I1.id, 2)
        val c1 = e.anadir(c0.id, c0.version, Ejemplos.SECRETO.id, "fmt-secreto-racion", cantidad = 2)
        val l = c1.lineas.single()
        assertEquals("Ración", l.nombreFormato)
        assertEquals(Cents.of(36), c1.total())
        assertEquals(1L, c1.version)
        assertEquals(c1, e.cuenta(c0.id))
    }

    @Test
    fun `un formato de otro producto no se acepta`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        esperaError<ErrorCuenta.NoEncontrado> { e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-secreto-plato") }
    }

    @Test
    fun `con una versión antigua no se guarda nada`() = runTest {
        val c0 = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c0.id, c0.version, Ejemplos.CANA.id, "fmt-cana")
        esperaError<ErrorCuenta.CuentaModificada> { e.anadir(c0.id, c0.version, Ejemplos.CANA.id, "fmt-cana") }
        assertEquals(1, e.cuenta(c0.id).lineas.size)
    }

    @Test
    fun `la nota se cambia antes de enviar`() = runTest {
        val c0 = e.abrirMesa(Ejemplos.I1.id, 2)
        val c1 = e.anadir(c0.id, c0.version, Ejemplos.SECRETO.id, "fmt-secreto-plato")
        val c2 = e.anotar(c1.id, c1.version, c1.lineas.single().id, "Al punto")
        assertEquals("Al punto", c2.lineas.single().nota)
    }

    @Test
    fun `enviar guarda una comanda por puesto y deja segundos en espera`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-plato")
        c = e.enviar(c.id, c.version)

        assertEquals(setOf(Ejemplos.PUESTO_BARRA.id, Ejemplos.COCINA.id), e.cuentas.comandas.map { it.puestoId }.toSet())
        assertEquals(EstadoLinea.MARCHADA, c.lineas.first { it.productoId == Ejemplos.CANA.id }.estado)
        assertEquals(EstadoLinea.EN_ESPERA, c.lineas.first { it.productoId == Ejemplos.SECRETO.id }.estado)
        assertEquals(setOf(Ejemplos.SEGUNDOS.id), c.pasesEnEspera())
    }

    @Test
    fun `marchar segundos avisa a cocina`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.SECRETO.id, "fmt-secreto-plato")
        c = e.enviar(c.id, c.version)
        c = e.marchar(c.id, c.version, Ejemplos.SEGUNDOS.id)

        assertEquals(TipoComanda.MARCHA, e.cuentas.comandas.last().tipo)
        assertEquals(EstadoLinea.MARCHADA, c.lineas.single().estado)
        c = e.servir(c.id, c.version, c.lineas.single().id)
        assertEquals(EstadoLinea.SERVIDA, c.lineas.single().estado)
    }

    @Test
    fun `pedir la precuenta la encola en la caja`() = runTest {
        e.configurarCaja()
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val p = e.precuenta(c.id, c.version)
        assertEquals(EstadoCuenta.PRECUENTA, p.cuenta.estado)
        val t = e.trabajos.flujo.value.single()
        assertEquals(TipoTrabajo.PRECUENTA, t.tipo)
        assertEquals(c.id, t.origenId)
        assertNull(t.puestoId)
    }

    @Test
    fun `sin impresora de caja no se pide ni se encola`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val error = esperaError<ErrorCuenta.TransicionInvalida> { e.precuenta(c.id, c.version) }
        assertEquals(SIN_IMPRESORA_CAJA, error.message)
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `con la caja desactivada tampoco`() = runTest {
        e.configurarCaja(activa = false)
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val error = esperaError<ErrorCuenta.TransicionInvalida> { e.precuenta(c.id, c.version) }
        assertEquals(SIN_IMPRESORA_CAJA, error.message)
        assertEquals(EstadoCuenta.ABIERTA, e.cuenta(c.id).estado)
        assertTrue(e.trabajos.flujo.value.isEmpty())
    }

    @Test
    fun `añadir con la precuenta pedida la reabre y queda registrado`() = runTest {
        e.configurarCaja()
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        val p = e.precuenta(c.id, c.version)
        assertEquals(EstadoCuenta.PRECUENTA, p.cuenta.estado)
        assertEquals(Cents.of(1, 50), p.total)

        c = e.anadir(c.id, p.cuenta.version, Ejemplos.CANA.id, "fmt-cana")
        assertEquals(EstadoCuenta.ABIERTA, c.estado)
        assertEquals(listOf(TipoEvento.PRECUENTA_REABIERTA), e.auditoria.eventos.map { it.tipo })
    }

    @Test
    fun `cambiar la cantidad deja el antes y el después en la auditoría`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 5)
        val linea = c.lineas.single()
        c = e.cambiarCantidad(c.id, c.version, linea.id, 3)
        assertEquals(3, c.lineas.single().cantidad)
        assertEquals(Cents.of(4, 50), c.total())

        val evento = e.auditoria.eventos.single()
        assertEquals(TipoEvento.CANTIDAD_CAMBIADA, evento.tipo)
        assertEquals(c.id, evento.entidadId)
        assertEquals(linea.id, evento.datos["lineaId"])
        assertEquals("5", evento.datos["cantidadAntes"])
        assertEquals("3", evento.datos["cantidadDespues"])
    }

    @Test
    fun `cambiar la cantidad con la precuenta pedida la reabre y queda registrado`() = runTest {
        e.configurarCaja()
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        val p = e.precuenta(c.id, c.version)
        c = e.cambiarCantidad(c.id, p.cuenta.version, c.lineas.single().id, 1)
        assertEquals(EstadoCuenta.ABIERTA, c.estado)
        assertEquals(
            listOf(TipoEvento.PRECUENTA_REABIERTA, TipoEvento.CANTIDAD_CAMBIADA),
            e.auditoria.eventos.map { it.tipo },
        )
    }

    @Test
    fun `subir la cantidad de un plato agotado falla y bajarla funciona`() = runTest {
        var c = e.abrirMesa(Ejemplos.I1.id, 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana", cantidad = 2)
        val linea = c.lineas.single()
        e.marcarAgotado(Ejemplos.CANA.id, Ejemplos.CANA.nombre)

        val error = esperaError<ErrorCuenta.NoDisponible> { e.cambiarCantidad(c.id, c.version, linea.id, 3) }
        assertEquals(MotivoNoDisponible.AGOTADO, error.motivo)
        assertEquals(2, e.cuentas.cuenta(c.id)!!.lineas.single().cantidad)

        c = e.cambiarCantidad(c.id, c.version, linea.id, 1)
        assertEquals(1, c.lineas.single().cantidad)
    }
}
