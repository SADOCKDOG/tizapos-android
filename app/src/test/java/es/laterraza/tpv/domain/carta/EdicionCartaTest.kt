package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdicionCartaTest {

    private val familias = setOf("fam-carnes")
    private val puestos = setOf("puesto-cocina")
    private val pases = setOf("pase-principales")
    private var n = 0
    private val ids = { "id-${++n}" }

    private fun borrador(vararg formatos: BorradorFormato, nombre: String = "Secreto") = BorradorPlato(
        id = null, nombre = nombre, familiaId = "fam-carnes", puestoId = "puesto-cocina",
        paseId = "pase-principales", iva = 10, formatos = formatos.toList(), alergenos = emptySet(),
    )

    @Test
    fun `un borrador correcto da el producto con sus formatos en orden`() {
        val r = borrador(BorradorFormato(null, "Plato", "9,00"), BorradorFormato(null, "Ración", "18", "6,5"))
            .aProducto(ids, orden = 3, familias, puestos, pases)
        val p = (r as ResultadoBorrador.Valido).producto
        assertEquals("id-1", p.id)
        assertEquals(listOf("Plato", "Ración"), p.formatos.map { it.nombre })
        assertEquals(listOf(Cents(900), Cents(1800)), p.formatos.map { it.precio })
        assertEquals(Cents(650), p.formatos[1].coste)
        assertEquals(listOf(1, 2), p.formatos.map { it.orden })
        assertEquals(3, p.orden)
    }

    @Test
    fun `los errores van ligados a su campo`() {
        val r = borrador(BorradorFormato(null, "", "0"), BorradorFormato(null, "Ración", "x"), nombre = " ")
            .aProducto(ids, 1, familias, puestos, pases)
        val errores = (r as ResultadoBorrador.NoValido).errores
        assertEquals(listOf("formato.1.precio"), errores.map { it.campo }) // primero, lo que no se puede leer
    }

    @Test
    fun `con los precios legibles se aplican las reglas de la carta`() {
        val r = borrador(BorradorFormato(null, "", "0"), nombre = " ").copy(familiaId = "fam-x", iva = 7)
            .aProducto(ids, 1, familias, puestos, pases)
        val errores = (r as ResultadoBorrador.NoValido).errores
        assertEquals(listOf("nombre", "familia", "iva", "formato.0.nombre", "formato.0.precio"), errores.map { it.campo })
        assertEquals("el precio tiene que ser mayor que 0", errores.last().texto)
    }

    @Test
    fun `sin formatos no se puede guardar`() {
        val r = borrador().aProducto(ids, 1, familias, puestos, pases)
        assertEquals(listOf(ErrorCampo("formatos", "hace falta al menos un formato")), (r as ResultadoBorrador.NoValido).errores)
    }

    @Test
    fun `al editar se conservan los identificadores`() {
        val p = (borrador(BorradorFormato(null, "Plato", "9")).aProducto(ids, 1, familias, puestos, pases) as ResultadoBorrador.Valido).producto
        val otra = BorradorPlato.desde(p).copy(nombre = "Secreto ibérico")
        val q = (otra.aProducto(ids, 1, familias, puestos, pases) as ResultadoBorrador.Valido).producto
        assertEquals(p.id, q.id)
        assertEquals(p.formatos.map { it.id }, q.formatos.map { it.id })
        assertEquals("9,00", BorradorPlato.desde(p).formatos.single().precio)
    }

    @Test
    fun `el resumen sirve para el antes y el después de la auditoría`() {
        val p = (borrador(BorradorFormato(null, "Plato", "9")).aProducto(ids, 1, familias, puestos, pases) as ResultadoBorrador.Valido).producto
        assertTrue(p.resumen().contains("formatos=Plato 900"))
    }

    @Test
    fun `una familia necesita nombre`() {
        assertEquals(listOf(ErrorCampo("nombre", "falta el nombre")), erroresFamilia("  "))
        assertEquals(emptyList<ErrorCampo>(), erroresFamilia("Carnes"))
    }
}
