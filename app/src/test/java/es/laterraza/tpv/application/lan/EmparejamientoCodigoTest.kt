package es.laterraza.tpv.application.lan

import es.laterraza.tpv.application.Escenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.coroutines.test.runTest

class EmparejamientoCodigoTest {

    private val e = Escenario().also { it.sesion.abrir() }
    private val crear = CrearInvitacion(e.emparejamientos, e.empleados, e.jornada, e.secretos, e.sesion, e.reloj)
    private val pedir = PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj)

    @Test
    fun `la invitación trae un código corto y vale tecleado con guion y en minúsculas`() = runTest {
        val inv = crear("Móvil", "emp-encargado")
        assertEquals("K7M4Q2XP", inv.codigoCorto)
        val id = pedir("k7m4-q2xp", "Emulador")
        assertEquals(id, e.emparejamientos.solicitud.value?.id)
    }

    @Test
    fun `el código corto es de un solo uso`() = runTest {
        crear("Móvil", "emp-encargado")
        pedir("K7M4Q2XP", "Emulador")
        try {
            pedir("K7M4Q2XP", "Otro")
            throw AssertionError("tenía que fallar")
        } catch (x: ErrorLan.CodigoCaducado) {
        }
    }

    @Test
    fun `cinco códigos malos anulan la invitación`() = runTest {
        crear("Móvil", "emp-encargado")
        repeat(FALLOS_CODIGO) { runCatching { pedir("AAAAAAAA", "Intruso") } }
        assertNull(e.emparejamientos.invitacion.value)
        try {
            pedir("K7M4Q2XP", "Emulador")
            throw AssertionError("tenía que fallar")
        } catch (x: ErrorLan.CodigoCaducado) {
        }
    }

    @Test
    fun `cuatro fallos no la anulan`() = runTest {
        crear("Móvil", "emp-encargado")
        repeat(FALLOS_CODIGO - 1) { runCatching { pedir("AAAAAAAA", "Intruso") } }
        pedir("K7M4Q2XP", "Emulador")
    }

    @Test
    fun `lo tecleado con espacios y minúsculas se sondea igual crudo que normalizado`() = runTest {
        crear("Móvil", "emp-encargado")
        val id = pedir(" k7m4-q2xp ", "Emulador")
        val consultar = ConsultarEmparejamiento(e.emparejamientos, e.reloj)
        assertEquals(EstadoEmparejamiento.Pendiente, consultar(id, "K7M4Q2XP"))
        assertEquals(EstadoEmparejamiento.Pendiente, consultar(id, " k7m4-q2xp "))
    }

    @Test
    fun `una invitación nueva reinicia el contador de fallos`() = runTest {
        crear("Móvil", "emp-encargado")
        repeat(FALLOS_CODIGO - 1) { runCatching { pedir("AAAAAAAA", "Intruso") } }
        crear("Móvil", "emp-encargado")
        repeat(FALLOS_CODIGO - 1) { runCatching { pedir("AAAAAAAA", "Intruso") } }
        pedir("K7M4Q2XP", "Emulador")
    }

    @Test
    fun `un código malo con la longitud del QR también cuenta`() = runTest {
        crear("Móvil", "emp-encargado")
        repeat(FALLOS_CODIGO) { runCatching { pedir("x".repeat(22), "Intruso") } }
        assertNull(e.emparejamientos.invitacion.value)
    }

    @Test
    fun `una invitación caducada rechaza el código corto`() = runTest {
        crear("Móvil", "emp-encargado")
        e.reloj.ts += VIGENCIA_EMPAREJAMIENTO_MS
        try {
            pedir("K7M4Q2XP", "Emulador")
            throw AssertionError("tenía que fallar")
        } catch (x: ErrorLan.CodigoCaducado) {
        }
    }
}
