package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.personal.SesionTablet
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.erroresFranja
import es.laterraza.tpv.domain.carta.horaMinuto
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import java.time.LocalTime
import javax.inject.Inject

private fun Franja.resumen(): String =
    "nombre=$nombre; dias=${mascara()}; de ${horaMinuto(inicioMin)} a ${horaMinuto(finMin)}; cocina=$conCocina"

/** Guarda los datos de una franja (no sus no disponibles). Sin [Franja.id], es nueva. */
class GuardarFranja @Inject constructor(
    private val tx: Transaccion,
    private val calendario: CalendarioRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(f: Franja): Franja = tx.ejecutar {
        exigirEncargado(sesion, "cambiar el calendario")
        val cal = calendario.calendario()
        val antes = f.id.takeIf { it.isNotEmpty() }?.let { cal.franja(it) ?: throw ErrorCuenta.NoEncontrado("la franja $it") }
        val nueva = if (antes != null) {
            // Fuera de servicio solo cambia de nombre: siempre sin días ni cocina.
            if (antes.fueraDeServicio) antes.copy(nombre = f.nombre.trim()) else f.copy(nombre = f.nombre.trim(), fueraDeServicio = false)
        } else {
            f.copy(id = ids.nuevo(), nombre = f.nombre.trim(), fueraDeServicio = false, noDisponibles = emptySet(), orden = (cal.normales.maxOfOrNull { it.orden } ?: 0) + 1)
        }
        erroresFranja(nueva).takeIf { it.isNotEmpty() }?.let { throw ErrorCuenta.DatosNoValidos(it) }
        cal.choques(nueva).takeIf { it.isNotEmpty() }?.let { throw ErrorCuenta.FranjasSePisan(it) }
        calendario.guardarFranja(nueva)
        val datos = buildMap {
            antes?.let { put("antes", it.resumen()) }
            put("despues", nueva.resumen())
        }
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.FRANJA_GUARDADA, TipoEntidad.FRANJA, nueva.id, datos))
        nueva
    }
}

/**
 * Cambia los no disponibles de una franja por diferencias: lee la franja dentro de la transacción,
 * así dos cambios seguidos no se pisan. Lo que se añade tiene que ser un plato activo de la carta.
 */
class CambiarNoDisponibles @Inject constructor(
    private val tx: Transaccion,
    private val calendario: CalendarioRepository,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(franjaId: String, anadir: Set<String>, quitar: Set<String>): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar el calendario")
        val antes = calendario.calendario().franja(franjaId)?.noDisponibles ?: throw ErrorCuenta.NoEncontrado("la franja $franjaId")
        val activos = gestion.carta().platos.filter { it.activo }.map { it.producto.id }.toSet()
        if (!activos.containsAll(anadir)) {
            throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("noDisponibles", "Hay productos que no existen o están dados de baja")))
        }
        val nuevos = (antes + anadir) - quitar
        if (antes == nuevos) return@ejecutar
        (nuevos - antes).forEach { calendario.cambiarNoDisponible(franjaId, it, true) }
        (antes - nuevos).forEach { calendario.cambiarNoDisponible(franjaId, it, false) }
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.NO_DISPONIBLES_CAMBIADOS, TipoEntidad.FRANJA, franjaId,
                mapOf("antes" to antes.sorted().joinToString(","), "despues" to nuevos.sorted().joinToString(","))),
        )
    }
}

/** «Los camareros pueden marcar agotado». */
class CambiarPermisoAgotado @Inject constructor(
    private val tx: Transaccion,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(permitido: Boolean): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los permisos")
        val antes = ajustes.valor(Ajuste.CAMAREROS_MARCAN_AGOTADO)
        val despues = if (permitido) "1" else "0"
        if (antes == despues) return@ejecutar
        ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, despues)
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, Ajuste.CAMAREROS_MARCAN_AGOTADO,
                mapOf("antes" to antes.orEmpty(), "despues" to despues)),
        )
    }
}

