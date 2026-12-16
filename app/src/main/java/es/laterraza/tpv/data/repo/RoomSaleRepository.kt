package es.laterraza.tpv.data.repo

import androidx.room.withTransaction
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.fiscal.EmisionFiscalPreparada
import es.laterraza.tpv.application.fiscal.EstadoEnvioFiscal
import es.laterraza.tpv.application.fiscal.FacturaConAviso
import es.laterraza.tpv.application.fiscal.FacturaEnAeat
import es.laterraza.tpv.application.fiscal.FiscalDeliveryRepository
import es.laterraza.tpv.application.fiscal.FiscalSaleRepository
import es.laterraza.tpv.application.fiscal.LoteFiscal
import es.laterraza.tpv.application.fiscal.RegistroFiscalPendiente
import es.laterraza.tpv.application.fiscal.RespuestaRemision
import es.laterraza.tpv.application.fiscal.ResultadoRegistroAeat
import es.laterraza.tpv.data.db.FiscalRecordEntity
import es.laterraza.tpv.data.db.FiscalOutboxEntity
import es.laterraza.tpv.data.db.AeatSubmissionEntity
import es.laterraza.tpv.data.db.AeatSubmissionRecordEntity
import es.laterraza.tpv.data.db.AeatStatus
import es.laterraza.tpv.data.db.FiscalOutboxState
import es.laterraza.tpv.data.db.OutboxEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.db.SaleStatus
import es.laterraza.tpv.data.fiscal.aeat.AeatXmlBuilder
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.ErrorEnvioFiscal
import es.laterraza.tpv.domain.fiscal.EstadoTransporteFiscal
import es.laterraza.tpv.domain.fiscal.EstadoRegistroAeat
import es.laterraza.tpv.domain.fiscal.QrFiscal
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.domain.fiscal.huella
import es.laterraza.tpv.domain.fiscal.urlVerificacionCorresponde
import es.laterraza.tpv.data.sistema.RelojDelSistema
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.venta.Venta
import javax.inject.Inject
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** [reloj] da el momento de generar el registro fiscal; por defecto el del sistema, como el que inyecta Hilt. */
class RoomSaleRepository @Inject constructor(
    private val db: PosDatabase,
    private val reloj: Clock = RelojDelSistema(),
) : SaleRepository, FiscalSaleRepository {

    private val dao = db.sales()

    override suspend fun siguienteNumero(serieId: String): Long = db.withTransaction {
        val numero = dao.nextNumber(serieId) ?: throw ErrorCuenta.NoEncontrado("la serie $serieId")
        dao.advanceSeries(serieId)
        numero
    }

    /**
     * Es el único punto que escribe una venta, así que aquí se engancha su registro fiscal de ensayo (fase 8),
     * en la misma transacción. Un fallo corriente del registro deja la venta guardada; uno grave de la base
     * (ver [anotarRegistroFiscal]) se relanza y deshace el cobro entero.
     */
    override suspend fun registrar(venta: Venta) = db.withTransaction {
        dao.recordSaleWithOutbox(
            sale = venta.aEntidad(),
            lines = venta.lineas.map { it.aEntidad(venta.id) },
            payments = listOf(venta.pagoAEntidad()),
            outbox = OutboxEntity(
                id = "venta-${venta.id}",
                entityType = "sale",
                entityId = venta.id,
                payloadJson = cuerpo(venta).toString(),
                createdTs = venta.ts,
                nextAttemptTs = venta.ts,
            ),
        )
        val escribir = escrituraFiscalDePrueba
        if (escribir == null) anotarRegistroFiscal(db, venta, reloj) else anotarRegistroFiscal(db, venta, reloj, escribir)
    }

    override suspend fun registrarFiscal(venta: Venta, preparada: EmisionFiscalPreparada) {
        val snapshot = preparada.instantanea
        require(snapshot.venta == venta) { "La instantánea fiscal no corresponde a la venta." }
        require(snapshot.emisor.id == venta.emisorId) { "El emisor de la instantánea no corresponde a la venta." }
        require(preparada.xmlPayload.isNotBlank() && preparada.qrPayload.isNotBlank())
        val xmlEsperado = AeatXmlBuilder.construirRegistroFactura(snapshot)
        require(preparada.xmlPayload.toByteArray(Charsets.UTF_8).contentEquals(xmlEsperado.toByteArray(Charsets.UTF_8))) {
            "El XML fiscal no coincide con la instantánea."
        }
        require(urlVerificacionCorresponde(preparada.qrPayload, QrFiscal.desde(snapshot))) {
            "El QR fiscal no coincide con la instantánea."
        }
        val registro = snapshot.registroAlta
        require(registro == es.laterraza.tpv.domain.fiscal.registroAltaDe(
            venta, snapshot.emisor.nif, registro.huellaAnterior, snapshot.generadoTs,
        )) { "RegistroAlta no corresponde a la venta y su instantánea." }
        require(snapshot.encadenamiento.anterior?.huella.orEmpty() == registro.huellaAnterior) {
            "La referencia anterior y el RegistroAlta no coinciden."
        }

        db.withTransaction {
            val ultimo = db.fiscalRecords().lastInFiscalChain(AeatStatus.REHEARSAL.value)
            val hashVigente = ultimo?.ownHuella.orEmpty()
            require(registro.huellaAnterior == hashVigente) {
                "La cadena fiscal cambió; hay que preparar de nuevo el documento."
            }

            val recordId = UUID.randomUUID().toString()
            val record = FiscalRecordEntity(
                id = recordId,
                invoiceId = venta.id,
                ownHuella = registro.huella(),
                prevHuella = registro.huellaAnterior,
                payloadJson = instantaneaFiscalJson(snapshot),
                xmlPayload = preparada.xmlPayload,
                qrPayload = preparada.qrPayload,
                signature = "",
                sentAt = null,
                aeatStatus = AeatStatus.PENDING.value,
            )
            dao.insertSale(venta.aEntidad().copy(fiscalRecordId = recordId))
            dao.insertLines(venta.lineas.map { it.aEntidad(venta.id) })
            dao.insertPayments(listOf(venta.pagoAEntidad()))
            dao.insertOutboxEntry(
                OutboxEntity(
                    id = "venta-${venta.id}",
                    entityType = "sale",
                    entityId = venta.id,
                    payloadJson = cuerpo(venta).toString(),
                    createdTs = venta.ts,
                    nextAttemptTs = venta.ts,
                ),
            )
            db.fiscalRecords().insert(record)
            db.fiscalOutbox().insert(
                FiscalOutboxEntity(
                    recordId = recordId,
                    state = FiscalOutboxState.PENDING.value,
                    createdTs = snapshot.generadoTs,
                    nextAttemptTs = snapshot.generadoTs,
                ),
            )
        }
    }

    /** Solo para pruebas: sustituye la escritura del registro fiscal para inyectar fallos. Nulo en la app. */
    internal var escrituraFiscalDePrueba: ((FiscalRecordEntity) -> Unit)? = null

    override suspend fun ultimaVentaTs(): Long? = db.sales().lastSaleTs()

    override suspend fun venta(id: String): Venta? = db.withTransaction {
        val fila = dao.findById(id) ?: return@withTransaction null
        val venta = fila.aDominio(dao.linesOf(id), dao.paymentsOf(id))
        val registro = db.fiscalRecords().findByInvoiceId(id)
        venta.copy(
            datosFactura = datosFacturaDePayload(registro?.payloadJson),
            qrPayload = registro?.qrPayload?.takeIf { it.isNotBlank() },
        )
    }

    override suspend fun ventasEntre(desde: Long, hasta: Long): List<Venta> = db.withTransaction {
        dao.salesBetween(desde, hasta).map { ventaConSnapshot(it) }
    }

    override suspend fun completadasEntre(desde: Long, hasta: Long): List<Venta> = db.withTransaction {
        dao.salesBetweenWithStatus(desde, hasta, SaleStatus.COMPLETED.value).map { ventaConSnapshot(it) }
    }

    override suspend fun ventasDelTurno(turnoId: String): List<Venta> = db.withTransaction {
        dao.salesOfShift(turnoId, SaleStatus.COMPLETED.value).map { ventaConSnapshot(it) }
    }

    private suspend fun ventaConSnapshot(fila: es.laterraza.tpv.data.db.SaleEntity): Venta {
        val venta = fila.aDominio(dao.linesOf(fila.id), dao.paymentsOf(fila.id))
        val registro = db.fiscalRecords().findByInvoiceId(fila.id)
        return venta.copy(
            datosFactura = datosFacturaDePayload(registro?.payloadJson),
            qrPayload = registro?.qrPayload?.takeIf { it.isNotBlank() },
        )
    }

    /**
     * Lo que se subirá al servidor cuando lo haya (fase 3). Lleva lo mismo que
     * el ticket impreso; nunca el nombre de barra, que no está en la venta.
     */
    private fun cuerpo(venta: Venta): JsonObject = buildJsonObject {
        put("id", venta.id)
        put("ticket", venta.ticket)
        put("serie", venta.serieId)
        put("numero", venta.numero)
        put("cuentaId", venta.cuentaId)
        put("ts", venta.ts)
        put("empleadoId", venta.empleadoId)
        put("dispositivoId", venta.dispositivoId)
        put("emisorId", venta.emisorId)
        put("totalCents", venta.total.value)
        put("baseCents", venta.base.value)
        put("cuotaCents", venta.cuota.value)
        putJsonArray("lineas") {
            venta.lineas.forEach { l ->
                addJsonObject {
                    put("id", l.id)
                    put("productoId", l.productoId)
                    put("formatoId", l.formatoId)
                    put("nombre", l.nombre)
                    put("formato", l.nombreFormato)
                    put("cantidad", l.cantidad)
                    put("precioCents", l.precioUnitario.value)
                    put("iva", l.iva.percent)
                    put("invitacion", l.esInvitacion)
                }
            }
        }
        putJsonObject("pago") {
            put("metodo", venta.pago.metodo.name)
            put("importeCents", venta.pago.importe.value)
            put("entregadoCents", venta.pago.entregado?.value)
            put("cambioCents", venta.pago.cambio?.value)
        }
    }
}

