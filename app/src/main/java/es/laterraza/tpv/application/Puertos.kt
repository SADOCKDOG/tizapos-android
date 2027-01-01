package es.laterraza.tpv.application

import es.laterraza.tpv.domain.carta.Agotado
import es.laterraza.tpv.domain.carta.Calendario
import es.laterraza.tpv.domain.carta.Carta
import es.laterraza.tpv.domain.carta.Familia
import es.laterraza.tpv.domain.carta.Franja
import es.laterraza.tpv.domain.carta.OfertaDelDia
import es.laterraza.tpv.domain.carta.NombreFormato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.ComandaPuesto
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.fiscal.RegistroEncadenado
import es.laterraza.tpv.domain.gestion.EstadoPin
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.PlanoSala
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.SalaGestion
import es.laterraza.tpv.domain.sala.Zona
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.flow.Flow

// Puertos de la aplicación. Los declara este paquete y los implementa data/:
// así application/ no sabe nada de Room y se puede llevar tal cual al Core de
// Windows. Flow es de kotlinx.coroutines, que también existe fuera de Android.

/**
 * Todo lo que se escribe dentro de [ejecutar] se guarda junto o no se guarda.
 * Una excepción dentro del bloque lo deshace todo.
 */
interface Transaccion {
    suspend fun <T> ejecutar(bloque: suspend () -> T): T
}

interface Clock {
    /** Epoch millis UTC. */
    fun ahora(): Long

    /** Comienzo del día natural de [ts] en la zona del bar. */
    fun inicioDelDia(ts: Long): Long
}

interface IdGenerator {
    fun nuevo(): String
}

/** El [CatalogRepository] que deja los costes como están escritos, para quien no los usa. */
const val SIN_COSTES = "sinCostes"

interface CatalogRepository {
    fun observarCarta(): Flow<Carta>
    fun observarSala(): Flow<PlanoSala>
    suspend fun mesa(id: String): Mesa?
    suspend fun producto(id: String): Producto?
    suspend fun familia(id: String): Familia?
    suspend fun pases(): Map<String, Pase>
    /** Todos, también los de baja: una línea que espera puede ser de un pase de baja. */
    fun observarPases(): Flow<Map<String, Pase>>
    suspend fun puestos(): Map<String, Puesto>
    suspend fun motivoAnulacion(id: String): MotivoAnulacion?
    suspend fun motivosAnulacion(): List<MotivoAnulacion>
    suspend fun zonaBarra(): Zona?
}

interface OrderRepository {
    /** Cuentas ABIERTA o PRECUENTA, con sus líneas. */
    fun observarAbiertas(): Flow<List<Cuenta>>
    fun observarCuenta(id: String): Flow<Cuenta?>
    suspend fun cuenta(id: String): Cuenta?
    suspend fun abiertaDeMesa(mesaId: String): Cuenta?

    /** Falla con `ErrorCuenta.MesaOcupada` si la mesa ya tiene una cuenta viva. */
    suspend fun insertar(cuenta: Cuenta)

    /**
     * Guarda la cuenta y sus líneas si en la base sigue en [versionEsperada].
     * Si no, falla con `ErrorCuenta.CuentaModificada`.
     */
    suspend fun actualizar(cuenta: Cuenta, versionEsperada: Long)

    /** Guarda las comandas; el número del día por puesto lo pone el repositorio. */
    suspend fun insertarComandas(comandas: List<ComandaPuesto>)

    /** Cuentas ABIERTA o PRECUENTA con sus líneas, leídas una vez (para las reglas de baja). */
    suspend fun abiertas(): List<Cuenta>

    /** Id de la cuenta a la que pertenece la línea [lineaId], esté viva o cerrada; null si no existe. */
    suspend fun cuentaDeLinea(lineaId: String): String?

    /** Quién abrió cada una de [cuentaIds] (id de cuenta → id de empleado), vivas o cerradas, leídas de una vez. Las que no existen no salen. */
    suspend fun quienAbrio(cuentaIds: Collection<String>): Map<String, String>
}

