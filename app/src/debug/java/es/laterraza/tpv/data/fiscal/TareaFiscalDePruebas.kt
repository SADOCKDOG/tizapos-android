package es.laterraza.tpv.data.fiscal

import es.laterraza.tpv.application.fiscal.TareaFiscal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Los [envios] a la AEAT de la app de pruebas y, a la vez, la puesta a punto: en cuanto se factura, llama a [preparar]
 * en segundo plano. Compilar los esquemas de la AEAT tarda unos segundos y, sin esto, los pagaba el primer cobro.
 */
class TareaFiscalDePruebas(
    private val factura: StateFlow<Boolean>,
    private val preparar: () -> Unit,
    private val envios: TareaFiscal,
    private val hilo: CoroutineDispatcher = Dispatchers.Default,
) : TareaFiscal {

    override suspend fun atender(alFallar: (Exception) -> Unit): Unit = coroutineScope {
        launch {
            factura.first { it }
            try {
                withContext(hilo) { preparar() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Si no sale ahora, lo volverá a intentar la primera factura.
                alFallar(e)
            }
        }
        envios.atender(alFallar)
    }
}
