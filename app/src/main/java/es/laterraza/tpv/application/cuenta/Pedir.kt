package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.carta.Disponibles
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cambio
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.DesgloseIva
import es.laterraza.tpv.domain.venta.desgloseIva
import javax.inject.Inject

class AnadirLinea @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val disponibles: Disponibles,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(
        cuentaId: String,
        version: Long,
        productoId: String,
        formatoId: String,
        cantidad: Int = 1,
        nota: String? = null,
    ): Cuenta {
        val producto = catalogo.producto(productoId) ?: throw ErrorCuenta.NoEncontrado("el producto $productoId")
        disponibles.comprobar(producto)
        val formato = producto.formatos.firstOrNull { it.id == formatoId }
            ?: throw ErrorCuenta.NoEncontrado("el formato $formatoId de ${producto.nombre}")
        val familia = catalogo.familia(producto.familiaId)
        return editor.editar(cuentaId, version) { cuenta ->
            val ts = reloj.ahora()
            registrarSiReabre(cuenta, ts, auditoria, ids, actor)
            val linea = LineaCuenta.nueva(ids.nuevo(), producto, formato, cantidad, nota, ts, actor, familia)
            Cambio(cuenta.anadirLinea(linea))
        }
    }
}

/**
 * Corrige la cantidad de una línea sin enviar. No se borra nada: el antes y el
 * después quedan en la auditoría, como pide el principio 1 de la especificación.
 * Subir la cantidad comprueba la disponibilidad, como al añadir; bajarla no.
 */
class CambiarCantidad @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val disponibles: Disponibles,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String, cantidad: Int): Cuenta =
        editor.editar(cuentaId, version) { cuenta ->
            val antes = cuenta.linea(lineaId)
            // Bajar la cantidad se permite siempre; subirla pide lo mismo que añadir.
            if (cantidad > antes.cantidad) {
                val producto = catalogo.producto(antes.productoId)
                    ?: throw ErrorCuenta.NoEncontrado("el producto ${antes.productoId}")
                disponibles.comprobar(producto)
            }
            val cambiada = cuenta.cambiarCantidad(lineaId, cantidad)
            val ts = reloj.ahora()
            registrarSiReabre(cuenta, ts, auditoria, ids, actor)
            auditoria.registrar(
                EventoAuditoria(
                    id = ids.nuevo(), ts = ts, empleadoId = actor.empleadoId,
                    dispositivoId = actor.dispositivoId, tipo = TipoEvento.CANTIDAD_CAMBIADA,
                    tipoEntidad = TipoEntidad.CUENTA, entidadId = cuenta.id, motivo = null,
                    datos = mapOf(
                        "lineaId" to antes.id,
                        "producto" to
                            if (antes.nombreFormato == antes.nombre) antes.nombre else "${antes.nombre} (${antes.nombreFormato})",
                        "cantidadAntes" to antes.cantidad.toString(),
                        "cantidadDespues" to cantidad.toString(),
                    ),
                ),
            )
            Cambio(cambiada)
        }
}

/**
 * Cambiar lo pedido con la precuenta ya entregada la invalida: queda
 * constancia, porque es la forma de cobrar de más sin que se note.
 */
private suspend fun registrarSiReabre(cuenta: Cuenta, ts: Long, auditoria: AuditLog, ids: IdGenerator, actor: Actor) {
    if (cuenta.estado != EstadoCuenta.PRECUENTA) return
    auditoria.registrar(
        EventoAuditoria(
            id = ids.nuevo(), ts = ts, empleadoId = actor.empleadoId,
            dispositivoId = actor.dispositivoId, tipo = TipoEvento.PRECUENTA_REABIERTA,
            tipoEntidad = TipoEntidad.CUENTA, entidadId = cuenta.id, motivo = null,
            datos = mapOf("totalPrecuentaCents" to cuenta.total().value.toString()),
        ),
    )
}

class AnotarLinea @Inject constructor(private val editor: EditorCuenta) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String, nota: String?): Cuenta =
        editor.editar(cuentaId, version) { Cambio(it.anotar(lineaId, nota)) }
}

class EnviarComanda @Inject constructor(
    private val editor: EditorCuenta,
    private val catalogo: CatalogRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long): Cuenta {
        val pases = catalogo.pases()
        val puestos = catalogo.puestos()
        return editor.editar(cuentaId, version) {
            it.enviar(pases, puestos, reloj.ahora(), actor, ids::nuevo)
        }
    }
}

class MarcharPase @Inject constructor(
    private val editor: EditorCuenta,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    suspend operator fun invoke(cuentaId: String, version: Long, paseId: String): Cuenta =
        editor.editar(cuentaId, version) { it.marcharPase(paseId, reloj.ahora(), actor, ids::nuevo) }
}

class MarcarServida @Inject constructor(private val editor: EditorCuenta) {
    suspend operator fun invoke(cuentaId: String, version: Long, lineaId: String): Cuenta =
        editor.editar(cuentaId, version) { Cambio(it.marcarServida(lineaId)) }
}

/** La precuenta no es un documento fiscal: no lleva número y dice «NO ES FACTURA». */
data class Precuenta(val cuenta: Cuenta) {
    val total: Cents get() = cuenta.total()
    val desglose: List<DesgloseIva> get() = cuenta.desgloseIva()
}

class PedirPrecuenta @Inject constructor(
    private val editor: EditorCuenta,
    private val reloj: Clock,
) {
    suspend operator fun invoke(cuentaId: String, version: Long): Precuenta =
        Precuenta(editor.editar(cuentaId, version) { Cambio(it.pedirPrecuenta(reloj.ahora())) })
}
