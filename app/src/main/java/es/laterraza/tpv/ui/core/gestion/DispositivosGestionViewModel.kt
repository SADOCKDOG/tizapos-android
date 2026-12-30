package es.laterraza.tpv.ui.core.gestion

import android.util.Log
import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.lan.AceptarEmparejamiento
import es.laterraza.tpv.application.lan.CrearInvitacion
import es.laterraza.tpv.application.lan.Emparejamientos
import es.laterraza.tpv.application.lan.InfoServidor
import es.laterraza.tpv.application.lan.RechazarEmparejamiento
import es.laterraza.tpv.application.lan.Solicitud
import es.laterraza.tpv.application.personal.CambiarEmpleadoDispositivo
import es.laterraza.tpv.application.personal.ConsultarDispositivos
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.application.personal.RenombrarDispositivo
import es.laterraza.tpv.application.personal.RevocarDispositivo
import es.laterraza.tpv.data.lan.PUERTO_REPARTO
import es.laterraza.tpv.data.lan.Reparto
import es.laterraza.tpv.data.lan.VENTANA_REPARTO_MS
import es.laterraza.tpv.data.lan.ipv4Local
import es.laterraza.tpv.domain.FICHERO_APK
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.lan.CodigoEmparejamiento
import es.laterraza.tpv.domain.lan.DatosQr
import es.laterraza.tpv.domain.lan.huellaCorta
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.ui.core.VistaModeloBase
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Lo que usa Gestión › Dispositivos. */
class CasosDispositivos @Inject constructor(
    val consultar: ConsultarDispositivos,
    val empleados: ConsultarEmpleados,
    val renombrar: RenombrarDispositivo,
    val cambiarEmpleado: CambiarEmpleadoDispositivo,
    val revocar: RevocarDispositivo,
    val crearInvitacion: CrearInvitacion,
    val aceptar: AceptarEmparejamiento,
    val rechazar: RechazarEmparejamiento,
    val emparejamientos: Emparejamientos,
    val infoServidor: InfoServidor,
    val reloj: Clock,
    val reparto: CasosReparto = CasosReparto(RepartoInactivo),
)

/** El servidor que reparte el APK, la dirección de la tablet y dónde hacer la E/S (inyectable para las pruebas). */
class CasosReparto(
    val servidor: Reparto,
    val direccion: () -> String? = ::ipv4Local,
    val io: CoroutineDispatcher = Dispatchers.IO,
) {
    @Inject
    constructor(servidor: Reparto) : this(servidor, ::ipv4Local, Dispatchers.IO)
}

private object RepartoInactivo : Reparto {
    override fun abrir() = Unit
    override fun cerrar() = Unit
}

/** Lo que enseña el diálogo «Repartir la app». */
sealed interface RepartoMostrado {
    data class Abierto(val enlace: String, val expiraTs: Long) : RepartoMostrado
    data class Fallo(val texto: String) : RepartoMostrado
}

data class FormularioEmparejar(val nombre: String = "", val empleadoId: String, val errores: List<ErrorCampo> = emptyList())

data class EdicionDispositivo(val dispositivo: Dispositivo, val nombre: String, val empleadoId: String, val errores: List<ErrorCampo> = emptyList())

/** El QR y, para emparejar sin cámara, la dirección, el código y la huella corta. El código no sale en el texto. */
data class QrMostrado(val texto: String, val expiraTs: Long, val direccion: String = "", val codigo: String = "", val huella: String = "") {
    override fun toString() = "QrMostrado(texto=***, expiraTs=$expiraTs, direccion=$direccion, codigo=***, huella=$huella)"
}

data class VistaDispositivos(
    val dispositivos: List<Dispositivo> = emptyList(),
    /** Todos los visibles, para poner nombre al empleado por defecto aunque esté de baja. */
    val empleados: List<Empleado> = emptyList(),
    val formulario: FormularioEmparejar? = null,
    val qr: QrMostrado? = null,
    val solicitud: Solicitud? = null,
    val edicion: EdicionDispositivo? = null,
    val revocando: Dispositivo? = null,
    val cargada: Boolean = false,
    val reparto: RepartoMostrado? = null,
)

