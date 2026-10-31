package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.cuenta.EnviarDesdeComandera
import es.laterraza.tpv.application.pantalla.CartaActual
import javax.inject.Inject

/** Lo que necesitan las rutas de Sala y Cuenta (entrega 2). Las reglas siguen en los casos de uso. */
class CasosComanda @Inject constructor(
    val catalogo: CatalogRepository,
    val cuentas: OrderRepository,
    val abrirMesa: AbrirCuentaMesa,
    val enviar: EnviarDesdeComandera,
    val carta: CartaActual,
)
