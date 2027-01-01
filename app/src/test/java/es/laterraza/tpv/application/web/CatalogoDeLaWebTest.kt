package es.laterraza.tpv.application.web

import es.laterraza.tpv.di.CatalogoModule
import javax.inject.Named
import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogoDeLaWebTest {

    /** Un cambio de existencias o de costes no tiene por qué volver a armar una carta que no los lleva. */
    @Test
    fun `la carta pública lee el catálogo sin costes`() {
        val pide = ArmarCartaPublica::class.java.constructors.single().parameterAnnotations.first().filterIsInstance<Named>().map { it.value }
        val da = CatalogoModule::class.java.declaredMethods.filter { m -> m.parameterTypes.map { it.simpleName } == listOf("RoomCatalogRepository") }
            .flatMap { it.annotations.filterIsInstance<Named>() }.map { it.value }
        assertEquals(1, pide.size)
        assertEquals(pide, da)
    }
}