/** Repositorio durable de entrega fiscal. Toda mutación de lote/respuesta es transaccional. */
class RoomFiscalDeliveryRepository @Inject constructor(private val db: PosDatabase) : FiscalDeliveryRepository {
    private val outbox = db.fiscalOutbox()
    private val submissions = db.aeatSubmissions()

    override suspend fun reservarLote(ahora: Long, limite: Int): LoteFiscal? = db.withTransaction {
        require(limite in 1..1000) { "El límite de lote debe estar entre 1 y 1000." }
        val existente = submissions.abierto()
        if (existente != null) {
            // En vuelo o esperando su reintento: ni se repite antes de hora ni lo adelanta un registro posterior.
            if (existente.estadoTransporte == EstadoTransporteFiscal.ERROR_FINAL.name) return@withTransaction null
            if ((existente.leaseUntilTs ?: 0) > ahora) return@withTransaction null
            if ((outbox.proximoIntentoDe(existente.id) ?: 0) > ahora) return@withTransaction null
            val lineas = submissions.records(existente.id)
            val ids = lineas.map { it.recordId }
            if (ids.isEmpty()) return@withTransaction null
            val token = UUID.randomUUID().toString()
            check(submissions.lease(existente.id, token, ahora + LEASE_MS, ahora) == 1) {
                "No se pudo recuperar el lease del lote fiscal."
            }
            check(outbox.lease(ids, FiscalOutboxState.RESERVED.value, token, ahora + LEASE_MS, ahora) == ids.size) {
                "No se pudo recuperar el lease de todos los registros fiscales."
            }
            lote(existente.id, token, existente.requestXml, ids)
        } else {
            if (ahora < finDeEspera() && !loteLleno()) return@withTransaction null
            val ids = outbox.readyRecordIds(ahora, limite)
            if (ids.isEmpty()) return@withTransaction null
            val id = UUID.randomUUID().toString()
            val filas = ids.mapNotNull { db.fiscalRecords().findById(it) }
            if (filas.size != ids.size) throw IllegalStateException("La cola fiscal contiene un registro inexistente.")
            val token = UUID.randomUUID().toString()
            submissions.insert(
                AeatSubmissionEntity(
                    id = id, requestXml = null, createdTs = ahora, receivedTs = null, idPeticion = null, csv = null,
                    resultadoGlobal = null, tiempoEsperaEnvio = null,
                    estadoTransporte = EstadoTransporteFiscal.PENDIENTE.name, summaryJson = null,
                    leaseToken = token, leaseUntilTs = ahora + LEASE_MS,
                ),
            )
            submissions.insertRecords(ids.map { AeatSubmissionRecordEntity(id, it, null, null, null) })
            check(outbox.lease(ids, FiscalOutboxState.RESERVED.value, token, ahora + LEASE_MS, ahora) == ids.size) {
                "No se pudo reservar el lease de todos los registros fiscales."
            }
            LoteFiscal(
                id,
                token,
                cabeceraFiscalDePayload(filas.first().payloadJson),
                filas.mapIndexed(::pendiente),
                null,
            )
        }
    }

