package es.laterraza.tpv.ui.core.caja

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.QuienCambiable
import es.laterraza.tpv.domain.cuenta.EstadoCuenta
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.tarjeta.ResolucionIntento
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.Venta
import java.time.ZoneOffset
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaActividadCompose
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El cierre de caja por pasos, contra los casos de uso reales en memoria. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CierreCajaTest {

    @get:Rule(order = 0)
    val main = ReglaMain()

    @get:Rule(order = 1)
    val actividad = ReglaActividadCompose()

    @get:Rule(order = 2)
    val compose = createComposeRule()

    private val quien = QuienCambiable()
    private val e = Escenario(quien = quien).also { it.almacenPin.pin = "1234" }
    private val vm by lazy {
        CajaViewModel(
            CasosDeCaja(
                e.observarCaja, e.abrirTurno, e.registrarMovimiento, e.pedirInformeX, e.prepararCierre, e.cerrarTurno, e.cobrosConTarjeta,
                e.anadirNumeroOperacion, e.pendientesTarjeta, e.resolverCobroTarjeta,
            ),
        )
    }

    /** Fondo de 150 € y una entrada de 37,50 €: esperado 187,50 €. */
    private fun cajaConEsperado(fondoFijo: Boolean = true) = runBlocking {
        if (fondoFijo) e.ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "15000")
        e.abrirCaja(Cents.of(150))
        e.configurarCaja()
        e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents.of(37, 50), null, null)
    }

    private fun pantalla(puedeAnadir: Boolean = true, pidePinResolver: Boolean = false) {
        compose.setContent {
            val paso = vm.pasoCierre.collectAsState().value
            val errorPin = vm.errorPin.collectAsState().value
            val errorNumero = vm.errorNumero.collectAsState().value
            if (paso != PasoCierre.Ninguno) {
                CierreCaja(
                    paso = paso,
                    errorPin = errorPin,
                    ocupado = false,
                    alCerrarIgualmente = vm::cerrarIgualmente,
                    alSeguirAlRecuento = vm::seguirAlRecuento,
                    errorNumero = errorNumero,
                    alAnadirNumero = vm::anadirNumero,
                    alDescartarErrorNumero = vm::descartarErrorNumero,
                    alContar = vm::contar,
                    alCerrarCaja = vm::cerrar,
                    alVolver = vm::volver,
                    alTerminar = vm::terminarCierre,
                    pidePin = false,
                    alResolverTarjeta = vm::resolverTarjeta,
                    pidePinResolver = pidePinResolver,
                    alExportarCopia = {},
                    zona = ZoneOffset.UTC,
                )
            }
        }
        vm.prepararCierre(puedeAnadir)
        compose.waitForIdle()
    }

    private suspend fun canas(nombre: String, cantidad: Int) =
        e.abrirBarra(nombre).let { e.anadir(it.id, it.version, Ejemplos.CANA.id, "fmt-cana", cantidad = cantidad) }.let { e.enviar(it.id, it.version) }

    /** Con la caja de [cajaConEsperado]: 10 cañas con número (15,00 €), 15 sin recibo (22,50 €) y un fiado de 13,00 € con número. */
    private fun tresCobrosConTarjeta(): Venta = runBlocking {
        cajaConEsperado()
        canas("Ana", 10).let { e.cobrarConTarjetaManual(it.id, it.version, "482913") }
        e.reloj.ts += 1_000
        val sinRecibo = canas("Luis", 15).let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        e.reloj.ts += 1_000
        val lola = e.nuevoCliente("Lola")
        e.clientes.insertarMovimiento(MovimientoFiado("alta", lola.id, TipoMovimientoFiado.ALTA, Cents.of(20), null, e.reloj.ts, "emp-encargado"))
        e.saldarCliente(lola.id, Cents.of(13), MetodoPago.TARJETA_MANUAL, null, "555")
        sinRecibo
    }

    private fun arriba(texto: String) = compose.onNodeWithText(texto).fetchSemanticsNode().positionInRoot.y

    @Test
    fun `con cobros con tarjeta enseña el total y los Sin recibo primero antes del recuento`() {
        val sinRecibo = tresCobrosConTarjeta()
        pantalla()
        compose.onNodeWithText("Cobros con tarjeta del turno").assertExists()
        compose.onNodeWithText("3 cobros · 50,50 €").assertExists()
        compose.onNodeWithText("Sin recibo (1)").assertExists()
        compose.onNodeWithText("Con número").assertExists()
        compose.onNodeWithText("Op. 482913").assertExists()
        compose.onNodeWithText("Op. 555").assertExists()
        compose.onNodeWithText("Fiado Lola").assertExists()
        compose.onAllNodesWithText("Añadir nº").assertCountEquals(1)
        // El «Sin recibo» va arriba, antes de los que ya tienen número.
        assertTrue(arriba(sinRecibo.ticket) < arriba("Con número"))
        assertTrue(arriba("Con número") < arriba("Op. 482913"))
        // Nada del recuento ni del esperado todavía.
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertDoesNotExist()
        compose.onNodeWithText("Esperado", substring = true).assertDoesNotExist()

        compose.onNodeWithText("Seguir al recuento").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
        compose.onNodeWithText("Volver").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cobros con tarjeta del turno").assertExists()
    }

    @Test
    fun `Añadir nº abre el campo, guarda y la fila pasa a Con número`() {
        val sinRecibo = tresCobrosConTarjeta()
        pantalla()
        compose.onNodeWithText("Añadir nº").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("${sinRecibo.ticket} · 22,50 €").assertExists()
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        compose.onNodeWithText("Nº de operación del recibo").performTextInput("777")
        compose.onNodeWithText("Guardar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Nº de operación del recibo").assertDoesNotExist()
        compose.onNodeWithText("Op. 777").assertExists()
        compose.onNodeWithText("Añadir nº").assertDoesNotExist()
        compose.onNodeWithText("Sin recibo", substring = true).assertDoesNotExist()
        compose.onNodeWithText("3 cobros · 50,50 €").assertExists()
    }

    @Test
    fun `sin el permiso de cobrar no sale Añadir nº`() {
        tresCobrosConTarjeta()
        pantalla(puedeAnadir = false)
        compose.onNodeWithText("Sin recibo (1)").assertExists()
        compose.onNodeWithText("Añadir nº").assertDoesNotExist()
    }

    @Test
    fun `sin cobros con tarjeta el cierre va directo al recuento`() {
        cajaConEsperado()
        pantalla()
        compose.onNodeWithText("Cobros con tarjeta del turno").assertDoesNotExist()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
    }

    private fun contarTotal(texto: String) {
        compose.onNodeWithText("Escribir el total").performScrollTo().performClick()
        compose.onNodeWithTag(ETIQUETA_TOTAL_ESCRITO).performTextInput(texto)
        compose.onNodeWithText("Continuar").performClick()
        compose.waitForIdle()
    }

    private fun cerrarCaja() {
        compose.onNodeWithText("Cerrar caja").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `con cuentas abiertas las enumera y Cerrar igualmente sigue al recuento`() {
        cajaConEsperado()
        runBlocking { e.abrirMesa(Ejemplos.I1.id, comensales = 2) }
        pantalla()
        compose.onNodeWithText("Hay cuentas sin cobrar").assertExists()
        compose.onNodeWithText("· Mesa I1").assertExists()
        compose.onNodeWithText("187,50 €", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Cerrar igualmente").performClick()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
    }

    @Test
    fun `el recuento es ciego, con una fila por denominación y el total al pie`() {
        cajaConEsperado()
        pantalla()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
        // Nada del esperado: ni su importe ni la palabra.
        compose.onNodeWithText("187,50 €", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Esperado", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Total contado: 0,00 €").assertExists()
        for (d in listOf(50000L, 5000L, 1L)) compose.onNodeWithTag(etiquetaCantidad(d)).performScrollTo().assertExists()
        compose.onNodeWithTag(etiquetaCantidad(10000)).performScrollTo().performTextInput("1")
        compose.onNodeWithTag(etiquetaCantidad(2000)).performScrollTo().performTextInput("2")
        compose.onNodeWithTag(etiquetaCantidad(50)).performScrollTo().performTextInput("3")
        compose.onNodeWithText("Total contado: 141,50 €").assertExists()
        compose.onNodeWithText("187,50 €", substring = true).assertDoesNotExist()
        // El estado visible tampoco lo lleva.
        assertEquals(PasoCierre.Recuento, vm.pasoCierre.value)
    }

    @Test
    fun `contar por piezas lleva al resultado con esperado, contado y Faltan`() {
        cajaConEsperado()
        pantalla()
        compose.onNodeWithTag(etiquetaCantidad(10000)).performScrollTo().performTextInput("1")
        compose.onNodeWithTag(etiquetaCantidad(5000)).performScrollTo().performTextInput("1")
        compose.onNodeWithTag(etiquetaCantidad(2000)).performScrollTo().performTextInput("1")
        compose.onNodeWithTag(etiquetaCantidad(500)).performScrollTo().performTextInput("3")
        compose.onNodeWithTag(etiquetaCantidad(50)).performScrollTo().performTextInput("1")
        compose.onNodeWithText("Continuar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Esperado: 187,50 €").assertExists()
        compose.onNodeWithText("Contado: 185,50 €").assertExists()
        compose.onNodeWithText("Faltan 2,00 €").assertExists()
        compose.onNodeWithText("Cambio mal dado").assertExists()
        compose.onNodeWithText("Cerrar caja").assertIsNotEnabled()
    }

    @Test
    fun `el motivo es obligatorio con descuadre y Otro pide nota`() {
        cajaConEsperado()
        pantalla()
        contarTotal("193")
        compose.onNodeWithText("Sobran 5,50 €").assertExists()
        compose.onNodeWithText("Cerrar caja").assertIsNotEnabled()
        compose.onNodeWithText("Error al contar").performScrollTo().performClick()
        compose.onNodeWithText("Cerrar caja").assertIsEnabled()
        compose.onNodeWithText("Otro").performScrollTo().performClick()
        compose.onNodeWithText("Cerrar caja").assertIsNotEnabled()
        compose.onNodeWithText("Nota").performScrollTo().performTextInput("Propina")
        compose.onNodeWithText("Cerrar caja").assertIsEnabled()
    }

    @Test
    fun `cuando cuadra no pide motivo y la retirada deja el fondo`() {
        cajaConEsperado()
        pantalla()
        contarTotal("187,50")
        compose.onNodeWithText("Cuadra").assertExists()
        compose.onNodeWithText("Cambio mal dado").assertDoesNotExist()
        compose.onNodeWithText("Retira 37,50 € y deja el fondo de 150,00 €").assertExists()
        compose.onNodeWithText("Cerrar caja").assertIsEnabled()
    }

    @Test
    fun `la retirada del ejemplo y el aviso cuando no llega al fondo`() {
        cajaConEsperado()
        pantalla()
        contarTotal("444")
        compose.onNodeWithText("Retira 294,00 € y deja el fondo de 150,00 €").assertExists()
        compose.onNodeWithText("Volver").performClick()
        compose.waitForIdle()
        contarTotal("100")
        compose.onNodeWithText("Lo contado no llega al fondo de 150,00 €: no se retira nada").assertExists()
    }

    @Test
    fun `sin fondo fijo solo dice Retira todo lo contado`() {
        cajaConEsperado(fondoFijo = false)
        pantalla()
        contarTotal("187,50")
        compose.onNodeWithText("Retira 187,50 €").assertExists()
        compose.onNodeWithText("fondo", substring = true).assertDoesNotExist()
    }

    @Test
    fun `el encargado identificado cierra sin campo de PIN`() {
        cajaConEsperado()
        pantalla()
        contarTotal("187,50")
        compose.onNodeWithText("PIN del encargado").assertDoesNotExist()
        cerrarCaja()
        assertNull(vm.errorPin.value)
        compose.onNodeWithText("Caja cerrada · Z-0001").assertExists()
        assertNull(runBlocking { e.turnos.abierto() })
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == TipoTrabajo.CIERRE })
    }

    @Test
    fun `volver antes de confirmar no guarda nada`() {
        cajaConEsperado()
        pantalla()
        contarTotal("187,50")
        compose.onNodeWithText("Volver").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
        compose.onNodeWithText("Esperado", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Volver").performClick()
        compose.waitForIdle()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        assertNotNull(runBlocking { e.turnos.abierto() })
        assertNull(runBlocking { e.turnos.abierto() }?.cerrado)
        assertFalse(e.trabajos.flujo.value.any { it.tipo == TipoTrabajo.CIERRE })
    }

    @Test
    fun `con descuadre y motivo cierra, enseña el Z y Listo sale del cierre`() {
        cajaConEsperado()
        pantalla()
        contarTotal("180")
        compose.onNodeWithText("Faltan 7,50 €").assertExists()
        compose.onNodeWithText("Venta sin cobrar").performScrollTo().performClick()
        cerrarCaja()
        compose.onNodeWithText("Caja cerrada · Z-0001").assertExists()
        compose.onNodeWithText("Listo").performClick()
        compose.waitForIdle()
        assertEquals(PasoCierre.Ninguno, vm.pasoCierre.value)
        val cierre = runBlocking { e.turnos.observarCerrados().first() }.single().cerrado!!
        assertEquals(MotivoDescuadre.VENTA_SIN_COBRAR, cierre.motivo)
        assertEquals(Recuento.deTotal(Cents.of(180)), cierre.recuento)
        assertTrue(cierre.numeroZ == 1)
    }

    @Test
    fun `con descuadre la nota es opcional con cualquier motivo y se guarda`() {
        cajaConEsperado()
        pantalla()
        contarTotal("180")
        compose.onNodeWithText("Venta sin cobrar").performScrollTo().performClick()
        compose.onNodeWithText("Nota (opcional)").performScrollTo().performTextInput("Faltó apuntar una caña")
        compose.onNodeWithText("Cerrar caja").assertIsEnabled()
        cerrarCaja()
        compose.onNodeWithText("Caja cerrada · Z-0001").assertExists()
        val cierre = runBlocking { e.turnos.observarCerrados().first() }.single().cerrado!!
        assertEquals(MotivoDescuadre.VENTA_SIN_COBRAR, cierre.motivo)
        assertEquals("Faltó apuntar una caña", cierre.nota)
    }

    @Test
    fun `con descuadre y un motivo normal se cierra sin nota`() {
        cajaConEsperado()
        pantalla()
        contarTotal("180")
        compose.onNodeWithText("Venta sin cobrar").performScrollTo().performClick()
        compose.onNodeWithText("Nota (opcional)").performScrollTo().assertExists()
        cerrarCaja()
        val cierre = runBlocking { e.turnos.observarCerrados().first() }.single().cerrado!!
        assertNull(cierre.nota)
    }

    /** Un intento de cobro con tarjeta de la cuenta [cuentaId] (la caña de la I1, 1,50 €). */
    private fun intento(cuentaId: String, version: Long, estado: EstadoIntento, id: String = "int-1") = IntentoCobroTarjeta(
        id = id, cuentaId = cuentaId, versionCuenta = version, importe = Cents.of(1, 50), proveedor = ProveedorTarjeta.FAKE,
        referenciaCliente = "ref-$id", referenciaProveedor = null, estado = estado, codigoTransaccion = null,
        motivoDenegacion = null, resolucion = if (estado == EstadoIntento.APPROVED) ResolucionIntento.AUTO else null,
        ventaId = null, creadoTs = e.reloj.ts, actualizadoTs = e.reloj.ts, empleadoId = Ejemplos.ACTOR.empleadoId, resueltoPor = null,
    )

    /** La caja de [cajaConEsperado] y una caña en la I1 con su cobro con tarjeta sin resolver. Devuelve la cuenta. */
    private fun cobroSinResolver(): String = runBlocking {
        cajaConEsperado()
        val c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
            .let { e.anadir(it.id, it.version, Ejemplos.CANA.id, "fmt-cana") }
            .let { e.enviar(it.id, it.version) }
        e.intentos.insertar(intento(c.id, c.version, EstadoIntento.UNKNOWN))
        c.id
    }

    private fun tocar(texto: String) {
        compose.onNodeWithText(texto).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `un cobro con tarjeta sin resolver bloquea el cierre y se resuelve desde el aviso con Sí se cobró`() {
        cobroSinResolver()
        pantalla()
        compose.onNodeWithText("Hay un cobro con tarjeta sin resolver en la mesa I1").assertExists()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertDoesNotExist()
        compose.onNodeWithText("Hay cuentas sin cobrar").assertDoesNotExist()
        compose.onNodeWithText("Cobros con tarjeta del turno").assertDoesNotExist()

        tocar("Resolver a mano")
        compose.onNodeWithText("Mira el datáfono: ¿se cobró este importe?").assertExists()
        tocar("Sí se cobró")
        tocar("Sin recibo")
        // Resuelto: el cierre sigue, con la venta a mano sin número entre los «Sin recibo», que se completa igual.
        compose.onNodeWithText("Hay un cobro con tarjeta sin resolver", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Cobros con tarjeta del turno").assertExists()
        compose.onNodeWithText("Sin recibo (1)").assertExists()
        tocar("Añadir nº")
        compose.onNodeWithText("Nº de operación del recibo").performTextInput("777")
        tocar("Guardar")
        compose.onNodeWithText("Op. 777").assertExists()
        tocar("Seguir al recuento")
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
    }

    @Test
    fun `No se cobró desde el aviso deja la cuenta abierta y el cierre la enseña`() {
        val cuentaId = cobroSinResolver()
        pantalla()
        tocar("Resolver a mano")
        tocar("No se cobró")
        assertEquals(EstadoIntento.FAILED, e.intentos.todos.single().estado)
        assertEquals(EstadoCuenta.ABIERTA, runBlocking { e.cuenta(cuentaId) }.estado)
        compose.onNodeWithText("Hay cuentas sin cobrar").assertExists()
        compose.onNodeWithText("· Mesa I1").assertExists()
    }

    @Test
    fun `quien necesita el PIN del encargado lo escribe al resolver desde el aviso`() {
        cobroSinResolver()
        quien.actor = Ejemplos.CAMARERO_TABLET
        pantalla(pidePinResolver = true)
        tocar("Resolver a mano")
        tocar("No se cobró")
        assertEquals(EstadoIntento.UNKNOWN, e.intentos.todos.single().estado)
        compose.onNodeWithText("PIN del encargado").performTextInput("1234")
        tocar("Resolver con el PIN")
        assertEquals(EstadoIntento.FAILED, e.intentos.todos.single().estado)
        compose.onNodeWithText("Hay cuentas sin cobrar").assertExists()
    }

    @Test
    fun `un cobro que aún espera al datáfono bloquea el cierre sin Resolver a mano y sale su fila cuando acaba`() {
        val cuentaId = runBlocking {
            cajaConEsperado()
            e.abrirMesa(Ejemplos.I1.id, comensales = 2)
                .let { e.anadir(it.id, it.version, Ejemplos.CANA.id, "fmt-cana") }
                .let { e.enviar(it.id, it.version) }
        }.let { c ->
            runBlocking { e.intentos.insertar(intento(c.id, c.version, EstadoIntento.IN_PROGRESS)) }
            c.id
        }
        e.esperasDatafono.empieza("int-1")
        pantalla()
        compose.onNodeWithText("Hay un cobro con tarjeta sin resolver en la mesa I1").assertExists()
        compose.onNodeWithText("Esperando al datáfono…").assertExists()
        compose.onNodeWithText("Resolver a mano").assertDoesNotExist()
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertDoesNotExist()

        // El cobro deja de esperar (se quedó colgado): al volver a leer la lista, ya se resuelve a mano.
        e.esperasDatafono.acaba("int-1")
        vm.refrescarSinResolver()
        compose.waitForIdle()
        compose.onNodeWithText("Esperando al datáfono…").assertDoesNotExist()
        tocar("Resolver a mano")
        tocar("No se cobró")
        assertEquals(EstadoIntento.FAILED, e.intentos.todos.single().estado)
        assertEquals(EstadoCuenta.ABIERTA, runBlocking { e.cuenta(cuentaId) }.estado)
    }

    @Test
    fun `un error al resolver que no es del PIN sale en el propio paso y no en el aviso de la Sala`() {
        cobroSinResolver()
        pantalla()
        tocar("Resolver a mano")
        // Entretanto el datáfono vuelve a esperar ese cobro: no se resuelve a mano.
        e.esperasDatafono.empieza("int-1")
        tocar("No se cobró")
        compose.onNodeWithText("El datáfono aún está esperando este cobro").assertExists()
        compose.onNodeWithText("Mira el datáfono: ¿se cobró este importe?").assertDoesNotExist()
        compose.onNodeWithText("Esperando al datáfono…").assertExists()
        assertNull(vm.mensaje.value)
        assertEquals(EstadoIntento.UNKNOWN, e.intentos.todos.single().estado)
        assertTrue(vm.pasoCierre.value is PasoCierre.TarjetaSinResolver)
    }

    @Test
    fun `con la caja abierta de otro día, Sí se cobró desde el aviso deja la venta en esa caja y el cierre sigue`() {
        cobroSinResolver()
        val turno = runBlocking { e.turnos.abierto()!! }
        e.reloj.ts += 86_400_000L * 2
        pantalla()
        tocar("Resolver a mano")
        tocar("Sí se cobró")
        tocar("Sin recibo")
        assertNull(vm.mensaje.value)
        assertEquals(turno.id, e.ventas.ventas.values.single().turnoId)
        compose.onNodeWithText("Hay un cobro con tarjeta sin resolver", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Cobros con tarjeta del turno").assertExists()
    }

    @Test
    fun `un cobro aprobado sin venta sale en el paso de tarjeta sin bloquear`() {
        cajaConEsperado()
        runBlocking { e.intentos.insertar(intento("c-desaparecida", 1, EstadoIntento.APPROVED)) }
        pantalla()
        compose.onNodeWithText("Cobro con tarjeta sin venta: revisa y devuelve en el datáfono").assertExists()
        tocar("Seguir al recuento")
        compose.onNodeWithText("Cuenta lo que hay en la caja").assertExists()
    }
}
