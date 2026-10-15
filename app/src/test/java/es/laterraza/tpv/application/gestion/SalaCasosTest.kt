package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SalaCasosTest {

    private val e = Escenario()
    private val g = e.gestionSala
    private val guardarZona by lazy { GuardarZona(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val ordenarZona by lazy { OrdenarZona(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val bajaZona by lazy { BajaZona(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val recuperarZona by lazy { RecuperarZona(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val guardarMesa by lazy { GuardarMesa(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val serie by lazy { CrearSerieMesas(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val ordenarMesa by lazy { OrdenarMesa(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val bajaMesa by lazy { BajaMesa(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas) }
    private val recuperarMesa by lazy { RecuperarMesa(e.tx, g, e.sesion, e.auditoria, e.reloj, e.ids) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `sin sesión de encargado no se cambia la sala`() = runTest {
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { guardarZona(null, "Terraza") }
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `una zona nueva tiene mesas, va al final y queda en el Registro`() = runTest {
        val z = guardarZona(null, " Terraza ")
        assertEquals("Terraza", z.nombre)
        assertTrue(z.tieneMesas)
        assertEquals(Ejemplos.BARRA.orden + 1, z.orden)
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.ZONA_CREADA, ev.tipo)
        assertEquals(TipoEntidad.ZONA, ev.tipoEntidad)
        assertEquals(mapOf("nombre" to "Terraza", "despues" to "Terraza"), ev.datos)
    }

    @Test
    fun `renombrar la zona guarda antes y después, y con nombre repetido no`() = runTest {
        guardarZona(Ejemplos.BARRA.id, "Barra fuera")
        assertEquals(mapOf("nombre" to "Barra fuera", "antes" to "Barra", "despues" to "Barra fuera"), e.auditoria.eventos.last().datos)
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardarZona(Ejemplos.BARRA.id, "interior") }
        assertEquals(listOf(ErrorCampo("nombre", "ya hay una zona con ese nombre")), err.errores)
    }

    @Test
    fun `subir una zona la cambia de posición`() = runTest {
        ordenarZona(Ejemplos.BARRA.id, -1)
        assertEquals(listOf(Ejemplos.BARRA.id, Ejemplos.INTERIOR.id), g.sala().zonasActivas.map { it.id })
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.ZONA_MOVIDA, ev.tipo)
        assertEquals(mapOf("nombre" to "Barra", "despues" to "posición 1"), ev.datos)
        val n = e.auditoria.eventos.size
        ordenarZona(Ejemplos.BARRA.id, -1)
        assertEquals("en el borde no escribe", n, e.auditoria.eventos.size)
    }

    @Test
    fun `la barra no se da de baja y una zona con mesas tampoco`() = runTest {
        val barra = esperaError<ErrorCuenta.EnUso> { bajaZona.comprobar(Ejemplos.BARRA.id) }
        assertEquals("No se puede dar de baja «Barra»", barra.titulo)
        esperaError<ErrorCuenta.EnUso> { bajaZona(Ejemplos.INTERIOR.id) }
        assertTrue(g.sala().zona(Ejemplos.INTERIOR.id)!!.activa)
    }

    @Test
    fun `una zona vacía se da de baja y se recupera al final`() = runTest {
        val z = guardarZona(null, "Terraza")
        bajaZona(z.id)
        assertFalse(g.sala().zona(z.id)!!.activa)
        assertEquals(TipoEvento.ZONA_BAJA, e.auditoria.eventos.last().tipo)
        recuperarZona(z.id)
        assertTrue(g.sala().zona(z.id)!!.activa)
        assertEquals(TipoEvento.ZONA_RECUPERADA, e.auditoria.eventos.last().tipo)
    }

    @Test
    fun `una mesa nueva va al final de su zona`() = runTest {
        val m = guardarMesa(null, "I2", 6, Ejemplos.INTERIOR.id)
        assertEquals(Ejemplos.I1.orden + 1, m.orden)
        assertEquals(mapOf("nombre" to "I2", "despues" to "I2 · 6 plazas · Interior"), e.auditoria.eventos.last().datos)
    }

    @Test
    fun `mesa con datos no válidos no se guarda`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardarMesa(null, "i1", 0, Ejemplos.BARRA.id) }
        assertEquals(listOf("nombre", "plazas", "zona"), err.errores.map { it.campo })
        assertEquals(1, g.sala().mesas.size)
    }

    @Test
    fun `renombrar una mesa con cuenta abierta cambia el nombre de la cuenta`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        guardarMesa(Ejemplos.I1.id, "I9", 4, Ejemplos.INTERIOR.id)
        assertEquals("I9", e.cuenta(c.id).mesaNombre)
        assertEquals(c.version + 1, e.cuenta(c.id).version)
        assertEquals(
            mapOf("nombre" to "I9", "antes" to "I1 · 4 plazas · Interior", "despues" to "I9 · 4 plazas · Interior"),
            e.auditoria.eventos.last().datos,
        )
    }

    @Test
    fun `guardar sin cambios no escribe en el Registro`() = runTest {
        val n = e.auditoria.eventos.size
        guardarMesa(Ejemplos.I1.id, "I1", 4, Ejemplos.INTERIOR.id)
        assertEquals(n, e.auditoria.eventos.size)
    }

    @Test
    fun `mover de zona pone la mesa al final de la otra`() = runTest {
        val ter = guardarZona(null, "Terraza")
        guardarMesa(null, "T1", 2, ter.id)
        val m = guardarMesa(Ejemplos.I1.id, "I1", 4, ter.id)
        assertEquals(2, m.orden)
        assertEquals(ter.id, g.sala().mesa(Ejemplos.I1.id)!!.mesa.zonaId)
    }

    @Test
    fun `la serie crea todas o ninguna`() = runTest {
        val creadas = serie("I", 2, 4, 4, Ejemplos.INTERIOR.id)
        assertEquals(listOf("I2", "I3", "I4"), creadas.map { it.nombre })
        assertEquals(listOf(2, 3, 4), creadas.map { it.orden })
        assertEquals(3, e.auditoria.eventos.count { it.tipo == TipoEvento.MESA_CREADA })
        val err = esperaError<ErrorCuenta.DatosNoValidos> { serie("I", 4, 6, 4, Ejemplos.INTERIOR.id) }
        assertEquals(listOf(ErrorCampo("prefijo", "ya existen I4")), err.errores)
        assertEquals(4, g.sala().mesas.size)
    }

    @Test
    fun `bajar una mesa dentro de su zona`() = runTest {
        serie("I", 2, 3, 4, Ejemplos.INTERIOR.id)
        ordenarMesa(Ejemplos.I1.id, 1)
        assertEquals(listOf("I2", "I1", "I3"), g.sala().mesasActivasDe(Ejemplos.INTERIOR.id).map { it.nombre })
        assertEquals(TipoEvento.MESA_MOVIDA, e.auditoria.eventos.last().tipo)
    }

    @Test
    fun `una mesa con cuenta abierta no se da de baja`() = runTest {
        e.abrirMesa(Ejemplos.I1.id, 2)
        val err = esperaError<ErrorCuenta.EnUso> { bajaMesa.comprobar(Ejemplos.I1.id) }
        assertEquals(listOf("tiene una cuenta abierta"), err.vinculos)
        esperaError<ErrorCuenta.EnUso> { bajaMesa(Ejemplos.I1.id) }
        assertTrue(g.sala().mesa(Ejemplos.I1.id)!!.activa)
    }

    @Test
    fun `una mesa sin cuenta se da de baja y con su zona de baja no se recupera`() = runTest {
        val ter = guardarZona(null, "Terraza")
        val t1 = guardarMesa(null, "T1", 2, ter.id)
        bajaMesa(t1.id)
        assertEquals(TipoEvento.MESA_BAJA, e.auditoria.eventos.last().tipo)
        bajaZona(ter.id)
        val err = esperaError<ErrorCuenta.EnUso> { recuperarMesa(t1.id) }
        assertEquals("No se puede recuperar «T1»", err.titulo)
        recuperarZona(ter.id)
        recuperarMesa(t1.id)
        assertTrue(g.sala().mesa(t1.id)!!.activa)
        assertEquals(TipoEvento.MESA_RECUPERADA, e.auditoria.eventos.last().tipo)
    }

    @Test
    fun `no se recupera una mesa si otra activa tiene su nombre`() = runTest {
        val i2 = guardarMesa(null, "I2", 4, Ejemplos.INTERIOR.id)
        bajaMesa(i2.id)
        guardarMesa(null, "I2", 4, Ejemplos.INTERIOR.id)
        esperaError<ErrorCuenta.EnUso> { recuperarMesa(i2.id) }
    }
}
