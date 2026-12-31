package es.laterraza.tpv.application

import es.laterraza.tpv.application.cuenta.AltaClienteAlFiar
import es.laterraza.tpv.application.cuenta.ImprimirDetalleFiado
import es.laterraza.tpv.application.cuenta.ConsultarDetalleFiado
import es.laterraza.tpv.application.apagado.AlmacenSenal
import es.laterraza.tpv.application.apagado.DatosDeArranque
import es.laterraza.tpv.application.apagado.VigiaApagado
import es.laterraza.tpv.domain.apagado.Senal
import es.laterraza.tpv.application.carta.Disponibles
import es.laterraza.tpv.application.caja.AbrirTurno
import es.laterraza.tpv.application.caja.CerrarTurno
import es.laterraza.tpv.application.caja.ExigirTurno
import es.laterraza.tpv.application.caja.ObservarCaja
import es.laterraza.tpv.application.caja.PedirInformeX
import es.laterraza.tpv.application.caja.PrepararCierre
import es.laterraza.tpv.application.caja.RegistrarMovimiento
import es.laterraza.tpv.application.caja.ReimprimirCierre
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.application.copias.AlmacenCopias
import es.laterraza.tpv.application.copias.ResultadoImportar
import es.laterraza.tpv.application.copias.TomarResultadoImportar
import es.laterraza.tpv.application.copias.AvisoCopiaTrasCierre
import es.laterraza.tpv.application.copias.PermisoImportar
import es.laterraza.tpv.application.inicio.CajaSinDatos
import es.laterraza.tpv.application.inicio.SinEstrenar
import es.laterraza.tpv.application.copias.ConsultarCopias
import es.laterraza.tpv.application.copias.DestinoCopia
import es.laterraza.tpv.application.copias.CopiaLeida
import es.laterraza.tpv.application.copias.DescartarCopia
import es.laterraza.tpv.application.copias.ErrorImportar
import es.laterraza.tpv.application.copias.ExportarCopia
import es.laterraza.tpv.application.copias.ImportarCopia
import es.laterraza.tpv.application.copias.LeerCopia
import es.laterraza.tpv.application.copias.PuedeImportar
import es.laterraza.tpv.application.copias.Restauracion
import es.laterraza.tpv.domain.copias.Numeracion
import es.laterraza.tpv.application.copias.FicheroCopia
import es.laterraza.tpv.application.copias.FijarContrasenaCopias
import es.laterraza.tpv.application.copias.FotoCifrada
import es.laterraza.tpv.application.copias.UltimaCopia
import es.laterraza.tpv.application.gestion.CambiarAjustesCaja
import es.laterraza.tpv.application.gestion.CambiarAjustesPermisos
import es.laterraza.tpv.domain.caja.jornadaDe
import es.laterraza.tpv.domain.fiscal.RegistroAlta
import es.laterraza.tpv.domain.fiscal.RegistroEncadenado
import es.laterraza.tpv.domain.fiscal.huella
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.caja.leerHora
import es.laterraza.tpv.domain.caja.Cierre
import es.laterraza.tpv.domain.caja.Movimiento
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.application.impresion.AbrirCajon
import es.laterraza.tpv.application.impresion.ConsultarSinImprimir
import es.laterraza.tpv.application.impresion.Reimprimir
import es.laterraza.tpv.application.impresion.ReimprimirFallido
import es.laterraza.tpv.application.impresion.CodificadorImpresion
import es.laterraza.tpv.application.impresion.PrintJobRepository
import es.laterraza.tpv.application.impresion.PrinterPort
import es.laterraza.tpv.application.impresion.PrinterRepository
import es.laterraza.tpv.application.impresion.SaludImpresoras
import es.laterraza.tpv.application.cuenta.AbrirCuentaBarra
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnotarLinea
import es.laterraza.tpv.application.cuenta.AnularCuenta
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.CambiarCantidad
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.cuenta.CobrarConTarjetaManual
import es.laterraza.tpv.application.cuenta.EditorCuenta
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.EnviarDesdeComandera
import es.laterraza.tpv.application.cuenta.Invitar
import es.laterraza.tpv.application.cuenta.AltaCliente
import es.laterraza.tpv.application.cuenta.BajaCliente
import es.laterraza.tpv.application.cuenta.AnonimizarCliente
import es.laterraza.tpv.application.cuenta.CobrarACuenta
import es.laterraza.tpv.application.cuenta.RenombrarCliente
import es.laterraza.tpv.application.cuenta.ConsultarClientes
import es.laterraza.tpv.application.cuenta.CuentasClienteRepository
import es.laterraza.tpv.application.cuenta.AnadirNumeroOperacion
import es.laterraza.tpv.application.cuenta.CobrosConTarjeta
import es.laterraza.tpv.application.cuenta.NumerosOperacionRepository
import es.laterraza.tpv.application.inventario.CatalogoConCostes
import es.laterraza.tpv.application.inventario.DescontarVenta
import es.laterraza.tpv.application.inventario.DetalleMovimiento
import es.laterraza.tpv.application.inventario.EscandallosRepository
import es.laterraza.tpv.application.inventario.MaestrosStockRepository
import es.laterraza.tpv.application.inventario.MermaDeAnulacion
import es.laterraza.tpv.application.inventario.ProductoConExistencias
import es.laterraza.tpv.application.inventario.RecuentosRepository
import es.laterraza.tpv.application.inventario.StockRepository
import es.laterraza.tpv.domain.inventario.EstadoCoste
import es.laterraza.tpv.domain.inventario.EstadoRecuento
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.LineaRecuento
import es.laterraza.tpv.domain.inventario.MaestroStock
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MovimientoStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.Recuento
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.TipoMovimientoStock
import es.laterraza.tpv.domain.inventario.costeActual
import es.laterraza.tpv.domain.inventario.estadoCoste
import es.laterraza.tpv.application.cuenta.MarcarServida
import es.laterraza.tpv.application.cuenta.RecuperarCliente
import es.laterraza.tpv.application.cuenta.SaldarCliente
import es.laterraza.tpv.application.cuenta.ReimprimirJustificante
import es.laterraza.tpv.domain.cuenta.CuentaCliente
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.gestion.AutorizarEncargado
import es.laterraza.tpv.application.gestion.DejarDeOfrecer
import es.laterraza.tpv.application.gestion.MarcarAgotado
import es.laterraza.tpv.application.gestion.OfrecerHoy
import es.laterraza.tpv.application.gestion.QuitarAgotado
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.lan.Emparejamientos
import es.laterraza.tpv.application.lan.Secretos
import es.laterraza.tpv.application.lan.SesionesLan
import es.laterraza.tpv.application.personal.AltaEmpleado
import es.laterraza.tpv.application.personal.AnadirTramo
import es.laterraza.tpv.application.personal.AnularTramo
import es.laterraza.tpv.application.personal.CambiarVigencia
import es.laterraza.tpv.application.personal.CambiosDeTramo
import es.laterraza.tpv.application.personal.ConsultarTramos
import es.laterraza.tpv.application.personal.CorregirTramo
import es.laterraza.tpv.application.personal.EstadoFichaje
import es.laterraza.tpv.application.personal.ExportarFichajes
import es.laterraza.tpv.application.personal.Fichar
import es.laterraza.tpv.application.personal.GuardarDescarga
import es.laterraza.tpv.application.personal.JornadaDeNegocio
import es.laterraza.tpv.application.personal.TramosRepository
import es.laterraza.tpv.application.personal.BajaEmpleado
import es.laterraza.tpv.application.personal.CambiarPinEmpleado
import es.laterraza.tpv.application.personal.CasosPersonal
import es.laterraza.tpv.application.personal.CodificadorPin
import es.laterraza.tpv.application.personal.ComprobarPinEmpleado
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import es.laterraza.tpv.application.personal.DispositivosRepository
import es.laterraza.tpv.application.personal.EmpleadosRepository
import es.laterraza.tpv.application.personal.ExigirPermiso
import es.laterraza.tpv.application.personal.QuienOpera
import es.laterraza.tpv.application.personal.RecuperarEmpleado
import es.laterraza.tpv.application.personal.SesionTablet
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.Tramo
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.OfertaDelDia
import es.laterraza.tpv.domain.carta.NombreFormato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.gestion.EstadoPin
import es.laterraza.tpv.domain.impresion.DatosComanda
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.ZonaGestion
import es.laterraza.tpv.domain.sala.SalaGestion
import es.laterraza.tpv.domain.sala.MesaGestion
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.venta.ReferenciaOperacion
import es.laterraza.tpv.domain.venta.Venta
import es.laterraza.tpv.application.tarjeta.CardPaymentPort
import es.laterraza.tpv.application.tarjeta.CerrarConTarjeta
import es.laterraza.tpv.application.tarjeta.CobrosTarjeta
import es.laterraza.tpv.application.tarjeta.EsperasDatafono
import es.laterraza.tpv.application.tarjeta.ExigirSinCobroTarjeta
import es.laterraza.tpv.application.tarjeta.IntentosCobroRepository
import es.laterraza.tpv.application.tarjeta.PendientesTarjetaDelTurno
import es.laterraza.tpv.application.tarjeta.ResolverCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

// Fakes en memoria. Los que participan en el fiado, el cobro y el inventario (ventas,
// cuentas, libro de clientes, trabajos de impresión, stock y escandallos) se deshacen como en Room
// si falla la transacción; los demás, no. La atomicidad de verdad se prueba contra Room
// en RepositoriosRoomTest y RoomCuentasClienteRepositoryTest.

/** Un fake que sabe hacerse una foto de su estado: devuelve cómo volver a ella. */
fun interface Deshacible {
    fun instantanea(): () -> Unit
}

/**
 * Transacción en memoria que se comporta como la de Room: una sola a la vez (las
 * demás esperan), la de dentro se une a la de fuera y, si el bloque de fuera
 * lanza, los fakes de [participantes] vuelven a como estaban al empezar. Sin
 * participantes, solo ejecuta el bloque.
 */
class FakeTransaccion(vararg participantes: Deshacible) : Transaccion {
    private val participantes = participantes.toMutableList()
    private val cerrojo = Mutex()

    /** Marca la corrutina que ya está dentro de esta transacción. */
    private inner class Dentro : AbstractCoroutineContextElement(Clave) {
        val de: FakeTransaccion get() = this@FakeTransaccion
    }
    private object Clave : CoroutineContext.Key<Dentro>

    /** Añade fakes que se deshacen con esta transacción. */
    fun participan(vararg fakes: Deshacible) {
        participantes += fakes
    }

    /** Si quien llama está ahora mismo dentro de una transacción de esta. */
    suspend fun estaDentro(): Boolean = currentCoroutineContext()[Clave]?.de === this

    /** Si no es null, se ejecuta al abrir cada transacción de fuera (para detener una a medias en una prueba). */
    var antesDeEntrar: (suspend () -> Unit)? = null

