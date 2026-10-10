package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.Ejemplos.CANA
import es.laterraza.tpv.domain.Ejemplos.SECRETO
import es.laterraza.tpv.domain.Ejemplos.T0
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CuentaTest {

    private fun servidas(c: Cuenta) = c.copy(lineas = c.lineas.map { it.copy(estado = EstadoLinea.SERVIDA) })

    @Test
    fun `una mesa se abre vacía, sin nombre y en la versión 0`() {
        val c = Ejemplos.mesaI1()
        assertEquals(EstadoCuenta.ABIERTA, c.estado)
        assertEquals(TipoCuenta.MESA, c.tipo)
        assertEquals(0L, c.version)
        assertNull(c.nombre)
        assertEquals(2, c.comensales)
        assertEquals("mesa-i1", c.mesaId)
        assertEquals(Cents.ZERO, c.total())
    }

    @Test
    fun `cero comensales no tiene sentido`() {
        esperaError<ErrorCuenta.TransicionInvalida> {
            Cuenta.deMesa("c", Ejemplos.I1, comensales = 0, ts = T0, actor = Ejemplos.ACTOR)
        }
    }

    @Test
    fun `la cuenta de barra recorta el nombre y lo limita a 20 caracteres`() {
        assertEquals("Paco", Ejemplos.barra("  Paco  ").nombre)
        assertEquals(Cuenta.LIMITE_NOMBRE, Ejemplos.barra("x".repeat(30)).nombre!!.length)
        assertNull(Ejemplos.barra().mesaId)
    }

    @Test
    fun `el nombre recortado no termina en espacio aunque el corte caiga en uno`() {
        val nombre = "x".repeat(Cuenta.LIMITE_NOMBRE - 1) + " y"
        val guardado = Ejemplos.barra(nombre).nombre!!
        assertEquals("x".repeat(Cuenta.LIMITE_NOMBRE - 1), guardado)
        assertFalse(guardado.endsWith(" "))
    }

    @Test
    fun `el mensaje de líneas sin enviar cambia entre singular y plural`() {
        assertEquals(
            "Queda 1 línea sin enviar: envíala o anúlala antes de cobrar",
            ErrorCuenta.LineasSinEnviar(1).message,
        )
        assertEquals(
            "Quedan 3 líneas sin enviar: envíalas o anúlalas antes de cobrar",
            ErrorCuenta.LineasSinEnviar(3).message,
        )
    }

    @Test
    fun `la cuenta de barra sin nombre no se abre`() {
        esperaError<ErrorCuenta.NombreObligatorio> { Ejemplos.barra("   ") }
    }

    @Test
    fun `cada línea suma al total y a la versión`() {
        val c = Ejemplos.mesaI1()
            .anadirLinea(Ejemplos.linea(CANA, cantidad = 2))
            .anadirLinea(Ejemplos.linea(SECRETO))
        assertEquals(Cents.of(12), c.total()) // 2 × 1,50 + 9,00
        assertEquals(2L, c.version)
    }

    @Test
    fun `una línea nueva tiene que llegar pendiente`() {
        esperaError<ErrorCuenta.TransicionInvalida> {
            Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA).copy(estado = EstadoLinea.SERVIDA))
        }
    }

    @Test
    fun `añadir en precuenta la devuelve a abierta`() {
        val c = Ejemplos.mesaI1()
            .anadirLinea(Ejemplos.linea(CANA))
            .pedirPrecuenta(T0 + 1)
            .anadirLinea(Ejemplos.linea(CANA))
        assertEquals(EstadoCuenta.ABIERTA, c.estado)
        assertNull(c.precuentaTs)
    }

    @Test
    fun `la precuenta guarda cuándo se pidió`() {
        val c = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA)).pedirPrecuenta(T0 + 5)
        assertEquals(EstadoCuenta.PRECUENTA, c.estado)
        assertEquals(T0 + 5, c.precuentaTs)
    }

    @Test
    fun `la precuenta sin líneas no tiene sentido`() {
        esperaError<ErrorCuenta.TransicionInvalida> { Ejemplos.mesaI1().pedirPrecuenta(T0) }
    }

    @Test
    fun `invitar pone el precio a cero y guarda el motivo`() {
        val l = Ejemplos.linea(SECRETO)
        val c = Ejemplos.mesaI1().anadirLinea(l).invitar(l.id, " Cliente habitual ")
        val invitada = c.linea(l.id)
        assertTrue(invitada.esInvitacion)
        assertEquals(Cents.ZERO, invitada.precioUnitario)
        assertEquals("Cliente habitual", invitada.motivoInvitacion)
        assertEquals(Cents.ZERO, c.total())
    }

    @Test
    fun `invitar sin motivo falla`() {
        val l = Ejemplos.linea(SECRETO)
        esperaError<ErrorCuenta.MotivoObligatorio> { Ejemplos.mesaI1().anadirLinea(l).invitar(l.id, "  ") }
    }

    @Test
    fun `no se invita dos veces`() {
        val l = Ejemplos.linea(SECRETO)
        val c = Ejemplos.mesaI1().anadirLinea(l).invitar(l.id, "Cumpleaños")
        esperaError<ErrorCuenta.TransicionInvalida> { c.invitar(l.id, "Otra vez") }
    }

    @Test
    fun `la nota solo se cambia antes de enviar`() {
        val l = Ejemplos.linea(SECRETO)
        val c = Ejemplos.mesaI1().anadirLinea(l)
        assertEquals("Al punto", c.anotar(l.id, " Al punto ").linea(l.id).nota)
        esperaError<ErrorCuenta.TransicionInvalida> { servidas(c).anotar(l.id, "Muy hecho") }
    }

    @Test
    fun `la cantidad de una línea sin enviar se corrige`() {
        val l = Ejemplos.linea(CANA, cantidad = 5)
        val c = Ejemplos.mesaI1().anadirLinea(l).cambiarCantidad(l.id, 3)
        assertEquals(3, c.linea(l.id).cantidad)
        assertEquals(Cents.of(4, 50), c.total())
        assertEquals(2L, c.version)
    }

    @Test
    fun `lo enviado no cambia de cantidad`() {
        val l = Ejemplos.linea(CANA, cantidad = 5)
        val c = servidas(Ejemplos.mesaI1().anadirLinea(l))
        esperaError<ErrorCuenta.TransicionInvalida> { c.cambiarCantidad(l.id, 3) }
    }

    @Test
    fun `la cantidad nueva es al menos 1 y distinta de la que había`() {
        val l = Ejemplos.linea(CANA, cantidad = 5)
        val c = Ejemplos.mesaI1().anadirLinea(l)
        esperaError<ErrorCuenta.TransicionInvalida> { c.cambiarCantidad(l.id, 0) }
        esperaError<ErrorCuenta.TransicionInvalida> { c.cambiarCantidad(l.id, 5) }
    }

    @Test
    fun `una invitación no cambia de cantidad`() {
        val l = Ejemplos.linea(CANA)
        val c = Ejemplos.mesaI1().anadirLinea(l).invitar(l.id, "Cumpleaños")
        esperaError<ErrorCuenta.TransicionInvalida> { c.cambiarCantidad(l.id, 4) }
    }

    @Test
    fun `cambiar la cantidad en precuenta la devuelve a abierta`() {
        val l = Ejemplos.linea(CANA, cantidad = 2)
        val c = Ejemplos.mesaI1().anadirLinea(l).pedirPrecuenta(T0 + 1).cambiarCantidad(l.id, 1)
        assertEquals(EstadoCuenta.ABIERTA, c.estado)
        assertNull(c.precuentaTs)
    }

    @Test
    fun `no se cobra con líneas sin enviar`() {
        val e = esperaError<ErrorCuenta.LineasSinEnviar> {
            Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA)).cobrar("v1", T0)
        }
        assertEquals(1, e.cuantas)
    }

    @Test
    fun `al cobrar una cuenta de barra se olvida el nombre`() {
        val c = servidas(Ejemplos.barra("Paco").anadirLinea(Ejemplos.linea(CANA))).cobrar("v1", T0 + 9)
        assertEquals(EstadoCuenta.COBRADA, c.estado)
        assertNull(c.nombre)
        assertEquals("v1", c.ventaId)
        assertEquals(T0 + 9, c.cerradaTs)
    }

    @Test
    fun `una cuenta cobrada ya no admite cambios`() {
        val cobrada = servidas(Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA))).cobrar("v1", T0)
        esperaError<ErrorCuenta.TransicionInvalida> { cobrada.anadirLinea(Ejemplos.linea(CANA)) }
    }

    @Test
    fun `el aviso de una cuenta cerrada nombra el estado en castellano`() {
        val cobrada = servidas(Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA))).cobrar("v1", T0)
        val error = esperaError<ErrorCuenta.TransicionInvalida> { cobrada.anadirLinea(Ejemplos.linea(CANA)) }
        assertTrue(error.message!!.contains("cobrada"))
        assertFalse(error.message!!.contains("COBRADA"))
    }

    @Test
    fun `las líneas anuladas no suman`() {
        val c = Ejemplos.mesaI1()
            .anadirLinea(Ejemplos.linea(CANA))
            .anadirLinea(Ejemplos.linea(SECRETO))
        val conAnulada = c.copy(lineas = c.lineas.map {
            if (it.productoId == SECRETO.id) it.copy(estado = EstadoLinea.ANULADA) else it
        })
        assertEquals(Cents.of(1, 50), conAnulada.total())
        assertEquals(1, conAnulada.lineasVivas.size)
    }

    @Test
    fun `la versión esperada tiene que coincidir`() {
        esperaError<ErrorCuenta.CuentaModificada> { Ejemplos.mesaI1().exigirVersion(3) }
    }
}
