package es.laterraza.tpv.data.repo

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteOutOfMemoryException
import android.database.sqlite.SQLiteReadOnlyDatabaseException
import android.database.sqlite.SQLiteTableLockedException
import android.util.Log
import androidx.room.withTransaction
import es.laterraza.tpv.application.CadenaFiscalRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.ResumenCadena
import es.laterraza.tpv.data.db.AeatStatus
import es.laterraza.tpv.data.db.FiscalRecordEntity
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.EncadenamientoFiscal
import es.laterraza.tpv.domain.fiscal.IdentidadSif
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.fiscal.ReferenciaFacturaAnterior
import es.laterraza.tpv.domain.fiscal.RegistroAlta
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.domain.fiscal.RegistroEncadenado
import es.laterraza.tpv.domain.fiscal.huella
import es.laterraza.tpv.domain.fiscal.registroAltaDe
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.IdentificacionDestinatario
import es.laterraza.tpv.domain.venta.TipoIdOtroAeat
import es.laterraza.tpv.domain.venta.DestinatarioFiscal
import es.laterraza.tpv.domain.venta.ClasificacionFiscalAeat
import es.laterraza.tpv.domain.venta.LineaVenta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.contentOrNull

/** Lectura de la cadena fiscal de ensayo. La escribe [anotarRegistroFiscal], desde `RoomSaleRepository.registrar`. */
class RoomCadenaFiscal @Inject constructor(private val db: PosDatabase) : CadenaFiscalRepository {

    private val dao = db.fiscalRecords()

    override suspend fun registros(): List<RegistroEncadenado> = filasCadenaActiva().map { fila ->
        val registro = registroDePayload(fila.payloadJson)
        // Un payload ilegible no se salta: va vacío, su huella no cuadra y la comprobación lo señala.
        RegistroEncadenado(
            ticket = registro?.numSerie ?: ticketDeLaVenta(fila.invoiceId),
            registro = registro ?: RegistroAlta("", "", "", "", "", "", "", ""),
            huellaGuardada = fila.ownHuella,
        )
    }

    override suspend fun ventasSinRegistro(): Int = dao.salesWithoutRecord()

    /** En una transacción, para que el número y los extremos salgan de la misma foto de la cadena. */
    override suspend fun resumen(): ResumenCadena = db.withTransaction {
        val filas = filasCadenaActiva()
        val primero = filas.firstOrNull() ?: return@withTransaction ResumenCadena(0, null, null, null)
        val ultimo = filas.lastOrNull() ?: primero
        ResumenCadena(
            registros = filas.size,
            primerTicket = ticketDe(primero),
            ultimoTicket = ticketDe(ultimo),
            ultimoTs = db.sales().findById(ultimo.invoiceId)?.timestamp,
            conFacturas = primero.aeatStatus != AeatStatus.REHEARSAL.value,
        )
    }