interface SaleRepository {
    /**
     * Reserva el siguiente número de la serie. Solo tiene sentido dentro de una
     * [Transaccion]: si la venta no llega a guardarse, el número vuelve atrás y
     * la serie no tiene huecos.
     */
    suspend fun siguienteNumero(serieId: String): Long
    suspend fun registrar(venta: Venta)
    suspend fun venta(id: String): Venta?

    /** Hora de la última venta registrada, si hay alguna. */
    suspend fun ultimaVentaTs(): Long?

    /** Las ventas con `desde <= ts < hasta`, de la más reciente a la más antigua. */
    suspend fun ventasEntre(desde: Long, hasta: Long): List<Venta>

    /** Como [ventasEntre], pero solo las completadas: las mismas que cuenta el Z ([ventasDelTurno]). */
    suspend fun completadasEntre(desde: Long, hasta: Long): List<Venta>

    /** Las ventas completadas del turno, de la más antigua a la más reciente. */
    suspend fun ventasDelTurno(turnoId: String): List<Venta>
}

/** Versiones de los datos fiscales del bar; nunca se cambian ni se borran. */
interface EmisorRepository {
    /** El vigente (la versión más reciente) o null si aún no hay datos. */
    fun observar(): Flow<Emisor?>
    suspend fun vigente(): Emisor?
    suspend fun insertar(e: Emisor)
    /** Cualquier versión, también las antiguas: la usa el ticket de una venta pasada. */
    suspend fun emisor(id: String): Emisor?
}

/**
 * Lectura de la cadena fiscal de ensayo (fase 8). La escribe `SaleRepository.registrar` con cada venta; aquí
 * solo se lee, para comprobarla y resumirla.
 */
interface CadenaFiscalRepository {
    /** Todos los registros, en el orden de la cadena. */
    suspend fun registros(): List<RegistroEncadenado>

    /** Ventas posteriores al primer registro que no tienen el suyo. */
    suspend fun ventasSinRegistro(): Int

    suspend fun resumen(): ResumenCadena
}

/** [ultimoTs]: hora de la venta del último registro. Sin registros, todo nulo y 0. */
data class ResumenCadena(val registros: Int, val primerTicket: String?, val ultimoTicket: String?, val ultimoTs: Long?)

interface AuditLog {
    suspend fun registrar(evento: EventoAuditoria)
    suspend fun eventosDe(tipoEntidad: String, entidadId: String): List<EventoAuditoria>

    /** Los últimos [limite] eventos, del más reciente al más antiguo. */
    suspend fun recientes(limite: Int): List<EventoAuditoria>

    /**
     * La **única** escritura sobre eventos ya guardados, para el derecho de supresión (RGPD): quita las [claves] de
     * los datos de los eventos de la entidad ([tipoEntidad], [entidadId]). Cada evento sigue existiendo con su id,
     * su fecha, su autor y su tipo; solo pierde esos datos personales. Se llama dentro de la transacción que
     * anonimiza, y ese caso de uso deja su propio evento. Devuelve cuántos eventos ha cambiado.
     */
    suspend fun quitarDatosPersonales(tipoEntidad: String, entidadId: String, claves: Set<String>): Int
}

/** Evento de auditoría. Solo se añaden; nunca se cambian ni se borran, salvo [AuditLog.quitarDatosPersonales]. */
data class EventoAuditoria(
    val id: String,
    val ts: Long,
    val empleadoId: String,
    val dispositivoId: String,
    val tipo: String,
    val tipoEntidad: String,
    val entidadId: String,
    val motivo: String?,
    val datos: Map<String, String>,
)