    override suspend fun <T> ejecutar(bloque: suspend () -> T): T {
        if (currentCoroutineContext()[Clave]?.de === this) return bloque()
        antesDeEntrar?.invoke()
        return cerrojo.withLock {
            val restaurar = participantes.map { it.instantanea() }
            try {
                withContext(Dentro()) { bloque() }
            } catch (e: Throwable) {
                restaurar.forEach { it() }
                throw e
            }
        }
    }
}

class FakeReloj(var ts: Long = Ejemplos.T0) : Clock {
    override fun ahora(): Long = ts
    override fun inicioDelDia(ts: Long): Long = ts - ts % 86_400_000L
}

class FakeIds(private val prefijo: String = "id") : IdGenerator {
    private var n = 0
    override fun nuevo(): String = "$prefijo-${++n}"
}

class FakeCatalogo(
    productos: List<Producto> = listOf(Ejemplos.CANA, Ejemplos.ENSALADA, Ejemplos.SECRETO),
    private val zonas: List<Zona> = listOf(Ejemplos.INTERIOR, Ejemplos.BARRA),
    private val mesas: List<Mesa> = listOf(Ejemplos.I1),
    private val mesasDeBaja: List<Mesa> = emptyList(),
    private val pases: Map<String, Pase> = Ejemplos.PASES,
    private val puestos: Map<String, Puesto> = Ejemplos.PUESTOS,
    private val motivos: List<MotivoAnulacion> = Ejemplos.MOTIVOS,
) : CatalogRepository {
    val carta = MutableStateFlow(
        Carta(
            familias = productos.map { it.familiaId }.distinct().mapIndexed { i, f -> Familia(f, f, i) },
            productos = productos,
            notas = emptyList(),
        ),
    )
    val puestosLista: List<Puesto> get() = puestos.values.toList()
    val pasesLista: List<Pase> get() = pases.values.toList()

    override fun observarCarta(): Flow<Carta> = carta
    override fun observarSala(): Flow<PlanoSala> = MutableStateFlow(PlanoSala(zonas, mesas))
    override suspend fun mesa(id: String) = (mesas + mesasDeBaja).firstOrNull { it.id == id }
    override suspend fun producto(id: String) = carta.value.productos.firstOrNull { it.id == id }
    override suspend fun familia(id: String) = carta.value.familias.firstOrNull { it.id == id }
    override suspend fun pases() = pases
    override fun observarPases(): Flow<Map<String, Pase>> = MutableStateFlow(pases)
    override suspend fun puestos() = puestos
    override suspend fun motivoAnulacion(id: String) = motivos.firstOrNull { it.id == id }
    override suspend fun motivosAnulacion() = motivos
    override suspend fun zonaBarra() = zonas.firstOrNull { !it.tieneMesas }
}

class FakeCuentas(private val catalogo: CatalogRepository? = null) : OrderRepository, Deshacible {
    val cuentas = MutableStateFlow<Map<String, Cuenta>>(emptyMap())
    val comandas = mutableListOf<ComandaPuesto>()

    override fun instantanea(): () -> Unit {
        val c = cuentas.value
        val k = comandas.toList()
        return {
            cuentas.value = c
            comandas.clear()
            comandas += k
        }
    }

    override fun observarAbiertas(): Flow<List<Cuenta>> =
        cuentas.map { m -> m.values.filter { it.estado.viva }.sortedBy { it.abiertaTs } }

    override fun observarCuenta(id: String): Flow<Cuenta?> = cuentas.map { it[id] }
    override suspend fun cuenta(id: String) = cuentas.value[id]
    override suspend fun abiertaDeMesa(mesaId: String) =
        cuentas.value.values.firstOrNull { it.mesaId == mesaId && it.estado.viva }

    override suspend fun insertar(cuenta: Cuenta) {
        if (cuenta.id in cuentas.value) throw ErrorCuenta.IdRepetido(cuenta.id)
        val mesaId = cuenta.mesaId
        if (mesaId != null && abiertaDeMesa(mesaId) != null) throw ErrorCuenta.MesaOcupada(catalogo?.mesa(mesaId)?.nombre ?: mesaId)
        cuentas.value = cuentas.value + (cuenta.id to cuenta)
    }

    override suspend fun actualizar(cuenta: Cuenta, versionEsperada: Long) {
        val actual = cuentas.value[cuenta.id] ?: throw ErrorCuenta.NoEncontrado("la cuenta ${cuenta.id}")
        actual.exigirVersion(versionEsperada)
        cuentas.value = cuentas.value + (cuenta.id to cuenta)
    }

    override suspend fun insertarComandas(comandas: List<ComandaPuesto>) {
        this.comandas += comandas
    }

    override suspend fun abiertas(): List<Cuenta> = cuentas.value.values.filter { it.estado.viva }

    override suspend fun cuentaDeLinea(lineaId: String): String? =
        cuentas.value.values.firstOrNull { c -> c.lineas.any { it.id == lineaId } }?.id

    override suspend fun quienAbrio(cuentaIds: Collection<String>): Map<String, String> =
        cuentaIds.mapNotNull { id -> cuentas.value[id]?.let { id to it.abiertaPor.empleadoId } }.toMap()
}

class FakeVentas : SaleRepository, Deshacible {
    val ventas = mutableMapOf<String, Venta>()
    private val siguiente = mutableMapOf("T" to 1L)

    override fun instantanea(): () -> Unit {
        val v = ventas.toMap()
        val n = siguiente.toMap()
        return {
            ventas.clear()
            ventas += v
            siguiente.clear()
            siguiente += n
        }
    }

    override suspend fun siguienteNumero(serieId: String): Long {
        val n = siguiente[serieId] ?: throw ErrorCuenta.NoEncontrado("la serie $serieId")
        siguiente[serieId] = n + 1
        return n
    }

    override suspend fun registrar(venta: Venta) {
        ventas[venta.id] = venta
    }

    override suspend fun venta(id: String) = ventas[id]
    /** Si no es nulo, es la hora de la última venta (las pruebas del reloj no necesitan armar una venta entera). */
    var ultima: Long? = null
    override suspend fun ultimaVentaTs(): Long? = ultima ?: ventas.values.maxOfOrNull { it.ts }

    override suspend fun ventasEntre(desde: Long, hasta: Long): List<Venta> =
        ventas.values.filter { it.ts >= desde && it.ts < hasta }.sortedByDescending { it.ts }

    /** Ventas guardadas en otro estado que «completada» (anulada, devuelta): no entran en caja. */
    val noCompletadas = mutableSetOf<String>()

    override suspend fun completadasEntre(desde: Long, hasta: Long): List<Venta> =
        ventasEntre(desde, hasta).filter { it.id !in noCompletadas }

    override suspend fun ventasDelTurno(turnoId: String): List<Venta> =
        ventas.values.filter { it.turnoId == turnoId && it.id !in noCompletadas }.sortedWith(compareBy({ it.ts }, { it.numero }))
}

/** Turnos en memoria con el mismo contrato que `RoomTurnosRepository`. */
class FakeTurnos : TurnosRepository {
    private data class Guardado(val turno: Turno, val resumenJson: String? = null)

    private val guardados = MutableStateFlow<List<Guardado>>(emptyList())
    private val movs = mutableListOf<Movimiento>()

    override fun observarAbierto(): Flow<Turno?> = guardados.map { l -> l.firstOrNull { it.turno.cerrado == null }?.turno }
    override suspend fun abierto(): Turno? = guardados.value.firstOrNull { it.turno.cerrado == null }?.turno

    override suspend fun abrir(turno: Turno): Boolean {
        if (abierto() != null) return false
        guardados.value = guardados.value + Guardado(turno)
        return true
    }

    override suspend fun registrarMovimiento(m: Movimiento) {
        check(guardados.value.any { it.turno.id == m.turnoId && it.turno.cerrado == null }) { "El turno no está abierto" }
        movs += m
    }

    override suspend fun movimientos(turnoId: String): List<Movimiento> =
        movs.filter { it.turnoId == turnoId }.sortedWith(compareBy({ it.ts }, { it.id }))

    override suspend fun cerrar(turnoId: String, cierre: Cierre, resumenJson: String) {
        val g = guardados.value.firstOrNull { it.turno.id == turnoId } ?: throw IllegalStateException("El turno no existe")
        if (g.turno.cerrado != null) throw IllegalStateException("El turno ya está cerrado")
        check(guardados.value.none { it.turno.cerrado?.numeroZ == cierre.numeroZ }) { "Z repetido: ${cierre.numeroZ}" }
        guardados.value = guardados.value.map { if (it.turno.id == turnoId) Guardado(it.turno.copy(cerrado = cierre), resumenJson) else it }
    }

    override suspend fun siguienteNumeroZ(): Int = (guardados.value.mapNotNull { it.turno.cerrado?.numeroZ }.maxOrNull() ?: 0) + 1
    override suspend fun turno(id: String): Turno? = guardados.value.firstOrNull { it.turno.id == id }?.turno

    override fun observarCerrados(limite: Int): Flow<List<Turno>> = guardados.map { l ->
        l.map { it.turno }.filter { it.cerrado != null }
            .sortedWith(compareByDescending<Turno> { it.cerrado!!.ts }.thenByDescending { it.abiertoTs })
            .take(limite)
    }

    override suspend fun resumenGuardado(turnoId: String): String? = guardados.value.firstOrNull { it.turno.id == turnoId }?.resumenJson

    /** Deja un Z cuyo contenido no se puede leer, para probar que la pantalla no se rompe. */
    fun guardarResumenRoto(turnoId: String) {
        guardados.value = guardados.value.map { if (it.turno.id == turnoId) it.copy(resumenJson = "{no es un resumen") else it }
    }
}

class FakeEmisores : EmisorRepository {
    val flujo = MutableStateFlow<List<Emisor>>(emptyList())
    override fun observar(): Flow<Emisor?> = flujo.map { it.maxByOrNull { e -> e.ts } }
    /** Si no es null, [vigente] lo lanza una sola vez: la base no deja leer los datos del bar. */
    var falloAlLeer: Exception? = null
    override suspend fun vigente(): Emisor? {
        falloAlLeer?.let { falloAlLeer = null; throw it }
        return flujo.value.maxByOrNull { it.ts }
    }
    override suspend fun insertar(e: Emisor) {
        check(flujo.value.none { it.id == e.id }) { "emisor repetido: ${e.id}" }
        flujo.value = flujo.value + e
    }
    override suspend fun emisor(id: String): Emisor? = flujo.value.firstOrNull { it.id == id }
}

class FakeImpresoras : PrinterRepository {
    val flujo = MutableStateFlow<List<Impresora>>(emptyList())

    /** Puestos que usan cada impresora, por id. */
    val puestos = mutableMapOf<String, List<String>>()

