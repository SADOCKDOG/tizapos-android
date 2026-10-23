package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.CADUCIDAD_CAJON_MS
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.LIMITE_AVERIA_MS
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.SIN_IMPRESORA
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.maquetaComanda
import es.laterraza.tpv.domain.impresion.maquetaPrecuenta
import es.laterraza.tpv.domain.impresion.maquetaTicket
import es.laterraza.tpv.domain.impresion.ruta
import es.laterraza.tpv.domain.impresion.tituloCuenta
import es.laterraza.tpv.domain.sala.Puesto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Una avería que dura: qué trabajo la sufre y desde cuándo. */
private typealias Averia = Pair<String, Long>

/**
 * La cola de impresión (§5.2). Una corrutina por impresora activa saca sus trabajos
 * en serie, por hora de creación; las impresoras no se esperan entre sí.
 * Los pendientes siguen en la base: tras reiniciar se vuelven a intentar (puede salir algún duplicado).
 */
@Singleton
class ColaImpresion @Inject constructor(
    private val tx: Transaccion,
    private val trabajos: PrintJobRepository,
    private val impresoras: PrinterRepository,
    private val catalogo: CatalogRepository,
    private val ajustes: AjustesRepository,
    private val cuentas: OrderRepository,
    private val ventas: SaleRepository,
    private val emisores: EmisorRepository,
    private val codificador: CodificadorImpresion,
    private val puerto: PrinterPort,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    private class Contexto(val impresoras: List<Impresora>, val puestos: Map<String, Puesto>, val cajaId: String?) {
        fun destinoDe(t: TrabajoImpresion) = ruta(t, impresoras, puestos, cajaId, emptySet())?.impresora
    }

    /** Ids de los trabajos que ahora mismo están dentro de una impresora: ninguna otra los coge. */
    private val enCurso = ConcurrentHashMap.newKeySet<String>()

    private suspend fun contexto() = Contexto(impresoras.todas(), catalogo.puestos(), ajustes.valor(Ajuste.IMPRESORA_CAJA))

    /**
     * No vuelve mientras no se cancele. Un error de la base no la para: se pasa a [alFallar],
     * se espera [ESPERA_AVERIA_MS] y se sigue.
     */
    suspend fun arrancar(alFallar: (Exception) -> Unit = {}): Unit = coroutineScope {
        // Lo que quedó reclamado en un arranque cancelado ya no está en ninguna impresora.
        enCurso.clear()
        val canales = ConcurrentHashMap<String, Channel<Unit>>()
        fun despertar() = canales.values.forEach { it.trySend(Unit) }

        launch {
            siempre(alFallar) {
                impresoras.observar().collect { lista ->
                    for (i in lista) {
                        if (!i.activa || canales.containsKey(i.id)) continue
                        val canal = Channel<Unit>(Channel.CONFLATED)
                        canales[i.id] = canal
                        launch { atender(i.id, canal, alFallar) }
                    }
                    despertar()
                }
            }
        }
        // Cambiar la impresora de caja puede mandar un trabajo a otra impresora.
        launch { siempre(alFallar) { ajustes.observar(Ajuste.IMPRESORA_CAJA).collect { despertar() } } }
        siempre(alFallar) {
            trabajos.observarPendientes().collect { pendientes ->
                val c = contexto()
                // §4.4: sin impresora, fallido y sin reintento automático. El que está en una impresora no se toca,
                // y se relee por si ha cambiado desde la lista.
                for (t in pendientes) {
                    if (t.id in enCurso || c.destinoDe(t) != null) continue
                    val actual = trabajos.trabajoPorId(t.id) ?: continue
                    if (actual.estado == EstadoTrabajo.PENDIENTE && actual.id !in enCurso) trabajos.actualizar(actual.fallido(SIN_IMPRESORA))
                }
                despertar()
            }
        }
    }

    /** Repite [bloque] sin fin: si lanza, lo pasa a [alFallar], espera y vuelve a empezar. */
    private suspend fun siempre(alFallar: (Exception) -> Unit, bloque: suspend () -> Unit) {
        while (true) aguantando(alFallar, bloque)
    }

    /** Ejecuta [bloque]; un error que no sea cancelar se pasa a [alFallar] y se espera [ESPERA_AVERIA_MS]. */
    private suspend fun aguantando(alFallar: (Exception) -> Unit, bloque: suspend () -> Unit) {
        try {
            bloque()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            alFallar(e)
            delay(ESPERA_AVERIA_MS)
        }
    }

    /** Atiende una impresora. Si está de baja, espera a que la recuperen. */
    private suspend fun atender(id: String, canal: Channel<Unit>, alFallar: (Exception) -> Unit) {
        var averia: Averia? = null
        while (true) aguantando(alFallar) {
            val impresora = impresoras.impresora(id)?.takeIf { it.activa }
            val siguiente = impresora?.let { reclamarSiguiente(id) }
            when {
                // CatalogRepository no avisa si cambia la impresora de un puesto: se mira de nuevo cada cierto tiempo.
                impresora == null || siguiente == null -> withTimeoutOrNull(ESPERA_AVERIA_MS) { canal.receive() }
                siguiente.siguienteIntentoTs > reloj.ahora() -> {
                    enCurso -= siguiente.id
                    withTimeoutOrNull(siguiente.siguienteIntentoTs - reloj.ahora()) { canal.receive() }
                }
                else -> try {
                    averia = procesar(siguiente, impresora, averia?.takeIf { it.first == siguiente.id }, alFallar)
                } finally {
                    enCurso -= siguiente.id
                }
            }
        }
    }

    /**
     * Reclama (atómicamente) el primer pendiente de esta impresora y lo vuelve a leer de la base:
     * la lista pudo quedar obsoleta mientras se esperaba a Room. Quien lo recibe debe soltarlo de [enCurso].
     */
    private suspend fun reclamarSiguiente(id: String): TrabajoImpresion? {
        val c = contexto()
        for (candidato in trabajos.pendientes()) {
            if (c.destinoDe(candidato)?.id != id || !enCurso.add(candidato.id)) continue
            val vale = try {
                trabajos.trabajoPorId(candidato.id)
                    ?.takeIf { it.estado == EstadoTrabajo.PENDIENTE && contexto().destinoDe(it)?.id == id }
            } catch (e: Throwable) {
                enCurso -= candidato.id
                throw e
            }
            if (vale != null) return vale
            enCurso -= candidato.id
        }
        return null
    }

    /**
     * Devuelve la avería que sigue abierta, o null. No captura errores de la base: suben a
     * [aguantando], que avisa y espera; el trabajo sigue PENDIENTE y se vuelve a intentar.
     * El cajón no se repite si pudo abrirse (corte, tiempo agotado) ni espera averías: un cajón tardío no sirve.
     */
    private suspend fun procesar(t: TrabajoImpresion, impresora: Impresora, averia: Averia?, alFallar: (Exception) -> Unit): Averia? {
        val cajon = t.tipo == TipoTrabajo.CAJON
        if (cajon && reloj.ahora() - t.creadoTs > CADUCIDAD_CAJON_MS) return fallar(t, "Caducado")
        val documento = documento(t, impresora.columnas) ?: return null
        when (val estado = puerto.estado(impresora)) {
            EstadoImpresora.SIN_PAPEL, EstadoImpresora.TAPA_ABIERTA, EstadoImpresora.CON_ERROR ->
                return if (cajon) fallar(t, estado.texto) else aplazarPorAveria(t, estado.texto, averia)
            // §6.4: si no responde al estado, se envía igualmente.
            EstadoImpresora.LISTA, EstadoImpresora.SIN_RESPUESTA -> Unit
        }
        return when (val r = puerto.enviar(impresora, codificador.codificar(documento, impresora.columnas))) {
            ResultadoEnvio.OK -> {
                marcarImpreso(t, impresora.id, reloj.ahora(), alFallar)
                null
            }
            ResultadoEnvio.SIN_PAPEL, ResultadoEnvio.TAPA_ABIERTA, ResultadoEnvio.CON_ERROR ->
                if (cajon) fallar(t, r.texto) else aplazarPorAveria(t, r.texto, averia)
            // Si se corta, se repite el trabajo entero (§6.4); al cajón no: quizá ya se abrió.
            ResultadoEnvio.TIEMPO_AGOTADO, ResultadoEnvio.CORTADO ->
                if (cajon) fallar(t, r.texto) else { trabajos.actualizar(t.trasFallo(r.texto, reloj.ahora())); null }
            ResultadoEnvio.NO_CONECTA -> {
                trabajos.actualizar(t.trasFallo(r.texto, reloj.ahora()))
                null
            }
        }
    }

    private suspend fun fallar(t: TrabajoImpresion, texto: String): Averia? {
        trabajos.actualizar(t.fallido(texto))
        return null
    }

    /**
     * El papel ya ha salido: si la base falla, se reintenta el marcado sin volver a enviar.
     * No lanza (salvo al cancelar), así que el trabajo nunca queda FALLIDO por esto.
     */
    private suspend fun marcarImpreso(t: TrabajoImpresion, impresoraId: String, ts: Long, alFallar: (Exception) -> Unit) {
        while (true) {
            try {
                tx.ejecutar {
                    trabajos.actualizar(t.impreso(impresoraId, ts))
                    if (t.tipo == TipoTrabajo.COMANDA || t.tipo == TipoTrabajo.ANULACION) trabajos.marcarComandaImpresa(t.origenId, ts)
                }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                alFallar(e)
                delay(ESPERA_AVERIA_MS)
            }
        }
    }

    /** null si el trabajo ya ha quedado fallido. */
    private suspend fun documento(t: TrabajoImpresion, columnas: Int): Documento? = when (t.tipo) {
        TipoTrabajo.COMANDA, TipoTrabajo.ANULACION ->
            trabajos.datosComanda(t.origenId)?.let { maquetaComanda(it, columnas, zona) }
                ?: noEncontrado(t, "No se encuentra la comanda")
        TipoTrabajo.TICKET -> ventas.venta(t.origenId)
            ?.let { v -> maquetaTicket(v, v.emisorId?.let { emisores.emisor(it) }, zona, columnas, copia = t.esCopia) }
            ?: noEncontrado(t, "No se encuentra el ticket")
        TipoTrabajo.PRECUENTA -> cuentas.cuenta(t.origenId)
            ?.let { c -> maquetaPrecuenta(c, tituloCuenta(c), c.precuentaTs ?: c.abiertaTs, emisores.vigente(), zona, columnas) }
            ?: noEncontrado(t, "No se encuentra la cuenta")
        TipoTrabajo.CAJON -> Documento(listOf(Bloque.Cajon))
        TipoTrabajo.PRUEBA -> noEncontrado(t, "Aún no se imprime")
    }

    private suspend fun noEncontrado(t: TrabajoImpresion, texto: String): Documento? {
        trabajos.actualizar(t.fallido(texto))
        return null
    }

    /** §6.4: se espera sin gastar intentos, hasta 2 minutos por trabajo. */
    private suspend fun aplazarPorAveria(t: TrabajoImpresion, texto: String, averia: Averia?): Averia? {
        val ahora = reloj.ahora()
        val desde = averia?.second ?: ahora
        if (ahora - desde >= LIMITE_AVERIA_MS) {
            trabajos.actualizar(t.fallido(texto))
            return null
        }
        trabajos.actualizar(t.aplazar(texto, ahora + ESPERA_AVERIA_MS))
        return t.id to desde
    }
}
