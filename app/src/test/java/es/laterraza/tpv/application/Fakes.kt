package es.laterraza.tpv.application

import es.laterraza.tpv.application.cuenta.AbrirCuentaBarra
import es.laterraza.tpv.application.cuenta.AbrirCuentaMesa
import es.laterraza.tpv.application.cuenta.AnadirLinea
import es.laterraza.tpv.application.cuenta.AnotarLinea
import es.laterraza.tpv.application.cuenta.AnularCuenta
import es.laterraza.tpv.application.cuenta.AnularLinea
import es.laterraza.tpv.application.cuenta.CambiarCantidad
import es.laterraza.tpv.application.cuenta.CobrarEnEfectivo
import es.laterraza.tpv.application.cuenta.EditorCuenta
import es.laterraza.tpv.application.cuenta.EnviarComanda
import es.laterraza.tpv.application.cuenta.Invitar
import es.laterraza.tpv.application.cuenta.MarcarServida
import es.laterraza.tpv.application.cuenta.MarcharPase
import es.laterraza.tpv.application.cuenta.PedirPrecuenta
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

// Fakes en memoria. No deshacen nada si falla una transacción: eso se prueba
// contra Room en RepositoriosRoomTest. Aquí se prueban las reglas.

class FakeTransaccion : Transaccion {
    override suspend fun <T> ejecutar(bloque: suspend () -> T): T = bloque()
}

class FakeReloj(var ts: Long = Ejemplos.T0) : Clock {
    override fun ahora(): Long = ts
    override fun inicioDelDia(ts: Long): Long = ts - ts % 86_400_000L
}

class FakeIds : IdGenerator {
    private var n = 0
    override fun nuevo(): String = "id-${++n}"
}

class FakeCatalogo(
    productos: List<Producto> = listOf(Ejemplos.CANA, Ejemplos.ENSALADA, Ejemplos.SECRETO),
    private val zonas: List<Zona> = listOf(Ejemplos.INTERIOR, Ejemplos.BARRA),
    private val mesas: List<Mesa> = listOf(Ejemplos.I1),
    private val pases: Map<String, Pase> = Ejemplos.PASES,
    private val puestos: Map<String, Puesto> = Ejemplos.PUESTOS,
    private val motivos: List<MotivoAnulacion> = Ejemplos.MOTIVOS,
) : CatalogRepository {
    private val carta = Carta(
        familias = productos.map { it.familiaId }.distinct().mapIndexed { i, f -> Familia(f, f, i) },
        productos = productos,
        notas = emptyList(),
    )

    override fun observarCarta(): Flow<Carta> = MutableStateFlow(carta)
    override fun observarSala(): Flow<PlanoSala> = MutableStateFlow(PlanoSala(zonas, mesas))
    override suspend fun mesa(id: String) = mesas.firstOrNull { it.id == id }
    override suspend fun producto(id: String) = carta.productos.firstOrNull { it.id == id }
    override suspend fun pases() = pases
    override suspend fun puestos() = puestos
    override suspend fun motivoAnulacion(id: String) = motivos.firstOrNull { it.id == id }
    override suspend fun motivosAnulacion() = motivos
    override suspend fun zonaBarra() = zonas.firstOrNull { !it.tieneMesas }
}

class FakeCuentas(private val catalogo: CatalogRepository? = null) : OrderRepository {
    val cuentas = MutableStateFlow<Map<String, Cuenta>>(emptyMap())
    val comandas = mutableListOf<ComandaPuesto>()

    override fun observarAbiertas(): Flow<List<Cuenta>> =
        cuentas.map { m -> m.values.filter { it.estado.viva }.sortedBy { it.abiertaTs } }

    override fun observarCuenta(id: String): Flow<Cuenta?> = cuentas.map { it[id] }
    override suspend fun cuenta(id: String) = cuentas.value[id]
    override suspend fun abiertaDeMesa(mesaId: String) =
        cuentas.value.values.firstOrNull { it.mesaId == mesaId && it.estado.viva }

    override suspend fun insertar(cuenta: Cuenta) {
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
}

class FakeVentas : SaleRepository {
    val ventas = mutableMapOf<String, Venta>()
    private val siguiente = mutableMapOf("T" to 1L)

    override suspend fun siguienteNumero(serieId: String): Long {
        val n = siguiente[serieId] ?: throw ErrorCuenta.NoEncontrado("la serie $serieId")
        siguiente[serieId] = n + 1
        return n
    }

    override suspend fun registrar(venta: Venta) {
        ventas[venta.id] = venta
    }

    override suspend fun venta(id: String) = ventas[id]
}

class FakeAuditoria : AuditLog {
    val eventos = mutableListOf<EventoAuditoria>()
    override suspend fun registrar(evento: EventoAuditoria) {
        eventos += evento
    }

    override suspend fun eventosDe(tipoEntidad: String, entidadId: String) =
        eventos.filter { it.tipoEntidad == tipoEntidad && it.entidadId == entidadId }
}

/** Todos los casos de uso cableados con los fakes, como lo hará Hilt con Room. */
class Escenario(val catalogo: FakeCatalogo = FakeCatalogo()) {
    val tx = FakeTransaccion()
    val reloj = FakeReloj()
    val ids = FakeIds()
    val cuentas = FakeCuentas(catalogo)
    val ventas = FakeVentas()
    val auditoria = FakeAuditoria()
    val actor = Ejemplos.ACTOR
    val editor = EditorCuenta(tx, cuentas)

    val abrirMesa = AbrirCuentaMesa(tx, catalogo, cuentas, reloj, ids, actor)
    val abrirBarra = AbrirCuentaBarra(catalogo, cuentas, reloj, ids, actor)
    val anadir = AnadirLinea(editor, catalogo, auditoria, reloj, ids, actor)
    val anotar = AnotarLinea(editor)
    val cambiarCantidad = CambiarCantidad(editor, auditoria, reloj, ids, actor)
    val enviar = EnviarComanda(editor, catalogo, reloj, ids, actor)
    val marchar = MarcharPase(editor, reloj, ids, actor)
    val servir = MarcarServida(editor)
    val precuenta = PedirPrecuenta(editor, reloj)
    val anularLinea = AnularLinea(editor, catalogo, auditoria, reloj, ids, actor)
    val invitar = Invitar(editor, auditoria, reloj, ids, actor)
    val anularCuenta = AnularCuenta(editor, catalogo, auditoria, reloj, ids, actor)
    val cobrar = CobrarEnEfectivo(tx, cuentas, ventas, reloj, ids, actor)

    suspend fun cuenta(id: String): Cuenta = cuentas.cuenta(id)!!
}