    private fun ordenadas(l: List<Impresora>) = l.sortedWith(compareBy<Impresora>({ !it.activa }, { it.nombre }, { it.creadaTs }))
    override fun observar(): Flow<List<Impresora>> = flujo.map { ordenadas(it) }
    override suspend fun todas(): List<Impresora> = ordenadas(flujo.value)
    override suspend fun impresora(id: String): Impresora? = flujo.value.firstOrNull { it.id == id }
    override suspend fun insertar(i: Impresora) {
        check(flujo.value.none { it.id == i.id }) { "impresora repetida: ${i.id}" }
        flujo.value = flujo.value + i
    }
    override suspend fun actualizar(i: Impresora) {
        check(flujo.value.any { it.id == i.id }) { "impresora que no existe: ${i.id}" }
        flujo.value = flujo.value.map { if (it.id == i.id) i else it }
    }
    override suspend fun puestosQueUsan(id: String): List<String> = puestos[id].orEmpty()
}

class FakePrinterPort : PrinterPort {
    var estado = EstadoImpresora.LISTA
    var resultado = ResultadoEnvio.OK
    var consultas = 0
    val envios = mutableListOf<Pair<String, ByteArray>>()

    /** Si tienen algo, se gastan antes que [estado] y [resultado]. */
    val estados = ArrayDeque<EstadoImpresora>()
    val siguientes = ArrayDeque<ResultadoEnvio>()

    /** El estado de una impresora concreta, por id: manda sobre lo demás. */
    val porImpresora = mutableMapOf<String, EstadoImpresora>()

    /** El resultado de enviar a una impresora concreta, por id: manda sobre lo demás. */
    val resultadoPorImpresora = mutableMapOf<String, ResultadoEnvio>()

    override suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio {
        envios += impresora.id to bytes
        return resultadoPorImpresora[impresora.id] ?: siguientes.removeFirstOrNull() ?: resultado
    }

    override suspend fun estado(impresora: Impresora): EstadoImpresora {
        consultas++
        return porImpresora[impresora.id] ?: estados.removeFirstOrNull() ?: estado
    }
}

class FakeCodificador : CodificadorImpresion {
    var ultimo: Documento? = null
    var columnas: Int? = null
    val documentos = mutableListOf<Documento>()
    override fun codificar(documento: Documento, columnas: Int): ByteArray {
        ultimo = documento
        documentos += documento
        this.columnas = columnas
        return byteArrayOf(1, 2, 3)
    }
}

/** Cuentas de cliente en memoria, el mismo contrato que Room (ver `ClientesTest`). */
class FakeCuentasCliente : CuentasClienteRepository, Deshacible {
    private val fichas = MutableStateFlow<List<CuentaCliente>>(emptyList())
    private val movs = MutableStateFlow<List<MovimientoFiado>>(emptyList())
    private var ultimoJustificante = 0L

    override fun instantanea(): () -> Unit {
        val f = fichas.value
        val m = movs.value
        val j = ultimoJustificante
        return {
            fichas.value = f
            movs.value = m
            ultimoJustificante = j
        }
    }

    /** Los movimientos guardados, tal cual se insertaron. */
    val guardados: List<MovimientoFiado> get() = movs.value

    override fun observar() = fichas
    override suspend fun todos() = fichas.value
    override suspend fun cliente(id: String) = fichas.value.firstOrNull { it.id == id }

    override suspend fun insertar(cliente: CuentaCliente, creadoTs: Long, creadoPor: String) {
        fichas.value = fichas.value + cliente
    }

    override suspend fun actualizar(cliente: CuentaCliente) {
        fichas.value = fichas.value.map { if (it.id == cliente.id) cliente else it }
    }

    override suspend fun insertarMovimiento(movimiento: MovimientoFiado) {
        movs.value = movs.value + movimiento
    }

    override suspend fun movimientos(clienteId: String) = movs.value.filter { it.clienteId == clienteId }

    override suspend fun movimiento(id: String) = movs.value.firstOrNull { it.id == id }

    override fun observarMovimientos(clienteId: String) = movs.map { l -> l.filter { it.clienteId == clienteId } }

    override fun observarTodosLosMovimientos() = movs

    override suspend fun pagosDelTurno(turnoId: String) =
        movs.value.filter { it.tipo == TipoMovimientoFiado.PAGO && it.turnoId == turnoId }

    /** Como Room: uno más que el mayor entre el contador y el libro, y lo reserva. */
    override suspend fun siguienteJustificante(): Long {
        ultimoJustificante = maxOf(ultimoJustificante, movs.value.mapNotNull { it.justificante }.maxOrNull() ?: 0L) + 1
        return ultimoJustificante
    }

    /** Baja lógica, para las pruebas: no borra la ficha. */
    fun darDeBaja(id: String) {
        fichas.value = fichas.value.map { if (it.id == id) it.copy(activa = false) else it }
    }
}

/** Números de operación en memoria, el mismo contrato que Room (ver `RoomNumerosOperacionTest`): solo inserta. */
class FakeNumerosOperacion : NumerosOperacionRepository, Deshacible {
    private val filas = MutableStateFlow<List<ReferenciaOperacion>>(emptyList())

    override fun instantanea(): () -> Unit {
        val f = filas.value
        return { filas.value = f }
    }

    /** Las filas guardadas, tal cual se insertaron. */
    val guardadas: List<ReferenciaOperacion> get() = filas.value

    override suspend fun insertar(r: ReferenciaOperacion) {
        filas.value = filas.value + r
    }

    override suspend fun de(origen: OrigenCobroTarjeta, origenId: String): List<ReferenciaOperacion> =
        filas.value.filter { it.origen == origen && it.origenId == origenId }.sortedWith(compareBy({ it.ts }, { it.id }))

    override suspend fun deVarios(origen: OrigenCobroTarjeta, ids: Collection<String>): Map<String, List<ReferenciaOperacion>> =
        filas.value.filter { it.origen == origen && it.origenId in ids }
            .groupBy { it.origenId }
            .mapValues { (_, l) -> l.sortedWith(compareBy({ it.ts }, { it.id })) }
}

/** Intentos de cobro con tarjeta en memoria, el mismo contrato que Room (ver `RoomIntentosCobroTest`): nunca borra. */
class FakeIntentosCobro : IntentosCobroRepository, Deshacible {
    private val filas = MutableStateFlow<List<IntentoCobroTarjeta>>(emptyList())

    override fun instantanea(): () -> Unit {
        val f = filas.value
        return { filas.value = f }
    }

    /** Todos los intentos, en el orden en que se guardaron. */
    val todos: List<IntentoCobroTarjeta> get() = filas.value

    override suspend fun insertar(i: IntentoCobroTarjeta) {
        check(filas.value.none { it.id == i.id || it.referenciaCliente == i.referenciaCliente }) { "intento repetido" }
        filas.value = filas.value + i
    }

    override suspend fun actualizar(i: IntentoCobroTarjeta) {
        check(filas.value.any { it.id == i.id }) { "intento que no existe: ${i.id}" }
        filas.value = filas.value.map { if (it.id == i.id) i else it }
    }

    override suspend fun intento(id: String) = filas.value.firstOrNull { it.id == id }

    override suspend fun pendienteDeCuenta(cuentaId: String) = filas.value.lastOrNull { it.cuentaId == cuentaId && it.pendiente }

    override suspend fun pendientes() = filas.value.filter { it.pendiente }.sortedBy { it.creadoTs }

    override fun observarDeCuenta(cuentaId: String): Flow<IntentoCobroTarjeta?> =
        filas.map { l -> l.lastOrNull { it.cuentaId == cuentaId } }

    override suspend fun aprobadosSinVenta(desdeTs: Long) =
        filas.value.filter { it.estado == EstadoIntento.APPROVED && it.ventaId == null && it.actualizadoTs >= desdeTs }

    override suspend fun noCobradosAMano(desdeTs: Long) =
        filas.value.filter { it.noCobradoAMano && it.actualizadoTs >= desdeTs }

    override suspend fun deVentas(ventaIds: Collection<String>) =
        filas.value.filter { it.ventaId != null && it.ventaId in ventaIds }.associateBy { it.ventaId!! }
}

/** Productos de stock y su libro en memoria, el mismo contrato que Room (ver `RoomStockRepositoryTest`). */
class FakeStock : StockRepository, Deshacible {
    private val productos = MutableStateFlow<List<ProductoStock>>(emptyList())
    private val libro = MutableStateFlow<List<MovimientoStock>>(emptyList())

    private val detallesLibro = MutableStateFlow<List<DetalleMovimiento>>(emptyList())

    /** Los detalles guardados, en el orden en que se insertaron. */
    var detallesGuardados: List<DetalleMovimiento>
        get() = detallesLibro.value
        private set(valor) { detallesLibro.value = valor }

    override fun instantanea(): () -> Unit {
        val p = productos.value
        val l = libro.value
        val d = detallesGuardados
        return {
            productos.value = p
            libro.value = l
            detallesGuardados = d
        }
    }

    /** Los movimientos guardados, en el orden en que se insertaron. */
    val guardados: List<MovimientoStock> get() = libro.value

    override suspend fun insertar(p: ProductoStock) {
        check(productos.value.none { it.id == p.id }) { "Producto repetido: ${p.id}" }
        productos.value = productos.value + p
    }

    /** Como Room: nombre, coste, mínimo, activo y clasificación; la unidad y el alta se quedan. */
    override suspend fun actualizar(p: ProductoStock) {
        productos.value = productos.value.map {
            if (it.id == p.id) it.copy(
                nombre = p.nombre, coste = p.coste, minimo = p.minimo, activo = p.activo,
                familiaId = p.familiaId, tipo = p.tipo, proveedorId = p.proveedorId, ubicacionId = p.ubicacionId,
            ) else it
        }
    }

    override suspend fun producto(id: String) = productos.value.firstOrNull { it.id == id }

    override suspend fun todos() = productos.value.sortedBy { it.nombre }

    override suspend fun insertarMovimiento(m: MovimientoStock) {
        check(productos.value.any { it.id == m.productoId }) { "Producto inexistente: ${m.productoId}" }
        check(libro.value.none { it.id == m.id }) { "Movimiento repetido: ${m.id}" }
        libro.value = libro.value + m
    }

    /** Los movimientos guardados de un producto, del último guardado al primero (solo para las pruebas). */
    fun guardadosDe(productoId: String): List<MovimientoStock> = libro.value.filter { it.productoId == productoId }.asReversed()

    /** Como Room: del más reciente al más antiguo por (`ts`, `id`), los [limite] de detrás de [antesDe]. */
    override suspend fun movimientos(productoId: String, limite: Int, antesDe: MovimientoStock?) =
        libro.value.filter { it.productoId == productoId }
            .filter { antesDe == null || it.ts < antesDe.ts || (it.ts == antesDe.ts && it.id < antesDe.id) }
            .sortedWith(compareByDescending<MovimientoStock> { it.ts }.thenByDescending { it.id })
            .take(limite)