    private fun pendiente(orden: Int, fila: FiscalRecordEntity): RegistroFiscalPendiente {
        val alta = checkNotNull(registroDePayload(fila.payloadJson)) { "Registro fiscal ilegible: ${fila.id}" }
        return RegistroFiscalPendiente(
            fila.id, fila.xmlPayload, orden.toLong(),
            FacturaEnAeat(alta.idEmisor, alta.numSerie, alta.fechaExpedicion), fila.ownHuella,
        )
    }

    /** Hasta cuándo pide esperar la última respuesta de la AEAT; 0 si aún no hubo ninguna. */
    private suspend fun finDeEspera(): Long =
        submissions.ultimaRespuesta()?.let { it.receivedTs!! + (it.tiempoEsperaEnvio ?: ESPERA_INICIAL_S) * 1000L } ?: 0

    /** Con un lote completo, la AEAT admite enviar sin agotar la espera. */
    private suspend fun loteLleno(): Boolean = outbox.countByState(FiscalOutboxState.PENDING.value) >= registrosPorLote

    /** Máximo de registros de una petición a la AEAT; solo lo cambian las pruebas. */
    internal var registrosPorLote = 1000

    private suspend fun lote(id: String, leaseToken: String, requestXml: String?, ids: List<String>): LoteFiscal {
        val filas = ids.map { db.fiscalRecords().findById(it) ?: error("Registro fiscal ausente: $it") }
        return LoteFiscal(
            id = id,
            leaseToken = leaseToken,
            cabecera = cabeceraFiscalDePayload(filas.first().payloadJson),
            registros = filas.mapIndexed(::pendiente),
            requestXml = requestXml,
            intentos = outbox.intentosDe(id),
        )
    }

