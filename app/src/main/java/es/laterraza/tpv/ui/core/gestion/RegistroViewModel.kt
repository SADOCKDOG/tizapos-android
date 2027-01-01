package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.apagado.EMPLEADO_CAJA
import es.laterraza.tpv.application.apagado.apagonDeDatos
import es.laterraza.tpv.application.fiscal.resultadoDeDatos
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.inventario.leerDatosEscandallo
import es.laterraza.tpv.application.inventario.textoCosteStock
import es.laterraza.tpv.application.personal.MotivoSalidaTablet
import es.laterraza.tpv.domain.apagado.textoApagon
import es.laterraza.tpv.domain.caja.MotivoCajon
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.TipoMovimiento
import es.laterraza.tpv.domain.caja.numeroZ
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.MotivoMermaStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.textoCantidad
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.personal.ENCARGADO_ID
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.ui.core.caja.textoDescuadre
import es.laterraza.tpv.ui.core.VistaModeloBase
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

data class LineaRegistro(val cuando: String, val quien: String, val que: String, val sobre: String?, val antes: String?, val despues: String?)

private val DIA_MES = DateTimeFormatter.ofPattern("dd/MM")

/** Quien firma el evento del receptor de adb (el mismo texto que usa `BorrarPinReceiver`). */
private const val EMPLEADO_ADB = "adb"

/**
 * El texto de un evento de los maestros del stock, con el género de su tipo («Familia de stock nueva», «Proveedor
 * nuevo», «Ubicación nueva»…); sin tipo conocido, el genérico.
 */
fun queEsMaestroStock(evento: String, tipoMaestro: String?): String {
    val tipo = TipoMaestroStock.entries.firstOrNull { it.name == tipoMaestro }
    // Femenino (familia, ubicación) o masculino (proveedor).
    val (nombre, f) = when (tipo) {
        TipoMaestroStock.FAMILIA -> "Familia de stock" to true
        TipoMaestroStock.PROVEEDOR -> "Proveedor" to false
        TipoMaestroStock.UBICACION -> "Ubicación" to true
        null -> "Maestro de stock" to false
    }
    val participio = when (evento) {
        TipoEvento.MAESTRO_STOCK_ALTA -> if (f) "nueva" else "nuevo"
        TipoEvento.MAESTRO_STOCK_CAMBIADO -> if (f) "cambiada" else "cambiado"
        TipoEvento.MAESTRO_STOCK_BAJA -> if (f) "dada de baja" else "dado de baja"
        else -> if (f) "recuperada" else "recuperado"
    }
    return "$nombre $participio"
}

