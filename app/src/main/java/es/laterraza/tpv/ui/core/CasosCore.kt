package es.laterraza.tpv.ui.core

import es.laterraza.tpv.application.cuenta.AltaClienteAlFiar
import es.laterraza.tpv.application.cuenta.ImprimirDetalleFiado
import es.laterraza.tpv.application.cuenta.ConsultarDetalleFiado
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import es.laterraza.tpv.application.AjustesRepository
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.EmisorRepository
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.SaleRepository
import es.laterraza.tpv.application.apagado.Bateria
import es.laterraza.tpv.application.cuenta.AbrirCuentaBarra
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnotarLinea
import es.laterraza.tpv.application.cuenta.AnularCuenta
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.CambiarCantidad
import es.laterraza.tpv.application.cuenta.CobrarACuenta
import es.laterraza.tpv.application.cuenta.CobrarConTarjetaManual
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.cuenta.ConsultarClientes
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.Invitar
import es.laterraza.tpv.application.cuenta.MarcarServida
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.NumerosOperacionRepository
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.application.impresion.AbrirCajon
import es.laterraza.tpv.application.impresion.ColaImpresion
import es.laterraza.tpv.application.caja.ReimprimirCierre
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.application.impresion.ConsultarSinImprimir
import es.laterraza.tpv.application.impresion.Reimprimir
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.ReimprimirFallido
import es.laterraza.tpv.application.impresion.SaludImpresoras
import es.laterraza.tpv.application.lan.InfoServidor
import es.laterraza.tpv.application.personal.CasosPersonal
import es.laterraza.tpv.application.personal.SesionTablet
import es.laterraza.tpv.application.tarjeta.CasosTarjeta
import es.laterraza.tpv.application.tarjeta.CobrosTarjeta
import es.laterraza.tpv.application.tarjeta.IntentosCobroRepository
import es.laterraza.tpv.application.tarjeta.ResolverCobroTarjeta
import es.laterraza.tpv.application.ticket.ConsultarTickets
import es.laterraza.tpv.application.web.CasosCartaWeb
import es.laterraza.tpv.application.pantalla.GestionCuenta
import es.laterraza.tpv.ui.core.caja.CasosDeCaja
import es.laterraza.tpv.ui.core.gestion.CasosDispositivos
import es.laterraza.tpv.ui.core.gestion.CasosGestion
import es.laterraza.tpv.ui.core.inicio.CasosInicio
import es.laterraza.tpv.data.tarjeta.SimuladorComercia
import javax.inject.Inject

/**
 * Todo lo que las pantallas del Core pueden pedir. Los ViewModel no conocen
 * Hilt: reciben de aquí lo que necesitan por constructor.
 */
class CasosCore @Inject constructor(
    val catalogo: CatalogRepository,
    val cuentas: OrderRepository,
    val ventas: SaleRepository,
    val emisores: EmisorRepository,
    val reloj: Clock,
    val abrirMesa: AbrirCuentaMesa,
    val abrirBarra: AbrirCuentaBarra,
    val anadir: AnadirLinea,
    val anotar: AnotarLinea,
    val cambiarCantidad: CambiarCantidad,
    val enviar: EnviarComanda,
    val marchar: MarcharPase,
    val servir: MarcarServida,
    val precuenta: PedirPrecuenta,
    val anularLinea: AnularLinea,
    val invitar: Invitar,
    val anularCuenta: AnularCuenta,
    val cobrar: CobrarEnEfectivo,
    val cobrarConTarjetaManual: CobrarConTarjetaManual,
    val cobrarACuenta: CobrarACuenta,
    val consultarClientes: ConsultarClientes,
    val altaClienteAlFiar: AltaClienteAlFiar,
    val detalleFiado: ConsultarDetalleFiado,
    val imprimirDetalleFiado: ImprimirDetalleFiado,
    val tickets: ConsultarTickets,
    val gestionCuenta: GestionCuenta,
    val gestion: CasosGestion,
    val abrirCajon: AbrirCajon,
    val reimprimir: Reimprimir,
    val trabajos: PrintJobRepository,
    val salud: SaludImpresoras,
    val impresoras: PrinterRepository,
    val ajustes: AjustesRepository,
    val cola: ColaImpresion,
    val sinImprimir: ConsultarSinImprimir,
    val reimprimirFallido: ReimprimirFallido,
    val personal: CasosPersonal,
    val infoServidor: InfoServidor,
    val dispositivos: CasosDispositivos,
    val caja: CasosDeCaja,
    val turnos: TurnosRepository,
    val reimprimirCierre: ReimprimirCierre,
    val sesionTablet: SesionTablet,
    val numerosOperacion: NumerosOperacionRepository,
    val cobrosTarjeta: CobrosTarjeta,
    val resolverCobroTarjeta: ResolverCobroTarjeta,
    val intentos: IntentosCobroRepository,
    val bateria: Bateria,
    val inicio: CasosInicio,
    val tarjetaGestion: CasosTarjeta,
    val webGestion: CasosCartaWeb,
    val simulador: SimuladorComercia,
)

/** Puerta de entrada al grafo para la actividad. Dagger la valida al compilar. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface DependenciasCore {
    fun casos(): CasosCore
}