    override suspend fun existencias(productoId: String) = sumaDe(libro.value, productoId)

    override suspend fun costeActual(productoId: String) = producto(productoId)?.let { costeDe(libro.value, it) }

    override suspend fun estadoCoste(productoId: String) = estadoDe(libro.value, productoId)

    /** Como Room: tipo `MERMA` y jornada entre las dos fechas, de más antiguo a más reciente por (`ts`, `id`). */
    override suspend fun mermas(desde: LocalDate, hasta: LocalDate) =
        libro.value.filter { it.tipo == TipoMovimientoStock.MERMA && it.jornada >= desde && it.jornada <= hasta }
            .sortedWith(compareBy<MovimientoStock> { it.ts }.thenBy { it.id })

    /** Como Room: solo los productos con algún movimiento, sin contar los `COSTE`. */
    override suspend fun ultimoMovimientoTs(productoIds: Collection<String>) =
        libro.value.filter { it.productoId in productoIds && it.tipo != TipoMovimientoStock.COSTE }.groupBy { it.productoId }.mapValues { (_, ms) -> ms.maxOf { it.ts } }

    /** Como Room: el movimiento y el producto tienen que existir y los ids no se repiten; si uno falla, ninguno se guarda. */
    override suspend fun insertarDetalles(detalles: List<DetalleMovimiento>) {
        val todos = detallesGuardados + detalles
        check(todos.distinctBy { it.id }.size == todos.size) { "Detalle repetido" }
        detalles.forEach { d ->
            check(libro.value.any { it.id == d.movimientoId }) { "Movimiento inexistente: ${d.movimientoId}" }
            check(productos.value.any { it.id == d.productoId }) { "Producto inexistente: ${d.productoId}" }
        }
        detallesGuardados = todos
    }

    override suspend fun detalles(movimientoIds: Collection<String>) =
        detallesGuardados.filter { it.movimientoId in movimientoIds }.groupBy { it.movimientoId }

    override suspend fun ultimoLote(productoId: String): MovimientoStock? {
        val conDetalles = detallesGuardados.map { it.movimientoId }.toSet()
        return libro.value.filter { it.productoId == productoId && it.tipo == TipoMovimientoStock.PRODUCCION && it.cantidad.value > 0 && it.id in conDetalles }
            .maxWithOrNull(compareBy<MovimientoStock> { it.ts }.thenBy { it.id })
    }

    /** Room avisa al cerrar la transacción, con los detalles ya puestos; aquí, que no la hay, avisan también ellos. */
    override fun observar() = combine(productos, libro, detallesLibro) { ps, ms, _ ->
        ps.sortedBy { it.nombre }.map { p ->
            val estado = estadoDe(ms, p.id)
            ProductoConExistencias(p, estado.existencias, costeActual(estado, p.coste), estado.medio?.takeIf { estado.existencias.value > 0 })
        }
    }

    /** Recorre todo el libro del producto, sin buscar desde dónde como hace Room: el resultado tiene que ser el mismo. */
    private fun estadoDe(ms: List<MovimientoStock>, productoId: String): EstadoCoste =
        estadoCoste(EstadoCoste.VACIO, ms.filter { it.productoId == productoId }.sortedWith(compareBy<MovimientoStock> { it.ts }.thenBy { it.id }))

    private fun costeDe(ms: List<MovimientoStock>, p: ProductoStock): Cents = costeActual(estadoDe(ms, p.id), p.coste)

    private fun sumaDe(ms: List<MovimientoStock>, productoId: String) =
        Milesimas(ms.filter { it.productoId == productoId }.sumOf { it.cantidad.value })
}

/** Un producto en ud con 10 compradas a 1,00 € y 10 a 2,00 €: 20 ud, media de 1,50 € y última compra a 2,00 €. */
suspend fun FakeStock.conDosCompras(id: String, nombre: String = "Refresco") {
    insertar(ProductoStock(id, nombre, UnidadStock.UD, Cents.of(2), null, activo = true, creadoTs = Ejemplos.T0 - 2_000))
    listOf(1L, 2L).forEach { euros ->
        insertarMovimiento(
            MovimientoStock(
                "compra-$euros-$id", id, Ejemplos.T0 - 3_000 + euros * 1_000, LocalDate.of(2026, 1, 1), TipoMovimientoStock.ENTRADA,
                Milesimas(10_000), Cents.of(euros), motivo = null, nota = null, porId = "emp-encargado",
            ),
        )
    }
}

/**
 * Familias, proveedores y ubicaciones del stock en memoria, sembrados como la migración 17 → 18 (15 familias y
 * 4 ubicaciones, sin proveedores); el mismo contrato que Room (ver `RoomMaestrosStockTest`).
 */
class FakeMaestrosStock : MaestrosStockRepository, Deshacible {
    private val filas = MutableStateFlow(
        FAMILIAS_SEMBRADAS.mapIndexed { i, n -> MaestroStock("fam-stock-%02d".format(Locale.ROOT, i + 1), TipoMaestroStock.FAMILIA, n, i + 1, true) } +
            UBICACIONES_SEMBRADAS.mapIndexed { i, (id, n) -> MaestroStock(id, TipoMaestroStock.UBICACION, n, i + 1, true) },
    )

    override fun instantanea(): () -> Unit {
        val f = filas.value
        return { filas.value = f }
    }

    private fun delTipo(ms: List<MaestroStock>, tipo: TipoMaestroStock) =
        ms.filter { it.tipo == tipo }.sortedWith(compareBy<MaestroStock> { it.orden }.thenBy { it.nombre }.thenBy { it.id })

    override suspend fun todos(tipo: TipoMaestroStock) = delTipo(filas.value, tipo)

    override fun observar(tipo: TipoMaestroStock) = filas.map { delTipo(it, tipo) }

    override suspend fun insertar(m: MaestroStock) {
        check(filas.value.none { it.tipo == m.tipo && it.id == m.id }) { "Maestro repetido: ${m.id}" }
        filas.value = filas.value + m
    }

    /** Como Room: nombre, orden y activo; el id y el tipo se quedan. */
    override suspend fun actualizar(m: MaestroStock) {
        filas.value = filas.value.map {
            if (it.tipo == m.tipo && it.id == m.id) it.copy(nombre = m.nombre, orden = m.orden, activo = m.activo) else it
        }
    }

    override suspend fun maestro(tipo: TipoMaestroStock, id: String) = filas.value.firstOrNull { it.tipo == tipo && it.id == id }

    private companion object {
        val FAMILIAS_SEMBRADAS = listOf(
            "Cervezas", "Bebidas sin alcohol", "Vinos", "Licores y destilados", "Cafetería", "Aperitivos y snacks",
            "Carnicería y casquería", "Charcutería", "Pescadería y marisco", "Huerta", "Huevos y lácteos", "Panadería",
            "Despensa y salsas", "Congelados y elaborados", "Consumibles y limpieza",
        )
        val UBICACIONES_SEMBRADAS = listOf(
            "loc-almacen" to "Almacén", "loc-camara" to "Cámara", "loc-congelador" to "Congelador", "loc-barra" to "Barra",
        )
    }
}

/** Recuentos y sus líneas en memoria, el mismo contrato que Room (ver `RoomRecuentosTest`). */
class FakeRecuentos : RecuentosRepository, Deshacible {
    private val cabeceras = MutableStateFlow<List<Recuento>>(emptyList())
    private val filas = MutableStateFlow<List<LineaRecuento>>(emptyList())

    override fun instantanea(): () -> Unit {
        val c = cabeceras.value
        val l = filas.value
        return {
            cabeceras.value = c
            filas.value = l
        }
    }

    /** Como Room: el abierto más reciente. */
    override suspend fun abierto() =
        cabeceras.value.filter { it.estado == EstadoRecuento.ABIERTO }
            .maxWithOrNull(compareBy<Recuento> { it.empezadoTs }.thenBy { it.id })

    override suspend fun insertar(r: Recuento) {
        check(cabeceras.value.none { it.id == r.id }) { "Recuento repetido: ${r.id}" }
        cabeceras.value = cabeceras.value + r
    }

    /** Como Room: solo cierra el que sigue abierto. */
    override suspend fun cerrar(id: String, estado: EstadoRecuento, ts: Long, porId: String): Boolean {
        val r = cabeceras.value.firstOrNull { it.id == id && it.estado == EstadoRecuento.ABIERTO } ?: return false
        cabeceras.value = cabeceras.value.map { if (it === r) it.copy(estado = estado, cerradoTs = ts, cerradoPor = porId) else it }
        return true
    }

    override suspend fun lineas(recuentoId: String) = filas.value.filter { it.recuentoId == recuentoId }.sortedBy { it.productoId }

    /** Como Room: alta o sobrescritura, y solo si el recuento está abierto. */
    override suspend fun guardarLinea(l: LineaRecuento) {
        if (cabeceras.value.none { it.id == l.recuentoId && it.estado == EstadoRecuento.ABIERTO }) return
        filas.value = filas.value.filterNot { it.recuentoId == l.recuentoId && it.productoId == l.productoId } + l
    }

    override suspend fun confirmados() =
        cabeceras.value.filter { it.estado == EstadoRecuento.CONFIRMADO }.sortedByDescending { it.cerradoTs }

    override suspend fun recuento(id: String) = cabeceras.value.firstOrNull { it.id == id }
}

/** Escandallos en memoria, el mismo contrato que Room (ver `RoomEscandallosTest`). */
class FakeEscandallos : EscandallosRepository, Deshacible {
    private val flujo = MutableStateFlow<Map<String, List<LineaEscandallo>>>(emptyMap())

    override fun instantanea(): () -> Unit {
        val f = flujo.value
        return { flujo.value = f }
    }

    override suspend fun escandallo(formatoId: String) = flujo.value[formatoId].orEmpty()

    override suspend fun todos() = flujo.value

    /** Como Room: sustituye el escandallo entero; vacío, el formato deja de tenerlo. */
    override suspend fun guardar(formatoId: String, lineas: List<LineaEscandallo>) {
        check(lineas.map { it.productoStockId }.distinct().size == lineas.size) { "Producto repetido en $formatoId" }
        flujo.value = if (lineas.isEmpty()) flujo.value - formatoId else (flujo.value + (formatoId to lineas)).toSortedMap()
    }

    override suspend fun formatosQueUsan(productoStockId: String) =
        flujo.value.filterValues { l -> l.any { it.productoStockId == productoStockId } }.keys.sorted()

    override fun observar(): Flow<Map<String, List<LineaEscandallo>>> = flujo
}

class FakeTrabajos : PrintJobRepository, Deshacible {
    val flujo = MutableStateFlow<List<TrabajoImpresion>>(emptyList())

