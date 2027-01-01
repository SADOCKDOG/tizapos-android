package es.laterraza.tpv.application.gestion

import es.laterraza.tpv.application.AuditLog
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.GestionCartaRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OfertasRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.application.inventario.eventoEscandalloCambiado
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.ResultadoBorrador
import es.laterraza.tpv.domain.carta.aProducto
import es.laterraza.tpv.domain.carta.erroresFamilia
import es.laterraza.tpv.domain.carta.hayQueRevisarAlergenos
import es.laterraza.tpv.domain.carta.bloqueoBajaFamilia
import es.laterraza.tpv.domain.carta.bloqueoBajaPlato
import es.laterraza.tpv.domain.carta.bloqueoFamiliaDestino
import es.laterraza.tpv.domain.carta.bloqueoQuitarFormatos
import es.laterraza.tpv.domain.carta.bloqueoRecuperarPlato
import es.laterraza.tpv.domain.carta.enUso
import es.laterraza.tpv.domain.carta.normalizar
import es.laterraza.tpv.domain.carta.resumen
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.erroresEscandallo
import javax.inject.Inject

// La carta la cambia solo el encargado (especificación, §2 y §3.4). Cada caso
// comprueba la sesión, guarda y audita en la misma transacción.

/** «la mesa I1», «la barra «Paco»» o «la barra», para los textos de bloqueo. */
internal suspend fun dondeEstan(abiertas: List<Cuenta>, catalogo: CatalogRepository): (Cuenta) -> String {
    val nombres = abiertas.associate { c ->
        c.id to (c.mesaId?.let { catalogo.mesa(it)?.nombre }?.let { "la mesa $it" }
            ?: c.nombre?.let { "la barra «$it»" }
            ?: "la barra")
    }
    return { c -> nombres.getValue(c.id) }
}

const val FALTA_REFERENCIA = "Falta la referencia a inventario"
const val REFERENCIA_NO_SE_QUITA = "No se puede dejar sin referencia a inventario"

/**
 * Guarda el producto con la referencia a inventario de cada formato, todo en la misma transacción. Un formato nuevo
 * (sin id, o con uno que no es del producto) exige referencia, salvo en un producto fuera de carta, que se puede completar
 * después, y que la exige en todos al dejar de serlo; en uno guardado, `null` o la misma que tiene no se
 * toca ni se valida, y una referencia puesta no se puede vaciar.
 */
