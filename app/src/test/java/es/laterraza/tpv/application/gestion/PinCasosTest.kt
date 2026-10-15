package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import es.laterraza.tpv.domain.gestion.EstadoPin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinCasosTest {

    private val e = Escenario()
    private val crear = CrearPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids)
    private val comprobar = ComprobarPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids)
    private val cambiar = CambiarPin(e.almacenPin, e.sesion, e.auditoria, e.reloj, e.ids)

    @Test
    fun `crear el PIN pide escribirlo dos veces y abre la sesión`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { crear("1234", "1243") }
        assertEquals("repetido", err.errores.single().campo)
        crear("1234", "1234")
        assertTrue(e.sesion.activa())
        assertEquals(TipoEvento.PIN_CREADO, e.auditoria.eventos.last().tipo)
        assertTrue(e.auditoria.eventos.none { "1234" in it.datos.values.joinToString() })
    }

    @Test
    fun `un PIN de 3 cifras no vale`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { crear("123", "123") }
        assertEquals("Entre 4 y 6 cifras", err.errores.single().texto)
    }

    @Test
    fun `no se crea un segundo PIN`() = runTest {
        crear("1234", "1234")
        esperaError<ErrorCuenta.SinPermiso> { crear("5678", "5678") }
    }

    @Test
    fun `PIN incorrecto, y al quinto fallo la espera`() = runTest {
        crear("1234", "1234")
        e.sesion.cerrar()
        repeat(4) { esperaError<ErrorCuenta.PinIncorrecto> { comprobar("0000") } }
        val bloqueo = esperaError<ErrorCuenta.PinBloqueado> { comprobar("0000") }
        assertEquals(60_000L, bloqueo.esperaMs)
        esperaError<ErrorCuenta.PinBloqueado> { comprobar("1234") } // ni el bueno durante la espera
        assertFalse(e.sesion.activa())
        assertEquals(5, e.auditoria.eventos.count { it.tipo == TipoEvento.PIN_FALLIDO })

        e.reloj.ts += 60_000
        comprobar("1234")
        assertTrue(e.sesion.activa())
        assertEquals(0, e.almacenPin.estadoGuardado.fallosSeguidos)
        assertEquals(0, e.almacenPin.estadoGuardado.bloqueos)
    }

    @Test
    fun `cambiar el PIN pide el actual y la sesión`() = runTest {
        crear("1234", "1234")
        esperaError<ErrorCuenta.PinIncorrecto> { cambiar("9999", "5678", "5678") }
        cambiar("1234", "5678", "5678")
        e.sesion.cerrar()
        comprobar("5678")
        assertEquals(TipoEvento.PIN_CAMBIADO, e.auditoria.eventos.first { it.tipo == TipoEvento.PIN_CAMBIADO }.tipo)
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { cambiar("5678", "1111", "1111") }
    }

    @Test
    fun `estando bloqueado no se verifica ni se toca el estado`() = runTest {
        crear("1234", "1234")
        e.sesion.cerrar()
        repeat(4) { esperaError<ErrorCuenta.PinIncorrecto> { comprobar("0000") } }
        esperaError<ErrorCuenta.PinBloqueado> { comprobar("0000") }
        val estado = e.almacenPin.estadoGuardado
        val fallidos = e.auditoria.eventos.count { it.tipo == TipoEvento.PIN_FALLIDO }

        e.reloj.ts += 30_000
        val bloqueo = esperaError<ErrorCuenta.PinBloqueado> { comprobar("0000") }
        assertEquals(30_000L, bloqueo.esperaMs) // la espera no se reinicia
        esperaError<ErrorCuenta.PinBloqueado> { comprobar("1234") }
        assertEquals(estado, e.almacenPin.estadoGuardado)
        assertEquals(fallidos, e.auditoria.eventos.count { it.tipo == TipoEvento.PIN_FALLIDO })
        assertFalse(e.sesion.activa())
    }

    @Test
    fun `cambiar el PIN tampoco avanza ni reinicia la espera estando bloqueado`() = runTest {
        crear("1234", "1234")
        repeat(4) { esperaError<ErrorCuenta.PinIncorrecto> { cambiar("0000", "5678", "5678") } }
        esperaError<ErrorCuenta.PinBloqueado> { cambiar("0000", "5678", "5678") }
        val estado = e.almacenPin.estadoGuardado
        esperaError<ErrorCuenta.PinBloqueado> { cambiar("1234", "5678", "5678") }
        assertEquals(estado, e.almacenPin.estadoGuardado)
        assertTrue(e.almacenPin.comprueba("1234"))
    }

    @Test
    fun `un reloj atrasado no deja más de 30 minutos de espera`() = runTest {
        crear("1234", "1234")
        e.sesion.cerrar()
        e.almacenPin.guardarEstado(EstadoPin(0, 6, e.reloj.ts + 3 * 24 * 3_600_000L))
        val bloqueo = esperaError<ErrorCuenta.PinBloqueado> { comprobar("1234") }
        assertEquals(30 * 60_000L, bloqueo.esperaMs)
        e.reloj.ts += 30 * 60_000L
        comprobar("1234")
        assertTrue(e.sesion.activa())
    }
}