object TipoEvento {
    const val CAJA_ABIERTA = "SHIFT_OPENED"
    const val MOVIMIENTO_CAJA = "CASH_MOVEMENT"
    const val INFORME_X = "X_REPORT"
    const val CAJA_CERRADA = "SHIFT_CLOSED"
    const val CIERRE_REIMPRESO = "Z_REPRINTED"
    const val LINEA_ANULADA = "LINEA_ANULADA"
    const val CUENTA_ANULADA = "CUENTA_ANULADA"
    const val INVITACION = "INVITACION"
    const val PRECUENTA_REABIERTA = "PRECUENTA_REABIERTA"
    const val CANTIDAD_CAMBIADA = "CANTIDAD_CAMBIADA"
    const val PRODUCTO_CREADO = "PRODUCT_CREATED"
    const val PRODUCTO_CAMBIADO = "PRODUCT_UPDATED"
    const val PRODUCTO_BAJA = "PRODUCT_DEACTIVATED"
    const val PRODUCTO_RECUPERADO = "PRODUCT_REACTIVATED"
    const val FAMILIA_CREADA = "FAMILY_CREATED"
    const val FAMILIA_CAMBIADA = "FAMILY_UPDATED"
    const val FAMILIA_BAJA = "FAMILY_DEACTIVATED"
    const val FAMILIA_RECUPERADA = "FAMILY_REACTIVATED"
    const val NOMBRE_FORMATO_CREADO = "FORMAT_NAME_CREATED"
    const val NOMBRE_FORMATO_CAMBIADO = "FORMAT_NAME_UPDATED"
    const val NOMBRE_FORMATO_BAJA = "FORMAT_NAME_DEACTIVATED"
    const val NOMBRE_FORMATO_RECUPERADO = "FORMAT_NAME_REACTIVATED"
    const val FRANJA_GUARDADA = "SLOT_SAVED"
    const val NO_DISPONIBLES_CAMBIADOS = "SLOT_UNAVAILABLE_CHANGED"
    const val AGOTADO_MARCADO = "SOLD_OUT_MARKED"
    const val AGOTADO_QUITADO = "SOLD_OUT_CLEARED"
    const val OFRECIDO_HOY = "OFFERED_TODAY"
    const val OFERTA_RETIRADA = "OFFER_WITHDRAWN"
    const val AJUSTE_CAMBIADO = "SETTING_CHANGED"
    const val PIN_CREADO = "PIN_CREATED"
    const val PIN_CAMBIADO = "PIN_CHANGED"
    const val PIN_FALLIDO = "PIN_FAILED"
    const val PIN_BORRADO = "PIN_RESET"
    const val ZONA_CREADA = "AREA_CREATED"
    const val ZONA_CAMBIADA = "AREA_UPDATED"
    const val ZONA_MOVIDA = "AREA_REORDERED"
    const val ZONA_BAJA = "AREA_DEACTIVATED"
    const val ZONA_RECUPERADA = "AREA_REACTIVATED"
    const val MESA_CREADA = "TABLE_CREATED"
    const val MESA_CAMBIADA = "TABLE_UPDATED"
    const val MESA_MOVIDA = "TABLE_REORDERED"
    const val MESA_BAJA = "TABLE_DEACTIVATED"
    const val MESA_RECUPERADA = "TABLE_REACTIVATED"
    const val EMISOR_CAMBIADO = "ISSUER_UPDATED"
    const val PASE_CREADO = "COURSE_CREATED"
    const val PASE_CAMBIADO = "COURSE_UPDATED"
    const val PASE_MOVIDO = "COURSE_REORDERED"
    const val PASE_BAJA = "COURSE_DEACTIVATED"
    const val PASE_RECUPERADO = "COURSE_REACTIVATED"
    const val IMPRESORA_CREADA = "PRINTER_CREATED"
    const val IMPRESORA_CAMBIADA = "PRINTER_UPDATED"
    const val IMPRESORA_BAJA = "PRINTER_DEACTIVATED"
    const val IMPRESORA_RECUPERADA = "PRINTER_REACTIVATED"
    const val PUESTO_CAMBIADO = "STATION_UPDATED"
    const val CAJON_ABIERTO = "DRAWER_OPENED"
    const val TICKET_REIMPRESO = "TICKET_REPRINTED"
    const val EMPLEADO_CREADO = "EMPLOYEE_CREATED"
    const val EMPLEADO_PIN_CAMBIADO = "EMPLOYEE_PIN_CHANGED"
    const val EMPLEADO_BAJA = "EMPLOYEE_DEACTIVATED"
    const val EMPLEADO_RECUPERADO = "EMPLOYEE_REACTIVATED"
    const val EMPLEADO_PIN_FALLIDO = "EMPLOYEE_PIN_FAILED"
    const val DISPOSITIVO_EMPAREJADO = "DEVICE_PAIRED"
    const val DISPOSITIVO_CAMBIADO = "DEVICE_UPDATED"
    const val DISPOSITIVO_REVOCADO = "DEVICE_REVOKED"
    const val EMPAREJAMIENTO_RECHAZADO = "DEVICE_PAIRING_REJECTED"
    const val TABLET_ENTRADA = "TABLET_SIGN_IN"
    const val TABLET_SALIDA = "TABLET_SIGN_OUT"
    const val EMPLEADO_VIGENCIA = "EMPLOYEE_VALIDITY_CHANGED"
    const val FICHAJE_ENTRADA = "CLOCK_IN"
    const val FICHAJE_SALIDA = "CLOCK_OUT"
    const val TRAMO_CORREGIDO = "WORK_PERIOD_CORRECTED"
    const val TRAMO_ANULADO = "WORK_PERIOD_VOIDED"
    const val TRAMO_ANADIDO = "WORK_PERIOD_ADDED"
    const val FICHAJES_EXPORTADOS = "WORK_PERIODS_EXPORTED"