class GuardarPlato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val cuentas: OrderRepository,
    private val catalogo: CatalogRepository,
    private val escandallos: EscandallosRepository,
    private val stock: StockRepository,
    private val ofertas: OfertasRepository,
) {
    suspend operator fun invoke(b: BorradorPlato): Producto = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        val carta = gestion.carta()
        val antes = b.id?.let { id -> carta.platos.firstOrNull { it.producto.id == id }?.producto }
        // Un id que no está en la carta no es un alta: el alta legítima llega con id = null.
        if (b.id != null && antes == null) throw ErrorCuenta.NoEncontrado("el producto ${b.id}")
        val orden = antes?.orden
            ?: ((carta.platos.filter { it.producto.familiaId == b.familiaId }.maxOfOrNull { it.producto.orden } ?: 0) + 1)
        // Un formato con el id de otro plato no se reasigna; y un id no puede repetirse en el formulario.
        val ajenos = carta.platos.filter { it.producto.id != b.id }.flatMap { p -> p.producto.formatos.map { it.id } }.toSet()
        val vistos = mutableSetOf<String>()
        val malos = b.formatos.mapIndexedNotNull { i, f ->
            val id = f.id
            when {
                id == null -> null
                id in ajenos -> ErrorCampo("formato.$i", "el formato $id es de otro producto")
                !vistos.add(id) -> ErrorCampo("formato.$i", "el formato $id está repetido")
                else -> null
            }
        }
        if (malos.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(malos)
        // Solo los pases activos; el suyo de baja se conserva para poder editar un plato de baja.
        val pases = carta.pases.filter { it.activo || it.id == antes?.paseId }.map { it.id }.toSet()
        carta.pases.firstOrNull { it.id == b.paseId && it.id !in pases }?.let {
            throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("pase", "el pase «${it.nombre}» está de baja")))
        }
        val r = b.copy(
            descripcion = b.descripcion ?: antes?.descripcion,
            fueraDeCarta = b.fueraDeCarta ?: antes?.fueraDeCarta,
            alergenosRevisados = if (antes != null && b.hayQueRevisarAlergenos(BorradorPlato.desde(antes))) false
            else b.alergenosRevisados ?: antes?.alergenosRevisados,
        ).aProducto(
            ids::nuevo, orden,
            carta.familias.map { it.familia.id }.toSet(),
            carta.puestos.map { it.id }.toSet(),
            pases,
            carta.nombresFormato,
        )
        // Las referencias se comprueban aunque el borrador no se lea o rompa las reglas: todos los errores salen juntos.
        val referencias = revisarReferencias(b, antes)
        val p = when (r) {
            is ResultadoBorrador.Valido -> {
                if (referencias.errores.isNotEmpty()) throw ErrorCuenta.DatosNoValidos(referencias.errores)
                r.producto
            }
            is ResultadoBorrador.NoValido -> throw ErrorCuenta.DatosNoValidos(r.errores + referencias.errores)
        }
        // Sin cambios no se guarda ni se audita; salvo si tenía todos los formatos de baja: guardar los reactiva.
        val reactiva = carta.platos.firstOrNull { it.producto.id == p.id }?.formatosDeBaja == true
        // Los mismos formatos, no solo los mismos datos: uno quitado y vuelto a añadir igual es otro formato.
        val mismosFormatos = antes?.formatos.orEmpty().sortedBy { it.orden }.map { it.id } == p.formatos.map { it.id }
        val productoIgual = antes != null && !reactiva && mismosFormatos && antes.resumen() == p.resumen()
        if (productoIgual && referencias.cambios.isEmpty()) return@ejecutar antes
        if (!productoIgual) {
            // Los vínculos se comprueban antes de escribir, dentro de la misma transacción.
            val familia = carta.familias.firstOrNull { it.familia.id == p.familiaId }
            val cambiaDeFamilia = antes == null || antes.familiaId != p.familiaId
            val platoActivo = b.id?.let { id -> carta.platos.firstOrNull { it.producto.id == id }?.activo } ?: true
            if (familia != null && cambiaDeFamilia && platoActivo) {
                bloqueoFamiliaDestino(familia.familia, familia.activa)?.let { throw it.enUso(p.nombre, "guardar") }
            }
            val quitados = antes?.formatos.orEmpty().filter { f -> p.formatos.none { it.id == f.id } }.associate { it.id to it.nombre }
            if (quitados.isNotEmpty()) {
                val abiertas = cuentas.abiertas()
                bloqueoQuitarFormatos(quitados, abiertas, dondeEstan(abiertas, catalogo))?.let { throw it.enUso(p.nombre, "guardar") }
            }
            gestion.guardarPlato(p)
            // Quitados y vueltos a añadir: en el resumen, que no lleva los ids, parecerían los mismos.
            val rehechos = p.formatos.map { it.nombre }.filter { it in quitados.values }
            val avisos = (r as ResultadoBorrador.Valido).avisos
            val datos = buildMap {
                antes?.let { put("antes", it.resumen()) }
                put("despues", p.resumen())
                if (reactiva) put("formatosReactivados", "1")
                if (rehechos.isNotEmpty()) put("formatosNuevos", rehechos.joinToString(", "))
                if (avisos.isNotEmpty()) {
                    put("aviso", avisos.joinToString("; ") { a ->
                        val i = a.campo.split('.')[1].toInt()
                        "coste>precio formato ${p.formatos[i].nombre}"
                    })
                }
            }
            val tipo = if (antes == null) TipoEvento.PRODUCTO_CREADO else TipoEvento.PRODUCTO_CAMBIADO
            auditoria.registrar(nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.PRODUCTO, p.id, datos))
            if (!p.fueraDeCarta) retirarOfertaDentro(ofertas, auditoria, reloj, ids, sesion, p.id, p.nombre)
        }
        // Las referencias van después del producto: las líneas apuntan al formato, que ya tiene que existir.
        for (c in referencias.cambios) {
            val formatoId = p.formatos[c.indice].id
            escandallos.guardar(formatoId, c.despues)
            auditoria.registrar(eventoEscandalloCambiado(ids, reloj.ahora(), sesion.actor(), formatoId, p.id, c.antes, c.despues))
        }
        antes.takeIf { productoIgual } ?: p
    }

    /** Lo que hay que escribir en la referencia de un formato, por su posición en el borrador. */
    private class CambioReferencia(val indice: Int, val antes: List<LineaEscandallo>, val despues: List<LineaEscandallo>)

    private class Referencias(val errores: List<ErrorCampo>, val cambios: List<CambioReferencia>)

    /** Aplica las reglas de la referencia de cada formato del borrador; ver [GuardarPlato]. */
    private suspend fun revisarReferencias(b: BorradorPlato, antes: Producto?): Referencias {
        val productos = stock.todos().associateBy { it.id }
        val fueraDeCarta = b.fueraDeCarta ?: antes?.fueraDeCarta ?: false
        val errores = mutableListOf<ErrorCampo>()
        val cambios = mutableListOf<CambioReferencia>()
        b.formatos.forEachIndexed { i, f ->
            val campo = "formato.$i.referencia"
            val guardado = f.id?.let { id -> antes?.formatos?.firstOrNull { it.id == id } }
            val lineas = f.referencia
            if (guardado == null) {
                // Un formato retirado que vuelve con su id conserva sus líneas antiguas: son el «antes».
                val previas = f.id?.let { escandallos.escandallo(it) }.orEmpty()
                if (lineas.isNullOrEmpty()) {
                    if (!fueraDeCarta || previas.isNotEmpty()) errores += ErrorCampo(campo, FALTA_REFERENCIA)
                } else if (validar(campo, lineas, productos, errores)) {
                    cambios += CambioReferencia(i, previas, lineas)
                }
                return@forEachIndexed
            }
            val puesta = escandallos.escandallo(guardado.id)
            when {
                // La excepción era por ser fuera de carta. Los antiguos que nunca lo fueron siguen sin ella.
                puesta.isEmpty() && lineas.isNullOrEmpty() && antes?.fueraDeCarta == true && !fueraDeCarta ->
                    errores += ErrorCampo(campo, FALTA_REFERENCIA)
                lineas == null || lineas == puesta -> Unit
                lineas.isEmpty() -> if (puesta.isNotEmpty()) errores += ErrorCampo(campo, REFERENCIA_NO_SE_QUITA)
                else -> if (validar(campo, lineas, productos, errores)) cambios += CambioReferencia(i, puesta, lineas)
            }
        }
        return Referencias(errores, cambios)
    }

    /** Añade a [errores] los de [erroresEscandallo], unidos con un espacio; dice si [lineas] es válida. */
    private fun validar(
        campo: String, lineas: List<LineaEscandallo>, productos: Map<String, ProductoStock>,
        errores: MutableList<ErrorCampo>,
    ): Boolean {
        val malos = erroresEscandallo(lineas, productos)
        if (malos.isNotEmpty()) errores += ErrorCampo(campo, malos.joinToString(" ") { it.mensaje })
        return malos.isEmpty()
    }
}

