package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.AbrirCuentaBarra
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.cuenta.AnularCuenta
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.EnviarDesdeComandera
import es.laterraza.tpv.application.cuenta.Invitar
import es.laterraza.tpv.application.cuenta.MarcarServida
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.application.gestion.MarcarAgotado
import es.laterraza.tpv.application.gestion.QuitarAgotado
import es.laterraza.tpv.application.pantalla.CartaActual
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import javax.inject.Inject

/** Lo que necesitan las rutas de Sala y Cuenta (entregas 2 y 3). Las reglas siguen en los casos de uso. */
class CasosComanda @Inject constructor(
    val catalogo: CatalogRepository,
    val cuentas: OrderRepository,
    val abrirMesa: AbrirCuentaMesa,
    val enviar: EnviarDesdeComandera,
    val carta: CartaActual,
    val abrirBarra: AbrirCuentaBarra,
    val marchar: MarcharPase,
    val precuenta: PedirPrecuenta,
    val servir: MarcarServida,
    val anularLinea: AnularLinea,
    val invitar: Invitar,
    val anularCuenta: AnularCuenta,
    val marcarAgotado: MarcarAgotado,
    val quitarAgotado: QuitarAgotado,
    /** Los tickets de hoy, solo para consultar desde el móvil. */
    val tickets: es.laterraza.tpv.application.ticket.TicketsComandera,
) {
    /** El nombre del plato para el registro de agotados; si ya no está en la carta, 404. */
    suspend fun nombrePlato(id: String): String =
        carta.ahora().completa.productos.firstOrNull { it.id == id }?.nombre ?: throw ErrorCuenta.NoEncontrado("ese plato")
}
