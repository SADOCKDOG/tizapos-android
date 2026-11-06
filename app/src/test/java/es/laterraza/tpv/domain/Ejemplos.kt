package es.laterraza.tpv.domain

import es.laterraza.tpv.domain.carta.Formato
import es.laterraza.tpv.domain.carta.NombreFormato
import es.laterraza.tpv.domain.carta.Producto
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.Gastado
import es.laterraza.tpv.domain.cuenta.LineaCuenta
import es.laterraza.tpv.domain.cuenta.MotivoAnulacion
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.money.VatRate
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.Puesto
import es.laterraza.tpv.domain.sala.Zona
import java.util.concurrent.atomic.AtomicInteger

/** Datos de prueba compartidos. Los identificadores coinciden con el fixture de Room. */
object Ejemplos {
    const val T0 = 1_760_000_000_000L
    val ACTOR = Actor("emp-encargado", "core")

    /** El camarero genérico, identificado en la tablet: para probar lo que pide permiso. */
    val CAMARERO_TABLET = Actor("emp-camarero", "core")

    /** Datos inventados: el DNI 12345678Z tiene la letra bien, pero no es de nadie del bar. */
    val EMISOR = Emisor(
        "emisor-1", "Bar de Prueba", "Ana Pérez Gómez", "12345678Z",
        "Calle Mayor 1", "28001 Madrid", "600 000 000", T0, "emp-encargado",
    )

    val INTERIOR = Zona("zona-interior", "Interior", tieneMesas = true, orden = 1)
    val BARRA = Zona("zona-barra", "Barra", tieneMesas = false, orden = 3)
    val I1 = Mesa("mesa-i1", INTERIOR.id, "I1", plazas = 4, orden = 1)

    val BEBIDAS = Pase("pase-bebidas", "Bebidas", orden = 1, marchaAlEnviar = true)
    val PRIMEROS = Pase("pase-primeros", "Primeros", orden = 2, marchaAlEnviar = true)
    val SEGUNDOS = Pase("pase-segundos", "Segundos", orden = 3, marchaAlEnviar = false)
    val PASES = listOf(BEBIDAS, PRIMEROS, SEGUNDOS).associateBy { it.id }

    val COCINA = Puesto("puesto-cocina", "Cocina", avisaPedidosBarra = true, esCocina = true)
    val PUESTO_BARRA = Puesto("puesto-barra", "Barra", avisaPedidosBarra = false)
    val PUESTOS = listOf(COCINA, PUESTO_BARRA).associateBy { it.id }

    val NOMBRES_FORMATO = listOf(
        NombreFormato("fn-tapa", "Tapa", 1),
        NombreFormato("fn-media-racion", "Media Ración", 2),
        NombreFormato("fn-plato", "Plato", 3),
        NombreFormato("fn-cana", "Caña", 4),
        NombreFormato("fn-racion", "Ración", 5),
        NombreFormato("fn-unidad", "Unidad", 6),
    )

    val CANA = Producto(
        id = "prod-cana", familiaId = "fam-bebidas", nombre = "Caña", iva = VatRate.REDUCED,
        puestoId = PUESTO_BARRA.id, paseId = BEBIDAS.id,
        formatos = listOf(Formato("fmt-cana", "prod-cana", "Caña", Cents.of(1, 50), coste = null, orden = 1, nombreId = "fn-cana")),
        orden = 1,
    )
    val ENSALADA = Producto(
        id = "prod-ensalada", familiaId = "fam-varios", nombre = "Ensalada mixta", iva = VatRate.REDUCED,
        puestoId = COCINA.id, paseId = PRIMEROS.id,
        formatos = listOf(Formato("fmt-ensalada", "prod-ensalada", "Unidad", Cents.of(8), coste = Cents.of(2, 40), orden = 1, nombreId = "fn-unidad")),
        orden = 1,
    )
    val SECRETO = Producto(
        id = "prod-secreto", familiaId = "fam-carnes", nombre = "Secreto ibérico", iva = VatRate.REDUCED,
        puestoId = COCINA.id, paseId = SEGUNDOS.id,
        formatos = listOf(
            Formato("fmt-secreto-plato", "prod-secreto", "Plato", Cents.of(9), coste = null, orden = 1, nombreId = "fn-plato"),
            Formato("fmt-secreto-racion", "prod-secreto", "Ración", Cents.of(18), coste = null, orden = 2, nombreId = "fn-racion"),
        ),
        orden = 1,
    )

    val ROTURA = MotivoAnulacion("vr-rotura", "Rotura o caída", Gastado.SI, exigeNota = false, orden = 1)
    val ERROR_AL_PEDIR = MotivoAnulacion("vr-error-pedir", "Error al pedir", Gastado.NO, exigeNota = false, orden = 4)
    val CAMBIO_DE_IDEA = MotivoAnulacion("vr-cambio-idea", "El cliente cambió de idea", Gastado.SEGUN_ESTADO, exigeNota = false, orden = 5)
    val OTRO = MotivoAnulacion("vr-otro", "Otro", Gastado.SEGUN_ESTADO, exigeNota = true, orden = 7)
    val MOTIVOS = listOf(ROTURA, ERROR_AL_PEDIR, CAMBIO_DE_IDEA, OTRO)

    private val contador = AtomicInteger()

    fun mesaI1(): Cuenta = Cuenta.deMesa("cuenta-1", I1, comensales = 2, ts = T0, actor = ACTOR)

    fun barra(nombre: String = "Paco"): Cuenta = Cuenta.deBarra("cuenta-b", BARRA.id, nombre, T0, ACTOR)

    fun linea(
        producto: Producto,
        formato: Formato = producto.formatos.first(),
        cantidad: Int = 1,
        nota: String? = null,
        id: String = "l-${contador.incrementAndGet()}",
    ): LineaCuenta = LineaCuenta.nueva(id, producto, formato, cantidad, nota, T0, ACTOR)

    /** Generador de identificadores para las operaciones que crean comandas. */
    fun ids(): () -> String {
        val n = AtomicInteger()
        return { "c-${n.incrementAndGet()}" }
    }
}