class DarDeBajaPlato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val cuentas: OrderRepository,
    private val catalogo: CatalogRepository,
    private val ofertas: OfertasRepository,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        val plato = gestion.carta().platos.firstOrNull { it.producto.id == id } ?: throw ErrorCuenta.NoEncontrado("el producto $id")
        if (plato.activo) {
            val abiertas = cuentas.abiertas()
            bloqueoBajaPlato(id, abiertas, dondeEstan(abiertas, catalogo))?.let { throw it.enUso(plato.producto.nombre) }
        }
        activarPlatoDentro(gestion, auditoria, reloj, ids, sesion, id, false)
        retirarOfertaDentro(ofertas, auditoria, reloj, ids, sesion, id, plato.producto.nombre)
    }
}

class RecuperarPlato @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        val carta = gestion.carta()
        val plato = carta.platos.firstOrNull { it.producto.id == id } ?: throw ErrorCuenta.NoEncontrado("el producto $id")
        if (!plato.activo) {
            val fam = carta.familias.firstOrNull { it.familia.id == plato.producto.familiaId }
            // Si el plato no tiene ningún formato activo, la carta lo trae con los de baja: no cuentan.
            val activos = if (plato.formatosDeBaja) emptyList() else plato.producto.formatos
            bloqueoRecuperarPlato(
                plato.producto, fam?.familia, fam?.activa ?: true, carta.nombresFormato, activos,
                pase = carta.pases.firstOrNull { it.id == plato.producto.paseId },
            )
                ?.let { throw it.enUso(plato.producto.nombre, "recuperar") }
        }
        activarPlatoDentro(gestion, auditoria, reloj, ids, sesion, id, true)
    }
}

