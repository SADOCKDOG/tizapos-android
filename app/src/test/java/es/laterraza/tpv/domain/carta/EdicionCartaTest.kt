package es.laterraza.tpv.domain.carta

import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdicionCartaTest {

    private val familias = setOf("fam-carnes")
    private val puestos = setOf("puesto-cocina")
    private val pases = setOf("pase-principales")
    private val maestros = es.laterraza.tpv.domain.Ejemplos.NOMBRES_FORMATO
    private var n = 0
    private val ids = { "id-${++n}" }

    private fun borrador(vararg formatos: BorradorFormato, nombre: String = "Secreto") = BorradorPlato(
        id = null, nombre = nombre, familiaId = "fam-carnes", puestoId = "puesto-cocina",
        paseId = "pase-principales", iva = 10, formatos = formatos.toList(), alergenos = emptySet(),
    )

    @Test
    fun `un borrador correcto da el producto con sus formatos en orden`() {
        val r = borrador(BorradorFormato(null, "fn-plato", "9,00"), BorradorFormato(null, "fn-racion", "18", "6,5"))
            .aProducto(ids, orden = 3, familias, puestos, pases, maestros)
        val p = (r as ResultadoBorrador.Valido).producto
        assertEquals("id-1", p.id)
        assertEquals(listOf("Plato", "Ración"), p.formatos.map { it.nombre })
        assertEquals(listOf("fn-plato", "fn-racion"), p.formatos.map { it.nombreId })
        assertEquals(listOf(Cents(900), Cents(1800)), p.formatos.map { it.precio })
        assertEquals(Cents(650), p.formatos[1].coste)
        assertEquals(listOf(1, 2), p.formatos.map { it.orden })
        assertEquals(3, p.orden)
    }

    @Test
    fun `los errores van ligados a su campo`() {
        val r = borrador(BorradorFormato(null, "fn-plato", "0"), BorradorFormato(null, "fn-racion", "x"), nombre = " ")
            .aProducto(ids, 1, familias, puestos, pases, maestros)
        val errores = (r as ResultadoBorrador.NoValido).errores
        assertEquals(listOf("formato.1.precio"), errores.map { it.campo }) // primero, lo que no se puede leer
    }

    @Test
    fun `un precio en blanco dice que falta y uno mal escrito dice cuál`() {
        val r = borrador(BorradorFormato(null, "fn-plato", ""), BorradorFormato(null, "fn-racion", "  "), BorradorFormato(null, "fn-tapa", "x"))
            .aProducto(ids, 1, familias, puestos, pases, maestros)
        assertEquals(
            listOf("falta el precio", "falta el precio", "precio no válido «x»"),
            (r as ResultadoBorrador.NoValido).errores.map { it.texto },
        )
    }

    @Test
    fun `con los precios legibles se aplican las reglas de la carta`() {
        val r = borrador(BorradorFormato(null, "fn-plato", "0"), nombre = " ").copy(familiaId = "fam-x", iva = 7)
            .aProducto(ids, 1, familias, puestos, pases, maestros)
        val errores = (r as ResultadoBorrador.NoValido).errores
        assertEquals(listOf("nombre", "familia", "iva", "formato.0.precio"), errores.map { it.campo })
        assertEquals("el precio tiene que ser mayor que 0", errores.last().texto)
    }

    @Test
    fun `sin formatos no se puede guardar`() {
        val r = borrador().aProducto(ids, 1, familias, puestos, pases, maestros)
        assertEquals(listOf(ErrorCampo("formatos", "hace falta al menos un formato")), (r as ResultadoBorrador.NoValido).errores)
    }

    @Test
    fun `al editar se conservan los identificadores`() {
        val p = (borrador(BorradorFormato(null, "fn-plato", "9")).aProducto(ids, 1, familias, puestos, pases, maestros) as ResultadoBorrador.Valido).producto
        val otra = BorradorPlato.desde(p).copy(nombre = "Secreto ibérico")
        val q = (otra.aProducto(ids, 1, familias, puestos, pases, maestros) as ResultadoBorrador.Valido).producto
        assertEquals(p.id, q.id)
        assertEquals(p.formatos.map { it.id }, q.formatos.map { it.id })
        assertEquals("9,00", BorradorPlato.desde(p).formatos.single().precio)
    }

    @Test
    fun `el resumen sirve para el antes y el después de la auditoría`() {
        val p = (borrador(BorradorFormato(null, "fn-plato", "9")).aProducto(ids, 1, familias, puestos, pases, maestros) as ResultadoBorrador.Valido).producto
        assertTrue(p.resumen().contains("formatos=Plato 900"))
    }

    @Test
    fun `una familia necesita nombre`() {
        assertEquals(listOf(ErrorCampo("nombre", "falta el nombre")), erroresFamilia("  "))
        assertEquals(emptyList<ErrorCampo>(), erroresFamilia("Carnes"))
    }

    @Test
    fun `un formato sin maestro válido pide elegir un nombre`() {
        val baja = maestros.map { if (it.id == "fn-tapa") it.copy(activo = false) else it }
        val r = borrador(BorradorFormato(null, "", "3"), BorradorFormato(null, "fn-tapa", "3"), BorradorFormato(null, "fn-nada", "3"))
            .aProducto(ids, 1, familias, puestos, pases, baja)
        val errores = (r as ResultadoBorrador.NoValido).errores
        assertEquals(listOf("formato.0.nombre", "formato.1.nombre", "formato.2.nombre"), errores.map { it.campo })
        assertTrue(errores.all { it.texto == "elige un nombre de formato" })
    }

    @Test
    fun `un maestro repetido en el mismo plato se rechaza`() {
        val r = borrador(BorradorFormato(null, "fn-tapa", "3"), BorradorFormato(null, "fn-tapa", "4"))
            .aProducto(ids, 1, familias, puestos, pases, maestros)
        val e = (r as ResultadoBorrador.NoValido).errores.single()
        assertEquals("formato.1.nombre", e.campo)
        assertEquals("este formato ya está en el producto", e.texto)
    }

    @Test
    fun `coste mayor que el precio es un aviso, no un error`() {
        val b = borrador(BorradorFormato(null, "fn-tapa", "3", "4"))
        val r = b.aProducto(ids, 1, familias, puestos, pases, maestros)
        assertTrue(r is ResultadoBorrador.Valido)
        assertEquals(listOf(ErrorCampo("formato.0.coste", AVISO_COSTE)), (r as ResultadoBorrador.Valido).avisos)
        assertEquals(listOf(ErrorCampo("formato.0.coste", AVISO_COSTE)), b.avisos())
    }

    @Test
    fun `desde un producto el borrador lleva el id del maestro`() {
        val b = BorradorPlato.desde(es.laterraza.tpv.domain.Ejemplos.SECRETO)
        assertEquals(listOf("fn-plato", "fn-racion"), b.formatos.map { it.nombreId })
    }

    @Test
    fun descripcionDeMasDe200SeRechaza() {
        fun conDescripcion(d: String) = borrador(BorradorFormato(null, "fn-plato", "9")).copy(descripcion = d)
            .aProducto(ids, 1, familias, puestos, pases, maestros)
        assertEquals(
            listOf(ErrorCampo("descripcion", "la descripción no puede pasar de 200 caracteres")),
            (conDescripcion("x".repeat(201)) as ResultadoBorrador.NoValido).errores,
        )
        // Los espacios de los lados no cuentan ni se guardan.
        assertEquals("x".repeat(200), (conDescripcion(" " + "x".repeat(200) + " ") as ResultadoBorrador.Valido).producto.descripcion)
    }

    @Test
    fun `el borrador de un producto lleva su descripción y sus marcas`() {
        val p = es.laterraza.tpv.domain.Ejemplos.SECRETO.copy(descripcion = "Con patatas", fueraDeCarta = true, alergenosRevisados = true)
        val b = BorradorPlato.desde(p)
        assertEquals(listOf("Con patatas", true, true), listOf(b.descripcion, b.fueraDeCarta, b.alergenosRevisados))
    }

    @Test
    fun `el resumen lleva los campos nuevos solo si no son los de fábrica`() {
        val p = es.laterraza.tpv.domain.Ejemplos.SECRETO
        assertTrue(p.resumen().substringAfterLast("; ").startsWith("alergenos="))
        assertTrue(
            p.copy(descripcion = "Rico; mucho", fueraDeCarta = true, alergenosRevisados = true).resumen()
                .endsWith("; fueraDeCarta=1; alergenosRevisados=1; descripcion=Rico; mucho"),
        )
        assertEquals("nombre=Carnes; orden=1", Familia("f", "Carnes", 1).resumen())
        assertEquals("nombre=Carnes; orden=1; enWeb=0", Familia("f", "Carnes", 1, enWeb = false).resumen())
    }
}
