package es.laterraza.tpv.domain.impresion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImpresoraTest {

    private val barra = Impresora("imp-1", "Barra", "192.168.1.50", 9100, 48, tieneCajon = true, activa = true, creadaTs = 0L)
    private fun errores(b: BorradorImpresora, otras: List<Impresora> = emptyList()) =
        erroresImpresora(b, otras).associate { it.campo to it.texto }

    @Test
    fun `una IPv4 son cuatro números de 0 a 255 sin ceros delante`() {
        listOf("192.168.1.50", "10.0.0.1", "0.0.0.0", "255.255.255.255").forEach { assertTrue(it, esIpv4(it)) }
        listOf("", "192.168.1", "192.168.1.256", "192.168.01.5", "a.b.c.d", "192.168.1.50.1", "192.168..1", " 192.168.1.50", "1234.1.1.1")
            .forEach { assertFalse(it, esIpv4(it)) }
    }

    @Test
    fun `una IP de red local es 10, 172 de 16 a 31 o 192 168`() {
        listOf("10.0.0.1", "10.255.255.254", "172.16.0.1", "172.31.255.1", "192.168.1.50", "192.168.0.1")
            .forEach { assertTrue(it, esIpPrivada(it)) }
        listOf("92.168.1.113", "8.8.8.8", "172.15.0.1", "172.32.0.1", "192.169.1.1", "11.0.0.1", "127.0.0.1", "0.0.0.0", "192.168.1")
            .forEach { assertFalse(it, esIpPrivada(it)) }
    }

    @Test
    fun `el alta no admite una IP fuera de la red local`() {
        assertEquals(
            "Esa IP no es de la red del bar: empieza por 192.168., 10. o 172.16 a 172.31.",
            errores(BorradorImpresora("Barra", "92.168.1.113", "9100", 48))["host"],
        )
        assertEquals("Escribe una IP como 192.168.1.50", errores(BorradorImpresora("Barra", "92.168.1", "9100", 48))["host"])
    }

    @Test
    fun `un borrador bien escrito no tiene errores`() {
        assertEquals(emptyMap<String, String>(), errores(BorradorImpresora("Barra", " 192.168.1.50 ", "9100", 48, true)))
    }

    @Test
    fun `cada campo mal escrito tiene su texto`() {
        val e = errores(BorradorImpresora(nombre = "  ", host = "192.168.1", puerto = "70000", columnas = 50))
        assertEquals("Escribe un nombre", e["nombre"])
        assertEquals("Escribe una IP como 192.168.1.50", e["host"])
        assertEquals("Puerto entre 1 y 65535", e["puerto"])
        assertEquals("Elige 48, 42, 40 o 33 columnas", e["columnas"])
        assertEquals("Puerto entre 1 y 65535", errores(BorradorImpresora("B", "10.0.0.1", "0"))["puerto"])
        assertEquals("Puerto entre 1 y 65535", errores(BorradorImpresora("B", "10.0.0.1", "abc"))["puerto"])
    }

    @Test
    fun `no puede haber dos activas en la misma IP y puerto`() {
        val b = BorradorImpresora("Cocina", "192.168.1.50", "9100", 48)
        assertEquals("Ya hay otra impresora activa en esa IP y puerto", errores(b, listOf(barra))["host"])
        assertEquals(null, errores(b.copy(puerto = "9101"), listOf(barra))["host"])
    }

    @Test
    fun `el borrador se aplica recortado y conserva id, alta y estado`() {
        val b = BorradorImpresora(" Barra nueva ", " 192.168.1.60 ", " 9101 ", 42, false)
        val i = b.aplicarA(barra.copy(activa = false))
        assertEquals(Impresora("imp-1", "Barra nueva", "192.168.1.60", 9101, 42, false, activa = false, creadaTs = 0L), i)
        assertEquals(Impresora("imp-9", "Barra nueva", "192.168.1.60", 9101, 42, false, activa = true, creadaTs = 7L), b.aImpresora("imp-9", 7L))
        assertEquals(BorradorImpresora("Barra", "192.168.1.50", "9100", 48, true), barra.borrador())
    }

    @Test
    fun `el resumen dice dirección, columnas y cajón`() {
        assertEquals("192.168.1.50:9100 · 48 col · con cajón", barra.resumen())
        assertEquals("192.168.1.50:9100 · 48 col · sin cajón", barra.copy(tieneCajon = false).resumen())
    }

    @Test
    fun `fila y cortar no se pasan del ancho`() {
        assertEquals("IP        10.0.0.1:9100", fila("IP", "10.0.0.1:9100", 23))
        assertEquals("Impresora larg… Caja", fila("Impresora larguísima", "Caja", 20))
        assertEquals("Cocina", cortar("Cocina", 10))
        assertEquals("Cocina ca…", cortar("Cocina caliente", 10))
    }
}
