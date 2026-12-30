package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.domain.impresion.maquetaDetalleFiado
import es.laterraza.tpv.domain.impresion.DatosDetalleFiado
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.application.caja.calcularResumen
import es.laterraza.tpv.application.cuenta.CuentasClienteRepository
import es.laterraza.tpv.application.cuenta.NumerosOperacionRepository
import es.laterraza.tpv.application.esDemo
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.application.personal.TramosRepository
import es.laterraza.tpv.application.personal.nombreCsv
import es.laterraza.tpv.application.personal.nombresParaPapel
import es.laterraza.tpv.application.tarjeta.IntentosCobroRepository
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.DatosJustificante
import es.laterraza.tpv.domain.impresion.CADUCIDAD_CAJON_MS
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.LIMITE_AVERIA_MS
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.Ruta
import es.laterraza.tpv.domain.impresion.SIN_IMPRESORA
import es.laterraza.tpv.domain.impresion.SONDEO_CAIDAS_MS
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.comoEstado
import es.laterraza.tpv.domain.impresion.conAvisoDemo
import es.laterraza.tpv.domain.impresion.maquetaComanda
import es.laterraza.tpv.domain.impresion.maquetaFichajes
import es.laterraza.tpv.domain.impresion.maquetaJustificante
import es.laterraza.tpv.domain.impresion.maquetaPrecuenta
import es.laterraza.tpv.domain.impresion.maquetaResumen
import es.laterraza.tpv.domain.impresion.maquetaTicket
import es.laterraza.tpv.domain.impresion.ruta
import es.laterraza.tpv.domain.impresion.tituloCuenta
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.numeroVigente
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** El trabajo no cabe en el ancho de la impresora (p. ej., una impresora de 1 columna). */
const val NO_SE_PUEDE_MAQUETAR = "No se puede maquetar"

/** El informe X no se ha podido calcular con los datos del turno. */
const val NO_SE_PUEDE_CALCULAR = "No se puede calcular el informe"

/** `empleadoId|desde|hasta` de un trabajo de fichajes, con `*` para todos. */
internal fun parseOrigenFichajes(origenId: String): Triple<String?, String, String>? {
    val partes = origenId.split("|")
    if (partes.size != 3) return null
    return Triple(partes[0].takeIf { it != "*" }, partes[1], partes[2])
}

/**
 * Un fallo pasajero de la base o del disco (Room lanza `android.database.SQLException` y sus hijas), que se
 * reintenta. Se mira por nombre para que esta capa no dependa de Android.
 */
internal fun esFalloDeLectura(e: Throwable): Boolean =
    e is java.io.IOException || generateSequence<Class<*>>(e.javaClass) { it.superclass }.any { it.name == "android.database.SQLException" }

/**
 * Cómo se llamaba en el papel a quien abre o cierra la caja antes de la entrega 2, cuando la tablet siempre actuaba
 * como encargado. Se sigue usando tal cual para los Z guardados entonces, sin [ResumenCaja.nombres], para que su
 * copia salga igual que el original.
 */
fun nombreParaPapel(empleadoId: String): String = when (empleadoId) {
    SesionEncargado.ENCARGADO_ID -> "Encargado"
    SesionEncargado.CAMARERO_ID -> "Camarero"
    else -> empleadoId
}

/**
 * Los nombres de un Z guardado: los de su foto ([ResumenCaja.nombres]), tal como estaban las fichas al cerrar. Un Z
 * guardado antes, sin ella, usa [nombreParaPapel] como entonces. Nunca las fichas de ahora.
 */
fun nombresDelZ(r: ResumenCaja): (String) -> String {
    val nombres = r.nombres ?: return ::nombreParaPapel
    return { id -> nombres[id] ?: nombreParaPapel(id) }
}

/** Una avería que dura: qué trabajo la sufre y desde cuándo. */
private typealias Averia = Pair<String, Long>

