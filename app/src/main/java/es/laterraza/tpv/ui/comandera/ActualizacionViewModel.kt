package es.laterraza.tpv.ui.comandera

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.BuildConfig
import es.laterraza.tpv.data.lan.VersionAppDto
import es.laterraza.tpv.data.lan.cliente.DescargaIncorrecta
import es.laterraza.tpv.data.lan.cliente.ErrorComandera
import es.laterraza.tpv.data.lan.cliente.ServicioActualizacion
import es.laterraza.tpv.data.lan.cliente.SinEspacio
import es.laterraza.tpv.data.lan.cliente.TipoErrorComandera
import es.laterraza.tpv.data.lan.cliente.descargarComprobado
import es.laterraza.tpv.domain.lan.PROTOCOLO_LAN
import es.laterraza.tpv.domain.lan.ResultadoVersion
import es.laterraza.tpv.domain.lan.VersionCaja
import es.laterraza.tpv.domain.lan.decidirVersion
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface PasoActualizacion {
    data object Nada : PasoActualizacion
    data object PidiendoPermiso : PasoActualizacion
    data class Descargando(val progreso: Float) : PasoActualizacion
    data object Instalando : PasoActualizacion
    data class Error(val texto: String) : PasoActualizacion
}

/** Qué versión hay en la caja y cómo actualizar el móvil (spec de la entrega 5, §5). */
class ActualizacionViewModel(
    private val servicio: ServicioActualizacion,
    private val carpeta: File,
    private val versionCode: Int = BuildConfig.VERSION_CODE,
    private val protocolo: Int = PROTOCOLO_LAN,
    private val comprobarIncompatibleMs: Long = 30_000L,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : VistaModeloBase() {
    /**
     * Guarda la Activity: `MainActivity` lo pone al componer y lo quita en `onDestroy`, para no
     * retenerla al girar. Sin él, [actualizar] no hace nada.
     */
    var instalador: InstaladorApk? = null

    private val _resultado = MutableStateFlow(ResultadoVersion.SIN_CAMBIOS)
    val resultado: StateFlow<ResultadoVersion> = _resultado.asStateFlow()
    private val _paso = MutableStateFlow<PasoActualizacion>(PasoActualizacion.Nada)
    val paso: StateFlow<PasoActualizacion> = _paso.asStateFlow()
    private var version: VersionAppDto? = null
    private var descarga: Job? = null
    private val archivo get() = File(carpeta, "actualizacion.apk")

    init {
        // Un APK que quedó de antes (cierre en mitad de la instalación) se borra al arrancar.
        viewModelScope.launch(io) { archivo.delete() }
        viewModelScope.launch {
            // Con la pantalla completa el canal está parado: sin esto no se enteraría de que ya es compatible.
            _resultado.collectLatest { r ->
                while (r == ResultadoVersion.ACTUALIZAR_MOVIL || r == ResultadoVersion.ACTUALIZAR_CAJA) {
                    delay(comprobarIncompatibleMs)
                    leer()
                }
            }
        }
    }

    fun comprobar() {
        viewModelScope.launch { leer() }
    }

    /** Una lectura fallida no toca lo que ya se sabe (spec §5.1). */
    private suspend fun leer() {
        try {
            val v = servicio.version()
            version = v
            _resultado.value = decidirVersion(versionCode, protocolo, v?.let { VersionCaja(it.versionCode, it.protocolo) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Un REVOCADO lo trata la comprobación de sesión de siempre; lo demás, se queda como estaba.
        }
    }

    fun actualizar() {
        if (descarga?.isActive == true) return
        val i = instalador ?: return
        if (!i.puedeInstalar()) {
            _paso.value = PasoActualizacion.PidiendoPermiso
            i.pedirPermiso()
            return
        }
        descargarEInstalar()
    }

    /** Al volver de Ajustes: si ya hay permiso sigue por donde iba; si no, se queda donde estaba. */
    fun alVolverDeAjustes() {
        if (_paso.value !is PasoActualizacion.PidiendoPermiso) return
        val i = instalador ?: return
        if (i.puedeInstalar()) descargarEInstalar() else _paso.value = PasoActualizacion.Nada
    }

    fun limpiarError() {
        if (_paso.value is PasoActualizacion.Error) _paso.value = PasoActualizacion.Nada
    }

    private fun descargarEInstalar() {
        if (descarga?.isActive == true) return
        _paso.value = PasoActualizacion.Descargando(0f)
        descarga = viewModelScope.launch {
            try {
                if (version == null) leer()
                val v = version ?: run {
                    _paso.value = PasoActualizacion.Error("No se ha podido descargar")
                    return@launch
                }
                descargarComprobado(servicio, v, archivo) { _paso.value = PasoActualizacion.Descargando(it) }
                _paso.value = PasoActualizacion.Instalando
                val i = instalador ?: run {
                    withContext(io) { archivo.delete() }
                    _paso.value = PasoActualizacion.Nada
                    return@launch
                }
                val r = try {
                    withContext(io) { i.instalar(archivo) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Que el instalador lance es lo mismo que si Android la rechazara.
                    ResultadoInstalacion.RECHAZADA
                }
                withContext(io) { archivo.delete() }
                _paso.value = if (r == ResultadoInstalacion.CANCELADA) PasoActualizacion.Nada
                else PasoActualizacion.Error("No se ha podido instalar: avisa al encargado")
            } catch (e: CancellationException) {
                throw e
            } catch (e: DescargaIncorrecta) {
                _paso.value = PasoActualizacion.Error("La descarga no es correcta")
            } catch (e: SinEspacio) {
                _paso.value = PasoActualizacion.Error("No hay espacio en el móvil")
            } catch (e: ErrorComandera) {
                // REVOCADO también: la siguiente llamada de la app vuelve a emparejar.
                _paso.value = PasoActualizacion.Error(
                    if (e.tipo == TipoErrorComandera.OCUPADA) "La caja está ocupada: inténtalo en un momento" else "No se ha podido descargar",
                )
            } catch (e: Exception) {
                // Un fallo de disco o de red no esperado no deja la pantalla en «Descargando».
                _paso.value = PasoActualizacion.Error("No se ha podido descargar")
            }
        }
    }
}
