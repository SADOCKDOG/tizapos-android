package es.laterraza.tpv.data.seed

import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.CargaCarta
import es.laterraza.tpv.domain.carta.CartaNoValida
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.NotaRapida
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.precioEnEuros
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Lee el fichero de carta y sala (`carta-sala.json`, versión 1) y lo
 * comprueba entero. Lanza [CartaNoValida] con todos los errores, sean de
 * escritura (un precio mal puesto, un campo que no existe) o de la carta (una
 * familia que no está).
 *
 * El formato está pensado para escribirlo a mano: las mesas van dentro de su
 * zona y los productos dentro de su familia, el orden es el del fichero, los
 * precios van en euros («8,50») y los formatos no llevan identificador. La
 * familia puede dar el puesto y el pase a todos sus productos.
 */
fun leerFicheroCarta(texto: String): CargaCarta {
    val fichero = try {
        JSON.decodeFromString<FicheroJson>(texto)
    } catch (e: SerializationException) {
        throw CartaNoValida(listOf("El fichero no se puede leer: ${e.message}"))
    } catch (e: IllegalArgumentException) {
        throw CartaNoValida(listOf("El fichero no se puede leer: ${e.message}"))
    }
    if (fichero.version != VERSION) {
        throw CartaNoValida(listOf("Versión de fichero ${fichero.version} desconocida: esta aplicación lee la $VERSION"))
    }

    val errores = mutableListOf<String>()
    val productos = fichero.familias.flatMap { fam ->
        fam.productos.mapIndexedNotNull { i, p -> p.aDominio(fam, orden = i + 1, errores) }
    }
    val carga = CargaCarta(
        zonas = fichero.zonas.mapIndexed { i, z -> Zona(z.id, z.nombre, tieneMesas = !z.barra, orden = i + 1) },
        mesas = fichero.zonas.flatMap { z ->
            z.mesas.mapIndexed { i, m -> Mesa(m.id, z.id, m.nombre, m.plazas, orden = i + 1) }
        },
        puestos = fichero.puestos.map { Puesto(it.id, it.nombre, it.avisaPedidosBarra, esCocina = it.cocina) },
        pases = fichero.pases.mapIndexed { i, p -> Pase(p.id, p.nombre, orden = i + 1, p.marchaAlEnviar) },
        familias = fichero.familias.mapIndexed { i, f -> Familia(f.id, f.nombre, orden = i + 1, enWeb = f.enWeb) },
        productos = productos,
        notas = fichero.notas.mapIndexed { i, n -> NotaRapida("nota-${i + 1}", n.familia, n.texto, orden = i + 1) },
    )
    val todos = errores + carga.errores()
    if (todos.isNotEmpty()) throw CartaNoValida(todos)
    return carga
}

/**
 * Un producto del fichero, o nulo si no se puede construir; en ese caso los
 * motivos van a [errores] y el producto no pasa a la validación de la carta.
 */
private fun ProductoJson.aDominio(familia: FamiliaJson, orden: Int, errores: MutableList<String>): Producto? {
    val quien = "$nombre ($id)"
    val antes = errores.size
    val puesto = puesto ?: familia.puesto
    val pase = pase ?: familia.pase
    if (puesto == null) errores += "$quien: falta el puesto (ni en el producto ni en su familia)"
    if (pase == null) errores += "$quien: falta el pase (ni en el producto ni en su familia)"
    if (formatos.isEmpty()) errores += "$quien: no tiene ningún formato"
    val formatos = formatos.mapIndexedNotNull { i, f ->
        val precio = precioEnEuros(f.precio)
        val coste = f.coste?.let { precioEnEuros(it) }
        if (precio == null) errores += "$quien, ${f.nombre}: precio no válido «${f.precio}»"
        if (f.coste != null && coste == null) errores += "$quien, ${f.nombre}: coste no válido «${f.coste}»"
        if (precio == null) null else Formato("$id-${i + 1}", id, f.nombre, precio, coste, orden = i + 1)
    }
    if (iva < 0) errores += "$quien: el IVA no puede ser negativo"
    if (errores.size > antes) return null
    return Producto(
        id, familia.id, nombre, VatRate(iva), puesto!!, pase!!, formatos,
        alergenos = alergenos.map { Alergeno(it) }.toSet(), orden = orden,
        descripcion = descripcion.trim(), fueraDeCarta = fueraDeCarta, alergenosRevisados = alergenosRevisados,
    )
}

private const val VERSION = 1

/** Estricto: un campo mal escrito («plaza» por «plazas») es un error, no se ignora. */
private val JSON = Json { ignoreUnknownKeys = false }

@Serializable
private data class FicheroJson(
    val version: Int,
    val zonas: List<ZonaJson>,
    val puestos: List<PuestoJson>,
    val pases: List<PaseJson>,
    val familias: List<FamiliaJson>,
    val notas: List<NotaJson> = emptyList(),
)

/** Con `barra`, la zona no tiene mesas: sus cuentas llevan el nombre del cliente. */
@Serializable
private data class ZonaJson(
    val id: String,
    val nombre: String,
    val barra: Boolean = false,
    val mesas: List<MesaJson> = emptyList(),
)

@Serializable
private data class MesaJson(val id: String, val nombre: String, val plazas: Int = 4)

@Serializable
private data class PuestoJson(val id: String, val nombre: String, val avisaPedidosBarra: Boolean = true, val cocina: Boolean = false)

@Serializable
private data class PaseJson(val id: String, val nombre: String, val marchaAlEnviar: Boolean = true)

@Serializable
private data class FamiliaJson(
    val id: String,
    val nombre: String,
    val puesto: String? = null,
    val pase: String? = null,
    val productos: List<ProductoJson> = emptyList(),
    val enWeb: Boolean = true,
)

@Serializable
private data class ProductoJson(
    val id: String,
    val nombre: String,
    val iva: Int = 10,
    val puesto: String? = null,
    val pase: String? = null,
    val alergenos: List<String> = emptyList(),
    val formatos: List<FormatoJson> = emptyList(),
    val descripcion: String = "",
    val fueraDeCarta: Boolean = false,
    val alergenosRevisados: Boolean = false,
)

@Serializable
private data class FormatoJson(val nombre: String, val precio: String, val coste: String? = null)

@Serializable
private data class NotaJson(val texto: String, val familia: String? = null)