    /** La carta y sus referencias a inventario, en un CSV en Descargas. Sobre `PRODUCTO` «*»; lleva el `fichero`. */
    const val CARTA_EXPORTADA = "MENU_EXPORTED"

    /** Un cobro que necesitó el PIN del encargado (interruptor «Los camareros pueden cobrar» apagado). */
    const val COBRO_AUTORIZADO = "CHARGE_AUTHORIZED"
    const val CLIENTE_DADO_DE_ALTA = "CLIENTE_DADO_DE_ALTA"
    const val CLIENTE_BAJA = "CLIENTE_BAJA"
    const val CLIENTE_RECUPERADO = "CLIENTE_RECUPERADO"
    const val CLIENTE_RENOMBRADO = "CLIENTE_RENOMBRADO"
    const val CLIENTE_ANONIMIZADO = "CLIENTE_ANONIMIZADO"
    const val COBRO_A_CUENTA = "COBRO_A_CUENTA"
    const val COBRO_TARJETA_MANUAL = "COBRO_TARJETA_MANUAL"

    /** Cobro con tarjeta integrado aprobado: venta y cuenta cerrada. Sobre la venta; lleva el `intentoId` y el código. */
    const val COBRO_TARJETA = "COBRO_TARJETA"

    /**
     * El datáfono aprobó un cobro pero la cuenta ya no estaba abierta en la versión del intento (o no había caja): no
     * hay venta y hay que devolverlo en el datáfono. Sobre la cuenta; lleva el `intentoId`, el importe y el motivo.
     */
    const val COBRO_TARJETA_SIN_VENTA = "COBRO_TARJETA_SIN_VENTA"

    /**
     * Un intento de cobro con tarjeta que el datáfono no resolvió, resuelto a mano. Sobre la cuenta; lleva el
     * `intentoId`, el importe y el `resultado` («cobrado» / «no cobrado»), y `autorizadoPor` si hizo falta el PIN.
     */
    const val COBRO_TARJETA_RESUELTO = "COBRO_TARJETA_RESUELTO"
    const val PAGO_FIADO = "PAGO_FIADO"

