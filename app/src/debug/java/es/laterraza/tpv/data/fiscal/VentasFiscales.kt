package es.laterraza.tpv.data.fiscal

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.fiscal.EmisionFiscalPreparada
import es.laterraza.tpv.application.fiscal.ModoFiscalActual
import es.laterraza.tpv.application.fiscal.emiteFacturas
import es.laterraza.tpv.data.db.AeatStatus
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.fiscal.aeat.AeatXmlBuilder
import es.laterraza.tpv.data.repo.RoomSaleRepository
import es.laterraza.tpv.data.repo.registroDePayload
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.fiscal.CabeceraRemision
import es.laterraza.tpv.domain.fiscal.DatosObligadoAeat
import es.laterraza.tpv.domain.fiscal.EncadenamientoFiscal
import es.laterraza.tpv.domain.fiscal.IdentidadSif
import es.laterraza.tpv.domain.fiscal.InstantaneaFiscal
import es.laterraza.tpv.domain.fiscal.QrFiscal
import es.laterraza.tpv.domain.fiscal.ReferenciaFacturaAnterior
import es.laterraza.tpv.domain.fiscal.TipoRemision
import es.laterraza.tpv.domain.fiscal.construirUrlVerificacion
import es.laterraza.tpv.domain.fiscal.registroAltaDe
import es.laterraza.tpv.domain.venta.DatosFactura
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Pago
import es.laterraza.tpv.domain.venta.TipoDocumentoFactura
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.domain.venta.motivosNoFacturable
import es.laterraza.tpv.domain.venta.serieDe
import es.laterraza.tpv.domain.venta.textoDe
import java.net.URI

/**
 * Con qué identidad se factura en la app de pruebas. Es inventada, y [nif] tiene que ser el de los datos fiscales de
 * la app: así el NIF de verdad nunca acaba en un registro. La de producción está por decidir (SPEC §11.4).
 */
class PerfilFiscal(val nif: String, val sistema: IdentidadSif, val baseQr: URI) {
    companion object {
        val SINTETICO = PerfilFiscal(
            nif = "00000000T",
            sistema = IdentidadSif(
                nombreRazonProductor = "PRODUCTOR SINTETICO",
                nifProductor = "00000000T",
                nombreSistemaInformatico = "La Terraza TPV (pruebas)",
                idSistemaInformatico = "LT",
                version = "0.2.0-pruebas",
                numeroInstalacion = "PRUEBAS-1",
                tipoUsoSoloVerifactu = true,
                tipoUsoMultiOT = false,
                indicadorMultiplesOT = false,
            ),
            baseQr = URI("https://prewww2.aeat.es/wlpl/TIKE-CONT/ValidarQR"),
        )
    }
}

internal const val FALTAN_DATOS_FISCALES = "Faltan los datos fiscales del bar en Gestión: sin ellos no se puede facturar"
internal const val DATOS_NO_SINTETICOS = "El modo de pruebas solo factura con los datos fiscales inventados"
internal const val NO_CUMPLE_FORMATO = "La factura no cumple el formato de la AEAT: no se ha cobrado"

/**
 * Las ventas de la app de pruebas. En ENSAYO son las de siempre, las de [room]. En PRUEBAS, [registrar] emite la
 * factura: la encadena a la última, construye su XML y su QR, la valida con los esquemas de la AEAT y guarda venta,
 * registro y trabajo de envío juntos. Va dentro de la transacción del cobro y no llama a la red: si algo falla se
 * lanza, y el cobro entero se deshace.
 *
 * Todos los cobros guardan su venta por [registrar], así que ninguno puede dejar una venta sin factura.
 */
class VentasFiscales(
    private val room: RoomSaleRepository,
    private val db: PosDatabase,
    private val emisores: EmisorRepository,
    private val modo: ModoFiscalActual,
    private val perfil: PerfilFiscal,
    private val reloj: Clock,
    private val cumpleXsd: (peticion: String) -> Boolean,
) : SaleRepository by room {

    override suspend fun registrar(venta: Venta) {
        if (modo.emiteFacturas) room.registrarFiscal(venta, preparar(venta)) else room.registrar(venta)
    }

    /** Un ensayo completo de la factura, sin guardar nada ni gastar número: lo que aquí pasa, pasa al cobrar. */
    override suspend fun comprobarFactura(cuenta: Cuenta, datos: DatosFactura?) {
        if (!modo.emiteFacturas) return
        val factura = datos ?: DatosFactura(TipoDocumentoFactura.SIMPLIFICADA_ORDINARIA)
        val motivos = motivosNoFacturable(cuenta, factura)
        if (motivos.isNotEmpty()) throw ErrorCuenta.TransicionInvalida(motivos.joinToString(". ", transform = ::textoDe))
        var linea = 0
        val venta = Venta.deCuenta(
            cuenta, "ensayo", serieDe(factura.tipoDocumento), NUMERO_MAXIMO, reloj.ahora(), Actor("ensayo", "ensayo"),
            Pago(MetodoPago.TARJETA, cuenta.total(), null, null), factura, { "ensayo-${linea++}" },
        )
        preparar(venta.copy(emisorId = emisores.vigente()?.id))
    }

    private suspend fun preparar(venta: Venta): EmisionFiscalPreparada {
        val emisor = venta.emisorId?.let { emisores.emisor(it) } ?: throw ErrorCuenta.TransicionInvalida(FALTAN_DATOS_FISCALES)
        if (emisor.nif != perfil.nif) throw ErrorCuenta.TransicionInvalida(DATOS_NO_SINTETICOS)
        val ultimo = db.fiscalRecords().lastInFiscalChain(AeatStatus.REHEARSAL.value)
        val anterior = ultimo?.let {
            val r = checkNotNull(registroDePayload(it.payloadJson)) { "El último registro fiscal no se puede leer." }
            ReferenciaFacturaAnterior(r.idEmisor, r.numSerie, r.fechaExpedicion, it.ownHuella)
        }
        val generadoTs = reloj.ahora()
        val instantanea = InstantaneaFiscal(
            venta = venta,
            emisor = emisor,
            sistema = perfil.sistema,
            cabeceraRemision = CabeceraRemision(DatosObligadoAeat(emisor.titular, emisor.nif), TipoRemision.VOLUNTARIA),
            encadenamiento = EncadenamientoFiscal(anterior),
            registroAlta = registroAltaDe(venta, emisor.nif, anterior?.huella.orEmpty(), generadoTs),
            generadoTs = generadoTs,
        )
        val xml = try {
            AeatXmlBuilder.construirRegistroFactura(instantanea)
        } catch (e: IllegalArgumentException) {
            // El motivo técnico podría nombrar datos del cliente: no se enseña.
            throw ErrorCuenta.TransicionInvalida(NO_CUMPLE_FORMATO)
        }
        if (!cumpleXsd(AeatXmlBuilder.construirPeticionRemision(instantanea.cabeceraRemision, listOf(xml)))) {
            throw ErrorCuenta.TransicionInvalida(NO_CUMPLE_FORMATO)
        }
        return EmisionFiscalPreparada(
            instantanea, xml, construirUrlVerificacion(QrFiscal.desde(instantanea), perfil.baseQr).toASCIIString(),
        )
    }

    private companion object {
        /** El número más largo que da la serie, para ensayar con el peor caso. */
        const val NUMERO_MAXIMO = 999_999L
    }
}
