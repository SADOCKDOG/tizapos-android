package es.laterraza.tpv.data.tarjeta

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.tarjeta.AlmacenConfigDatafono
import es.laterraza.tpv.application.tarjeta.CardPaymentPort
import es.laterraza.tpv.application.tarjeta.ConfigDatafono
import es.laterraza.tpv.application.tarjeta.FormaTarjeta
import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import es.laterraza.tpv.application.tarjeta.ProveedorDatafono
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** La aplicación de cobro del terminal: la del banco. */
const val APP_COMERCIA = "comercia"

/** Las pantallas de prueba del terminal: contestan como la de verdad y no mueven dinero. */
const val APP_DUMMY = "dummy"

/**
 * El datáfono que dice Gestión › Tarjeta, según está ahora mismo: un cambio vale desde el siguiente cobro, sin
 * reiniciar. Guarda el último conector para no abrir un cliente por cobro.
 */
@Singleton
class DatafonoConfigurado @Inject constructor(
    private val almacen: AlmacenConfigDatafono,
    private val pruebas: ModoPruebasTarjeta,
    private val ajustes: AjustesRepository,
    private val simulador: SimuladorComercia,
) : ProveedorDatafono {

    private data class Conexion(val base: String, val huella: String, val clave: String, val app: String) {
        /** Sin la clave. */
        override fun toString() = "Conexion(app=$app)"
    }

    private val candado = Mutex()
    private var ultimo: Pair<Conexion, CardPaymentPort>? = null

    override suspend fun datafono(): CardPaymentPort? {
        val conexion = conexion(almacen.observar().first()) ?: return null
        return candado.withLock {
            ultimo?.takeIf { it.first == conexion }?.second
                ?: withContext(Dispatchers.IO) {
                    ComerciaRestAdapter(clienteComercia(conexion.huella), conexion.base, conexion.clave, conexion.app)
                }.also { ultimo = conexion to it }
        }
    }

    override fun observarDisponible(): Flow<Boolean> =
        combine(almacen.observar(), ajustes.observar(Ajuste.DEMO)) { c, _ -> c }.map { c ->
            try {
                conexion(c) != null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
        }

    private suspend fun conexion(c: ConfigDatafono): Conexion? = when (c.forma) {
        FormaTarjeta.APARTE -> null
        FormaTarjeta.COMERCIA -> {
            val clave = almacen.clave()
            if (c.direccion == null || c.huella == null || clave == null) {
                null
            } else {
                Conexion("https://${c.direccion}:$PUERTO_COMERCIA", c.huella, clave, if (pruebas()) APP_DUMMY else APP_COMERCIA)
            }
        }
        // Se mira aquí también, no solo al guardar: lo que haya escrito en la tablet no basta para cobrar de mentira.
        FormaTarjeta.SIMULADO -> if (!pruebas()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                val puerto = simulador.arrancar()
                Conexion("https://127.0.0.1:$puerto", simulador.huella, simulador.clave, APP_DUMMY)
            }
        }
    }
}
