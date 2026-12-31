package es.laterraza.tpv.ui.core.caja

import android.util.Log
import es.laterraza.tpv.application.caja.AbrirTurno
import es.laterraza.tpv.application.caja.CerrarTurno
import es.laterraza.tpv.application.caja.EstadoCaja
import es.laterraza.tpv.application.caja.ObservarCaja
import es.laterraza.tpv.application.caja.PedirInformeX
import es.laterraza.tpv.application.caja.PrepararCierre
import es.laterraza.tpv.application.caja.RegistrarMovimiento
import es.laterraza.tpv.application.copias.AvisoCopia
import es.laterraza.tpv.application.copias.AvisoCopiaTrasCierre
import es.laterraza.tpv.application.cuenta.AnadirNumeroOperacion
import es.laterraza.tpv.application.cuenta.CobroConTarjeta
import es.laterraza.tpv.application.cuenta.CobrosConTarjeta
import es.laterraza.tpv.application.cuenta.CobrosDelTurno
import es.laterraza.tpv.application.tarjeta.CobrosTarjeta
import es.laterraza.tpv.application.tarjeta.PendientesTarjetaDelTurno
import es.laterraza.tpv.application.tarjeta.ResolverCobroTarjeta
import es.laterraza.tpv.domain.caja.Arqueo
import es.laterraza.tpv.domain.caja.ErrorCaja
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.ui.core.VistaModeloBase
import es.laterraza.tpv.ui.core.esDelPin
import androidx.lifecycle.viewModelScope
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn

/** Los casos de la caja que usa la tablet. */
class CasosDeCaja @Inject constructor(
    val observar: ObservarCaja,
    val abrirTurno: AbrirTurno,
    val registrarMovimiento: RegistrarMovimiento,
    val pedirInformeX: PedirInformeX,
    val prepararCierre: PrepararCierre,
    val cerrarTurno: CerrarTurno,
    val cobrosConTarjeta: CobrosConTarjeta,
    val anadirNumeroOperacion: AnadirNumeroOperacion,
    /** Los cobros con tarjeta integrada sin resolver o sin venta; sin ellos (pruebas antiguas), no se miran. */
    val pendientesTarjeta: PendientesTarjetaDelTurno? = null,
    val resolverCobroTarjeta: ResolverCobroTarjeta? = null,
    /** El aviso de copia de seguridad tras el Z; sin él (pruebas antiguas), el cierre no avisa. */
    val avisoCopia: AvisoCopiaTrasCierre? = null,
    val cobrosTarjeta: CobrosTarjeta? = null,
)

/**
 * Los pasos del cierre de caja. Ningún paso anterior a [Resultado] lleva el importe esperado: el
 * recuento es ciego de verdad, y el esperado solo llega con lo contado ya confirmado.
 */
sealed interface PasoCierre {
    data object Ninguno : PasoCierre

    /**
     * Hay cobros con tarjeta sin resolver (spec §6): cada uno con su mesa y «Resolver a mano», salvo los [esperando]
     * (su cobro aún espera al datáfono), que enseñan «Esperando al datáfono…» sin botón. Bloquea: el cierre no sigue
     * hasta resolverlos todos (cerrar con un cobro en el aire descuadraría el Z). [error]: lo que falló al resolver
     * uno (que no sea el PIN), aquí mismo y no tapado por el cierre.
     */
    data class TarjetaSinResolver(
        val pendientes: List<Pair<IntentoCobroTarjeta, String>>,
        val esperando: Set<String> = emptySet(),
        val error: String? = null,
    ) : PasoCierre

    /** Hay cuentas sin cobrar: se enumeran y se puede cerrar igualmente. */
    data class CuentasAbiertas(val nombres: List<String>) : PasoCierre

    /**
     * Los cobros con tarjeta del turno, para compararlos con el cierre del datáfono antes del recuento. Solo sale si
     * hay alguno, o algún aprobado [sinVenta] que devolver en el datáfono (no bloquea). [puedeAnadir]: quien cierra
     * tiene el permiso de cobrar sin PIN y puede completar los «Sin recibo».
     */
    data class Tarjeta(
        val cobros: CobrosDelTurno,
        val puedeAnadir: Boolean,
        val sinVenta: List<IntentoCobroTarjeta> = emptyList(),
    ) : PasoCierre

    /** Se cuenta sin ver lo esperado. */
    data object Recuento : PasoCierre

    /** [retirada] es lo que sale de la caja; sin [fondoFijo] es todo lo contado. */
    data class Resultado(val arqueo: Arqueo, val contado: Cents, val retirada: Cents, val fondoFijo: Cents?) : PasoCierre {
        val descuadre: Cents get() = arqueo.descuadre(contado)
    }

