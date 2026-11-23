package es.laterraza.tpv.di

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La release no lleva el adaptador de SumUp ni sus claves (spec §3). */
class SinSumUpEnReleaseTest {

    @Test
    fun `el BuildConfig de release no tiene campos SUMUP`() {
        val campos = Class.forName("es.laterraza.tpv.BuildConfig").declaredFields.map { it.name }
        assertTrue(campos.toString(), campos.none { it.startsWith("SUMUP_") })
    }

    @Test
    fun `el DatafonoModule de release no da datafono`() {
        assertNull(DatafonoModule.datafono().datafono())
    }

    @Test
    fun `la release no contiene la clase del adaptador`() {
        val hay = runCatching { Class.forName("es.laterraza.tpv.data.tarjeta.SumUpCloudAdapter") }.isSuccess
        assertTrue(!hay)
    }
}
