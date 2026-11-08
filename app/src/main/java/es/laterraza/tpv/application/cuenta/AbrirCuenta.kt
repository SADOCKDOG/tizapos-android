package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.TipoCuenta
import kotlinx.coroutines.flow.first
import javax.inject.Inject

class AbrirCuentaMesa @Inject constructor(
    private val tx: Transaccion,
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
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
        Cuenta.deMesa(ids.nuevo(), mesa, comensales, reloj.ahora(), por ?: quien.actor()).also { cuentas.insertar(it) }
    }
}

class AbrirCuentaBarra @Inject constructor(
    private val catalogo: CatalogRepository,
    private val cuentas: OrderRepository,
    private val reloj: Clock,
    private val ids: IdGenerator,
    private val quien: QuienOpera,
) {
    /**
     * [id] lo manda el móvil y lo repite al reintentar tras un fallo de red. Como viene de fuera, se valida
     * (acaba siendo clave primaria) y solo se devuelve una cuenta ya existente si es una barra todavía viva:
     * cualquier otra cuenta con ese id se rechaza. Si dos peticiones con el mismo id coinciden, la que pierde
     * el alta relee la cuenta de la ganadora en vez de fallar.
     */
    suspend operator fun invoke(nombre: String, por: Actor? = null, id: String? = null): Cuenta {
        if (id != null) {
            if (!ID_VALIDO.matches(id)) throw ErrorCuenta.DatosNoValidos(listOf(ErrorCampo("id", "El identificador no es válido")))
            cuentas.cuenta(id)?.let { return reutilizable(it) }
        }
        val zona = catalogo.zonaBarra() ?: throw ErrorCuenta.NoEncontrado("la zona de barra")
        val nueva = Cuenta.deBarra(id ?: ids.nuevo(), zona.id, nombre, reloj.ahora(), por ?: quien.actor())
        try {
            cuentas.insertar(nueva)
        } catch (e: ErrorCuenta.IdRepetido) {
            if (id == null) throw e
            return reutilizable(cuentas.cuenta(id) ?: throw e)
        }
        return nueva
    }

    private fun reutilizable(c: Cuenta): Cuenta {
        if (c.tipo != TipoCuenta.BARRA || !c.estado.viva) {
            throw ErrorCuenta.TransicionInvalida("Ese identificador ya lo usa otra cuenta")
        }
        return c
    }

    private companion object {
        val ID_VALIDO = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