/** El texto legible de cada tipo de evento; uno desconocido se enseña tal cual. */
fun queEs(tipo: String): String = when (tipo) {
    TipoEvento.LINEA_ANULADA -> "Línea anulada"
    TipoEvento.CUENTA_ANULADA -> "Cuenta anulada"
    TipoEvento.INVITACION -> "Invitación"
    TipoEvento.PRECUENTA_REABIERTA -> "Precuenta reabierta"
    TipoEvento.CANTIDAD_CAMBIADA -> "Cantidad cambiada"
    TipoEvento.PRODUCTO_CREADO -> "Producto nuevo"
    TipoEvento.PRODUCTO_CAMBIADO -> "Producto cambiado"
    TipoEvento.PRODUCTO_BAJA -> "Producto dado de baja"
    TipoEvento.PRODUCTO_RECUPERADO -> "Producto recuperado"
    TipoEvento.FAMILIA_CREADA -> "Familia nueva"
    TipoEvento.FAMILIA_CAMBIADA -> "Familia cambiada"
    TipoEvento.FAMILIA_BAJA -> "Familia dada de baja"
    TipoEvento.FAMILIA_RECUPERADA -> "Familia recuperada"
    TipoEvento.NOMBRE_FORMATO_CREADO -> "Formato nuevo"
    TipoEvento.NOMBRE_FORMATO_CAMBIADO -> "Formato cambiado"
    TipoEvento.NOMBRE_FORMATO_BAJA -> "Formato dado de baja"
    TipoEvento.NOMBRE_FORMATO_RECUPERADO -> "Formato recuperado"
    TipoEvento.FRANJA_GUARDADA -> "Franja guardada"
    TipoEvento.NO_DISPONIBLES_CAMBIADOS -> "No disponibles cambiados"
    TipoEvento.AGOTADO_MARCADO -> "Agotado"
    TipoEvento.AGOTADO_QUITADO -> "Ya hay otra vez"
    TipoEvento.OFRECIDO_HOY -> "Fuera de carta: se ofrece hoy"
    TipoEvento.OFERTA_RETIRADA -> "Fuera de carta: ya no se ofrece"
    TipoEvento.AJUSTE_CAMBIADO -> "Ajuste cambiado"
    TipoEvento.PIN_CREADO -> "PIN creado"
    TipoEvento.PIN_CAMBIADO -> "PIN cambiado"
    TipoEvento.PIN_FALLIDO -> "PIN incorrecto"
    TipoEvento.PIN_BORRADO -> "PIN borrado por adb"
    TipoEvento.ZONA_CREADA -> "Zona nueva"
    TipoEvento.ZONA_CAMBIADA -> "Zona cambiada"
    TipoEvento.ZONA_MOVIDA -> "Zona movida"
    TipoEvento.ZONA_BAJA -> "Zona dada de baja"
    TipoEvento.ZONA_RECUPERADA -> "Zona recuperada"
    TipoEvento.MESA_CREADA -> "Mesa nueva"
    TipoEvento.MESA_CAMBIADA -> "Mesa cambiada"
    TipoEvento.MESA_MOVIDA -> "Mesa movida"
    TipoEvento.MESA_BAJA -> "Mesa dada de baja"
    TipoEvento.MESA_RECUPERADA -> "Mesa recuperada"
    TipoEvento.EMISOR_CAMBIADO -> "Datos del bar cambiados"
    TipoEvento.PASE_CREADO -> "Pase nuevo"
    TipoEvento.PASE_CAMBIADO -> "Pase cambiado"
    TipoEvento.PASE_MOVIDO -> "Pase movido"
    TipoEvento.PASE_BAJA -> "Pase dado de baja"
    TipoEvento.PASE_RECUPERADO -> "Pase recuperado"
    TipoEvento.IMPRESORA_CREADA -> "Impresora nueva"
    TipoEvento.IMPRESORA_CAMBIADA -> "Impresora cambiada"
    TipoEvento.IMPRESORA_BAJA -> "Impresora dada de baja"
    TipoEvento.IMPRESORA_RECUPERADA -> "Impresora recuperada"
    TipoEvento.PUESTO_CAMBIADO -> "Puesto cambiado"
    TipoEvento.CAJON_ABIERTO -> "Cajón abierto"
    TipoEvento.TICKET_REIMPRESO -> "Ticket reimpreso"
    TipoEvento.EMPLEADO_CREADO -> "Empleado nuevo"
    TipoEvento.EMPLEADO_PIN_CAMBIADO -> "PIN de empleado cambiado"
    TipoEvento.EMPLEADO_BAJA -> "Empleado dado de baja"
    TipoEvento.EMPLEADO_RECUPERADO -> "Empleado recuperado"
    TipoEvento.EMPLEADO_PIN_FALLIDO -> "PIN de empleado incorrecto"
    TipoEvento.DISPOSITIVO_EMPAREJADO -> "Comandera emparejada"
    TipoEvento.DISPOSITIVO_CAMBIADO -> "Comandera cambiada"
    TipoEvento.DISPOSITIVO_REVOCADO -> "Comandera revocada"
    TipoEvento.EMPAREJAMIENTO_RECHAZADO -> "Emparejamiento rechazado"
    TipoEvento.CAJA_ABIERTA -> "Caja abierta"
    TipoEvento.MOVIMIENTO_CAJA -> "Movimiento de caja"
    TipoEvento.INFORME_X -> "Informe X"
    TipoEvento.CAJA_CERRADA -> "Caja cerrada"
    TipoEvento.CIERRE_REIMPRESO -> "Cierre reimpreso"
    TipoEvento.TABLET_ENTRADA -> "Entrada en la tablet"
    TipoEvento.TABLET_SALIDA -> "Salida de la tablet"
    TipoEvento.COBRO_AUTORIZADO -> "Cobro con PIN del encargado"
    TipoEvento.FICHAJE_ENTRADA -> "Entrada fichada"
    TipoEvento.FICHAJE_SALIDA -> "Salida fichada"
    TipoEvento.TRAMO_CORREGIDO -> "Fichaje corregido"
    TipoEvento.TRAMO_ANULADO -> "Fichaje anulado"
    TipoEvento.TRAMO_ANADIDO -> "Fichaje añadido"
    TipoEvento.EMPLEADO_VIGENCIA -> "Vigencia cambiada"
    TipoEvento.FICHAJES_EXPORTADOS -> "Fichajes exportados"
    TipoEvento.CARTA_EXPORTADA -> "Carta exportada"
    TipoEvento.CLIENTE_DADO_DE_ALTA -> "Cliente dado de alta"
    TipoEvento.CLIENTE_BAJA -> "Cliente dado de baja"
    TipoEvento.CLIENTE_RECUPERADO -> "Cliente recuperado"
    TipoEvento.CLIENTE_RENOMBRADO -> "Cliente renombrado"
    TipoEvento.CLIENTE_ANONIMIZADO -> "Cliente anonimizado"
    TipoEvento.COBRO_A_CUENTA -> "Cobro a cuenta"
    TipoEvento.COBRO_TARJETA_MANUAL -> "Cobro con tarjeta (manual)"
    TipoEvento.COBRO_TARJETA -> "Cobro con tarjeta"
    TipoEvento.COBRO_TARJETA_SIN_VENTA -> "Cobro con tarjeta sin venta"
    TipoEvento.COBRO_TARJETA_RESUELTO -> "Cobro con tarjeta resuelto a mano"
    TipoEvento.PAGO_FIADO -> "Pago del fiado"
    TipoEvento.NUMERO_OPERACION_ANADIDO -> "Nº de operación añadido"
    TipoEvento.JUSTIFICANTE_REIMPRESO -> "Justificante reimpreso"
    TipoEvento.STOCK_ALTA -> "Producto de stock dado de alta"
    TipoEvento.STOCK_CAMBIADO -> "Producto de stock cambiado"
    TipoEvento.STOCK_BAJA -> "Producto de stock dado de baja"
    TipoEvento.STOCK_RECUPERADO -> "Producto de stock recuperado"
    TipoEvento.MAESTRO_STOCK_ALTA, TipoEvento.MAESTRO_STOCK_CAMBIADO, TipoEvento.MAESTRO_STOCK_BAJA,
    TipoEvento.MAESTRO_STOCK_RECUPERADO -> queEsMaestroStock(tipo, null)
    TipoEvento.STOCK_ENTRADA -> "Entrada de mercancía"
    TipoEvento.STOCK_CORRECCION -> "Corrección de existencias"
    TipoEvento.STOCK_MERMA -> "Merma"
    TipoEvento.STOCK_ELABORACION -> "Elaboración"
    TipoEvento.STOCK_ELABORACION_DESHECHA -> "Elaboración deshecha"
    TipoEvento.STOCK_RECUENTO_ABIERTO -> "Recuento abierto"
    TipoEvento.STOCK_RECUENTO_DESCARTADO -> "Recuento descartado"
    TipoEvento.STOCK_RECUENTO -> "Recuento"
    TipoEvento.ESCANDALLO_CAMBIADO -> "Referencia a inventario cambiada"
    TipoEvento.CADENA_FISCAL_COMPROBADA -> "Cadena fiscal comprobada"
    TipoEvento.COPIA_EXPORTADA -> "Copia exportada"
    TipoEvento.COPIA_IMPORTADA -> "Copia importada"
    TipoEvento.NUMEROS_PERDIDOS -> "Tickets perdidos con la tablet anterior"
    TipoEvento.CAJA_APAGADA -> "Caja apagada"
    else -> tipo
}

