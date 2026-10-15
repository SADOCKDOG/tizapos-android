package es.laterraza.tpv.domain.emisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmisorTest {

    private val completo = BorradorEmisor(
        nombreComercial = "Bar de Prueba",
        titular = "Ana Pérez Gómez",
        nif = "12345678Z",
        direccion1 = "Calle Mayor 1",
        direccion2 = "28001 Madrid",
        telefono = "600 000 000",
    )

    private fun campos(b: BorradorEmisor) = erroresEmisor(b).map { it.campo }
    private fun texto(b: BorradorEmisor, campo: String) = erroresEmisor(b).first { it.campo == campo }.texto

    @Test
    fun `un DNI y un NIE válidos pasan, con espacios, guiones, puntos y minúsculas`() {
        assertEquals(ResultadoNif.Valido("12345678Z"), validarNif("12.345.678-z"))
        assertEquals(ResultadoNif.Valido("00000000T"), validarNif(" 00000000 t "))
        assertEquals(ResultadoNif.Valido("87654321X"), validarNif("87654321X"))
        assertEquals(ResultadoNif.Valido("X1234567L"), validarNif("x-1234567-l"))
        assertEquals(ResultadoNif.Valido("Y1234567X"), validarNif("Y1234567X"))
        assertEquals(ResultadoNif.Valido("Z1234567R"), validarNif("Z 1234567 R"))
    }

    @Test
    fun `una letra que no corresponde se rechaza`() {
        assertEquals(ResultadoNif.Letra, validarNif("12345678A"))
        assertEquals(ResultadoNif.Letra, validarNif("X1234567Z"))
    }

    @Test
    fun `longitud mala, prefijo de NIE malo y CIF se rechazan por formato`() {
        assertEquals(ResultadoNif.Formato, validarNif("1234567Z"))
        assertEquals(ResultadoNif.Formato, validarNif("123456789Z"))
        assertEquals(ResultadoNif.Formato, validarNif("W1234567L"))
        assertEquals(ResultadoNif.Formato, validarNif("B12345678"))
        assertEquals(ResultadoNif.Vacio, validarNif("  - "))
    }

    @Test
    fun `una ficha completa no tiene errores`() {
        assertEquals(emptyList<String>(), campos(completo))
    }

    @Test
    fun `titular y NIF son obligatorios, los demás no`() {
        val vacio = BorradorEmisor()
        assertEquals(listOf("titular", "nif"), campos(vacio))
        assertEquals("Falta el nombre y apellidos del titular.", texto(vacio, "titular"))
        assertEquals("Falta el NIF.", texto(vacio, "nif"))
        assertEquals(emptyList<String>(), campos(BorradorEmisor(titular = "Ana Pérez", nif = "12345678Z")))
    }

    @Test
    fun `los mensajes del NIF dicen qué falla`() {
        assertEquals("El NIF debe ser un DNI o un NIE.", texto(completo.copy(nif = "B12345678"), "nif"))
        assertEquals("La letra del NIF no corresponde al número.", texto(completo.copy(nif = "12345678A"), "nif"))
    }

    @Test
    fun `los límites de longitud cuentan sin los espacios de los extremos`() {
        assertEquals(emptyList<String>(), campos(completo.copy(nombreComercial = "  " + "a".repeat(40) + "  ")))
        assertEquals("El nombre comercial admite hasta 40 caracteres.", texto(completo.copy(nombreComercial = "a".repeat(41)), "nombreComercial"))
        assertEquals(emptyList<String>(), campos(completo.copy(titular = "a".repeat(60))))
        assertEquals("El titular admite hasta 60 caracteres.", texto(completo.copy(titular = "a".repeat(61)), "titular"))
        assertEquals("Falta el nombre y apellidos del titular.", texto(completo.copy(titular = "   "), "titular"))
        assertEquals("Cada línea de la dirección admite hasta 42 caracteres.", texto(completo.copy(direccion1 = "a".repeat(43)), "direccion1"))
        assertEquals("Cada línea de la dirección admite hasta 42 caracteres.", texto(completo.copy(direccion2 = "a".repeat(43)), "direccion2"))
        assertEquals(emptyList<String>(), campos(completo.copy(direccion1 = "a".repeat(42), direccion2 = "b".repeat(42))))
    }

    @Test
    fun `el teléfono admite cifras, espacios y un más inicial, con 9 a 15 cifras`() {
        listOf("600000000", "+34 600 000 000", "912 34 56 78", "+".plus("1".repeat(15))).forEach {
            assertEquals(it, emptyList<String>(), campos(completo.copy(telefono = it)))
        }
        listOf("60000000", "1".repeat(16), "600-000-000", "600 000 00+0", "+ 600000000", "tel 600000000").forEach {
            assertEquals(it, "El teléfono no es válido.", texto(completo.copy(telefono = it), "telefono"))
        }
    }

    @Test
    fun `al normalizar se recortan los textos, el NIF va en mayúsculas y los vacíos quedan en nada`() {
        val e = BorradorEmisor(
            nombreComercial = "  ",
            titular = "  Ana   Pérez ",
            nif = "12 345 678-z",
            direccion1 = " Calle Mayor 1 ",
            telefono = " +34  600   000 000 ",
        ).aEmisor("em-1", 5L, "emp-encargado")
        assertEquals(Emisor("em-1", null, "Ana   Pérez", "12345678Z", "Calle Mayor 1", null, "+34 600 000 000", 5L, "emp-encargado"), e)
        assertEquals(e.borrador(), BorradorEmisor(titular = "Ana   Pérez", nif = "12 345 678-z", direccion1 = "Calle Mayor 1", telefono = "+34  600 000 000").normalizado())
    }

    @Test
    fun `el encabezado lleva nombre comercial, titular, NIF, dirección y teléfono, centrados`() {
        val e = completo.aEmisor("em-1", 0L, "emp")
        val lineas = e.lineasCabecera(42)
        assertEquals(listOf("Bar de Prueba", "Ana Pérez Gómez", "NIF: 12345678Z", "Calle Mayor 1", "28001 Madrid", "Tel. 600 000 000"), lineas.map { it.trim() })
        assertEquals(" ".repeat((42 - "NIF: 12345678Z".length) / 2) + "NIF: 12345678Z", lineas[2])
        lineas.forEach { assertTrue(it.length <= 42) }
    }

    @Test
    fun `sin opcionales el encabezado es titular y NIF`() {
        val e = BorradorEmisor(titular = "Ana Pérez", nif = "12345678Z").aEmisor("em-1", 0L, "emp")
        assertEquals(listOf("Ana Pérez", "NIF: 12345678Z"), e.lineasCabecera(42).map { it.trim() })
    }

    @Test
    fun `un titular largo se parte por palabras sin pasar del ancho`() {
        val titular = "María de los Ángeles Fernández-Villaverde de la Concepción" // 58 caracteres
        val e = BorradorEmisor(titular = titular, nif = "12345678Z").aEmisor("em-1", 0L, "emp")
        val lineas = e.lineasCabecera(42)
        assertEquals(listOf("María de los Ángeles Fernández-Villaverde", "de la Concepción", "NIF: 12345678Z"), lineas.map { it.trim() })
        lineas.forEach { assertTrue(it.length <= 42) }
    }

    @Test
    fun `una palabra más larga que el ancho se corta`() {
        val e = BorradorEmisor(titular = "a".repeat(50), nif = "12345678Z").aEmisor("em-1", 0L, "emp")
        assertEquals(listOf("a".repeat(42), "a".repeat(8), "NIF: 12345678Z"), e.lineasCabecera(42).map { it.trim() })
    }

    @Test
    fun `sin emisor el encabezado dice que faltan los datos fiscales`() {
        assertEquals(listOf(" ".repeat((42 - SIN_DATOS_FISCALES.length) / 2) + "Datos fiscales pendientes"), cabeceraTicket(null, 42))
        val e = completo.aEmisor("em-1", 0L, "emp")
        assertEquals(e.lineasCabecera(42), cabeceraTicket(e, 42))
    }

    @Test
    fun `el resumen para el Registro junta los datos que hay`() {
        assertEquals(
            "Bar de Prueba · Ana Pérez Gómez · NIF 12345678Z · Calle Mayor 1 · 28001 Madrid · Tel. 600 000 000",
            completo.aEmisor("em-1", 0L, "emp").resumen(),
        )
        assertEquals("Ana Pérez · NIF 12345678Z", BorradorEmisor(titular = "Ana Pérez", nif = "12345678Z").aEmisor("x", 0L, "e").resumen())
    }
}
