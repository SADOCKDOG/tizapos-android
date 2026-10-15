package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionSalaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.carta.enUso
import es.laterraza.tpv.domain.carta.normalizar
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.SalaGestion
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.sala.ZonaGestion
import es.laterraza.tpv.domain.sala.bloqueoBajaMesa
import es.laterraza.tpv.domain.sala.bloqueoBajaZona
import es.laterraza.tpv.domain.sala.bloqueoRecuperarMesa
import es.laterraza.tpv.domain.sala.erroresMesa
import es.laterraza.tpv.domain.sala.erroresSerie
import es.laterraza.tpv.domain.sala.erroresZona
import es.laterraza.tpv.domain.sala.nombresSerie
import es.laterraza.tpv.domain.sala.reordenar
import javax.inject.Inject

// Gestión › Sala. Ver la especificación de 2026-10-15, §3 y §4.

private const val QUE = "cambiar la sala"

/** «T4 · 4 plazas · Terraza»: el Registro no depende de cómo esté la sala después. */
private fun describir(m: Mesa, zona: ZonaGestion?) =
    "${m.nombre} · ${m.plazas} ${if (m.plazas == 1) "plaza" else "plazas"} · ${zona?.zona?.nombre ?: m.zonaId}"

private fun SalaGestion.zonaO(id: String) = zona(id) ?: throw ErrorCuenta.NoEncontrado("la zona $id")
private fun SalaGestion.mesaO(id: String) = mesa(id) ?: throw ErrorCuenta.NoEncontrado("la mesa $id")

class GuardarZona @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    /** Con [id] nulo, una zona nueva con mesas al final; si no, solo cambia el nombre. */
    suspend operator fun invoke(id: String?, nombre: String): Zona = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val antes = id?.let { sala.zonaO(it).zona }
        val otras = sala.zonas.filter { it.activa && it.zona.id != id }.map { it.zona.nombre }
        val errores = erroresZona(nombre, otras)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val limpio = nombre.trim()
        if (antes == null) {
            val z = Zona(ids.nuevo(), limpio, tieneMesas = true, orden = sala.siguienteOrdenZona())
            gestion.insertarZona(z)
            auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.ZONA_CREADA, TipoEntidad.ZONA, z.id, mapOf("nombre" to z.nombre, "despues" to z.nombre)))
            z
        } else if (antes.nombre == limpio) {
            antes
        } else {
            val z = antes.copy(nombre = limpio)
            gestion.actualizarZona(z)
            auditoria.registrar(
                nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.ZONA_CAMBIADA, TipoEntidad.ZONA, z.id, mapOf("nombre" to z.nombre, "antes" to antes.nombre, "despues" to z.nombre)),
            )
            z
        }
    }
}

/** Sube ([delta] = -1) o baja (+1) entre las zonas activas; en el borde no escribe ni audita. */
class OrdenarZona @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, delta: Int) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val z = sala.zonaO(id).zona
        val lista = sala.zonasActivas
        val cambios = reordenar(lista, { it.id }, { it.orden }, id, delta)
        if (cambios.isEmpty()) return@ejecutar
        lista.filter { it.id in cambios }.forEach { gestion.actualizarZona(it.copy(orden = cambios.getValue(it.id))) }
        val posicion = lista.indexOfFirst { it.id == id } + delta + 1
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.ZONA_MOVIDA, TipoEntidad.ZONA, id, mapOf("nombre" to z.nombre, "despues" to "posición $posicion")),
        )
    }
}

/** Barra nunca; una zona, solo sin mesas activas. [comprobar] avisa antes de pedir confirmación. */
class BajaZona @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    private fun exigir(sala: SalaGestion, z: Zona) {
        bloqueoBajaZona(z, sala.mesasActivasDe(z.id))?.let { throw it.enUso(z.nombre) }
    }

    suspend fun comprobar(id: String) {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        exigir(sala, sala.zonaO(id).zona)
    }

    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val z = sala.zonaO(id)
        if (!z.activa) return@ejecutar
        exigir(sala, z.zona)
        gestion.activarZona(id, false)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.ZONA_BAJA, TipoEntidad.ZONA, id, mapOf("nombre" to z.zona.nombre)))
    }
}

/** Vuelve al final del orden; se rechaza si otra zona activa tiene el mismo nombre. */
class RecuperarZona @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val z = sala.zonaO(id)
        if (z.activa) return@ejecutar
        if (sala.zonasActivas.any { normalizar(it.nombre) == normalizar(z.zona.nombre) }) throw nombreRepetidoAlRecuperar(z.zona.nombre)
        gestion.actualizarZona(z.zona.copy(orden = sala.siguienteOrdenZona()))
        gestion.activarZona(id, true)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.ZONA_RECUPERADA, TipoEntidad.ZONA, id, mapOf("nombre" to z.zona.nombre)))
    }
}

