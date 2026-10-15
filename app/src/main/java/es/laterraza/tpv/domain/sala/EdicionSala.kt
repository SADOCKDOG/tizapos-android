package es.laterraza.tpv.domain.sala

import es.laterraza.tpv.domain.carta.Bloqueo
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.normalizar

// Reglas de Gestión › Sala. Ver la especificación de 2026-10-15, §3.

const val ZONA_NOMBRE_MAXIMO = 20

/** Lo que cabe en la tarjeta de la mesa. */
const val MESA_NOMBRE_MAXIMO = 8
const val PLAZAS_MAXIMO = 99
const val SERIE_MAXIMO = 50

data class ZonaGestion(val zona: Zona, val activa: Boolean)
data class MesaGestion(val mesa: Mesa, val activa: Boolean)

/** La sala tal como la ve el encargado: también lo dado de baja. */
data class SalaGestion(val zonas: List<ZonaGestion>, val mesas: List<MesaGestion>) {

    val zonasActivas: List<Zona>
        get() = zonas.filter { it.activa }.map { it.zona }.sortedWith(compareBy({ it.orden }, { it.nombre }))

    val mesasActivas: List<Mesa>
        get() = mesas.filter { it.activa }.map { it.mesa }

    fun zona(id: String): ZonaGestion? = zonas.firstOrNull { it.zona.id == id }

    fun mesa(id: String): MesaGestion? = mesas.firstOrNull { it.mesa.id == id }

    fun mesasActivasDe(zonaId: String): List<Mesa> =
        mesasActivas.filter { it.zonaId == zonaId }.sortedWith(compareBy({ it.orden }, { it.nombre }))

    /** Al final de todo, contando lo dado de baja: recuperar no choca con nadie. */
    fun siguienteOrdenZona(): Int = (zonas.maxOfOrNull { it.zona.orden } ?: 0) + 1

    fun siguienteOrdenMesa(zonaId: String): Int =
        (mesas.filter { it.mesa.zonaId == zonaId }.maxOfOrNull { it.mesa.orden } ?: 0) + 1

    companion object {
        val VACIA = SalaGestion(emptyList(), emptyList())
    }
}

private fun errorNombre(nombre: String, maximo: Int, otrasActivas: List<String>, repetido: String): ErrorCampo? {
    val n = nombre.trim()
    val texto = when {
        n.isEmpty() -> "falta el nombre"
        n.length > maximo -> "como mucho $maximo letras"
        otrasActivas.any { normalizar(it) == normalizar(n) } -> repetido
        else -> null
    }
    return texto?.let { ErrorCampo("nombre", it) }
}

private fun errorPlazas(plazas: Int?): ErrorCampo? =
    if (plazas == null || plazas !in 1..PLAZAS_MAXIMO) ErrorCampo("plazas", "de 1 a $PLAZAS_MAXIMO") else null

private fun errorZonaDeMesa(zona: ZonaGestion?): ErrorCampo? = when {
    zona == null -> ErrorCampo("zona", "elige una zona")
    !zona.activa -> ErrorCampo("zona", "la zona «${zona.zona.nombre}» está de baja")
    !zona.zona.tieneMesas -> ErrorCampo("zona", "la barra no tiene mesas")
    else -> null
}

/** [otrasActivas]: nombres de las demás zonas activas. */
fun erroresZona(nombre: String, otrasActivas: List<String>): List<ErrorCampo> =
    listOfNotNull(errorNombre(nombre, ZONA_NOMBRE_MAXIMO, otrasActivas, "ya hay una zona con ese nombre"))

/** [otrasActivas]: nombres de las demás mesas activas de todo el local; el camarero dice «la T4» sin la zona. */
fun erroresMesa(nombre: String, plazas: Int?, zona: ZonaGestion?, otrasActivas: List<String>): List<ErrorCampo> =
    listOfNotNull(
        errorNombre(nombre, MESA_NOMBRE_MAXIMO, otrasActivas, "ya hay una mesa con ese nombre"),
        errorPlazas(plazas),
        errorZonaDeMesa(zona),
    )

