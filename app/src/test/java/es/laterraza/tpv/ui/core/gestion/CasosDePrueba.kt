package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.AlmacenPin
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.caja.VentasPorCamarero
import es.laterraza.tpv.application.fiscal.ComprobarCadenaFiscal
import es.laterraza.tpv.application.fiscal.ConsultarCadenaFiscal
import es.laterraza.tpv.application.personal.ConsultarTramos
import es.laterraza.tpv.application.gestion.CambiarCierreGestion
import es.laterraza.tpv.application.gestion.CambiarNoDisponibles
import es.laterraza.tpv.application.gestion.CambiarPermisoAgotado
import es.laterraza.tpv.application.gestion.CambiarPin
import es.laterraza.tpv.application.gestion.ComprobarPin
import es.laterraza.tpv.application.impresion.ConsultarImpresoras
import es.laterraza.tpv.application.impresion.GuardarImpresora
import es.laterraza.tpv.application.impresion.BajaImpresora
import es.laterraza.tpv.application.impresion.RecuperarImpresora
import es.laterraza.tpv.application.impresion.ElegirImpresoraCaja
import es.laterraza.tpv.application.impresion.ElegirImpresorasPuesto
import es.laterraza.tpv.application.impresion.ImprimirPrueba
import es.laterraza.tpv.application.gestion.ConsultarEmisor
import es.laterraza.tpv.application.gestion.CrearPin
import es.laterraza.tpv.application.gestion.DarDeBajaFamilia
import es.laterraza.tpv.application.gestion.DarDeBajaPlato
import es.laterraza.tpv.application.gestion.GuardarEmisor
import es.laterraza.tpv.application.gestion.GuardarFamilia
import es.laterraza.tpv.application.gestion.GuardarFranja
import es.laterraza.tpv.application.gestion.ExportarCarta
import es.laterraza.tpv.application.gestion.GuardarPlato
import es.laterraza.tpv.application.gestion.RecuperarFamilia
import es.laterraza.tpv.application.gestion.GuardarNombreFormato
import es.laterraza.tpv.application.gestion.MoverNombreFormato
import es.laterraza.tpv.application.gestion.DarDeBajaNombreFormato
import es.laterraza.tpv.application.gestion.RecuperarNombreFormato
import es.laterraza.tpv.application.gestion.GuardarPase
import es.laterraza.tpv.application.gestion.MoverPase
import es.laterraza.tpv.application.gestion.DarDeBajaPase
import es.laterraza.tpv.application.gestion.RecuperarPase
import es.laterraza.tpv.application.gestion.RecuperarPlato
import es.laterraza.tpv.application.gestion.BajaMesa
import es.laterraza.tpv.application.gestion.BajaZona
import es.laterraza.tpv.application.gestion.CrearSerieMesas
import es.laterraza.tpv.application.gestion.GuardarMesa
import es.laterraza.tpv.application.gestion.GuardarZona
import es.laterraza.tpv.application.gestion.OrdenarMesa
import es.laterraza.tpv.application.gestion.OrdenarZona
import es.laterraza.tpv.application.gestion.RecuperarMesa
import es.laterraza.tpv.application.gestion.RecuperarZona
import es.laterraza.tpv.application.inventario.AbrirRecuento
import es.laterraza.tpv.application.inventario.AltaMaestroStock
import es.laterraza.tpv.application.inventario.MaestrosStockRepository
import es.laterraza.tpv.application.inventario.AltaProductoStock
import es.laterraza.tpv.application.inventario.BajaMaestroStock
import es.laterraza.tpv.application.inventario.OrdenarMaestroStock
import es.laterraza.tpv.application.inventario.RecuperarMaestroStock
import es.laterraza.tpv.application.inventario.RenombrarMaestroStock
import es.laterraza.tpv.application.inventario.AnotarRecuento
import es.laterraza.tpv.application.inventario.ConfirmarRecuento
import es.laterraza.tpv.application.inventario.ConsultarRecuentos
import es.laterraza.tpv.application.inventario.DescartarRecuento
import es.laterraza.tpv.application.inventario.DiferenciasRecuento
import es.laterraza.tpv.application.inventario.InformeDeMermas
import es.laterraza.tpv.application.inventario.MermaDeStock
import es.laterraza.tpv.application.inventario.BajaProductoStock
import es.laterraza.tpv.application.inventario.CambiarProductoStock
import es.laterraza.tpv.application.inventario.ConsultarStock
import es.laterraza.tpv.application.inventario.ConsultarEscandallos
import es.laterraza.tpv.application.inventario.ConsultarElaboracion
import es.laterraza.tpv.application.inventario.CorregirStock
import es.laterraza.tpv.application.inventario.DeshacerLote
import es.laterraza.tpv.application.inventario.Elaborar
import es.laterraza.tpv.application.inventario.EntradaDeMercancia
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.application.inventario.RecuperarProductoStock
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.application.inventario.FuenteGeneros
import es.laterraza.tpv.application.inventario.ImportarGeneros
import es.laterraza.tpv.application.inventario.LectorGeneros
import es.laterraza.tpv.application.inventario.PrevisualizarGeneros
import es.laterraza.tpv.data.inventario.leerFicheroGeneros
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** El fichero de géneros de las pruebas: el texto que se le dé; `null` es «no hay fichero». */
class FuenteGenerosDePrueba(var texto: String? = null) : FuenteGeneros {
    override suspend fun leer(): String? = texto
}