    override suspend fun guardarPeticion(idPeticionLocal: String, leaseToken: String, requestXml: String) = db.withTransaction {
        require(requestXml.isNotEmpty()) { "La petición XML no puede estar vacía." }
        val actual = submissions.findById(idPeticionLocal) ?: throw IllegalArgumentException("Lote fiscal inexistente.")
        check(actual.leaseToken == leaseToken) { "El lease del lote fiscal ya no pertenece a esta reserva." }
        val fijada = actual.requestXml
        if (fijada != null) {
            check(fijada == requestXml) { "La petición XML ya está fijada y no se puede sustituir." }
        } else {
            check(submissions.setRequestXmlIfAbsent(idPeticionLocal, requestXml) == 1) {
                "No se pudo fijar la petición XML."
            }
        }
    }

    override suspend fun guardarRespuesta(
        idPeticionLocal: String,
        leaseToken: String,
        respuesta: RespuestaRemision,
        recibidaTs: Long,
    ) = db.withTransaction {
        val envio = submissions.findById(idPeticionLocal) ?: throw IllegalArgumentException("Lote fiscal inexistente.")
        check(envio.leaseToken == leaseToken) { "El lease del lote fiscal ya no pertenece a esta reserva." }
        check(envio.requestXml != null) { "No se puede guardar respuesta sin petición XML persistida." }
        val lineas = submissions.records(idPeticionLocal)
        val permitidos = lineas.map { it.recordId }.toSet()
        val recibidos = respuesta.registros.map { it.recordId }
        check(recibidos.size == permitidos.size && recibidos.toSet() == permitidos) {
            "La respuesta debe incluir exactamente una línea para cada registro del lote."
        }
        val resumen = buildString {
            append("{\"resultado\":\"").append(respuesta.resultadoGlobal.name).append("\",\"registros\":")
            append(Json.encodeToString(respuesta.registros.map { it.recordId }))
            append('}')
        }
        submissions.saveResponse(
            idPeticionLocal, recibidaTs, respuesta.idPeticion, respuesta.csv, respuesta.resultadoGlobal.name,
            respuesta.tiempoEsperaEnvio, EstadoTransporteFiscal.RESPUESTA_RECIBIDA.name, resumen,
        )
        respuesta.registros.forEach { resultado ->
            val codigos = Json.encodeToString(resultado.codigosError)
            val mensajes = Json.encodeToString(resultado.mensajesMinimizados)
            check(submissions.updateRecord(idPeticionLocal, resultado.recordId, resultado.estado.name, codigos, mensajes) == 1)
            val estado = when (resultado.estado) {
                EstadoRegistroAeat.CORRECTO -> AeatStatus.ACCEPTED.value
                EstadoRegistroAeat.ACEPTADO_CON_ERRORES -> AeatStatus.ACCEPTED_WITH_ERRORS.value
                EstadoRegistroAeat.INCORRECTO -> AeatStatus.INCORRECT.value
            }
            db.fiscalRecords().markSent(resultado.recordId, recibidaTs, estado)
        }
        // Manda el resultado de cada línea, no el global: un lote parcialmente correcto trae rechazos.
        val (correctas, conAviso) = respuesta.registros.partition { it.estado == EstadoRegistroAeat.CORRECTO }
        outbox.finish(correctas.map { it.recordId }, FiscalOutboxState.SENT.value)
        outbox.finish(conAviso.map { it.recordId }, FiscalOutboxState.ATTENTION.value)
    }

