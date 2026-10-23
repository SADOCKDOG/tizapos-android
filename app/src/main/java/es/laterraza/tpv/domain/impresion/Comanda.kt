package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.cuenta.TipoComanda
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Una línea de la comanda tal como sale en el papel. */
data class LineaPapel(
    val pase: String,
    val ordenPase: Int,
    val nombre: String,
    val formato: String,
    val cantidad: Int,
    val nota: String? = null,
    val marchadaTs: Long? = null,
)

/** Lo que hace falta para imprimir una comanda, ya leído de la base. */
data class DatosComanda(
    val tipo: TipoComanda,
    val puesto: String,
    val numero: Int,
    val ts: Long,
    val mesa: String? = null,
    val etiqueta: String? = null,
    val comensales: Int? = null,
    val camarero: String? = null,
    val lineas: List<LineaPapel>,
)

private val GRANDE = Estilo(negrita = true, dobleAlto = true, dobleAncho = true)
private val ALTO = Estilo(dobleAlto = true)
private val HORA = DateTimeFormatter.ofPattern("HH:mm")

/**
 * La comanda de un puesto (§6.2): la mesa y el pase grandes, las líneas a doble alto.
 * Nunca corta un texto: lo parte en varias líneas. Por el [respaldo], empieza diciendo
 * para qué puesto es (§6.4).
 */
fun maquetaComanda(d: DatosComanda, columnas: Int, zona: ZoneId, respaldo: Boolean = false): Documento {
    val n = columnas
    val bloques = mutableListOf<Bloque>()
    fun grande(texto: String) = partir(texto, n / 2).forEach { bloques += Bloque.Texto(it, GRANDE) }
    fun normal(texto: String) { bloques += Bloque.Texto(texto, Estilo.NORMAL) }

    if (respaldo) grande("RESPALDO · PARA ${d.puesto.uppercase()}")
    when (d.tipo) {
        TipoComanda.ANULACION -> grande("ANULACIÓN · NO PREPARAR")
        TipoComanda.MARCHA -> grande("MARCHA")
        TipoComanda.COMANDA -> Unit
    }
    grande(
        when {
            d.mesa != null -> "Mesa ${d.mesa}"
            d.etiqueta != null -> "Barra · ${d.etiqueta}"
            else -> "Barra"
        },
    )
    normal(fila(d.puesto, "Nº ${d.numero}", n))
    normal(HORA.format(Instant.ofEpochMilli(d.ts).atZone(zona)))
    d.comensales?.let { normal(fila("Comensales", it.toString(), n)) }
    d.camarero?.let { normal(fila("Camarero", cortar(it, n - 10), n)) }
    bloques += Bloque.Raya

    for ((pase, lineas) in d.lineas.groupBy { it.ordenPase to it.pase }.entries.sortedBy { it.key.first }) {
        val enEspera = d.tipo == TipoComanda.COMANDA && lineas.any { it.marchadaTs == null || it.marchadaTs > d.ts }
        grande(if (enEspera) "${pase.second} · EN ESPERA" else pase.second)
        for ((clave, grupo) in lineas.groupBy { Triple(it.nombre, it.formato, it.nota) }) {
            val (nombre, formato, nota) = clave
            val cantidad = grupo.sumOf { it.cantidad }
            val texto = "$cantidad x $nombre" + if (formato.isNotEmpty() && formato != nombre) " ($formato)" else ""
            partirSangrado(texto, n, 4).forEach { bloques += Bloque.Texto(it, ALTO) }
            nota?.let { partirSangrado("· $it", n - 2, 2).forEach { l -> normal("  $l") } }
        }
    }
    bloques += Bloque.Raya
    bloques += Bloque.Salto
    bloques += Bloque.Corte
    return Documento(bloques)
}