/** «T», 1, 3 → T1, T2, T3. */
fun nombresSerie(prefijo: String, desde: Int, hasta: Int): List<String> = (desde..hasta).map { prefijo.trim() + it }

/** [activas]: nombres de todas las mesas activas. Si un nombre choca, no se crea ninguna. */
fun erroresSerie(prefijo: String, desde: Int?, hasta: Int?, plazas: Int?, zona: ZonaGestion?, activas: List<String>): List<ErrorCampo> {
    val errores = mutableListOf<ErrorCampo>()
    val desdeVale = desde != null && desde >= 0
    if (!desdeVale) errores += ErrorCampo("desde", "un número desde 0")
    val errorHasta = when {
        hasta == null || hasta < 0 -> "un número desde 0"
        desdeVale && hasta < desde!! -> "igual o mayor que «desde»"
        // hasta - desde + 1 > SERIE_MAXIMO, reordenado para no desbordar Int.
        desdeVale && hasta - desde!! >= SERIE_MAXIMO -> "como mucho $SERIE_MAXIMO mesas"
        else -> null
    }
    errorHasta?.let { errores += ErrorCampo("hasta", it) }
    if (desdeVale && errorHasta == null) {
        val nombres = nombresSerie(prefijo, desde!!, hasta!!)
        val choques = nombres.filter { n -> activas.any { normalizar(it) == normalizar(n) } }
        when {
            nombres.any { it.length > MESA_NOMBRE_MAXIMO } -> errores += ErrorCampo("prefijo", "los nombres pasan de $MESA_NOMBRE_MAXIMO letras")
            choques.isNotEmpty() -> errores += ErrorCampo("prefijo", "ya existen ${choques.joinToString(", ")}")
        }
    }
    errorPlazas(plazas)?.let { errores += it }
    errorZonaDeMesa(zona)?.let { errores += it }
    return errores
}

/** Barra nunca; una zona, solo sin mesas activas. */
fun bloqueoBajaZona(zona: Zona, mesasActivas: List<Mesa>): Bloqueo? = when {
    !zona.tieneMesas -> Bloqueo(listOf("es la barra: siempre tiene que haber una"), "Puedes cambiarle el nombre o el orden.")
    mesasActivas.isEmpty() -> null
    mesasActivas.size == 1 -> Bloqueo(listOf("tiene 1 mesa activa: ${mesasActivas[0].nombre}"), "Dala de baja o muévela a otra zona antes.")
    else -> Bloqueo(
        listOf("tiene ${mesasActivas.size} mesas activas: ${mesasActivas.joinToString(", ") { it.nombre }}"),
        "Dalas de baja o muévelas a otra zona antes.",
    )
}

/** Abierta es pendiente de cobro, con o sin precuenta. */
fun bloqueoBajaMesa(tieneCuentaAbierta: Boolean): Bloqueo? =
    if (tieneCuentaAbierta) Bloqueo(listOf("tiene una cuenta abierta"), "Cóbrala o anúlala antes.") else null

fun bloqueoRecuperarMesa(zona: ZonaGestion?): Bloqueo? =
    if (zona != null && !zona.activa) {
        Bloqueo(listOf("su zona «${zona.zona.nombre}» está de baja"), "Recupera antes la zona ${zona.zona.nombre}.")
    } else null

/**
 * Mueve [id] [delta] puestos dentro de [lista] (ya ordenada) y renumera de 1 a n.
 * Devuelve el orden nuevo solo de los que cambian; vacío si no se mueve (borde o id desconocido).
 */
fun <T> reordenar(lista: List<T>, idDe: (T) -> String, ordenDe: (T) -> Int, id: String, delta: Int): Map<String, Int> {
    val i = lista.indexOfFirst { idDe(it) == id }
    val j = i + delta
    if (i < 0 || j !in lista.indices || delta == 0) return emptyMap()
    val nueva = lista.toMutableList().apply { add(j, removeAt(i)) }
    return nueva.withIndex().filter { (k, x) -> ordenDe(x) != k + 1 }.associate { (k, x) -> idDe(x) to k + 1 }
}
