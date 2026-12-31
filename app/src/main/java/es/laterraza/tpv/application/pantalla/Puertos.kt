package es.laterraza.tpv.application.pantalla

import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Disponibilidad
import es.laterraza.tpv.domain.carta.FAMILIA_FUERA_DE_CARTA
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.carta.disponibilidad
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * La carta tal y como la ve el camarero ahora: [carta] solo con lo que se puede pedir en
 * la franja en curso (los agotados sí salen, tachados; lo de fuera de carta, solo si se ofrece) y [completa] para buscar el plato
 * de una línea ya pedida.
 */
data class CartaVigente(
    val carta: Carta,
    val completa: Carta,
    val agotados: Set<String>,
    val cabecera: String,
    val puedeMarcarAgotado: Boolean,
    /** Los de fuera de carta que se ofrecen hoy, aunque la franja no deje pedirlos. No viaja al móvil: allí, vacío. */
    val ofrecidos: Set<String> = emptySet(),
) {
    companion object {
        val VACIA = CartaVigente(Carta.VACIA, Carta.VACIA, emptySet(), "", false)
    }
}

/** Motivos de anulación y pases: no cambian durante el servicio. */
data class Referencia(val motivos: List<MotivoAnulacion>, val pases: Map<String, Pase>)

/**
 * Solo sale lo que se puede pedir, y el agotado, tachado. Lo que se ofrece hoy fuera de carta va en
 * [FAMILIA_FUERA_DE_CARTA] y no en la suya; en [CartaVigente.completa] conserva la suya, con sus notas rápidas.
 */
fun cartaVigente(carta: Carta, franja: Franja, puestos: Map<String, Puesto>, agotados: Set<String>, ofrecidos: Set<String>, puedeMarcar: Boolean): CartaVigente {
    val visibles: List<Producto> = carta.productos.filter { p ->
        disponibilidad(p, activo = true, franja, puestos, agotados = emptySet(), ofrecidos) == Disponibilidad.Disponible
    }.map { p -> if (p.fueraDeCarta) p.copy(familiaId = FAMILIA_FUERA_DE_CARTA.id) else p }
    return CartaVigente(
        carta = carta.copy(
            productos = visibles,
            // Una familia sin platos que servir no sale en la rejilla.
            familias = (listOf(FAMILIA_FUERA_DE_CARTA) + carta.familias).filter { f -> visibles.any { it.familiaId == f.id } },
        ),
        completa = carta,
        agotados = agotados,
        cabecera = franja.cabecera(),
        puedeMarcarAgotado = puedeMarcar,
        ofrecidos = ofrecidos,
    )
}

/** Lo que la Sala necesita, venga de la base (tablet) o del Core (comandera). */
interface PuertoSala {
    fun observarSala(): Flow<PlanoSala>
    fun observarAbiertas(): Flow<List<Cuenta>>
    fun observarPases(): Flow<Map<String, Pase>>
    suspend fun abrirMesa(mesaId: String, comensales: Int?): Cuenta
    suspend fun abrirBarra(nombre: String): Cuenta
}

/**
 * Lo que la Cuenta necesita. Cada orden recibe la cuenta que la pantalla tiene delante
 * (con su versión) y devuelve la cuenta resultante.
 */
interface PuertoCuenta {
    fun observarCuenta(id: String): Flow<Cuenta?>
    fun observarSala(): Flow<PlanoSala>
    fun observarCarta(): Flow<CartaVigente>

    /** Líneas que el Core ha rechazado al enviar, con el motivo. En la tablet, siempre vacío. */
    fun observarRechazos(): Flow<Map<String, String>>

    /** La conexión con la caja. En la tablet, siempre [EstadoConexion.CONECTADO]. */
    val conexion: StateFlow<EstadoConexion>

    /** Avisos para el camarero que nacen del puerto (una mesa cobrada con un borrador sin enviar). En la tablet, ninguno. */
    val avisos: Flow<String>

    /** Verdadero si quien tiene la sesión es encargado: anular e invitar no piden PIN. En la tablet, falso. */
    fun autorizaSinPin(): Boolean
    suspend fun referencia(): Referencia
    suspend fun anadir(c: Cuenta, productoId: String, formatoId: String, cantidad: Int): Cuenta
    suspend fun anotar(c: Cuenta, lineaId: String, nota: String?): Cuenta
    suspend fun cambiarCantidad(c: Cuenta, lineaId: String, cantidad: Int): Cuenta

    /** Quita una línea sin enviar del borrador. En la tablet no existe: se anula. */
    suspend fun quitar(c: Cuenta, lineaId: String): Cuenta
    suspend fun enviar(c: Cuenta): Cuenta
    suspend fun marchar(c: Cuenta, paseId: String): Cuenta
    suspend fun servir(c: Cuenta, lineaId: String): Cuenta
    suspend fun precuenta(c: Cuenta): Cuenta
    suspend fun anularLinea(c: Cuenta, lineaId: String, motivoId: String, nota: String?, pin: String?): Cuenta
    suspend fun invitar(c: Cuenta, lineaId: String, motivo: String, pin: String?): Cuenta
    suspend fun anularCuenta(c: Cuenta, motivoId: String, nota: String?, pin: String?): Cuenta
    suspend fun marcarAgotado(p: Producto)
    suspend fun quitarAgotado(p: Producto)
}