    /** [avisoCopia]: la copia de seguridad que toca recordar, si toca; el Z ya está hecho. */
    data class Hecho(val numeroZ: Int, val avisoCopia: AvisoCopia? = null) : PasoCierre
}

/**
 * Lo que la tablet hace con la caja desde la Sala y el cobro: ver su estado, abrirla, apuntar
 * movimientos, pedir el informe X y cerrarla por pasos ([pasoCierre]).
 */
class CajaViewModel(private val casos: CasosDeCaja) : VistaModeloBase() {

    /** Sin turno hasta que llega la primera lectura de la base. */
    val estado: StateFlow<EstadoCaja> = casos.observar()
        .stateIn(viewModelScope, SharingStarted.Eagerly, EstadoCaja(null, false, null))

    /** El error del PIN del encargado, bajo su campo: el diálogo sigue abierto. */
    private val _errorPin = MutableStateFlow<String?>(null)
    val errorPin: StateFlow<String?> = _errorPin.asStateFlow()

    fun descartarErrorPin() {
        _errorPin.value = null
    }

    /** Hay una acción en curso: un doble toque no apunta dos veces el mismo movimiento. */
    private val _ocupado = MutableStateFlow(false)
    val ocupado: StateFlow<Boolean> = _ocupado.asStateFlow()

    private val _paso = MutableStateFlow<PasoCierre>(PasoCierre.Ninguno)

    /** El paso del cierre en curso; [PasoCierre.Ninguno] si nadie está cerrando la caja. */
    val pasoCierre: StateFlow<PasoCierre> = _paso.asStateFlow()

    /** Las cuentas abiertas con las que se empezó, para poder volver a ellas. */
    private var cuentasPrevias: List<String> = emptyList()

    /** Lo contado, ya confirmado; no es el esperado, pero tampoco se pinta hasta el resultado. */
    private var contado: Recuento? = null

    /** El paso de los cobros con tarjeta, si lo hubo: «Volver» desde el recuento regresa a él. */
    private var pasoTarjeta: PasoCierre.Tarjeta? = null

    /** Quien cierra puede completar los «Sin recibo» (permiso de cobrar sin PIN). */
    private var puedeAnadir = false

    /** Los cobros con tarjeta aprobados sin venta del turno, para el paso de tarjeta. */
    private var sinVenta: List<IntentoCobroTarjeta> = emptyList()

    private val _errorNumero = MutableStateFlow<String?>(null)

    /** El error al añadir un número de operación, bajo su campo: el diálogo sigue abierto. */
    val errorNumero: StateFlow<String?> = _errorNumero.asStateFlow()

    fun descartarErrorNumero() {
        _errorNumero.value = null
    }

    /**
     * Empieza el cierre: si hay cobros con tarjeta sin resolver, se resuelven antes; con cuentas abiertas las enseña;
     * después, los cobros con tarjeta del turno si hay alguno, y el recuento. [puedeAnadir] lo decide la pantalla
     * con los permisos de quien está en la tablet.
     */
    fun prepararCierre(puedeAnadir: Boolean = false) {
        if (_paso.value != PasoCierre.Ninguno) return
        accion {
            contado = null
            pasoTarjeta = null
            this.puedeAnadir = puedeAnadir
            _errorNumero.value = null
            trasLosPendientes()
        }
    }

    /** Sin cobros con tarjeta sin resolver, las cuentas abiertas (leídas ahora: resolver puede haber cerrado alguna). */
    private suspend fun trasLosPendientes(error: String? = null) {
        val pendientes = casos.pendientesTarjeta?.invoke()
        sinVenta = pendientes?.sinVenta.orEmpty()
        val sinResolver = pendientes?.sinResolver.orEmpty()
        if (sinResolver.isNotEmpty()) {
            cuentasPrevias = emptyList()
            _paso.value = PasoCierre.TarjetaSinResolver(sinResolver, pendientes?.esperando.orEmpty(), error)
            return
        }
        // El esperado que trae se descarta: se vuelve a calcular al confirmar el recuento.
        cuentasPrevias = casos.prepararCierre().cuentasAbiertas
        if (cuentasPrevias.isEmpty()) trasLasCuentas() else _paso.value = PasoCierre.CuentasAbiertas(cuentasPrevias)
    }

