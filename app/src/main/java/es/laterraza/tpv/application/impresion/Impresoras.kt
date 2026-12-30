package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.esDemo
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.gestion.exigirEncargado
import es.laterraza.tpv.application.gestion.nuevoEvento
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ImpresorasGestion
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.ResultadoPrueba
import es.laterraza.tpv.domain.impresion.erroresImpresora
import es.laterraza.tpv.domain.impresion.conAvisoDemo
import es.laterraza.tpv.domain.impresion.maquetaPrueba
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.ZoneId
import javax.inject.Inject

private const val QUE = "cambiar las impresoras"

private fun Impresora.ficha() = "$nombre · ${resumen()}"

class ConsultarImpresoras @Inject constructor(
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
) {
    operator fun invoke(): Flow<ImpresorasGestion> =
        combine(impresoras.observar(), ajustes.observar(Ajuste.IMPRESORA_CAJA)) { lista, caja -> ImpresorasGestion(lista, caja) }
}

/** Alta (id null) o edición. La primera que se da de alta queda como impresora de caja. Devuelve el id. */
class GuardarImpresora @Inject constructor(
    private val tx: Transaccion,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String?, borrador: BorradorImpresora): String = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val antes = id?.let { impresoras.impresora(it) ?: throw ErrorCuenta.NoEncontrado("esa impresora") }
        // Una de baja no ocupa su IP: se comprueba al recuperarla.
        val otras = if (antes == null || antes.activa) impresoras.todas().filter { it.activa && it.id != id } else emptyList()
        val errores = erroresImpresora(borrador, otras)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val ts = reloj.ahora()
        val actor = sesion.actor()
        if (antes == null) {
            val nueva = borrador.aImpresora(ids.nuevo(), ts)
            impresoras.insertar(nueva)
            auditoria.registrar(
                nuevoEvento(ids, ts, actor, TipoEvento.IMPRESORA_CREADA, TipoEntidad.IMPRESORA, nueva.id, mapOf("nombre" to nueva.nombre, "despues" to nueva.resumen())),
            )
            if (ajustes.valor(Ajuste.IMPRESORA_CAJA) == null) {
                ajustes.guardar(Ajuste.IMPRESORA_CAJA, nueva.id)
                auditoria.registrar(
                    nuevoEvento(ids, ts, actor, TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, Ajuste.IMPRESORA_CAJA, mapOf("despues" to nueva.nombre, "despuesId" to nueva.id)),
                )
            }
            nueva.id
        } else {
            val nueva = borrador.aplicarA(antes)
            if (nueva != antes) {
                impresoras.actualizar(nueva)
                auditoria.registrar(
                    nuevoEvento(
                        ids, ts, actor, TipoEvento.IMPRESORA_CAMBIADA, TipoEntidad.IMPRESORA, nueva.id,
                        mapOf("nombre" to nueva.nombre, "antes" to antes.ficha(), "despues" to nueva.ficha()),
                    ),
                )
            }
            antes.id
        }
    }
}

/** La baja no toca los puestos: el que la use imprime en la de caja hasta que se le elija otra. */
class BajaImpresora @Inject constructor(
    private val tx: Transaccion,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val i = impresoras.impresora(id) ?: throw ErrorCuenta.NoEncontrado("esa impresora")
        if (!i.activa) return@ejecutar
        if (ajustes.valor(Ajuste.IMPRESORA_CAJA) == id) throw ErrorCuenta.TransicionInvalida("Elige antes otra impresora de caja")
        impresoras.actualizar(i.copy(activa = false))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.IMPRESORA_BAJA, TipoEntidad.IMPRESORA, id, mapOf("nombre" to i.nombre)))
    }
}

class RecuperarImpresora @Inject constructor(
    private val tx: Transaccion,
    private val impresoras: PrinterRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val i = impresoras.impresora(id) ?: throw ErrorCuenta.NoEncontrado("esa impresora")
        if (i.activa) return@ejecutar
        if (impresoras.todas().any { it.activa && it.host == i.host && it.puerto == i.puerto }) {
            throw ErrorCuenta.TransicionInvalida("Ya hay otra impresora activa en ${i.host}:${i.puerto}")
        }
        impresoras.actualizar(i.copy(activa = true))
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.IMPRESORA_RECUPERADA, TipoEntidad.IMPRESORA, id, mapOf("nombre" to i.nombre)))
    }
}