    override fun instantanea(): () -> Unit {
        val t = flujo.value
        val c = comandasImpresas.toMap()
        return {
            flujo.value = t
            comandasImpresas.clear()
            comandasImpresas += c
        }
    }

    /** Lo que devuelve [datosComanda], por id de comanda. */
    val datos = mutableMapOf<String, DatosComanda>()
    val comandasImpresas = mutableMapOf<String, Long>()

    /** Si no es null, [datosComanda] lo lanza. */
    var fallo: Exception? = null

    fun trabajo(id: String): TrabajoImpresion = flujo.value.single { it.id == id }

    override suspend fun insertar(trabajos: List<TrabajoImpresion>) {
        check(trabajos.none { t -> flujo.value.any { it.id == t.id } }) { "trabajo repetido" }
        flujo.value = flujo.value + trabajos
    }

    override fun observarPendientes(): Flow<List<TrabajoImpresion>> =
        flujo.map { l -> l.filter { it.estado == EstadoTrabajo.PENDIENTE }.sortedBy { it.creadoTs } }

    override fun observarDe(origenId: String): Flow<List<TrabajoImpresion>> =
        flujo.map { l -> l.filter { it.origenId == origenId }.sortedBy { it.creadoTs } }

    override suspend fun pendientes(): List<TrabajoImpresion> = observarPendientes().first()

    override suspend fun trabajoPorId(id: String): TrabajoImpresion? = flujo.value.firstOrNull { it.id == id }

    override suspend fun actualizar(t: TrabajoImpresion) {
        check(flujo.value.any { it.id == t.id }) { "trabajo que no existe: ${t.id}" }
        flujo.value = flujo.value.map { if (it.id == t.id) t else it }
    }

    override suspend fun marcarComandaImpresa(id: String, ts: Long) {
        comandasImpresas.putIfAbsent(id, ts)
    }

    override suspend fun datosComanda(id: String): DatosComanda? {
        fallo?.let { throw it }
        return datos[id]
    }

    override suspend fun fallidosEntre(desde: Long, hasta: Long): List<TrabajoImpresion> =
        flujo.value.filter { it.estado == EstadoTrabajo.FALLIDO && it.creadoTs >= desde && it.creadoTs < hasta }.sortedBy { it.creadoTs }

    override fun observarFallidosDesde(desde: Long): Flow<List<TrabajoImpresion>> =
        flujo.map { l -> l.filter { it.estado == EstadoTrabajo.FALLIDO && it.creadoTs >= desde }.sortedBy { it.creadoTs } }
}

/**
 * La cadena fiscal de las pruebas: los registros tal cual, las ventas sin registro y la hora de la venta del último.
 * [encadenar] crea [n] registros bien enlazados (T-000001, T-000002…).
 */
class FakeCadenaFiscal : CadenaFiscalRepository {
    var lista: List<RegistroEncadenado> = emptyList()
    var sinRegistro = 0
    var ultimoTs: Long? = null

    fun encadenar(n: Int, nif: String = "12345678Z", ts: Long = 0L) {
        var anterior = ""
        lista = (1..n).map { i ->
            val r = RegistroAlta(nif, "T-%06d".format(i), "09-10-2025", "F2", "0.14", "1.50", anterior, "2025-10-09T10:53:%02d+02:00".format(i))
            RegistroEncadenado(r.numSerie, r, r.huella()).also { anterior = it.huellaGuardada }
        }
        ultimoTs = ts.takeIf { n > 0 }
    }

    override suspend fun registros() = lista

    override suspend fun ventasSinRegistro() = sinRegistro

    override suspend fun resumen() =
        ResumenCadena(lista.size, lista.firstOrNull()?.ticket, lista.lastOrNull()?.ticket, ultimoTs.takeIf { lista.isNotEmpty() })
}

class FakeAuditoria : AuditLog {
    val eventos = mutableListOf<EventoAuditoria>()
    override suspend fun registrar(evento: EventoAuditoria) {
        eventos += evento
    }

    override suspend fun eventosDe(tipoEntidad: String, entidadId: String) =
        eventos.filter { it.tipoEntidad == tipoEntidad && it.entidadId == entidadId }

    override suspend fun recientes(limite: Int) = eventos.sortedByDescending { it.ts }.take(limite)

    override suspend fun quitarDatosPersonales(tipoEntidad: String, entidadId: String, claves: Set<String>): Int {
        var cambiados = 0
        eventos.replaceAll { ev ->
            if (ev.tipoEntidad != tipoEntidad || ev.entidadId != entidadId || ev.datos.keys.none { it in claves }) {
                ev
            } else {
                cambiados++
                ev.copy(datos = ev.datos - claves)
            }
        }
        return cambiados
    }
}

/** Por defecto, una franja de 24 horas con cocina todos los días: las pruebas de pedir no cambian. */
val TODO_EL_DIA = Franja("franja-todo", "Todo el día", Franja.TODOS_LOS_DIAS, 0, 0, conCocina = true, orden = 1)

class FakeCalendario(inicial: Calendario = Calendario(listOf(TODO_EL_DIA, Franja.FUERA_DE_SERVICIO))) : CalendarioRepository {
    val flujo = MutableStateFlow(inicial)
    override fun observar(): Flow<Calendario> = flujo
    override suspend fun calendario(): Calendario = flujo.value
    override suspend fun guardarFranja(f: Franja) {
        val viejas = flujo.value.franjas
        val conservadas = viejas.firstOrNull { it.id == f.id }?.noDisponibles ?: emptySet()
        flujo.value = Calendario(viejas.filter { it.id != f.id } + f.copy(noDisponibles = conservadas))
    }
    override suspend fun cambiarNoDisponible(franjaId: String, productoId: String, noDisponible: Boolean) {
        flujo.value = Calendario(flujo.value.franjas.map {
            if (it.id != franjaId) it
            else it.copy(noDisponibles = if (noDisponible) it.noDisponibles + productoId else it.noDisponibles - productoId)
        })
    }
}

class FakeAgotados : AgotadosRepository {
    val todos = MutableStateFlow<List<Agotado>>(emptyList())
    override fun observarVigentes(desde: Long): Flow<List<Agotado>> = todos.map { l -> l.filter { it.vigente(desde) } }
    override suspend fun vigente(productoId: String, ahora: Long): Agotado? =
        todos.value.lastOrNull { it.productoId == productoId && it.vigente(ahora) }
    override suspend fun marcar(a: Agotado) { todos.value = todos.value + a }
    override suspend fun quitar(id: String, ts: Long, por: String) {
        todos.value = todos.value.map { if (it.id == id && it.quitadoTs == null) it.copy(quitadoTs = ts, quitadoPor = por) else it }
    }
}

class FakeOfertas : OfertasRepository {
    val todas = MutableStateFlow<List<OfertaDelDia>>(emptyList())
    override fun observarVigentes(desde: Long): Flow<List<OfertaDelDia>> = todas.map { l -> l.filter { it.vigente(desde) } }
    override suspend fun vigente(productoId: String, ahora: Long): OfertaDelDia? =
        todas.value.lastOrNull { it.productoId == productoId && it.vigente(ahora) }
    override suspend fun marcar(o: OfertaDelDia) { todas.value = todas.value + o }
    override suspend fun quitar(id: String, ts: Long, por: String) {
        todas.value = todas.value.map { if (it.id == id && it.quitadoTs == null) it.copy(quitadoTs = ts, quitadoPor = por) else it }
    }
}

class FakeAjustes(valores: Map<String, String> = mapOf(Ajuste.CAMAREROS_MARCAN_AGOTADO to "1")) : AjustesRepository {
    val flujo = MutableStateFlow(valores)
    override fun observar(clave: String): Flow<String?> = flujo.map { it[clave] }
    override suspend fun valor(clave: String): String? = flujo.value[clave]
    override suspend fun guardar(clave: String, valor: String) { flujo.value = flujo.value + (clave to valor) }
}

class FakeGestionCarta(catalogo: FakeCatalogo) : GestionCartaRepository {
    val flujo = MutableStateFlow(
        CartaGestion(
            familias = catalogo.carta.value.familias.map { FamiliaGestion(it, true) },
            platos = catalogo.carta.value.productos.map { PlatoGestion(it, true) },
            puestos = catalogo.puestosLista,
            pases = catalogo.pasesLista,
            nombresFormato = Ejemplos.NOMBRES_FORMATO,
        ),
    )
    override fun observar(): Flow<CartaGestion> = flujo
    override suspend fun carta(): CartaGestion = flujo.value
    override suspend fun guardarPlato(p: Producto) {
        val c = flujo.value
        val activo = c.platos.firstOrNull { it.producto.id == p.id }?.activo ?: true
        flujo.value = c.copy(platos = c.platos.filter { it.producto.id != p.id } + PlatoGestion(p, activo))
    }
    override suspend fun cambiarImpresorasPuesto(id: String, principal: String?, respaldo: String?) {
        val c = flujo.value
        check(c.puestos.any { it.id == id }) { "puesto que no existe: $id" }
        flujo.value = c.copy(puestos = c.puestos.map { if (it.id == id) it.copy(impresoraId = principal, respaldoId = respaldo) else it })
    }
    override suspend fun guardarFamilia(f: Familia) {
        val c = flujo.value
        val activa = c.familias.firstOrNull { it.familia.id == f.id }?.activa ?: true
        flujo.value = c.copy(familias = c.familias.filter { it.familia.id != f.id } + FamiliaGestion(f, activa))
    }
    override suspend fun activarPlato(id: String, activo: Boolean) {
        val c = flujo.value
        flujo.value = c.copy(platos = c.platos.map { if (it.producto.id == id) it.copy(activo = activo) else it })
    }
    override suspend fun activarFamilia(id: String, activa: Boolean) {
        val c = flujo.value
        flujo.value = c.copy(familias = c.familias.map { if (it.familia.id == id) it.copy(activa = activa) else it })
    }

    override suspend fun nombresFormato() = flujo.value.nombresFormato

    override suspend fun guardarNombreFormato(n: NombreFormato) {
        val c = flujo.value
        flujo.value = c.copy(
            nombresFormato = c.nombresFormato.filter { it.id != n.id } + n,
            platos = c.platos.map { pg ->
                pg.copy(producto = pg.producto.copy(formatos = pg.producto.formatos.map { if (it.nombreId == n.id) it.copy(nombre = n.nombre) else it }))
            },
        )
    }

    override suspend fun activarNombreFormato(id: String, activo: Boolean) {
        val c = flujo.value
        flujo.value = c.copy(nombresFormato = c.nombresFormato.map { if (it.id == id) it.copy(activo = activo) else it })
    }

    override suspend fun guardarPase(p: Pase) {
        val c = flujo.value
        flujo.value = c.copy(pases = (c.pases.filter { it.id != p.id } + p).sortedBy { it.orden })
    }

