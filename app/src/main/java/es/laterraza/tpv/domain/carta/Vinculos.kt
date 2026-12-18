package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.sala.Pase

/**
 * Por qué no se puede dar de baja (o recuperar) algo: lo que cuelga de ello y
 * qué hacer antes. Reglas puras; los casos de uso las aplican en la transacción.
 * Un elemento activo nunca puede colgar de otro de baja.
 */
data class Bloqueo(val vinculos: List<String>, val queHacer: String)

fun Bloqueo.enUso(que: String, accion: String = "dar de baja") = ErrorCuenta.EnUso(que, vinculos, queHacer, accion)

private fun lineas(n: Int) = if (n == 1) "1 línea" else "$n líneas"

private fun consejoCobrar(cuentas: Int) =
    if (cuentas == 1) "Cóbrala o anula esas líneas antes." else "Cóbralas o anula esas líneas antes."

/** [abiertas]: cuentas ABIERTA o PRECUENTA. [donde]: «la mesa I1», «la barra «Paco»». */
fun bloqueoBajaPlato(platoId: String, abiertas: List<Cuenta>, donde: (Cuenta) -> String): Bloqueo? {
    val afectadas = abiertas.mapNotNull { c ->
        c.lineasVivas.count { it.productoId == platoId }.takeIf { it > 0 }?.let { c to it }
    }
    if (afectadas.isEmpty()) return null
    return Bloqueo(afectadas.map { (c, n) -> "está en la cuenta abierta de ${donde(c)} (${lineas(n)})" }, consejoCobrar(afectadas.size))
}

/** [quitados]: id → nombre de los formatos que el plato deja de tener al guardar. */
fun bloqueoQuitarFormatos(quitados: Map<String, String>, abiertas: List<Cuenta>, donde: (Cuenta) -> String): Bloqueo? {
    val vinculos = mutableListOf<String>()
    val cuentas = mutableSetOf<String>()
    quitados.forEach { (id, nombre) ->
        abiertas.forEach { c ->
            val n = c.lineasVivas.count { it.formatoId == id }
            if (n > 0) {
                vinculos += "el formato «$nombre» está en la cuenta abierta de ${donde(c)} (${lineas(n)})"
                cuentas += c.id
            }
        }
    }
    return if (vinculos.isEmpty()) null else Bloqueo(vinculos, consejoCobrar(cuentas.size))
}

fun bloqueoBajaFamilia(platosActivos: List<Producto>): Bloqueo? {
    if (platosActivos.isEmpty()) return null
    val nombres = platosActivos.joinToString(", ") { it.nombre }
    return if (platosActivos.size == 1) Bloqueo(listOf("tiene 1 producto activo: $nombres"), "Da de baja ese producto antes.")
    else Bloqueo(listOf("tiene ${platosActivos.size} productos activos: $nombres"), "Da de baja esos productos antes.")
}

/**
 * [platosActivos]: los platos activos que se quieren comprobar; se mira cada formato que
 * traigan. [Formato] no sabe si está activo: qué formatos entran lo decide quien monta la lista.
 */
fun bloqueoBajaNombreFormato(id: String, platosActivos: List<Producto>): Bloqueo? {
    val usan = platosActivos.filter { p -> p.formatos.any { it.nombreId == id } }
    if (usan.isEmpty()) return null
    val nombres = usan.joinToString(", ") { it.nombre }
    val vinculo = if (usan.size == 1) "lo usa 1 producto activo: $nombres" else "lo usan ${usan.size} productos activos: $nombres"
    return Bloqueo(listOf(vinculo), "Quítalo de esos productos o elige otro formato antes.")
}

/**
 * [platosActivos]: los platos activos de la carta. [quedanActivos]: cuántos pases activos hay,
 * contando este. Lo PENDIENTE o EN_ESPERA de ese pase aún tiene que salir con él.
 */
fun bloqueoBajaPase(
    id: String,
    platosActivos: List<Producto>,
    abiertas: List<Cuenta>,
    donde: (Cuenta) -> String,
    quedanActivos: Int,
): Bloqueo? {
    if (quedanActivos <= 1) return Bloqueo(listOf("es el único pase activo"), "Crea o recupera otro pase antes.")
    val vinculos = mutableListOf<String>()
    val usan = platosActivos.filter { it.paseId == id }
    if (usan.isNotEmpty()) {
        val nombres = usan.joinToString(", ") { it.nombre }
        vinculos += if (usan.size == 1) "lo usa 1 producto activo: $nombres" else "lo usan ${usan.size} productos activos: $nombres"
    }
    val porSalir = setOf(EstadoLinea.PENDIENTE, EstadoLinea.EN_ESPERA)
    abiertas.forEach { c ->
        val n = c.lineas.count { it.paseId == id && it.estado in porSalir }
        if (n > 0) vinculos += "tiene ${lineas(n)} sin marchar en la cuenta abierta de ${donde(c)}"
    }
    if (vinculos.isEmpty()) return null
    val queHacer = when {
        usan.isEmpty() -> "Envía y marcha esas líneas, anúlalas o cobra antes."
        vinculos.size == 1 -> "Pon otro pase a esos productos antes."
        else -> "Pon otro pase a esos productos y envía y marcha esas líneas, anúlalas o cobra antes."
    }
    return Bloqueo(vinculos, queHacer)
}

fun bloqueoFamiliaDestino(familia: Familia, activa: Boolean): Bloqueo? =
    if (activa) null else Bloqueo(listOf("la familia «${familia.nombre}» está de baja"), "Recupera la familia o elige otra.")

/** [formatosActivos]: los formatos activos del plato; solo sus maestros cuentan (spec §4.1). */
fun bloqueoRecuperarPlato(
    p: Producto,
    familia: Familia?,
    familiaActiva: Boolean,
    maestros: List<NombreFormato>,
    formatosActivos: List<Formato> = p.formatos,
    pase: Pase? = null,
): Bloqueo? {
    val vinculos = mutableListOf<String>()
    if (familia != null && !familiaActiva) vinculos += "su familia «${familia.nombre}» está de baja"
    formatosActivos.forEach { f ->
        val m = maestros.firstOrNull { it.id == f.nombreId }
        if (m != null && !m.activo) vinculos += "el formato «${m.nombre}» está de baja"
    }
    val paseDeBaja = pase != null && !pase.activo
    if (paseDeBaja) vinculos += "su pase «${pase!!.nombre}» está de baja"
    val queHacer = when {
        !paseDeBaja -> "Recupera antes la familia o el formato."
        vinculos.size == 1 -> "Recupera antes el pase o ponle otro al producto."
        else -> "Recupera antes la familia, el formato o el pase."
    }
    return if (vinculos.isEmpty()) null else Bloqueo(vinculos, queHacer)
}