/**
 * Alta o cambio de nombre, plazas y zona. Mover de zona la pone al final de la de destino.
 * Con una cuenta abierta se permite: el repositorio actualiza el nombre guardado en ella.
 */
class GuardarMesa @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String?, nombre: String, plazas: Int?, zonaId: String): Mesa = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val antes = id?.let { sala.mesaO(it).mesa }
        val zona = sala.zona(zonaId)
        val otras = sala.mesas.filter { it.activa && it.mesa.id != id }.map { it.mesa.nombre }
        val errores = erroresMesa(nombre, plazas, zona, otras)
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val orden = if (antes != null && antes.zonaId == zonaId) antes.orden else sala.siguienteOrdenMesa(zonaId)
        val m = Mesa(antes?.id ?: ids.nuevo(), zonaId, nombre.trim(), plazas!!, orden)
        when {
            antes == null -> {
                gestion.insertarMesa(m)
                auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_CREADA, TipoEntidad.MESA, m.id, mapOf("nombre" to m.nombre, "despues" to describir(m, zona))))
            }
            antes != m -> {
                gestion.actualizarMesa(m)
                auditoria.registrar(
                    nuevoEvento(
                        ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_CAMBIADA, TipoEntidad.MESA, m.id,
                        mapOf("nombre" to m.nombre, "antes" to describir(antes, sala.zona(antes.zonaId)), "despues" to describir(m, zona)),
                    ),
                )
            }
        }
        m
    }
}

/** Todas o ninguna: si un nombre choca, no se crea ninguna. Van al final de la zona, en el orden de la serie. */
class CrearSerieMesas @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(prefijo: String, desde: Int?, hasta: Int?, plazas: Int?, zonaId: String): List<Mesa> = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val zona = sala.zona(zonaId)
        val errores = erroresSerie(prefijo, desde, hasta, plazas, zona, sala.mesasActivas.map { it.nombre })
        if (errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(errores)
        val primero = sala.siguienteOrdenMesa(zonaId)
        nombresSerie(prefijo, desde!!, hasta!!).mapIndexed { i, n ->
            Mesa(ids.nuevo(), zonaId, n, plazas!!, primero + i).also { m ->
                gestion.insertarMesa(m)
                auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_CREADA, TipoEntidad.MESA, m.id, mapOf("nombre" to m.nombre, "despues" to describir(m, zona))))
            }
        }
    }
}

/** Sube ([delta] = -1) o baja (+1) dentro de su zona; en el borde no escribe ni audita. */
class OrdenarMesa @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String, delta: Int) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val m = sala.mesaO(id).mesa
        val lista = sala.mesasActivasDe(m.zonaId)
        val cambios = reordenar(lista, { it.id }, { it.orden }, id, delta)
        if (cambios.isEmpty()) return@ejecutar
        lista.filter { it.id in cambios }.forEach { gestion.actualizarMesa(it.copy(orden = cambios.getValue(it.id))) }
        val posicion = lista.indexOfFirst { it.id == id } + delta + 1
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_MOVIDA, TipoEntidad.MESA, id, mapOf("nombre" to m.nombre, "despues" to "posición $posicion")),
        )
    }
}

/** Bloqueada con una cuenta abierta (con o sin precuenta). [comprobar] avisa antes de pedir confirmación. */
class BajaMesa @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val cuentas: OrderRepository,
) {
    private suspend fun exigir(m: Mesa) {
        bloqueoBajaMesa(cuentas.abiertaDeMesa(m.id) != null)?.let { throw it.enUso(m.nombre) }
    }

    suspend fun comprobar(id: String) {
        exigirEncargado(sesion, QUE)
        exigir(gestion.sala().mesaO(id).mesa)
    }

    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val m = gestion.sala().mesaO(id)
        if (!m.activa) return@ejecutar
        exigir(m.mesa)
        gestion.activarMesa(id, false)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_BAJA, TipoEntidad.MESA, id, mapOf("nombre" to m.mesa.nombre)))
    }
}

/** Primero la zona (tiene que estar activa) y luego el nombre. Vuelve al final de su zona. */
class RecuperarMesa @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionSalaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String) = tx.ejecutar {
        exigirEncargado(sesion, QUE)
        val sala = gestion.sala()
        val m = sala.mesaO(id)
        if (m.activa) return@ejecutar
        bloqueoRecuperarMesa(sala.zona(m.mesa.zonaId))?.let { throw it.enUso(m.mesa.nombre, "recuperar") }
        if (sala.mesasActivas.any { normalizar(it.nombre) == normalizar(m.mesa.nombre) }) throw nombreRepetidoAlRecuperar(m.mesa.nombre)
        gestion.actualizarMesa(m.mesa.copy(orden = sala.siguienteOrdenMesa(m.mesa.zonaId)))
        gestion.activarMesa(id, true)
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.MESA_RECUPERADA, TipoEntidad.MESA, id, mapOf("nombre" to m.mesa.nombre)))
    }
}