    /**
     * **Resolver a mano** un cobro sin resolver desde el aviso del cierre (spec §6), el mismo de la pantalla de cobro:
     * [cobrado] con el [numero] del recibo (null es «Sin recibo»), y [pin] del encargado si hace falta. Un PIN que
     * falta o no vale queda en [errorPin] con el diálogo abierto; resuelto (o con otro error), [alTerminar] lo cierra.
     * Otro error (otro lo resolvió entretanto, el datáfono aún espera…) se enseña en el propio paso
     * ([PasoCierre.TarjetaSinResolver.error]) con la lista recalculada: no va al aviso de la Sala, que el cierre
     * taparía. Sin pendientes, el cierre sigue solo.
     */
    fun resolverTarjeta(intentoId: String, cobrado: Boolean, numero: String?, pin: String?, alTerminar: () -> Unit) {
        if (_paso.value !is PasoCierre.TarjetaSinResolver) return
        val resolver = casos.resolverCobroTarjeta ?: return
        accion {
            try {
                // Como en la pantalla de cobro: una última pregunta antes de darlo por no cobrado.
                if (!cobrado) casos.cobrosTarjeta?.comprobar(intentoId)
                resolver(intentoId, cobrado, numero, pin)
            } catch (e: ErrorCuenta) {
                if (e.esDelPin()) throw e
                alTerminar()
                trasLosPendientes(e.message)
                return@accion
            } catch (e: ErrorCaja) {
                alTerminar()
                trasLosPendientes(e.message)
                return@accion
            }
            alTerminar()
            trasLosPendientes()
        }
    }

    /**
     * Vuelve a leer los cobros sin resolver mientras alguno espera al datáfono: cuando el cobro acaba, su fila pasa a
     * tener «Resolver a mano» o desaparece. El error del paso se queda mientras la lista no cambia. No hace nada si
     * hay otra acción en curso.
     */
    fun refrescarSinResolver() {
        if (_paso.value !is PasoCierre.TarjetaSinResolver) return
        accion {
            val antes = _paso.value as? PasoCierre.TarjetaSinResolver ?: return@accion
            trasLosPendientes(antes.error)
            val ahora = _paso.value
            if (ahora is PasoCierre.TarjetaSinResolver && (ahora.pendientes != antes.pendientes || ahora.esperando != antes.esperando)) {
                _paso.value = ahora.copy(error = null)
            }
        }
    }

    /** **Cerrar igualmente**: esas cuentas se cobrarán en el turno siguiente. */
    fun cerrarIgualmente() {
        if (_paso.value is PasoCierre.CuentasAbiertas) accion { trasLasCuentas() }
    }

    /** Tras las cuentas abiertas: los cobros con tarjeta si hay alguno; si no, el recuento como siempre. */
    private suspend fun trasLasCuentas() {
        val cobros = casos.cobrosConTarjeta()
        pasoTarjeta = if (cobros.cobros.isEmpty() && sinVenta.isEmpty()) null else PasoCierre.Tarjeta(cobros, puedeAnadir, sinVenta)
        _paso.value = pasoTarjeta ?: PasoCierre.Recuento
    }

    /** **Seguir al recuento**: no exige completar nada; lo que quede sin número sale en el Z. */
    fun seguirAlRecuento() {
        if (_paso.value is PasoCierre.Tarjeta) _paso.value = PasoCierre.Recuento
    }

    /**
     * **Añadir nº** a un cobro «Sin recibo». Al guardar se recalcula la lista y se llama a [alTerminar]. Si no se
     * puede (otro lo completó entretanto, número no válido…) el error queda en [errorNumero] y la lista se recalcula.
     */
    fun anadirNumero(cobro: CobroConTarjeta, numero: String, alTerminar: () -> Unit) {
        if (_paso.value !is PasoCierre.Tarjeta) return
        accion {
            _errorNumero.value = null
            try {
                casos.anadirNumeroOperacion(cobro.origen, cobro.origenId, numero)
            } catch (e: ErrorCuenta) {
                _errorNumero.value = e.message
                recalcularTarjeta()
                return@accion
            }
            recalcularTarjeta()
            alTerminar()
        }
    }

    private suspend fun recalcularTarjeta() {
        val nuevo = PasoCierre.Tarjeta(casos.cobrosConTarjeta(), puedeAnadir, sinVenta)
        pasoTarjeta = nuevo
        if (_paso.value is PasoCierre.Tarjeta) _paso.value = nuevo
    }

    /** Confirma lo contado y enseña el resultado. Aquí, y no antes, se lee el esperado. */
    fun contar(recuento: Recuento) {
        if (_paso.value != PasoCierre.Recuento) return
        accion(alFallar = ::terminarCierre) {
            val arqueo = casos.prepararCierre().arqueo
            val fondoFijo = casos.observar().first().fondoFijo
            val total = recuento.total
            val retirada = if (fondoFijo == null) total else arqueo.retirada(total, fondoFijo)
            contado = recuento
            _paso.value = PasoCierre.Resultado(arqueo, total, retirada, fondoFijo)
        }
    }