/** La de caja saca el ticket, la precuenta y abre el cajón. */
class ElegirImpresoraCaja @Inject constructor(
    private val tx: Transaccion,
    private val impresoras: PrinterRepository,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val i = impresoras.impresora(id) ?: throw ErrorCuenta.NoEncontrado("esa impresora")
        if (!i.activa) throw ErrorCuenta.TransicionInvalida("Esa impresora está dada de baja")
        val antesId = ajustes.valor(Ajuste.IMPRESORA_CAJA)
        if (antesId == id) return@ejecutar
        ajustes.guardar(Ajuste.IMPRESORA_CAJA, id)
        val datos = buildMap {
            antesId?.let { a ->
                put("antes", impresoras.impresora(a)?.nombre ?: a)
                put("antesId", a)
            }
            put("despues", i.nombre)
            put("despuesId", id)
        }
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, Ajuste.IMPRESORA_CAJA, datos))
    }
}

/** §7.4: cada puesto elige su principal y su respaldo entre las activas; sin principal, imprime en la de caja. */
class ElegirImpresorasPuesto @Inject constructor(
    private val tx: Transaccion,
    private val gestionCarta: GestionCartaRepository,
    private val impresoras: PrinterRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(puestoId: String, principalId: String?, respaldoId: String?): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val puesto = gestionCarta.carta().puestos.firstOrNull { it.id == puestoId } ?: throw ErrorCuenta.NoEncontrado("ese puesto")
        // Una de baja solo vale si el puesto ya la tenía en ese mismo campo: así se conserva mientras se cambia la otra.
        for ((id, actual) in listOf(principalId to puesto.impresoraId, respaldoId to puesto.respaldoId)) {
            if (id == null) continue
            val i = impresoras.impresora(id) ?: throw ErrorCuenta.NoEncontrado("esa impresora")
            if (!i.activa && id != actual) throw ErrorCuenta.TransicionInvalida("Esa impresora está dada de baja")
        }
        if (principalId != null && principalId == respaldoId) {
            throw ErrorCuenta.TransicionInvalida("La principal y el respaldo no pueden ser la misma impresora")
        }
        if (puesto.impresoraId == principalId && puesto.respaldoId == respaldoId) return@ejecutar
        val antes = fichaPuesto(puesto.impresoraId, puesto.respaldoId)
        val despues = fichaPuesto(principalId, respaldoId)
        gestionCarta.cambiarImpresorasPuesto(puestoId, principalId, respaldoId)
        val datos = buildMap {
            put("puesto", puesto.nombre)
            put("antes", antes)
            put("despues", despues)
            // Siempre las cuatro, con "" para ninguna: así se distingue «quitada» de «no tocada».
            put("principalAntesId", puesto.impresoraId.orEmpty())
            put("respaldoAntesId", puesto.respaldoId.orEmpty())
            put("principalId", principalId.orEmpty())
            put("respaldoId", respaldoId.orEmpty())
        }
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.PUESTO_CAMBIADO, TipoEntidad.PUESTO, puestoId, datos))
    }

    private suspend fun nombre(id: String?) = id?.let { impresoras.impresora(it)?.nombre ?: it } ?: "ninguna"

    private suspend fun fichaPuesto(principal: String?, respaldo: String?) = "Principal: ${nombre(principal)} · Respaldo: ${nombre(respaldo)}"
}

/**
 * «Imprimir de prueba» (§7.3). Va directa, sin cola ni evento: se quiere saber
 * en el momento si la impresora responde.
 */
class ImprimirPrueba @Inject constructor(
    private val impresoras: PrinterRepository,
    private val puerto: PrinterPort,
    private val codificador: CodificadorImpresion,
    private val reloj: Clock,
    private val zona: ZoneId,
    private val sesion: SesionEncargado,
    private val ajustes: AjustesRepository,
) {
    suspend operator fun invoke(id: String): ResultadoPrueba {
        exigirEncargado(sesion, QUE)
        val i = impresoras.impresora(id) ?: throw ErrorCuenta.NoEncontrado("esa impresora")
        val estado = puerto.estado(i)
        when (estado) {
            EstadoImpresora.SIN_PAPEL -> return ResultadoPrueba(estado, ResultadoEnvio.SIN_PAPEL)
            EstadoImpresora.TAPA_ABIERTA -> return ResultadoPrueba(estado, ResultadoEnvio.TAPA_ABIERTA)
            EstadoImpresora.CON_ERROR -> return ResultadoPrueba(estado, ResultadoEnvio.CON_ERROR)
            EstadoImpresora.LISTA, EstadoImpresora.SIN_RESPUESTA -> Unit
        }
        val hoja = maquetaPrueba(i, estado, impresoras.puestosQueUsan(id), reloj.ahora(), zona)
        val documento = if (ajustes.esDemo()) conAvisoDemo(hoja, i.columnas) else hoja
        return ResultadoPrueba(estado, puerto.enviar(i, codificador.codificar(documento, i.columnas)))
    }
}
