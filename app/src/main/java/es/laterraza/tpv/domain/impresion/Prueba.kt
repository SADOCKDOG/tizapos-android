package es.laterraza.tpv.domain.impresion

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Los caracteres que la página PC858 tiene que sacar bien en un ticket en español. */
const val CARACTERES_PRUEBA = "€ ñ Ñ ¿ ¡ á é í ó ú Á É Í Ó Ú ü"

private val FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/**
 * La hoja de «Imprimir de prueba» (§7.3): datos de la impresora, estado, puestos
 * que la usan, fecha, caracteres, estilos y una regla de columnas que tiene que
 * llenar justo una línea del papel.
 */
fun maquetaPrueba(impresora: Impresora, estado: EstadoImpresora, puestos: List<String>, ts: Long, zona: ZoneId): Documento {
    val n = impresora.columnas
    return Documento(buildList {
        add(Bloque.Texto("PRUEBA DE IMPRESIÓN", Estilo(negrita = true, dobleAlto = true, centrado = true)))
        add(Bloque.Raya)
        add(Bloque.Texto(fila("Impresora", cortar(impresora.nombre, n - 10), n)))
        add(Bloque.Texto(fila("IP", "${impresora.host}:${impresora.puerto}", n)))
        add(Bloque.Texto(fila("Columnas", n.toString(), n)))
        add(Bloque.Texto(fila("Estado", estado.texto, n)))
        add(Bloque.Texto("Puestos que la usan:"))
        if (puestos.isEmpty()) add(Bloque.Texto("  Ninguno"))
        puestos.forEach { add(Bloque.Texto("  " + cortar(it, n - 2))) }
        add(Bloque.Texto(fila("Fecha", FECHA.format(Instant.ofEpochMilli(ts).atZone(zona)), n)))
        add(Bloque.Raya)
        add(Bloque.Texto(CARACTERES_PRUEBA))
        add(Bloque.Texto("Negrita", Estilo(negrita = true)))
        add(Bloque.Texto("Doble alto", Estilo(dobleAlto = true)))
        add(Bloque.Texto("Doble ancho", Estilo(dobleAncho = true)))
        add(Bloque.Texto((1..n).map { if (it % 10 == 0) '0' + (it / 10) % 10 else ' ' }.joinToString("")))
        add(Bloque.Texto((1..n).map { '0' + it % 10 }.joinToString("")))
        add(Bloque.Salto)
        add(Bloque.Corte)
    })
}
