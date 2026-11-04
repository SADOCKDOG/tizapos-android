package es.laterraza.tpv.domain.lan

import org.junit.Assert.assertEquals
import org.junit.Test

class VersionesTest {
    private fun decide(caja: VersionCaja?) = decidirVersion(versionCodeMovil = 5, protocoloMovil = 2, caja = caja)

    @Test fun `sin leer la caja no cambia nada`() = assertEquals(ResultadoVersion.SIN_CAMBIOS, decide(null))
    @Test fun `misma versión`() = assertEquals(ResultadoVersion.SIN_CAMBIOS, decide(VersionCaja(5, 2)))
    @Test fun `móvil más nuevo y compatible`() = assertEquals(ResultadoVersion.SIN_CAMBIOS, decide(VersionCaja(4, 2)))
    @Test fun `caja más nueva y compatible`() = assertEquals(ResultadoVersion.HAY_NUEVA, decide(VersionCaja(6, 2)))
    @Test fun `protocolo de la caja mayor`() = assertEquals(ResultadoVersion.ACTUALIZAR_MOVIL, decide(VersionCaja(6, 3)))
    @Test fun `protocolo de la caja menor`() = assertEquals(ResultadoVersion.ACTUALIZAR_CAJA, decide(VersionCaja(4, 1)))
    @Test fun `el protocolo manda sobre la versión`() = assertEquals(ResultadoVersion.ACTUALIZAR_CAJA, decide(VersionCaja(9, 1)))
}
