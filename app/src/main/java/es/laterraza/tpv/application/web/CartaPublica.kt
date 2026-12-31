package es.laterraza.tpv.application.web

import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.OfertasRepository
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.Disponibilidad
import es.laterraza.tpv.domain.carta.FAMILIA_FUERA_DE_CARTA
import es.laterraza.tpv.domain.carta.MotivoNoDisponible
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.disponibilidad
import es.laterraza.tpv.domain.carta.nombre
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Lo único que sale del bar hacia la web. La lista de campos es cerrada: ni costes, ni existencias, ni personas, ni ids.
 * [generada] es la hora de la caja, en milisegundos.
 */
@Serializable
data class CartaPublica(
    val version: Int = 1,
    val generada: Long,
    val bar: EstadoBar,
    val familias: List<FamiliaPublica>,
) {
    /**
     * El único sitio que la escribe. No vale el `JSON_LAN` de la red local: su `explicitNulls = false` quitaría
     * `alergenos` cuando es `null`, y la web tiene que distinguir «sin revisar».
     */
    fun aJson(): String = JSON_CARTA.encodeToString(serializer(), this)
}

/** Escribe también `version`, que lleva valor por defecto, y los `null`. */
private val JSON_CARTA = Json {
    encodeDefaults = true
    explicitNulls = true
}

@Serializable
enum class EstadoBar { ABIERTO, SIN_COCINA, CERRADO }

@Serializable
data class FamiliaPublica(val nombre: String, val fueraDeCarta: Boolean, val productos: List<ProductoPublico>)

@Serializable
data class ProductoPublico(
    val nombre: String,
    val descripcion: String,
    val formatos: List<FormatoPublico>,
    /** `null` si nadie los ha revisado; una lista vacía dice que no tiene ninguno. */
    val alergenos: List<String>?,
    val estado: EstadoProducto,
)

@Serializable
enum class EstadoProducto { DISPONIBLE, AGOTADO, SIN_COCINA, NO_AHORA }

@Serializable
data class FormatoPublico(val nombre: String, val centimos: Long)

/**
 * La carta de este momento para la web. Mira [disponibilidad] y no la carta del camarero, que esconde lo que ahora no se
 * puede pedir: aquí lo agotado y lo de cocina con la cocina cerrada salen, con su motivo.
 */
class ArmarCartaPublica @Inject constructor(
    private val catalogo: CatalogRepository,
    private val calendario: CalendarioRepository,
    private val agotados: AgotadosRepository,
    private val ofertas: OfertasRepository,
    private val reloj: Clock,
    private val zona: ZoneId,
) {
    suspend operator fun invoke(): CartaPublica {
        val ahora = reloj.ahora()
        val carta = catalogo.observarCarta().first()
        val franja = calendario.calendario().enCurso(ahora, zona)
        val puestos = catalogo.puestos()
        val sinQuedar = agotados.observarVigentes(ahora).first().filter { it.vigente(ahora) }.map { it.productoId }.toSet()
        val ofrecidos = ofertas.observarVigentes(ahora).first().filter { it.vigente(ahora) }.map { it.productoId }.toSet()

        fun publicar(productos: List<Producto>): List<ProductoPublico> =
            productos.sortedWith(compareBy({ it.orden }, { it.nombre })).mapNotNull { p ->
                estadoPublico(disponibilidad(p, activo = true, franja, puestos, sinQuedar, ofrecidos))?.let { p.aPublico(it) }
            }

        val visibles = carta.familias.filter { it.enWeb }.sortedBy { it.orden }
        val idsVisibles = visibles.map { it.id }.toSet()
        val (fueraDeCarta, normales) = carta.productos.filter { it.familiaId in idsVisibles }.partition { it.fueraDeCarta }
        val familias = listOf(FamiliaPublica(FAMILIA_FUERA_DE_CARTA.nombre, true, publicar(fueraDeCarta))) +
            visibles.map { f -> FamiliaPublica(f.nombre, false, publicar(normales.filter { it.familiaId == f.id })) }
        return CartaPublica(
            generada = ahora,
            bar = when {
                franja.fueraDeServicio -> EstadoBar.CERRADO
                !franja.conCocina -> EstadoBar.SIN_COCINA
                else -> EstadoBar.ABIERTO
            },
            familias = familias.filter { it.productos.isNotEmpty() },
        )
    }

    /** `null`: no sale en la web. */
    private fun estadoPublico(d: Disponibilidad): EstadoProducto? = when (d) {
        Disponibilidad.Disponible -> EstadoProducto.DISPONIBLE
        is Disponibilidad.NoDisponible -> when (d.motivo) {
            MotivoNoDisponible.DADO_DE_BAJA, MotivoNoDisponible.NO_OFRECIDO_HOY -> null
            MotivoNoDisponible.SIN_COCINA -> EstadoProducto.SIN_COCINA
            MotivoNoDisponible.NO_DISPONIBLE_EN_FRANJA -> EstadoProducto.NO_AHORA
            MotivoNoDisponible.AGOTADO -> EstadoProducto.AGOTADO
        }
    }

    private fun Producto.aPublico(estado: EstadoProducto) = ProductoPublico(
        nombre = nombre,
        descripcion = descripcion,
        formatos = formatos.sortedBy { it.orden }.map { FormatoPublico(it.nombre, it.precio.value) },
        alergenos = if (alergenosRevisados) alergenos.sortedBy { Alergeno.TODOS.indexOf(it) }.map { it.nombre } else null,
        estado = estado,
    )
}
