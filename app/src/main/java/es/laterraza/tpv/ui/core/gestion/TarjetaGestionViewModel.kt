package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.tarjeta.AptitudMovil
import es.laterraza.tpv.application.tarjeta.CasosTarjeta
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.ConfigDatafono
import es.laterraza.tpv.application.tarjeta.DatosConexion
import es.laterraza.tpv.application.tarjeta.FormaTarjeta
import es.laterraza.tpv.application.tarjeta.GuardarConfigDatafono
import es.laterraza.tpv.application.tarjeta.PruebaConexion
import es.laterraza.tpv.application.tarjeta.direccionLocal
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/** En qué pantalla va el asistente. */
enum class PasoTarjeta { ELEGIR, APARTE, DIRECCION, CERTIFICADO, CLAVE, PRUEBA, MOVIL }

/** Lo que enseña Gestión › Tarjeta. Nunca lleva la clave. */
data class VistaTarjeta(
    val cargado: Boolean = false,
    /** Lo que vale ahora mismo; el asistente no lo toca hasta «Activar». */
    val actual: ConfigDatafono = ConfigDatafono(),
    /** Bar de ejemplo o app de pruebas: se ofrece el datáfono simulado. */
    val pruebas: Boolean = false,
    /** Hay un cobro con tarjeta sin resolver: no se puede cambiar el datáfono. */
    val cobroPendiente: Boolean = false,
    val hayClave: Boolean = false,
    val paso: PasoTarjeta = PasoTarjeta.ELEGIR,
    val nueva: ConfigDatafono = ConfigDatafono(),
    val version: String? = null,
    val ocupado: Boolean = false,
    /** Hay un cobro de prueba esperando en el datáfono. */
    val probando: Boolean = false,
    val error: String? = null,
    val resultado: String? = null,
    val movil: AptitudMovil? = null,
)

/** En la pantalla inicial no hay campos que corregir: se dice dónde están. */
internal const val CORREGIR = "Toca «Datáfono conectado (Comercia)» para corregirlo; si dejas la clave en blanco vale la guardada."

internal fun textoPrueba(p: PruebaConexion): String = when (p) {
    is PruebaConexion.Ok -> "El datáfono contesta (versión ${p.version})."
    PruebaConexion.ClaveMala -> "El datáfono no acepta la clave. Escríbela otra vez, tal como la dio Comercia."
    PruebaConexion.CertificadoDistinto ->
        "En esa dirección contesta otro aparato, o el datáfono ha cambiado su certificado. No se le ha enviado la clave. " +
            "Vuelve a conectarlo y confirma el certificado."
    PruebaConexion.SinRespuesta ->
        "El datáfono no contesta. Mira que esté encendido y en la Wi-Fi del bar, y que su dirección siga siendo la misma: " +
            "el router se la puede haber cambiado."
    PruebaConexion.NoEsUnDatafono ->
        "En esa dirección hay algo, pero no contesta como un datáfono de Comercia. Revisa la dirección o pide a Comercia " +
            "que active el cobro por red."
}

internal fun textoCobroDePrueba(r: ChargeResult): String = when (r) {
    is ChargeResult.Approved -> "Prueba aprobada, con el número ${r.codigoTransaccion}. No se ha cobrado dinero ni hay ninguna venta."
    is ChargeResult.Declined -> "Prueba denegada: ${r.motivo ?: "sin motivo"}. La conexión funciona si lo has denegado tú."
    is ChargeResult.Cancelled -> "Prueba cancelada. La conexión funciona."
    is ChargeResult.Unknown ->
        "No se sabe cómo acabó la prueba: se cortó la comunicación. En un cobro de verdad la cuenta se quedaría esperando a comprobarlo."
}

/**
 * Gestión › Tarjeta: el asistente que deja listo el cobro con tarjeta. Todo se prueba contra el datáfono antes de
 * guardarlo: hasta «Activar», lo que ya funcionaba sigue igual. Crearlo no consulta nada: se crea al arrancar la app.
 */
class TarjetaGestionViewModel(private val casos: CasosTarjeta) : VistaModeloBase() {

