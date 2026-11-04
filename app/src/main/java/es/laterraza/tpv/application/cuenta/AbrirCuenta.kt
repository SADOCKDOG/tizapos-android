package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import kotlinx.coroutines.flow.first
import javax.inject.Inject

class AbrirCuentaMesa @Inject constructor(
    private val tx: Transaccion,
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    /**
     * Abre la cuenta de una mesa libre. La comprobación de que está libre y el
     * alta van en la misma transacción: dos camareros que abren la misma mesa a
     * la vez no pueden crear dos cuentas. [por] es el camarero de la comandera
     * (null = la tablet).
     */
    suspend operator fun invoke(mesaId: String, comensales: Int?, por: Actor? = null): Cuenta = tx.ejecutar {
        val mesa = catalogo.mesa(mesaId) ?: throw ErrorCuenta.NoEncontrado("la mesa $mesaId")
        if (catalogo.observarSala().first().mesas.none { it.id == mesaId }) {
            throw ErrorCuenta.TransicionInvalida("Esta mesa ya no está en la sala.")
        }
        if (cuentas.abiertaDeMesa(mesaId) != null) throw ErrorCuenta.MesaOcupada(mesa.nombre)
        Cuenta.deMesa(ids.nuevo(), mesa, comensales, reloj.ahora(), por ?: actor).also { cuentas.insertar(it) }
    }
}

class AbrirCuentaBarra @Inject constructor(
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val actor: Actor,
) {
    /**
     * [id] lo manda el móvil y lo repite al reintentar tras un fallo de red: si esa cuenta ya existe se
     * devuelve tal cual, en vez de abrir otra barra con el mismo nombre.
     */
    suspend operator fun invoke(nombre: String, por: Actor? = null, id: String? = null): Cuenta {
        if (id != null) cuentas.cuenta(id)?.let { return it }
        val zona = catalogo.zonaBarra() ?: throw ErrorCuenta.NoEncontrado("la zona de barra")
        return Cuenta.deBarra(id ?: ids.nuevo(), zona.id, nombre, reloj.ahora(), por ?: actor).also { cuentas.insertar(it) }
    }
}