/**
 * Los casos de Gestión con los fakes del [Escenario]; [almacen] permite meter uno que espere, y [ventasPorCamarero] y
 * [consultarTramos], uno vigilado. [stock] y [escandallos] permiten meter un puerto envoltorio (por ejemplo, uno que
 * espere). [fuenteGeneros] es el `generos.json` de la tablet (por omisión, no lo hay).
 */
fun casosGestion(
    e: Escenario,
    almacen: AlmacenPin = e.almacenPin,
    ventasPorCamarero: VentasPorCamarero = VentasPorCamarero(e.ventas, e.cuentas, e.empleados, e.ajustes, e.reloj, e.zona, e.exigirPermiso, e.quien),
    consultarTramos: ConsultarTramos = e.consultarTramos,
    stock: StockRepository = e.stock,
    escandallos: EscandallosRepository = e.escandallos,
    maestros: MaestrosStockRepository = e.maestrosStock,
    fuenteGeneros: FuenteGeneros = FuenteGenerosDePrueba(),
) = CasosGestion(
    almacen = almacen,
    sesion = e.sesion,
    crearPin = CrearPin(almacen, e.sesion, e.auditoria, e.reloj, e.ids),
    comprobarPin = ComprobarPin(almacen, e.sesion, e.auditoria, e.reloj, e.ids),
    cambiarPin = CambiarPin(almacen, e.sesion, e.auditoria, e.reloj, e.ids),
    gestionCarta = e.gestionCarta,
    guardarPlato = GuardarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo, escandallos, stock, e.ofertas),
    darDeBajaPlato = DarDeBajaPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo, e.ofertas),
    recuperarPlato = RecuperarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    guardarFamilia = GuardarFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    darDeBajaFamilia = DarDeBajaFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    recuperarFamilia = RecuperarFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    guardarNombreFormato = GuardarNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    moverNombreFormato = MoverNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    darDeBajaNombreFormato = DarDeBajaNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    recuperarNombreFormato = RecuperarNombreFormato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    guardarPase = GuardarPase(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    moverPase = MoverPase(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    darDeBajaPase = DarDeBajaPase(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo),
    recuperarPase = RecuperarPase(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    gestionSala = e.gestionSala,
    guardarZona = GuardarZona(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    ordenarZona = OrdenarZona(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    bajaZona = BajaZona(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    recuperarZona = RecuperarZona(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    guardarMesa = GuardarMesa(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    crearSerieMesas = CrearSerieMesas(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    ordenarMesa = OrdenarMesa(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    bajaMesa = BajaMesa(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas),
    recuperarMesa = RecuperarMesa(e.tx, e.gestionSala, e.sesion, e.auditoria, e.reloj, e.ids),
    calendario = e.calendario,
    ajustes = e.ajustes,
    guardarFranja = GuardarFranja(e.tx, e.calendario, e.sesion, e.auditoria, e.reloj, e.ids),
    cambiarNoDisponibles = CambiarNoDisponibles(e.tx, e.calendario, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    cambiarPermisoAgotado = CambiarPermisoAgotado(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids),
    cambiarCierreGestion = CambiarCierreGestion(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids),
    agotados = e.agotados,
    marcarAgotado = e.marcarAgotado,
    quitarAgotado = e.quitarAgotado,
    ofertas = e.ofertas,
    ofrecerHoy = e.ofrecerHoy,
    dejarDeOfrecer = e.dejarDeOfrecer,
    ventas = e.ventas,
    reloj = e.reloj,
    auditoria = e.auditoria,
    zona = e.zona,
    consultarEmisor = ConsultarEmisor(e.emisores),
    guardarEmisor = GuardarEmisor(e.tx, e.emisores, e.sesion, e.auditoria, e.reloj, e.ids),
    consultarImpresoras = ConsultarImpresoras(e.impresoras, e.ajustes),
    guardarImpresora = GuardarImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids),
    bajaImpresora = BajaImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids),
    recuperarImpresora = RecuperarImpresora(e.tx, e.impresoras, e.sesion, e.auditoria, e.reloj, e.ids),
    elegirImpresoraCaja = ElegirImpresoraCaja(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids),
    imprimirPrueba = ImprimirPrueba(e.impresoras, e.impresion, e.codificador, e.reloj, e.zona, e.sesion, e.ajustes),
    elegirImpresorasPuesto = ElegirImpresorasPuesto(e.tx, e.gestionCarta, e.impresoras, e.sesion, e.auditoria, e.reloj, e.ids),
    empleados = e.empleados,
    dispositivos = e.dispositivos,
    cambiarAjustesCaja = e.cambiarAjustesCaja,
    cambiarAjustesPermisos = e.cambiarAjustesPermisos,
    ventasPorCamarero = ventasPorCamarero,
    jornada = e.jornada,
    consultarTramos = consultarTramos,
    corregirTramo = e.corregirTramo,
    anularTramo = e.anularTramo,
    anadirTramo = e.anadirTramo,
    exportarFichajes = e.exportarFichajes,
    exportarCarta = ExportarCarta(e.tx, e.gestionCarta, escandallos, stock, e.jornada, e.descargas, e.sesion, e.auditoria, e.reloj, e.ids),
    altaCliente = e.altaCliente,
    consultarClientes = e.consultarClientes,
    saldarCliente = e.saldarCliente,
    bajaCliente = e.bajaCliente,
    recuperarCliente = e.recuperarCliente,
    renombrarCliente = e.renombrarCliente,
    anonimizarCliente = e.anonimizarCliente,
    reimprimirJustificante = e.reimprimirJustificante,
    cuentasCliente = e.clientes,
    stock = stock,
    maestrosStock = maestros,
    altaMaestroStock = AltaMaestroStock(e.tx, maestros, e.sesion, e.auditoria, e.reloj, e.ids),
    renombrarMaestroStock = RenombrarMaestroStock(e.tx, maestros, e.sesion, e.auditoria, e.reloj, e.ids),
    bajaMaestroStock = BajaMaestroStock(e.tx, maestros, stock, e.sesion, e.auditoria, e.reloj, e.ids),
    recuperarMaestroStock = RecuperarMaestroStock(e.tx, maestros, e.sesion, e.auditoria, e.reloj, e.ids),
    ordenarMaestroStock = OrdenarMaestroStock(e.tx, maestros, e.sesion, e.auditoria, e.reloj, e.ids),
    altaProductoStock = AltaProductoStock(e.tx, stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
    cambiarProductoStock = CambiarProductoStock(e.tx, stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
    bajaProductoStock = BajaProductoStock(e.tx, stock, escandallos, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids),
    recuperarProductoStock = RecuperarProductoStock(e.tx, stock, e.sesion, e.auditoria, e.reloj, e.ids),
    entradaDeMercancia = EntradaDeMercancia(e.tx, stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
    corregirStock = CorregirStock(e.tx, stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
    elaborar = Elaborar(e.tx, stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
    deshacerLote = DeshacerLote(e.tx, stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
    consultarElaboracion = ConsultarElaboracion(stock),
    consultarStock = ConsultarStock(stock, escandallos, e.gestionCarta),
    consultarEscandallos = ConsultarEscandallos(escandallos),
    mermaDeStock = MermaDeStock(e.tx, stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
    abrirRecuento = AbrirRecuento(e.tx, e.recuentos, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
    anotarRecuento = AnotarRecuento(e.tx, e.recuentos, stock, e.sesion, e.reloj),
    descartarRecuento = DescartarRecuento(e.tx, e.recuentos, e.sesion, e.auditoria, e.reloj, e.ids),
    diferenciasRecuento = DiferenciasRecuento(e.recuentos, stock, e.cuentas, e.sesion),
    confirmarRecuento = ConfirmarRecuento(e.tx, e.recuentos, stock, e.cuentas, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
    consultarRecuentos = ConsultarRecuentos(e.recuentos, e.sesion),
    informeDeMermas = InformeDeMermas(stock, e.catalogo, e.sesion),
    previsualizarGeneros = PrevisualizarGeneros(fuenteGeneros, stock, e.maestrosStock, e.sesion, LectorGeneros(::leerFicheroGeneros)),
    importarGeneros = ImportarGeneros(
        AltaProductoStock(e.tx, stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
        CambiarProductoStock(e.tx, stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids),
        stock, e.maestrosStock, e.sesion,
    ),
    consultarCadenaFiscal = ConsultarCadenaFiscal(e.cadenaFiscal, e.sesion),
    comprobarCadenaFiscal = ComprobarCadenaFiscal(e.tx, e.cadenaFiscal, e.sesion, e.auditoria, e.reloj, e.ids),
    consultarCopias = e.consultarCopias,
    fijarContrasenaCopias = e.fijarContrasenaCopias,
    exportarCopia = e.exportarCopia,
    puedeImportar = e.puedeImportar,
    leerCopia = e.leerCopia,
    importarCopia = e.importarCopia,
    descartarCopia = e.descartarCopia,
    tomarResultadoImportar = e.tomarResultadoImportar,
)

/** El ViewModel de Gestión › Carta. El [tic] de fábrica da la hora una vez: uno sin fin no dejaría acabar a `runTest`. */
internal fun cartaGestion(casos: CasosGestion, tic: Flow<Long> = flowOf(casos.reloj.ahora()), webActiva: Flow<Boolean> = flowOf(false)) =
    CartaGestionViewModel(casos, tic, webActiva)
