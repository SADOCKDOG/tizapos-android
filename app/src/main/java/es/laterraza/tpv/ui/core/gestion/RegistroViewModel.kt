package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class LineaRegistro(val cuando: String, val quien: String, val que: String, val sobre: String?, val antes: String?, val despues: String?)

fun queEs(tipo: String): String = when (tipo) {
    TipoEvento.PRODUCTO_CREADO -> "Plato nuevo"
    TipoEvento.PRODUCTO_CAMBIADO -> "Plato cambiado"
    TipoEvento.PRODUCTO_BAJA -> "Plato dado de baja"
    TipoEvento.PRODUCTO_RECUPERADO -> "Plato recuperado"
    TipoEvento.FAMILIA_CREADA -> "Familia nueva"
    TipoEvento.FAMILIA_CAMBIADA -> "Familia cambiada"
    TipoEvento.FAMILIA_BAJA -> "Familia dada de baja"
    TipoEvento.FAMILIA_RECUPERADA -> "Familia recuperada"
    TipoEvento.FRANJA_GUARDADA -> "Franja guardada"
    TipoEvento.NO_DISPONIBLES_CAMBIADOS -> "No disponibles cambiados"
    TipoEvento.AGOTADO_MARCADO -> "Agotado"
    TipoEvento.AGOTADO_QUITADO -> "Ya hay otra vez"
    TipoEvento.AJUSTE_CAMBIADO -> "Permiso cambiado"
    TipoEvento.PIN_CREADO -> "PIN creado"
    TipoEvento.PIN_CAMBIADO -> "PIN cambiado"
    TipoEvento.PIN_FALLIDO -> "PIN incorrecto"
    TipoEvento.PIN_BORRADO -> "PIN borrado por adb"
    else -> tipo
}

/** El registro de Gestión: los últimos 200 eventos, del más reciente al más antiguo. */
class RegistroViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _lineas = MutableStateFlow<List<LineaRegistro>>(emptyList())
    val lineas: StateFlow<List<LineaRegistro>> = _lineas

    private val formato = DateTimeFormatter.ofPattern("dd/MM HH:mm")

    fun recargar() = lanzar {
        _lineas.value = casos.auditoria.recientes(200).map { ev ->
            LineaRegistro(
                cuando = Instant.ofEpochMilli(ev.ts).atZone(casos.zona).format(formato),
                quien = when (ev.empleadoId) {
                    SesionEncargado.ENCARGADO_ID -> "Encargado"
                    SesionEncargado.CAMARERO_ID -> "Camarero"
                    else -> ev.empleadoId
                },
                que = queEs(ev.tipo),
                sobre = ev.datos["producto"] ?: ev.datos["nombre"],
                antes = ev.datos["antes"],
                despues = ev.datos["despues"],
            )
        }
    }
}
