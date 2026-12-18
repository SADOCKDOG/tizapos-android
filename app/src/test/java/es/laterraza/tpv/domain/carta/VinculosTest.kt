package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VinculosTest {

    private val donde: (Cuenta) -> String = { if (it.mesaId != null) "la mesa I1" else "la barra «Paco»" }

    private fun conLineas(c: Cuenta, vararg productos: Pair<Producto, Formato>) =
        c.copy(lineas = productos.mapIndexed { i, (p, f) -> Ejemplos.linea(p, f, id = "l-${c.id}-$i") })

    @Test
    fun `un plato en una cuenta abierta no se da de baja`() {
        val s = Ejemplos.SECRETO
        val mesa = conLineas(Ejemplos.mesaI1(), s to s.formatos[0], s to s.formatos[1])
        val b = bloqueoBajaPlato(s.id, listOf(mesa), donde)!!
        assertEquals(listOf("está en la cuenta abierta de la mesa I1 (2 líneas)"), b.vinculos)
        assertEquals("Cóbrala o anula esas líneas antes.", b.queHacer)
    }

    @Test
    fun `con dos cuentas el consejo va en plural`() {
        val s = Ejemplos.SECRETO
        val b = bloqueoBajaPlato(s.id, listOf(conLineas(Ejemplos.mesaI1(), s to s.formatos[0]), conLineas(Ejemplos.barra("Paco"), s to s.formatos[0])), donde)!!
        assertEquals(listOf("está en la cuenta abierta de la mesa I1 (1 línea)", "está en la cuenta abierta de la barra «Paco» (1 línea)"), b.vinculos)
        assertEquals("Cóbralas o anula esas líneas antes.", b.queHacer)
    }

    @Test
    fun `sin líneas vivas no hay bloqueo`() {
        assertNull(bloqueoBajaPlato(Ejemplos.SECRETO.id, listOf(Ejemplos.mesaI1()), donde))
    }

    @Test
    fun `quitar un formato con líneas abiertas se bloquea`() {
        val s = Ejemplos.SECRETO
        val f = s.formatos[0]
        val b = bloqueoQuitarFormatos(mapOf(f.id to f.nombre), listOf(conLineas(Ejemplos.mesaI1(), s to f)), donde)!!
        assertEquals(listOf("el formato «${f.nombre}» está en la cuenta abierta de la mesa I1 (1 línea)"), b.vinculos)
        assertEquals("guardar", b.enUso(s.nombre, "guardar").accion)
    }

    @Test
    fun `una familia con platos activos no se da de baja`() {
        assertEquals(listOf("tiene 1 producto activo: Secreto ibérico"), bloqueoBajaFamilia(listOf(Ejemplos.SECRETO))!!.vinculos)
        assertEquals("Da de baja ese producto antes.", bloqueoBajaFamilia(listOf(Ejemplos.SECRETO))!!.queHacer)
        val dos = bloqueoBajaFamilia(listOf(Ejemplos.SECRETO, Ejemplos.CANA))!!
        assertEquals(listOf("tiene 2 productos activos: Secreto ibérico, Caña"), dos.vinculos)
        assertEquals("Da de baja esos productos antes.", dos.queHacer)
        assertNull(bloqueoBajaFamilia(emptyList()))
    }

    @Test
    fun `un maestro usado por un plato activo no se da de baja`() {
        val b = bloqueoBajaNombreFormato("fn-plato", listOf(Ejemplos.SECRETO, Ejemplos.CANA))!!
        assertEquals(listOf("lo usa 1 producto activo: Secreto ibérico"), b.vinculos)
        assertEquals("Quítalo de esos productos o elige otro formato antes.", b.queHacer)
        assertNull(bloqueoBajaNombreFormato("fn-tapa", listOf(Ejemplos.SECRETO)))
    }

    @Test
    fun `no se guarda un plato en una familia de baja`() {
        val f = Familia("fam-x", "Postres", 1)
        assertEquals(listOf("la familia «Postres» está de baja"), bloqueoFamiliaDestino(f, activa = false)!!.vinculos)
        assertNull(bloqueoFamiliaDestino(f, activa = true))
    }

    @Test
    fun `recuperar un plato exige familia y maestros activos`() {
        val s = Ejemplos.SECRETO
        val maestros = Ejemplos.NOMBRES_FORMATO.map { if (it.id == "fn-racion") it.copy(activo = false) else it }
        val b = bloqueoRecuperarPlato(s, Familia(s.familiaId, "Carnes", 1), familiaActiva = false, maestros)!!
        assertEquals(listOf("su familia «Carnes» está de baja", "el formato «Ración» está de baja"), b.vinculos)
        assertEquals("Recupera antes la familia o el formato.", b.queHacer)
        val e = b.enUso("Secreto", "recuperar")
        assertEquals("No se puede recuperar «Secreto»", e.titulo)
        assertEquals("No se puede recuperar «Secreto»: su familia «Carnes» está de baja; el formato «Ración» está de baja. Recupera antes la familia o el formato.", e.message)
        assertNull(bloqueoRecuperarPlato(s, Familia(s.familiaId, "Carnes", 1), true, Ejemplos.NOMBRES_FORMATO))
    }

    @Test
    fun `al recuperar un plato solo cuentan los maestros de sus formatos activos`() {
        val s = Ejemplos.SECRETO
        val maestros = Ejemplos.NOMBRES_FORMATO.map { if (it.id == "fn-racion") it.copy(activo = false) else it }
        assertNull(bloqueoRecuperarPlato(s, Familia(s.familiaId, "Carnes", 1), true, maestros, formatosActivos = emptyList()))
    }

    @Test
    fun `EnUso es un ErrorCuenta`() {
        val e: ErrorCuenta = ErrorCuenta.EnUso("Tapa", listOf("x"), "y")
        assertEquals("No se puede dar de baja «Tapa»: x. y", e.message)
    }
}
