package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.nuevoCliente
import kotlinx.coroutines.runBlocking
import es.laterraza.tpv.application.abrirCaja
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.FakeAjustes
import es.laterraza.tpv.application.FakeCatalogo
import es.laterraza.tpv.application.FakeCodificador
import es.laterraza.tpv.application.FakeImpresoras
import es.laterraza.tpv.application.FakePrinterPort
import es.laterraza.tpv.application.FakeTrabajos
import es.laterraza.tpv.application.FakeTransaccion
import es.laterraza.tpv.application.Transaccion
import es.laterraza.tpv.application.caja.TurnosRepository
import es.laterraza.tpv.application.caja.calcularResumen
import es.laterraza.tpv.application.gestion.SesionEncargado
import es.laterraza.tpv.application.tarjeta.FakeCardPayment
import es.laterraza.tpv.application.personal.SIN_FICHA
import es.laterraza.tpv.application.personal.nombresParaPapel
import es.laterraza.tpv.domain.caja.LineaResumen
import es.laterraza.tpv.domain.cuenta.Actor
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.Tramo
import es.laterraza.tpv.domain.caja.Cierre
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Movimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.caja.ResumenCaja
import es.laterraza.tpv.domain.caja.Turno
import es.laterraza.tpv.domain.emisor.Emisor
import es.laterraza.tpv.domain.impresion.fila
import es.laterraza.tpv.domain.impresion.lineas
import es.laterraza.tpv.domain.impresion.maquetaResumen
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.Cuenta
import es.laterraza.tpv.domain.cuenta.TipoComanda
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.CADUCIDAD_CAJON_MS
import es.laterraza.tpv.domain.impresion.DatosComanda
import es.laterraza.tpv.domain.impresion.Documento
import es.laterraza.tpv.domain.impresion.ESPERA_AVERIA_MS
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.EstadoTrabajo
import es.laterraza.tpv.domain.impresion.Impresora
import es.laterraza.tpv.domain.impresion.LineaPapel
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.SIN_IMPRESORA
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.impresion.TrabajoImpresion
import es.laterraza.tpv.domain.impresion.maquetaPrecuenta
import es.laterraza.tpv.domain.impresion.maquetaTicket
import es.laterraza.tpv.domain.impresion.AVISO_DEMO
import es.laterraza.tpv.domain.impresion.DatosJustificante
import es.laterraza.tpv.domain.impresion.maquetaJustificante
import es.laterraza.tpv.domain.cuenta.MovimientoFiado
import es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado
import es.laterraza.tpv.domain.tarjeta.EstadoIntento
import es.laterraza.tpv.domain.tarjeta.IntentoCobroTarjeta
import es.laterraza.tpv.domain.tarjeta.ProveedorTarjeta
import es.laterraza.tpv.domain.venta.MetodoPago
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.Venta
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class ColaImpresionTest {

    /** El reloj avanza con el tiempo virtual del test. */
    private class RelojVirtual(private val s: TestCoroutineScheduler) : Clock {
        override fun ahora(): Long = Ejemplos.T0 + s.currentTime
        override fun inicioDelDia(ts: Long): Long = ts - ts % 86_400_000L
    }

    private val caja = Impresora("imp-caja", "Caja", "192.168.1.50", columnas = 48, tieneCajon = true, creadaTs = Ejemplos.T0)
    private val cocina = Impresora("imp-cocina", "Cocina", "192.168.1.51", columnas = 40, tieneCajon = false, creadaTs = Ejemplos.T0)
    private val barra = Impresora("imp-barra", "Barra", "192.168.1.52", columnas = 48, tieneCajon = false, creadaTs = Ejemplos.T0)

    private val e = Escenario().also { runBlocking { it.abrirCaja() } }
    private val madrid = ZoneId.of("Europe/Madrid")
    private val trabajos = FakeTrabajos()
    private val impresoras = FakeImpresoras()
    private val ajustes = FakeAjustes()
    private val puerto = FakePrinterPort()
    private val codificador = FakeCodificador()
    private val salud = SaludImpresoras()
    private val catalogo = FakeCatalogo(
        puestos = mapOf(
            Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id),
            Ejemplos.PUESTO_BARRA.id to Ejemplos.PUESTO_BARRA,
        ),
    )

    private val conRespaldo = FakeCatalogo(
        puestos = mapOf(
            Ejemplos.COCINA.id to Ejemplos.COCINA.copy(impresoraId = cocina.id, respaldoId = barra.id),
            Ejemplos.PUESTO_BARRA.id to Ejemplos.PUESTO_BARRA,
        ),
    )

    private fun textos(d: Documento) = d.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }

    private fun conImpresoras(vararg l: Impresora, cajaId: String? = caja.id) {
        impresoras.flujo.value = l.toList()
        cajaId?.let { ajustes.flujo.value = ajustes.flujo.value + (Ajuste.IMPRESORA_CAJA to it) }
    }

    private fun datos(numero: Int) = DatosComanda(
        TipoComanda.COMANDA, "Cocina", numero, Ejemplos.T0, mesa = "I1",
        lineas = listOf(LineaPapel("Primeros", 2, "Ensalada mixta", "Unidad", 1, marchadaTs = Ejemplos.T0)),
    )

    private suspend fun encolar(id: String, origen: String, puestoId: String? = Ejemplos.COCINA.id, tipo: TipoTrabajo = TipoTrabajo.COMANDA, creado: Long = Ejemplos.T0, numero: Int = 1) {
        trabajos.datos[origen] = datos(numero)
        trabajos.insertar(
            listOf(
                TrabajoImpresion(
                    id = id, tipo = tipo, origenId = origen, puestoId = puestoId,
                    siguienteIntentoTs = creado, creadoTs = creado, creadoPor = Ejemplos.ACTOR.empleadoId,
                ),
            ),
        )
    }

    private suspend fun encolarCaja(id: String, tipo: TipoTrabajo, origen: String, creado: Long = Ejemplos.T0, copia: Boolean = false) =
        trabajos.insertar(listOf(TrabajoImpresion.deCaja(id, tipo, origen, creado, Ejemplos.ACTOR.empleadoId, copia)))

    /** Una caña enviada en la I1, con el emisor de prueba dado de alta. */
    private suspend fun cuentaEnviada(): Cuenta {
        e.emisores.insertar(Ejemplos.EMISOR)
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        return e.enviar(c.id, c.version)
    }

    private suspend fun cobrarUnaCana(): Venta {
        val c = cuentaEnviada()
        return e.cobrar(c.id, c.version, Cents.of(5)).venta
    }

    private suspend fun cuentaConPrecuenta(): Cuenta {
        val c = cuentaEnviada()
        e.configurarCaja()
        return e.precuenta(c.id, c.version).cuenta
    }

    /** Un puerto que se queda dentro de `enviar` de una impresora hasta que se abra su puerta. */
    private inner class PuertoLento : PrinterPort by puerto {
        val puertas = mutableMapOf<String, CompletableDeferred<Unit>>()
        override suspend fun enviar(impresora: Impresora, bytes: ByteArray): ResultadoEnvio {
            puertas[impresora.id]?.await()
            return puerto.enviar(impresora, bytes)
        }
    }

    /** Un repositorio cuyo próximo `pendientes()` devuelve la lista de ahora, pero tarda en volver. */
    private inner class TrabajosConDemora : PrintJobRepository by trabajos {
        var puerta: CompletableDeferred<Unit>? = null
        override suspend fun pendientes(): List<TrabajoImpresion> {
            val lista = trabajos.pendientes()
            val p = puerta
            puerta = null
            p?.await()
            return lista
        }
    }

    /** Un repositorio cuyas lecturas lanzan tantas veces como se pida. */
    private inner class TrabajosQueFallan : PrintJobRepository by trabajos {
        var fallosPendientes = 0
        var fallosPorId = 0
        override suspend fun pendientes(): List<TrabajoImpresion> {
            if (fallosPendientes > 0) {
                fallosPendientes--
                throw IllegalStateException("base bloqueada")
            }
            return trabajos.pendientes()
        }

        override suspend fun trabajoPorId(id: String): TrabajoImpresion? {
            if (fallosPorId > 0) {
                fallosPorId--
                throw IllegalStateException("base bloqueada")
            }
            return trabajos.trabajoPorId(id)
        }
    }

    /** Un repositorio cuyo próximo `trabajoPorId()` se queda esperando hasta que se abra su puerta. */
    private inner class TrabajosQueSeQuedan : PrintJobRepository by trabajos {
        var puerta: CompletableDeferred<Unit>? = null
        override suspend fun trabajoPorId(id: String): TrabajoImpresion? {
            val p = puerta
            puerta = null
            p?.await()
            return trabajos.trabajoPorId(id)
        }
    }

    /** Una transacción que lanza las primeras [fallos] veces, sin ejecutar nada. */
    private class TransaccionQueFalla(var fallos: Int) : Transaccion {
        override suspend fun <T> ejecutar(bloque: suspend () -> T): T {
            if (fallos > 0) {
                fallos--
                throw IllegalStateException("base bloqueada")
            }
            return bloque()
        }
    }

    private fun TestScope.cola(
        p: PrinterPort = puerto,
        t: PrintJobRepository = trabajos,
        tx: Transaccion = FakeTransaccion(),
        cat: CatalogRepository = catalogo,
        turnos: TurnosRepository = e.turnos,
    ) = ColaImpresion(
        tx, t, impresoras, cat, ajustes, e.cuentas, e.ventas, turnos, e.auditoria, e.emisores, e.empleados, e.clientes, e.numerosOperacion, e.intentos, codificador, p, salud,
        RelojVirtual(testScheduler), madrid, tramos = e.tramos, jornada = e.jornada,
    )

    private fun TestScope.lanzar(cola: ColaImpresion): Job {
        val j = backgroundScope.launch { cola.arrancar() }
        runCurrent()
        return j
    }

    private fun TestScope.arrancar(
        p: PrinterPort = puerto,
        t: PrintJobRepository = trabajos,
        tx: Transaccion = FakeTransaccion(),
        cat: CatalogRepository = catalogo,
        turnos: TurnosRepository = e.turnos,
    ): Job = lanzar(cola(p, t, tx, cat, turnos))

    @Test
    fun `va a la impresora del puesto y marca la comanda`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(cocina.id, t.impresoEnId)
        assertEquals(Ejemplos.T0, t.impresoTs)
        assertEquals(cocina.id, puerto.envios.single().first)
        assertEquals(40, codificador.columnas)
        assertEquals(Ejemplos.T0, trabajos.comandasImpresas["c1"])
    }

    @Test
    fun `puesto sin impresora va a la de caja`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolar("pj-1", "c1", puestoId = Ejemplos.PUESTO_BARRA.id)
        runCurrent()
        assertEquals(caja.id, trabajos.trabajo("pj-1").impresoEnId)
    }

    @Test
    fun `sin ninguna impresora queda fallido y no se envía`() = runTest {
        conImpresoras(cajaId = null)
        arrancar()
        encolar("pj-1", "c1", puestoId = Ejemplos.PUESTO_BARRA.id)
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertEquals(SIN_IMPRESORA, t.ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `principal de baja va a la de caja`() = runTest {
        conImpresoras(caja, cocina.copy(activa = false))
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(caja.id, trabajos.trabajo("pj-1").impresoEnId)
    }

    @Test
    fun `si no conecta lo intenta a 0, 2 y 5 segundos y queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        puerto.resultado = ResultadoEnvio.NO_CONECTA
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(1, puerto.envios.size)
        advanceTimeBy(2_000); runCurrent()
        assertEquals(2, puerto.envios.size)
        advanceTimeBy(3_000); runCurrent()
        assertEquals(3, puerto.envios.size)
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertEquals(3, t.intentos)
        assertEquals(ResultadoEnvio.NO_CONECTA.texto, t.ultimoError)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(3, puerto.envios.size)
        assertNull(trabajos.comandasImpresas["c1"])
    }

    @Test
    fun `se recupera en el segundo intento`() = runTest {
        conImpresoras(caja, cocina)
        puerto.siguientes += ResultadoEnvio.TIEMPO_AGOTADO
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(2_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(1, t.intentos)
        assertEquals(Ejemplos.T0 + 2_000, trabajos.comandasImpresas["c1"])
    }

    @Test
    fun `sin papel espera sin gastar intentos y a los 2 minutos queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        puerto.estado = EstadoImpresora.SIN_PAPEL
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(115_000); runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(5_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertEquals(0, t.intentos)
        assertEquals(EstadoImpresora.SIN_PAPEL.texto, t.ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `cuando se arregla la avería imprime`() = runTest {
        conImpresoras(caja, cocina)
        puerto.estados += EstadoImpresora.TAPA_ABIERTA
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertTrue(puerto.envios.isEmpty())
        advanceTimeBy(5_000); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(0, trabajos.trabajo("pj-1").intentos)
    }

    @Test
    fun `la avería que llega al enviar también espera`() = runTest {
        conImpresoras(caja, cocina)
        puerto.siguientes += ResultadoEnvio.SIN_PAPEL
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(0, trabajos.trabajo("pj-1").intentos)
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(5_000); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
    }

    @Test
    fun `si no responde al estado se envía igual`() = runTest {
        conImpresoras(caja, cocina)
        puerto.estado = EstadoImpresora.SIN_RESPUESTA
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
    }

    @Test
    fun `en serie, el segundo espera a que salga el primero`() = runTest {
        conImpresoras(caja, cocina)
        puerto.siguientes += ResultadoEnvio.NO_CONECTA
        arrancar()
        encolar("pj-1", "c1", numero = 1)
        encolar("pj-2", "c2", creado = Ejemplos.T0 + 1, numero = 2)
        runCurrent()
        assertEquals(1, puerto.envios.size)
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-2").estado)
        advanceTimeBy(2_000); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
        assertEquals(3, codificador.documentos.size)
        assertTrue(codificador.documentos.take(2).all { d -> d.bloques.filterIsInstance<Bloque.Texto>().any { it.texto.endsWith("Nº 1") } })
        assertTrue(codificador.documentos[2].bloques.filterIsInstance<Bloque.Texto>().any { it.texto.endsWith("Nº 2") })
    }

    @Test
    fun `las impresoras no se esperan entre sí`() = runTest {
        conImpresoras(caja, cocina)
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        arrancar()
        encolar("pj-1", "c1")
        encolar("pj-2", "c2", puestoId = Ejemplos.PUESTO_BARRA.id)
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
        assertEquals(caja.id, trabajos.trabajo("pj-2").impresoEnId)
    }

    @Test
    fun `comanda que no se encuentra`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolar("pj-1", "c1")
        trabajos.datos.remove("c1")
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("No se encuentra la comanda", trabajos.trabajo("pj-1").ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `los tipos que aún no se imprimen quedan fallidos`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolar("pj-1", cocina.id, puestoId = null, tipo = TipoTrabajo.PRUEBA)
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("Aún no se imprime", trabajos.trabajo("pj-1").ultimoError)
    }

    // --- Informe X y cierre Z ---

    private val pin = "1234"

    /** Una caña cobrada y la caja cerrada: devuelve el turno cerrado. */
    private suspend fun turnoCerrado(): Turno {
        e.almacenPin.pin = pin
        e.configurarCaja()
        cobrarUnaCana()
        return e.cerrarTurno(pin, Recuento.deTotal(Cents.of(1)), MotivoDescuadre.ERROR_AL_CONTAR, null)
    }

    /** Los nombres que pone la cola en el informe X: los de las fichas de ahora. */
    private fun nombres() = nombresParaPapel(e.empleados.flujo.value)

    /** Un Z se maqueta con los nombres guardados al cerrar; uno de antes, con la función de entonces. */
    private fun zEsperado(turno: Turno, json: String, copia: Boolean = false, emisor: Emisor? = Ejemplos.EMISOR): Documento {
        val resumen = Json.decodeFromString(ResumenCaja.serializer(), json)
        return maquetaResumen(resumen, turno.cerrado, emisor, madrid, 48, copia, nombresDelZ(resumen))
    }

    /** Unos datos fiscales nuevos, más recientes que los de [Ejemplos.EMISOR]: pasan a ser los vigentes. */
    private suspend fun cambiarEmisor(): Emisor {
        val nuevo = Ejemplos.EMISOR.copy(id = "emisor-2", nombreComercial = "Otro Bar", titular = "Luis Gil Ruiz", nif = "87654321X", ts = Ejemplos.T0 + 1)
        e.emisores.insertar(nuevo)
        assertEquals(nuevo, e.emisores.vigente())
        return nuevo
    }

    @Test
    fun `el cierre sale por la caja maquetado con el Z guardado`() = runTest {
        conImpresoras(caja, cocina)
        val turno = turnoCerrado()
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(caja.id, trabajos.trabajo("pj-1").impresoEnId)
        val doc = codificador.documentos.last()
        assertEquals(zEsperado(turno, e.turnos.resumenGuardado(turno.id)!!), doc)
        assertTrue(doc.lineas(48).any { it.trim() == "CIERRE Z-0001" })
    }

    @Test
    fun `el Z reimpreso sale igual que el original salvo COPIA y sin recalcular`() = runTest {
        conImpresoras(caja, cocina)
        val turno = turnoCerrado()
        val json = e.turnos.resumenGuardado(turno.id)!!
        // Ni los datos fiscales que cambian después del cierre: la cabecera es la del cierre.
        val nuevo = cambiarEmisor()
        // Una venta que aparece después en el turno no debe cambiar el Z ya guardado.
        val tardia = e.ventas.ventas.values.single().let { it.copy(id = "venta-tarde", numero = 99, ts = it.ts + 1) }
        e.ventas.registrar(tardia)
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id)
        encolarCaja("pj-2", TipoTrabajo.CIERRE, turno.id, copia = true)
        runCurrent()
        val (original, copia) = codificador.documentos.takeLast(2)
        assertEquals(zEsperado(turno, json), original)
        assertEquals(zEsperado(turno, json, copia = true), copia)
        assertEquals(original.bloques, copia.bloques.drop(2))
        assertNotEquals(zEsperado(turno, json, emisor = nuevo), original)
        assertTrue(original.lineas(48).any { it.startsWith("Tickets") && it.endsWith("1") })
    }

    @Test
    fun `el Z se maqueta con las columnas de la impresora`() = runTest {
        conImpresoras(caja.copy(columnas = 33), cocina)
        val turno = turnoCerrado()
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id)
        runCurrent()
        assertEquals(33, codificador.columnas)
        codificador.documentos.last().lineas(33).forEach { assertTrue("«$it» pasa de 33", it.length <= 33) }
    }

    @Test
    fun `el cierre de un turno que no existe o sigue abierto queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CIERRE, "turno-que-no-existe")
        encolarCaja("pj-2", TipoTrabajo.CIERRE, e.turnos.abierto()!!.id)
        runCurrent()
        listOf("pj-1", "pj-2").forEach {
            assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo(it).estado)
            assertEquals("No se encuentra el cierre", trabajos.trabajo(it).ultimoError)
        }
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `un Z sin resumen guardado queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        val turno = turnoCerrado()
        val sinResumen = object : TurnosRepository by e.turnos {
            override suspend fun resumenGuardado(turnoId: String): String? = null
        }
        arrancar(turnos = sinResumen)
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id)
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("No se encuentra el cierre", trabajos.trabajo("pj-1").ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `un Z guardado ilegible queda fallido con su error`() = runTest {
        conImpresoras(caja, cocina)
        val turno = turnoCerrado()
        val ilegible = object : TurnosRepository by e.turnos {
            override suspend fun resumenGuardado(turnoId: String): String? = "{esto no es un resumen"
        }
        arrancar(turnos = ilegible)
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id)
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("El cierre guardado no se puede leer", trabajos.trabajo("pj-1").ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `un Z guardado con una fecha mal formada queda fallido con su error y la cola sigue`() = runTest {
        conImpresoras(caja, cocina)
        val turno = turnoCerrado()
        val malaFecha = e.turnos.resumenGuardado(turno.id)!!.replace(Regex("\"jornada\":\"[^\"]*\""), "\"jornada\":\"ayer\"")
        val repo = object : TurnosRepository by e.turnos {
            override suspend fun resumenGuardado(turnoId: String): String? = malaFecha
        }
        arrancar(turnos = repo)
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id)
        encolarCaja("pj-2", TipoTrabajo.CAJON, "venta-1")
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("El cierre guardado no se puede leer", trabajos.trabajo("pj-1").ultimoError)
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
        advanceTimeBy(ESPERA_AVERIA_MS * 2); runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals(1, puerto.envios.size)
    }

    @Test
    fun `si leer la base falla al sacar el Z se reintenta y no queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        val turno = turnoCerrado()
        var fallos = 1
        val repo = object : TurnosRepository by e.turnos {
            override suspend fun resumenGuardado(turnoId: String): String? =
                if (fallos-- > 0) throw java.io.IOException("base bloqueada") else e.turnos.resumenGuardado(turnoId)
        }
        arrancar(turnos = repo)
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id)
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(ESPERA_AVERIA_MS); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
    }

    /**
     * Un Z guardado de ejemplo, escrito a mano con la forma de `ResumenCaja` de la entrega 1 de la fase 4.
     * Si el resumen cambia de forma, este JSON debe seguir leyéndose: los Z ya guardados se reimprimen tal cual.
     */
    private val zGuardadoDeEjemplo = """
        {"jornada":"2025-10-14","abiertoTs":1760428800000,"abiertoPor":"encargado","hastaTs":1760461200000,
         "numeroTickets":2,"primerTicket":"T-000001","ultimoTicket":"T-000002","total":350,
         "iva":[{"first":10,"second":318,"third":32}],
         "porPago":[{"nombre":"Efectivo","tickets":2,"importe":350}],
         "porFamilia":[{"nombre":"Bebidas","tickets":2,"importe":350}],
         "porZona":[{"nombre":"Interior","tickets":2,"importe":350}],
         "invitaciones":{"first":1,"second":120},
         "anulaciones":{"first":0,"second":0},
         "aperturasCajon":[{"first":1760440000000,"second":"Cambio para el cliente"}],
         "movimientos":[{"id":"mov-1","turnoId":"turno-z","ts":1760435000000,"motivo":"CAMBIO","importe":500,"nota":null,"porId":"encargado"}],
         "arqueo":{"fondo":15000,"ventasEfectivo":350,"entradas":500,"salidas":0},
         "emisorId":"emisor-1"}
    """.trimIndent()

    @Test
    fun `un Z guardado de ejemplo se lee y se maqueta`() = runTest {
        val resumen = Json.decodeFromString(ResumenCaja.serializer(), zGuardadoDeEjemplo)
        assertEquals(java.time.LocalDate.of(2025, 10, 14), resumen.jornada)
        assertEquals(Cents(350), resumen.total)
        assertEquals(Triple(10, Cents(318), Cents(32)), resumen.iva.single())
        assertEquals(Cents(15850), resumen.arqueo.esperado)
        assertEquals(MotivoMovimiento.CAMBIO, resumen.movimientos.single().motivo)
        assertEquals("emisor-1", resumen.emisorId)

        val cierre = Cierre(
            ts = 1760461200000, porId = "encargado", recuento = Recuento.deTotal(Cents(15800)), esperado = Cents(15850),
            descuadre = Cents(-50), motivo = MotivoDescuadre.ERROR_AL_CONTAR, nota = null, numeroZ = 1,
        )
        val lineas = maquetaResumen(resumen, cierre, Ejemplos.EMISOR, madrid, 48, false, nombresDelZ(resumen)).lineas(48)
        assertTrue(lineas.any { it.trim() == "CIERRE Z-0001" })

        // Y sale por la cola igual que cualquier otro Z guardado.
        conImpresoras(caja, cocina)
        val turno = turnoCerrado()
        val repo = object : TurnosRepository by e.turnos {
            override suspend fun resumenGuardado(turnoId: String): String? = zGuardadoDeEjemplo
        }
        arrancar(turnos = repo)
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(zEsperado(turno, zGuardadoDeEjemplo), codificador.documentos.last())
    }

    /**
     * Un Z guardado por la entrega 1, sin `porCamarero` ni `nombres`. Lo abrió un id sin ficha, para ver que sale tal
     * cual, como entonces. Debe reimprimirse igual que entonces.
     */
    private val zGuardadoDeAntes = """
        {"jornada":"2025-10-09","abiertoTs":1759996400000,"abiertoPor":"emp-sin-ficha","hastaTs":1760014400000,
         "numeroTickets":1,"primerTicket":"T-000001","ultimoTicket":"T-000001","total":250,
         "iva":[{"first":10,"second":227,"third":23}],
         "porPago":[{"nombre":"Efectivo","tickets":1,"importe":250}],
         "porFamilia":[{"nombre":"Bebidas","tickets":1,"importe":250}],
         "porZona":[{"nombre":"Interior","tickets":1,"importe":250}],
         "invitaciones":{"first":0,"second":0},
         "anulaciones":{"first":0,"second":0},
         "aperturasCajon":[],
         "movimientos":[{"id":"mov-1","turnoId":"turno-z","ts":1760000000000,"motivo":"CAMBIO","importe":500,"nota":null,"porId":"emp-encargado"}],
         "arqueo":{"fondo":0,"ventasEfectivo":250,"entradas":500,"salidas":0},
         "emisorId":"emisor-1"}
    """.trimIndent()

    /** Cómo ponía los nombres la cola antes de esta entrega: la tablet solo conocía al encargado y al camarero genérico. */
    private fun nombreDeAntes(id: String) = when (id) {
        SesionEncargado.ENCARGADO_ID -> "Encargado"
        SesionEncargado.CAMARERO_ID -> "Camarero"
        else -> id
    }

    @Test
    fun `un Z guardado sin porCamarero ni nombres se reimprime igual que antes y sin el bloque`() = runTest {
        conImpresoras(caja, cocina)
        val turno = turnoCerrado()
        // Aunque la ficha del encargado se llame ahora de otra forma.
        e.empleados.actualizar(Empleado(SesionEncargado.ENCARGADO_ID, "David", RolEmpleado.ENCARGADO))
        val repo = object : TurnosRepository by e.turnos {
            override suspend fun resumenGuardado(turnoId: String): String? = zGuardadoDeAntes
        }
        arrancar(turnos = repo)
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id, copia = true)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        val resumen = Json.decodeFromString(ResumenCaja.serializer(), zGuardadoDeAntes)
        assertEquals(emptyList<LineaResumen>(), resumen.porCamarero)
        assertNull(resumen.nombres)
        val antes = maquetaResumen(resumen, turno.cerrado, Ejemplos.EMISOR, madrid, 48, true, ::nombreDeAntes)
        val doc = codificador.documentos.last()
        assertEquals(antes, doc)
        assertEquals(antes.lineas(48), doc.lineas(48))
        assertFalse(doc.lineas(48).any { it.contains("Por camarero") })
        assertFalse(doc.lineas(48).any { it.contains("Cobros de fiado") })
        assertEquals(emptyList<LineaResumen>(), resumen.cobrosFiado)
        assertEquals(Cents(750), resumen.arqueo.esperado)
        assertTrue(doc.lineas(48).any { it.startsWith("Apertura") && it.endsWith("emp-sin-ficha") })
        assertTrue(doc.lineas(48).any { it.startsWith("Cierre") && it.endsWith("Encargado") })
    }

    @Test
    fun `la copia de un Z sale con los nombres del cierre aunque después se renombren las fichas`() = runTest {
        conImpresoras(caja, cocina)
        e.almacenPin.pin = pin
        e.configurarCaja()
        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO)
        val dePaco = cobrarMesaDe(Actor("emp-paco", "movil-1"))
        val turno = e.cerrarTurno(pin, Recuento.deTotal(Cents.of(10)), MotivoDescuadre.ERROR_AL_CONTAR, null)
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id)
        runCurrent()
        val original = codificador.documentos.last()

        e.empleados.actualizar(Empleado("emp-paco", "Francisco", RolEmpleado.CAMARERO))
        e.empleados.actualizar(Empleado(SesionEncargado.ENCARGADO_ID, "David", RolEmpleado.ENCARGADO))
        encolarCaja("pj-2", TipoTrabajo.CIERRE, turno.id, copia = true)
        runCurrent()
        val copia = codificador.documentos.last()
        assertEquals(original.bloques, copia.bloques.drop(2))
        val t = copia.lineas(48)
        assertTrue(t.contains(fila("Paco", "1  ${dePaco.total.format()}", 48)))
        assertTrue(t.any { it.startsWith("Apertura") && it.endsWith("Encargado") })
        assertTrue(t.any { it.startsWith("Cierre") && it.endsWith("Encargado") })
        assertFalse(t.any { it.contains("Francisco") || it.contains("David") })
    }

    /** Una caña en la I1 abierta por [por] y cobrada por el encargado en la tablet. */
    private suspend fun cobrarMesaDe(por: Actor): Venta {
        if (e.emisores.vigente() == null) e.emisores.insertar(Ejemplos.EMISOR)
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2, por = por)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        return e.cobrar(c.id, c.version, Cents.of(5)).venta
    }

    @Test
    fun `el informe X lleva el bloque Por camarero con el nombre de la ficha`() = runTest {
        conImpresoras(caja, cocina)
        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO)
        val venta = cobrarMesaDe(Actor("emp-paco", "movil-1"))
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.INFORME_X, e.turnos.abierto()!!.id)
        runCurrent()
        val t = codificador.documentos.last().lineas(48)
        val bloque = t.indexOf("Por camarero")
        assertTrue(bloque > t.indexOf("Por zona"))
        assertEquals(fila("Paco", "1  ${venta.total.format()}", 48), t[bloque + 1])
    }

    @Test
    fun `el Z pone el nombre de la ficha aunque esté de baja y un texto si no hay ficha`() = runTest {
        conImpresoras(caja, cocina)
        e.almacenPin.pin = pin
        e.configurarCaja()
        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO)
        val dePaco = cobrarMesaDe(Actor("emp-paco", "movil-1"))
        val sinFicha = cobrarMesaDe(Actor("emp-borrado", "movil-2"))
        val turno = e.cerrarTurno(pin, Recuento.deTotal(Cents.of(10)), MotivoDescuadre.ERROR_AL_CONTAR, null)
        e.empleados.actualizar(Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO, activo = false))
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CIERRE, turno.id)
        runCurrent()
        val t = codificador.documentos.last().lineas(48)
        assertTrue(t.contains(fila("Paco", "1  ${dePaco.total.format()}", 48)))
        assertTrue(t.contains(fila(SIN_FICHA, "1  ${sinFicha.total.format()}", 48)))
        assertTrue(t.any { it.startsWith("Cierre") && it.endsWith("Encargado") })
    }

    @Test
    fun `el informe X se calcula en el momento del turno abierto y sin arqueo`() = runTest {
        conImpresoras(caja, cocina)
        val venta = cobrarUnaCana()
        val turno = e.turnos.abierto()!!
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.INFORME_X, turno.id)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(caja.id, trabajos.trabajo("pj-1").impresoEnId)
        val resumen = calcularResumen(turno, Ejemplos.T0, e.turnos, e.ventas, e.cuentas, catalogo, e.auditoria, e.clientes, e.numerosOperacion, e.intentos)
        assertEquals(1, resumen.numeroTickets)
        val doc = codificador.documentos.last()
        assertEquals(maquetaResumen(resumen, null, Ejemplos.EMISOR, madrid, 48, false, nombres()), doc)
        val t = doc.lineas(48)
        assertTrue(t.any { it.trim() == "INFORME X" })
        assertTrue(t.contains(fila("Primero", venta.ticket, 48)))
        assertFalse(t.contains("Arqueo"))
    }

    @Test
    fun `un Z con un emisor que ya no existe o sin emisor usa el vigente`() = runTest {
        conImpresoras(caja, cocina)
        val turno = turnoCerrado()
        val nuevo = cambiarEmisor()
        val json = e.turnos.resumenGuardado(turno.id)!!
        val huerfano = Json.encodeToString(
            ResumenCaja.serializer(), Json.decodeFromString(ResumenCaja.serializer(), json).copy(emisorId = "emisor-borrado"),
        )
        val antiguo = Json.encodeToString(
            ResumenCaja.serializer(), Json.decodeFromString(ResumenCaja.serializer(), json).copy(emisorId = null),
        )
        for ((id, guardado) in listOf("pj-1" to huerfano, "pj-2" to antiguo)) {
            val repo = object : TurnosRepository by e.turnos {
                override suspend fun resumenGuardado(turnoId: String): String? = guardado
            }
            val job = lanzar(cola(turnos = repo))
            encolarCaja(id, TipoTrabajo.CIERRE, turno.id)
            runCurrent()
            assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo(id).estado)
            assertEquals(zEsperado(turno, guardado, emisor = nuevo), codificador.documentos.last())
            job.cancel()
            runCurrent()
        }
    }

    @Test
    fun `el cierre guarda el emisor vigente al cerrar`() = runTest {
        val turno = turnoCerrado()
        val resumen = Json.decodeFromString(ResumenCaja.serializer(), e.turnos.resumenGuardado(turno.id)!!)
        assertEquals(Ejemplos.EMISOR.id, resumen.emisorId)
    }

    @Test
    fun `si leer la base falla al calcular el informe X se reintenta y no queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        cobrarUnaCana()
        val turno = e.turnos.abierto()!!
        var fallos = 1
        val repo = object : TurnosRepository by e.turnos {
            override suspend fun movimientos(turnoId: String) =
                if (fallos-- > 0) throw java.io.IOException("base bloqueada") else e.turnos.movimientos(turnoId)
        }
        arrancar(turnos = repo)
        encolarCaja("pj-1", TipoTrabajo.INFORME_X, turno.id)
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        assertTrue(puerto.envios.isEmpty())
        advanceTimeBy(ESPERA_AVERIA_MS); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(1, puerto.envios.size)
    }

    @Test
    fun `un error que se repite al calcular el informe X lo deja fallido y la cola sigue`() = runTest {
        conImpresoras(caja, cocina)
        cobrarUnaCana()
        val turno = e.turnos.abierto()!!
        val repo = object : TurnosRepository by e.turnos {
            override suspend fun movimientos(turnoId: String): List<Movimiento> = throw IllegalStateException("dato inconsistente")
        }
        arrancar(turnos = repo)
        encolarCaja("pj-1", TipoTrabajo.INFORME_X, turno.id)
        encolarCaja("pj-2", TipoTrabajo.CAJON, "venta-1")
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals(NO_SE_PUEDE_CALCULAR, trabajos.trabajo("pj-1").ultimoError)
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
        assertEquals(1, puerto.envios.size)
        // Y no se reintenta: pasado el tiempo de espera de las averías sigue igual.
        advanceTimeBy(ESPERA_AVERIA_MS * 2); runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals(1, puerto.envios.size)
    }

    @Test
    fun `el informe X de un turno que no existe queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.INFORME_X, "turno-que-no-existe")
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("No se encuentra el turno", trabajos.trabajo("pj-1").ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `una impresora dada de alta después también se atiende`() = runTest {
        conImpresoras(caja)
        arrancar()
        impresoras.flujo.value = listOf(caja, cocina)
        runCurrent()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(cocina.id, trabajos.trabajo("pj-1").impresoEnId)
    }

    @Test
    fun `un error de la base no deja el trabajo fallido y se reintenta`() = runTest {
        conImpresoras(caja, cocina)
        trabajos.fallo = IllegalStateException("disco")
        val errores = mutableListOf<Exception>()
        backgroundScope.launch { cola().arrancar { errores += it } }
        runCurrent()
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        assertEquals("disco", errores.first().message)
        trabajos.fallo = null
        advanceTimeBy(ESPERA_AVERIA_MS); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(1, puerto.envios.size)
    }

    @Test
    fun `una anulación impresa también marca la comanda`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolar("pj-1", "c1", tipo = TipoTrabajo.ANULACION)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(Ejemplos.T0, trabajos.comandasImpresas["c1"])
    }

    @Test
    fun `un ticket sale por la caja con la venta y el emisor de la venta`() = runTest {
        conImpresoras(caja, cocina)
        val venta = cobrarUnaCana()
        // Un emisor más reciente pasa a ser el vigente: el ticket debe seguir llevando el de la venta.
        val nuevo = Ejemplos.EMISOR.copy(id = "emisor-2", nombreComercial = "Otro Bar", titular = "Luis Gil Ruiz", nif = "87654321X", ts = Ejemplos.T0 + 1)
        e.emisores.insertar(nuevo)
        assertEquals(nuevo, e.emisores.vigente())
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.TICKET, venta.id)
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(caja.id, t.impresoEnId)
        assertEquals(maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48), codificador.documentos.last())
        assertNotEquals(maquetaTicket(venta, nuevo, madrid, 48), codificador.documentos.last())
        assertEquals(48, codificador.columnas)
        assertTrue(trabajos.comandasImpresas.isEmpty())
    }

    @Test
    fun `una copia sale con COPIA`() = runTest {
        conImpresoras(caja, cocina)
        val venta = cobrarUnaCana()
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.TICKET, venta.id, copia = true)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48, copia = true), codificador.documentos.last())
    }

    @Test
    fun `un ticket con tarjeta manual lleva el número vigente, y la copia el que haya al reimprimir`() = runTest {
        conImpresoras(caja, cocina)
        val venta = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.TICKET, venta.id)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48), codificador.documentos.last())

        // Se completa el «Sin recibo» y se reimprime: la copia lleva el número.
        e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, venta.id, "482913")
        encolarCaja("pj-2", TipoTrabajo.TICKET, venta.id, copia = true)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
        assertEquals(maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48, copia = true, numeroOperacion = "482913"), codificador.documentos.last())
    }

    @Test
    fun `un ticket con tarjeta manual y número lo lleva desde el original`() = runTest {
        conImpresoras(caja, cocina)
        val venta = cuentaEnviada().let { e.cobrarConTarjetaManual(it.id, it.version, "777") }
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.TICKET, venta.id)
        runCurrent()
        assertEquals(maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48, numeroOperacion = "777"), codificador.documentos.last())
    }

    @Test
    fun `un ticket con tarjeta integrada lleva el código de la operación del intento`() = runTest {
        conImpresoras(caja, cocina)
        val c = cuentaEnviada()
        val datafono = FakeCardPayment().apply { cobrarAprobado(codigo = "TX123") }
        e.cobrosTarjeta(datafono, backgroundScope).empezar(c.id, c.version)
        runCurrent()
        val venta = e.ventas.ventas.values.single()
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.TICKET, venta.id)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48, numeroOperacion = "TX123"), codificador.documentos.last())
    }

    @Test
    fun `un ticket con tarjeta integrada resuelta a mano lleva el número del recibo, aunque el intento tenga código`() = runTest {
        conImpresoras(caja, cocina)
        val c = cuentaEnviada()
        // Un intento con un código guardado que se acabó resolviendo a mano: manda la regla única (AUTO → código).
        e.intentos.insertar(
            IntentoCobroTarjeta(
                id = "int-1", cuentaId = c.id, versionCuenta = c.version, importe = c.total(), proveedor = ProveedorTarjeta.FAKE,
                referenciaCliente = "ref-1", referenciaProveedor = "prov-1", estado = EstadoIntento.UNKNOWN,
                codigoTransaccion = "TX-VIEJO", motivoDenegacion = null, resolucion = null, ventaId = null,
                creadoTs = e.reloj.ts, actualizadoTs = e.reloj.ts, empleadoId = Ejemplos.ACTOR.empleadoId, resueltoPor = null,
            ),
        )
        e.resolverCobroTarjeta("int-1", cobrado = true, numeroOperacion = "555")
        val venta = e.ventas.ventas.values.single()
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.TICKET, venta.id)
        runCurrent()
        assertEquals(maquetaTicket(venta, Ejemplos.EMISOR, madrid, 48, numeroOperacion = "555"), codificador.documentos.last())
    }

    @Test
    fun `una precuenta sale con el título y la hora de la precuenta`() = runTest {
        conImpresoras(caja, cocina)
        val cuenta = cuentaConPrecuenta()
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.PRECUENTA, cuenta.id)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(
            maquetaPrecuenta(cuenta, "Mesa I1", cuenta.precuentaTs!!, e.emisores.vigente(), madrid, 48),
            codificador.documentos.last(),
        )
        assertTrue(trabajos.comandasImpresas.isEmpty())
    }

    @Test
    fun `el cajón manda solo la orden de abrir`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CAJON, "venta-1")
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(Documento(listOf(Bloque.Cajon)), codificador.documentos.last())
        assertEquals(1, puerto.envios.size)
        assertTrue(trabajos.comandasImpresas.isEmpty())
    }

    private val datosJustificante = DatosJustificante(
        numero = 7, ts = Ejemplos.T0, cliente = "Paco", importe = Cents.of(20), forma = MetodoPago.EFECTIVO,
        entregado = Cents.of(50), saldoPendiente = Cents.of(5), cobradoPor = "Encargado", emisorId = Ejemplos.EMISOR.id,
    )

    private suspend fun encolarJustificante(id: String, copia: Boolean = false, texto: String? = datosJustificante.comoTexto()) =
        trabajos.insertar(
            listOf(TrabajoImpresion.deCaja(id, TipoTrabajo.JUSTIFICANTE, "mov-pago", Ejemplos.T0, Ejemplos.ACTOR.empleadoId, copia, texto)),
        )

    @Test
    fun `un justificante sale por la caja con los datos guardados en el trabajo y el emisor de entonces`() = runTest {
        conImpresoras(caja, cocina)
        e.emisores.insertar(Ejemplos.EMISOR)
        val nuevo = Ejemplos.EMISOR.copy(id = "emisor-2", nombreComercial = "Otro Bar", ts = Ejemplos.T0 + 1)
        e.emisores.insertar(nuevo)
        arrancar()
        encolarJustificante("pj-1")
        encolarJustificante("pj-2", copia = true)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(caja.id, trabajos.trabajo("pj-1").impresoEnId)
        val docs = codificador.documentos.takeLast(2)
        assertEquals(maquetaJustificante(datosJustificante, Ejemplos.EMISOR, madrid, 48), docs[0])
        assertEquals(maquetaJustificante(datosJustificante, Ejemplos.EMISOR, madrid, 48, copia = true), docs[1])
        assertTrue(docs[0].lineas(48).contains(fila("Número", "P-000007", 48)))
        assertTrue(docs[1].lineas(48).first().trim() == "COPIA")
    }

    @Test
    fun `un justificante sin datos legibles queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolarJustificante("pj-1", texto = null)
        encolarJustificante("pj-2", texto = "{roto")
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("No se encuentra el justificante", trabajos.trabajo("pj-1").ultimoError)
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-2").estado)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `el informe X lleva los cobros de fiado del turno`() = runTest {
        conImpresoras(caja, cocina)
        val turno = e.turnos.abierto()!!
        val paco = e.nuevoCliente("Paco")
        e.clientes.insertarMovimiento(
            MovimientoFiado("alta", paco.id, TipoMovimientoFiado.ALTA, Cents.of(10), "v", Ejemplos.T0, "emp-encargado"),
        )
        e.saldarCliente(paco.id, Cents.of(4), MetodoPago.EFECTIVO, entregado = Cents.of(4))
        arrancar()
        encolarCaja("pj-x", TipoTrabajo.INFORME_X, turno.id)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-x").estado)
        val t = codificador.documentos.last().lineas(48)
        val bloque = t.indexOf("Cobros de fiado")
        assertTrue(bloque >= 0)
        assertEquals(fila("Efectivo", "1  4,00 €", 48), t[bloque + 1])
    }

    @Test
    fun `el ticket a cuenta lleva el nombre de la ficha al cobrar y la copia sale igual tras renombrar o anonimizar`() = runTest {
        conImpresoras(caja, cocina)
        e.configurarCaja()
        val paco = e.nuevoCliente("Paco")
        val c = cuentaEnviada()
        val venta = e.cobrarACuenta(c.id, c.version, paco.id).venta
        // La venta leída de la base guarda el id, no el nombre.
        assertEquals(paco.id, e.ventas.venta(venta.id)!!.clienteId)
        arrancar(t = e.trabajos)
        runCurrent()
        val original = codificador.documentos.last().lineas(48)
        assertTrue(original.contains("A cuenta: Paco"))

        e.sesion.abrir()
        e.renombrarCliente(paco.id, "Francisco", null)
        e.reimprimir(venta.id)
        runCurrent()
        val copia = codificador.documentos.last().lineas(48)
        assertEquals("COPIA", copia.first().trim())
        assertEquals(original, copia.drop(2))

        // Saldada la deuda, se anonimiza la ficha: la copia sigue saliendo con el nombre del original.
        e.saldarCliente(paco.id, venta.total, MetodoPago.TARJETA_MANUAL, null)
        e.anonimizarCliente(paco.id)
        runCurrent()
        e.reimprimir(venta.id)
        runCurrent()
        assertEquals(copia, codificador.documentos.last().lineas(48))
    }

    @Test
    fun `un ticket de una venta que no existe queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.TICKET, "venta-que-no-existe")
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("No se encuentra el ticket", trabajos.trabajo("pj-1").ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `una precuenta de una cuenta que no existe queda fallida`() = runTest {
        conImpresoras(caja, cocina)
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.PRECUENTA, "cuenta-que-no-existe")
        runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("No se encuentra la cuenta", trabajos.trabajo("pj-1").ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `el cajón no se reintenta si se corta`() = runTest {
        conImpresoras(caja, cocina)
        puerto.resultado = ResultadoEnvio.CORTADO
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CAJON, "venta-1")
        runCurrent()
        advanceTimeBy(60_000); runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals(ResultadoEnvio.CORTADO.texto, trabajos.trabajo("pj-1").ultimoError)
        assertEquals(1, puerto.envios.size)
    }

    @Test
    fun `el cajón no se reintenta si se agota el tiempo`() = runTest {
        conImpresoras(caja, cocina)
        puerto.resultado = ResultadoEnvio.TIEMPO_AGOTADO
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CAJON, "venta-1")
        runCurrent()
        advanceTimeBy(60_000); runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals(1, puerto.envios.size)
    }

    @Test
    fun `el cajón con la avería que llega al enviar queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        puerto.siguientes += ResultadoEnvio.SIN_PAPEL
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CAJON, "venta-1")
        runCurrent()
        advanceTimeBy(60_000); runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals(ResultadoEnvio.SIN_PAPEL.texto, trabajos.trabajo("pj-1").ultimoError)
        assertEquals(1, puerto.envios.size)
    }

    @Test
    fun `el cajón con la impresora sin papel queda fallido`() = runTest {
        conImpresoras(caja, cocina)
        puerto.estado = EstadoImpresora.SIN_PAPEL
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CAJON, "venta-1")
        runCurrent()
        advanceTimeBy(60_000); runCurrent()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoImpresora.SIN_PAPEL.texto, trabajos.trabajo("pj-1").ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `el cajón se reintenta si no conecta`() = runTest {
        conImpresoras(caja, cocina)
        puerto.siguientes += ResultadoEnvio.NO_CONECTA
        puerto.siguientes += ResultadoEnvio.NO_CONECTA
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.CAJON, "venta-1")
        runCurrent()
        advanceTimeBy(2_000); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(3, puerto.envios.size)
    }

    @Test
    fun `el cajón caducado no se abre`() = runTest {
        conImpresoras(caja, cocina)
        encolarCaja("pj-1", TipoTrabajo.CAJON, "venta-1")
        advanceTimeBy(CADUCIDAD_CAJON_MS + 1); runCurrent()
        arrancar()
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-1").estado)
        assertEquals("Caducado", trabajos.trabajo("pj-1").ultimoError)
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `el cajón justo en el límite todavía se abre`() = runTest {
        conImpresoras(caja, cocina)
        encolarCaja("pj-1", TipoTrabajo.CAJON, "venta-1")
        advanceTimeBy(CADUCIDAD_CAJON_MS); runCurrent()
        arrancar()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
    }

    @Test
    fun `un trabajo en curso no lo coge otra impresora aunque cambie la configuración`() = runTest {
        conImpresoras(caja, cocina)
        val lento = PuertoLento()
        val puerta = CompletableDeferred<Unit>()
        lento.puertas[cocina.id] = puerta
        arrancar(lento)
        encolar("pj-1", "c1")
        runCurrent()
        impresoras.flujo.value = listOf(caja, cocina.copy(activa = false))
        runCurrent()
        assertTrue(puerto.envios.isEmpty())
        puerta.complete(Unit)
        runCurrent()
        advanceTimeBy(60_000); runCurrent()
        assertEquals(1, puerto.envios.size)
        assertEquals(cocina.id, puerto.envios.single().first)
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
    }

    @Test
    fun `una impresora lenta no frena a las demás`() = runTest {
        conImpresoras(caja, cocina)
        val lento = PuertoLento()
        lento.puertas[cocina.id] = CompletableDeferred()
        arrancar(lento)
        encolar("pj-1", "c1")
        encolar("pj-2", "c2", puestoId = Ejemplos.PUESTO_BARRA.id)
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
    }

    @Test
    fun `si cambia la impresora de caja el trabajo que espera va a la nueva`() = runTest {
        val otra = caja.copy(id = "imp-otra", nombre = "Otra", host = "192.168.1.52")
        conImpresoras(caja, cocina, otra)
        val lento = PuertoLento()
        lento.puertas[caja.id] = CompletableDeferred()
        arrancar(lento)
        // pj-1 espera detrás de pj-0, que tiene ocupada la impresora de caja.
        encolar("pj-0", "c0", puestoId = Ejemplos.PUESTO_BARRA.id)
        encolar("pj-1", "c1", puestoId = Ejemplos.PUESTO_BARRA.id)
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        ajustes.flujo.value = ajustes.flujo.value + (Ajuste.IMPRESORA_CAJA to otra.id)
        // Menos que el despertar periódico: solo pasa si el cambio de ajuste despierta a la nueva.
        advanceTimeBy(1_000); runCurrent()
        assertEquals(otra.id, trabajos.trabajo("pj-1").impresoEnId)
    }

    @Test
    fun `una lista obsoleta no reimprime un trabajo que ya salió`() = runTest {
        conImpresoras(caja, cocina)
        val lento = PuertoLento()
        val salida = CompletableDeferred<Unit>()
        lento.puertas[cocina.id] = salida
        val demora = TrabajosConDemora()
        arrancar(lento, demora)
        encolar("pj-1", "c1")
        runCurrent()
        // La de caja se despierta, lee la lista (con pj-1) y se queda esperando a Room.
        val lectura = CompletableDeferred<Unit>()
        demora.puerta = lectura
        impresoras.flujo.value = listOf(caja, cocina.copy(activa = false))
        runCurrent()
        // Mientras, cocina termina pj-1.
        salida.complete(Unit)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        lectura.complete(Unit)
        runCurrent()
        assertEquals(1, puerto.envios.size)
        assertEquals(cocina.id, trabajos.trabajo("pj-1").impresoEnId)
    }

    @Test
    fun `si leer los pendientes falla una vez la cola sigue imprimiendo`() = runTest {
        conImpresoras(caja, cocina)
        val t = TrabajosQueFallan().apply { fallosPendientes = 1 }
        arrancar(t = t)
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(ESPERA_AVERIA_MS); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        encolar("pj-2", "c2", creado = Ejemplos.T0 + 1, numero = 2)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
    }

    @Test
    fun `si releer el trabajo falla una vez el trabajo no queda atascado`() = runTest {
        conImpresoras(caja, cocina)
        val t = TrabajosQueFallan().apply { fallosPorId = 1 }
        arrancar(t = t)
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(ESPERA_AVERIA_MS); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(1, puerto.envios.size)
        encolar("pj-2", "c2", creado = Ejemplos.T0 + 1, numero = 2)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
    }

    @Test
    fun `al cancelar con un trabajo reclamado y volver a arrancar se imprime`() = runTest {
        conImpresoras(caja, cocina)
        val t = TrabajosQueSeQuedan().apply { puerta = CompletableDeferred() }
        val c = cola(t = t)
        val primera = lanzar(c)
        // Cocina reclama pj-1 y se queda releyéndolo.
        encolar("pj-1", "c1")
        runCurrent()
        primera.cancel()
        runCurrent()
        assertTrue(puerto.envios.isEmpty())
        lanzar(c)
        advanceTimeBy(ESPERA_AVERIA_MS); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(1, puerto.envios.size)
    }

    @Test
    fun `si falla marcarlo impreso tras imprimir no queda fallido ni se reenvía`() = runTest {
        conImpresoras(caja, cocina)
        arrancar(tx = TransaccionQueFalla(1))
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(ESPERA_AVERIA_MS); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(Ejemplos.T0, t.impresoTs)
        assertEquals(Ejemplos.T0, trabajos.comandasImpresas["c1"])
        advanceTimeBy(60_000); runCurrent()
        assertEquals(1, puerto.envios.size)
    }

    @Test
    fun `sin impresora no marca fallido un trabajo que se está imprimiendo`() = runTest {
        conImpresoras(caja, cocina)
        val lento = PuertoLento()
        val salida = CompletableDeferred<Unit>()
        lento.puertas[cocina.id] = salida
        arrancar(lento)
        encolar("pj-1", "c1")
        runCurrent()
        // Mientras cocina envía pj-1, se quedan sin ninguna impresora y llega otro trabajo.
        impresoras.flujo.value = listOf(caja.copy(activa = false), cocina.copy(activa = false))
        encolar("pj-2", "c2", creado = Ejemplos.T0 + 1, numero = 2)
        runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        assertEquals(SIN_IMPRESORA, trabajos.trabajo("pj-2").ultimoError)
        salida.complete(Unit)
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pj-2").estado)
    }

    @Test
    fun `si la principal no conecta al tercer intento sale por el respaldo con la cabecera`() = runTest {
        conImpresoras(caja, cocina, barra)
        puerto.resultadoPorImpresora[cocina.id] = ResultadoEnvio.NO_CONECTA
        arrancar(cat = conRespaldo)
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(2_000); runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        advanceTimeBy(3_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(barra.id, t.impresoEnId)
        assertTrue(t.desviado)
        assertEquals(listOf(cocina.id, cocina.id, cocina.id, barra.id), puerto.envios.map { it.first })
        assertEquals("RESPALDO · PARA COCINA", textos(codificador.documentos.last()).first())
        assertEquals(setOf(cocina.id), salud.caidas())
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[barra.id])
        assertEquals(EstadoImpresora.SIN_RESPUESTA, salud.estado.value.estados[cocina.id])
    }

    @Test
    fun `con la principal caída los trabajos nuevos van directos al respaldo`() = runTest {
        conImpresoras(caja, cocina, barra)
        salud.caer(cocina.id)
        arrancar(cat = conRespaldo)
        encolar("pj-1", "c1")
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(barra.id, t.impresoEnId)
        assertTrue(t.desviado)
        assertEquals(listOf(barra.id), puerto.envios.map { it.first })
    }

    @Test
    fun `si el respaldo tampoco conecta queda fallido`() = runTest {
        conImpresoras(caja, cocina, barra)
        puerto.resultado = ResultadoEnvio.NO_CONECTA
        arrancar(cat = conRespaldo)
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(2_000); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        advanceTimeBy(2_000); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertTrue(t.desviado)
        assertEquals(3, t.intentos)
        assertEquals(6, puerto.envios.size)
        assertEquals(setOf(cocina.id, barra.id), salud.caidas())
        advanceTimeBy(20_000); runCurrent()
        assertEquals(6, puerto.envios.size)
    }

    @Test
    fun `desviar por primera vez reinicia los intentos`() = runTest {
        conImpresoras(caja, cocina, barra)
        puerto.resultado = ResultadoEnvio.NO_CONECTA
        salud.caer(cocina.id)
        arrancar(cat = conRespaldo)
        trabajos.datos["c1"] = datos(1)
        trabajos.insertar(
            listOf(
                TrabajoImpresion(
                    id = "pj-1", tipo = TipoTrabajo.COMANDA, origenId = "c1", puestoId = Ejemplos.COCINA.id,
                    intentos = 2, siguienteIntentoTs = Ejemplos.T0, creadoTs = Ejemplos.T0, creadoPor = Ejemplos.ACTOR.empleadoId,
                ),
            ),
        )
        runCurrent()
        assertEquals(1, puerto.envios.size)
        advanceTimeBy(2_000); runCurrent()
        assertEquals(2, puerto.envios.size)
        advanceTimeBy(3_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertTrue(t.desviado)
        assertEquals(3, t.intentos)
        assertEquals(listOf(barra.id, barra.id, barra.id), puerto.envios.map { it.first })
    }

    @Test
    fun `dos minutos sin papel en la principal la desvían al respaldo`() = runTest {
        conImpresoras(caja, cocina, barra)
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        arrancar(cat = conRespaldo)
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(115_000); runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoImpresora.SIN_PAPEL, salud.estado.value.estados[cocina.id])
        advanceTimeBy(5_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(barra.id, t.impresoEnId)
        assertEquals(setOf(cocina.id), salud.caidas())
    }

    @Test
    fun `sin respaldo la principal caída deja el trabajo fallido`() = runTest {
        conImpresoras(caja, cocina)
        puerto.resultadoPorImpresora[cocina.id] = ResultadoEnvio.NO_CONECTA
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(2_000); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertFalse(t.desviado)
        assertEquals(setOf(cocina.id), salud.caidas())
    }

    @Test
    fun `si no se puede maquetar queda fallido y la impresora sigue con el siguiente`() = runTest {
        // El puesto de barra no tiene impresora: su comanda va a la caja, que aquí tiene 1 columna.
        conImpresoras(caja.copy(columnas = 1), cocina)
        arrancar()
        encolar("pj-1", "c1", puestoId = Ejemplos.PUESTO_BARRA.id)
        encolarCaja("pj-2", TipoTrabajo.CAJON, "ev-1", creado = Ejemplos.T0 + 1)
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.FALLIDO, t.estado)
        assertEquals(NO_SE_PUEDE_MAQUETAR, t.ultimoError)
        advanceTimeBy(1); runCurrent()
        // El cajón no lleva texto: sale por la misma impresora justo después.
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-2").estado)
        assertEquals(listOf(caja.id), puerto.envios.map { it.first })
    }

    @Test
    fun `una impresora caída se mira cada 30 segundos y se recupera cuando responde`() = runTest {
        conImpresoras(caja, cocina)
        puerto.resultadoPorImpresora[cocina.id] = ResultadoEnvio.NO_CONECTA
        arrancar()
        encolar("pj-1", "c1")
        runCurrent()
        advanceTimeBy(2_000); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        assertEquals(setOf(cocina.id), salud.caidas())
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_RESPUESTA
        advanceTimeBy(24_000); runCurrent()
        assertEquals(setOf(cocina.id), salud.caidas())
        // A los 30 s se mira: sigue sin responder.
        advanceTimeBy(1_000); runCurrent()
        assertEquals(setOf(cocina.id), salud.caidas())
        assertEquals(EstadoImpresora.SIN_RESPUESTA, salud.estado.value.estados[cocina.id])
        // A los 60 s responde: deja de estar caída.
        puerto.porImpresora.remove(cocina.id)
        advanceTimeBy(30_000); runCurrent()
        assertTrue(salud.caidas().isEmpty())
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[cocina.id])
    }

    @Test
    fun `una impresora caída que se da de baja deja de estar caída`() = runTest {
        conImpresoras(caja, cocina.copy(activa = false))
        salud.caer(cocina.id)
        arrancar()
        advanceTimeBy(30_000); runCurrent()
        assertTrue(salud.caidas().isEmpty())
    }

    @Test
    fun `reintentar ahora saca el trabajo sin esperar y quita la caída`() = runTest {
        conImpresoras(caja, cocina)
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        val c = cola()
        lanzar(c)
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(Ejemplos.T0 + ESPERA_AVERIA_MS, trabajos.trabajo("pj-1").siguienteIntentoTs)
        salud.caer(cocina.id)
        advanceTimeBy(1_000); runCurrent()
        puerto.porImpresora.remove(cocina.id)
        c.reintentarAhora(cocina.id)
        runCurrent()
        val t = trabajos.trabajo("pj-1")
        assertEquals(EstadoTrabajo.IMPRESO, t.estado)
        assertEquals(Ejemplos.T0 + 1_000, t.impresoTs)
        assertTrue(salud.caidas().isEmpty())
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[cocina.id])
    }

    @Test
    fun `al arrancar se consulta el estado de las impresoras activas`() = runTest {
        conImpresoras(caja, cocina, barra.copy(activa = false))
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        cola().consultarEstados()
        assertEquals(
            mapOf(caja.id to EstadoImpresora.LISTA, cocina.id to EstadoImpresora.SIN_PAPEL),
            salud.estado.value.estados,
        )
        assertTrue(salud.caidas().isEmpty())
    }

    /** Apunta a qué impresoras se les pregunta el estado; con [puerta], la respuesta espera a que se abra. */
    private inner class PuertoQueApunta : PrinterPort by puerto {
        val preguntadas = mutableListOf<String>()
        var puerta: CompletableDeferred<Unit>? = null
        override suspend fun estado(impresora: Impresora): EstadoImpresora {
            preguntadas += impresora.id
            val respuesta = puerto.estado(impresora)
            puerta?.await()
            return respuesta
        }
    }

    /** La app recién abierta con la cocina apagada y la caja bien: lo preguntado al abrir ya no está en la lista. */
    private suspend fun TestScope.abiertaConLaCocinaApagada(p: PuertoQueApunta, cat: CatalogRepository = catalogo) {
        conImpresoras(caja, cocina, barra.copy(activa = false))
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_RESPUESTA
        val c = cola(p, cat = cat)
        c.consultarEstados()
        lanzar(c)
        assertEquals(EstadoImpresora.SIN_RESPUESTA, salud.estado.value.estados[cocina.id])
        p.preguntadas.clear()
    }

    @Test
    fun `apagada al abrir la app y encendida después, pasa sola a lista sin imprimir nada`() = runTest {
        abiertaConLaCocinaApagada(PuertoQueApunta())
        puerto.porImpresora.remove(cocina.id)
        advanceTimeBy(29_000); runCurrent()
        assertEquals(EstadoImpresora.SIN_RESPUESTA, salud.estado.value.estados[cocina.id])
        advanceTimeBy(1_000); runCurrent()
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[cocina.id])
        assertTrue(puerto.envios.isEmpty())
    }

    @Test
    fun `si sigue apagada sigue sin respuesta, no queda caída y sus comandas no se desvían`() = runTest {
        val p = PuertoQueApunta()
        abiertaConLaCocinaApagada(p, cat = conRespaldo)
        impresoras.flujo.value = listOf(caja, cocina, barra)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(listOf(cocina.id, cocina.id), p.preguntadas)
        assertEquals(EstadoImpresora.SIN_RESPUESTA, salud.estado.value.estados[cocina.id])
        assertTrue(salud.caidas().isEmpty())
        assertTrue(puerto.envios.isEmpty())

        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(cocina.id, trabajos.trabajo("pj-1").impresoEnId)
        assertFalse(trabajos.trabajo("pj-1").desviado)
    }

    @Test
    fun `solo se vuelve a mirar la que no responde, y deja de mirarse cuando está bien`() = runTest {
        val p = PuertoQueApunta()
        abiertaConLaCocinaApagada(p)
        puerto.porImpresora.remove(cocina.id)
        advanceTimeBy(30_000); runCurrent()
        assertEquals(listOf(cocina.id), p.preguntadas)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(listOf(cocina.id), p.preguntadas)
    }

    @Test
    fun `una que no responde deja de mirarse al darla de baja`() = runTest {
        val p = PuertoQueApunta()
        abiertaConLaCocinaApagada(p)
        advanceTimeBy(30_000); runCurrent()
        assertEquals(listOf(cocina.id), p.preguntadas)
        impresoras.flujo.value = listOf(caja, cocina.copy(activa = false))
        advanceTimeBy(60_000); runCurrent()
        assertEquals(listOf(cocina.id), p.preguntadas)
    }

    @Test
    fun `una caída que sigue sin responder se mira una sola vez en cada sondeo`() = runTest {
        val p = PuertoQueApunta()
        abiertaConLaCocinaApagada(p)
        salud.caer(cocina.id)
        advanceTimeBy(30_000); runCurrent()
        assertEquals(listOf(cocina.id), p.preguntadas)
        assertEquals(setOf(cocina.id), salud.caidas())
    }

    @Test
    fun `si imprime mientras se la mira, la respuesta atrasada no tapa que está lista`() = runTest {
        val p = PuertoQueApunta()
        abiertaConLaCocinaApagada(p)
        val puerta = CompletableDeferred<Unit>()
        p.puerta = puerta
        advanceTimeBy(30_000); runCurrent()
        assertEquals(listOf(cocina.id), p.preguntadas)
        p.puerta = null
        encolar("pj-1", "c1")
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[cocina.id])
        puerta.complete(Unit)
        runCurrent()
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[cocina.id])
    }

    /** Los avisos que la impresora da contestando: se arreglan en ella, sin tocar la tablet. */
    private val averias = listOf(EstadoImpresora.SIN_PAPEL, EstadoImpresora.TAPA_ABIERTA, EstadoImpresora.CON_ERROR)

    @Test
    fun `sin papel, con la tapa abierta o con error, al arreglarla pasa sola a lista`() {
        for (averia in averias) runTest {
            val p = PuertoQueApunta()
            conImpresoras(caja, cocina)
            puerto.porImpresora[cocina.id] = averia
            val c = cola(p)
            c.consultarEstados()
            lanzar(c)
            p.preguntadas.clear()

            advanceTimeBy(30_000); runCurrent()
            assertEquals(averia, salud.estado.value.estados[cocina.id])
            assertTrue(salud.caidas().isEmpty())
            puerto.porImpresora.remove(cocina.id)
            advanceTimeBy(30_000); runCurrent()
            assertEquals("$averia", EstadoImpresora.LISTA, salud.estado.value.estados[cocina.id])
            assertEquals("$averia", listOf(cocina.id, cocina.id), p.preguntadas)
            assertTrue(puerto.envios.isEmpty())
        }
    }

    @Test
    fun `de un aviso a otro, el estado se pone al día`() = runTest {
        abiertaConLaCocinaApagada(PuertoQueApunta())
        for (averia in averias) {
            puerto.porImpresora[cocina.id] = averia
            advanceTimeBy(30_000); runCurrent()
            assertEquals(averia, salud.estado.value.estados[cocina.id])
        }
    }

    @Test
    fun `una respuesta atrasada no tapa un aviso más reciente`() = runTest {
        val p = PuertoQueApunta()
        abiertaConLaCocinaApagada(p)
        val puerta = CompletableDeferred<Unit>()
        p.puerta = puerta
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        advanceTimeBy(30_000); runCurrent()
        assertEquals(listOf(cocina.id), p.preguntadas)
        // Mientras se espera, por otro lado se sabe que tiene la tapa abierta.
        salud.anotar(cocina.id, EstadoImpresora.TAPA_ABIERTA)
        puerta.complete(Unit)
        runCurrent()
        assertEquals(EstadoImpresora.TAPA_ABIERTA, salud.estado.value.estados[cocina.id])
    }

    @Test
    fun `con una comanda esperando papel no se sondea, y al ponerlo sale una sola vez`() = runTest {
        val p = PuertoQueApunta()
        conImpresoras(caja, cocina)
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        arrancar(p)
        encolar("pj-1", "c1")
        advanceTimeBy(62_000); runCurrent()
        // Solo las preguntas de su propio ciclo: una cada 5 s, de 0 a 60.
        assertEquals(List(13) { cocina.id }, p.preguntadas)
        assertTrue(puerto.envios.isEmpty())
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)

        puerto.porImpresora.remove(cocina.id)
        advanceTimeBy(60_000); runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(listOf(cocina.id), puerto.envios.map { it.first })
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[cocina.id])
    }

    @Test
    fun `sin papel y ya sin trabajos se vuelve a sondear`() = runTest {
        val p = PuertoQueApunta()
        conImpresoras(caja, cocina)
        puerto.porImpresora[cocina.id] = EstadoImpresora.SIN_PAPEL
        arrancar(p)
        encolar("pj-1", "c1")
        runCurrent()
        trabajos.actualizar(trabajos.trabajo("pj-1").fallido("Quitado"))
        p.preguntadas.clear()
        advanceTimeBy(29_000); runCurrent()
        assertEquals(emptyList<String>(), p.preguntadas)
        puerto.porImpresora.remove(cocina.id)
        advanceTimeBy(1_000); runCurrent()
        assertEquals(listOf(cocina.id), p.preguntadas)
        assertEquals(EstadoImpresora.LISTA, salud.estado.value.estados[cocina.id])
    }

    @Test
    fun `un trabajo que espera en otra impresora no impide sondear`() = runTest {
        val p = PuertoQueApunta()
        abiertaConLaCocinaApagada(p)
        puerto.porImpresora[caja.id] = EstadoImpresora.SIN_PAPEL
        encolar("pj-1", "c1", puestoId = Ejemplos.PUESTO_BARRA.id)
        advanceTimeBy(30_000); runCurrent()
        assertEquals(EstadoTrabajo.PENDIENTE, trabajos.trabajo("pj-1").estado)
        assertEquals(1, p.preguntadas.count { it == cocina.id })
        // La caja, solo su ciclo: de 0 a 30.
        assertEquals(7, p.preguntadas.count { it == caja.id })
    }

    /** Un tramo de Paco el 7 (20:00–02:00 en Madrid) y otro el 8 (12:00–16:00). */
    private fun fichaje(id: String, jornada: LocalDate, entrada: String, salida: String) = runBlocking {
        fun ts(texto: String) = LocalDateTime.parse(texto).atZone(madrid).toInstant().toEpochMilli()
        e.tramos.insertar(
            Tramo(
                id = id, empleadoId = "emp-paco", jornada = jornada, entrada = ts(entrada), salida = ts(salida),
                origen = OrigenTramo.FICHADO, relojSospechoso = false, sustituyeA = null, sustituido = false,
                estado = EstadoTramo.VIGENTE, motivo = null, nota = null, corregidoPor = null, corregidoTs = null,
            ),
        )
    }

    @Test
    fun `el resumen de fichajes de un empleado sale por la caja maquetado al imprimir`() = runTest {
        conImpresoras(caja)
        runBlocking { e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO) }
        fichaje("tf-1", LocalDate.of(2026, 11, 7), "2026-11-07T20:00", "2026-11-08T02:00")
        fichaje("tf-2", LocalDate.of(2026, 11, 8), "2026-11-08T12:00", "2026-11-08T16:00")
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.FICHAJES, "emp-paco|2026-11-07|2026-11-08")
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        assertEquals(caja.id, trabajos.trabajo("pj-1").impresoEnId)
        val doc = codificador.documentos.last()
        val t = textos(doc)
        assertTrue(t.contains(fila("Empleado", "Paco", 48)))
        assertTrue(t.contains("Paco"))
        assertTrue(t.contains(fila("  20:00–02:00", "6 h", 48)))
        assertTrue(t.contains(fila("  12:00–16:00", "4 h", 48)))
        assertTrue(t.contains(fila("Total Paco", "10 h", 48)))
        assertTrue(t.contains(fila("Total periodo", "10 h", 48)))
    }

    @Test
    fun `el resumen de fichajes con asterisco dice Todos y el de un origen malo queda fallido`() = runTest {
        conImpresoras(caja)
        runBlocking { e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO) }
        fichaje("tf-1", LocalDate.of(2026, 11, 8), "2026-11-08T12:00", "2026-11-08T16:00")
        arrancar()
        encolarCaja("pj-1", TipoTrabajo.FICHAJES, "*|2026-11-08|2026-11-08")
        encolarCaja("pj-2", TipoTrabajo.FICHAJES, "sin-formato")
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pj-1").estado)
        val t = textos(codificador.documentos.last())
        assertTrue(t.contains(fila("Empleado", "Todos", 48)))
        val malo = trabajos.trabajo("pj-2")
        assertEquals(EstadoTrabajo.FALLIDO, malo.estado)
        assertEquals("No se encuentra el informe", malo.ultimoError)
    }

    @Test
    fun `el detalle de una deuda sale por la caja con los datos guardados en el trabajo`() = runTest {
        conImpresoras(caja, cocina)
        e.emisores.insertar(Ejemplos.EMISOR)
        arrancar()
        val datos = es.laterraza.tpv.domain.impresion.DatosDetalleFiado(
            Ejemplos.T0, "Pepe",
            listOf(es.laterraza.tpv.domain.impresion.DeudaImpresa(Ejemplos.T0, "T-000001", "Barra", emptyList(), Cents.of(3), Cents.of(3))),
            Ejemplos.EMISOR.id,
        )
        trabajos.insertar(listOf(TrabajoImpresion.deCaja("pd-1", TipoTrabajo.DETALLE_FIADO, "c-1", Ejemplos.T0, Ejemplos.ACTOR.empleadoId, textoExtra = datos.comoTexto())))
        trabajos.insertar(listOf(TrabajoImpresion.deCaja("pd-2", TipoTrabajo.DETALLE_FIADO, "c-1", Ejemplos.T0, Ejemplos.ACTOR.empleadoId, textoExtra = "{")))
        runCurrent()
        assertEquals(EstadoTrabajo.IMPRESO, trabajos.trabajo("pd-1").estado)
        assertEquals(es.laterraza.tpv.domain.impresion.maquetaDetalleFiado(datos, Ejemplos.EMISOR, madrid, 48), codificador.documentos.last())
        assertEquals(EstadoTrabajo.FALLIDO, trabajos.trabajo("pd-2").estado)
    }

    @Test
    fun `en la demostración todos los papeles lo dicen`() = runTest {
        conImpresoras(caja, cocina)
        ajustes.guardar(Ajuste.DEMO, "1")
        val venta = cobrarUnaCana()
        encolar("pj-1", "env-1")
        encolarCaja("pj-2", TipoTrabajo.TICKET, venta.id)
        encolarCaja("pj-3", TipoTrabajo.CAJON, venta.id)

        arrancar()

        val papeles = codificador.documentos.filter { it.bloques != listOf(Bloque.Cajon) }
        assertEquals(2, papeles.size)
        assertTrue(papeles.all { textos(it).first() == AVISO_DEMO && textos(it).last() == AVISO_DEMO })
        assertEquals(1, codificador.documentos.count { it.bloques == listOf(Bloque.Cajon) })
    }

    @Test
    fun `sin la marca de demostración ningún papel lleva el aviso`() = runTest {
        for (valor in listOf(null, "0", "")) {
            conImpresoras(caja, cocina)
            valor?.let { ajustes.guardar(Ajuste.DEMO, it) }
            encolar("pj-$valor", "env-$valor")
            arrancar()
        }

        assertEquals(3, codificador.documentos.size)
        assertTrue(codificador.documentos.none { AVISO_DEMO in textos(it) })
    }
}
