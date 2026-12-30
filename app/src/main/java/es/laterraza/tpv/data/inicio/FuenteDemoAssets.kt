package es.laterraza.tpv.data.inicio

import android.content.Context
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.inicio.BarDemo
import es.laterraza.tpv.application.inicio.CajaSinDatos
import es.laterraza.tpv.application.inicio.CamareroDemo
import es.laterraza.tpv.application.inicio.FuenteDemo
import es.laterraza.tpv.application.inicio.GeneroDemo
import es.laterraza.tpv.application.inicio.ReferenciaDemo
import es.laterraza.tpv.data.copias.CambioDeBase
import es.laterraza.tpv.data.copias.cajaVaciaEn
import es.laterraza.tpv.data.db.PosDatabase
import es.laterraza.tpv.data.seed.leerFicheroCarta
import es.laterraza.tpv.data.seed.sembrar
import es.laterraza.tpv.domain.carta.precioEnEuros
import es.laterraza.tpv.domain.emisor.BorradorEmisor
import es.laterraza.tpv.domain.inventario.RENDIMIENTO_TOTAL
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.leerCantidad
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * La base sin productos (ni de baja), sin zonas con mesas, sin ventas, Z, fiado ni registros fiscales, y con el Registro
 * vacío. Un apagado no cuenta: lo apunta la tablet sola, también en una caja nueva. Con una copia ya lista para entrar al
 * reiniciar tampoco está vacía: el ejemplo le dejaría su PIN.
 */
class CajaSinDatosRoom @Inject constructor(
    @ApplicationContext private val contexto: Context,
    private val db: PosDatabase,
) : CajaSinDatos {
    override suspend fun invoke(): Boolean {
        if (CambioDeBase.hayPendientes(File(contexto.cacheDir, CambioDeBase.DIRECTORIO))) return false
        val c = db.catalog()
        if (c.countProducts() != 0 || c.allAreas().any { it.hasTables }) return false
        // En una transacción: reutiliza la de quien llama (otra conexión esperaría a que acabase) y sale del hilo principal.
        return db.withTransaction { cajaVaciaEn(db.openHelper.writableDatabase) && !hayUso() }
    }

    private fun hayUso(): Boolean =
        db.query("SELECT EXISTS (SELECT 1 FROM audit_events WHERE kind <> ?)", arrayOf<Any>(TipoEvento.CAJA_APAGADA)).use {
            it.moveToFirst()
            it.getInt(0) != 0
    }
}

/** Los ficheros de `assets/demo`. Un dato mal escrito lanza: lo comprueba `CargarDemoTest` con los de verdad. */
class FuenteDemoAssets @Inject constructor(
    @ApplicationContext private val contexto: Context,
    private val db: PosDatabase,
) : FuenteDemo {

    override suspend fun sembrarCarta() = sembrar(db, leerFicheroCarta(leer("demo/carta.json")))

    override suspend fun bar(): BarDemo {
        val b = Json.decodeFromString<BarJson>(leer("demo/bar.json"))
        val unidades = b.stock.associate { it.clave to it.unidad }
        return BarDemo(
            emisor = with(b.emisor) { BorradorEmisor(nombreComercial, titular, nif, direccion1, direccion2, telefono) },
            camareros = b.camareros.map { CamareroDemo(it.nombre, it.pin) },
            clientes = b.clientes,
            stock = b.stock.map {
                GeneroDemo(
                    it.clave, it.nombre, it.unidad, it.familia, it.ubicacion, it.tipo,
                    coste = requireNotNull(precioEnEuros(it.coste)) { "${it.clave}: coste «${it.coste}»" },
                    hay = cantidad(it.clave, it.hay, it.unidad),
                    minimo = it.minimo?.let { m -> cantidad(it.clave, m, it.unidad) },
                )
            },
            referencias = b.referencias.mapValues { (_, lineas) ->
                lineas.map { l ->
                    ReferenciaDemo(l.stock, cantidad(l.stock, l.cantidad, unidades.getValue(l.stock)), l.rendimiento?.let { it * 10 } ?: RENDIMIENTO_TOTAL)
                }
            },
        )
    }

    private fun cantidad(quien: String, texto: String, unidad: UnidadStock) =
        requireNotNull(leerCantidad(texto, unidad)) { "$quien: cantidad «$texto»" }

    private suspend fun leer(fichero: String): String =
        withContext(Dispatchers.IO) { contexto.assets.open(fichero).bufferedReader().use { it.readText() } }
}

@Serializable
private data class BarJson(
    val emisor: EmisorJson,
    val camareros: List<CamareroJson>,
    val clientes: List<String>,
    val stock: List<GeneroJson>,
    val referencias: Map<String, List<LineaJson>>,
)

@Serializable
private data class EmisorJson(
    val nombreComercial: String, val titular: String, val nif: String,
    val direccion1: String, val direccion2: String, val telefono: String,
)

@Serializable
private data class CamareroJson(val nombre: String, val pin: String)

@Serializable
private data class GeneroJson(
    val clave: String, val nombre: String, val unidad: UnidadStock, val familia: String, val ubicacion: String,
    val tipo: TipoArticulo, val coste: String, val hay: String, val minimo: String? = null,
)

/** [rendimiento], en tanto por ciento. */
@Serializable
private data class LineaJson(val stock: String, val cantidad: String, val rendimiento: Int? = null)
