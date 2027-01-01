package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.resumen
import org.junit.Assert.assertEquals
import org.junit.Test

class ResumenRegistroTest {

    private val nombres = NombresCarta(emptyMap(), emptyMap(), emptyMap())

    @Test
    fun `los campos nuevos del producto se leen en el Registro, aunque la descripción lleve punto y coma`() {
        val p = Ejemplos.SECRETO
        val nuevo = p.copy(descripcion = "Rico; nombre=otro", fueraDeCarta = true, alergenosRevisados = true)
        assertEquals(
            "Fuera de carta: no · Alérgenos revisados: no · Descripción: —" to
                "Fuera de carta: sí · Alérgenos revisados: sí · Descripción: Rico; nombre=otro",
            antesYDespues(p.resumen(), nuevo.resumen(), false, null, nombres),
        )
    }

    @Test
    fun `una familia que deja de verse en la web se lee en el Registro`() {
        val f = Familia("f", "Carnes", 1)
        val oculta = f.copy(enWeb = false)
        assertEquals("Se ve en la web: sí" to "Se ve en la web: no", antesYDespues(f.resumen(), oculta.resumen(), false, null, nombres))
        assertEquals("Se ve en la web: no" to "Se ve en la web: sí", antesYDespues(oculta.resumen(), f.resumen(), false, null, nombres))
    }

    @Test
    fun `quitar las marcas del producto también se lee sí y no`() {
        val marcado = Ejemplos.SECRETO.copy(fueraDeCarta = true, alergenosRevisados = true)
        assertEquals(
            "Fuera de carta: sí · Alérgenos revisados: sí" to "Fuera de carta: no · Alérgenos revisados: no",
            antesYDespues(marcado.resumen(), Ejemplos.SECRETO.resumen(), false, null, nombres),
        )
    }
}
