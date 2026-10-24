package es.laterraza.tpv.domain.lan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrEmparejamientoTest {

    private val huella = "ab".repeat(32)

    @Test
    fun `ida y vuelta`() {
        val qr = DatosQr("192.168.1.10", 8443, huella, "c0d1g0-_x")
        assertEquals("terraza:1?h=192.168.1.10&p=8443&f=$huella&c=c0d1g0-_x", qr.texto())
        assertEquals(qr, DatosQr.leer(qr.texto()))
    }

    @Test
    fun `los caracteres que lo romperían se codifican`() {
        val qr = DatosQr("mi tablet&co=1", 8443, huella, "a+b/c=d&é")
        val texto = qr.texto()
        assertEquals(1, texto.count { it == '?' })
        assertEquals(3, texto.count { it == '&' })
        assertEquals(qr, DatosQr.leer(texto))
    }

    @Test
    fun `lo que no es un QR de la caja no se lee`() {
        assertNull(DatosQr.leer("https://ejemplo.es"))
        assertNull(DatosQr.leer("terraza:1?h=192.168.1.10&p=0&f=$huella&c=x"))
        assertNull(DatosQr.leer("terraza:1?h=192.168.1.10&p=8443&f=corta&c=x"))
        assertNull(DatosQr.leer("terraza:1?h=192.168.1.10&p=8443&f=$huella"))
        assertNull(DatosQr.leer("terraza:2?h=192.168.1.10&p=8443&f=$huella&c=x"))
    }
}
