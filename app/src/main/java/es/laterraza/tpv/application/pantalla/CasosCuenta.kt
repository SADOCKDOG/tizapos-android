package es.laterraza.tpv.application.pantalla

import es.laterraza.tpv.application.AgotadosRepository
import es.laterraza.tpv.application.OfertasRepository
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CalendarioRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnotarLinea
import es.laterraza.tpv.application.cuenta.AnularCuenta
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.CambiarCantidad
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.Invitar
import es.laterraza.tpv.application.cuenta.MarcarServida
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.application.gestion.MarcarAgotado
import es.laterraza.tpv.application.gestion.QuitarAgotado
import es.laterraza.tpv.application.gestion.SesionEncargado
import java.time.ZoneId
import javax.inject.Inject

/** Casos de uso de la pantalla de Cuenta. */
class CasosCuenta(
    val anadir: AnadirLinea,
    val anotar: AnotarLinea,
    val enviar: EnviarComanda,
    val marchar: MarcharPase,
    val servir: MarcarServida,
    val precuenta: PedirPrecuenta,
    val anularLinea: AnularLinea,
    val invitar: Invitar,
    val anularCuenta: AnularCuenta,
    val cambiarCantidad: CambiarCantidad,
)

/** Lo que la carta del camarero necesita de la gestión: franja, agotados, fuera de carta y permiso. */
class GestionCuenta @Inject constructor(
    val calendario: CalendarioRepository,
    val agotados: AgotadosRepository,
    val ofertas: OfertasRepository,
    val ajustes: AjustesRepository,
    val sesion: SesionEncargado,
    val reloj: Clock,
    val zona: ZoneId,
    val marcarAgotado: MarcarAgotado,
    val quitarAgotado: QuitarAgotado,
)
