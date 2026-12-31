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
            "Fuera de carta: — · Alérgenos revisados: — · Descripción: —" to
                "Fuera de carta: sí · Alérgenos revisados: sí · Descripción: Rico; nombre=otro",
            antesYDespues(p.resumen(), nuevo.resumen(), false, null, nombres),
        )
    }

    @Test
    fun `una familia que deja de verse en la web se lee en el Registro`() {
        val f = Familia("f", "Carnes", 1)
        assertEquals("Se ve en la web: —" to "Se ve en la web: no", antesYDespues(f.resumen(), f.copy(enWeb = false).resumen(), false, null, nombres))
    }
}
