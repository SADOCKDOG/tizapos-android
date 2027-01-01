package es.laterraza.tpv.application.web

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.SIN_COSTES
import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Named
import kotlinx.coroutines.flow.first

/** Lo que va a salir en la web, para mirarlo antes de activarla. [familiasOcultas]: las que tienen productos y no se ven. */
data class ResumenCarta(val productos: Int, val sinAlergenos: Int, val familiasOcultas: List<String>, val recortada: Boolean)

class ResumirCartaWeb @Inject constructor(
    private val armar: ArmarCartaPublica,
    @Named(SIN_COSTES) private val catalogo: CatalogRepository,
) {
    /** Contado en la carta pública de ahora mismo, la que se enviaría. */
    suspend operator fun invoke(): ResumenCarta {
        val publica = armar()
        val productos = publica.familias.flatMap { it.productos }
        val carta = catalogo.observarCarta().first()
        val conProductos = carta.productos.map { it.familiaId }.toSet()
        return ResumenCarta(
            productos = productos.size,
            sinAlergenos = productos.count { it.alergenos == null },
            familiasOcultas = carta.familias.filter { !it.enWeb && it.id in conProductos }.sortedBy { it.orden }.map { it.nombre },
            recortada = publica.recortada,
        )
    }
}

/** Lo que necesita Gestión › Carta en la web. */
class CasosCartaWeb @Inject constructor(
    val almacen: AlmacenConfigWeb,
    val activar: ActivarCartaWeb,
    val dejar: DejarDeEnviarCarta,
    val enviarAhora: EnviarCartaAhora,
    val resumir: ResumirCartaWeb,
    val publicador: PublicadorCarta,
    val pruebas: ModoPruebasTarjeta,
    val reloj: Clock,
    val zona: ZoneId,
)
