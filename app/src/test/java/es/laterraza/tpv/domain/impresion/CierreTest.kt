package es.laterraza.tpv.domain.impresion

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.caja.Arqueo
import es.laterraza.tpv.domain.caja.Cierre
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Movimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.cuenta.TotalFiado
import es.laterraza.tpv.domain.money.Cents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CierreTest {

    private val madrid = ZoneId.of("Europe/Madrid")

    // T0 es 2025-10-09T08:53:20Z: en Madrid, las 10:53 del 9 de octubre.
    private val apertura = Ejemplos.T0 - 3_600_000
    private val cierreTs = Ejemplos.T0 + 4 * 3_600_000

    private fun mov(id: String, motivo: MotivoMovimiento, cents: Long, nota: String? = null) =
        Movimiento(id, "t1", Ejemplos.T0 + 600_000, motivo, Cents(cents), nota, "emp-encargado")

    private fun resumen(
        familias: List<LineaResumen> = listOf(LineaResumen("Bebidas", 3, Cents.of(40)), LineaResumen("Raciones", 2, Cents.of(35, 50))),
        zonas: List<LineaResumen> = listOf(LineaResumen("Barra", 2, Cents.of(30)), LineaResumen("Interior", 1, Cents.of(45, 50))),
        movimientos: List<Movimiento> = listOf(
            mov("m1", MotivoMovimiento.CAMBIO, 2000),
            mov("m2", MotivoMovimiento.PAGO_PROVEEDOR, 1500, "Hielo"),
        ),
        aperturas: List<Pair<Long, String>> = listOf(Ejemplos.T0 to "Dar cambio a un cliente"),
    ) = ResumenCaja(
        jornada = LocalDate.of(2025, 10, 9), abiertoTs = apertura, abiertoPor = "emp-encargado", hastaTs = cierreTs,
        numeroTickets = 3, primerTicket = "T-000001", ultimoTicket = "T-000003",
        total = Cents.of(75, 50),
        iva = listOf(Triple(21, Cents.of(10), Cents.of(2, 10)), Triple(10, Cents.of(55, 45), Cents.of(7, 95))),
        porPago = listOf(LineaResumen("Efectivo", 3, Cents.of(75, 50))),
        porFamilia = familias, porZona = zonas,
        invitaciones = 2 to Cents.of(3), anulaciones = 1 to Cents.of(1, 50),
        aperturasCajon = aperturas, movimientos = movimientos,
        arqueo = Arqueo(Cents.of(150), Cents.of(75, 50), Cents.of(20), Cents.of(15)),
    )

    private fun cierre(
        contado: Cents = Cents.of(230, 50), motivo: MotivoDescuadre? = null, nota: String? = null, n: Int = 3,
    ): Cierre {
        val esperado = Cents.of(230, 50)
        return Cierre(cierreTs, "emp-encargado", Recuento.deTotal(contado), esperado, contado - esperado, motivo, nota, n)
    }

    private fun maqueta(r: ResumenCaja, c: Cierre?, emisor: Emisor?, zona: ZoneId, columnas: Int, copia: Boolean = false) =
        maquetaResumen(r, c, emisor, zona, columnas, copia) {
            when (it) {
                "emp-encargado" -> "Encargado"
                "emp-paco" -> "Paco"
                else -> it
            }
        }

    private fun lineas(r: ResumenCaja, c: Cierre?, columnas: Int = 48, copia: Boolean = false) =
        maqueta(r, c, Ejemplos.EMISOR, madrid, columnas, copia).lineas(columnas)

    /** Ninguna línea ya compuesta (centrada, con el doble ancho contado) pasa del papel. */
    private fun assertCabe(d: Documento, columnas: Int) {
        d.lineas(columnas).forEach { assertTrue("«$it» ocupa ${it.length} de $columnas columnas", it.length <= columnas) }
        // El doble ancho gasta dos columnas por carácter: `lineas` ya lo cuenta al centrar, pero el texto en sí debe caber.
        d.bloques.filterIsInstance<Bloque.Texto>().forEach {
            val ocupa = it.texto.length * if (it.estilo.dobleAncho) 2 else 1
            assertTrue("«${it.texto}» ocupa $ocupa de $columnas columnas", ocupa <= columnas)
        }
    }

    @Test
    fun `el informe X no lleva arqueo ni número de Z`() {
        val t = lineas(resumen(), null)
        assertTrue(t.any { it.trim() == "INFORME X" })
        assertFalse(t.any { it.contains("CIERRE") || it.contains("Z-0") })
        assertFalse(t.any { it.trim() == "Arqueo" || it.startsWith("Contado") || it.startsWith("Esperado") })
    }

    @Test
    fun `el cierre lleva el número de Z y el arqueo`() {
        val t = lineas(resumen(), cierre())
        assertTrue(t.any { it.trim() == "CIERRE Z-0003" })
        assertTrue(t.contains("Arqueo"))
        assertTrue(t.contains(fila("Fondo", "150,00 €", 48)))
        assertTrue(t.contains(fila("Esperado", "230,50 €", 48)))
        assertTrue(t.contains(fila("Contado", "230,50 €", 48)))
    }

    @Test
    fun `jornada, apertura y cierre con hora y quién`() {
        val t = lineas(resumen(), cierre())
        assertTrue(t.contains(fila("Jornada", "09/10/2025", 48)))
        assertTrue(t.contains(fila("Apertura", "09/10 09:53 Encargado", 48)))
        assertTrue(t.contains(fila("Cierre", "09/10 14:53 Encargado", 48)))
    }

    @Test
    fun `el informe X dice hasta qué hora llega`() {
        val t = lineas(resumen(), null)
        assertTrue(t.contains(fila("Hasta", "09/10 14:53", 48)))
    }

    @Test
    fun `el cierre dice cuánto deben los clientes, y los Z de antes no llevan el bloque`() {
        val t = lineas(resumen().copy(fiado = TotalFiado(Cents.of(123), clientesConDeuda = 4)), cierre())
        assertTrue(t.any { it.trim() == "Fiado pendiente" })
        assertTrue(t.contains(fila("Total pendiente", "123,00 €", 48)))
        assertTrue(t.contains(fila("Clientes con deuda", "4", 48)))
        assertFalse(t.any { it.contains("por revisar") })
        assertFalse(lineas(resumen(), cierre()).any { it.contains("Fiado pendiente") })
    }

    @Test
    fun `los saldos por revisar se dicen aparte`() {
        val t = lineas(resumen().copy(fiado = TotalFiado(Cents.of(5), clientesConDeuda = 1, porRevisar = 2)), cierre())
        assertTrue(t.contains(fila("Saldo por revisar", "2", 48)))
    }

    @Test
    fun `ventas con total, tickets, primero, último e IVA en tres columnas`() {
        val t = lineas(resumen(), cierre())
        assertTrue(t.contains(fila("TOTAL", "75,50 €", 48)))
        assertTrue(t.contains(fila("Tickets", "3", 48)))
        assertTrue(t.contains(fila("Primero", "T-000001", 48)))
        assertTrue(t.contains(fila("Último", "T-000003", 48)))
        assertTrue(t.any { it.startsWith("IVA") && it.contains("Base") && it.endsWith("Cuota") })
        assertTrue(t.any { it.startsWith("21 %") && it.contains("10,00 €") && it.endsWith("2,10 €") })
        assertTrue(t.any { it.startsWith("10 %") && it.contains("55,45 €") && it.endsWith("7,95 €") })
    }

    @Test
    fun `lleva todas las secciones`() {
        val t = lineas(resumen(), cierre())
        listOf(
            "Por forma de pago", "Por familia", "Por zona", "Invitaciones", "Anulaciones", "Cajón sin cobro", "Entradas y salidas",
        ).forEach { assertTrue("falta $it", t.contains(it)) }
        assertTrue(t.contains(fila("Efectivo", "3  75,50 €", 48)))
        assertTrue(t.contains(fila("Bebidas", "3  40,00 €", 48)))
        assertTrue(t.contains(fila("Interior", "1  45,50 €", 48)))
        assertTrue(t.contains(fila("2 unidades", "3,00 €", 48)))
        assertTrue(t.contains(fila("1 unidad", "1,50 €", 48)))
        assertTrue(t.any { it.contains("Dar cambio a un cliente") && it.startsWith("10:53") })
        assertTrue(t.contains(fila("11:03 Cambio", "+20,00 €", 48)))
        assertTrue(t.contains(fila("11:03 Pago a proveedor", "-15,00 €", 48)))
        assertTrue(t.any { it.trim() == "Nota: Hielo" })
    }

    @Test
    fun `el bloque Por camarero va tras Por zona, con el nombre, los tickets y el importe`() {
        val r = resumen().copy(
            porCamarero = listOf(LineaResumen("emp-paco", 2, Cents.of(45, 50)), LineaResumen("emp-encargado", 1, Cents.of(30))),
        )
        val t = lineas(r, cierre())
        val zona = t.indexOf("Por zona")
        val camarero = t.indexOf("Por camarero")
        assertTrue(zona >= 0 && camarero > zona)
        assertTrue(camarero < t.indexOf("Invitaciones"))
        assertEquals(fila("Paco", "2  45,50 €", 48), t[camarero + 1])
        assertEquals(fila("Encargado", "1  30,00 €", 48), t[camarero + 2])
        // También en el informe X.
        assertTrue(lineas(r, null).contains(fila("Paco", "2  45,50 €", 48)))
    }

    @Test
    fun `sin líneas por camarero no hay bloque, como en los Z de antes`() {
        assertFalse(lineas(resumen(), cierre()).any { it.contains("Por camarero") })
        assertFalse(lineas(resumen(), null).any { it.contains("Por camarero") })
    }

    @Test
    fun `el bloque Cobros de fiado va en el X y en el Z, con el número y el importe por forma de pago`() {
        val r = resumen().copy(
            cobrosFiado = listOf(LineaResumen("Efectivo", 2, Cents.of(15)), LineaResumen("Tarjeta (manual)", 1, Cents.of(7))),
        )
        for (c in listOf(cierre(), null)) {
            val t = lineas(r, c)
            val fiado = t.indexOf("Cobros de fiado")
            assertTrue(fiado > t.indexOf("Por zona"))
            assertTrue(fiado < t.indexOf("Invitaciones"))
            assertEquals(fila("Efectivo", "2  15,00 €", 48), t[fiado + 1])
            assertEquals(fila("Tarjeta (manual)", "1  7,00 €", 48), t[fiado + 2])
        }
    }

    @Test
    fun `sin cobros de fiado no hay bloque, y un Z de antes se reimprime igual`() {
        assertFalse(lineas(resumen(), cierre()).any { it.contains("Cobros de fiado") })
        assertFalse(lineas(resumen(), null).any { it.contains("Cobros de fiado") })
        // Un Z guardado antes de esta entrega, leído de su JSON, sale igual que el resumen sin el bloque.
        val json = kotlinx.serialization.json.Json.encodeToString(ResumenCaja.serializer(), resumen())
        val leido = kotlinx.serialization.json.Json.decodeFromString(ResumenCaja.serializer(), json)
        assertEquals(lineas(resumen(), cierre(), copia = true), lineas(leido, cierre(), copia = true))
    }

    @Test
    fun `los cobros con tarjeta sin número salen debajo de las formas de pago, en el X y en el Z`() {
        val r = resumen().copy(sinNumeroOperacion = 2)
        for (c in listOf(cierre(), null)) {
            val t = lineas(r, c)
            val formas = t.indexOf("Por forma de pago")
            assertEquals("Sin nº de operación: 2", t[formas + 1 + r.porPago.size])
            assertTrue(t.indexOf("Sin nº de operación: 2") < t.indexOf("Por familia"))
        }
        listOf(32, 33, 48).forEach { assertCabe(maqueta(r, cierre(), Ejemplos.EMISOR, madrid, it), it) }
    }

    @Test
    fun `sin cobros con tarjeta sin número no sale la línea, y un Z de antes se lee con 0`() {
        assertFalse(lineas(resumen(), cierre()).any { it.contains("Sin nº de operación") })
        assertFalse(lineas(resumen(), null).any { it.contains("Sin nº de operación") })
        val json = kotlinx.serialization.json.Json.encodeToString(ResumenCaja.serializer(), resumen())
        assertFalse(json.contains("sinNumeroOperacion"))
        val leido = kotlinx.serialization.json.Json.decodeFromString(ResumenCaja.serializer(), json)
        assertEquals(0, leido.sinNumeroOperacion)
        assertEquals(lineas(resumen(), cierre(), copia = true), lineas(leido, cierre(), copia = true))
        // Y el que lo lleva, lo guarda.
        val con = resumen().copy(sinNumeroOperacion = 3)
        val vuelta = kotlinx.serialization.json.Json.decodeFromString(
            ResumenCaja.serializer(), kotlinx.serialization.json.Json.encodeToString(ResumenCaja.serializer(), con),
        )
        assertEquals(3, vuelta.sinNumeroOperacion)
    }

    @Test
    fun `sobran y faltan con su motivo y nota`() {
        val sobran = lineas(resumen(), cierre(Cents.of(232, 50), MotivoDescuadre.ERROR_AL_CONTAR))
        assertTrue(sobran.contains(fila("Sobran", "2,00 €", 48)))
        assertTrue(sobran.contains("Motivo: Error al contar"))

        val faltan = lineas(resumen(), cierre(Cents.of(228, 50), MotivoDescuadre.OTRO, "Se cayó una moneda"))
        assertTrue(faltan.contains(fila("Faltan", "2,00 €", 48)))
        assertTrue(faltan.contains("Motivo: Otro"))
        assertTrue(faltan.contains("Nota: Se cayó una moneda"))

        val justo = lineas(resumen(), cierre())
        assertTrue(justo.contains(fila("Descuadre", "0,00 €", 48)))
        assertFalse(justo.any { it.startsWith("Motivo") })
    }

    @Test
    fun `COPIA solo si se pide`() {
        assertTrue(lineas(resumen(), cierre(), copia = true).any { it.trim() == "COPIA" })
        assertFalse(lineas(resumen(), cierre()).any { it.contains("COPIA") })
    }

    @Test
    fun `la copia sale igual que el original salvo COPIA`() {
        val original = maqueta(resumen(), cierre(), Ejemplos.EMISOR, madrid, 48).bloques
        val copia = maqueta(resumen(), cierre(), Ejemplos.EMISOR, madrid, 48, copia = true).bloques
        assertEquals(original, copia.drop(2))
    }

    @Test
    fun `sin ventas ni movimientos se dice y no se rompe`() {
        val vacio = resumen(
            familias = emptyList(), zonas = emptyList(), movimientos = emptyList(), aperturas = emptyList(),
        ).copy(
            numeroTickets = 0, primerTicket = null, ultimoTicket = null, total = Cents.ZERO,
            iva = emptyList(), porPago = emptyList(), invitaciones = 0 to Cents.ZERO, anulaciones = 0 to Cents.ZERO,
        )
        val t = lineas(vacio, null)
        assertTrue(t.contains(fila("TOTAL", "0,00 €", 48)))
        assertTrue(t.contains(fila("Primero", "-", 48)))
        assertTrue(t.contains("Entradas y salidas"))
    }

    @Test
    fun `ninguna línea pasa de las columnas con nombres muy largos`() {
        val largo = "Familia con un nombre larguísimo que no cabe ni de lejos en el papel de la impresora"
        val r = resumen(
            familias = listOf(
                LineaResumen(largo, 12, Cents.of(1234, 56)),
                LineaResumen("Sinespaciosenestenombretanlargoquenocabe".repeat(3), 1, Cents.of(1)),
            ),
            zonas = listOf(LineaResumen(largo, 12, Cents.of(1234, 56))),
            movimientos = listOf(
                mov("m1", MotivoMovimiento.OTRA_SALIDA, 12345600, "Nota larguísima con muchas palabras que tiene que partirse en varias líneas del papel"),
                mov("m2", MotivoMovimiento.RETIRADA_CAJA_FUERTE, 1),
            ),
            aperturas = listOf(Ejemplos.T0 to "Un motivo larguísimo para abrir el cajón sin cobrar que debe partirse en líneas"),
        ).copy(
            abiertoPor = "Un empleado con un nombre larguísimo de verdad",
            porCamarero = listOf(LineaResumen("Un camarero con un nombre larguísimo que no cabe en el papel", 123, Cents.of(123456, 78))),
        )
        val c = cierre(Cents.of(1), MotivoDescuadre.OTRO, "Nota del descuadre larguísima con muchas palabras que tiene que partirse en varias líneas")
            .copy(porId = "Otro empleado con un nombre larguísimo de verdad")
        for (columnas in listOf(48, 33)) {
            assertCabe(maqueta(r, c, Ejemplos.EMISOR, madrid, columnas), columnas)
            assertCabe(maqueta(r, c, Ejemplos.EMISOR, madrid, columnas, copia = true), columnas)
            assertCabe(maqueta(r, null, Ejemplos.EMISOR, madrid, columnas), columnas)
            assertCabe(maqueta(r, c, null, madrid, columnas), columnas)
            assertTrue(lineas(r, c, columnas).any { it.contains("larguísimo") })
        }
    }

    @Test
    fun `un emisor con nombre y dirección muy largos también cabe, centrado`() {
        val largo = "Restaurante Bar La Terraza del Puerto de la Ciudad Vieja"
        val emisor = Ejemplos.EMISOR.copy(
            nombreComercial = largo, titular = "Un titular con un nombre muy largo de verdad $largo",
            direccion1 = "Calle de un nombre larguísimo $largo", direccion2 = "Sinespaciosenestadireccionquenocabe".repeat(3),
        )
        for (columnas in listOf(48, 33)) {
            val d = maquetaResumen(resumen(), cierre(), emisor, madrid, columnas)
            assertCabe(d, columnas)
            assertTrue(d.lineas(columnas).any { it.contains("Terraza") })
        }
    }

    @Test
    fun `a 33 columnas todo cabe con los datos normales`() {
        assertCabe(maqueta(resumen(), cierre(Cents.of(228, 50), MotivoDescuadre.CAMBIO_MAL_DADO), Ejemplos.EMISOR, madrid, 33), 33)
        assertTrue(lineas(resumen(), cierre(), 33).contains(fila("TOTAL", "75,50 €", 33)))
    }

    @Test
    fun `termina con corte`() {
        assertEquals(Bloque.Corte, maqueta(resumen(), cierre(), Ejemplos.EMISOR, madrid, 48).bloques.last())
    }
}