    /**
     * Se completa el número de operación de un cobro con tarjeta manual que quedó «Sin recibo». De una venta, sobre la
     * venta (con el ticket); de un pago de fiado, sobre el cliente (con el `movimientoId`). Lleva el `numeroOperacion`.
     */
    const val NUMERO_OPERACION_ANADIDO = "NUMERO_OPERACION_ANADIDO"
    const val JUSTIFICANTE_REIMPRESO = "JUSTIFICANTE_REIMPRESO"
    const val STOCK_ALTA = "STOCK_ALTA"
    const val STOCK_CAMBIADO = "STOCK_CAMBIADO"
    const val STOCK_BAJA = "STOCK_BAJA"
    const val STOCK_RECUPERADO = "STOCK_RECUPERADO"
    const val STOCK_ENTRADA = "STOCK_ENTRADA"

    /**
     * Familia, proveedor o ubicación del stock: alta, cambio (nombre u orden), baja y recuperación. Llevan el `tipo`
     * (el nombre de `TipoMaestroStock`), el `nombre` y, al cambiar, el `antes` y el `despues`.
     */
    const val MAESTRO_STOCK_ALTA = "MAESTRO_STOCK_ALTA"
    const val MAESTRO_STOCK_CAMBIADO = "MAESTRO_STOCK_CAMBIADO"
    const val MAESTRO_STOCK_BAJA = "MAESTRO_STOCK_BAJA"
    const val MAESTRO_STOCK_RECUPERADO = "MAESTRO_STOCK_RECUPERADO"
    const val STOCK_CORRECCION = "STOCK_CORRECCION"

    /**
     * Merma apuntada a mano. Las automáticas, al anular, no tienen evento propio: se ven en el libro del producto, con
     * su nota y la cuenta, y el Registro guarda la anulación ([LINEA_ANULADA] o [CUENTA_ANULADA]).
     */
    const val STOCK_MERMA = "STOCK_MERMA"

    /**
     * Un lote de una elaboración propia. Sobre lo elaborado: el movimiento, la cantidad que salió, su coste, la nota y lo
     * gastado en `gastos` (`id=milésimas,…`, como en [ESCANDALLO_CAMBIADO]).
     */
    const val STOCK_ELABORACION = "STOCK_ELABORACION"

    /** Se deshace el último lote de una elaboración propia: los datos del lote, con el movimiento que lo deshace. */
    const val STOCK_ELABORACION_DESHECHA = "STOCK_ELABORACION_DESHECHA"

    /** Se empieza un recuento del almacén (solo al crearlo: abrir el que ya había no apunta nada). */
    const val STOCK_RECUENTO_ABIERTO = "STOCK_RECUENTO_ABIERTO"

    /** Se descarta un recuento abierto: queda como descartado y no ajusta nada. */
    const val STOCK_RECUENTO_DESCARTADO = "STOCK_RECUENTO_DESCARTADO"

    /** Se confirma un recuento: productos contados, ajustados y valor total de la diferencia. */
    const val STOCK_RECUENTO = "STOCK_RECUENTO"

    /** Escandallo de un formato guardado; lleva el id del formato y el antes y el después (`id=milésimas,…`). */
    const val ESCANDALLO_CAMBIADO = "RECIPE_UPDATED"

    /** Se comprueba la cadena fiscal de ensayo; lleva el resultado (`resultado`, `registros`, `ticket`, `motivo`…). */
    const val CADENA_FISCAL_COMPROBADA = "FISCAL_CHAIN_CHECKED"

    /** Se exporta una copia de seguridad; lleva el nombre del fichero (`fichero`). Nunca la contraseña. */
    const val COPIA_EXPORTADA = "BACKUP_EXPORTED"

    /** Se importa una copia de seguridad; lleva el nombre del fichero (`fichero`) y hasta cuándo llegan sus datos (`datosHasta`). Nunca la contraseña. */
    const val COPIA_IMPORTADA = "BACKUP_IMPORTED"

    /** Números usados con la tablet anterior y que la copia no trae; lleva los rangos (`rangos`), vacío si no hay hueco. */
    const val NUMEROS_PERDIDOS = "NUMBERS_LOST"