    /**
     * Cuando empieza VERI*FACTU, valida su cadena aparte del histórico REHEARSAL. Antes del primer registro
     * fiscal conserva la vista histórica de ensayo para no cambiar el comportamiento existente.
     */
    private suspend fun filasCadenaActiva(): List<FiscalRecordEntity> {
        val fiscales = dao.allInFiscalChain(AeatStatus.REHEARSAL.value)
        return fiscales.ifEmpty { dao.allInChain() }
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
 * **Nunca bloquea un cobro ni deshace la venta.** Un fallo al calcular, o al escribir que solo anula la
 * sentencia (restricción, `RAISE(ABORT)`…), se apunta en el log y la venta sigue; la comprobación de la cadena
 * la contará como venta sin registro.
 *
 * **Se relanzan**, en cambio:
 * - la cancelación de la corrutina;
 * - los errores graves de la base ([esErrorGrave]: disco lleno, E/S, memoria, base corrupta o bloqueada), con
 *   los que SQLite puede deshacer la transacción entera;
 * - cualquier error tras el cual la venta ya no está en la base (p. ej. `RAISE(ROLLBACK)`): SQLite ha deshecho
 *   la transacción.
 *
 * Tragarse esos casos sería peor que no cobrar: las escrituras siguientes del caso de uso (descontar stock…)
 * se guardarían fuera de la transacción, el `COMMIT` de fuera fallaría y la venta se perdería con el stock ya
 * descontado. Relanzando, el caso de uso falla entero y no queda nada a medias.
 *
 * Si la huella recalculada del anterior no cuadra con la guardada, el registro se crea igual, encadenado a la
 * guardada, y se avisa en el log: la comprobación lo señala en ese ticket.
 *
 * [escribir] es la escritura del registro; solo las pruebas la cambian.
 */
internal suspend fun anotarRegistroFiscal(
    db: PosDatabase,
    venta: Venta,
    reloj: Clock,
    escribir: (FiscalRecordEntity) -> Unit = { insertarAislado(db, it) },
) {
    try {
        val generadoTs = reloj.ahora()
        val dao = db.fiscalRecords()
        val anterior = dao.lastInChain()
        if (anterior != null && registroDePayload(anterior.payloadJson)?.huella() != anterior.ownHuella) {
            Log.w(TAG, "La huella del registro anterior no cuadra; se encadena a la guardada")
        }
        val nif = venta.emisorId?.let { db.issuers().byId(it)?.nif }
        val registro = registroAltaDe(venta, nif, anterior?.ownHuella.orEmpty(), generadoTs)
        escribir(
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
        if (esErrorGrave(e) || !ventaSigueEnLaBase(db, venta.id)) {
            Log.e(TAG, "Error grave al crear el registro fiscal del ticket ${venta.ticket}; se deshace el cobro", e)
            throw e
        }
        Log.w(TAG, "No se ha podido crear el registro fiscal del ticket ${venta.ticket}; la venta queda guardada", e)
    }
}

/**
 * Errores de SQLite con los que la transacción puede haberse deshecho entera o la base no es de fiar. SQLCipher
 * lanza estas mismas clases de `android.database.sqlite` (las nombra su biblioteca nativa).
 */
internal fun esErrorGrave(e: Throwable): Boolean =
    e is SQLiteFullException ||
        e is SQLiteDiskIOException ||
        e is SQLiteOutOfMemoryException ||
        e is SQLiteDatabaseCorruptException ||
        e is SQLiteDatabaseLockedException ||
        e is SQLiteTableLockedException ||
        e is SQLiteReadOnlyDatabaseException

/**
 * Si la venta, escrita en esta misma transacción, ya no está, SQLite ha deshecho la transacción entera. Si ni
 * siquiera se puede consultar, se da por perdida: mejor fallar el cobro entero que dejarlo a medias.
 */
private suspend fun ventaSigueEnLaBase(db: PosDatabase, ventaId: String): Boolean =
    try {
        db.sales().findById(ventaId) != null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

/**
 * Escribe el registro con **una sola sentencia SQL**, sin abrir transacción ni `SAVEPOINT`.
 *
 * Por qué no con el `@Insert` del DAO: Room envuelve cada `@Insert` en una transacción anidada, y en Android un
 * hijo que termina sin éxito marca como fallida la de fuera, que se deshace entera al cerrarla **sin lanzar
 * nada**: la venta desaparecería en silencio (comprobado con Robolectric al escribir esto).
 *
 * Por qué no un `SAVEPOINT`: no hace falta. Una sentencia sola ya es atómica: si falla por una restricción o
 * un `RAISE(ABORT)`, SQLite deshace solo esa sentencia y la transacción de la venta sigue válida. Así además no
 * se depende de cómo clasifica cada versión de `SQLiteSession` (la de Android o la copia de SQLCipher) un
 * `ROLLBACK TO SAVEPOINT`, que en versiones antiguas tomaba por el fin de la transacción.
 *
 * **No todos los fallos se quedan en la sentencia:** con disco lleno, E/S, memoria (`SQLITE_FULL`,
 * `SQLITE_IOERR`, `SQLITE_NOMEM`) o `RAISE(ROLLBACK)`, SQLite puede deshacer la transacción entera (un
 * `SAVEPOINT` tampoco lo evitaría). Esos casos no se tragan: los relanza [anotarRegistroFiscal].
 *
 * Lo prueba `CadenaFiscalRoomTest` con fallos inyectados dentro de una transacción de fuera.
 */
private fun insertarAislado(db: PosDatabase, fila: FiscalRecordEntity) {
    // Columnas escritas a mano: si cambia FiscalRecordEntity (columnas o nombres), hay que cambiarlas aquí.
    // `sent_at` se omite a propósito: queda nulo.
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

/** JSON v1: campos canónicos AEAT en raíz y la foto fiscal inmutable bajo `snapshot`. */
internal fun instantaneaFiscalJson(foto: InstantaneaFiscal): String = buildJsonObject {
    val r = foto.registroAlta
    put("IDEmisorFactura", r.idEmisor)
    put("NumSerieFactura", r.numSerie)
    put("FechaExpedicionFactura", r.fechaExpedicion)
    put("TipoFactura", r.tipoFactura)
    put("CuotaTotal", r.cuotaTotal)
    put("ImporteTotal", r.importeTotal)
    put("Huella", r.huellaAnterior)
    put("FechaHoraHusoGenRegistro", r.fechaHoraGeneracion)
    putJsonObject("snapshot") {
        put("version", 2)
        put("generadoTs", foto.generadoTs)
        putJsonObject("datosFactura") {
            put("tipoDocumento", foto.venta.datosFactura.tipoDocumento.name)
            val destinatario = foto.venta.datosFactura.destinatario
            if (destinatario == null) {
                put("destinatario", JsonNull)
            } else {
                putJsonObject("destinatario") {
                    put("nombreRazon", destinatario.nombreRazon)
                    put("domicilio", destinatario.domicilio)
                    val identificacion = destinatario.identificacion
                    if (identificacion == null) {
                        put("identificacion", JsonNull)
                    } else {
                        putJsonObject("identificacion") {
                            put("nif", identificacion.nif)
                            put("codigoPais", identificacion.codigoPais)
                            put("idFiscalAlternativo", identificacion.idFiscalAlternativo)
                            put("tipoIdOtro", identificacion.tipoIdOtro?.name)
                        }
                    }
                }
            }
            put("numeroAcuerdoFacturacion", foto.venta.datosFactura.numeroAcuerdoFacturacion)
            put("facturaSinIdentifDestinatarioArt61d", foto.venta.datosFactura.facturaSinIdentifDestinatarioArt61d)
        }
        putJsonObject("venta") {
            put("id", foto.venta.id); put("serieId", foto.venta.serieId); put("numero", foto.venta.numero)
            put("cuentaId", foto.venta.cuentaId); put("ts", foto.venta.ts)
            put("empleadoId", foto.venta.empleadoId); put("dispositivoId", foto.venta.dispositivoId)
            put("emisorId", foto.venta.emisorId)
            putJsonArray("lineas") { foto.venta.lineas.forEach { l -> add(buildJsonObject {
                put("id", l.id); put("productoId", l.productoId); put("formatoId", l.formatoId)
                put("nombre", l.nombre); put("nombreFormato", l.nombreFormato); put("cantidad", l.cantidad)
                put("precioUnitarioCents", l.precioUnitario.value); put("costeUnitarioCents", l.costeUnitario?.value)
                put("iva", l.iva.percent); put("esInvitacion", l.esInvitacion)
                put(
                    "clasificacionFiscal",
                    l.clasificacionFiscal?.codigo
                        ?: if (l.iva.percent > 0) ClasificacionFiscalAeat.SUJETA_NO_EXENTA_SIN_INVERSION.codigo else null,
                )
                put("familiaId", l.familiaId); put("nombreFamilia", l.nombreFamilia); put("nombreFormatoId", l.nombreFormatoId)
            }) } }
            putJsonObject("pago") {
                put("metodo", foto.venta.pago.metodo.name); put("importeCents", foto.venta.pago.importe.value)
                put("entregadoCents", foto.venta.pago.entregado?.value); put("cambioCents", foto.venta.pago.cambio?.value)
            }
        }
        putJsonObject("emisor") {
            put("id", foto.emisor.id); put("nombreComercial", foto.emisor.nombreComercial)
            put("titular", foto.emisor.titular); put("nif", foto.emisor.nif)
            put("direccion1", foto.emisor.direccion1); put("direccion2", foto.emisor.direccion2)
            put("telefono", foto.emisor.telefono); put("ts", foto.emisor.ts); put("empleadoId", foto.emisor.empleadoId)
        }
        putJsonObject("sistema") {
            put("nombreRazonProductor", foto.sistema.nombreRazonProductor); put("nifProductor", foto.sistema.nifProductor)
            put("nombreSistemaInformatico", foto.sistema.nombreSistemaInformatico); put("idSistemaInformatico", foto.sistema.idSistemaInformatico)
            put("version", foto.sistema.version); put("numeroInstalacion", foto.sistema.numeroInstalacion)
            put("tipoUsoSoloVerifactu", foto.sistema.tipoUsoSoloVerifactu); put("tipoUsoMultiOT", foto.sistema.tipoUsoMultiOT)
            put("indicadorMultiplesOT", foto.sistema.indicadorMultiplesOT)
        }
        putJsonObject("cabeceraRemision") {
            put("tipo", foto.cabeceraRemision.tipo.name); put("incidencia", foto.cabeceraRemision.incidencia)
            putJsonObject("obligado") {
                put("nombreRazon", foto.cabeceraRemision.obligado.nombreRazon)
                put("nif", foto.cabeceraRemision.obligado.nif)
            }
        }
        putJsonObject("encadenamiento") {
            foto.encadenamiento.anterior?.let { a -> putJsonObject("anterior") {
                put("idEmisor", a.idEmisor); put("numSerie", a.numSerie)
                put("fechaExpedicion", a.fechaExpedicion); put("huella", a.huella)
            } } ?: put("anterior", JsonNull)
        }
    }
}.toString()

/** Compatible con el JSON canónico histórico de ocho campos: se interpreta como simplificada anónima F2. */
internal fun datosFacturaDePayload(json: String?): DatosFactura {
    val simplificada = DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA)
    if (json == null) return simplificada
    return runCatching {
        val snapshot = Json.parseToJsonElement(json).jsonObject["snapshot"]?.jsonObject ?: return simplificada
        val d = snapshot.getValue("datosFactura").jsonObject
        val destinatario = d["destinatario"]?.takeUnless { it is JsonNull }?.jsonObject?.let { obj ->
            val ident = obj["identificacion"]?.takeUnless { it is JsonNull }?.jsonObject?.let { i ->
                IdentificacionDestinatario(
                    nif = i["nif"]?.jsonPrimitive?.contentOrNull,
                    codigoPais = i["codigoPais"]?.jsonPrimitive?.contentOrNull,
                    idFiscalAlternativo = i["idFiscalAlternativo"]?.jsonPrimitive?.contentOrNull,
                    tipoIdOtro = i["tipoIdOtro"]?.jsonPrimitive?.contentOrNull?.let(TipoIdOtroAeat::valueOf),
                )
            }
            DestinatarioFiscal(obj.getValue("nombreRazon").jsonPrimitive.content, obj.getValue("domicilio").jsonPrimitive.content, ident)
        }
        DatosFactura(
            TipoDocumentoFactura.valueOf(d.getValue("tipoDocumento").jsonPrimitive.content),
            destinatario,
            d["numeroAcuerdoFacturacion"]?.jsonPrimitive?.contentOrNull,
            d["facturaSinIdentifDestinatarioArt61d"]?.jsonPrimitive?.content == "true",
        )
    }.getOrDefault(simplificada)
}

internal fun cabeceraFiscalDePayload(json: String): CabeceraRemision {
    val h = Json.parseToJsonElement(json).jsonObject.getValue("snapshot").jsonObject.getValue("cabeceraRemision").jsonObject
    val o = h.getValue("obligado").jsonObject
    return CabeceraRemision(
        DatosObligadoAeat(o.getValue("nombreRazon").jsonPrimitive.content, o.getValue("nif").jsonPrimitive.content),
        TipoRemision.valueOf(h.getValue("tipo").jsonPrimitive.content),
        h["incidencia"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull(),
    )
}