    private val _estado = MutableStateFlow(VistaTarjeta())
    val estado: StateFlow<VistaTarjeta> = _estado.asStateFlow()

    /** Con quién se está hablando en el asistente; lleva la clave, así que no va al estado. */
    private var conexion: DatosConexion? = null
    private var claveNueva: String? = null
    private var trabajo: Job? = null

    /** Sube al salir: lo que acabe después ya no es de nadie. */
    private var visita = 0

    private var abierto = false

    /** Al girar la tablet se vuelve a llamar sin haber salido: el asistente sigue donde estaba. */
    fun abrir() {
        if (abierto) return
        dejar()
        abierto = true
        _estado.value = VistaTarjeta()
        lanzar { recargar() }
    }

    /** Al irse de la pestaña: una prueba a medias no se queda esperando la tarjeta en el datáfono. */
    fun salir() {
        if (_estado.value.probando) cancelarPrueba()
        abierto = false
        dejar()
    }

    private fun dejar() {
        visita++
        trabajo?.cancel()
        trabajo = null
        conexion = null
        claveNueva = null
    }

    private suspend fun recargar() {
        val pruebas = casos.pruebas()
        val guardada = casos.almacen.observar().first()
        _estado.value = VistaTarjeta(
            cargado = true,
            // Un simulado que no puede cobrar es como no tener datáfono: no se enseña como activo.
            actual = if (guardada.forma == FormaTarjeta.SIMULADO && !pruebas) ConfigDatafono() else guardada,
            pruebas = pruebas,
            cobroPendiente = casos.intentos.pendientes().isNotEmpty(),
            hayClave = casos.almacen.clave() != null,
        )
    }

    fun elegirAparte() = ir(PasoTarjeta.APARTE)

    fun elegirConectado() = ir(PasoTarjeta.DIRECCION)

    fun elegirMovil() = ocupado {
        val movil = casos.aptitud()
        _estado.value = _estado.value.copy(paso = PasoTarjeta.MOVIL, movil = movil)
    }

    fun atras() {
        val v = _estado.value
        if (v.ocupado) return
        when (v.paso) {
            PasoTarjeta.ELEGIR -> Unit
            PasoTarjeta.PRUEBA -> ir(if (v.nueva.forma == FormaTarjeta.SIMULADO) PasoTarjeta.DIRECCION else PasoTarjeta.CLAVE)
            PasoTarjeta.CLAVE, PasoTarjeta.CERTIFICADO -> ir(PasoTarjeta.DIRECCION)
            PasoTarjeta.APARTE, PasoTarjeta.DIRECCION, PasoTarjeta.MOVIL -> ir(PasoTarjeta.ELEGIR)
        }
    }

    private fun ir(paso: PasoTarjeta) {
        if (_estado.value.ocupado) return
        _estado.value = _estado.value.copy(paso = paso, error = null, resultado = null)
    }

    fun usarAparte() = guardar(ConfigDatafono(), null)

    /** Mira qué contesta en [direccion]. Solo su certificado: la clave no sale hasta que el encargado lo confirme. */
    fun buscar(direccion: String) {
        val ip = direccionLocal(direccion)
        if (ip == null) {
            _estado.value = _estado.value.copy(error = GuardarConfigDatafono.DIRECCION_NO_VALIDA)
            return
        }
        ocupado {
            val huella = casos.conexion.huella(ip)
            _estado.value = if (huella == null) {
                _estado.value.copy(error = textoPrueba(PruebaConexion.SinRespuesta))
            } else {
                _estado.value.copy(paso = PasoTarjeta.CERTIFICADO, nueva = ConfigDatafono(FormaTarjeta.COMERCIA, ip, huella))
            }
        }
    }

    fun usarSimulado() {
        if (!_estado.value.pruebas) return
        ocupado {
            _estado.value = _estado.value.copy(nueva = ConfigDatafono(FormaTarjeta.SIMULADO))
            preguntar(casos.conexion.simulado())
        }
    }

    fun confirmarCertificado() {
        if (_estado.value.paso == PasoTarjeta.CERTIFICADO) ir(PasoTarjeta.CLAVE)
    }

