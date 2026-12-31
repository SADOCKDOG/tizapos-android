package es.laterraza.tpv.ui.core.inicio

import android.util.Log
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.inicio.BorrarDemo
import es.laterraza.tpv.application.inicio.CargarDemo
import es.laterraza.tpv.application.inicio.PIN_DEMO
import es.laterraza.tpv.application.inicio.SinEstrenar
import es.laterraza.tpv.application.web.AlmacenConfigWeb
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.VistaModeloBase
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import androidx.lifecycle.viewModelScope

class CasosInicio @Inject constructor(
    val sinEstrenar: SinEstrenar,
    val cargarDemo: CargarDemo,
    val borrarDemo: BorrarDemo,
    val ajustes: AjustesRepository,
    val pin: AlmacenPin,
    val web: AlmacenConfigWeb,
)

/** [preguntar] es null hasta saber si la caja está sin estrenar. [empezando]: se ha elegido empezar de cero y aún no ha acabado. */
data class VistaInicio(val preguntar: Boolean? = null, val cargandoEjemplo: Boolean = false, val empezando: Boolean = false, val error: String? = null) {
    /** Ya se ha elegido: no se puede elegir otra cosa. */
    val ocupada: Boolean get() = cargandoEjemplo || empezando
}

/** La demostración, vista desde la banda. */
data class VistaDemo(val borrando: Boolean = false, val error: String? = null)

internal const val EJEMPLO_NO_CARGADO = "No se ha podido cargar el ejemplo. La caja sigue como estaba."
internal const val NO_EMPEZADO = "No se ha podido preparar la caja. Vuelve a intentarlo."
internal const val DEMO_NO_BORRADA = "No se ha podido borrar la demostración."

/** La ventana de inicio de una caja sin estrenar y, en el bar de ejemplo, su banda. */
class InicioViewModel(private val casos: CasosInicio) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaInicio())
    val estado: StateFlow<VistaInicio> = _estado.asStateFlow()

    private val _demo = MutableStateFlow(VistaDemo())
    val demo: StateFlow<VistaDemo> = _demo.asStateFlow()

    /** Es el bar de ejemplo. */
    val esDemo: StateFlow<Boolean> =
        casos.ajustes.observar(Ajuste.DEMO).map { it == "1" }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _pinRepuesto = MutableStateFlow(false)

    /** Al arrancar se le ha puesto al ejemplo el PIN que le faltaba: «¿Quién eres?» tiene que volver a mirar si lo hay. */
    val pinRepuesto: StateFlow<Boolean> = _pinRepuesto.asStateFlow()

    private val _pinDelEjemplo = MutableStateFlow(false)

    /** El PIN del encargado sigue siendo [PIN_DEMO]: si alguien lo cambia, la banda deja de decirlo. */
    val pinDelEjemplo: StateFlow<Boolean> = _pinDelEjemplo.asStateFlow()

    /** Se eligió «Empezar de cero» y aún no se ha entrado: al entrar toca rellenar los datos del bar. */
    private var desdeCero = false

    init {
        lanzar {
            _pinRepuesto.value = casos.cargarDemo.ponerPin()
            _estado.value = VistaInicio(preguntar = sinEstrenar())
            // La banda pudo mirarlo antes de que estuviera.
            mirarPin()
        }
    }

    /** Si no se puede saber, no se pregunta: «¿Quién eres?» es la salida segura, y una caja en uso no se queda parada. */
    private suspend fun sinEstrenar(): Boolean = try {
        casos.sinEstrenar()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("Inicio", "No se ha podido saber si la caja está sin estrenar", e)
        false
    }

    fun mirarPin() = lanzar { _pinDelEjemplo.value = casos.pin.comprueba(PIN_DEMO) }

    /** [alEmpezar], si se ha podido. */
    fun empezarDeCero(alEmpezar: () -> Unit) {
        if (_estado.value.ocupada) return
        _estado.value = VistaInicio(preguntar = true, empezando = true)
        lanzar {
            // Una caja nueva no puede seguir enviando su carta a la web de lo que hubo antes en esta tablet.
            try {
                casos.web.borrar()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Log.e("Inicio", "No se ha podido olvidar la carta en la web", e)
                _estado.value = VistaInicio(preguntar = true, error = NO_EMPEZADO)
                return@lanzar
            }
            desdeCero = true
            _estado.value = VistaInicio(preguntar = false)
            alEmpezar()
        }
    }

    /** Verdadero una sola vez, al entrar tras «Empezar de cero». */
    fun tocanDatosDelBar(): Boolean = desdeCero.also { desdeCero = false }

    /** Carga el bar de ejemplo; [alCargar], con todo ya en la base. */
    fun probarEjemplo(alCargar: () -> Unit) {
        if (_estado.value.ocupada || _estado.value.preguntar != true) return
        _estado.value = VistaInicio(preguntar = true, cargandoEjemplo = true)
        lanzar {
            try {
                casos.cargarDemo()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Inicio", "No se ha podido cargar el ejemplo", e)
                _estado.value = VistaInicio(preguntar = sinEstrenar(), error = EJEMPLO_NO_CARGADO)
                return@lanzar
            }
            _estado.value = VistaInicio(preguntar = false)
            // La banda ya estaba a la vista: el PIN se crea lo último.
            mirarPin()
            alCargar()
        }
    }

    /** Si sale bien, la app se reinicia. */
    fun borrarDemo() {
        if (_demo.value.borrando) return
        _demo.value = VistaDemo(borrando = true)
        lanzar {
            try {
                casos.borrarDemo()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _demo.value = VistaDemo(error = (e as? ErrorCuenta)?.message ?: DEMO_NO_BORRADA)
            }
        }
    }

    fun olvidarErrorDemo() {
        _demo.value = _demo.value.copy(error = null)
    }
}
