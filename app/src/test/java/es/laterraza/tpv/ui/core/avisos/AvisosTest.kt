package es.laterraza.tpv.ui.core.avisos

import es.laterraza.tpv.application.impresion.Salud
import es.laterraza.tpv.application.impresion.Tono
import es.laterraza.tpv.application.impresion.avisos
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import org.junit.Assert.assertEquals
import org.junit.Test

class AvisosTest {

    private val caja = Impresora("imp-caja", "Caja", "192.168.1.50", columnas = 48, tieneCajon = true, creadaTs = Ejemplos.T0)
    private val cocina = Impresora("imp-cocina", "Cocina", "192.168.1.51", columnas = 40, tieneCajon = false, creadaTs = Ejemplos.T0)
    private val barra = Impresora("imp-barra", "Barra", "192.168.1.52", columnas = 48, tieneCajon = false, creadaTs = Ejemplos.T0)
    private val todas = listOf(caja, cocina, barra, barra.copy(id = "imp-baja", nombre = "Vieja", activa = false))
    private val puestos = mapOf(Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id, respaldoId = barra.id))

    private fun t(id: String, tipo: TipoTrabajo = TipoTrabajo.COMANDA, intentos: Int = 0, error: String? = null, creado: Long = Ejemplos.T0) =
        TrabajoImpresion(
            id = id, tipo = tipo, origenId = "o-$id", puestoId = null, intentos = intentos, ultimoError = error,
            estado = if (intentos >= 3) EstadoTrabajo.FALLIDO else EstadoTrabajo.PENDIENTE,
            siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
        )

    private fun vista(
        salud: Salud = Salud(),
        pendientes: List<Pair<TrabajoImpresion, String?>> = emptyList(),
        fallidos: List<Pair<TrabajoImpresion, String?>> = emptyList(),
    ) = avisos(todas, caja.id, puestos, salud, pendientes, fallidos)

    @Test
    fun `la avería no cambia el chip, aunque la impresora esté caída`() {
        val salud = Salud(caidas = setOf(cocina.id), estados = mapOf(cocina.id to EstadoImpresora.SIN_PAPEL))
        val c = vista(salud).impresoras.single { it.id == cocina.id }
        assertEquals("Sin respuesta", c.texto)
        assertEquals(Tono.MAL, c.tono)
        assertEquals("Sin papel", c.averia)
    }

    @Test
    fun `sin avería conocida no hay averia`() {
        val salud = Salud(caidas = setOf(cocina.id), estados = mapOf(barra.id to EstadoImpresora.SIN_RESPUESTA))
        assertEquals(listOf<String?>(null, null, null), vista(salud).impresoras.map { it.averia })
    }

    @Test
    fun `solo las activas y todas listas`() {
        val v = vista()
        assertEquals(listOf("Caja", "Cocina", "Barra"), v.impresoras.map { it.nombre })
        assertEquals(List(3) { "Lista" }, v.impresoras.map { it.texto })
        assertEquals(List(3) { Tono.BIEN }, v.impresoras.map { it.tono })
        assertEquals("192.168.1.51", v.impresoras[1].ip)
        assertEquals(emptyList<String>(), v.bandas)
    }

    @Test
    fun `la prioridad del chip`() {
        val v = vista(
            salud = Salud(
                caidas = setOf(cocina.id),
                estados = mapOf(caja.id to EstadoImpresora.SIN_PAPEL, barra.id to EstadoImpresora.LISTA),
            ),
            pendientes = listOf(
                t("pj-1", intentos = 1, error = "No conecta") to barra.id,
                t("pj-2", error = "Sin papel", creado = Ejemplos.T0 + 1) to caja.id,
            ),
            fallidos = listOf(t("pj-3", intentos = 3, error = "No conecta") to cocina.id),
        )
        assertEquals(listOf("Sin papel", "Sin respuesta", "Reintentando"), v.impresoras.map { it.texto })
        assertEquals(listOf(Tono.AVISO, Tono.MAL, Tono.AVISO), v.impresoras.map { it.tono })
        assertEquals(listOf(1, 0, 1), v.impresoras.map { it.pendientes })
        assertEquals(listOf(0, 1, 0), v.impresoras.map { it.fallidos })
        assertEquals(listOf("Sin papel", "No conecta", "No conecta"), v.impresoras.map { it.ultimoError })
    }

    @Test
    fun `sin respuesta manda aunque no esté caída, y los fallidos antes que la avería`() {
        val v = vista(
            salud = Salud(estados = mapOf(caja.id to EstadoImpresora.SIN_RESPUESTA, cocina.id to EstadoImpresora.TAPA_ABIERTA)),
            fallidos = listOf(t("pj-1", intentos = 3) to cocina.id, t("pj-2", intentos = 3) to cocina.id),
        )
        assertEquals(listOf("Sin respuesta", "2 sin imprimir", "Lista"), v.impresoras.map { it.texto })
    }

    @Test
    fun `un cajón fallido no deja el chip en rojo`() {
        val v = vista(fallidos = listOf(t("pj-1", tipo = TipoTrabajo.CAJON, intentos = 3) to caja.id))
        assertEquals("Lista", v.impresoras.first().texto)
        assertEquals(0, v.impresoras.first().fallidos)
    }

    @Test
    fun `las bandas de caídas`() {
        assertEquals(
            listOf("Caja no responde", "Cocina no responde: las comandas salen por Barra"),
            vista(salud = Salud(caidas = setOf(caja.id, cocina.id))).bandas,
        )
        // Con el respaldo también caído, no hay por dónde.
        assertEquals(
            listOf("Cocina no responde", "Barra no responde"),
            vista(salud = Salud(caidas = setOf(cocina.id, barra.id))).bandas,
        )
    }
}