    override suspend fun activarPase(id: String, activo: Boolean) {
        val c = flujo.value
        flujo.value = c.copy(pases = c.pases.map { if (it.id == id) it.copy(activo = activo) else it })
    }
}

class FakeGestionSala(
    private val cuentas: FakeCuentas,
    zonas: List<Zona> = listOf(Ejemplos.INTERIOR, Ejemplos.BARRA),
    mesas: List<Mesa> = listOf(Ejemplos.I1),
) : GestionSalaRepository {
    val flujo = MutableStateFlow(SalaGestion(zonas.map { ZonaGestion(it, true) }, mesas.map { MesaGestion(it, true) }))

    override fun observar(): Flow<SalaGestion> = flujo
    override suspend fun sala(): SalaGestion = flujo.value

    override suspend fun insertarZona(z: Zona) {
        flujo.value = flujo.value.copy(zonas = flujo.value.zonas + ZonaGestion(z, true))
    }

    override suspend fun actualizarZona(z: Zona) {
        flujo.value = flujo.value.copy(
            zonas = flujo.value.zonas.map { if (it.zona.id == z.id) it.copy(zona = it.zona.copy(nombre = z.nombre, orden = z.orden)) else it },
        )
    }

    override suspend fun activarZona(id: String, activa: Boolean) {
        flujo.value = flujo.value.copy(zonas = flujo.value.zonas.map { if (it.zona.id == id) it.copy(activa = activa) else it })
    }

    override suspend fun insertarMesa(m: Mesa) {
        flujo.value = flujo.value.copy(mesas = flujo.value.mesas + MesaGestion(m, true))
    }

    override suspend fun actualizarMesa(m: Mesa) {
        val antes = flujo.value.mesa(m.id)?.mesa ?: throw ErrorCuenta.NoEncontrado("la mesa ${m.id}")
        flujo.value = flujo.value.copy(mesas = flujo.value.mesas.map { if (it.mesa.id == m.id) it.copy(mesa = m) else it })
        if (antes.nombre != m.nombre || antes.zonaId != m.zonaId) {
            cuentas.cuentas.value = cuentas.cuentas.value.mapValues { (_, c) ->
                if (c.mesaId == m.id && c.estado.viva) c.copy(mesaNombre = m.nombre, zonaId = m.zonaId, version = c.version + 1) else c
            }
        }
    }

    override suspend fun activarMesa(id: String, activa: Boolean) {
        flujo.value = flujo.value.copy(mesas = flujo.value.mesas.map { if (it.mesa.id == id) it.copy(activa = activa) else it })
    }
}

class FakeAlmacenPin : AlmacenPin {
    var pin: String? = null
    var estadoGuardado = EstadoPin()
    override suspend fun hayPin() = pin != null
    override suspend fun guardar(pin: String) { this.pin = pin }
    override suspend fun comprueba(pin: String) = this.pin == pin
    override suspend fun estado() = estadoGuardado
    override suspend fun guardarEstado(e: EstadoPin) { estadoGuardado = e }
    override suspend fun olvidar() { pin = null; estadoGuardado = EstadoPin() }
}

class FakeEmpleados : EmpleadosRepository {
    val flujo = MutableStateFlow(
        listOf(
            Empleado(SesionEncargado.ENCARGADO_ID, "Encargado", RolEmpleado.ENCARGADO),
            Empleado(SesionEncargado.CAMARERO_ID, "Camarero", RolEmpleado.CAMARERO),
        ),
    )
    val hashes = mutableMapOf<String, String>()
    override fun observar(): Flow<List<Empleado>> = flujo
    override suspend fun todos(): List<Empleado> = flujo.value
    override suspend fun empleado(id: String): Empleado? = flujo.value.firstOrNull { it.id == id }
    override suspend fun insertar(e: Empleado, pinHash: String) {
        check(flujo.value.none { it.id == e.id }) { "empleado repetido" }
        flujo.value = flujo.value + e.copy(tienePin = true)
        hashes[e.id] = pinHash
    }
    override suspend fun actualizar(e: Empleado) {
        flujo.value = flujo.value.map { if (it.id == e.id) e.copy(tienePin = it.tienePin) else it }
    }
    override suspend fun cambiarPin(id: String, pinHash: String) {
        hashes[id] = pinHash
        flujo.value = flujo.value.map { if (it.id == id) it.copy(tienePin = true) else it }
    }
    override suspend fun pinHash(id: String): String? = hashes[id]
}

/** Los tramos en memoria, con las mismas reglas de escritura que Room: cerrar un abierto y sustituir una vez. */
class FakeTramos : TramosRepository {
    val flujo = MutableStateFlow<List<Tramo>>(emptyList())

    private fun cambiar(id: String, cambio: (Tramo) -> Tramo) {
        flujo.value = flujo.value.map { if (it.id == id) cambio(it) else it }
    }

    override suspend fun insertar(t: Tramo) {
        check(flujo.value.none { it.id == t.id }) { "tramo repetido" }
        flujo.value = flujo.value + t
    }

    override suspend fun cerrar(id: String, salida: Long, relojSospechoso: Boolean) {
        check(flujo.value.any { it.id == id && it.abierto && !it.sustituido }) { "El tramo $id no está abierto" }
        cambiar(id) { it.copy(salida = salida, relojSospechoso = it.relojSospechoso || relojSospechoso) }
    }

    override suspend fun marcarSustituido(id: String) {
        check(flujo.value.any { it.id == id && !it.sustituido }) { "El tramo $id no existe o ya está sustituido" }
        cambiar(id) { it.copy(sustituido = true) }
    }

    override suspend fun tramo(id: String): Tramo? = flujo.value.firstOrNull { it.id == id }

    override suspend fun abierto(empleadoId: String): Tramo? =
        flujo.value.filter { it.empleadoId == empleadoId && it.abierto && !it.sustituido }.maxWithOrNull(compareBy<Tramo>({ it.entrada }, { it.id }))

    private fun delRango(l: List<Tramo>, empleadoId: String?, desde: LocalDate, hasta: LocalDate) =
        l.filter { !it.sustituido && it.jornada in desde..hasta && (empleadoId == null || it.empleadoId == empleadoId) }
            .sortedWith(compareBy<Tramo>({ it.entrada }, { it.id }))

    override suspend fun vigentes(empleadoId: String?, desde: LocalDate, hasta: LocalDate): List<Tramo> =
        delRango(flujo.value, empleadoId, desde, hasta)

    override suspend fun historial(id: String): List<Tramo> {
        val todos = flujo.value
        val dado = todos.firstOrNull { it.id == id } ?: return emptyList()
        val atras = generateSequence(dado) { t -> t.sustituyeA?.let { a -> todos.firstOrNull { it.id == a } } }.toList()
        val adelante = generateSequence(todos.firstOrNull { it.sustituyeA == dado.id }) { t -> todos.firstOrNull { it.sustituyeA == t.id } }.toList()
        return atras.asReversed() + adelante
    }

    override suspend fun ultimoTs(): Long? = flujo.value.maxOfOrNull { maxOf(it.entrada, it.salida ?: it.entrada, it.corregidoTs ?: it.entrada) }

    override fun observar(empleadoId: String?, desde: LocalDate, hasta: LocalDate): Flow<List<Tramo>> =
        flujo.map { delRango(it, empleadoId, desde, hasta) }
}

/** La carpeta Descargas: guarda lo que se escribe; [renombrar] imita el « (1)» que añade Android a un nombre repetido. */
class FakeDescargas : GuardarDescarga {
    data class Fichero(val nombre: String, val mime: String, val contenido: ByteArray)

    val ficheros = mutableListOf<Fichero>()
    var renombrar: (String) -> String = { it }

    /** Si no es null, lo lanza en lugar de guardar. */
    var fallo: Exception? = null

    /** Si no es null, se ejecuta al empezar a guardar (para mirar el estado o para detener el guardado). */
    var alGuardar: (suspend () -> Unit)? = null

    override suspend fun guardar(nombre: String, mime: String, contenido: ByteArray): String {
        alGuardar?.invoke()
        fallo?.let { throw it }
        val final = renombrar(nombre)
        ficheros += Fichero(final, mime, contenido)
        return final
    }
}

/** «cod:<pin>»: basta para comprobar que el caso guarda el hash y no el PIN. */
class FakeCodificadorPin : CodificadorPin {
    override fun codificar(pin: String) = "cod:$pin"
    override fun comprueba(pin: String, guardado: String) = guardado == "cod:$pin"
}

class FakeDispositivos : DispositivosRepository {
    val flujo = MutableStateFlow<List<Dispositivo>>(emptyList())
    val hashes = mutableMapOf<String, String>()
    override fun observar(): Flow<List<Dispositivo>> = flujo.map { l -> l.sortedWith(compareBy<Dispositivo> { !it.activo }.thenBy { it.creadoTs }) }
    override suspend fun dispositivo(id: String) = flujo.value.firstOrNull { it.id == id }
    /** Si no es null, lo lanza al buscar el token: una base que falla en el momento de comprobarlo. */
    @Volatile var falloAlBuscar: Exception? = null
    override suspend fun porTokenHash(hash: String): Dispositivo? {
        falloAlBuscar?.let { throw it }
        return hashes.entries.firstOrNull { it.value == hash }?.key?.let { dispositivo(it) }
    }
    override suspend fun insertar(d: Dispositivo, tokenHash: String) {
        check(flujo.value.none { it.id == d.id }) { "dispositivo repetido" }
        flujo.value = flujo.value + d
        hashes[d.id] = tokenHash
    }
    override suspend fun actualizar(d: Dispositivo) {
        flujo.value = flujo.value.map { if (it.id == d.id) d.copy(ultimoContactoTs = it.ultimoContactoTs) else it }
    }
    override suspend fun tocar(id: String, ts: Long) {
        flujo.value = flujo.value.map { if (it.id == id) it.copy(ultimoContactoTs = ts) else it }
    }
}

/** «secreto-1», «secreto-2»…: predecibles para los tests. */
class FakeSecretos : Secretos {
    private var n = 0
    override fun nuevo(bytes: Int) = "secreto-${++n}"
    override fun codigoCorto() = "K7M4Q2XP"
}

/** La contraseña de las copias y la «Última copia» en memoria. */
class FakeAlmacenCopias : AlmacenCopias {
    var clave: String? = null
    var ultimaCopia: UltimaCopia? = null
    override suspend fun hayContrasena() = clave != null
    override suspend fun contrasena() = clave
    override suspend fun guardarContrasena(contrasena: String) {
        clave = contrasena
    }
    override suspend fun ultima() = ultimaCopia
    override suspend fun apuntarUltima(copia: UltimaCopia) {
        ultimaCopia = copia
    }
    override suspend fun borrarUltima() {
        ultimaCopia = null
    }

    /** Lo que apuntó el arranque tras el cambio de base; se olvida al tomarlo. */
    var resultadoImportar: ResultadoImportar? = null
    override suspend fun tomarResultadoImportar(): ResultadoImportar? = resultadoImportar.also { resultadoImportar = null }
}