private data class LocalDispositivos(
    val formulario: FormularioEmparejar? = null,
    val qrTexto: String? = null,
    val edicion: EdicionDispositivo? = null,
    val revocando: Dispositivo? = null,
    val reparto: RepartoMostrado? = null,
) {
    override fun toString() = "LocalDispositivos(formulario=$formulario, qrTexto=${if (qrTexto == null) "null" else "***"}, edicion=$edicion, revocando=$revocando, reparto=$reparto)"
}

class DispositivosGestionViewModel(private val casos: CasosDispositivos) : VistaModeloBase() {

    val reloj: Clock get() = casos.reloj

    private val local = MutableStateFlow(LocalDispositivos())

    val estado: StateFlow<VistaDispositivos> = combine(
        casos.consultar(),
        casos.empleados(),
        casos.emparejamientos.invitacion,
        casos.emparejamientos.solicitud,
        local,
    ) { d, emp, inv, sol, l ->
        val datos = l.qrTexto?.let { DatosQr.leer(it) }
        val qr = if (inv != null && l.qrTexto != null && datos != null) {
            QrMostrado(
                l.qrTexto, inv.expiraTs,
                direccion = "${datos.host}:${datos.puerto}",
                codigo = CodigoEmparejamiento.mostrar(inv.codigoCorto),
                huella = huellaCorta(datos.huella),
            )
        } else {
            null
        }
        VistaDispositivos(d, emp, l.formulario, qr, sol, l.edicion, l.revocando, cargada = true, reparto = l.reparto)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaDispositivos())

    private fun primerEmpleado(): String = estado.value.empleados.firstOrNull { it.activo }?.id ?: ENCARGADO_ID

    fun emparejar() = local.update { it.copy(formulario = FormularioEmparejar(empleadoId = primerEmpleado())) }

    fun cambiarFormulario(f: FormularioEmparejar) = local.update { it.copy(formulario = f) }

    fun cerrarFormulario() = local.update { it.copy(formulario = null) }

    fun generarQr() {
        val f = local.value.formulario ?: return
        lanzar {
            try {
                val inv = casos.crearInvitacion(f.nombre, f.empleadoId)
                val dir = casos.infoServidor.direccion()
                if (dir == null) {
                    casos.emparejamientos.cancelar()
                    avisar("El servidor de comanderas no está en marcha")
                    return@lanzar
                }
                val texto = DatosQr(dir.host, dir.puerto, dir.huella, inv.codigo).texto()
                local.update { it.copy(formulario = null, qrTexto = texto) }
            } catch (e: ErrorCuenta.DatosNoValidos) {
                local.update { it.copy(formulario = it.formulario?.copy(errores = e.errores)) }
            }
        }
    }

    fun cancelarQr() {
        casos.emparejamientos.cancelar()
        local.update { it.copy(qrTexto = null) }
    }

    private val cerrojoReparto = Mutex()
    private var caducidad: Job? = null

