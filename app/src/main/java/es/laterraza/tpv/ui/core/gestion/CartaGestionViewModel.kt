package es.laterraza.tpv.ui.core.gestion

import androidx.lifecycle.viewModelScope
import es.laterraza.tpv.application.CartaGestion
import es.laterraza.tpv.application.gestion.platosQueUsan
import es.laterraza.tpv.domain.carta.BorradorFormato
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.carta.avisos
import es.laterraza.tpv.domain.carta.bloqueoBajaFamilia
import es.laterraza.tpv.domain.carta.bloqueoBajaNombreFormato
import es.laterraza.tpv.domain.carta.bloqueoBajaPase
import es.laterraza.tpv.domain.carta.enUso
import es.laterraza.tpv.domain.carta.erroresNombreFormato
import es.laterraza.tpv.domain.carta.normalizar
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.ui.core.VistaModeloBase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class TipoBaja { PLATO, FAMILIA, FORMATO, PASE }

sealed interface DialogoCarta {
    data class ConfirmarBaja(val tipo: TipoBaja, val id: String, val nombre: String, val detalle: String?) : DialogoCarta
    data class NoSePuede(val titulo: String, val vinculos: List<String>, val queHacer: String) : DialogoCarta
    data class Descartar(val nombre: String) : DialogoCarta
    data class ConfirmarRenombre(val id: String, val antes: String, val despues: String, val platos: Int) : DialogoCarta
}

/** Ficha de nombre de familia, de maestro de formato o de pase. */
data class EdicionNombre(val tipo: TipoBaja, val id: String?, val original: String, val texto: String)

/** Aviso por tiempo en espera de un pase, en minutos; el texto vacío quita el aviso. */
data class EdicionAviso(val id: String, val nombre: String, val texto: String)

data class VistaCartaGestion(
    val carta: CartaGestion? = null,
    val familiaId: String? = null,
    val borrador: BorradorPlato? = null,
    val errores: List<ErrorCampo> = emptyList(),
    /** Platos agotados ahora: se marcan y se quitan desde aquí aunque la sesión no pase por la Cuenta. */
    val agotados: Set<String> = emptySet(),
    /** El borrador tal como se abrió la ficha, para saber si hay cambios que descartar. */
    val original: BorradorPlato? = null,
    /** Avisos que no impiden guardar (p. ej. coste mayor que el precio). */
    val avisos: List<ErrorCampo> = emptyList(),
    val dialogo: DialogoCarta? = null,
    val edicionNombre: EdicionNombre? = null,
    val verFormatos: Boolean = false,
    val verPases: Boolean = false,
    val edicionAviso: EdicionAviso? = null,
) {
    /**
     * El plato de la ficha se muestra con todos sus formatos dados de baja: al guardarlo se
     * activarán, y la ficha lo avisa.
     */
    val reactivaFormatos: Boolean
        get() = borrador?.id?.let { id -> carta?.platos?.firstOrNull { it.producto.id == id }?.formatosDeBaja } == true
}

const val TEXTO_FORMATO_RECHAZADO = "Este formato no se puede guardar: quítalo y añádelo de nuevo"

/** Un formato rechazado por su id (de otro plato o repetido) trae un UUID en el texto: no se enseña. */
private val CAMPO_FORMATO = Regex("""formato\.\d+""")

private fun paraLaPantalla(e: ErrorCampo) =
    if (CAMPO_FORMATO.matches(e.campo)) e.copy(texto = TEXTO_FORMATO_RECHAZADO) else e

private enum class Hecho(val masculino: String, val femenino: String) {
    GUARDADO("guardado", "guardada"),
    BAJA("dado de baja", "dada de baja"),
    RECUPERADO("recuperado", "recuperada"),
}

/** «Plato «Croquetas» guardado», «Familia «Bebidas» dada de baja», «Formato «Caña» recuperado». */
private fun textoHecho(tipo: TipoBaja, nombre: String, hecho: Hecho) = when (tipo) {
    TipoBaja.PLATO -> "Plato «$nombre» ${hecho.masculino}"
    TipoBaja.FAMILIA -> "Familia «$nombre» ${hecho.femenino}"
    TipoBaja.FORMATO -> "Formato «$nombre» ${hecho.masculino}"
    TipoBaja.PASE -> "Pase «$nombre» ${hecho.masculino}"
}

class CartaGestionViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val local = MutableStateFlow(VistaCartaGestion())

    /** Los agotados vigentes desde que se abre la pantalla; los que caducan a las 6:00 se filtran por hora. */
    private val agotados = casos.agotados.observarVigentes(casos.reloj.ahora())

    val estado: StateFlow<VistaCartaGestion> = combine(casos.gestionCarta.observar(), local, agotados) { carta, l, ag ->
        l.copy(
            carta = carta,
            agotados = ag.filter { it.vigente(casos.reloj.ahora()) }.map { it.productoId }.toSet(),
            familiaId = l.familiaId ?: carta.familias.minByOrNull { it.familia.orden }?.familia?.id,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, VistaCartaGestion())

    fun elegirFamilia(id: String) { local.value = local.value.copy(familiaId = id) }

    /** Con [platoId] nulo, un plato nuevo en la familia elegida, con los datos de la familia. */
    fun editar(platoId: String?) {
        val v = estado.value
        val carta = v.carta ?: return
        val b = if (platoId != null) {
            BorradorPlato.desde((carta.platos.firstOrNull { it.producto.id == platoId } ?: return).producto)
        } else {
            val vecino = carta.platos.firstOrNull { it.producto.familiaId == v.familiaId }?.producto
            val maestro = carta.nombresFormato.filter { it.activo }.let { activos ->
                activos.firstOrNull { normalizar(it.nombre) == "plato" } ?: activos.minByOrNull { it.orden }
            }
            BorradorPlato(
                null, "", v.familiaId.orEmpty(),
                vecino?.puestoId ?: carta.puestos.firstOrNull()?.id.orEmpty(),
                vecino?.paseId?.takeIf { id -> carta.pases.any { it.id == id && it.activo } }
                    ?: carta.pases.filter { it.activo }.minByOrNull { it.orden }?.id.orEmpty(),
                10, listOf(BorradorFormato(null, maestro?.id.orEmpty(), "")), emptySet(),
            )
        }
        local.value = local.value.copy(borrador = b, original = b, avisos = b.avisos(), errores = emptyList())
    }

    private fun fijar(cambio: (VistaCartaGestion) -> VistaCartaGestion) { local.value = cambio(local.value) }

    private fun nombreDe(tipo: TipoBaja, id: String): String? {
        val c = estado.value.carta ?: return null
        return when (tipo) {
            TipoBaja.PLATO -> c.platos.firstOrNull { it.producto.id == id }?.producto?.nombre
            TipoBaja.FAMILIA -> c.familias.firstOrNull { it.familia.id == id }?.familia?.nombre
            TipoBaja.FORMATO -> c.nombresFormato.firstOrNull { it.id == id }?.nombre
            TipoBaja.PASE -> c.pases.firstOrNull { it.id == id }?.nombre
        }
    }

    private fun noSePuede(e: ErrorCuenta.EnUso) =
        fijar { it.copy(dialogo = DialogoCarta.NoSePuede(e.titulo, e.vinculos, e.queHacer)) }

    fun pedirBaja(tipo: TipoBaja, id: String) = lanzar {
        val nombre = nombreDe(tipo, id) ?: return@lanzar
        // Lo que se sabe con la carta en pantalla se bloquea antes de preguntar; lo demás, al confirmar.
        val carta = estado.value.carta ?: return@lanzar
        val bloqueo = when (tipo) {
            TipoBaja.FORMATO -> bloqueoBajaNombreFormato(id, platosQueUsan(carta, id))
            TipoBaja.FAMILIA -> bloqueoBajaFamilia(carta.platos.filter { it.activo && it.producto.familiaId == id }.map { it.producto })
            // Las cuentas abiertas no están en pantalla: esas líneas se comprueban al confirmar.
            TipoBaja.PASE -> bloqueoBajaPase(
                id, carta.platos.filter { it.activo }.map { it.producto }, emptyList(), { "" }, carta.pases.count { it.activo },
            )
            TipoBaja.PLATO -> null
        }
        bloqueo?.let { noSePuede(it.enUso(nombre)); return@lanzar }
        val detalle = when (tipo) {
            TipoBaja.PLATO -> casos.calendario.calendario().normales
                .filter { id !in it.noDisponibles }
                .map { it.nombre }
                .takeIf { it.isNotEmpty() }
                ?.let { "Se ofrece ahora en " + it.dropLast(1).joinToString(", ").let { a -> if (a.isEmpty()) it.last() else "$a y ${it.last()}" } }
            TipoBaja.FORMATO, TipoBaja.PASE -> "No lo usa ningún plato activo"
            TipoBaja.FAMILIA -> null
        }
        fijar { it.copy(dialogo = DialogoCarta.ConfirmarBaja(tipo, id, nombre, detalle)) }
    }

    fun confirmarBaja() = lanzar {
        val d = local.value.dialogo as? DialogoCarta.ConfirmarBaja ?: return@lanzar
        fijar { it.copy(dialogo = null) }
        try {
            when (d.tipo) {
                TipoBaja.PLATO -> casos.darDeBajaPlato(d.id)
                TipoBaja.FAMILIA -> casos.darDeBajaFamilia(d.id)
                TipoBaja.FORMATO -> casos.darDeBajaNombreFormato(d.id)
                TipoBaja.PASE -> casos.darDeBajaPase(d.id)
            }
            avisar(textoHecho(d.tipo, d.nombre, Hecho.BAJA))
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    fun cerrarDialogo() = fijar { it.copy(dialogo = null) }

    fun cerrarFicha() = fijar { it.copy(borrador = null, original = null, errores = emptyList(), avisos = emptyList(), dialogo = null) }

    fun pedirCerrarFicha() {
        val v = local.value
        val n = v.edicionNombre
        if (v.borrador != null && v.borrador != v.original) {
            fijar { it.copy(dialogo = DialogoCarta.Descartar(v.original?.nombre?.ifBlank { null } ?: "el plato nuevo")) }
        } else if (n != null && n.texto != n.original) {
            fijar { it.copy(dialogo = DialogoCarta.Descartar(n.original.ifBlank { "el nombre nuevo" })) }
        } else {
            descartar()
        }
    }

    fun descartar() = fijar {
        it.copy(borrador = null, original = null, errores = emptyList(), avisos = emptyList(), dialogo = null, edicionNombre = null)
    }

    fun cambiarBorrador(b: BorradorPlato) = fijar { it.copy(borrador = b, avisos = b.avisos()) }

    fun guardar() = lanzar {
        val b = local.value.borrador ?: return@lanzar
        try {
            casos.guardarPlato(b)
            cerrarFicha()
            avisar(textoHecho(TipoBaja.PLATO, b.nombre.trim(), Hecho.GUARDADO))
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { it.copy(errores = e.errores.map(::paraLaPantalla)) }
        } catch (e: ErrorCuenta.EnUso) {
            noSePuede(e)
        }
    }

    fun recuperar(id: String) = lanzar {
        val nombre = nombreDe(TipoBaja.PLATO, id).orEmpty()
        try { casos.recuperarPlato(id); avisar(textoHecho(TipoBaja.PLATO, nombre, Hecho.RECUPERADO)) } catch (e: ErrorCuenta.EnUso) { noSePuede(e) }
    }

    fun marcarAgotado(id: String, nombre: String) = lanzar { casos.marcarAgotado(id, nombre) }
    fun quitarAgotado(id: String, nombre: String) = lanzar { casos.quitarAgotado(id, nombre) }

    fun recuperarFamilia(id: String) = lanzar {
        val nombre = nombreDe(TipoBaja.FAMILIA, id).orEmpty()
        try { casos.recuperarFamilia(id); avisar(textoHecho(TipoBaja.FAMILIA, nombre, Hecho.RECUPERADO)) } catch (e: ErrorCuenta.EnUso) { noSePuede(e) }
    }

    fun recuperarFormato(id: String) = lanzar {
        val nombre = nombreDe(TipoBaja.FORMATO, id).orEmpty()
        try { casos.recuperarNombreFormato(id); avisar(textoHecho(TipoBaja.FORMATO, nombre, Hecho.RECUPERADO)) } catch (e: ErrorCuenta.EnUso) { noSePuede(e) }
    }
    fun moverFormato(id: String, arriba: Boolean) = lanzar { casos.moverNombreFormato(id, arriba) }
    fun abrirFormatos() = fijar { it.copy(verFormatos = true) }
    fun cerrarFormatos() = fijar { it.copy(verFormatos = false) }

    fun recuperarPase(id: String) = lanzar {
        val nombre = nombreDe(TipoBaja.PASE, id).orEmpty()
        try { casos.recuperarPase(id); avisar(textoHecho(TipoBaja.PASE, nombre, Hecho.RECUPERADO)) } catch (e: ErrorCuenta.EnUso) { noSePuede(e) }
    }
    fun moverPase(id: String, arriba: Boolean) = lanzar { casos.moverPase(id, arriba) }
    /** «Sale al enviar» vale para lo que se envíe desde ahora; lo que ya espera se marcha a mano. */
    fun cambiarMarchaPase(id: String, marcha: Boolean) = lanzar {
        val p = estado.value.carta?.pases?.firstOrNull { it.id == id } ?: return@lanzar
        casos.guardarPase(id, p.nombre, marcha, p.avisoMinutos)
    }
    fun abrirAviso(id: String) {
        val p = estado.value.carta?.pases?.firstOrNull { it.id == id } ?: return
        fijar { it.copy(edicionAviso = EdicionAviso(id, p.nombre, p.avisoMinutos?.toString().orEmpty()), errores = emptyList()) }
    }
    fun cambiarAviso(texto: String) {
        if (texto.length <= 3 && texto.all { it.isDigit() }) fijar { v -> v.copy(edicionAviso = v.edicionAviso?.copy(texto = texto)) }
    }
    fun cerrarAviso() = fijar { it.copy(edicionAviso = null, errores = emptyList()) }
    fun quitarAviso() = escribirAviso(null)
    fun guardarAviso() = escribirAviso(local.value.edicionAviso?.texto?.toIntOrNull())

    private fun escribirAviso(minutos: Int?) = lanzar {
        val a = local.value.edicionAviso ?: return@lanzar
        val p = estado.value.carta?.pases?.firstOrNull { it.id == a.id } ?: return@lanzar
        try {
            casos.guardarPase(p.id, p.nombre, p.marchaAlEnviar, minutos)
            cerrarAviso()
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { it.copy(errores = e.errores) }
        }
    }
    fun abrirPases() = fijar { it.copy(verPases = true) }
    fun cerrarPases() = fijar { it.copy(verPases = false) }

    fun editarNombre(tipo: TipoBaja, id: String?) {
        val actual = id?.let { nombreDe(tipo, it) }.orEmpty()
        fijar { it.copy(edicionNombre = EdicionNombre(tipo, id, actual, actual), errores = emptyList()) }
    }

    fun cambiarNombre(texto: String) = fijar { v -> v.copy(edicionNombre = v.edicionNombre?.copy(texto = texto)) }

    fun guardarNombre() = lanzar {
        val n = local.value.edicionNombre ?: return@lanzar
        val carta = estado.value.carta
        if (n.tipo == TipoBaja.FORMATO && n.id != null && n.texto.trim() != n.original && carta != null) {
            val usan = platosQueUsan(carta, n.id).size
            if (usan > 0) {
                // Antes de preguntar, el nombre tiene que valer: si no, el error va al campo.
                val otros = carta.nombresFormato.filter { it.activo && it.id != n.id }.map { it.nombre }
                val errores = erroresNombreFormato(n.texto, otros)
                if (errores.isNotEmpty()) {
                    fijar { it.copy(errores = errores) }
                    return@lanzar
                }
                fijar { it.copy(dialogo = DialogoCarta.ConfirmarRenombre(n.id, n.original, n.texto.trim(), usan)) }
                return@lanzar
            }
        }
        escribirNombre(n)
    }

    fun confirmarRenombre() = lanzar {
        val n = local.value.edicionNombre ?: return@lanzar
        fijar { it.copy(dialogo = null) }
        escribirNombre(n)
    }

    private suspend fun escribirNombre(n: EdicionNombre) {
        try {
            when (n.tipo) {
                TipoBaja.FAMILIA -> { casos.guardarFamilia(n.id, n.texto); avisar(textoHecho(n.tipo, n.texto.trim(), Hecho.GUARDADO)) }
                TipoBaja.FORMATO -> { casos.guardarNombreFormato(n.id, n.texto); avisar(textoHecho(n.tipo, n.texto.trim(), Hecho.GUARDADO)) }
                TipoBaja.PASE -> {
                    val p = n.id?.let { id -> estado.value.carta?.pases?.firstOrNull { it.id == id } }
                    casos.guardarPase(n.id, n.texto, p?.marchaAlEnviar ?: false, p?.avisoMinutos)
                    avisar(textoHecho(n.tipo, n.texto.trim(), Hecho.GUARDADO))
                }
                TipoBaja.PLATO -> Unit
            }
            fijar { it.copy(edicionNombre = null, errores = emptyList()) }
        } catch (e: ErrorCuenta.DatosNoValidos) {
            fijar { it.copy(errores = e.errores) }
        }
    }
}