/** Cuerpo de la baja y la recuperación; el llamador ya está en la transacción y ha comprobado la sesión. */
private suspend fun activarPlatoDentro(
    gestion: GestionCartaRepository, auditoria: AuditLog, reloj: Clock, ids: IdGenerator,
    sesion: SesionEncargado, id: String, activo: Boolean,
) {
    val plato = gestion.carta().platos.firstOrNull { it.producto.id == id } ?: throw ErrorCuenta.NoEncontrado("el producto $id")
    if (plato.activo == activo) return
    gestion.activarPlato(id, activo)
    val tipo = if (activo) TipoEvento.PRODUCTO_RECUPERADO else TipoEvento.PRODUCTO_BAJA
    auditoria.registrar(
        nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.PRODUCTO, id,
            mapOf("antes" to "activo=${plato.activo}", "despues" to "activo=$activo", "nombre" to plato.producto.nombre)),
    )
}

/** Guarda la familia. En `orden` y `enWeb`, `null` es «no se ha tocado». */
class GuardarFamilia @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String?, nombre: String, orden: Int? = null, enWeb: Boolean? = null): Familia = tx.ejecutar {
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
            enWeb = enWeb ?: antes?.enWeb ?: true,
        )
        if (antes == f) return@ejecutar f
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
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        val carta = gestion.carta()
        val fam = carta.familias.firstOrNull { it.familia.id == id } ?: throw ErrorCuenta.NoEncontrado("la familia $id")
        if (fam.activa) {
            val activos = carta.platos.filter { it.activo && it.producto.familiaId == id }.map { it.producto }
            bloqueoBajaFamilia(activos)?.let { throw it.enUso(fam.familia.nombre) }
        }
        activarFamiliaDentro(gestion, auditoria, reloj, ids, sesion, id, false)
    }
}

class RecuperarFamilia @Inject constructor(
    private val tx: Transaccion,
    private val gestion: GestionCartaRepository,
    private val sesion: SesionEncargado,
    private val auditoria: AuditLog,
    private val reloj: Clock,
    private val ids: IdGenerator,
) {
    suspend operator fun invoke(id: String): Unit = tx.ejecutar {
        exigirEncargado(sesion, "cambiar la carta")
        val carta = gestion.carta()
        val fam = carta.familias.firstOrNull { it.familia.id == id } ?: throw ErrorCuenta.NoEncontrado("la familia $id")
        if (!fam.activa) {
            // La misma comparación que GuardarFamilia (erroresFamilia): normalizar contra las otras activas.
            val otras = carta.familias.filter { it.activa && it.familia.id != id }.map { it.familia.nombre }
            if (otras.any { normalizar(it) == normalizar(fam.familia.nombre) }) throw nombreRepetidoAlRecuperar(fam.familia.nombre)
        }
        activarFamiliaDentro(gestion, auditoria, reloj, ids, sesion, id, true)
    }
}

/** Cuerpo de la baja y la recuperación; el llamador ya está en la transacción y ha comprobado la sesión. */
private suspend fun activarFamiliaDentro(
    gestion: GestionCartaRepository, auditoria: AuditLog, reloj: Clock, ids: IdGenerator,
    sesion: SesionEncargado, id: String, activa: Boolean,
) {
    val f = gestion.carta().familias.firstOrNull { it.familia.id == id } ?: throw ErrorCuenta.NoEncontrado("la familia $id")
    if (f.activa == activa) return
    gestion.activarFamilia(id, activa)
    val tipo = if (activa) TipoEvento.FAMILIA_RECUPERADA else TipoEvento.FAMILIA_BAJA
    auditoria.registrar(
        nuevoEvento(ids, reloj.ahora(), sesion.actor(), tipo, TipoEntidad.FAMILIA, id,
            mapOf("antes" to "activa=${f.activa}", "despues" to "activa=$activa", "nombre" to f.familia.nombre)),
    )
}
