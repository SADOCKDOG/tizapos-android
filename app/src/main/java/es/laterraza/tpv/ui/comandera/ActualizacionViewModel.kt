package es.laterraza.tpv.ui.comandera

import android.util.Log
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

private const val ETIQUETA = "Actualizacion"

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
    /** La caja dice que este móvil está revocado: `MainActivity` lo lleva a emparejar de nuevo (spec §5.4). */
    private val alRevocado: (ErrorComandera) -> Unit = {},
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
            // Lo demás se queda como estaba.
            if (e is ErrorComandera && e.tipo == TipoErrorComandera.REVOCADO) revocado(e)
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

    /** Revocado: no hay nada que actualizar. Se olvida la versión, se vuelve a la normalidad y se avisa a la comandera. */
    private fun revocado(e: ErrorComandera) {
        version = null
        _paso.value = PasoActualizacion.Nada
        _resultado.value = ResultadoVersion.SIN_CAMBIOS
        alRevocado(e)
    }

    /**
     * Sale de «Instalando» cuando Android no responde: cancela la espera (el instalador quita el receptor y
     * abandona la sesión), borra el archivo y vuelve a donde estaba.
     */
    fun cancelarInstalacion() {
        if (_paso.value !is PasoActualizacion.Instalando) return
        descarga?.cancel()
        _paso.value = PasoActualizacion.Nada
        // Síncrono: un unlink es instantáneo y así no puede borrar el archivo de una descarga nueva.
        archivo.delete()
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
                descargarComprobado(servicio, v, archivo, io) { _paso.value = PasoActualizacion.Descargando(it) }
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
                    Log.w(ETIQUETA, "El instalador falló: ${e.javaClass.simpleName}")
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
                if (e.tipo == TipoErrorComandera.REVOCADO) revocado(e)
                else _paso.value = PasoActualizacion.Error(
                    if (e.tipo == TipoErrorComandera.OCUPADA) "La caja está ocupada: inténtalo en un momento" else "No se ha podido descargar",
                )
            } catch (e: Exception) {
                // Un fallo de disco o de red no esperado no deja la pantalla en «Descargando».
                Log.w(ETIQUETA, "Fallo inesperado al descargar: ${e.javaClass.simpleName}")
                _paso.value = PasoActualizacion.Error("No se ha podido descargar")
            }
        }
    }
}
