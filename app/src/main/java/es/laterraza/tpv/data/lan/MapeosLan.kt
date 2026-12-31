package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.cuenta.LineaBorrador
import es.laterraza.tpv.application.pantalla.CartaVigente
import es.laterraza.tpv.domain.carta.Alergeno
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.FAMILIA_FUERA_DE_CARTA
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.NotaRapida
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.cuenta.EstadoLinea
import es.laterraza.tpv.domain.cuenta.Gastado
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.cuenta.TipoCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Zona

// Coste, anulación, venta y nombres de familia y formato maestro no viajan: el móvil no los enseña.

fun LineaCuenta.aDto() = LineaDto(
    id, productoId, formatoId, nombre, nombreFormato, cantidad, precioUnitario.value, iva.percent, nota, paseId, puestoId,
    creadaTs, creadaPor.empleadoId, creadaPor.dispositivoId, estado.name, esInvitacion, motivoInvitacion, enviadaTs, marchadaTs, familiaId,
)

fun LineaDto.aDominio() = LineaCuenta(
    id = id, productoId = productoId, formatoId = formatoId, nombre = nombre, nombreFormato = nombreFormato,
    cantidad = cantidad, precioUnitario = Cents(precioCents), costeUnitario = null, iva = VatRate(iva), nota = nota,
    paseId = paseId, puestoId = puestoId, creadaTs = creadaTs, creadaPor = Actor(empleadoId, dispositivoId),
    estado = EstadoLinea.valueOf(estado), esInvitacion = esInvitacion, motivoInvitacion = motivoInvitacion,
    enviadaTs = enviadaTs, marchadaTs = marchadaTs, familiaId = familiaId,
)

fun Cuenta.aDto() = CuentaDto(
    id, tipo.name, mesaId, zonaId, nombre, comensales, estado.name, version, abiertaTs,
    abiertaPor.empleadoId, abiertaPor.dispositivoId, primerEnvioTs, precuentaTs, mesaNombre, lineas.map { it.aDto() },
)

fun CuentaDto.aDominio() = Cuenta(
    id = id, tipo = TipoCuenta.valueOf(tipo), mesaId = mesaId, zonaId = zonaId, nombre = nombre, comensales = comensales,
    estado = EstadoCuenta.valueOf(estado), version = version, abiertaTs = abiertaTs, abiertaPor = Actor(empleadoId, dispositivoId),
    primerEnvioTs = primerEnvioTs, precuentaTs = precuentaTs, mesaNombre = mesaNombre, lineas = lineas.map { it.aDominio() },
)

fun Pase.aDto() = PaseDto(id, nombre, orden, marchaAlEnviar, avisoMinutos)

fun PaseDto.aDominio() = Pase(id, nombre, orden, marchaAlEnviar, activo = true, avisoMinutos = avisoMinutos)

fun MotivoAnulacion.aDto() = MotivoDto(id, texto, gastado.name, exigeNota, orden)

/** Un `gastado` que esta versión no conoce se lee como SEGUN_ESTADO, el más prudente, en vez de fallar. */
fun MotivoDto.aDominio() = MotivoAnulacion(
    id, texto, Gastado.entries.firstOrNull { it.name == gastado } ?: Gastado.SEGUN_ESTADO, exigeNota, orden,
)

fun PlanoSala.aDto(abiertas: List<Cuenta>, pases: Map<String, Pase>, motivos: List<MotivoAnulacion> = emptyList()) = SalaDto(
    zonas.map { ZonaDto(it.id, it.nombre, it.tieneMesas, it.orden) },
    mesas.map { MesaDto(it.id, it.zonaId, it.nombre, it.plazas, it.orden) },
    abiertas.map { it.aDto() },
    pases.values.map { it.aDto() },
    motivos.map { it.aDto() },
)

fun SalaDto.plano() = PlanoSala(
    zonas.map { Zona(it.id, it.nombre, it.tieneMesas, it.orden) },
    mesas.map { Mesa(it.id, it.zonaId, it.nombre, it.plazas, it.orden) },
)

fun SalaDto.cuentas(): List<Cuenta> = abiertas.map { it.aDominio() }

fun SalaDto.motivosAnulacion(): List<MotivoAnulacion> = motivos.map { it.aDominio() }

fun SalaDto.pasesPorId(): Map<String, Pase> = pases.associate { it.id to it.aDominio() }

private fun Producto.aDto() = ProductoDto(
    id, familiaId, nombre, iva.percent, puestoId, paseId,
    formatos.map { FormatoDto(it.id, it.nombre, it.precio.value, it.orden, it.nombreId) },
    alergenos.map { it.codigo }, orden,
)

private fun ProductoDto.aDominio() = Producto(
    id, familiaId, nombre, VatRate(iva), puestoId, paseId,
    formatos.map { Formato(it.id, id, it.nombre, Cents(it.precioCents), coste = null, orden = it.orden, nombreId = it.nombreId) },
    alergenos.map { Alergeno(it) }.toSet(), orden,
)

/**
 * El móvil solo recibe una familia por producto: lo que se ofrece hoy viaja en [FAMILIA_FUERA_DE_CARTA], para que salga
 * ahí y no en la suya. Para no perder sus notas rápidas, la calculada lleva copia de las de esas familias (si son
 * varias, juntas). La línea la crea la caja con la familia de verdad, así que las ventas no cambian.
 */
fun CartaVigente.aDto(): CartaVigenteDto {
    val ofrecidos = carta.productosDe(FAMILIA_FUERA_DE_CARTA.id).map { it.id }.toSet()
    val calculada = carta.familias.filter { it.id == FAMILIA_FUERA_DE_CARTA.id }
    val susFamilias = completa.productos.filter { it.id in ofrecidos }.map { it.familiaId }.toSet()
    val susNotas = completa.notas.filter { it.familiaId in susFamilias }.distinctBy { it.texto }
        .map { it.copy(id = "${FAMILIA_FUERA_DE_CARTA.id}-${it.id}", familiaId = FAMILIA_FUERA_DE_CARTA.id) }
    return CartaVigenteDto(
        (calculada + completa.familias).map { FamiliaDto(it.id, it.nombre, it.orden) },
        completa.productos.map { p -> (if (p.id in ofrecidos) p.copy(familiaId = FAMILIA_FUERA_DE_CARTA.id) else p).aDto() },
        (completa.notas + susNotas).map { NotaDto(it.id, it.familiaId, it.texto, it.orden) },
        carta.productos.map { it.id },
        agotados.toList(),
        cabecera,
    )
}

/** El orden de los conjuntos no es estable: se ordena para que igual contenido dé igual ETag y no parezca un cambio. */
fun CartaVigente.aDtoEstable() = aDto().let { it.copy(agotados = it.agotados.sorted(), visibles = it.visibles.sorted()) }

/** En el móvil no se marcan agotados (entrega 2): `puedeMarcarAgotado` es falso. */
fun CartaVigenteDto.aDominio(): CartaVigente {
    val completa = Carta(
        familias.map { Familia(it.id, it.nombre, it.orden) },
        productos.map { it.aDominio() },
        notas.map { NotaRapida(it.id, it.familiaId, it.texto, it.orden) },
    )
    val visibles = completa.productos.filter { it.id in this.visibles }
    val carta = completa.copy(productos = visibles, familias = completa.familias.filter { f -> visibles.any { it.familiaId == f.id } })
    return CartaVigente(carta, completa, agotados.toSet(), cabecera, puedeMarcarAgotado = false)
}

fun LineaBorradorDto.aDominio() = LineaBorrador(id, productoId, formatoId, cantidad, nota)
