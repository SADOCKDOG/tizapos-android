package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PasesCasosTest {

    private val e = Escenario()
    private val guardar by lazy { GuardarPase(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val mover by lazy { MoverPase(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val baja by lazy { DarDeBajaPase(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo) }
    private val recuperar by lazy { RecuperarPase(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val guardarPlato by lazy { GuardarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo, e.escandallos, e.stock, e.ofertas) }
    private val bajaPlato by lazy { DarDeBajaPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo, e.ofertas) }
    private val recuperarPlato by lazy { RecuperarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids) }

    private suspend fun pase(id: String) = e.gestionCarta.carta().pases.first { it.id == id }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `sin la sesión del encargado no se cambia nada`() = runTest {
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { guardar(null, "Postres", false, null) }
    }

    @Test
    fun `un pase nuevo va al final y se audita con sus datos`() = runTest {
        val p = guardar(null, "  Postres ", false, null)
        assertEquals("Postres", p.nombre)
        assertEquals(4, p.orden)
        assertTrue(p.activo)
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.PASE_CREADO, ev.tipo)
        assertEquals(TipoEntidad.PASE, ev.tipoEntidad)
        assertEquals("Postres", ev.datos["nombre"])
        assertEquals("Nombre: Postres · Sale al enviar: No · Aviso en espera: No", ev.datos["despues"])
    }

    @Test
    fun `el nombre no se repite entre los activos`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(null, "segundos", false, null) }
        assertEquals("ya hay un pase con ese nombre", err.errores.single().texto)
    }

    @Test
    fun `cambiar solo «Sale al enviar» audita solo eso`() = runTest {
        guardar(Ejemplos.SEGUNDOS.id, "Segundos", true, null)
        assertTrue(pase(Ejemplos.SEGUNDOS.id).marchaAlEnviar)
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.PASE_CAMBIADO, ev.tipo)
        assertEquals("Sale al enviar: No", ev.datos["antes"])
        assertEquals("Sale al enviar: Sí", ev.datos["despues"])
    }

    @Test
    fun `poner el aviso en espera audita solo el aviso`() = runTest {
        guardar(Ejemplos.SEGUNDOS.id, "Segundos", false, 20)
        assertEquals(20, pase(Ejemplos.SEGUNDOS.id).avisoMinutos)
        val ev = e.auditoria.eventos.single()
        assertEquals("Aviso en espera: No", ev.datos["antes"])
        assertEquals("Aviso en espera: 20 min", ev.datos["despues"])
    }

    @Test
    fun `el aviso va de 1 a 180 minutos`() = runTest {
        for (m in listOf(0, 181)) {
            val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(Ejemplos.SEGUNDOS.id, "Segundos", false, m) }
            assertEquals("aviso", err.errores.single().campo)
            assertEquals("entre 1 y 180 minutos", err.errores.single().texto)
        }
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `encender «Sale al enviar» conserva el aviso`() = runTest {
        guardar(Ejemplos.SEGUNDOS.id, "Segundos", false, 20)
        guardar(Ejemplos.SEGUNDOS.id, "Segundos", true, 20)
        assertEquals(20, pase(Ejemplos.SEGUNDOS.id).avisoMinutos)
        assertEquals("Sale al enviar: Sí", e.auditoria.eventos.last().datos["despues"])
    }

    @Test
    fun `renombrar audita solo el nombre`() = runTest {
        guardar(Ejemplos.SEGUNDOS.id, "Principales", false, null)
        val ev = e.auditoria.eventos.single()
        assertEquals("Nombre: Segundos", ev.datos["antes"])
        assertEquals("Nombre: Principales", ev.datos["despues"])
    }

    @Test
    fun `guardar sin cambios no escribe ni audita`() = runTest {
        guardar(Ejemplos.SEGUNDOS.id, "Segundos", false, null)
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `subir intercambia el orden con el de encima y en el borde no hace nada`() = runTest {
        mover(Ejemplos.SEGUNDOS.id, arriba = true)
        val orden = e.gestionCarta.carta().pases.sortedBy { it.orden }.map { it.id }
        assertEquals(listOf(Ejemplos.BEBIDAS.id, Ejemplos.SEGUNDOS.id, Ejemplos.PRIMEROS.id), orden)
        assertEquals("posición 2", e.auditoria.eventos.single().datos["despues"])
        mover(Ejemplos.BEBIDAS.id, arriba = true)
        assertEquals(1, e.auditoria.eventos.size)
    }

    @Test
    fun `no se da de baja un pase que usa un plato activo`() = runTest {
        val err = esperaError<ErrorCuenta.EnUso> { baja(Ejemplos.SEGUNDOS.id) }
        assertEquals(listOf("lo usa 1 producto activo: Secreto ibérico"), err.vinculos)
        assertTrue(pase(Ejemplos.SEGUNDOS.id).activo)
    }

    @Test
    fun `un pase sin uso se da de baja y se recupera`() = runTest {
        val p = guardar(null, "Postres", false, null)
        baja(p.id)
        assertFalse(pase(p.id).activo)
        recuperar(p.id)
        assertTrue(pase(p.id).activo)
        assertEquals(
            listOf(TipoEvento.PASE_CREADO, TipoEvento.PASE_BAJA, TipoEvento.PASE_RECUPERADO),
            e.auditoria.eventos.map { it.tipo },
        )
    }

    @Test
    fun `no se da de baja un pase con líneas sin marchar en una cuenta abierta`() = runTest {
        val s = Ejemplos.SECRETO
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, s.id, s.formatos[0].id)
        // El plato pasa a otro pase; la línea sigue con el suyo.
        val postres = guardar(null, "Postres", false, null)
        guardarPlato(BorradorPlato.desde(s).copy(paseId = postres.id))
        val err = esperaError<ErrorCuenta.EnUso> { baja(Ejemplos.SEGUNDOS.id) }
        assertEquals(listOf("tiene 1 línea sin marchar en la cuenta abierta de la mesa I1"), err.vinculos.map { it.replace("líneas", "línea") })
        assertEquals("Envía y marcha esas líneas, anúlalas o cobra antes.", err.queHacer)
    }

    @Test
    fun `recuperar se bloquea si otro activo tiene ya el nombre`() = runTest {
        val p = guardar(null, "Postres", false, null)
        baja(p.id)
        guardar(null, "postres", true, null)
        esperaError<ErrorCuenta.EnUso> { recuperar(p.id) }
        assertFalse(pase(p.id).activo)
    }

    @Test
    fun `un plato no se guarda con un pase de baja`() = runTest {
        val p = guardar(null, "Postres", false, null)
        baja(p.id)
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardarPlato(BorradorPlato.desde(Ejemplos.SECRETO).copy(paseId = p.id)) }
        assertEquals("pase", err.errores.single().campo)
        assertEquals("el pase «Postres» está de baja", err.errores.single().texto)
    }

    @Test
    fun `un plato de baja con su pase de baja no se recupera`() = runTest {
        bajaPlato(Ejemplos.SECRETO.id)
        baja(Ejemplos.SEGUNDOS.id)
        val err = esperaError<ErrorCuenta.EnUso> { recuperarPlato(Ejemplos.SECRETO.id) }
        assertEquals(listOf("su pase «Segundos» está de baja"), err.vinculos)
        assertEquals("Recupera antes el pase o ponle otro al producto.", err.queHacer)
    }
}