/**
 * La restauración: [vacia] y [copiaLeida] son lo que responde, [fallo] hace fallar [leer] y [falloAlPreparar]
 * [preparar]; [llamadas] apunta el orden de lo que se llama.
 */
class FakeRestauracion : Restauracion {
    var vacia = true
    var copiaLeida = CopiaLeida("copia-1", "mi-copia.ltcopia", 1_000L, Numeracion(100, 10, 3))
    var fallo: ErrorImportar? = null
    var falloAlPreparar: Exception? = null
    val llamadas = mutableListOf<String>()
    val leidas = mutableListOf<Pair<String, String>>()
    val preparadas = mutableListOf<Triple<CopiaLeida, Numeracion, List<EventoAuditoria>>>()
    val descartadas = mutableListOf<CopiaLeida>()
    var reinicios = 0
    /** Si hay una, la consulta de caja vacía espera a que se complete. */
    var puertaCajaVacia: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /** Si hay una, la lectura de la copia espera a que se complete (la copia se lee despacio). */
    var puertaLeer: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    override suspend fun cajaVacia(): Boolean {
        puertaCajaVacia?.await()
        return vacia
    }
    override suspend fun leer(origen: String, contrasena: String): CopiaLeida {
        llamadas += "leer"
        leidas += origen to contrasena
        puertaLeer?.await()
        fallo?.let { throw it }
        return copiaLeida
    }
    override suspend fun preparar(copia: CopiaLeida, escrita: Numeracion, eventos: List<EventoAuditoria>) {
        llamadas += "preparar"
        preparadas += Triple(copia, escrita, eventos)
        falloAlPreparar?.let { throw it }
    }
    override suspend fun descartar(copia: CopiaLeida) {
        llamadas += "descartar"
        descartadas += copia
    }
    override fun reiniciar() {
        llamadas += "reiniciar"
        reinicios++
    }
}

/** El temporal de una copia: [cerrado] dice si se borró. */
class FakeFicheroCopia(override val sha256: String = "sha-de-la-copia", val bytes: ByteArray = byteArrayOf(1, 2, 3)) : FicheroCopia {
    var cerrado = false
        private set
    override fun abrir(): java.io.InputStream = bytes.inputStream()
    override fun close() {
        cerrado = true
    }
}

/** La foto cifrada: recuerda con qué contraseñas se pidió, los temporales que dio y puede fallar. */
class FakeFotoCifrada : FotoCifrada {
    val contrasenas = mutableListOf<String>()
    val ficheros = mutableListOf<FakeFicheroCopia>()
    var fallo: Exception? = null
    override suspend fun crear(contrasena: String): FicheroCopia {
        contrasenas += contrasena
        fallo?.let { throw it }
        return FakeFicheroCopia().also { ficheros += it }
    }
}

/**
 * El destino: guarda lo escrito por URI. [falloAlEscribir] lanza sin escribir nada, [shaLeido] hace que lo releído
 * no coincida con lo escrito, [nombreReal] es el que dejó el encargado en «Guardar como» (null = no se sabe),
 * [falloAlNombrar] hace fallar [nombre], [borrados] apunta cada [borrar] y [falloAlBorrar] lo hace fallar. Borrar quita lo escrito en ese destino.
 */
class FakeDestinoCopia : DestinoCopia {
    val escritos = mutableMapOf<String, String>()
    var falloAlEscribir: Exception? = null
    var shaLeido: String? = null
    var nombreReal: String? = null
    override suspend fun escribir(destino: String, copia: FicheroCopia) {
        alEscribir?.invoke()
        falloAlEscribir?.let { throw it }
        escritos[destino] = copia.sha256
    }
    override suspend fun sha256(destino: String) = shaLeido ?: escritos.getValue(destino)
    var falloAlNombrar: Exception? = null
    override suspend fun nombre(destino: String): String? {
        falloAlNombrar?.let { throw it }
        return nombreReal
    }
    val borrados = mutableListOf<String>()
    var falloAlBorrar: Exception? = null

    /** Algo que hacer al escribir (p. ej. cancelar la corrutina), antes de [falloAlEscribir]. */
    var alEscribir: (suspend () -> Unit)? = null

    /** Como un borrado real suspendible: comprueba la cancelación antes de borrar. */
    var borrarCooperativo = false
    override suspend fun borrar(destino: String) {
        if (borrarCooperativo) currentCoroutineContext().ensureActive()
        borrados += destino
        falloAlBorrar?.let { throw it }
        escritos.remove(destino)
    }
}

/** Quien opera en la tablet, cambiable en mitad de una prueba: el encargado de partida. */
class QuienCambiable(var actor: Actor = Ejemplos.ACTOR) : QuienOpera {
    override fun actor(): Actor = actor
}

/** La última señal en memoria: [senal] es lo guardado y [guardadas] apunta cada [guardar] de la prueba. */
class FakeAlmacenSenal : AlmacenSenal {
    var senal: Senal? = null
    val guardadas = mutableListOf<Senal>()
    var falloAlLeer: Exception? = null
    var falloAlGuardar: Exception? = null
    override fun leer(): Senal? {
        falloAlLeer?.let { throw it }
        return senal
    }
    override fun guardar(senal: Senal) {
        falloAlGuardar?.let { throw it }
        this.senal = senal
        guardadas += senal
    }
}

/** El arranque de la tablet: su número (null = Android no lo da) y la hora a la que se encendió. */
class FakeDatosDeArranque(var numero: Int? = 1, var encendida: Long = Ejemplos.T0) : DatosDeArranque {
    override fun numero(): Int? = numero
    override fun encendida(): Long = encendida
}

/**
 * Todos los casos de uso cableados con los fakes, como lo hará Hilt con Room. [quien] es quien opera en la
 * tablet: el encargado, como hacía el actor fijo; una prueba puede pasar otro (o uno sin nadie identificado).
 */
class Escenario(val catalogo: FakeCatalogo = FakeCatalogo(), val quien: QuienOpera = QuienOpera { Ejemplos.ACTOR }) {
    val tx = FakeTransaccion()
    val reloj = FakeReloj()
    val ids = FakeIds()
    val cuentas = FakeCuentas(catalogo)
    val ventas = FakeVentas()
    val turnos = FakeTurnos()
    val auditoria = FakeAuditoria()
    val actor = Ejemplos.ACTOR
    val zona: ZoneId = ZoneId.of("Europe/Madrid")
    val calendario = FakeCalendario()
    val agotados = FakeAgotados()
    val ofertas = FakeOfertas()
    val ajustes = FakeAjustes()
    val gestionCarta = FakeGestionCarta(catalogo)
    val gestionSala = FakeGestionSala(cuentas)
    val almacenPin = FakeAlmacenPin()
    val sesion = SesionEncargado(reloj, actor)
    val empleados = FakeEmpleados()
    val codificadorPin = FakeCodificadorPin()
    val dispositivos = FakeDispositivos()
    val secretos = FakeSecretos()
    val emparejamientos = Emparejamientos()
    val sesionesLan = SesionesLan()
    val tramos = FakeTramos()
    val clientes = FakeCuentasCliente()
    val jornada = JornadaDeNegocio(ajustes, reloj, zona)
    val trabajos = FakeTrabajos()
    val stock = FakeStock()
    val maestrosStock = FakeMaestrosStock()
    val escandallos = FakeEscandallos()
    val recuentos = FakeRecuentos()
    val cadenaFiscal = FakeCadenaFiscal()
    val numerosOperacion = FakeNumerosOperacion()
    val intentos = FakeIntentosCobro()
    val sinCobroTarjeta = ExigirSinCobroTarjeta(intentos)
    val almacenCopias = FakeAlmacenCopias()
    val fotoCifrada = FakeFotoCifrada()
    val destinoCopia = FakeDestinoCopia()
    val restauracion = FakeRestauracion()
    val almacenSenal = FakeAlmacenSenal()
    val arranque = FakeDatosDeArranque()
    val vigia = VigiaApagado(almacenSenal, arranque, tx, auditoria, reloj, ids)

    /** La carta con el coste de los formatos con escandallo ya calculado, como la inyecta Hilt. */
    val catalogoConCostes = CatalogoConCostes(catalogo, escandallos, stock)

    init {
        // Como en Room: si falla la transacción, ventas, cuentas, libro de clientes, trabajos, stock, escandallos,
        // recuentos, números de operación e intentos de cobro con tarjeta vuelven atrás.
        tx.participan(ventas, cuentas, clientes, trabajos, stock, maestrosStock, escandallos, recuentos, numerosOperacion, intentos)
    }

    val editor = EditorCuenta(tx, cuentas, trabajos, FakeIds("pj"), sinCobroTarjeta)
    val impresoras = FakeImpresoras()