    /** Un paso atrás, sin guardar nada. Lo contado se olvida al salir del resultado: el recuento es ciego. */
    fun volver() {
        _errorPin.value = null
        when (_paso.value) {
            is PasoCierre.TarjetaSinResolver -> _paso.value = PasoCierre.Ninguno
            is PasoCierre.CuentasAbiertas -> _paso.value = PasoCierre.Ninguno
            is PasoCierre.Tarjeta -> {
                _errorNumero.value = null
                _paso.value = antesDeLaTarjeta()
            }
            PasoCierre.Recuento -> _paso.value = pasoTarjeta ?: antesDeLaTarjeta()
            is PasoCierre.Resultado -> {
                contado = null
                _paso.value = PasoCierre.Recuento
            }
            else -> Unit
        }
    }

    /** Lo que hay antes de los cobros con tarjeta: las cuentas abiertas, si las había, o salir del cierre. */
    private fun antesDeLaTarjeta(): PasoCierre =
        if (cuentasPrevias.isEmpty()) PasoCierre.Ninguno else PasoCierre.CuentasAbiertas(cuentasPrevias)

    /** Sale del cierre (tras el Z, o cuando falla); no deshace nada ya guardado. */
    fun terminarCierre() {
        contado = null
        cuentasPrevias = emptyList()
        pasoTarjeta = null
        sinVenta = emptyList()
        _errorNumero.value = null
        _errorPin.value = null
        _paso.value = PasoCierre.Ninguno
    }

    /**
     * Cierra la caja; [pin] es null si quien cierra es el encargado identificado. Un PIN malo deja reintentar con el mismo recuento;
     * cualquier otro fallo (por ejemplo, la caja ya cerrada desde otra tablet) avisa y vuelve al estado de la caja.
     */
    fun cerrar(pin: String?, motivo: MotivoDescuadre?, nota: String?) {
        if (_paso.value !is PasoCierre.Resultado) return
        val recuento = contado ?: return
        accion(alFallar = ::terminarCierre) {
            try {
                val turno = casos.cerrarTurno(pin, recuento, motivo, nota)
                contado = null
                _paso.value = PasoCierre.Hecho(turno.cerrado!!.numeroZ, avisoDeCopia())
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErrorCuenta) {
                throw e
            } catch (e: ErrorCaja) {
                throw e
            } catch (e: Exception) {
                // Un fallo inesperado no deja la pantalla colgada: se sale al estado de la caja.
                terminarCierre()
                throw e
            }
        }
    }

    /** El aviso de copia tras el Z; si no se puede consultar, sin aviso: el cierre ya está hecho y termina igual. */
    private suspend fun avisoDeCopia(): AvisoCopia? = try {
        casos.avisoCopia?.invoke()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Solo la clase del error: ni mensaje ni datos del bar.
        Log.w("Copias", "No se pudo consultar el aviso de copia tras el cierre: ${e.javaClass.name}")
        null
    }

    /**
     * Abre la caja con lo [contado]; si hay fondo fijo y no coincide, hace falta [motivo].
     * [alTerminar] se llama cuando queda abierta (también si ya lo estaba) y no si falla por otra causa.
     */
    fun abrir(contado: Cents, motivo: String?, alTerminar: () -> Unit = {}) = accion {
        try {
            casos.abrirTurno(contado, motivo)
        } catch (e: ErrorCaja.YaAbierta) {
            // Otro la abrió entretanto: el diálogo sobra y el cobro puede seguir. El aviso sale igualmente.
            alTerminar()
            throw e
        }
        alTerminar()
    }

    /** [pin] solo se usa en las salidas. [alTerminar] cierra el diálogo: tras apuntarlo o con cualquier error que no sea del PIN. */
    fun movimiento(motivo: MotivoMovimiento, importe: Cents, nota: String?, pin: String?, alTerminar: () -> Unit = {}) =
        accion(alTerminar) {
            casos.registrarMovimiento(motivo, importe, nota, pin)
            alTerminar()
        }

    fun informeX(pin: String?, alTerminar: () -> Unit = {}) = accion(alTerminar) {
        casos.pedirInformeX(pin)
        alTerminar()
    }

    /**
     * Un fallo del PIN se queda bajo su campo con el diálogo abierto; cualquier otro error cierra el
     * diálogo con [alFallar] y acaba en `mensaje`.
     */
    private fun accion(alFallar: (() -> Unit)? = null, bloque: suspend () -> Unit) {
        if (!_ocupado.compareAndSet(false, true)) return
        lanzar {
            _errorPin.value = null
            try {
                bloque()
            } catch (e: ErrorCuenta) {
                if (e.esDelPin()) {
                    _errorPin.value = e.message
                    return@lanzar
                }
                alFallar?.invoke()
                throw e
            } catch (e: ErrorCaja) {
                alFallar?.invoke()
                throw e
            } finally {
                _ocupado.value = false
            }
        }
    }
}