private fun nombreDeAjuste(clave: String): String = when (clave) {
    Ajuste.CAMAREROS_MARCAN_AGOTADO -> "Camareros marcan agotados"
    Ajuste.CIERRE_GESTION_MIN -> "Cierre de Gestión sin uso"
    Ajuste.IMPRESORA_CAJA -> "Impresora de caja"
    Ajuste.FONDO_FIJO_CENTS -> "Fondo fijo"
    Ajuste.INICIO_JORNADA -> "Inicio de jornada"
    Ajuste.CAMAREROS_COBRAN -> "Los camareros pueden cobrar"
    Ajuste.CAMAREROS_ABREN_CAJON -> "Los camareros pueden abrir el cajón sin cobrar"
    Ajuste.MINUTOS_SESION_TABLET -> "Minutos de la sesión de la tablet"
    Ajuste.DATAFONO -> "Cobro con tarjeta"
    Ajuste.CARTA_WEB -> "Carta en la web"
    else -> clave
}

/** Un importe guardado en céntimos, en euros; vacío o ilegible es «sin valor». */
private fun euros(centimos: String?): String? = centimos?.toLongOrNull()?.let { Cents(it).format() }

/**
 * Un cobro con tarjeta manual: «Op. 482913» o «sin recibo». Los eventos anteriores a la versión 16 (y los de otras
 * formas de pago) no llevan ninguno de los dos: nada.
 */
