package es.laterraza.tpv.application.fiscal

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.EstadoEnAeat
import es.laterraza.tpv.domain.fiscal.EstadoRegistroAeat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Monta la petición que se envía a la AEAT con los registros ya guardados. */
fun interface ConstructorPeticion {
    fun peticion(cabecera: CabeceraRemision, registros: List<String>): String
}

/** Lo que la caja tiene que atender mientras está en marcha. En la release no hay nada. */
fun interface TareaFiscal {
    /** No vuelve mientras no se cancele, salvo que no haya nada que hacer nunca. */
    suspend fun atender(alFallar: (Exception) -> Unit)
}

/**
 * Envía a la AEAT los registros pendientes, en el orden de la cadena y un lote cada vez (Plan, Tarea 8). El orden, las
 * esperas y la reserva los lleva la cola ([FiscalDeliveryRepository]); aquí se decide qué hacer con cada respuesta, según
 * la descripción del servicio web de la AEAT (§5.1):
 *
 * - **Contesta:** se guarda el resultado de cada registro antes de seguir.
 * - **Avería suya, o no contesta:** se reenvía el mismo mensaje, byte a byte, cada vez más tarde hasta una hora.
 * - **La petición está mal** (`Client`): repetirla no sirve. La cola se detiene hasta que alguien lo arregle.
 *
 * Nunca se emite otra factura ni se cambia una ya emitida. Tras un envío sin respuesta, la AEAT puede tenerla: el
 * reenvío vuelve entonces como duplicado y se comprueba que lo que guarda es esta factura y no otra con su número.
 */
class ProcesadorFiscal(
    private val entrega: FiscalDeliveryRepository,
    private val aeat: AeatPort,
    private val peticion: ConstructorPeticion,
    private val modo: ModoFiscalActual,
    private val reloj: Clock,
) : TareaFiscal {

    /** Una sola petición a la vez aunque se llame desde dos sitios. */
    private val turno = Mutex()

    override suspend fun atender(alFallar: (Exception) -> Unit) {
        while (true) {
            val antes = entrega.observarEstado().first()
            val proximo = try {
                procesarPendientes()
                entrega.proximoEnvioTs()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                alFallar(e)
                reloj.ahora() + ESPERA_MINIMA_MS
            }
            val espera = (proximo?.let { it - reloj.ahora() } ?: Long.MAX_VALUE).coerceIn(PAUSA_MS, REVISION_MS)
            // Despierta a su hora, o antes si entra una factura.
            withTimeoutOrNull(espera) { entrega.observarEstado().first { it.pendientes > antes.pendientes } }
        }
    }

    /** Envía lo que toque ahora. Devuelve cuántos registros tienen respuesta nueva de la AEAT. */
    suspend fun procesarPendientes(): Int = turno.withLock {
        var respondidos = 0
        while (modo.emiteFacturas) {
            val reservado = entrega.reservarLote(reloj.ahora(), MAXIMO_POR_LOTE) ?: break
            if (!enviar(conPeticion(reservado))) break
            respondidos += reservado.registros.size
        }
        respondidos
    }

    /** La petición se guarda antes de salir: tras un corte se reenvía esa misma y no una nueva. */
    private suspend fun conPeticion(lote: LoteFiscal): LoteFiscal {
        if (lote.requestXml != null) return lote
        val xml = peticion.peticion(lote.cabecera, lote.registros.map { it.xml })
        entrega.guardarPeticion(lote.id, lote.leaseToken, xml)
        return lote.copy(requestXml = xml)
    }

    /** true si la AEAT contestó y quedó guardado. */
    private suspend fun enviar(lote: LoteFiscal): Boolean {
        val respuesta = when (val r = aeat.registrar(lote)) {
            is ResultadoEnvio.Recibida -> r.respuesta
            is ResultadoEnvio.Fallo -> return aplazar(lote, r.error)
        }
        val registros = respuesta.registros.map { linea ->
            if (linea.duplicado == null) {
                linea
            } else {
                when (val r = aclararDuplicado(lote, linea)) {
                    is ResultadoEnvio.Recibida -> r.respuesta
                    is ResultadoEnvio.Fallo -> return aplazar(lote, r.error)
                }
            }
        }
        entrega.guardarRespuesta(lote.id, lote.leaseToken, respuesta.copy(registros = registros), reloj.ahora())
        return true
    }

    /** Siempre false: no hubo respuesta que guardar. */
    private suspend fun aplazar(lote: LoteFiscal, error: ErrorEnvioFiscal): Boolean {
        if (error is ErrorEnvioFiscal.SoapClient) {
            entrega.detener(lote.id, lote.leaseToken, error)
        } else {
            val espera = if (error == ErrorEnvioFiscal.Red) ESPERA_MINIMA_MS else esperaTras(lote.intentos)
            entrega.reprogramar(lote.id, lote.leaseToken, lote.registros.map { it.id }, reloj.ahora() + espera, error)
        }
        return false
    }

    /**
     * La AEAT ya tiene un registro con este número. Si su huella es la nuestra, llegó en un envío anterior y vale lo que
     * diga que consta. Si no, es otra factura con el mismo número (p. ej. tras restaurar una copia antigua): no se puede
     * dar por enviada y hay que mirarlo.
     */
    private suspend fun aclararDuplicado(lote: LoteFiscal, linea: ResultadoRegistroAeat): ResultadoEnvio<ResultadoRegistroAeat> {
        val registro = lote.registros.single { it.id == linea.recordId }
        val consta = when (val r = aeat.consultar(lote.cabecera.obligado, registro.factura)) {
            is ResultadoEnvio.Recibida -> r.respuesta
            is ResultadoEnvio.Fallo -> return r
        }
        val estado = when {
            consta.huella != registro.huella -> EstadoRegistroAeat.INCORRECTO
            consta.estado == EstadoEnAeat.CORRECTO -> EstadoRegistroAeat.CORRECTO
            consta.estado == EstadoEnAeat.ACEPTADO_CON_ERRORES -> EstadoRegistroAeat.ACEPTADO_CON_ERRORES
            else -> EstadoRegistroAeat.INCORRECTO
        }
        return ResultadoEnvio.Recibida(linea.copy(estado = estado))
    }

    companion object {
        const val MAXIMO_POR_LOTE = 1000
        const val ESPERA_MINIMA_MS = 60_000L
        const val ESPERA_MAXIMA_MS = 3_600_000L

        /** Para no dar vueltas sin pausa si la hora de la tablet salta. */
        private const val PAUSA_MS = 1_000L

        /** Aunque no haya nada apuntado, se vuelve a mirar: el modo puede haber cambiado. */
        private const val REVISION_MS = 60_000L

        /** 1, 2, 4… minutos, hasta una hora. La AEAT pide reintentos periódicos y no fija cuánto. */
        internal fun esperaTras(intentos: Int): Long =
            (ESPERA_MINIMA_MS shl intentos.coerceIn(0, 10)).coerceAtMost(ESPERA_MAXIMA_MS)
    }
}
