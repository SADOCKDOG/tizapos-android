package es.laterraza.tpv.data.repo

import android.util.Log
import es.laterraza.tpv.application.CadenaFiscalRepository
import es.laterraza.tpv.application.ResumenCadena
import es.laterraza.tpv.data.db.AeatStatus
import es.laterraza.tpv.data.db.FiscalRecordEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.fiscal.RegistroAlta
import es.laterraza.tpv.domain.fiscal.RegistroEncadenado
import es.laterraza.tpv.domain.fiscal.huella
import es.laterraza.tpv.domain.fiscal.registroAltaDe
import es.laterraza.tpv.domain.venta.Venta
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Lectura de la cadena fiscal de ensayo. La escribe [anotarRegistroFiscal], desde `RoomSaleRepository.registrar`. */
class RoomCadenaFiscal @Inject constructor(private val db: PosDatabase) : CadenaFiscalRepository {

    private val dao = db.fiscalRecords()

    override suspend fun registros(): List<RegistroEncadenado> = dao.allInChain().map { fila ->
        val registro = registroDePayload(fila.payloadJson)
        // Un payload ilegible no se salta: va vacío, su huella no cuadra y la comprobación lo señala.
        RegistroEncadenado(
            ticket = registro?.numSerie ?: ticketDeLaVenta(fila.invoiceId),
            registro = registro ?: RegistroAlta("", "", "", "", "", "", "", ""),
            huellaGuardada = fila.ownHuella,
        )
    }

    override suspend fun ventasSinRegistro(): Int = dao.salesWithoutRecord()

    override suspend fun resumen(): ResumenCadena {
        val primero = dao.firstInChain() ?: return ResumenCadena(0, null, null, null)
        val ultimo = dao.lastInChain() ?: primero
        return ResumenCadena(
            registros = dao.count(),
            primerTicket = ticketDe(primero),
            ultimoTicket = ticketDe(ultimo),
            ultimoTs = db.sales().findById(ultimo.invoiceId)?.timestamp,
        )
    }

    private suspend fun ticketDe(fila: FiscalRecordEntity): String =
        registroDePayload(fila.payloadJson)?.numSerie ?: ticketDeLaVenta(fila.invoiceId)

    private suspend fun ticketDeLaVenta(ventaId: String): String =
        db.sales().findById(ventaId)?.ticketNumber ?: ventaId
}

private const val TAG = "CadenaFiscal"

/**
 * Crea el registro de alta de [venta], encadenado al último, dentro de la transacción en curso.
 *
 * **Nunca bloquea un cobro ni deshace la venta.** Cualquier fallo, al calcular o al escribir, se apunta en el
 * log y la venta sigue; la comprobación de la cadena la contará como venta sin registro. Solo se relanza la
 * cancelación de la corrutina.
 *
 * Si la huella recalculada del anterior no cuadra con la guardada, el registro se crea igual, encadenado a la
 * guardada, y se avisa en el log: la comprobación lo señala en ese ticket.
 */
internal suspend fun anotarRegistroFiscal(db: PosDatabase, venta: Venta, generadoTs: Long) {
    try {
        val dao = db.fiscalRecords()
        val anterior = dao.lastInChain()
        if (anterior != null && registroDePayload(anterior.payloadJson)?.huella() != anterior.ownHuella) {
            Log.w(TAG, "La huella del registro anterior no cuadra; se encadena a la guardada")
        }
        val nif = venta.emisorId?.let { db.issuers().byId(it)?.nif }
        val registro = registroAltaDe(venta, nif, anterior?.ownHuella.orEmpty(), generadoTs)
        insertarAislado(
            db,
            FiscalRecordEntity(
                id = "alta-${venta.id}",
                invoiceId = venta.id,
                ownHuella = registro.huella(),
                prevHuella = registro.huellaAnterior,
                payloadJson = registro.aPayload(),
                qrPayload = "",
                signature = "",
                sentAt = null,
                aeatStatus = AeatStatus.REHEARSAL.value,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Sin datos del titular: solo el número de ticket y el error de la base.
        Log.w(TAG, "No se ha podido crear el registro fiscal del ticket ${venta.ticket}; la venta queda guardada", e)
    }
}

/**
 * Escribe el registro con **una sola sentencia SQL**, sin abrir transacción ni `SAVEPOINT`.
 *
 * Por qué no con el `@Insert` del DAO: Room envuelve cada `@Insert` en una transacción anidada, y en Android un
 * hijo que termina sin éxito marca como fallida la de fuera, que se deshace entera al cerrarla **sin lanzar
 * nada**: la venta desaparecería en silencio (comprobado con Robolectric al escribir esto).
 *
 * Por qué no un `SAVEPOINT`: no hace falta. Una sentencia sola ya es atómica: si falla (restricción,
 * disparador…), SQLite deshace solo esa sentencia y la transacción de la venta sigue válida. Así además no se
 * depende de cómo clasifica cada versión de `SQLiteSession` (la de Android o la copia de SQLCipher) un
 * `ROLLBACK TO SAVEPOINT`, que en versiones antiguas tomaba por el fin de la transacción.
 *
 * Lo prueba `CadenaFiscalRoomTest` con un fallo inyectado dentro de una transacción de fuera.
 */
private fun insertarAislado(db: PosDatabase, fila: FiscalRecordEntity) {
    db.openHelper.writableDatabase.execSQL(
        "INSERT INTO fiscal_records (id, invoice_id, huella, prev_huella, payload_json, qr_payload, signature, aeat_status) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
        arrayOf<Any>(fila.id, fila.invoiceId, fila.ownHuella, fila.prevHuella, fila.payloadJson, fila.qrPayload, fila.signature, fila.aeatStatus),
    )
}

/** Los ocho valores exactos de la huella, con los nombres de la AEAT. */
internal fun RegistroAlta.aPayload(): String = buildJsonObject {
    put("IDEmisorFactura", idEmisor)
    put("NumSerieFactura", numSerie)
    put("FechaExpedicionFactura", fechaExpedicion)
    put("TipoFactura", tipoFactura)
    put("CuotaTotal", cuotaTotal)
    put("ImporteTotal", importeTotal)
    put("Huella", huellaAnterior)
    put("FechaHoraHusoGenRegistro", fechaHoraGeneracion)
}.toString()

/** El registro guardado en [json], o null si no se puede leer. */
internal fun registroDePayload(json: String): RegistroAlta? = runCatching {
    val o: JsonObject = Json.parseToJsonElement(json).jsonObject
    fun campo(k: String) = o.getValue(k).jsonPrimitive.content
    RegistroAlta(
        idEmisor = campo("IDEmisorFactura"),
        numSerie = campo("NumSerieFactura"),
        fechaExpedicion = campo("FechaExpedicionFactura"),
        tipoFactura = campo("TipoFactura"),
        cuotaTotal = campo("CuotaTotal"),
        importeTotal = campo("ImporteTotal"),
        huellaAnterior = campo("Huella"),
        fechaHoraGeneracion = campo("FechaHoraHusoGenRegistro"),
    )
}.getOrNull()