private fun textoNumeroOperacion(d: Map<String, String>): String? =
    d["numeroOperacion"]?.let { "Op. $it" } ?: "sin recibo".takeIf { d["sinRecibo"] == "true" }

private fun zDe(numero: String?): String? = numero?.toIntOrNull()?.let(::numeroZ)

private fun siNo(valor: String?): String? = when (valor) {
    null -> null
    "1" -> "Sí"
    "0" -> "No"
    else -> valor
}

/**
 * Un movimiento de stock: la cantidad con signo y unidad («+12 ud», «-0,5 kg») y, si lo lleva, el coste por unidad
 * («+12 ud · 0,85 €/ud»). Con [callarCero], un coste a 0 no se dice: es que no se sabía. Sin unidad legible, vacío.
 */
private fun textoMovimientoStock(d: Map<String, String>, callarCero: Boolean): String? {
    val unidad = d["unidad"]?.let { u -> UnidadStock.entries.firstOrNull { it.name == u } } ?: return null
    val cantidad = d["cantidad"]?.toLongOrNull()?.let(::Milesimas) ?: return null
    val texto = textoConSigno(cantidad, unidad)
    val coste = d["coste"]?.toLongOrNull()?.takeUnless { callarCero && it == 0L }?.let { textoCosteStock(Cents(it), unidad) }
    return listOfNotNull(texto, coste).joinToString(" · ")
}

/** «Familia: Vinos · Tipo: Mercancía · Proveedor: Makro · Ubicación: Barra», solo con lo que trae el apunte. */
private fun textoClasificacionAlta(d: Map<String, String>): String? = listOfNotNull(
    d["familia"]?.let { "Familia: $it" },
    d["tipo"]?.let { t -> "Tipo: " + (TipoArticulo.entries.firstOrNull { it.name == t }?.texto ?: t) },
    d["proveedor"]?.let { "Proveedor: $it" },
    d["ubicacion"]?.let { "Ubicación: $it" },
).joinToString(" · ").ifEmpty { null }

/**
 * Un escandallo guardado en el Registro ([es.laterraza.tpv.application.inventario.datosEscandallo]), legible con los
 * productos de stock de ahora: «Cerveza barril 0,2 L, Limón 1 ud»; vacío, «Sin referencia a inventario». Un producto
 * que ya no está se enseña por su id.
 */
private fun textoEscandallo(datos: String?, productos: Map<String, ProductoStock>): String {
    val lineas = leerDatosEscandallo(datos)
    if (lineas.isEmpty()) return "Sin referencia a inventario"
    return textoLineas(lineas, productos)
}

private fun textoLineas(lineas: List<LineaEscandallo>, productos: Map<String, ProductoStock>): String =
    lineas.joinToString(", ") { l ->
        productos[l.productoStockId]?.let { textoLineaReferencia(l, it) } ?: l.productoStockId
    }

/**
 * Un lote, apuntado o deshecho: cuánto salió, su coste por unidad (solo al apuntarlo; 0 es que no se sabe), lo gastado
 * o lo que vuelve y la nota.
 */
private fun textoElaboracion(d: Map<String, String>, deshecha: Boolean, productos: Map<String, ProductoStock>): String? {
    val unidad = d["unidad"]?.let { u -> UnidadStock.entries.firstOrNull { it.name == u } }
    val cantidad = d["cantidad"]?.toLongOrNull()?.let(::Milesimas)
    val coste = d["coste"]?.toLongOrNull()
    val gastos = leerDatosEscandallo(d["gastos"])
    return listOfNotNull(
        unidad?.let { u -> cantidad?.let { textoCantidad(it, u) } },
        unidad?.takeUnless { deshecha }?.let { u -> coste?.let { if (it > 0) textoCosteStock(Cents(it), u) else SIN_COSTE } },
        gastos.takeIf { it.isNotEmpty() }?.let { (if (deshecha) "Vuelve al inventario: " else "Con: ") + textoLineas(it, productos) },
        d["nota"],
    ).joinToString(" · ").ifEmpty { null }
}

/** El registro de Gestión: los últimos 200 eventos, del más reciente al más antiguo. */
class RegistroViewModel(private val casos: CasosGestion) : VistaModeloBase() {

    private val _lineas = MutableStateFlow<List<LineaRegistro>>(emptyList())
    val lineas: StateFlow<List<LineaRegistro>> = _lineas

    private val formato = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