    /** Abre el servidor del APK cinco minutos. La E/S va fuera del hilo principal. */
    fun abrirReparto() {
        if (local.value.reparto is RepartoMostrado.Abierto) return
        lanzar {
            cerrojoReparto.withLock {
                if (local.value.reparto is RepartoMostrado.Abierto) return@withLock
                val ip = casos.reparto.direccion()
                if (ip == null) {
                    local.update { it.copy(reparto = RepartoMostrado.Fallo("La tablet no tiene red: revisa el Wi-Fi")) }
                    return@withLock
                }
                try {
                    withContext(casos.reparto.io) { casos.reparto.servidor.abrir() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("DispositivosGestion", "No se pudo abrir el reparto", e)
                    local.update { it.copy(reparto = RepartoMostrado.Fallo("No se ha podido abrir: reinicia la app e inténtalo otra vez")) }
                    return@withLock
                }
                local.update {
                    it.copy(reparto = RepartoMostrado.Abierto("http://$ip:$PUERTO_REPARTO/$FICHERO_APK", casos.reloj.ahora() + VENTANA_REPARTO_MS))
                }
                caducidad = viewModelScope.launch {
                    delay(VENTANA_REPARTO_MS)
                    caducidad = null
                    cerrarServidorReparto()
                }
            }
        }
    }

    /** Cierra a mano: también cancela la caducidad, que no debe quedar viva. */
    fun cerrarReparto() {
        caducidad?.cancel()
        caducidad = null
        viewModelScope.launch { cerrarServidorReparto() }
    }

    private suspend fun cerrarServidorReparto() {
        cerrojoReparto.withLock {
            withContext(casos.reparto.io) { runCatching { casos.reparto.servidor.cerrar() } }
            local.update { it.copy(reparto = null) }
        }
    }

    override fun onCleared() {
        // viewModelScope ya está cancelado y esto corre en el hilo principal: el cierre va en un hilo aparte.
        val servidor = casos.reparto.servidor
        Thread { runCatching { servidor.cerrar() } }.start()
        super.onCleared()
    }

    /** Evita que un doble toque en «Aceptar», «Rechazar», «Guardar» o «Revocar» lance la acción dos veces. */
    private var ocupado = false

    private fun una(bloque: suspend () -> Unit) {
        if (ocupado) return
        ocupado = true
        lanzar {
            try {
                bloque()
            } finally {
                ocupado = false
            }
        }
    }

    fun aceptar() {
        val s = estado.value.solicitud ?: return
        una {
            try {
                casos.aceptar(s.id)
                local.update { it.copy(qrTexto = null) }
                avisar("«${s.nombre}» emparejada")
            } catch (e: ErrorCuenta.NoEncontrado) {
                // La solicitud ya no se puede reclamar (caducó o la tiene otra llamada): se retira para no dejar el diálogo.
                casos.emparejamientos.cancelar()
                local.update { it.copy(qrTexto = null) }
                avisar(e.message ?: "Esa solicitud ya no existe")
            }
        }
    }

    fun rechazar() {
        val s = estado.value.solicitud ?: return
        una {
            try {
                casos.rechazar(s.id)
                local.update { it.copy(qrTexto = null) }
                avisar("Emparejamiento rechazado")
            } catch (e: ErrorCuenta.NoEncontrado) {
                // La solicitud ya no se puede reclamar (caducó o la tiene otra llamada): se retira para no dejar el diálogo.
                casos.emparejamientos.cancelar()
                local.update { it.copy(qrTexto = null) }
                avisar(e.message ?: "Esa solicitud ya no existe")
            }
        }
    }

    fun editar(d: Dispositivo) = local.update { it.copy(edicion = EdicionDispositivo(d, d.nombre, d.empleadoPorDefectoId)) }

    fun cambiarEdicion(e: EdicionDispositivo) = local.update { it.copy(edicion = e) }

    fun cerrarEdicion() = local.update { it.copy(edicion = null) }

    fun guardarEdicion() {
        val ed = local.value.edicion ?: return
        una {
            try {
                casos.renombrar(ed.dispositivo.id, ed.nombre)
                if (ed.empleadoId != ed.dispositivo.empleadoPorDefectoId) casos.cambiarEmpleado(ed.dispositivo.id, ed.empleadoId)
                cerrarEdicion()
                avisar("Comandera guardada")
            } catch (e: ErrorCuenta.DatosNoValidos) {
                local.update { it.copy(edicion = it.edicion?.copy(errores = e.errores)) }
            }
        }
    }

    fun pedirRevocar(d: Dispositivo) = local.update { it.copy(revocando = d) }

    fun cancelarRevocar() = local.update { it.copy(revocando = null) }

    fun confirmarRevocar() {
        val d = local.value.revocando ?: return
        una {
            casos.revocar(d.id)
            cancelarRevocar()
            avisar("«${d.nombre}» revocada")
        }
    }
}
