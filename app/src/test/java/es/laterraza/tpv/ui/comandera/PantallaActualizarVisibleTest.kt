package es.laterraza.tpv.ui.comandera

import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.domain.lan.ResultadoVersion
import es.laterraza.tpv.ui.core.cuenta.EstadoEnvio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cuándo sale la pantalla completa de actualizar (spec de la entrega 5, §5.2). */
class PantallaActualizarVisibleTest {

    private val sinEmparejar: List<PasoComandera> = listOf(
        PasoComandera.Emparejar,
        PasoComandera.Codigo(),
        PasoComandera.ConfirmarHuella("192.168.1.10", 8443, "ab".repeat(32), "codigo"),
        PasoComandera.Esperando(DatosQr("192.168.1.10", 8443, "ab".repeat(32), "codigo"), "sol-1"),
    )

    private val emparejados: List<PasoComandera> = listOf(
        PasoComandera.Cargando,
        PasoComandera.QuienEres(empleados = emptyList(), elegido = null),
        PasoComandera.Inicio(SesionDto("ses-1", "emp-paco", "Paco", 0L)),
    )

    private val incompatibles = listOf(ResultadoVersion.ACTUALIZAR_MOVIL, ResultadoVersion.ACTUALIZAR_CAJA)

    @Test
    fun `un móvil sin emparejar nunca ve la pantalla de actualizar`() {
        for (paso in sinEmparejar) for (r in ResultadoVersion.entries) {
            assertFalse("$paso con $r", muestraPantallaActualizar(paso, r))
        }
    }

    @Test
    fun `emparejado con versión incompatible la ve`() {
        for (paso in emparejados) for (r in incompatibles) {
            assertTrue("$paso con $r", muestraPantallaActualizar(paso, r))
        }
    }

    @Test
    fun `con HAY_NUEVA o SIN_CAMBIOS no sale`() {
        for (paso in emparejados) {
            assertFalse(muestraPantallaActualizar(paso, ResultadoVersion.HAY_NUEVA))
            assertFalse(muestraPantallaActualizar(paso, ResultadoVersion.SIN_CAMBIOS))
        }
    }

    @Test
    fun `se comprueba al llegar a Cargando, al PIN y a Inicio desde otra clase de paso`() {
        for (nuevo in emparejados) for (anterior in sinEmparejar + emparejados) {
            val distinta = anterior::class != nuevo::class
            assertEquals("$anterior -> $nuevo", distinta, debeComprobarAlCambiarDePaso(anterior, nuevo))
        }
    }

    @Test
    fun `no se comprueba en cada tecla del PIN ni al llegar a un paso sin emparejar`() {
        val vacio = PasoComandera.QuienEres(empleados = emptyList(), elegido = null)
        assertFalse(debeComprobarAlCambiarDePaso(vacio, vacio.copy(pin = "12")))
        for (nuevo in sinEmparejar) for (anterior in emparejados + sinEmparejar) {
            assertFalse("$anterior -> $nuevo", debeComprobarAlCambiarDePaso(anterior, nuevo))
        }
    }

    @Test
    fun `el envío en camino es la cuenta ocupada o enviando`() {
        assertFalse(envioEnCamino(false, EstadoEnvio.Nada))
        assertFalse(envioEnCamino(false, EstadoEnvio.Enviada))
        assertFalse(envioEnCamino(false, EstadoEnvio.Fallo("x")))
        assertTrue(envioEnCamino(true, EstadoEnvio.Nada))
        assertTrue(envioEnCamino(false, EstadoEnvio.Enviando))
        assertEquals(true, envioEnCamino(true, EstadoEnvio.Enviando))
    }
}