    val abrirMesa = AbrirCuentaMesa(tx, catalogo, cuentas, reloj, ids, quien)
    val abrirBarra = AbrirCuentaBarra(catalogo, cuentas, reloj, ids, quien)
    val disponibles = Disponibles(catalogo, calendario, agotados, ofertas, reloj, zona)
    val marcarAgotado = MarcarAgotado(tx, agotados, ajustes, sesion, auditoria, reloj, ids, zona)
    val quitarAgotado = QuitarAgotado(tx, agotados, ajustes, sesion, auditoria, reloj, ids)
    val ofrecerHoy = OfrecerHoy(tx, gestionCarta, ofertas, sesion, auditoria, reloj, ids, zona)
    val dejarDeOfrecer = DejarDeOfrecer(tx, ofertas, sesion, auditoria, reloj, ids)
    val anadir = AnadirLinea(editor, catalogoConCostes, disponibles, auditoria, reloj, ids, quien)
    val anotar = AnotarLinea(editor)
    val cambiarCantidad = CambiarCantidad(editor, catalogo, disponibles, auditoria, reloj, ids, quien)
    val enviar = EnviarComanda(editor, catalogo, reloj, ids, quien)
    val enviarDesdeComandera = EnviarDesdeComandera(tx, cuentas, catalogoConCostes, disponibles, trabajos, auditoria, reloj, ids, sinCobroTarjeta)
    val marchar = MarcharPase(editor, reloj, ids, quien)
    val servir = MarcarServida(editor)
    val precuenta = PedirPrecuenta(editor, impresoras, ajustes, trabajos, reloj, ids, quien)
    val autorizar = AutorizarEncargado(almacenPin, sesion, auditoria, reloj, ids)
    val comprobarPin = ComprobarPinEmpleado(empleados, codificadorPin, autorizar, sesionesLan, jornada, auditoria, reloj, ids)
    val sesionTablet = SesionTablet(comprobarPin, empleados, jornada, sesion, auditoria, reloj, ids, actor)
    val fichar = Fichar(tx, tramos, comprobarPin, jornada, ventas, auditoria, reloj, ids, actor)
    val estadoFichaje = EstadoFichaje(tramos, jornada)
    val cambiosDeTramo = CambiosDeTramo(tramos, empleados, jornada, sesion, auditoria, reloj, zona, ids)
    val corregirTramo = CorregirTramo(tx, cambiosDeTramo)
    val anularTramo = AnularTramo(tx, cambiosDeTramo)
    val anadirTramo = AnadirTramo(tx, empleados, cambiosDeTramo)
    val consultarTramos = ConsultarTramos(tramos)
    val descargas = FakeDescargas()
    val exigirPermiso = ExigirPermiso(autorizar, ajustes)
    val mermaDeAnulacion = MermaDeAnulacion(stock, escandallos, catalogo, ids)
    val anularLinea = AnularLinea(editor, catalogo, auditoria, reloj, ids, quien, exigirPermiso, jornada, mermaDeAnulacion)
    val invitar = Invitar(editor, auditoria, reloj, ids, quien, exigirPermiso)
    val anularCuenta = AnularCuenta(editor, catalogo, auditoria, reloj, ids, quien, exigirPermiso, jornada, mermaDeAnulacion)
    val emisores = FakeEmisores()
    val exigirTurno = ExigirTurno(turnos, ajustes, reloj, zona)
    val descontarVenta = DescontarVenta(stock, escandallos, ids)
    val cobrar = CobrarEnEfectivo(tx, cuentas, ventas, emisores, trabajos, impresoras, ajustes, exigirTurno, reloj, ids, quien, exigirPermiso, auditoria, descontarVenta, sinCobroTarjeta)
    val cobrarConTarjetaManual = CobrarConTarjetaManual(tx, cuentas, ventas, emisores, trabajos, exigirTurno, reloj, ids, quien, exigirPermiso, auditoria, descontarVenta, numerosOperacion, sinCobroTarjeta)
    val cerrarConTarjeta = CerrarConTarjeta(cuentas, ventas, emisores, trabajos, turnos, descontarVenta, intentos, auditoria, ids)
    val salud = SaludImpresoras()
    val abrirCajon = AbrirCajon(tx, impresoras, ajustes, trabajos, salud, auditoria, exigirPermiso, exigirTurno, reloj, ids, quien)
    val abrirTurno = AbrirTurno(tx, turnos, ajustes, auditoria, reloj, zona, ids, quien)
    val registrarMovimiento = RegistrarMovimiento(tx, turnos, exigirTurno, exigirPermiso, trabajos, impresoras, ajustes, auditoria, reloj, ids, quien)
    val pedirInformeX = PedirInformeX(tx, exigirPermiso, exigirTurno, trabajos, impresoras, ajustes, auditoria, reloj, ids, quien)
    val prepararCierre = PrepararCierre(turnos, ventas, cuentas, clientes)
    val cerrarTurno = CerrarTurno(tx, turnos, ventas, exigirPermiso, trabajos, impresoras, ajustes, auditoria, catalogo, cuentas, emisores, empleados, clientes, numerosOperacion, intentos, reloj, zona, ids, quien)
    val reimprimirCierre = ReimprimirCierre(tx, trabajos, impresoras, ajustes, auditoria, turnos, reloj, ids, quien, exigirPermiso)
    val observarCaja = ObservarCaja(turnos, ajustes, reloj, zona)
    val cambiarAjustesCaja = CambiarAjustesCaja(tx, ajustes, sesion, auditoria, reloj, ids)
    val cambiarAjustesPermisos = CambiarAjustesPermisos(tx, ajustes, sesion, sesionTablet, auditoria, reloj, ids)
    val reimprimir = Reimprimir(tx, ventas, impresoras, ajustes, trabajos, auditoria, reloj, ids, quien, exigirPermiso)
    val sinImprimir = ConsultarSinImprimir(trabajos, impresoras, catalogo, ajustes, cuentas, ventas, reloj)
    val reimprimirFallido = ReimprimirFallido(tx, trabajos, sinImprimir, reloj)
    val consultarCopias = ConsultarCopias(almacenCopias, sesion, ajustes)
    val fijarContrasenaCopias = FijarContrasenaCopias(almacenCopias, sesion)
    val exportarCopia = ExportarCopia(almacenCopias, fotoCifrada, destinoCopia, tx, sesion, auditoria, reloj, ids, ajustes)
    val avisoCopiaTrasCierre = AvisoCopiaTrasCierre(almacenCopias, reloj, quien, ajustes)
    /** La base no tiene nada del bar; con [almacenPin] vacío, la caja está sin estrenar. */
    var sinDatos = false
    val sinEstrenar = SinEstrenar(almacenPin, CajaSinDatos { sinDatos })
    val permisoImportar = PermisoImportar(sesion, sinEstrenar, ajustes)
    val puedeImportar = PuedeImportar(restauracion, permisoImportar)
    val leerCopia = LeerCopia(restauracion, permisoImportar)
    val importarCopia = ImportarCopia(restauracion, almacenCopias, permisoImportar, reloj, ids)
    val descartarCopia = DescartarCopia(restauracion)
    val tomarResultadoImportar = TomarResultadoImportar(almacenCopias, permisoImportar)
    val impresion = FakePrinterPort()
    val exportarFichajes = ExportarFichajes(tx, tramos, empleados, jornada, trabajos, impresoras, ajustes, descargas, sesion, auditoria, reloj, zona, ids)
    val altaCliente = AltaCliente(tx, clientes, sesion, auditoria, reloj, ids)
    val altaClienteAlFiar = AltaClienteAlFiar(tx, clientes, quien, exigirPermiso, auditoria, reloj, ids)
    val consultarClientes = ConsultarClientes(clientes)
    val detalleFiado = ConsultarDetalleFiado(clientes, ventas, cuentas, empleados)
    val imprimirDetalleFiado = ImprimirDetalleFiado(detalleFiado, clientes, trabajos, impresoras, ajustes, emisores, reloj, ids, quien)
    val saldarCliente = SaldarCliente(tx, clientes, trabajos, impresoras, ajustes, emisores, empleados, exigirTurno, reloj, ids, quien, exigirPermiso, auditoria, numerosOperacion, ventas)
    val cobrosConTarjeta = CobrosConTarjeta(turnos, ventas, clientes, numerosOperacion, intentos)
    /** Los cobros que esperan al datáfono: uno para todos los [cobrosTarjeta] del escenario, como el de Hilt. */
    val esperasDatafono = EsperasDatafono()
    val resolverCobroTarjeta = ResolverCobroTarjeta(tx, intentos, cerrarConTarjeta, numerosOperacion, esperasDatafono, reloj, ids, quien, exigirPermiso, auditoria)
    val pendientesTarjeta = PendientesTarjetaDelTurno(turnos, intentos, cuentas, esperasDatafono, auditoria)
    val anadirNumeroOperacion = AnadirNumeroOperacion(tx, ventas, clientes, numerosOperacion, auditoria, reloj, ids, quien, exigirPermiso, intentos)
    val reimprimirJustificante = ReimprimirJustificante(tx, clientes, trabajos, impresoras, ajustes, auditoria, reloj, ids, quien, exigirPermiso)
    val cobrarACuenta = CobrarACuenta(tx, cuentas, clientes, ventas, emisores, trabajos, exigirTurno, reloj, ids, quien, exigirPermiso, auditoria, descontarVenta, sinCobroTarjeta)
    val bajaCliente = BajaCliente(tx, clientes, sesion, auditoria, reloj, ids)
    val recuperarCliente = RecuperarCliente(tx, clientes, sesion, auditoria, reloj, ids)
    val renombrarCliente = RenombrarCliente(tx, clientes, sesion, auditoria, reloj, ids)
    val anonimizarCliente = AnonimizarCliente(tx, clientes, sesion, auditoria, reloj, ids)
    val codificador = FakeCodificador()
    val personal = CasosPersonal(
        ConsultarEmpleados(empleados, jornada),
        AltaEmpleado(tx, empleados, codificadorPin, jornada, sesion, auditoria, reloj, FakeIds("emp")),
        CambiarPinEmpleado(tx, empleados, codificadorPin, sesion, auditoria, reloj, ids),
        BajaEmpleado(tx, empleados, sesion, sesionTablet, auditoria, reloj, ids),
        RecuperarEmpleado(tx, empleados, sesion, auditoria, reloj, ids),
        CambiarVigencia(tx, empleados, sesion, auditoria, reloj, ids),
        fichar,
        estadoFichaje,
        jornada,
    )

    /** Da de alta una impresora de caja y la deja configurada, para poder pedir precuentas. */
    suspend fun configurarCaja(activa: Boolean = true, conCajon: Boolean = true) {
        impresoras.insertar(Impresora("imp-caja", "Caja", "192.168.1.50", columnas = 48, tieneCajon = conCajon, activa = activa, creadaTs = Ejemplos.T0))
        ajustes.guardar(Ajuste.IMPRESORA_CAJA, "imp-caja")
    }

    suspend fun cuenta(id: String): Cuenta = cuentas.cuenta(id)!!

    /** El cobro con tarjeta integrado con [datafono] (null = sin datáfono); sus cobros corren en [alcance]. */
    fun cobrosTarjeta(datafono: CardPaymentPort?, alcance: CoroutineScope) = CobrosTarjeta(
        tx, cuentas, intentos, cerrarConTarjeta, exigirTurno, reloj, ids, quien, exigirPermiso, auditoria,
        { datafono }, emisores, actor, esperasDatafono, alcance,
    )
}

/** Hace [bloque] con la sesión del encargado abierta, y la deja como estaba (abierta o cerrada). */
suspend fun <T> Escenario.comoEncargado(bloque: suspend () -> T): T {
    val abierta = sesion.activa()
    if (!abierta) sesion.abrir()
    try {
        return bloque()
    } finally {
        if (!abierta) sesion.cerrar()
    }
}

/** Da de alta un cliente como lo hace el encargado en Gestión, sin cambiar la sesión de la prueba. */
suspend fun Escenario.nuevoCliente(nombre: String, apodo: String? = null): CuentaCliente =
    comoEncargado { altaCliente(nombre, apodo) }

/**
 * Abre un turno de la jornada actual directamente en el repositorio, sin pasar por `AbrirTurno`:
 * no deja evento en el Registro ni toca nada más. Para las pruebas que cobran o abren el cajón
 * y no tratan de la caja.
 */
suspend fun Escenario.abrirCaja(fondo: Cents = Cents.ZERO): Turno {
    val ts = reloj.ahora()
    val jornada = jornadaDe(ts, leerHora(ajustes.valor(Ajuste.INICIO_JORNADA)), zona)
    val turno = Turno("turno-prueba-$ts", jornada, ts, actor.empleadoId, fondo, null, null, null)
    check(turnos.abrir(turno)) { "Ya hay una caja abierta" }
    return turno
}
