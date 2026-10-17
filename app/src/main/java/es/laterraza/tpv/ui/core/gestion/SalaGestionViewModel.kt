package es.laterraza.tpv.ui.core.gestion

import android.util.Log
import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.SalaGestion
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.ui.core.MENSAJE_FALLO_INESPERADO
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class TipoSala { ZONA, MESA }

sealed interface DialogoSala {
    data class ConfirmarBaja(val tipo: TipoSala, val id: String, val nombre: String) : DialogoSala
    data class NoSePuede(val titulo: String, val vinculos: List<String>, val queHacer: String) : DialogoSala
    data class Descartar(val nombre: String) : DialogoSala
}

/** Ficha de alta o cambio de nombre de una zona. */
data class FichaZona(val id: String?, val original: String, val nombre: String, val errores: List<ErrorCampo> = emptyList())

/** Lo que se escribe en la ficha de la mesa: las plazas como texto, tal cual. */
data class BorradorMesa(val nombre: String, val plazas: String, val zonaId: String)

data class FichaMesa(val id: String?, val original: BorradorMesa, val borrador: BorradorMesa, val errores: List<ErrorCampo> = emptyList())

data class FichaSerie(
    val prefijo: String = "",
    val desde: String = "1",
    val hasta: String = "",
    val plazas: String = "4",
    val zonaId: String,
    val errores: List<ErrorCampo> = emptyList(),
)

data class VistaSalaGestion(
    val sala: SalaGestion = SalaGestion.VACIA,
    val zonaId: String? = null,
    val fichaZona: FichaZona? = null,
    val fichaMesa: FichaMesa? = null,
    val fichaSerie: FichaSerie? = null,
    val dialogo: DialogoSala? = null,
    val verPuestos: Boolean = false,
    /** El error de la última elección: se ve dentro del diálogo, no en el snackbar que queda detrás. */
    val errorPuestos: String? = null,
    val puestos: List<Puesto> = emptyList(),
    /** Solo las activas: entre ellas se elige. */
    val impresoras: List<Impresora> = emptyList(),
    val caja: Impresora? = null,
    /** Todas, también las de baja: un puesto puede seguir apuntando a una. */
    val nombresImpresoras: Map<String, String> = emptyMap(),
) {
    fun nombreDeImpresora(id: String): String = nombresImpresoras[id] ?: id

    val zonas: List<Zona> get() = sala.zonasActivas
    val zonasDeBaja: List<Zona> get() = sala.zonas.filter { !it.activa }.map { it.zona }.sortedBy { it.nombre }
    val zonaElegida: Zona? get() = zonas.firstOrNull { it.id == zonaId }
    val mesas: List<Mesa> get() = zonaId?.let(sala::mesasActivasDe).orEmpty()
    val mesasDeBaja: List<Mesa> get() = sala.mesas.filter { !it.activa && it.mesa.zonaId == zonaId }.map { it.mesa }.sortedBy { it.nombre }
    val zonasConMesas: List<Zona> get() = zonas.filter { it.tieneMesas }
}

private enum class HechoSala(val texto: String) { GUARDADA("guardada"), BAJA("dada de baja"), RECUPERADA("recuperada") }

/** «Zona «Terraza» guardada», «Mesa «T4» dada de baja». */
private fun textoHechoSala(tipo: TipoSala, nombre: String, hecho: HechoSala) = when (tipo) {
    TipoSala.ZONA -> "Zona «$nombre» ${hecho.texto}"
    TipoSala.MESA -> "Mesa «$nombre» ${hecho.texto}"
}

class SalaGestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(VistaSalaGestion())

    val estado: StateFlow<VistaSalaGestion> = combine(
        casos.gestionSala.observar(),
        casos.gestionCarta.observar(),
        casos.consultarImpresoras(),
        local,
    ) { sala, carta, imp, l ->
        // Si la zona elegida se da de baja, se elige la primera.
        val elegida = l.zonaId?.takeIf { id -> sala.zonasActivas.any { it.id == id } } ?: sala.zonasActivas.firstOrNull()?.id
        l.copy(
            sala = sala, zonaId = elegida,
            puestos = carta.puestos.sortedBy { it.nombre },
            impresoras = imp.impresoras.filter { it.activa },
            caja = imp.caja?.takeIf { it.activa },
            nombresImpresoras = imp.impresoras.associate { it.id to it.nombre },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaSalaGestion())

    private fun fijar(cambio: (VistaSalaGestion) -> VistaSalaGestion) { local.value = cambio(local.value) }

    private fun noSePuede(e: ErrorCuenta.EnUso) = fijar { it.copy(dialogo = DialogoSala.NoSePuede(e.titulo, e.vinculos, e.queHacer)) }

    private fun nombreDe(tipo: TipoSala, id: String): String? = when (tipo) {
        TipoSala.ZONA -> estado.value.sala.zona(id)?.zona?.nombre
        TipoSala.MESA -> estado.value.sala.mesa(id)?.mesa?.nombre
    }

    fun elegirZona(id: String) = fijar { it.copy(zonaId = id) }

    // Zonas

    fun nuevaZona() = fijar { it.copy(fichaZona = FichaZona(null, "", "")) }

    fun editarZona(id: String) {
        val nombre = nombreDe(TipoSala.ZONA, id) ?: return
        fijar { it.copy(fichaZona = FichaZona(id, nombre, nombre)) }
    }

    fun cambiarNombreZona(texto: String) = fijar { v -> v.copy(fichaZona = v.fichaZona?.copy(nombre = texto)) }

    fun guardarZona() = lanzar {
        val f = local.value.fichaZona ?: return@lanzar
        try {
            val z = casos.guardarZona(f.id, f.nombre)
            fijar { it.copy(fichaZona = null, zonaId = if (f.id == null) z.id else it.zonaId) }
            avisar(textoHechoSala(TipoSala.ZONA, z.nombre, HechoSala.GUARDADA))
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { v -> v.copy(fichaZona = v.fichaZona?.copy(errores = e.errores)) }
        }
    }

    fun ordenarZona(id: String, delta: Int) = lanzar { casos.ordenarZona(id, delta) }

    // Mesas

    /** En la zona elegida si tiene mesas; si no (Barra), en la primera que tenga. */
    fun nuevaMesa() {
        val v = estado.value
        val zona = v.zonaElegida?.takeIf { it.tieneMesas } ?: v.zonasConMesas.firstOrNull() ?: return
        val b = BorradorMesa("", "4", zona.id)
        fijar { it.copy(fichaMesa = FichaMesa(null, b, b)) }
    }

    fun editarMesa(id: String) {
        val m = estado.value.sala.mesa(id)?.mesa ?: return
        val b = BorradorMesa(m.nombre, m.plazas.toString(), m.zonaId)
        fijar { it.copy(fichaMesa = FichaMesa(id, b, b)) }
    }

    fun cambiarMesa(b: BorradorMesa) = fijar { v -> v.copy(fichaMesa = v.fichaMesa?.copy(borrador = b)) }

    fun guardarMesa() = lanzar {
        val f = local.value.fichaMesa ?: return@lanzar
        val b = f.borrador
        try {
            val m = casos.guardarMesa(f.id, b.nombre, b.plazas.trim().toIntOrNull(), b.zonaId)
            fijar { it.copy(fichaMesa = null) }
            avisar(textoHechoSala(TipoSala.MESA, m.nombre, HechoSala.GUARDADA))
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { v -> v.copy(fichaMesa = v.fichaMesa?.copy(errores = e.errores)) }
        }
    }

    fun ordenarMesa(id: String, delta: Int) = lanzar { casos.ordenarMesa(id, delta) }

    fun nuevaSerie() {
        val v = estado.value
        val zona = v.zonaElegida?.takeIf { it.tieneMesas } ?: v.zonasConMesas.firstOrNull() ?: return
        fijar { it.copy(fichaSerie = FichaSerie(zonaId = zona.id)) }
    }

    fun cambiarSerie(f: FichaSerie) = fijar { it.copy(fichaSerie = f) }

    fun crearSerie() = lanzar {
        val f = local.value.fichaSerie ?: return@lanzar
        try {
            val creadas = casos.crearSerieMesas(f.prefijo, f.desde.trim().toIntOrNull(), f.hasta.trim().toIntOrNull(), f.plazas.trim().toIntOrNull(), f.zonaId)
            fijar { it.copy(fichaSerie = null, zonaId = f.zonaId) }
            avisar(
                if (creadas.size == 1) "1 mesa creada: ${creadas[0].nombre}"
                else "${creadas.size} mesas creadas: ${creadas.first().nombre} a ${creadas.last().nombre}",
            )
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { v -> v.copy(fichaSerie = v.fichaSerie?.copy(errores = e.errores)) }
        }
    }

    // Bajas y recuperaciones

    /** Si está bloqueada lo dice ya, antes de preguntar. */
    fun pedirBaja(tipo: TipoSala, id: String) = lanzar {
        val nombre = nombreDe(tipo, id) ?: return@lanzar
        try {
            when (tipo) {
                TipoSala.ZONA -> casos.bajaZona.comprobar(id)
                TipoSala.MESA -> casos.bajaMesa.comprobar(id)
            }
            fijar { it.copy(dialogo = DialogoSala.ConfirmarBaja(tipo, id, nombre)) }
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    fun confirmarBaja() = lanzar {
        val d = local.value.dialogo as? DialogoSala.ConfirmarBaja ?: return@lanzar
        fijar { it.copy(dialogo = null) }
        try {
            when (d.tipo) {
                TipoSala.ZONA -> casos.bajaZona(d.id)
                TipoSala.MESA -> casos.bajaMesa(d.id)
            }
            fijar { it.copy(fichaMesa = if (d.tipo == TipoSala.MESA) null else it.fichaMesa) }
            avisar(textoHechoSala(d.tipo, d.nombre, HechoSala.BAJA))
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    fun recuperar(tipo: TipoSala, id: String) = lanzar {
        val nombre = nombreDe(tipo, id) ?: return@lanzar
        try {
            when (tipo) {
                TipoSala.ZONA -> casos.recuperarZona(id)
                TipoSala.MESA -> casos.recuperarMesa(id)
            }
            avisar(textoHechoSala(tipo, nombre, HechoSala.RECUPERADA))
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    // Fichas y diálogos

    /** Con cambios sin guardar pregunta; si no, cierra. */
    fun pedirCerrarFicha() {
        val v = local.value
        val nombre = when {
            v.fichaZona != null && v.fichaZona.nombre != v.fichaZona.original -> v.fichaZona.original.ifBlank { "la zona nueva" }
            v.fichaMesa != null && v.fichaMesa.borrador != v.fichaMesa.original -> v.fichaMesa.original.nombre.ifBlank { "la mesa nueva" }
            v.fichaSerie != null && v.fichaSerie.copy(errores = emptyList()) != FichaSerie(zonaId = v.fichaSerie.zonaId) -> "la serie"
            else -> null
        }
        if (nombre != null) fijar { it.copy(dialogo = DialogoSala.Descartar(nombre)) } else descartar()
    }

    fun descartar() = fijar { it.copy(fichaZona = null, fichaMesa = null, fichaSerie = null, dialogo = null) }

    fun cerrarDialogo() = fijar { it.copy(dialogo = null) }

    // Puestos

    fun abrirPuestos() = fijar { it.copy(verPuestos = true, errorPuestos = null) }

    fun cerrarPuestos() = fijar { it.copy(verPuestos = false, errorPuestos = null) }

    fun elegirPrincipal(puestoId: String, principal: String?) = elegirImpresoras(puestoId) { it.copy(impresoraId = principal) }

    fun elegirRespaldo(puestoId: String, respaldo: String?) = elegirImpresoras(puestoId) { it.copy(respaldoId = respaldo) }

    /** Una elección tras otra, en orden. */
    private val guardandoPuestos = Mutex()

    /**
     * Cada elección cambia un solo campo; el otro se lee de la base al guardar, no del estado
     * que veía el diálogo. Así, una elección rápida no deshace la anterior.
     */
    private fun elegirImpresoras(puestoId: String, cambio: (Puesto) -> Puesto) = lanzar {
        guardandoPuestos.withLock {
            val error = try {
                val actual = casos.gestionCarta.carta().puestos.firstOrNull { it.id == puestoId }
                    ?: throw ErrorCuenta.NoEncontrado("ese puesto")
                val nuevo = cambio(actual)
                casos.elegirImpresorasPuesto(puestoId, nuevo.impresoraId, nuevo.respaldoId)
                avisar("Puesto «${actual.nombre}» guardado")
                null
            } catch (e: ErrorCuenta) {
                e.message
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SalaGestionViewModel", "Fallo inesperado al elegir impresoras", e)
                MENSAJE_FALLO_INESPERADO
            }
            fijar { it.copy(errorPuestos = error) }
        }
    }
}
