package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.ResultadoBorrador
import es.laterraza.tpv.domain.carta.aProducto
import es.laterraza.tpv.domain.carta.erroresFamilia
import es.laterraza.tpv.domain.carta.resumen
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject

// La carta la cambia solo el encargado (especificación, §2 y §3.4). Cada caso
// comprueba la sesión, guarda y audita en la misma transacción.

class GuardarPlato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(b: BorradorPlato): Producto = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        val carta = gestion.carta()
        val antes = b.id?.let { id -> carta.platos.firstOrNull { it.producto.id == id }?.producto }
        // Un id que no está en la carta no es un alta: el alta legítima llega con id = null.
        if (b.id != null && antes == null) throw ErrorCuenta.NoEncontrado("el plato ${b.id}")
        val orden = antes?.orden
            ?: ((carta.platos.filter { it.producto.familiaId == b.familiaId }.maxOfOrNull { it.producto.orden } ?: 0) + 1)
        // Un formato con el id de otro plato no se reasigna; y un id no puede repetirse en el formulario.
        val ajenos = carta.platos.filter { it.producto.id != b.id }.flatMap { p -> p.producto.formatos.map { it.id } }.toSet()
        val vistos = mutableSetOf<String>()
        val malos = b.formatos.mapIndexedNotNull { i, f ->
            val id = f.id
            when {
                id == null -> null
                id in ajenos -> ErrorCampo("formato.$i", "el formato $id es de otro plato")
                !vistos.add(id) -> ErrorCampo("formato.$i", "el formato $id está repetido")
                else -> null
            }
        }
        if (malos.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(malos)
        val r = b.aProducto(
            ids::nuevo, orden,
            carta.familias.map { it.familia.id }.toSet(),
            carta.puestos.map { it.id }.toSet(),
            carta.pases.map { it.id }.toSet(),
            carta.nombresFormato,
        )
        val p = when (r) {
            is ResultadoBorrador.Valido -> r.producto
            is ResultadoBorrador.NoValido -> throw ErrorCuenta.DatosNoValidos(r.errores)
        }
        gestion.guardarPlato(p)
        val datos = buildMap {
            antes?.let { put("antes", it.resumen()) }
            put("despues", p.resumen())
        }
        val tipo = if (antes == null) TipoEvento.PRODUCTO_CREADO else TipoEvento.PRODUCTO_CAMBIADO
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.PRODUCTO, p.id, datos))
        p
    }
}

class DarDeBajaPlato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = activarPlato(tx, gestion, sesion, auditoria, reloj, ids, id, activo = false)
}

class RecuperarPlato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = activarPlato(tx, gestion, sesion, auditoria, reloj, ids, id, activo = true)
}

private suspend fun activarPlato(
    tx: Transaccion, gestion: GestionCartaRepository, sesion: SesionEncargado,
    auditoria: AuditLog, reloj: Clock, ids: IdGenerator, id: String, activo: Boolean,
) = tx.ejecutar {
    exigirEncargado(sesion, "cambiar la carta")
    val plato = gestion.carta().platos.firstOrNull { it.producto.id == id } ?: throw ErrorCuenta.NoEncontrado("el plato $id")
    if (plato.activo == activo) return@ejecutar
    gestion.activarPlato(id, activo)
    val tipo = if (activo) TipoEvento.PRODUCTO_RECUPERADO else TipoEvento.PRODUCTO_BAJA
    auditoria.registrar(
        nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.PRODUCTO, id,
            mapOf("antes" to "activo=${plato.activo}", "despues" to "activo=$activo", "nombre" to plato.producto.nombre)),
    )
}

class GuardarFamilia @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String?, nombre: String, orden: Int? = null): Familia = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        val carta = gestion.carta()
        val otras = carta.familias.filter { it.activa && it.familia.id != id }.map { it.familia.nombre }
        erroresFamilia(nombre, otras).takeIf { it.isNotEmpty() }?.let { throw ErrorCuenta.DatosNoValidos(it) }
        val familias = carta.familias.map { it.familia }
        val antes = id?.let { i -> familias.firstOrNull { it.id == i } }
        val f = Familia(
            id = antes?.id ?: ids.nuevo(),
            nombre = nombre.trim(),
            orden = orden ?: antes?.orden ?: ((familias.maxOfOrNull { it.orden } ?: 0) + 1),
        )
        gestion.guardarFamilia(f)
        val datos = buildMap {
            antes?.let { put("antes", it.resumen()) }
            put("despues", f.resumen())
        }
        val tipo = if (antes == null) TipoEvento.FAMILIA_CREADA else TipoEvento.FAMILIA_CAMBIADA
        auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.FAMILIA, f.id, datos))
        f
    }
}

class DarDeBajaFamilia @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = activarFamilia(tx, gestion, sesion, auditoria, reloj, ids, id, activa = false)
}

class RecuperarFamilia @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = activarFamilia(tx, gestion, sesion, auditoria, reloj, ids, id, activa = true)
}

private suspend fun activarFamilia(
    tx: Transaccion, gestion: GestionCartaRepository, sesion: SesionEncargado,
    auditoria: AuditLog, reloj: Clock, ids: IdGenerator, id: String, activa: Boolean,
) = tx.ejecutar {
    exigirEncargado(sesion, "cambiar la carta")
    val f = gestion.carta().familias.firstOrNull { it.familia.id == id } ?: throw ErrorCuenta.NoEncontrado("la familia $id")
    if (f.activa == activa) return@ejecutar
    gestion.activarFamilia(id, activa)
    val tipo = if (activa) TipoEvento.FAMILIA_RECUPERADA else TipoEvento.FAMILIA_BAJA
    auditoria.registrar(
        nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.FAMILIA, id,
            mapOf("antes" to "activa=${f.activa}", "despues" to "activa=$activa", "nombre" to f.familia.nombre)),
    )
}