/**
 * La cola de impresión (§5.2). Una corrutina por impresora activa saca sus trabajos
 * en serie, por hora de creación; las impresoras no se esperan entre sí.
 * Los pendientes siguen en la base: tras reiniciar se vuelven a intentar (puede salir algún duplicado).
 * Una impresora que agota los intentos queda caída en [SaludImpresoras]; sus comandas salen
 * por el respaldo del puesto hasta que vuelve a responder (§6.4).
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
    private val turnos: TurnosRepository,
    private val auditoria: AuditLog,
    private val emisores: EmisorRepository,
    private val empleados: EmpleadosRepository,
    private val clientes: CuentasClienteRepository,
    private val numeros: NumerosOperacionRepository,
    private val intentos: IntentosCobroRepository,
    private val codificador: CodificadorImpresion,
    private val puerto: PrinterPort,
    private val salud: SaludImpresoras,
    private val reloj: Clock,
    private val zona: ZoneId,
    private val tramos: TramosRepository? = null,
    private val jornada: JornadaDeNegocio? = null,
) {
    private class Contexto(
        val impresoras: List<Impresora>,
        val puestos: Map<String, Puesto>,
        val cajaId: String?,
        val caidas: Set<String>,
    ) {
        fun rutaDe(t: TrabajoImpresion) = ruta(t, impresoras, puestos, cajaId, caidas)
    }

    /** Ids de los trabajos que ahora mismo están dentro de una impresora: ninguna otra los coge. */
    private val enCurso = ConcurrentHashMap.newKeySet<String>()

    /** Un canal por impresora atendida: despertarlas es mandar algo a todos. */
    private val canales = ConcurrentHashMap<String, Channel<Unit>>()

    private fun despertar() = canales.values.forEach { it.trySend(Unit) }

    private suspend fun contexto() =
        Contexto(impresoras.todas(), catalogo.puestos(), ajustes.valor(Ajuste.IMPRESORA_CAJA), salud.caidas())

    /**
     * No vuelve mientras no se cancele. Un error de la base no la para: se pasa a [alFallar],
     * se espera [ESPERA_AVERIA_MS] y se sigue.
     */
    suspend fun arrancar(alFallar: (Exception) -> Unit = {}): Unit = coroutineScope {
        // Lo que quedó reclamado en un arranque cancelado ya no está en ninguna impresora.
        enCurso.clear()
        canales.clear()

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
        // §6.4: una impresora caída se vuelve a mirar cada 30 s; la que no estaba lista sin llegar a caer, también.
        launch {
            siempre(alFallar) {
                delay(SONDEO_CAIDAS_MS)
                sondear()
                sondearNoListas()
            }
        }
        siempre(alFallar) {
            trabajos.observarPendientes().collect { pendientes ->
                val c = contexto()
                // §4.4: sin impresora, fallido y sin reintento automático. El que está en una impresora no se toca,
                // y se relee por si ha cambiado desde la lista.
                for (t in pendientes) {
                    if (t.id in enCurso || c.rutaDe(t) != null) continue
                    val actual = trabajos.trabajoPorId(t.id) ?: continue
                    if (actual.estado == EstadoTrabajo.PENDIENTE && actual.id !in enCurso) trabajos.actualizar(actual.fallido(SIN_IMPRESORA))
                }
                despertar()
            }
        }
    }

    /** Al arrancar la app: los chips de la Sala dicen algo desde el principio. */
    suspend fun consultarEstados() {
        for (i in impresoras.todas()) if (i.activa) salud.anotar(i.id, puerto.estado(i))
    }

    /**
     * «Reintentar ahora» (§7): la impresora deja de estar caída, sus pendientes salen ya
     * sin esperar al siguiente intento y se vuelve a mirar su estado.
     */
    suspend fun reintentarAhora(id: String) {
        salud.recuperar(id)
        val ahora = reloj.ahora()
        val c = contexto()
        for (t in trabajos.pendientes()) {
            if (t.id in enCurso || c.rutaDe(t)?.impresora?.id != id) continue
            val actual = trabajos.trabajoPorId(t.id)?.takeIf { it.estado == EstadoTrabajo.PENDIENTE && it.id !in enCurso } ?: continue
            if (actual.siguienteIntentoTs > ahora) trabajos.actualizar(actual.copy(siguienteIntentoTs = ahora))
        }
        despertar()
        impresoras.impresora(id)?.takeIf { it.activa }?.let { salud.anotar(id, puerto.estado(it)) }
        despertar()
    }

    /** Las caídas que responden (o que ya no están activas) dejan de estarlo. */
    private suspend fun sondear() {
        val caidas = salud.caidas()
        if (caidas.isEmpty()) return
        for (id in caidas) {
            val i = impresoras.impresora(id)?.takeIf { it.activa }
            if (i == null) {
                salud.recuperar(id)
                continue
            }
            val estado = puerto.estado(i)
            salud.anotar(id, estado)
            if (estado == EstadoImpresora.LISTA) salud.recuperar(id)
        }
        despertar()
    }

    /**
     * Las activas que la última vez no estaban listas sin estar caídas (p. ej., apagada al abrir la app, o sin papel): sin
     * esto, su chip seguiría con el aviso hasta imprimir. Solo pone al día el estado: ni caen ni cambia por dónde sale nada.
     * A la que tiene algo que imprimir no se le pregunta: ya lo hace [procesar], y si la impresora solo atiende una
     * conexión, chocar con él le daría «Sin respuesta» y enviaría sin saber que no hay papel.
     */
    private suspend fun sondearNoListas() {
        for (id in salud.estado.value.estados.keys) {
            val i = impresoras.impresora(id)?.takeIf { it.activa } ?: continue
            // Se lee al llegar a ella: mirar las anteriores puede haber tardado.
            val antes = salud.estado.value
            val ultimo = antes.estados[id]
            if (ultimo == EstadoImpresora.LISTA || id in antes.caidas || tieneTrabajos(id)) continue
            val estado = puerto.estado(i)
            // Si mientras tanto ha cambiado, ya se sabe algo más reciente que esta respuesta.
            if (salud.estado.value.estados[id] == ultimo) salud.anotar(id, estado)
        }
    }

    /** Si algún trabajo va a salir por esa impresora; el que está dentro de ella sigue pendiente hasta que acaba. */
    private suspend fun tieneTrabajos(id: String): Boolean {
        val c = contexto()
        return trabajos.pendientes().any { c.rutaDe(it)?.impresora?.id == id }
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
                siguiente.first.siguienteIntentoTs > reloj.ahora() -> {
                    enCurso -= siguiente.first.id
                    withTimeoutOrNull(siguiente.first.siguienteIntentoTs - reloj.ahora()) { canal.receive() }
                }
                else -> {
                    val (t, r) = siguiente
                    try {
                        averia = procesar(t, r, impresora, averia?.takeIf { it.first == t.id }, alFallar)
                    } finally {
                        enCurso -= t.id
                    }
                }
            }
        }
    }

    /**
     * Reclama (atómicamente) el primer pendiente de esta impresora y lo vuelve a leer de la base:
     * la lista pudo quedar obsoleta mientras se esperaba a Room. Quien lo recibe debe soltarlo de [enCurso].
     */
    private suspend fun reclamarSiguiente(id: String): Pair<TrabajoImpresion, Ruta>? {
        val c = contexto()
        for (candidato in trabajos.pendientes()) {
            if (c.rutaDe(candidato)?.impresora?.id != id || !enCurso.add(candidato.id)) continue
            val vale = try {
                val c2 = contexto()
                trabajos.trabajoPorId(candidato.id)
                    ?.takeIf { it.estado == EstadoTrabajo.PENDIENTE }
                    ?.let { t -> c2.rutaDe(t)?.takeIf { it.impresora.id == id }?.let { t to it } }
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
    private suspend fun procesar(t0: TrabajoImpresion, ruta: Ruta, impresora: Impresora, averia: Averia?, alFallar: (Exception) -> Unit): Averia? {
        // Se guarda el desvío antes de enviar: si la principal vuelve, este ya no se mueve.
        // El respaldo siempre empieza con sus 3 intentos.
        val t = if (ruta.desviado && !t0.desviado) t0.copy(desviado = true, intentos = 0).also { trabajos.actualizar(it) } else t0
        val cajon = t.tipo == TipoTrabajo.CAJON
        if (cajon && reloj.ahora() - t.creadoTs > CADUCIDAD_CAJON_MS) return fallar(t, "Caducado")
        val documento = documento(t, impresora.columnas, respaldo = ruta.desviado) ?: return null
        val estado = puerto.estado(impresora)
        salud.anotar(impresora.id, estado)
        when (estado) {
            EstadoImpresora.SIN_PAPEL, EstadoImpresora.TAPA_ABIERTA, EstadoImpresora.CON_ERROR ->
                return if (cajon) fallar(t, estado.texto) else aplazarPorAveria(t, impresora, estado.texto, averia)
            // §6.4: si no responde al estado, se envía igualmente.
            EstadoImpresora.LISTA, EstadoImpresora.SIN_RESPUESTA -> Unit
        }
        val r = puerto.enviar(impresora, codificador.codificar(documento, impresora.columnas))
        salud.anotar(impresora.id, r.comoEstado())
        return when (r) {
            ResultadoEnvio.OK -> {
                salud.recuperar(impresora.id)
                marcarImpreso(t, impresora.id, reloj.ahora(), alFallar)
                null
            }
            ResultadoEnvio.SIN_PAPEL, ResultadoEnvio.TAPA_ABIERTA, ResultadoEnvio.CON_ERROR ->
                if (cajon) fallar(t, r.texto) else aplazarPorAveria(t, impresora, r.texto, averia)
            // Si se corta, se repite el trabajo entero (§6.4); al cajón no: quizá ya se abrió.
            ResultadoEnvio.TIEMPO_AGOTADO, ResultadoEnvio.CORTADO ->
                if (cajon) fallar(t, r.texto) else trasFallo(t, impresora, r.texto)
            ResultadoEnvio.NO_CONECTA -> if (cajon) trasFalloCajon(t, impresora, r.texto) else trasFallo(t, impresora, r.texto)
        }
    }

    /** Cuenta un intento; si era el último, la impresora queda caída. */
    private suspend fun trasFallo(t: TrabajoImpresion, impresora: Impresora, texto: String): Averia? {
        val n = t.trasFallo(texto, reloj.ahora())
        return if (n.estado == EstadoTrabajo.FALLIDO) agotado(n, impresora) else { trabajos.actualizar(n); null }
    }

    /** Al cajón que no conecta también se le dan sus intentos, pero nunca se desvía. */
    private suspend fun trasFalloCajon(t: TrabajoImpresion, impresora: Impresora, texto: String): Averia? {
        val n = t.trasFallo(texto, reloj.ahora())
        if (n.estado == EstadoTrabajo.FALLIDO) salud.caer(impresora.id)
        trabajos.actualizar(n)
        return null
    }

    /**
     * El trabajo ha agotado sus intentos o sus 2 minutos de avería: la impresora queda caída.
     * Si su puesto tiene un respaldo que responde, el trabajo sale por él desde cero (§6.4).
     */
    private suspend fun agotado(fallido: TrabajoImpresion, impresora: Impresora): Averia? {
        salud.caer(impresora.id)
        if (!fallido.desviado && contexto().rutaDe(fallido)?.desviado == true) {
            trabajos.actualizar(fallido.desviar(reloj.ahora()))
            despertar()
        } else {
            trabajos.actualizar(fallido)
        }
        return null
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

    /** null si el trabajo ya ha quedado fallido. En el bar de ejemplo, con su aviso: aquí, para que no se escape ningún papel. */
    private suspend fun documento(t: TrabajoImpresion, columnas: Int, respaldo: Boolean): Documento? {
        val d = maqueta(t, columnas, respaldo) ?: return null
        return if (ajustes.esDemo()) maquetar(t) { conAvisoDemo(d, columnas) } else d
    }

    private suspend fun maqueta(t: TrabajoImpresion, columnas: Int, respaldo: Boolean): Documento? {
        return when (t.tipo) {
            TipoTrabajo.COMANDA, TipoTrabajo.ANULACION -> {
                val d = trabajos.datosComanda(t.origenId) ?: return noEncontrado(t, "No se encuentra la comanda")
                maquetar(t) { maquetaComanda(d, columnas, zona, respaldo) }
            }
            TipoTrabajo.TICKET -> {
                val leida = ventas.venta(t.origenId) ?: return noEncontrado(t, "No se encuentra el ticket")
                // El nombre del cliente «a cuenta» no está en la venta: va en el trabajo, tal como era al cobrar.
                val v = if (leida.pago.metodo == MetodoPago.A_CUENTA) leida.copy(clienteNombre = t.textoExtra) else leida
                val emisor = v.emisorId?.let { emisores.emisor(it) }
                // Con tarjeta manual, el número de operación vigente al imprimir: la copia lleva uno completado después.
                // Con tarjeta integrada, la misma regla que la pantalla y el cierre: si la cerró el datáfono (AUTO),
                // el código de la operación que dio; si se resolvió a mano, el número vigente, como en la manual.
                val numeroOperacion = when (v.pago.metodo) {
                    MetodoPago.TARJETA_MANUAL -> numeroVigente(numeros.de(OrigenCobroTarjeta.SALE, v.id))
                    MetodoPago.TARJETA -> {
                        val intento = intentos.deVentas(listOf(v.id))[v.id]
                        if (intento?.resolucion == ResolucionIntento.AUTO) intento.codigoTransaccion
                        else numeroVigente(numeros.de(OrigenCobroTarjeta.SALE, v.id))
                    }
                    else -> null
                }
                maquetar(t) { maquetaTicket(v, emisor, zona, columnas, copia = t.esCopia, numeroOperacion = numeroOperacion) }
            }
            TipoTrabajo.PRECUENTA -> {
                val c = cuentas.cuenta(t.origenId) ?: return noEncontrado(t, "No se encuentra la cuenta")
                val emisor = emisores.vigente()
                maquetar(t) { maquetaPrecuenta(c, tituloCuenta(c), c.precuentaTs ?: c.abiertaTs, emisor, zona, columnas) }
            }
            TipoTrabajo.CAJON -> Documento(listOf(Bloque.Cajon))
            TipoTrabajo.INFORME_X -> {
                val turno = turnos.turno(t.origenId) ?: return noEncontrado(t, "No se encuentra el turno")
                val emisor = emisores.vigente()
                // A la hora de imprimir, con lo que lleva el turno hasta ahora; no se guarda. Un fallo de lectura de la
                // base sube a `aguantando` y el trabajo se reintenta; cualquier otro error lo deja fallido, para que un
                // error que se repite no bloquee la impresora.
                val resumen = try {
                    calcularResumen(turno, reloj.ahora(), turnos, ventas, cuentas, catalogo, auditoria, clientes, numeros, intentos)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (esFalloDeLectura(e)) throw e
                    return noEncontrado(t, NO_SE_PUEDE_CALCULAR)
                }
                // El X se calcula en vivo: los nombres, de las fichas de ahora (también de quien está de baja).
                val quien = nombresParaPapel(empleados.todos())
                maquetar(t) { maquetaResumen(resumen, null, emisor, zona, columnas, copia = false, quien = quien) }
            }
            TipoTrabajo.CIERRE -> {
                // El Z sale solo de lo guardado al cerrar: reimprimirlo nunca recalcula.
                val cierre = turnos.turno(t.origenId)?.cerrado ?: return noEncontrado(t, "No se encuentra el cierre")
                val json = turnos.resumenGuardado(t.origenId) ?: return noEncontrado(t, "No se encuentra el cierre")
                val resumen = try {
                    Json.decodeFromString(ResumenCaja.serializer(), json)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Un JSON o una fecha mal formados (serialización, formato) dejan el trabajo fallido; solo un
                    // fallo de lectura de la base se reintenta.
                    if (esFalloDeLectura(e)) throw e
                    return noEncontrado(t, "El cierre guardado no se puede leer")
                }
                // La cabecera es la de cuando se cerró; si ese emisor ya no existe, la vigente.
                val emisor = resumen.emisorId?.let { emisores.emisor(it) } ?: emisores.vigente()
                maquetar(t) { maquetaResumen(resumen, cierre, emisor, zona, columnas, t.esCopia, nombresDelZ(resumen)) }
            }
            TipoTrabajo.FICHAJES -> {
                val repo = tramos ?: return noEncontrado(t, "No se encuentra el informe")
                val (empleadoId, desde, hasta) = parseOrigenFichajes(t.origenId) ?: return noEncontrado(t, "No se encuentra el informe")
                val desdeCh = try { java.time.LocalDate.parse(desde) } catch (_: Exception) { return noEncontrado(t, "No se encuentra el informe") }
                val hastaCh = try { java.time.LocalDate.parse(hasta) } catch (_: Exception) { return noEncontrado(t, "No se encuentra el informe") }
                val lista = try { repo.vigentes(empleadoId, desdeCh, hastaCh) } catch (e: CancellationException) { throw e } catch (e: Exception) { if (esFalloDeLectura(e)) throw e; return noEncontrado(t, NO_SE_PUEDE_CALCULAR) }
                val quien = nombresParaPapel(empleados.todos())
                val hoy = try { jornada?.hoy() ?: java.time.LocalDate.now() } catch (_: Exception) { java.time.LocalDate.now() }
                val tituloPeriodo = if (empleadoId == null) "Todos" else quien(empleadoId)
                maquetar(t) { maquetaFichajes(lista, desdeCh, hastaCh, quien, tituloPeriodo, zona, columnas, hoy) }
            }
            TipoTrabajo.JUSTIFICANTE -> {
                // Sale solo de los datos fijados al guardar el pago: la copia nunca recalcula el saldo ni relee las fichas.
                val d = DatosJustificante.leer(t.textoExtra) ?: return noEncontrado(t, "No se encuentra el justificante")
                val emisor = d.emisorId?.let { emisores.emisor(it) } ?: emisores.vigente()
                maquetar(t) { maquetaJustificante(d, emisor, zona, columnas, copia = t.esCopia) }
            }
            TipoTrabajo.DETALLE_FIADO -> {
                val d = DatosDetalleFiado.leer(t.textoExtra) ?: return noEncontrado(t, "No se encuentra el detalle de la deuda")
                val emisor = d.emisorId?.let { emisores.emisor(it) } ?: emisores.vigente()
                maquetar(t) { maquetaDetalleFiado(d, emisor, zona, columnas) }
            }
            TipoTrabajo.PRUEBA -> noEncontrado(t, "Aún no se imprime")
        }
    }

    /**
     * Una maqueta que lanza (p. ej., `partir` con un ancho imposible) deja el trabajo fallido
     * en vez de parar la impresora en un bucle: la impresora sigue con el siguiente.
     */
    private suspend fun maquetar(t: TrabajoImpresion, hacer: suspend () -> Documento): Documento? =
        try {
            hacer()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            noEncontrado(t, NO_SE_PUEDE_MAQUETAR)
        }

    private suspend fun noEncontrado(t: TrabajoImpresion, texto: String): Documento? {
        trabajos.actualizar(t.fallido(texto))
        return null
    }

    /** §6.4: se espera sin gastar intentos, hasta 2 minutos por trabajo; luego la impresora queda caída. */
    private suspend fun aplazarPorAveria(t: TrabajoImpresion, impresora: Impresora, texto: String, averia: Averia?): Averia? {
        val ahora = reloj.ahora()
        val desde = averia?.second ?: ahora
        if (ahora - desde >= LIMITE_AVERIA_MS) return agotado(t.fallido(texto), impresora)
        trabajos.actualizar(t.aplazar(texto, ahora + ESPERA_AVERIA_MS))
        return t.id to desde
    }
}