/** «Cerrar Gestión tras … sin uso»: se guarda y vale ya para la sesión abierta. */
class CambiarCierreGestion @Inject constructor(
    private val tx: Transaccion,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(minutos: Int): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los permisos")
        if (minutos !in SesionEncargado.MINUTOS_POSIBLES) {
            throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("cierre", "Elige 2, 5, 10, 15 o 30 minutos")))
        }
        val antes = SesionEncargado.minutosDe(ajustes.valor(Ajuste.CIERRE_GESTION_MIN))
        if (antes == minutos) return@ejecutar
        ajustes.guardar(Ajuste.CIERRE_GESTION_MIN, minutos.toString())
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, Ajuste.CIERRE_GESTION_MIN,
                mapOf("antes" to antes.toString(), "despues" to minutos.toString())),
        )
        sesion.fijarMinutos(minutos)
    }
}

/**
 * Gestión › Permisos: «Los camareros pueden cobrar», «Los camareros pueden abrir el cajón sin cobrar» (sin
 * valor guardado, los dos encendidos) y «Cerrar la sesión de la tablet tras». Solo el encargado; cada cambio
 * queda en el Registro y vale ya: los interruptores se leen en cada permiso y los minutos, en la sesión abierta.
 */
class CambiarAjustesPermisos @Inject constructor(
    private val tx: Transaccion,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val tablet: SesionTablet,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend fun camarerosCobran(si: Boolean) = interruptor(Ajuste.CAMAREROS_COBRAN, si)

    suspend fun camarerosAbrenCajon(si: Boolean) = interruptor(Ajuste.CAMAREROS_ABREN_CAJON, si)

    suspend fun minutosSesionTablet(m: Int): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los permisos")
        if (m !in SesionEncargado.MINUTOS_POSIBLES) {
            throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("sesionTablet", "Elige 2, 5, 10, 15 o 30 minutos")))
        }
        val antes = SesionTablet.minutosDe(ajustes.valor(Ajuste.MINUTOS_SESION_TABLET))
        if (antes == m) return@ejecutar
        ajustes.guardar(Ajuste.MINUTOS_SESION_TABLET, m.toString())
        registrar(Ajuste.MINUTOS_SESION_TABLET, antes.toString(), m.toString())
        tablet.fijarMinutos(m)
    }

    private suspend fun interruptor(clave: String, si: Boolean): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar los permisos")
        // Sin valor guardado el interruptor está encendido: el «antes» del Registro es el que valía.
        val antes = ajustes.valor(clave) ?: SI
        val despues = if (si) SI else NO
        if (antes == despues) return@ejecutar
        ajustes.guardar(clave, despues)
        registrar(clave, antes, despues)
    }

    private suspend fun registrar(clave: String, antes: String, despues: String) {
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, clave,
                mapOf("antes" to antes, "despues" to despues)),
        )
    }

    private companion object {
        const val SI = "1"
        const val NO = "0"
    }
}

/** Fondo fijo de la caja y hora de inicio de la jornada: los fija el encargado y quedan en el Registro. */
class CambiarAjustesCaja @Inject constructor(
    private val tx: Transaccion,
    private val ajustes: AjustesRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend fun fondoFijo(c: Cents): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar el fondo de la caja")
        if (c.value < 0) throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("fondo", "El fondo no puede ser negativo")))
        guardar(Ajuste.FONDO_FIJO_CENTS, ajustes.valor(Ajuste.FONDO_FIJO_CENTS).orEmpty(), c.value.toString())
    }

    suspend fun inicioJornada(h: LocalTime): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar el inicio de la jornada")
        val nuevo = h.withSecond(0).withNano(0).toString()
        guardar(Ajuste.INICIO_JORNADA, leerHora(ajustes.valor(Ajuste.INICIO_JORNADA)).toString(), nuevo)
    }

    private suspend fun guardar(clave: String, antes: String, despues: String) {
        if (antes == despues) return
        ajustes.guardar(clave, despues)
        auditoria.registrar(
            nuevoEvento(ids, reloj.ahora(), sesion.actor(), TipoEvento.AJUSTE_CAMBIADO, TipoEntidad.AJUSTE, clave,
                mapOf("antes" to antes, "despues" to despues)),
        )
    }
}