    override suspend fun reprogramar(
        idPeticionLocal: String,
        leaseToken: String,
        registroIds: List<String>,
        proximoIntentoTs: Long,
        error: ErrorEnvioFiscal,
    ) =
        db.withTransaction {
            if (registroIds.isEmpty()) return@withTransaction
            val envio = submissions.findById(idPeticionLocal) ?: throw IllegalArgumentException("Lote fiscal inexistente.")
            check(envio.leaseToken == leaseToken) { "El lease del lote fiscal ya no pertenece a esta reserva." }
            val idsDelLote = submissions.records(idPeticionLocal).map { it.recordId }.toSet()
            check(registroIds.toSet() == idsDelLote && registroIds.size == idsDelLote.size) {
                "Solo se pueden reprogramar todos los registros únicos del lote."
            }
            outbox.reprogram(
                registroIds, FiscalOutboxState.PENDING.value, proximoIntentoTs, error.clave,
            )
            db.aeatSubmissions().allForRecords(registroIds).forEach {
                submissions.updateTransport(it.id, estadoTras(error).name)
            }
        }

    /** Si salió y no se entendió la respuesta, la AEAT puede tenerlo; si no salió o falló ella, no lo tiene. */
    private fun estadoTras(error: ErrorEnvioFiscal) = when (error) {
        ErrorEnvioFiscal.Timeout, ErrorEnvioFiscal.RespuestaInvalida -> EstadoTransporteFiscal.TIMEOUT_INDETERMINADO
        else -> EstadoTransporteFiscal.ERROR_REINTENTABLE
    }

    override suspend fun detener(idPeticionLocal: String, leaseToken: String, error: ErrorEnvioFiscal) = db.withTransaction {
        val envio = submissions.findById(idPeticionLocal) ?: throw IllegalArgumentException("Lote fiscal inexistente.")
        check(envio.leaseToken == leaseToken) { "El lease del lote fiscal ya no pertenece a esta reserva." }
        val ids = submissions.records(idPeticionLocal).map { it.recordId }
        outbox.reprogram(ids, FiscalOutboxState.ATTENTION.value, 0, error.clave)
        submissions.updateTransport(idPeticionLocal, EstadoTransporteFiscal.ERROR_FINAL.name)
    }

    override suspend fun reanudar(ahora: Long) = db.withTransaction {
        val envio = submissions.abierto()?.takeIf { it.estadoTransporte == EstadoTransporteFiscal.ERROR_FINAL.name }
            ?: return@withTransaction
        outbox.reanudar(submissions.records(envio.id).map { it.recordId }, ahora)
        submissions.updateTransport(envio.id, EstadoTransporteFiscal.ERROR_REINTENTABLE.name)
    }

    override suspend fun proximoEnvioTs(): Long? = db.withTransaction {
        val abierto = submissions.abierto()
        if (abierto?.estadoTransporte == EstadoTransporteFiscal.ERROR_FINAL.name) return@withTransaction null
        if (abierto != null) return@withTransaction maxOf(outbox.proximoIntentoDe(abierto.id) ?: 0, abierto.leaseUntilTs ?: 0)
        val proximo = outbox.nextAttemptTs() ?: return@withTransaction null
        if (loteLleno()) proximo else maxOf(proximo, finDeEspera())
    }

    override fun observarEstado(): Flow<EstadoEnvioFiscal> =
        combine(outbox.observePendingCount(), outbox.observeNextAttempt(), submissions.observeLatest()) { pendientes, _, ultima ->
            EstadoEnvioFiscal(pendientes, proximoEnvioTs(), ultima?.idPeticion, ultima?.csv, outbox.motivoDeLaParada(), outbox.ultimoError())
        }

    override fun observarAvisos(): Flow<List<FacturaConAviso>> = outbox.observarAvisos().map { filas ->
        filas.map {
            FacturaConAviso(
                registroDePayload(it.payload)?.numSerie ?: "?",
                aceptada = it.estado == AeatStatus.ACCEPTED_WITH_ERRORS.value,
                codigos = it.codigos?.let { c -> Json.decodeFromString<List<String>>(c) }.orEmpty(),
            )
        }
    }

    private companion object {
        const val LEASE_MS = 5 * 60 * 1000L

        /** Espera entre envíos mientras la AEAT no indique otra. */
        const val ESPERA_INICIAL_S = 60
    }
}
