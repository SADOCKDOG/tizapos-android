package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.Ejemplos.ACTOR
import es.laterraza.tpv.domain.Ejemplos.CANA
import es.laterraza.tpv.domain.Ejemplos.SECRETO
import es.laterraza.tpv.domain.Ejemplos.SEGUNDOS
import es.laterraza.tpv.domain.Ejemplos.T0
import es.laterraza.tpv.domain.sala.Pase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvisoEsperaTest {

    private val ids = Ejemplos.ids()
    private val min = 60_000L

    private fun pases(aviso: Int?) = Ejemplos.PASES + (SEGUNDOS.id to SEGUNDOS.copy(avisoMinutos = aviso))

    /** Una caña (sale al enviar) y un secreto (Segundos, espera), enviados en T0. */
    private fun enviada(aviso: Int?): Pair<Cuenta, Map<String, Pase>> {
        val p = pases(aviso)
        val c = Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA)).anadirLinea(Ejemplos.linea(SECRETO))
        return c.enviar(p, Ejemplos.PUESTOS, T0, ACTOR, ids).cuenta to p
    }

    @Test
    fun `sin aviso en el pase no avisa nunca`() {
        val (c, p) = enviada(null)
        assertNull(c.avisoEspera(p, T0 + 600 * min))
    }

    @Test
    fun `avisa a partir del minuto marcado, contando desde el envío`() {
        val (c, p) = enviada(20)
        assertNull(c.avisoEspera(p, T0 + 20 * min - 1))
        assertEquals(AvisoEspera("Segundos", 20), c.avisoEspera(p, T0 + 20 * min))
        assertEquals("Segundos en espera desde hace 25 min", c.avisoEspera(p, T0 + 25 * min)!!.texto)
    }

    @Test
    fun `al marchar el pase deja de avisar`() {
        val (c, p) = enviada(20)
        val marchada = c.marcharPase(SEGUNDOS.id, T0 + min, ACTOR, ids).cuenta
        assertNull(marchada.avisoEspera(p, T0 + 60 * min))
    }

    @Test
    fun `con dos envíos cuenta el que lleva más rato`() {
        val (c, p) = enviada(20)
        val otra = c.anadirLinea(Ejemplos.linea(SECRETO)).enviar(p, Ejemplos.PUESTOS, T0 + 10 * min, ACTOR, ids).cuenta
        assertEquals(31L, otra.avisoEspera(p, T0 + 30 * min)!!.minutos) // ROTA A PROPÓSITO: prueba del rojo en GitHub
    }
}
