package es.laterraza.tpv.domain.sala

import es.laterraza.tpv.domain.carta.ErrorCampo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SalaEdicionTest {

    private val interior = Zona("z-int", "Interior", tieneMesas = true, orden = 1)
    private val barra = Zona("barra", "Barra", tieneMesas = false, orden = 2)
    private val activa = ZonaGestion(interior, true)

    @Test
    fun `nombre de zona obligatorio, corto y sin repetir`() {
        assertEquals(listOf(ErrorCampo("nombre", "falta el nombre")), erroresZona("  ", emptyList()))
        assertEquals(listOf(ErrorCampo("nombre", "como mucho 20 letras")), erroresZona("x".repeat(21), emptyList()))
        assertEquals(listOf(ErrorCampo("nombre", "ya hay una zona con ese nombre")), erroresZona(" térraza ", listOf("Terraza")))
        assertEquals(emptyList<ErrorCampo>(), erroresZona("Terraza", listOf("Interior")))
    }

    @Test
    fun `mesa con nombre, plazas y zona válidos`() {
        assertEquals(emptyList<ErrorCampo>(), erroresMesa("T4", 4, activa, listOf("T3")))
        assertEquals(
            listOf(ErrorCampo("nombre", "como mucho 8 letras"), ErrorCampo("plazas", "de 1 a 99"), ErrorCampo("zona", "elige una zona")),
            erroresMesa("Terraza10", 0, null, emptyList()),
        )
        assertEquals(listOf(ErrorCampo("nombre", "ya hay una mesa con ese nombre")), erroresMesa("t4", 4, activa, listOf("T4")))
        assertEquals(listOf(ErrorCampo("plazas", "de 1 a 99")), erroresMesa("T4", null, activa, emptyList()))
        assertEquals(listOf(ErrorCampo("zona", "la zona «Interior» está de baja")), erroresMesa("T4", 4, activa.copy(activa = false), emptyList()))
        assertEquals(listOf(ErrorCampo("zona", "la barra no tiene mesas")), erroresMesa("T4", 4, ZonaGestion(barra, true), emptyList()))
    }

    @Test
    fun `la serie genera los nombres sin ceros a la izquierda`() {
        assertEquals(listOf("T1", "T2", "T3"), nombresSerie(" T ", 1, 3))
        assertEquals(listOf("9", "10"), nombresSerie("", 9, 10))
    }

    @Test
    fun `la serie comprueba límites, longitud y choques`() {
        assertEquals(emptyList<ErrorCampo>(), erroresSerie("T", 1, 10, 4, activa, listOf("I1")))
        assertEquals(
            listOf(ErrorCampo("desde", "un número desde 0"), ErrorCampo("hasta", "un número desde 0")),
            erroresSerie("T", null, -1, 4, activa, emptyList()),
        )
        assertEquals(listOf(ErrorCampo("hasta", "igual o mayor que «desde»")), erroresSerie("T", 5, 4, 4, activa, emptyList()))
        assertEquals(listOf(ErrorCampo("hasta", "como mucho 50 mesas")), erroresSerie("T", 1, 51, 4, activa, emptyList()))
        assertEquals(listOf(ErrorCampo("prefijo", "los nombres pasan de 8 letras")), erroresSerie("Terraza", 9, 10, 4, activa, emptyList()))
        assertEquals(listOf(ErrorCampo("prefijo", "ya existen T3, T4")), erroresSerie("T", 1, 5, 4, activa, listOf("t3", "T4", "I1")))
        assertEquals(listOf(ErrorCampo("plazas", "de 1 a 99")), erroresSerie("T", 1, 2, 100, activa, emptyList()))
    }

    @Test
    fun `la barra no se da de baja y una zona con mesas tampoco`() {
        val b = bloqueoBajaZona(barra, emptyList())!!
        assertEquals(listOf("es la barra: siempre tiene que haber una"), b.vinculos)
        assertEquals("Puedes cambiarle el nombre o el orden.", b.queHacer)
        val una = bloqueoBajaZona(interior, listOf(Mesa("m1", interior.id, "I1", 4, 1)))!!
        assertEquals(listOf("tiene 1 mesa activa: I1"), una.vinculos)
        assertEquals("Dala de baja o muévela a otra zona antes.", una.queHacer)
        val dos = bloqueoBajaZona(interior, listOf(Mesa("m1", interior.id, "I1", 4, 1), Mesa("m2", interior.id, "I2", 4, 2)))!!
        assertEquals(listOf("tiene 2 mesas activas: I1, I2"), dos.vinculos)
        assertEquals("Dalas de baja o muévelas a otra zona antes.", dos.queHacer)
        assertNull(bloqueoBajaZona(interior, emptyList()))
    }

    @Test
    fun `una mesa con cuenta abierta no se da de baja y sin zona activa no se recupera`() {
        assertEquals("Cóbrala o anúlala antes.", bloqueoBajaMesa(true)!!.queHacer)
        assertNull(bloqueoBajaMesa(false))
        val r = bloqueoRecuperarMesa(activa.copy(activa = false))!!
        assertEquals(listOf("su zona «Interior» está de baja"), r.vinculos)
        assertEquals("Recupera antes la zona Interior.", r.queHacer)
        assertNull(bloqueoRecuperarMesa(activa))
    }

    @Test
    fun `reordenar renumera desde 1 y devuelve solo lo que cambia`() {
        val lista = listOf("a" to 1, "b" to 2, "c" to 5)
        assertEquals(mapOf("b" to 1, "a" to 2, "c" to 3), reordenar(lista, { it.first }, { it.second }, "b", -1))
        assertEquals(emptyMap<String, Int>(), reordenar(lista, { it.first }, { it.second }, "a", -1))
        assertEquals(emptyMap<String, Int>(), reordenar(lista, { it.first }, { it.second }, "x", 1))
    }

    @Test
    fun `el siguiente orden cuenta también lo dado de baja`() {
        val sala = SalaGestion(
            listOf(activa, ZonaGestion(barra.copy(orden = 7), false)),
            listOf(MesaGestion(Mesa("m1", interior.id, "I1", 4, 3), false), MesaGestion(Mesa("m2", interior.id, "I2", 4, 1), true)),
        )
        assertEquals(8, sala.siguienteOrdenZona())
        assertEquals(4, sala.siguienteOrdenMesa(interior.id))
        assertEquals(1, sala.siguienteOrdenMesa("otra"))
        assertEquals(listOf("I2"), sala.mesasActivasDe(interior.id).map { it.nombre })
        assertEquals(listOf(interior), sala.zonasActivas)
    }
}