    /** En blanco vale la que ya hubiera guardada (al cambiar solo la dirección). */
    fun probarClave(clave: String) {
        val nueva = _estado.value.nueva
        val direccion = nueva.direccion ?: return
        val huella = nueva.huella ?: return
        ocupado {
            val escrita = clave.trim().ifEmpty { null }
            val usada = escrita ?: casos.almacen.clave()
            if (usada == null) {
                _estado.value = _estado.value.copy(error = "Escribe la clave que da Comercia")
                return@ocupado
            }
            claveNueva = escrita
            preguntar(DatosConexion(casos.conexion.base(direccion), huella, usada))
        }
    }

    private suspend fun preguntar(d: DatosConexion) {
        conexion = d
        when (val p = casos.conexion.version(d)) {
            is PruebaConexion.Ok -> {
                val modelo = casos.conexion.modelo(d)
                _estado.value = _estado.value.copy(
                    paso = PasoTarjeta.PRUEBA, version = p.version, nueva = _estado.value.nueva.copy(modelo = modelo),
                )
            }
            // El certificado que se confirmó ya no vale: se vuelve a mirar desde el principio.
            PruebaConexion.CertificadoDistinto -> _estado.value = _estado.value.copy(paso = PasoTarjeta.DIRECCION, error = textoPrueba(p))
            else -> _estado.value = _estado.value.copy(error = textoPrueba(p))
        }
    }

    fun cobroDePrueba() {
        val d = conexion ?: return
        if (_estado.value.paso != PasoTarjeta.PRUEBA) return
        ocupado {
            _estado.value = _estado.value.copy(probando = true)
            val r = casos.conexion.cobroDePrueba(d)
            _estado.value = _estado.value.copy(probando = false, resultado = textoCobroDePrueba(r))
        }
    }

    fun cancelarPrueba() {
        val d = conexion ?: return
        if (_estado.value.probando) lanzar { casos.conexion.cancelarPrueba(d) }
    }

    fun activar() {
        val v = _estado.value
        if (v.paso != PasoTarjeta.PRUEBA) return
        // El simulado se inventa su clave en cada arranque: no se guarda.
        val nueva = if (v.nueva.forma == FormaTarjeta.SIMULADO) ConfigDatafono(FormaTarjeta.SIMULADO) else v.nueva
        guardar(nueva, claveNueva.takeIf { nueva.forma == FormaTarjeta.COMERCIA })
    }

    private fun guardar(c: ConfigDatafono, clave: String?) = ocupado {
        casos.guardar(c, clave)
        conexion = null
        claveNueva = null
        recargar()
        avisar("Cobro con tarjeta: ${c.forma.texto}")
    }

    /** ¿Sigue contestando el datáfono que está activado? */
    fun probarActual() = ocupado {
        val c = _estado.value.actual
        val clave = casos.almacen.clave()
        val d = when {
            c.forma == FormaTarjeta.SIMULADO && _estado.value.pruebas -> casos.conexion.simulado()
            c.forma == FormaTarjeta.COMERCIA && c.direccion != null && c.huella != null && clave != null ->
                DatosConexion(casos.conexion.base(c.direccion), c.huella, clave)
            else -> null
        }
        val p = d?.let { casos.conexion.version(it) }
        _estado.value = when (p) {
            null -> _estado.value.copy(error = "Falta algún dato del datáfono. $CORREGIR")
            is PruebaConexion.Ok -> _estado.value.copy(resultado = textoPrueba(p))
            else -> _estado.value.copy(error = textoPrueba(p) + " " + CORREGIR)
        }
    }

    /** Una sola cosa a la vez; lo que acabe tras salir no toca la pantalla nueva. */
    private fun ocupado(bloque: suspend () -> Unit) {
        if (_estado.value.ocupado) return
        val mia = visita
        _estado.value = _estado.value.copy(ocupado = true, error = null, resultado = null)
        trabajo = lanzar {
            try {
                bloque()
            } finally {
                if (mia == visita) _estado.value = _estado.value.copy(ocupado = false, probando = false)
            }
        }
    }
}