    private fun hora(ms: Long): String = Instant.ofEpochMilli(ms).atZone(casos.zona).format(formato)

    fun recargar() = lanzar {
        val franjas = casos.calendario.calendario().franjas.associate { it.id to it.nombre }
        val carta = casos.gestionCarta.carta()
        val platos = carta.platos.associate { it.producto.id to it.producto.nombre }
        val nombres = NombresCarta(
            familias = carta.familias.associate { it.familia.id to it.familia.nombre },
            puestos = carta.puestos.associate { it.id to it.nombre },
            pases = carta.pases.associate { it.id to it.nombre },
        )
        val nombresEmpleado = casos.empleados.todos().associate { it.id to it.nombre }
        val nombresDispositivo = casos.dispositivos.observar().first().associate { it.id to it.nombre }
        // El Registro guarda el id del cliente; el nombre es el de la ficha ahora («Cliente 0001» si se anonimizó).
        val nombresCliente = casos.cuentasCliente.todos().associate { it.id to it.nombre }
        // Igual con los productos de stock: el evento guarda el id y la línea enseña el nombre de ahora.
        val productosStock = casos.stock.todos().associateBy { it.id }
        val nombresStock = productosStock.mapValues { it.value.nombre }
        // Los escandallos guardan el id del formato: «Plato · Formato» con los nombres de ahora.
        val formatos = carta.platos.flatMap { p -> p.producto.formatos.map { it.id to "${p.producto.nombre} · ${it.nombre}" } }.toMap()
        _lineas.value = casos.auditoria.recientes(200).map { ev ->
            linea(ev, franjas, platos, nombres, nombresEmpleado, nombresDispositivo, nombresCliente, nombresStock, productosStock, formatos)
        }
    }