    /** La tablet ha estado apagada; lleva la última señal antes del apagado (`ultimaSenal`) y la hora de encendido (`encendida`). */
    const val CAJA_APAGADA = "POWER_GAP"
}

object TipoEntidad {
    const val CUENTA = "order"
    const val PRODUCTO = "product"
    const val FAMILIA = "family"
    const val NOMBRE_FORMATO = "format_name"
    const val FRANJA = "slot"
    const val AJUSTE = "setting"
    const val PIN = "pin"
    const val ZONA = "dining_area"
    const val MESA = "table"
    const val EMISOR = "issuer"
    const val PASE = "course"
    const val IMPRESORA = "printer"
    const val PUESTO = "prep_station"
    const val CAJON = "cash_drawer"
    const val VENTA = "sale"
    const val EMPLEADO = "employee"
    const val CLIENTE = "client"
    const val DISPOSITIVO = "device"
    const val TURNO = "cash_shift"
    const val TRAMO = "work_period"
    const val PRODUCTO_STOCK = "stock_product"
    const val MAESTRO_STOCK = "stock_master"
    const val RECUENTO = "stock_count"
    const val FORMATO = "product_format"
    const val CADENA_FISCAL = "fiscal_chain"
    const val COPIA = "backup"
    const val TABLET = "tablet"
}

interface CalendarioRepository {
    fun observar(): Flow<Calendario>
    suspend fun calendario(): Calendario

    /** Guarda los datos de la franja; sus no disponibles se cambian aparte. */
    suspend fun guardarFranja(f: Franja)
    suspend fun cambiarNoDisponible(franjaId: String, productoId: String, noDisponible: Boolean)
}

interface AgotadosRepository {
    fun observarVigentes(desde: Long): Flow<List<Agotado>>
    suspend fun vigente(productoId: String, ahora: Long): Agotado?
    suspend fun marcar(a: Agotado)
    suspend fun quitar(id: String, ts: Long, por: String)
}

/** Los platos fuera de carta que se ofrecen, con la misma forma que los agotados. */
interface OfertasRepository {
    fun observarVigentes(desde: Long): Flow<List<OfertaDelDia>>
    suspend fun vigente(productoId: String, ahora: Long): OfertaDelDia?
    suspend fun marcar(o: OfertaDelDia)
    suspend fun quitar(id: String, ts: Long, por: String)
}

interface AjustesRepository {
    fun observar(clave: String): Flow<String?>
    suspend fun valor(clave: String): String?
    suspend fun guardar(clave: String, valor: String)
}

object Ajuste {
    const val CAMAREROS_MARCAN_AGOTADO = "waiters_can_mark_sold_out"

    /** Minutos sin uso tras los que Gestión vuelve a pedir el PIN; uno de [es.laterraza.tpv.application.gestion.SesionEncargado.MINUTOS_POSIBLES]. */
    const val CIERRE_GESTION_MIN = "manager_session_minutes"

    /** Id de la impresora de caja: ticket, precuenta y cajón (§4). Null hasta dar de alta la primera. */
    const val IMPRESORA_CAJA = "receipt_printer_id"

    /** Fondo fijo de la caja, en céntimos. */
    const val FONDO_FIJO_CENTS = "cash_float_cents"

    /** Hora de inicio de la jornada de negocio (`HH:mm`); por defecto las 06:00. */
    const val INICIO_JORNADA = "business_day_start"

    /** «Los camareros pueden cobrar»; valor ausente = sí. */
    const val CAMAREROS_COBRAN = "waiters_can_charge"

    /** «Los camareros pueden abrir el cajón sin cobrar»; valor ausente = sí. */
    const val CAMAREROS_ABREN_CAJON = "waiters_can_open_drawer"

    /** Minutos sin uso tras los que la tablet cierra la sesión; valor ausente = 10. */
    const val MINUTOS_SESION_TABLET = "tablet_session_minutes"

