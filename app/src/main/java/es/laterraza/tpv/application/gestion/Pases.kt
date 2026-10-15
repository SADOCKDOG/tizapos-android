package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.carta.bloqueoBajaPase
import es.laterraza.tpv.domain.carta.enUso
import es.laterraza.tpv.domain.carta.erroresAvisoPase
import es.laterraza.tpv.domain.carta.erroresNombrePase
import es.laterraza.tpv.domain.carta.normalizar
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.sala.Pase
import javax.inject.Inject

// Gestión › Carta › Pases. Ver la especificación de 2026-10-15 (Pases en Gestión).
// Enviar y marchar siguen leyendo todos los pases, también los de baja.

private const val QUE = "cambiar los pases"

private fun siNo(b: Boolean) = if (b) "Sí" else "No"

private fun aviso(minutos: Int?) = minutos?.let { "$it min" } ?: "No"

/** «Nombre: Postres · Sale al enviar: No · Aviso en espera: 20 min», solo con los campos que se piden. */
private fun Pase.describir(conNombre: Boolean = true, conMarcha: Boolean = true, conAviso: Boolean = true) = listOfNotNull(
    "Nombre: $nombre".takeIf { conNombre },
    "Sale al enviar: ${siNo(marchaAlEnviar)}".takeIf { conMarcha },
    "Aviso en espera: ${aviso(avisoMinutos)}".takeIf { conAviso },
).joinToString(" · ")

private fun List<Pase>.paseO(id: String) = firstOrNull { it.id == id } ?: throw ErrorCuenta.NoEncontrado("el pase $id")

class GuardarPase @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    /**
     * Con [id] nulo, un pase nuevo al final. «Sale al enviar» solo cuenta para lo que se envíe desde ahora.
     * [avisoMinutos] nulo: sin aviso. Se guarda aunque el pase salga al enviar, por si se vuelve a apagar.
     */
    suspend operator fun invoke(id: String?, nombre: String, marchaAlEnviar: Boolean, avisoMinutos: Int?): Pase = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val pases = gestion.carta().pases
        val antes = id?.let { pases.paseO(it) }
        val errores = erroresNombrePase(nombre, pases.filter { it.activo && it.id != id }.map { it.nombre }) + erroresAvisoPase(avisoMinutos)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val p = antes?.copy(nombre = nombre.trim(), marchaAlEnviar = marchaAlEnviar, avisoMinutos = avisoMinutos)
            ?: Pase(ids.nuevo(), nombre.trim(), (pases.maxOfOrNull { it.orden } ?: 0) + 1, marchaAlEnviar, avisoMinutos = avisoMinutos)
        if (antes != null && p == antes) return@ejecutar antes
        gestion.guardarPase(p)
        val datos = if (antes == null) {
            mapOf("nombre" to p.nombre, "despues" to p.describir())
        } else {
            val cambiaNombre = antes.nombre != p.nombre
            val cambiaMarcha = antes.marchaAlEnviar != p.marchaAlEnviar
            val cambiaAviso = antes.avisoMinutos != p.avisoMinutos
            mapOf(
                "nombre" to p.nombre,
                "antes" to antes.describir(cambiaNombre, cambiaMarcha, cambiaAviso),
                "despues" to p.describir(cambiaNombre, cambiaMarcha, cambiaAviso),
            )
        }
        val tipo = if (antes == null) TipoEvento.PASE_CREADO else TipoEvento.PASE_CAMBIADO
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.PASE, p.id, datos))
        p
    }
}

/** Intercambia el orden con el vecino activo de arriba o de abajo; en el borde no escribe ni audita. */
class MoverPase @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, arriba: Boolean) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val todos = gestion.carta().pases
        val p = todos.paseO(id)
        val lista = todos.filter { it.activo }.sortedBy { it.orden }
        val i = lista.indexOf(p).takeIf { it >= 0 } ?: return@ejecutar
        val j = if (arriba) i - 1 else i + 1
        if (j !in lista.indices) return@ejecutar
        val otro = lista[j]
        if (p.orden == otro.orden) return@ejecutar
        gestion.guardarPase(p.copy(orden = otro.orden))
        gestion.guardarPase(otro.copy(orden = p.orden))
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.PASE_MOVIDO, TipoEntidad.PASE, id, mapOf("nombre" to p.nombre, "despues" to "posición ${j + 1}")),
        )
    }
}

/** Se bloquea si es el último activo, si lo usa un plato activo o si queda algo suyo por marchar. */
class DarDeBajaPase @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val cuentas: OrderRepository,
    private val catalogo: CatalogRepository,
) {
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val carta = gestion.carta()
        val p = carta.pases.paseO(id)
        if (!p.activo) return@ejecutar
        val abiertas = cuentas.abiertas()
        bloqueoBajaPase(
            id,
            carta.platos.filter { it.activo }.map { it.producto },
            abiertas,
            dondeEstan(abiertas, catalogo),
            carta.pases.count { it.activo },
        )?.let { throw it.enUso(p.nombre) }
        gestion.activarPase(id, false)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.PASE_BAJA, TipoEntidad.PASE, id, mapOf("nombre" to p.nombre)))
    }
}

/** Recuperar solo se rechaza si otro pase activo tiene el mismo nombre. */
class RecuperarPase @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val todos = gestion.carta().pases
        val p = todos.paseO(id)
        if (p.activo) return@ejecutar
        if (todos.any { it.activo && it.id != id && normalizar(it.nombre) == normalizar(p.nombre) }) throw nombreRepetidoAlRecuperar(p.nombre)
        gestion.activarPase(id, true)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.PASE_RECUPERADO, TipoEntidad.PASE, id, mapOf("nombre" to p.nombre)))
    }
}