    private fun linea(ev: EventoAuditoria, franjas: Map<String, String>, platos: Map<String, String>, nombres: NombresCarta,
        nombresEmpleado: Map<String, String>,
        nombresDispositivo: Map<String, String>,
        nombresCliente: Map<String, String>,
        nombresStock: Map<String, String>,
        productosStock: Map<String, ProductoStock>,
        formatos: Map<String, String>,
    ): LineaRegistro {
        val empleado = when (ev.empleadoId) {
            ENCARGADO_ID -> "Encargado"
            SesionEncargado.CAMARERO_ID -> "Camarero"
            EMPLEADO_ADB -> "Técnico (adb)"
            EMPLEADO_CAJA -> "Caja"
            else -> nombresEmpleado[ev.empleadoId] ?: ev.empleadoId
        }
        // Lo hecho desde una comandera lleva también el nombre del móvil.
        val firma = nombresDispositivo[ev.dispositivoId]?.let { "$empleado · $it" } ?: empleado
        val d = ev.datos
        // Si quien autoriza es quien lo pidió (el encargado actuando él mismo), no se repite; solo se enseña en la presentación.
        val autorizoElEncargado = d["autorizadoPor"] == ENCARGADO_ID && ev.empleadoId != ENCARGADO_ID
        val quien = if (autorizoElEncargado) "$firma · Autorizó: encargado" else firma
        var sobre = d["producto"] ?: d["nombre"]
        var antes = d["antes"]
        var despues = d["despues"]
        var que = queEs(ev.tipo)
        when (ev.tipo) {
            TipoEvento.NO_DISPONIBLES_CAMBIADOS -> {
                sobre = franjas[ev.entidadId] ?: ev.entidadId
                val nombres = { lista: String? -> lista?.split(",")?.filter { it.isNotEmpty() }?.joinToString(", ") { platos[it] ?: it } }
                antes = nombres(antes)
                despues = nombres(despues)
            }
            TipoEvento.PRODUCTO_CREADO, TipoEvento.PRODUCTO_CAMBIADO, TipoEvento.FAMILIA_CREADA, TipoEvento.FAMILIA_CAMBIADA -> {
                val actual = if (ev.tipoEntidad == TipoEntidad.PRODUCTO) platos[ev.entidadId] else nombres.familias[ev.entidadId]
                sobre = actual ?: despues?.let { camposDe(it, nombres)["Nombre"] }
                val (a, b) = antesYDespues(antes, despues, d["formatosReactivados"] == "1", d["formatosNuevos"], nombres)
                antes = a
                despues = b
            }
            TipoEvento.AJUSTE_CAMBIADO -> {
                sobre = nombreDeAjuste(ev.entidadId)
                if (ev.entidadId == Ajuste.IMPRESORA_CAJA || ev.entidadId == Ajuste.DATAFONO) {
                    // Antes y después ya son nombres.
                } else if (ev.entidadId == Ajuste.CARTA_WEB) {
                    // «Carta en la web activada», y a qué dirección.
                    que = listOfNotNull(sobre, despues).joinToString(" ")
                    sobre = d["direccion"]?.ifEmpty { null }
                    antes = null
                    despues = null
                } else if (ev.entidadId == Ajuste.CIERRE_GESTION_MIN || ev.entidadId == Ajuste.MINUTOS_SESION_TABLET) {
                    antes = antes?.let { "$it min" }
                    despues = despues?.let { "$it min" }
                } else if (ev.entidadId == Ajuste.FONDO_FIJO_CENTS) {
                    // Guardado en céntimos; sin fondo antes, el antes llega vacío.
                    antes = euros(antes)
                    despues = euros(despues)
                } else if (ev.entidadId == Ajuste.INICIO_JORNADA) {
                    // Ya son horas «HH:mm».
                } else {
                    antes = siNo(antes)
                    despues = siNo(despues)
                }
            }
            TipoEvento.PUESTO_CAMBIADO -> sobre = d["puesto"]
            TipoEvento.CAJA_ABIERTA -> sobre = euros(d["fondo"])?.let { "Fondo $it" }
            TipoEvento.MOVIMIENTO_CAJA -> {
                val motivo = d["motivo"]?.let { m -> MotivoMovimiento.entries.firstOrNull { it.name == m } }
                sobre = motivo?.let { (if (it.tipo == TipoMovimiento.ENTRADA) "Entrada" else "Salida") + " · " + it.texto }
                despues = euros(d["importe"])
            }
            TipoEvento.CAJA_CERRADA -> {
                sobre = zDe(d["numeroZ"])
                despues = d["descuadre"]?.toLongOrNull()?.let { textoDescuadre(Cents(it)) }
            }
            TipoEvento.CIERRE_REIMPRESO -> sobre = zDe(d["numeroZ"])
            TipoEvento.TICKET_REIMPRESO -> sobre = d["ticket"]
            TipoEvento.CAJON_ABIERTO -> {
                val motivo = d["motivoCajon"]?.let { m -> MotivoCajon.entries.firstOrNull { it.name == m } }?.texto ?: ev.motivo
                sobre = listOfNotNull(motivo, d["nota"]).joinToString(" · ").ifEmpty { null }
            }
            TipoEvento.EMPLEADO_CREADO, TipoEvento.EMPLEADO_PIN_CAMBIADO, TipoEvento.EMPLEADO_BAJA,
            TipoEvento.EMPLEADO_RECUPERADO, TipoEvento.EMPLEADO_PIN_FALLIDO,
            TipoEvento.DISPOSITIVO_EMPAREJADO, TipoEvento.DISPOSITIVO_CAMBIADO, TipoEvento.DISPOSITIVO_REVOCADO,
            TipoEvento.EMPAREJAMIENTO_RECHAZADO, TipoEvento.TABLET_ENTRADA -> sobre = d["nombre"]
            TipoEvento.TABLET_SALIDA -> {
                sobre = d["nombre"]
                despues = when (d["motivo"]) {
                    MotivoSalidaTablet.SALIDA -> "Cierre de la app"
                    MotivoSalidaTablet.CAMBIO -> "Cambio de persona"
                    MotivoSalidaTablet.INACTIVIDAD -> "Cierre por inactividad"
                    MotivoSalidaTablet.BAJA -> "Dado de baja"
                    MotivoSalidaTablet.VENCIDO -> "Fuera de sus fechas"
                    else -> null
                }
            }
            // Antes y después ya vienen escritos («08/11 12:00–16:00», «Anulado»); sobre: a quién, el motivo y la nota.
            TipoEvento.TRAMO_CORREGIDO, TipoEvento.TRAMO_ANULADO, TipoEvento.TRAMO_ANADIDO -> {
                val motivo = ev.motivo?.let { m -> MotivoCorreccion.entries.firstOrNull { it.name == m }?.texto ?: m }
                sobre = listOfNotNull(d["nombre"], motivo, d["nota"]).joinToString(" · ").ifEmpty { null }
            }
            // Qué se entregó: el formato, las fechas y, si fue CSV, el fichero que quedó en Descargas.
            TipoEvento.FICHAJES_EXPORTADOS -> {
                val desde = d["desde"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                val hasta = d["hasta"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                val fechas = when {
                    desde == null || hasta == null -> null
                    desde == hasta -> desde.format(DIA_MES)
                    else -> "${desde.format(DIA_MES)}–${hasta.format(DIA_MES)}"
                }
                despues = listOfNotNull(d["formato"], fechas, d["fichero"]).joinToString(" · ").ifEmpty { null }
            }
            // El fichero que quedó en Descargas.
            TipoEvento.CARTA_EXPORTADA -> despues = d["fichero"]
            TipoEvento.FICHAJE_ENTRADA, TipoEvento.FICHAJE_SALIDA -> {
                val pendiente = d["salidaPendiente"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                despues = listOfNotNull(
                    pendiente?.let { "Salida del ${it.format(DIA_MES)} sin fichar" },
                    "Hora de la tablet dudosa".takeIf { d["relojSospechoso"] == "1" },
                ).joinToString(" · ").ifEmpty { null }
            }
            TipoEvento.AGOTADO_MARCADO, TipoEvento.AGOTADO_QUITADO, TipoEvento.OFRECIDO_HOY -> {
                d["hasta"]?.toLongOrNull()?.let { despues = "Hasta ${hora(it)}" }
            }
            // La ficha, por su nombre de ahora: el evento solo guarda el id (las altas antiguas aún traen el nombre).
            TipoEvento.CLIENTE_DADO_DE_ALTA, TipoEvento.CLIENTE_BAJA, TipoEvento.CLIENTE_RECUPERADO,
            TipoEvento.CLIENTE_RENOMBRADO, TipoEvento.CLIENTE_ANONIMIZADO -> sobre = nombresCliente[ev.entidadId] ?: d["nombre"] ?: ev.entidadId
            // Los cobros, el ticket y el importe; «a cuenta», también a quién.
            TipoEvento.COBRO_A_CUENTA, TipoEvento.COBRO_TARJETA_MANUAL -> {
                sobre = listOfNotNull(d["ticket"], d["clienteId"]?.let { nombresCliente[it] ?: it }).joinToString(" · ").ifEmpty { null }
                despues = listOfNotNull(euros(d["importe"]), textoNumeroOperacion(d)).joinToString(" · ").ifEmpty { null }
            }
            // Con la tarjeta integrada: el ticket, el importe y el código que dio el datáfono (a mano no lo hay).
            TipoEvento.COBRO_TARJETA -> {
                sobre = d["ticket"]
                despues = listOfNotNull(euros(d["importe"]), d["codigoTransaccion"]?.let { "Op. $it" }).joinToString(" · ").ifEmpty { null }
            }
            // Un aprobado que no dejó venta: por qué, el importe y el código, para devolverlo en el datáfono.
            TipoEvento.COBRO_TARJETA_SIN_VENTA -> {
                sobre = d["motivo"]
                despues = listOfNotNull(euros(d["importe"]), d["codigoTransaccion"]?.let { "Op. $it" }).joinToString(" · ").ifEmpty { null }
            }
            // Lo que dijo el encargado mirando el datáfono, con el ticket y el número del recibo si se cobró.
            TipoEvento.COBRO_TARJETA_RESUELTO -> {
                sobre = d["ticket"]
                val cobrado = d["resultado"] == "cobrado"
                despues = listOfNotNull(
                    euros(d["importe"]),
                    if (cobrado) "Sí se cobró" else "No se cobró",
                    "sin venta".takeIf { d["sinVenta"] == "true" },
                    textoNumeroOperacion(d).takeIf { cobrado },
                ).joinToString(" · ")
            }
            // El cobro que se completó: el ticket de la venta, o «Fiado <cliente>» si fue un pago de fiado.
            TipoEvento.NUMERO_OPERACION_ANADIDO -> {
                sobre = if (ev.tipoEntidad == TipoEntidad.CLIENTE) "Fiado ${nombresCliente[ev.entidadId] ?: ev.entidadId}" else d["ticket"]
                despues = d["numeroOperacion"]?.let { "Op. $it" }
            }
            // Los pagos de ahora llevan su justificante; los de antes, el ticket de la venta de liquidación.
            TipoEvento.PAGO_FIADO -> {
                val clienteId = if (ev.tipoEntidad == TipoEntidad.CLIENTE) ev.entidadId else d["clienteId"]
                sobre = listOfNotNull(clienteId?.let { nombresCliente[it] ?: it }, d["justificante"] ?: d["ticket"]).joinToString(" · ").ifEmpty { null }
                despues = listOfNotNull(
                    euros(d["importe"]),
                    when (d["metodo"]) {
                        "EFECTIVO" -> "Efectivo"
                        "TARJETA" -> "Tarjeta"
                        "TARJETA_MANUAL" -> "Tarjeta (manual)"
                        else -> null
                    },
                    textoNumeroOperacion(d),
                ).joinToString(" · ").ifEmpty { null }
            }
            TipoEvento.JUSTIFICANTE_REIMPRESO ->
                sobre = listOfNotNull(nombresCliente[ev.entidadId] ?: ev.entidadId, d["justificante"]).joinToString(" · ")
            // Antes y después ya vienen escritos («Nombre: Harina · Coste: 1,20 €/kg»).
            TipoEvento.STOCK_CAMBIADO, TipoEvento.STOCK_BAJA, TipoEvento.STOCK_RECUPERADO ->
                sobre = nombresStock[ev.entidadId] ?: ev.entidadId
            TipoEvento.MAESTRO_STOCK_ALTA, TipoEvento.MAESTRO_STOCK_CAMBIADO, TipoEvento.MAESTRO_STOCK_BAJA,
            TipoEvento.MAESTRO_STOCK_RECUPERADO -> que = queEsMaestroStock(ev.tipo, d["tipo"])
            // Los movimientos: el producto, el motivo y la nota; después, la cantidad con signo y el coste.
            TipoEvento.STOCK_ALTA, TipoEvento.STOCK_ENTRADA, TipoEvento.STOCK_CORRECCION, TipoEvento.STOCK_MERMA -> {
                val motivo = d["motivo"]?.let { m -> MotivoCorreccionStock.entries.firstOrNull { it.name == m }?.texto ?: m }
                    ?: d["motivoMerma"]?.let { m -> MotivoMermaStock.entries.firstOrNull { it.name == m }?.texto ?: m }
                sobre = listOfNotNull(nombresStock[ev.entidadId] ?: ev.entidadId, motivo, d["nota"]).joinToString(" · ")
                despues = textoMovimientoStock(d, callarCero = ev.tipo == TipoEvento.STOCK_CORRECCION)
                // El alta apunta también la clasificación con la que se dio (las de antes no la traen).
                if (ev.tipo == TipoEvento.STOCK_ALTA) {
                    despues = listOfNotNull(despues, textoClasificacionAlta(d)).joinToString(" · ").ifEmpty { null }
                }
            }
            // El producto, con su nombre de ahora; después, el lote entero.
            TipoEvento.STOCK_ELABORACION, TipoEvento.STOCK_ELABORACION_DESHECHA -> {
                sobre = nombresStock[ev.entidadId] ?: ev.entidadId
                despues = textoElaboracion(d, deshecha = ev.tipo == TipoEvento.STOCK_ELABORACION_DESHECHA, productosStock)
            }
            // El plato y el formato de ahora (uno dado de baja ya no está en la carta: el plato, si se conoce); antes
            // y después, los ingredientes legibles.
            TipoEvento.ESCANDALLO_CAMBIADO -> {
                sobre = formatos[ev.entidadId] ?: d["productoId"]?.let { platos[it] } ?: ev.entidadId
                antes = textoEscandallo(d["antes"], productosStock)
                despues = textoEscandallo(d["despues"], productosStock)
            }
            // Lo que dijo la comprobación, con los mismos textos que la pestaña Fiscal.
            TipoEvento.CADENA_FISCAL_COMPROBADA ->
                despues = resultadoDeDatos(d)?.let { textosResultado(it).joinToString(" · ") }
            // El fichero que quedó en la carpeta elegida (el nombre real, no el propuesto).
            TipoEvento.COPIA_EXPORTADA -> despues = d["fichero"]
            // La copia que se importó y hasta cuándo llegaban sus datos (vacío = la copia no tenía eventos).
            TipoEvento.COPIA_IMPORTADA -> despues = listOfNotNull(
                d["fichero"]?.ifEmpty { null },
                d["datosHasta"]?.toLongOrNull()?.let { "Datos hasta ${hora(it)}" },
            ).joinToString(" · ").ifEmpty { null }
            // Los rangos que se usaron después de la copia y antes de lo escrito.
            TipoEvento.NUMEROS_PERDIDOS -> despues = d["rangos"]?.ifEmpty { null } ?: "Sin números perdidos"
            // Todo se dice en «qué», con las horas del bar; sin las dos horas, se queda en «Caja apagada».
            TipoEvento.CAJA_APAGADA -> apagonDeDatos(d)?.let { que = textoApagon(it, casos.zona) }
        }
        return LineaRegistro(hora(ev.ts), quien, que, sobre, antes, despues)
    }
}
