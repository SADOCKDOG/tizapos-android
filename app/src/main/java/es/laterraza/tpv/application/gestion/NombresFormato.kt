package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.carta.NombreFormato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.bloqueoBajaNombreFormato
import es.laterraza.tpv.domain.carta.enUso
import es.laterraza.tpv.domain.carta.erroresNombreFormato
import es.laterraza.tpv.domain.carta.normalizar
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject

/** Recuperar choca con otro elemento activo del mismo tipo y el mismo nombre normalizado. */
internal fun nombreRepetidoAlRecuperar(nombre: String) =
    ErrorCuenta.EnUso(nombre, listOf("ya hay otro activo con ese nombre"), "Cámbiale el nombre antes de recuperarlo.", "recuperar")

/**
 * Platos activos que tienen algún formato con el maestro [id]. Mira los formatos que trae la
 * carta: los activos o, si el plato no tiene ninguno activo, los de baja (`PlatoGestion.formatosDeBaja`).
 */
fun platosQueUsan(carta: CartaGestion, id: String): List<Producto> =
    carta.platos.filter { it.activo && it.producto.formatos.any { f -> f.nombreId == id } }.map { it.producto }

class GuardarNombreFormato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String?, nombre: String): NombreFormato = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los formatos")
        val carta = gestion.carta()
        val antes = id?.let { i -> carta.nombresFormato.firstOrNull { it.id == i } ?: throw ErrorCuenta.NoEncontrado("el formato $i") }
        val otros = carta.nombresFormato.filter { it.activo && it.id != id }.map { it.nombre }
        val errores = erroresNombreFormato(nombre, otros)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val n = NombreFormato(
            antes?.id ?: ids.nuevo(),
            nombre.trim(),
            antes?.orden ?: ((carta.nombresFormato.maxOfOrNull { it.orden } ?: 0) + 1),
            antes?.activo ?: true,
        )
        gestion.guardarNombreFormato(n)
        val (tipo, datos) = if (antes == null) {
            TipoEvento.NOMBRE_FORMATO_CREADO to mapOf("despues" to n.nombre)
        } else {
            TipoEvento.NOMBRE_FORMATO_CAMBIADO to mapOf(
                "antes" to antes.nombre,
                "despues" to n.nombre,
                "platos" to platosQueUsan(carta, n.id).joinToString(", ") { it.nombre },
            )
        }
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.NOMBRE_FORMATO, n.id, datos))
        n
    }
}

/** Intercambia el orden con el vecino de arriba o de abajo; si el orden no cambia (en el borde), no escribe ni audita. */
class MoverNombreFormato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, arriba: Boolean) = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los formatos")
        val lista = gestion.nombresFormato().sortedBy { it.orden }
        val i = lista.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: throw ErrorCuenta.NoEncontrado("el formato $id")
        val j = if (arriba) i - 1 else i + 1
        if (j !in lista.indices) return@ejecutar
        val a = lista[i]
        val b = lista[j]
        if (a.orden == b.orden) return@ejecutar
        gestion.guardarNombreFormato(a.copy(orden = b.orden))
        gestion.guardarNombreFormato(b.copy(orden = a.orden))
        auditoria.registrar(
            nuevoEvento(
                ids, reloj.ahora(), sesion.actor(), TipoEvento.NOMBRE_FORMATO_CAMBIADO, TipoEntidad.NOMBRE_FORMATO, a.id,
                mapOf("antes" to "orden=${a.orden}", "despues" to "orden=${b.orden}", "nombre" to a.nombre),
            ),
        )
    }
}

class DarDeBajaNombreFormato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los formatos")
        val carta = gestion.carta()
        val n = carta.nombresFormato.firstOrNull { it.id == id } ?: throw ErrorCuenta.NoEncontrado("el formato $id")
        if (!n.activo) return@ejecutar
        bloqueoBajaNombreFormato(id, platosQueUsan(carta, id))?.let { throw it.enUso(n.nombre) }
        gestion.activarNombreFormato(id, false)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.NOMBRE_FORMATO_BAJA, TipoEntidad.NOMBRE_FORMATO, id, mapOf("nombre" to n.nombre)))
    }
}

/** Recuperar un maestro solo se rechaza si otro activo ya tiene el mismo nombre. */
class RecuperarNombreFormato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los formatos")
        val todos = gestion.nombresFormato()
        val n = todos.firstOrNull { it.id == id } ?: throw ErrorCuenta.NoEncontrado("el formato $id")
        if (n.activo) return@ejecutar
        if (todos.any { it.activo && it.id != id && normalizar(it.nombre) == normalizar(n.nombre) }) throw nombreRepetidoAlRecuperar(n.nombre)
        gestion.activarNombreFormato(id, true)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.NOMBRE_FORMATO_RECUPERADO, TipoEntidad.NOMBRE_FORMATO, id, mapOf("nombre" to n.nombre)))
    }
}
