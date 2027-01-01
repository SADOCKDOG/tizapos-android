package es.laterraza.tpv.application.web

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** Una clave inventada, con su comprobación calculada por `web/herramientas/clave.py`. */
const val CLAVE_WEB = "CARTAFALSADEPRUEBASPARAKTN49"
const val OTRA_CLAVE_WEB = "SEGUNDAFALSAPARAPRUEBAS234D2"

class FakeAlmacenConfigWeb(inicial: ConfigWeb = ConfigWeb(), var claveGuardada: String? = null) : AlmacenConfigWeb {
    val flujo = MutableStateFlow(inicial)
    var numero = 0L
    var ultimo: Long? = null

    /** Lo que lanza al pedir el siguiente número. */
    var fallo: Throwable? = null

    override fun observar() = flujo
    override suspend fun guardar(c: ConfigWeb, clave: String?) {
        if (c.direccion != flujo.value.direccion) ultimo = null
        if (clave != null) claveGuardada = clave
        flujo.value = c
    }
    override suspend fun clave() = claveGuardada
    override suspend fun borrar() {
        claveGuardada = null
        ultimo = null
        numero = 0
        flujo.value = ConfigWeb()
    }
    override suspend fun siguienteNumero(minimo: Long): Long {
        fallo?.let { throw it }
        numero = maxOf(minimo, numero + 1)
        return numero
    }
    override suspend fun ultimoEnvio() = ultimo
    override suspend fun guardarUltimoEnvio(ts: Long) { ultimo = ts }
    override suspend fun apagadaEntregada(enviada: ConfigWeb) {
        flujo.compareAndSet(enviada, enviada.copy(apagadaPendiente = false))
    }
}

/** Contesta lo que haya en [respuestas], en orden, y después [siempre]. */
class FakeCartero(private val ahora: () -> Long) : Cartero {
    data class Envio(val ts: Long, val numero: Long, val cuerpo: String)

    val envios = mutableListOf<Envio>()
    val respuestas = ArrayDeque<ResultadoEnvio>()
    var siempre: ResultadoEnvio = ResultadoEnvio.Ok

    /** Lo que lanza el siguiente envío, una vez. */
    var fallo: Throwable? = null

    /** Puesto, los envíos se quedan esperando hasta que se complete. */
    var colgado: CompletableDeferred<Unit>? = null

    override suspend fun enviar(numero: Long, cuerpo: String): ResultadoEnvio {
        envios += Envio(ahora(), numero, cuerpo)
        fallo?.let {
            fallo = null
            throw it
        }
        colgado?.await()
        return respuestas.removeFirstOrNull() ?: siempre
    }
}
