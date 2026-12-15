package es.laterraza.tpv.data.fiscal

import android.content.SharedPreferences
import es.laterraza.tpv.application.fiscal.AeatPort
import es.laterraza.tpv.application.fiscal.FacturaEnAeat
import es.laterraza.tpv.application.fiscal.LoteFiscal
import es.laterraza.tpv.application.fiscal.ModoFiscal
import es.laterraza.tpv.application.fiscal.ModoFiscalActual
import es.laterraza.tpv.application.fiscal.RespuestaConsulta
import es.laterraza.tpv.application.fiscal.RespuestaRemision
import es.laterraza.tpv.application.fiscal.ResultadoEnvio
import es.laterraza.tpv.application.fiscal.ResultadoRegistroAeat
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.EstadoEnAeat
import es.laterraza.tpv.domain.fiscal.EstadoGlobalAeat
import es.laterraza.tpv.domain.fiscal.EstadoRegistroAeat

/**
 * El modo de la app de pruebas: [ModoFiscal.ENSAYO] hasta que se active a propósito el perfil sintético. Se conserva
 * al reiniciar, para que un ticket reimpreso salga igual.
 */
class ModoFiscalDePruebas(private val preferencias: SharedPreferences) : ModoFiscalActual {
    var perfilSintetico: Boolean
        get() = preferencias.getBoolean(PERFIL, false)
        set(valor) = preferencias.edit().putBoolean(PERFIL, valor).apply()

    override fun modo() = if (perfilSintetico) ModoFiscal.PRUEBAS else ModoFiscal.ENSAYO

    companion object {
        const val PREFERENCIAS = "fiscal_pruebas"
        private const val PERFIL = "perfil_sintetico"
    }
}

/** Permiso para salir a la AEAT de pruebas. Vive en memoria: al reiniciar la app se vuelve al puerto falso. */
class SesionAeatPruebas {
    @Volatile
    var abierta = false
        private set

    fun abrir() {
        abierta = true
    }

    fun cerrar() {
        abierta = false
    }
}

/** Con la [sesion] cerrada todo va al puerto [falso] y no se abre ninguna conexión; abierta, al [real] de pruebas. */
class AeatPortDePruebas(
    private val sesion: SesionAeatPruebas,
    private val falso: AeatPort,
    private val real: () -> AeatPort,
) : AeatPort {
    private fun puerto() = if (sesion.abierta) real() else falso

    override suspend fun registrar(lote: LoteFiscal) = puerto().registrar(lote)

    override suspend fun consultar(obligado: DatosObligadoAeat, factura: FacturaEnAeat) = puerto().consultar(obligado, factura)
}

/** Una AEAT de mentira, sin red, que da por bueno todo lo que recibe. */
class AeatPortFalso : AeatPort {
    override suspend fun registrar(lote: LoteFiscal): ResultadoEnvio<RespuestaRemision> = ResultadoEnvio.Recibida(
        RespuestaRemision(
            idPeticion = null,
            csv = "FALSO-${lote.id}",
            tiempoEsperaEnvio = 60,
            resultadoGlobal = EstadoGlobalAeat.CORRECTO,
            registros = lote.registros.map { ResultadoRegistroAeat(it.id, EstadoRegistroAeat.CORRECTO, emptyList(), emptyList()) },
        ),
    )

    override suspend fun consultar(obligado: DatosObligadoAeat, factura: FacturaEnAeat): ResultadoEnvio<RespuestaConsulta> =
        ResultadoEnvio.Recibida(RespuestaConsulta(EstadoEnAeat.CORRECTO, huella = null))
}
