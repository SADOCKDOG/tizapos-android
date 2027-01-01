package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OfertasRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.carta.MotivoNoDisponible
import es.laterraza.tpv.domain.carta.OfertaDelDia
import es.laterraza.tpv.domain.carta.finDeAgotado
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import java.time.ZoneId
import javax.inject.Inject

private const val QUE_OFRECER = "ofrecer platos fuera de carta"

/**
 * Ofrece un plato fuera de carta hasta las 6:00 siguientes, como un agotado. Si ya se ofrece, no hace nada. Uno normal
 * o de baja se rechaza: el Registro diría que se ofrece algo que no ha cambiado.
 */
class OfrecerHoy @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val ofertas: OfertasRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val zona: ZoneId,
) {
    suspend operator fun invoke(productoId: String, nombre: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE_OFRECER)
        val plato = gestion.carta().platos.firstOrNull { it.producto.id == productoId }
            ?: throw ErrorCuenta.NoEncontrado("el producto $productoId")
        if (!plato.activo) throw ErrorCuenta.NoDisponible(plato.producto.nombre, MotivoNoDisponible.DADO_DE_BAJA)
        if (!plato.producto.fueraDeCarta) {
            throw ErrorCuenta.TransicionInvalida("${plato.producto.nombre} no es un producto fuera de carta")
        }
        val ahora = reloj.ahora()
        if (ofertas.vigente(productoId, ahora) != null) return@ejecutar
        val actor = sesion.actor()
        val o = OfertaDelDia(ids.nuevo(), productoId, ahora, finDeAgotado(ahora, zona), actor.empleadoId)
        ofertas.marcar(o)
        auditoria.registrar(
            nuevoEvento(ids, ahora, actor, TipoEvento.OFRECIDO_HOY, TipoEntidad.PRODUCTO, productoId,
                mapOf("producto" to nombre, "hasta" to o.hasta.toString())),
        )
    }
}

/** Retira antes de hora lo que se ofrece: cierra la oferta vigente con la hora y quién lo hizo. */
class DejarDeOfrecer @Inject constructor(
    private val tx: Transaccion,
    private val ofertas: OfertasRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(productoId: String, nombre: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, QUE_OFRECER)
        retirarOfertaDentro(ofertas, auditoria, reloj, ids, sesion, productoId, nombre)
    }
}

/**
 * Cierra la oferta vigente del producto, si la hay, con su apunte. También al darlo de baja o quitarle la marca de fuera
 * de carta: si no, al volver antes de las 6:00 saldría ofrecido sin que nadie lo ofreciera. El llamador ya está en la
 * transacción y ha comprobado la sesión.
 */
internal suspend fun retirarOfertaDentro(
    ofertas: OfertasRepository, auditoria: AuditLog, reloj: Clock, ids: IdGenerator,
    sesion: SesionEncargado, productoId: String, nombre: String,
) {
    val ahora = reloj.ahora()
    val o = ofertas.vigente(productoId, ahora) ?: return
    val actor = sesion.actor()
    ofertas.quitar(o.id, ahora, actor.empleadoId)
    auditoria.registrar(
        nuevoEvento(ids, ahora, actor, TipoEvento.OFERTA_RETIRADA, TipoEntidad.PRODUCTO, productoId,
            mapOf("producto" to nombre, "marcadoPor" to o.marcadoPor)),
    )
}
