package es.laterraza.tpv.application.cuenta

import es.laterraza.tpv.application.IdGenerator
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.domain.cuenta.Cambio
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import javax.inject.Inject

/**
 * El patrón de todas las operaciones sobre una cuenta: leer, comprobar que
 * nadie la ha cambiado desde que la pantalla la leyó, aplicar el cambio del
 * dominio y guardar la cuenta y sus comandas. Todo en una transacción.
 *
 * El bloque [cambio] corre dentro de la transacción, así que lo que escriba
 * (un evento de auditoría, por ejemplo) se deshace con lo demás si algo falla.
 *
 * Con un cobro con tarjeta pendiente en la cuenta no se cambia nada ([ExigirSinCobroTarjeta]).
 */
class EditorCuenta @Inject constructor(
    private val tx: Transaccion,
    private val cuentas: OrderRepository,
    private val trabajos: PrintJobRepository,
    private val ids: IdGenerator,
    private val sinCobroTarjeta: ExigirSinCobroTarjeta,
) {
    suspend fun editar(cuentaId: String, versionEsperada: Long, cambio: suspend (Cuenta) -> Cambio): Cuenta =
        tx.ejecutar {
            sinCobroTarjeta(cuentaId)
            val actual = cuentas.cuenta(cuentaId) ?: throw ErrorCuenta.NoEncontrado("la cuenta $cuentaId")
            actual.exigirVersion(versionEsperada)
            val resultado = cambio(actual)
            // Primero la cuenta y sus líneas: las comandas apuntan a ellas.
            cuentas.actualizar(resultado.cuenta, versionEsperada)
            if (resultado.comandas.isNotEmpty()) {
                cuentas.insertarComandas(resultado.comandas)
                // Cada comanda sale por la cola (§5.1); si no se puede guardar el trabajo, no se envía nada.
                trabajos.insertar(resultado.comandas.map { TrabajoImpresion.deComanda(it, ids.nuevo()) })
            }
            resultado.cuenta
        }
}