    /** Último número de justificante de pago de fiado dado (`P-000001`…); valor ausente = ninguno. No se edita a mano. */
    const val ULTIMO_JUSTIFICANTE = "last_payment_receipt"

    /** Último número de Z dado; el siguiente Z es el mayor entre este y el último Z de los turnos, más uno. Lo fija la importación de una copia. */
    const val ULTIMO_Z = "last_z_number"

    /**
     * «1» en una base que nació como bar de ejemplo; en la de un bar de verdad no existe la fila. Solo la escribe
     * [es.laterraza.tpv.application.inicio.CargarDemo], en una caja sin estrenar, y nada la quita.
     */
    const val DEMO = "demo_mode"

    /** Solo nombra en el Registro el cambio de Gestión › Tarjeta: no hay fila, el datáfono se guarda fuera de la base. */
    const val DATAFONO = "card_terminal"

    /** Como [DATAFONO]: solo nombra en el Registro que se activa o se desactiva la carta en la web. */
    const val CARTA_WEB = "web_menu"
}

/** La base es la del bar de ejemplo: sus papeles lo dicen y es la única que se puede borrar. */
suspend fun AjustesRepository.esDemo(): Boolean = valor(Ajuste.DEMO) == "1"

data class FamiliaGestion(val familia: Familia, val activa: Boolean)
/**
 * [formatosDeBaja]: el plato se muestra con todos sus formatos dados de baja; al guardarlo
 * se reactivan, y la ficha tiene que avisarlo.
 */
data class PlatoGestion(val producto: Producto, val activo: Boolean, val formatosDeBaja: Boolean = false)
data class CartaGestion(
    val familias: List<FamiliaGestion>,
    val platos: List<PlatoGestion>,
    val puestos: List<Puesto>,
    val pases: List<Pase>,
    val nombresFormato: List<NombreFormato> = emptyList(),
)

/** La carta tal como la ve el encargado: también lo dado de baja. */
interface GestionCartaRepository {
    fun observar(): Flow<CartaGestion>
    suspend fun carta(): CartaGestion
    suspend fun guardarPlato(p: Producto)
    suspend fun guardarFamilia(f: Familia)
    suspend fun activarPlato(id: String, activo: Boolean)
    suspend fun activarFamilia(id: String, activa: Boolean)
    suspend fun nombresFormato(): List<NombreFormato>
    /** Crea o cambia el maestro; al renombrar, cambia también la copia en los formatos de los platos. */
    suspend fun guardarNombreFormato(n: NombreFormato)
    suspend fun activarNombreFormato(id: String, activo: Boolean)
    /** Crea o cambia el pase. */
    suspend fun guardarPase(p: Pase)
    suspend fun activarPase(id: String, activo: Boolean)
    /** La impresora principal y la de respaldo del puesto; null = ninguna. */
    suspend fun cambiarImpresorasPuesto(id: String, principal: String?, respaldo: String?)
}

/** Zonas y mesas tal como las ve el encargado: también lo dado de baja. */
interface GestionSalaRepository {
    fun observar(): Flow<SalaGestion>
    suspend fun sala(): SalaGestion
    suspend fun insertarZona(z: Zona)
    /** Cambia nombre y orden; `has_tables` no se toca. */
    suspend fun actualizarZona(z: Zona)
    suspend fun activarZona(id: String, activa: Boolean)
    suspend fun insertarMesa(m: Mesa)
    /** Si cambian el nombre o la zona, también en sus cuentas abiertas (y sube su versión). */
    suspend fun actualizarMesa(m: Mesa)
    suspend fun activarMesa(id: String, activa: Boolean)
}

interface AlmacenPin {
    suspend fun hayPin(): Boolean
    suspend fun guardar(pin: String)
    suspend fun comprueba(pin: String): Boolean
    suspend fun estado(): EstadoPin
    suspend fun guardarEstado(e: EstadoPin)
    suspend fun olvidar()
}
