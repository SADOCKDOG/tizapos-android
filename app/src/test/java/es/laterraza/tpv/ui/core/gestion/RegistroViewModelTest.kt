package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.conDosCompras
import es.laterraza.tpv.application.nuevoCliente
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.EventoAuditoria
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.gestion.CambiarCierreGestion
import es.laterraza.tpv.application.gestion.CambiarNoDisponibles
import es.laterraza.tpv.application.TODO_EL_DIA
import org.junit.Assert.assertNotEquals
import es.laterraza.tpv.application.gestion.CambiarPermisoAgotado
import es.laterraza.tpv.application.gestion.GuardarFamilia
import es.laterraza.tpv.application.gestion.GuardarPlato
import es.laterraza.tpv.application.impresion.ElegirImpresoraCaja
import es.laterraza.tpv.application.impresion.ElegirImpresorasPuesto
import es.laterraza.tpv.application.impresion.GuardarImpresora
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.domain.carta.BorradorPlato
import es.laterraza.tpv.domain.carta.resumen
import es.laterraza.tpv.data.seed.DatosDeReferencia
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.application.personal.MotivoSalidaTablet
import es.laterraza.tpv.domain.caja.MotivoCajon
import es.laterraza.tpv.domain.caja.MotivoDescuadre
import es.laterraza.tpv.domain.caja.MotivoMovimiento
import es.laterraza.tpv.domain.caja.Recuento
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.inventario.Gasto
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.venta.OrigenCobroTarjeta
import es.laterraza.tpv.application.inventario.AltaMaestroStock
import es.laterraza.tpv.application.inventario.AltaProductoStock
import es.laterraza.tpv.application.inventario.BajaProductoStock
import es.laterraza.tpv.application.inventario.CambiarProductoStock
import es.laterraza.tpv.application.inventario.CorregirStock
import es.laterraza.tpv.application.inventario.DeshacerLote
import es.laterraza.tpv.application.inventario.Elaborar
import es.laterraza.tpv.application.inventario.EntradaDeMercancia
import es.laterraza.tpv.domain.inventario.LineaEscandallo
import es.laterraza.tpv.application.inventario.RecuperarProductoStock
import es.laterraza.tpv.domain.inventario.Milesimas
import es.laterraza.tpv.domain.inventario.MotivoCorreccionStock
import es.laterraza.tpv.domain.inventario.TipoArticulo
import es.laterraza.tpv.domain.inventario.TipoMaestroStock
import es.laterraza.tpv.domain.inventario.UnidadStock
import es.laterraza.tpv.domain.inventario.ProductoStock
import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.domain.personal.Dispositivo
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.Tramo
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class RegistroViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()

    @Test
    fun `del más reciente al más antiguo, con quién, qué, antes y después`() = runTest {
        e.marcarAgotado(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)
        e.reloj.ts += 60_000
        e.sesion.abrir()
        CambiarPermisoAgotado(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)(false)

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(listOf("Ajuste cambiado", "Agotado"), l.map { it.que })
        assertEquals("Encargado", l[0].quien)
        assertEquals("Camareros marcan agotados", l[0].sobre)
        assertEquals("Sí", l[0].antes)
        assertEquals("No", l[0].despues)
        assertEquals("Camarero", l[1].quien)
    }

    @Test
    fun `una anulación con el PIN del encargado dice quién la autorizó`() = runTest {
        e.almacenPin.pin = "1234"
        val c = e.abrirMesa(Ejemplos.I1.id, 2).let { e.anadir(it.id, it.version, Ejemplos.CANA.id, "fmt-cana") }.let { e.enviar(it.id, it.version) }
        e.anularLinea(c.id, c.version, c.lineas.single().id, Ejemplos.ERROR_AL_PEDIR.id, null, pin = "1234")
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        // Es el mismo que la pidió: no se repite como autorizante.
        assertEquals("Encargado", vm.lineas.value.single { it.que == "Línea anulada" }.quien)
    }

    @Test
    fun `un camarero con el PIN del encargado enseña quién autorizó`() = runTest {
        e.empleados.insertar(Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO), "cod:1234")
        e.auditoria.registrar(
            EventoAuditoria("ev-1", e.reloj.ts, "emp-paco", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.LINEA_ANULADA, TipoEntidad.CUENTA, "c1", null,
                mapOf("autorizadoPor" to "emp-encargado")),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        assertEquals("Paco · Autorizó: encargado", vm.lineas.value.single().quien)
    }

    @Test
    fun `los ajustes de permisos salen con el texto de la pantalla y la sesión de la tablet en minutos`() = runTest {
        e.sesion.abrir()
        e.cambiarAjustesPermisos.camarerosCobran(false)
        e.reloj.ts += 60_000
        e.cambiarAjustesPermisos.camarerosAbrenCajon(false)
        e.reloj.ts += 60_000
        e.cambiarAjustesPermisos.minutosSesionTablet(30)
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(listOf("Ajuste cambiado", "Ajuste cambiado", "Ajuste cambiado"), l.map { it.que })
        assertEquals("Minutos de la sesión de la tablet", l[0].sobre)
        assertEquals("10 min", l[0].antes)
        assertEquals("30 min", l[0].despues)
        assertEquals("Los camareros pueden abrir el cajón sin cobrar", l[1].sobre)
        assertEquals("Sí", l[1].antes)
        assertEquals("No", l[1].despues)
        assertEquals("Los camareros pueden cobrar", l[2].sobre)
        assertEquals("Sí", l[2].antes)
        assertEquals("No", l[2].despues)
    }

    @Test
    fun `el cajón enseña el motivo de la lista y la nota`() = runTest {
        e.almacenPin.pin = "1234"
        e.configurarCaja()
        e.abrirTurno(Cents.of(100), null)
        e.reloj.ts += 60_000
        e.abrirCajon(MotivoCajon.DAR_CAMBIO, null, null)
        e.reloj.ts += 60_000
        e.abrirCajon(MotivoCajon.OTRO, "Cambiar el rollo", null)
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val cajones = vm.lineas.value.filter { it.que == "Cajón abierto" }
        assertEquals(listOf("Otro · Cambiar el rollo", "Dar cambio"), cajones.map { it.sobre })
        assertEquals(listOf("Encargado", "Encargado"), cajones.map { it.quien })
    }

    @Test
    fun `el pago de un fiado enseña el justificante, el importe y la forma, y su reimpresión el justificante`() = runTest {
        e.configurarCaja()
        e.abrirTurno(Cents.ZERO, null)
        val paco = e.nuevoCliente("Paco")
        e.clientes.insertarMovimiento(
            es.laterraza.tpv.domain.cuenta.MovimientoFiado(
                "alta", paco.id, es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado.ALTA, Cents.of(10), null, e.reloj.ts, "emp-encargado",
            ),
        )
        e.reloj.ts += 60_000
        e.saldarCliente(paco.id, Cents.of(4), es.laterraza.tpv.domain.venta.MetodoPago.TARJETA_MANUAL, null)
        e.reloj.ts += 60_000
        e.saldarCliente(paco.id, Cents.of(1), es.laterraza.tpv.domain.venta.MetodoPago.EFECTIVO, Cents.of(1))
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val pagos = vm.lineas.value.filter { it.que == "Pago del fiado" }
        assertEquals(listOf("Paco · P-000002", "Paco · P-000001"), pagos.map { it.sobre })
        assertEquals(listOf("1,00 € · Efectivo", "4,00 € · Tarjeta (manual) · sin recibo"), pagos.map { it.despues })

        e.trabajos.flujo.value = e.trabajos.flujo.value.map { it.impreso("imp-caja", e.reloj.ts) }
        e.reloj.ts += 60_000
        e.reimprimirJustificante(paco.id, 1L)
        vm.recargar()
        val reimpreso = vm.lineas.value.first()
        assertEquals("Justificante reimpreso", reimpreso.que)
        assertEquals("Paco · P-000001", reimpreso.sobre)
    }

    @Test
    fun `el cambio de datáfono dice de qué forma a cuál, sin dirección`() = runTest {
        e.sesion.abrir()
        casosTarjeta(e).guardar(
            es.laterraza.tpv.application.tarjeta.ConfigDatafono(
                es.laterraza.tpv.application.tarjeta.FormaTarjeta.COMERCIA, "192.168.1.60", "ab".repeat(32),
            ),
            "clave",
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val linea = vm.lineas.value.first()
        assertEquals("Cobro con tarjeta", linea.sobre)
        assertEquals("Datáfono o móvil aparte", linea.antes)
        assertEquals("Datáfono de Comercia", linea.despues)
        assertEquals(false, "192.168" in linea.toString())
    }

    @Test
    fun `los cobros con tarjeta manual dicen el número o sin recibo, y el número añadido dice de qué cobro`() = runTest {
        e.configurarCaja()
        e.abrirTurno(Cents.ZERO, null)
        suspend fun cuenta(nombre: String) =
            e.abrirBarra(nombre).let { e.anadir(it.id, it.version, Ejemplos.CANA.id, "fmt-cana") }.let { e.enviar(it.id, it.version) }
        cuenta("Ana").let { e.cobrarConTarjetaManual(it.id, it.version, "482913") }
        e.reloj.ts += 60_000
        val sinRecibo = cuenta("Luis").let { e.cobrarConTarjetaManual(it.id, it.version, null) }
        e.reloj.ts += 60_000
        e.anadirNumeroOperacion(OrigenCobroTarjeta.SALE, sinRecibo.id, "777")
        e.reloj.ts += 60_000
        val lola = e.nuevoCliente("Lola")
        e.clientes.insertarMovimiento(
            es.laterraza.tpv.domain.cuenta.MovimientoFiado(
                "alta", lola.id, es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado.ALTA, Cents.of(10), null, e.reloj.ts, "emp-encargado",
            ),
        )
        e.saldarCliente(lola.id, Cents.of(4), es.laterraza.tpv.domain.venta.MetodoPago.TARJETA_MANUAL, null, "123")
        e.reloj.ts += 60_000
        e.saldarCliente(lola.id, Cents.of(2), es.laterraza.tpv.domain.venta.MetodoPago.TARJETA_MANUAL, null)
        val pago = e.clientes.guardados.last { it.tipo == es.laterraza.tpv.domain.cuenta.TipoMovimientoFiado.PAGO }
        e.reloj.ts += 60_000
        e.anadirNumeroOperacion(OrigenCobroTarjeta.FIADO_PAYMENT, pago.id, "888")

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        val cobros = l.filter { it.que == "Cobro con tarjeta (manual)" }
        assertEquals(listOf("T-000002", "T-000001"), cobros.map { it.sobre })
        assertEquals(listOf("1,50 € · sin recibo", "1,50 € · Op. 482913"), cobros.map { it.despues })
        val pagos = l.filter { it.que == "Pago del fiado" }
        assertEquals(listOf("2,00 € · Tarjeta (manual) · sin recibo", "4,00 € · Tarjeta (manual) · Op. 123"), pagos.map { it.despues })
        val anadidos = l.filter { it.que == "Nº de operación añadido" }
        assertEquals(listOf("Fiado Lola", "T-000002"), anadidos.map { it.sobre })
        assertEquals(listOf("Op. 888", "Op. 777"), anadidos.map { it.despues })
    }

    @Test
    fun `los cobros con tarjeta integrada dicen el ticket, el importe, el código y cómo se resolvieron`() = runTest {
        e.configurarCaja()
        e.abrirTurno(Cents.ZERO, null)
        val fake = es.laterraza.tpv.application.tarjeta.FakeCardPayment()
        val tarjeta = e.cobrosTarjeta(fake, backgroundScope)
        suspend fun cuenta(nombre: String) =
            e.abrirBarra(nombre).let { e.anadir(it.id, it.version, Ejemplos.CANA.id, "fmt-cana") }.let { e.enviar(it.id, it.version) }
        fake.cobrarAprobado(codigo = "TX123")
        cuenta("Ana").let { tarjeta.empezar(it.id, it.version) }
        testScheduler.runCurrent()
        e.reloj.ts += 60_000
        val desconocido = es.laterraza.tpv.application.tarjeta.RespuestaFake.Resultado(
            es.laterraza.tpv.application.tarjeta.ChargeResult.Unknown(null),
        )
        fake.programarCharge(desconocido, desconocido)
        val noCobrado = cuenta("Luis").let { tarjeta.empezar(it.id, it.version) }
        testScheduler.runCurrent()
        e.reloj.ts += 60_000
        e.resolverCobroTarjeta(noCobrado, cobrado = false, numeroOperacion = null)
        e.reloj.ts += 60_000
        val cobrado = cuenta("Eva").let { tarjeta.empezar(it.id, it.version) }
        testScheduler.runCurrent()
        e.reloj.ts += 60_000
        e.resolverCobroTarjeta(cobrado, cobrado = true, numeroOperacion = null)
        e.reloj.ts += 60_000
        e.auditoria.registrar(
            EventoAuditoria(
                "ev-sin-venta", e.reloj.ts, "emp-encargado", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.COBRO_TARJETA_SIN_VENTA,
                TipoEntidad.CUENTA, "c1", null,
                mapOf("intentoId" to "i1", "importe" to "150", "resolucion" to "AUTO", "motivo" to "la cuenta ha cambiado", "codigoTransaccion" to "TX9"),
            ),
        )

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        val cobros = l.filter { it.que == "Cobro con tarjeta" }
        assertEquals(listOf("T-000002", "T-000001"), cobros.map { it.sobre })
        assertEquals(listOf("1,50 €", "1,50 € · Op. TX123"), cobros.map { it.despues })
        val resueltos = l.filter { it.que == "Cobro con tarjeta resuelto a mano" }
        assertEquals(listOf("T-000002", null), resueltos.map { it.sobre })
        assertEquals(listOf("1,50 € · Sí se cobró · sin recibo", "1,50 € · No se cobró"), resueltos.map { it.despues })
        val sinVenta = l.single { it.que == "Cobro con tarjeta sin venta" }
        assertEquals("la cuenta ha cambiado", sinVenta.sobre)
        assertEquals("1,50 € · Op. TX9", sinVenta.despues)
    }

    @Test
    fun `los eventos de un cliente guardan solo su id y enseñan el nombre actual de la ficha, también tras anonimizar`() = runTest {
        e.abrirTurno(Cents.ZERO, null)
        val paco = e.nuevoCliente("Paco", "El del coche")
        var c = e.abrirMesa(Ejemplos.I1.id, comensales = 2)
        c = e.anadir(c.id, c.version, Ejemplos.CANA.id, "fmt-cana")
        c = e.enviar(c.id, c.version)
        val venta = e.cobrarACuenta(c.id, c.version, paco.id).venta
        e.saldarCliente(paco.id, venta.total, es.laterraza.tpv.domain.venta.MetodoPago.TARJETA_MANUAL, null)
        e.sesion.abrir()
        e.renombrarCliente(paco.id, "Francisco", null)
        e.bajaCliente(paco.id)
        e.recuperarCliente(paco.id)

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        fun sobre(que: String) = vm.lineas.value.single { it.que == que }.sobre
        assertEquals("Francisco", sobre("Cliente dado de alta"))
        assertEquals("Francisco", sobre("Cliente renombrado"))
        assertEquals("Francisco", sobre("Cliente dado de baja"))
        assertEquals("Francisco", sobre("Cliente recuperado"))
        assertEquals("${venta.ticket} · Francisco", sobre("Cobro a cuenta"))
        assertEquals("Francisco · P-000001", sobre("Pago del fiado"))

        e.anonimizarCliente(paco.id)
        vm.recargar()
        assertEquals("Cliente 0001", sobre("Cliente anonimizado"))
        assertEquals("Cliente 0001", sobre("Cliente dado de alta"))
        assertEquals("${venta.ticket} · Cliente 0001", sobre("Cobro a cuenta"))
        assertEquals("Cliente 0001 · P-000001", sobre("Pago del fiado"))
        // Ninguna línea enseña ya el nombre ni el apodo de antes.
        vm.lineas.value.forEach { l ->
            listOfNotNull(l.sobre, l.antes, l.despues).forEach { t ->
                listOf("Paco", "Francisco", "El del coche").forEach { n -> assertEquals(false, t.contains(n)) }
            }
        }
    }

    @Test
    fun `la salida de la tablet dice el motivo con palabras`() = runTest {
        val salidas = listOf(
            MotivoSalidaTablet.SALIDA to "Cierre de la app",
            MotivoSalidaTablet.CAMBIO to "Cambio de persona",
            MotivoSalidaTablet.INACTIVIDAD to "Cierre por inactividad",
            MotivoSalidaTablet.BAJA to "Dado de baja",
            MotivoSalidaTablet.VENCIDO to "Fuera de sus fechas",
        )
        salidas.forEachIndexed { i, (motivo, _) ->
            e.auditoria.registrar(
                EventoAuditoria("ev-$i", e.reloj.ts + i, "emp-encargado", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.TABLET_SALIDA,
                    TipoEntidad.EMPLEADO, "emp-encargado", null, mapOf("nombre" to "Encargado", "motivo" to motivo)),
            )
        }
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        assertEquals(salidas.map { it.second }.reversed(), vm.lineas.value.map { it.despues })
    }

    @Test
    fun `el cierre de Gestión sale con su nombre y en minutos`() = runTest {
        e.sesion.abrir()
        CambiarCierreGestion(e.tx, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)(15)
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.single()
        assertEquals("Ajuste cambiado", l.que)
        assertEquals("Cierre de Gestión sin uso", l.sobre)
        assertEquals("5 min", l.antes)
        assertEquals("15 min", l.despues)
    }

    @Test
    fun `los no disponibles salen con el nombre de la franja y de los platos`() = runTest {
        e.sesion.abrir()
        CambiarNoDisponibles(e.tx, e.calendario, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)(
            TODO_EL_DIA.id, setOf(Ejemplos.SECRETO.id), emptySet(),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.single()
        assertEquals("No disponibles cambiados", l.que)
        assertEquals("Todo el día", l.sobre)
        assertEquals("", l.antes.orEmpty())
        assertEquals(Ejemplos.SECRETO.nombre, l.despues)
    }

    @Test
    fun `el agotado enseña hasta cuándo y el técnico de adb sale como tal`() = runTest {
        e.marcarAgotado(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)
        e.auditoria.registrar(
            EventoAuditoria("x", e.reloj.ts + 1, "adb", "d", TipoEvento.PIN_BORRADO, TipoEntidad.PIN, "encargado", "adb", emptyMap()),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals("Técnico (adb)", l[0].quien)
        assertEquals(true, l[1].despues!!.startsWith("Hasta ") && l[1].despues!!.contains("/"))
    }

    @Test
    fun `ofrecer hoy y dejar de ofrecer se leen con el plato y hasta cuándo`() = runTest {
        e.sesion.abrir()
        e.gestionCarta.guardarPlato(Ejemplos.SECRETO.copy(fueraDeCarta = true))
        e.ofrecerHoy(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)
        e.reloj.ts += 1_000
        e.dejarDeOfrecer(Ejemplos.SECRETO.id, Ejemplos.SECRETO.nombre)
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(listOf("Fuera de carta: ya no se ofrece", "Fuera de carta: se ofrece hoy"), l.map { it.que })
        assertEquals(listOf("Secreto ibérico", "Secreto ibérico"), l.map { it.sobre })
        assertEquals(true, l[1].despues!!.startsWith("Hasta "))
        assertNull(l[0].despues)
    }

    @Test
    fun `todos los tipos de evento tienen texto legible`() {
        val tipos = TipoEvento::class.java.declaredFields
            .filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .map { it.get(null) as String }
        assertEquals(true, tipos.size >= 33)
        tipos.forEach { assertNotEquals(it, queEs(it)) }
    }

    @Test
    fun `la entrada, el cambio de persona y la salida de la tablet se leen con el nombre`() = runTest {
        e.almacenPin.pin = "4321"
        e.sesion.abrir()
        val paco = e.personal.alta("Paco", "1234", "1234")
        e.sesionTablet.entrar(paco, "1234")
        e.reloj.ts += 1_000
        e.sesionTablet.entrar("emp-encargado", "4321")
        e.reloj.ts += 1_000
        e.sesionTablet.salir(MotivoSalidaTablet.CAMBIO)
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.filter { it.que.contains("tablet") }
        assertEquals(
            listOf("Salida de la tablet", "Salida de la tablet", "Entrada en la tablet", "Entrada en la tablet"),
            l.map { it.que },
        )
        assertEquals(listOf("Encargado", "Paco", "Encargado", "Paco"), l.map { it.sobre })
        assertEquals(listOf("Cambio de persona", "Cambio de persona", null, null), l.map { it.despues })
        assertEquals("Paco", l[1].quien)
    }

    @Test
    fun `los eventos de formatos se leen en español`() {
        assertEquals("Formato nuevo", queEs(TipoEvento.NOMBRE_FORMATO_CREADO))
        assertEquals("Formato cambiado", queEs(TipoEvento.NOMBRE_FORMATO_CAMBIADO))
        assertEquals("Formato dado de baja", queEs(TipoEvento.NOMBRE_FORMATO_BAJA))
        assertEquals("Formato recuperado", queEs(TipoEvento.NOMBRE_FORMATO_RECUPERADO))
    }

    @Test
    fun `los eventos de la sala se leen en español`() {
        assertEquals("Zona nueva", queEs(TipoEvento.ZONA_CREADA))
        assertEquals("Zona cambiada", queEs(TipoEvento.ZONA_CAMBIADA))
        assertEquals("Zona movida", queEs(TipoEvento.ZONA_MOVIDA))
        assertEquals("Zona dada de baja", queEs(TipoEvento.ZONA_BAJA))
        assertEquals("Zona recuperada", queEs(TipoEvento.ZONA_RECUPERADA))
        assertEquals("Mesa nueva", queEs(TipoEvento.MESA_CREADA))
        assertEquals("Mesa cambiada", queEs(TipoEvento.MESA_CAMBIADA))
        assertEquals("Mesa movida", queEs(TipoEvento.MESA_MOVIDA))
        assertEquals("Mesa dada de baja", queEs(TipoEvento.MESA_BAJA))
        assertEquals("Mesa recuperada", queEs(TipoEvento.MESA_RECUPERADA))
    }

    @Test
    fun `los eventos de pases se leen en español`() {
        assertEquals("Pase nuevo", queEs(TipoEvento.PASE_CREADO))
        assertEquals("Pase cambiado", queEs(TipoEvento.PASE_CAMBIADO))
        assertEquals("Pase movido", queEs(TipoEvento.PASE_MOVIDO))
        assertEquals("Pase dado de baja", queEs(TipoEvento.PASE_BAJA))
        assertEquals("Pase recuperado", queEs(TipoEvento.PASE_RECUPERADO))
    }

    private fun guardarPlato() = GuardarPlato(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids, e.cuentas, e.catalogo, e.escandallos, e.stock, e.ofertas)

    /** En el fake la familia se llama como su id; aquí le damos un nombre de verdad. */
    private fun nombrarCarnes() {
        val c = e.gestionCarta.flujo.value
        e.gestionCarta.flujo.value = c.copy(familias = c.familias.map { if (it.familia.id == "fam-carnes") it.copy(familia = it.familia.copy(nombre = "Carnes")) else it })
    }

    @Test
    fun `un plato cambiado enseña solo lo que cambió, con nombres y en euros`() = runTest {
        e.sesion.abrir()
        val b = BorradorPlato.desde(Ejemplos.SECRETO)
        guardarPlato()(b.copy(puestoId = Ejemplos.PUESTO_BARRA.id, formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "9,50") else f }))
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.single()
        assertEquals("Producto cambiado", l.que)
        assertEquals("Secreto ibérico", l.sobre)
        assertEquals("Puesto: Cocina · Precio Plato: 9,00 €", l.antes)
        assertEquals("Puesto: Barra · Precio Plato: 9,50 €", l.despues)
    }

    @Test
    fun `un plato nuevo enseña sus datos con nombres`() = runTest {
        nombrarCarnes()
        e.sesion.abrir()
        val b = BorradorPlato.desde(Ejemplos.SECRETO)
        e.stock.insertar(ProductoStock("st-cerveza", "Cerveza", UnidadStock.UD, Cents(100), null, activo = true, creadoTs = Ejemplos.T0))
        val referencia = listOf(LineaEscandallo("st-cerveza", Milesimas(1_000)))
        guardarPlato()(b.copy(id = null, nombre = "Presa", formatos = b.formatos.take(1).map { it.copy(id = null, coste = "4", referencia = referencia) }))
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.single { it.que == "Producto nuevo" }
        assertEquals("Presa", l.sobre)
        assertEquals(null, l.antes)
        assertEquals(
            "Nombre: Presa · Familia: Carnes · Puesto: Cocina · Pase: Segundos · IVA: 10 % · Precio Plato: 9,00 € · Coste Plato: 4,00 € · Alérgenos: ninguno",
            l.despues,
        )
    }

    @Test
    fun `un apunte antiguo sin cambios sale como sin cambios, y los formatos reactivados se dicen`() = runTest {
        val r = Ejemplos.SECRETO.resumen()
        e.auditoria.registrar(
            EventoAuditoria("a", e.reloj.ts, "emp-encargado", "d", TipoEvento.PRODUCTO_CAMBIADO, TipoEntidad.PRODUCTO, Ejemplos.SECRETO.id, null, mapOf("antes" to r, "despues" to r)),
        )
        e.auditoria.registrar(
            EventoAuditoria("b", e.reloj.ts + 1, "emp-encargado", "d", TipoEvento.PRODUCTO_CAMBIADO, TipoEntidad.PRODUCTO, Ejemplos.SECRETO.id, null,
                mapOf("antes" to r, "despues" to r, "formatosReactivados" to "1")),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val (reactivados, viejo) = vm.lineas.value
        assertEquals(null, viejo.antes)
        assertEquals("Sin cambios", viejo.despues)
        assertEquals("Formatos: de baja", reactivados.antes)
        assertEquals("Formatos: activos", reactivados.despues)
    }

    @Test
    fun `un formato quitado y vuelto a añadir se dice, cambie o no algo más`() = runTest {
        val r = Ejemplos.SECRETO.resumen()
        fun evento(id: String, ts: Long, despues: String) = EventoAuditoria(
            id, ts, "emp-encargado", "d", TipoEvento.PRODUCTO_CAMBIADO, TipoEntidad.PRODUCTO, Ejemplos.SECRETO.id, null,
            mapOf("antes" to r, "despues" to despues, "formatosNuevos" to "Ración"),
        )
        e.auditoria.registrar(evento("a", e.reloj.ts, r))
        e.auditoria.registrar(evento("b", e.reloj.ts + 1, Ejemplos.SECRETO.copy(nombre = "Presa").resumen()))
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val (conCambio, igual) = vm.lineas.value
        assertEquals(null, igual.antes)
        assertEquals("Quitado y vuelto a añadir: Ración", igual.despues)
        assertEquals("Nombre: ${Ejemplos.SECRETO.nombre}", conCambio.antes)
        assertEquals("Nombre: Presa · Quitado y vuelto a añadir: Ración", conCambio.despues)
    }

    @Test
    fun `una familia cambiada enseña su nombre de antes y el de ahora`() = runTest {
        e.sesion.abrir()
        val guardar = GuardarFamilia(e.tx, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)
        val f = guardar(null, "Pizzas")
        e.reloj.ts += 60_000
        guardar(f.id, "Pastas")
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val (cambio, alta) = vm.lineas.value
        assertEquals("Pastas", cambio.sobre)
        assertEquals("Nombre: Pizzas", cambio.antes)
        assertEquals("Nombre: Pastas", cambio.despues)
        assertEquals("Nombre: Pizzas", alta.despues)
    }

    @Test
    fun `la impresora de caja sale con su nombre y los de las impresoras`() = runTest {
        e.sesion.abrir()
        val guardar = GuardarImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)
        guardar(null, BorradorImpresora("Barra", "192.168.1.50", "9100", 48))
        e.reloj.ts += 60_000
        val cocina = guardar(null, BorradorImpresora("Cocina", "192.168.1.51", "9100", 40))
        e.reloj.ts += 60_000
        ElegirImpresoraCaja(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)(cocina)
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals("Ajuste cambiado", l[0].que)
        assertEquals("Impresora de caja", l[0].sobre)
        assertEquals("Barra", l[0].antes)
        assertEquals("Cocina", l[0].despues)
        assertEquals("Impresora nueva", l[1].que)
        assertEquals("Cocina", l[1].sobre)
    }

    @Test
    fun `un puesto cambiado dice qué puesto es`() = runTest {
        e.sesion.abrir()
        val barra = GuardarImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids)(null, BorradorImpresora("Barra", "192.168.1.50", "9100", 48))
        e.reloj.ts += 60_000
        ElegirImpresorasPuesto(e.tx, e.gestionCarta, e.impresoras, e.sesion, e.auditoria, e.reloj, e.ids)(Ejemplos.COCINA.id, barra, null)
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value[0]
        assertEquals("Puesto cambiado", l.que)
        assertEquals("Cocina", l.sobre)
        assertEquals("Principal: ninguna · Respaldo: ninguna", l.antes)
        assertEquals("Principal: Barra · Respaldo: ninguna", l.despues)
    }

    @Test
    fun `una reimpresión dice el número del ticket`() = runTest {
        e.auditoria.registrar(
            EventoAuditoria("r", e.reloj.ts, "emp-encargado", "d", TipoEvento.TICKET_REIMPRESO, TipoEntidad.VENTA, "v1", null, mapOf("ticket" to "T-000001", "copia" to "1")),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value[0]
        assertEquals("Ticket reimpreso", l.que)
        assertEquals("T-000001", l.sobre)
    }

    private fun eventoDe(empleadoId: String, dispositivoId: String) =
        EventoAuditoria("ev-$dispositivoId", e.reloj.ts, empleadoId, dispositivoId, TipoEvento.CUENTA_ANULADA, TipoEntidad.CUENTA, "c1", null, emptyMap())

    @Test
    fun `un evento de un empleado sale con su nombre`() = runTest {
        e.empleados.insertar(Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO), "cod:1234")
        e.auditoria.registrar(eventoDe("emp-paco", DatosDeReferencia.DISPOSITIVO_CORE))
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        assertEquals("Paco", vm.lineas.value.first().quien)
    }

    @Test
    fun `un evento desde una comandera añade el nombre del móvil`() = runTest {
        e.empleados.insertar(Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO), "cod:1234")
        e.dispositivos.insertar(Dispositivo("dev-1", "xiaomi", "emp-paco", 0), "hash")
        e.auditoria.registrar(eventoDe("emp-paco", "dev-1"))
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        assertEquals("Paco · xiaomi", vm.lineas.value.first().quien)
    }

    @Test
    fun `activar y desactivar la carta en la web se lee tal cual, con la dirección y sin la clave`() = runTest {
        e.sesion.abrir()
        val web = casosWeb(e)
        web.activar("https://www.ejemplo.es/carta/", es.laterraza.tpv.application.web.CLAVE_WEB)
        e.reloj.ts += 60_000
        web.dejar()
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(listOf("Carta en la web desactivada", "Carta en la web activada"), l.map { it.que })
        assertEquals(listOf("https://www.ejemplo.es/carta/", "https://www.ejemplo.es/carta/"), l.map { it.sobre })
        assertTrue(l.all { it.antes == null && it.despues == null })
        assertTrue(es.laterraza.tpv.application.web.CLAVE_WEB !in l.toString())
    }

    @Test
    fun `los ajustes de la caja salen con su nombre y el fondo en euros`() = runTest {
        e.sesion.abrir()
        e.ajustes.guardar(Ajuste.FONDO_FIJO_CENTS, "10000")
        e.cambiarAjustesCaja.fondoFijo(Cents.of(150, 50))
        e.reloj.ts += 60_000
        e.cambiarAjustesCaja.inicioJornada(java.time.LocalTime.of(5, 30))
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val inicio = vm.lineas.value[0]
        assertEquals("Ajuste cambiado", inicio.que)
        assertEquals("Inicio de jornada", inicio.sobre)
        assertEquals("06:00", inicio.antes)
        assertEquals("05:30", inicio.despues)
        val fondo = vm.lineas.value[1]
        assertEquals("Fondo fijo", fondo.sobre)
        assertEquals("100,00 €", fondo.antes)
        assertEquals("150,50 €", fondo.despues)
    }

    @Test
    fun `cada acción de la caja tiene su texto y el cierre muestra el Z y el descuadre`() = runTest {
        e.almacenPin.pin = "1234"
        e.configurarCaja()
        val turno = e.abrirTurno(Cents.of(100), null)
        e.reloj.ts += 60_000
        e.registrarMovimiento(MotivoMovimiento.CAMBIO, Cents.of(5), null, null)
        e.reloj.ts += 60_000
        e.registrarMovimiento(MotivoMovimiento.PAGO_PROVEEDOR, Cents.of(3), null, "1234")
        e.reloj.ts += 60_000
        e.pedirInformeX("1234")
        e.reloj.ts += 60_000
        e.cerrarTurno("1234", Recuento.deTotal(Cents.of(100)), MotivoDescuadre.ERROR_AL_CONTAR, null)
        e.trabajos.actualizar(e.trabajos.flujo.value.last { it.tipo == TipoTrabajo.CIERRE }.impreso("imp-caja", e.reloj.ts))
        e.reloj.ts += 60_000
        e.reimprimirCierre(turno.id)

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(
            listOf("Cierre reimpreso", "Caja cerrada", "Informe X", "Movimiento de caja", "Movimiento de caja", "Caja abierta"),
            l.map { it.que },
        )
        assertEquals("Z-0001", l[0].sobre)
        assertEquals("Z-0001", l[1].sobre)
        assertEquals("Faltan 2,00 €", l[1].despues)
        assertEquals("Encargado", l[1].quien)
        assertEquals("Salida · Pago a proveedor", l[3].sobre)
        assertEquals("3,00 €", l[3].despues)
        assertEquals("Entrada · Cambio", l[4].sobre)
        assertEquals("5,00 €", l[4].despues)
        assertEquals("Fondo 100,00 €", l[5].sobre)
    }

    // --- Fichaje ---

    private fun ts(texto: String) = LocalDateTime.parse(texto).atZone(e.zona).toInstant().toEpochMilli()

    @Test
    fun `las correcciones de fichajes dicen a quién, el motivo, la nota, el antes y el después`() = runTest {
        e.reloj.ts = ts("2026-11-08T20:00")
        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO)
        e.tramos.insertar(
            Tramo(
                "t1", "emp-paco", LocalDate.of(2026, 11, 8), ts("2026-11-08T12:00"), ts("2026-11-08T16:00"), OrigenTramo.FICHADO,
                relojSospechoso = false, sustituyeA = null, sustituido = false, estado = EstadoTramo.VIGENTE, motivo = null,
                nota = null, corregidoPor = null, corregidoTs = null,
            ),
        )
        e.sesion.abrir()
        val corregido = e.corregirTramo("t1", ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null)
        e.reloj.ts += 60_000
        e.anularTramo(corregido, MotivoCorreccion.OTRO, "Era una prueba")
        e.reloj.ts += 60_000
        e.anadirTramo("emp-paco", ts("2026-11-08T09:00"), ts("2026-11-08T11:00"), MotivoCorreccion.OLVIDO, null)

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(listOf("Fichaje añadido", "Fichaje anulado", "Fichaje corregido"), l.map { it.que })
        assertEquals(listOf("Encargado", "Encargado", "Encargado"), l.map { it.quien })
        assertEquals("Paco · Olvidó fichar", l[0].sobre)
        assertNull(l[0].antes)
        assertEquals("08/11 09:00–11:00", l[0].despues)
        assertEquals("Paco · Otro · Era una prueba", l[1].sobre)
        assertEquals("08/11 12:30–16:00", l[1].antes)
        assertEquals("Anulado", l[1].despues)
        assertEquals("Paco · Fichó a otra hora", l[2].sobre)
        assertEquals("08/11 12:00–16:00", l[2].antes)
        assertEquals("08/11 12:30–16:00", l[2].despues)
    }

    @Test
    fun `el cambio de vigencia dice el antes y el después`() = runTest {
        e.sesion.abrir()
        val paco = e.personal.alta("Paco", "1234", "1234")
        e.reloj.ts += 60_000
        e.personal.cambiarVigencia(paco, LocalDate.of(2025, 10, 9), LocalDate.of(2025, 10, 12))
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.first()
        assertEquals("Vigencia cambiada", l.que)
        assertEquals("Paco", l.sobre)
        assertEquals("Desde el 09/10/2025 · Indefinido", l.antes)
        assertEquals("Desde el 09/10/2025 · Hasta el 12/10/2025", l.despues)
    }

    @Test
    fun `fichar dice quién, la salida pendiente y el aviso de reloj`() = runTest {
        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO)
        e.auditoria.registrar(
            EventoAuditoria("ev-1", e.reloj.ts, "emp-paco", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.FICHAJE_ENTRADA,
                TipoEntidad.TRAMO, "t1", null, mapOf("nombre" to "Paco", "jornada" to "2025-10-09", "salidaPendiente" to "2025-10-08")),
        )
        e.auditoria.registrar(
            EventoAuditoria("ev-2", e.reloj.ts + 1, "emp-paco", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.FICHAJE_SALIDA,
                TipoEntidad.TRAMO, "t1", null, mapOf("nombre" to "Paco", "jornada" to "2025-10-09", "relojSospechoso" to "1")),
        )
        e.auditoria.registrar(
            EventoAuditoria("ev-3", e.reloj.ts + 2, "emp-paco", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.FICHAJE_ENTRADA,
                TipoEntidad.TRAMO, "t2", null, mapOf("nombre" to "Paco", "jornada" to "2025-10-09")),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(listOf("Entrada fichada", "Salida fichada", "Entrada fichada"), l.map { it.que })
        assertEquals(listOf("Paco", "Paco", "Paco"), l.map { it.sobre })
        assertEquals(listOf(null, "Hora de la tablet dudosa", "Salida del 08/10 sin fichar"), l.map { it.despues })
    }

    @Test
    fun `la carta exportada enseña el fichero`() = runTest {
        e.auditoria.registrar(
            EventoAuditoria("ev-1", e.reloj.ts, "emp-paco", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.CARTA_EXPORTADA,
                TipoEntidad.PRODUCTO, "*", null, mapOf("fichero" to "carta_2026-12-18.csv")),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.single()
        assertEquals("Carta exportada", l.que)
        assertNull(l.sobre)
        assertEquals("carta_2026-12-18.csv", l.despues)
    }

    @Test
    fun `fichajes exportados enseña el formato, las fechas y el fichero`() = runTest {
        e.auditoria.registrar(
            EventoAuditoria("ev-1", e.reloj.ts, "emp-paco", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.FICHAJES_EXPORTADOS,
                TipoEntidad.TRAMO, "*", null,
                mapOf("formato" to "CSV", "desde" to "2026-11-01", "hasta" to "2026-11-30", "empleadoId" to "*", "nombre" to "Todos",
                    "fichero" to "fichajes_2026-11.csv")),
        )
        e.auditoria.registrar(
            EventoAuditoria("ev-2", e.reloj.ts + 1, "emp-paco", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.FICHAJES_EXPORTADOS,
                TipoEntidad.TRAMO, "emp-paco", null,
                mapOf("formato" to "Papel", "desde" to "2026-11-08", "hasta" to "2026-11-08", "empleadoId" to "emp-paco", "nombre" to "Paco")),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(listOf("Fichajes exportados", "Fichajes exportados"), l.map { it.que })
        assertEquals("Paco", l[0].sobre)
        assertEquals("Papel · 08/11", l[0].despues)
        assertEquals("Todos", l[1].sobre)
        assertEquals("CSV · 01/11–30/11 · fichajes_2026-11.csv", l[1].despues)
    }

    @Test
    fun `los eventos del stock se leen en español`() {
        assertEquals("Producto de stock dado de alta", queEs(TipoEvento.STOCK_ALTA))
        assertEquals("Producto de stock cambiado", queEs(TipoEvento.STOCK_CAMBIADO))
        assertEquals("Producto de stock dado de baja", queEs(TipoEvento.STOCK_BAJA))
        assertEquals("Producto de stock recuperado", queEs(TipoEvento.STOCK_RECUPERADO))
        assertEquals("Entrada de mercancía", queEs(TipoEvento.STOCK_ENTRADA))
        assertEquals("Corrección de existencias", queEs(TipoEvento.STOCK_CORRECCION))
    }

    @Test
    fun `el stock enseña el nombre de ahora y la cantidad con signo y unidad`() = runTest {
        e.sesion.abrir()
        val alta = AltaProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)
        val latas = alta("Latas", UnidadStock.UD, Cents(90), Milesimas(12_000), null, "fam-stock-01")
        e.reloj.ts += 1_000
        val queso = alta("Queso", UnidadStock.KG, Cents(1_250), Milesimas.CERO, null, "fam-stock-01")
        e.reloj.ts += 1_000
        EntradaDeMercancia(e.tx, e.stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(latas, Milesimas(12_000), Cents(85), "Albarán 7")
        e.reloj.ts += 1_000
        CorregirStock(e.tx, e.stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(queso, Milesimas(-500), MotivoCorreccionStock.OTRO, "Se cayó")
        e.reloj.ts += 1_000
        CambiarProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(
            latas, "Latas de atún", null, null, "fam-stock-01", TipoArticulo.MATERIA_PRIMA, null, null,
        )
        e.reloj.ts += 1_000
        BajaProductoStock(e.tx, e.stock, e.escandallos, e.gestionCarta, e.sesion, e.auditoria, e.reloj, e.ids)(queso)
        e.reloj.ts += 1_000
        RecuperarProductoStock(e.tx, e.stock, e.sesion, e.auditoria, e.reloj, e.ids)(queso)

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(
            listOf(
                "Producto de stock recuperado", "Producto de stock dado de baja", "Producto de stock cambiado",
                "Corrección de existencias", "Entrada de mercancía", "Producto de stock dado de alta", "Producto de stock dado de alta",
            ),
            l.map { it.que },
        )
        // El nombre es el de ahora, también en lo apuntado antes de cambiarlo.
        assertEquals(
            listOf("Queso", "Queso", "Latas de atún", "Queso · Otro · Se cayó", "Latas de atún · Albarán 7", "Queso", "Latas de atún"),
            l.map { it.sobre },
        )
        assertEquals("Nombre: Latas", l[2].antes)
        assertEquals("Nombre: Latas de atún", l[2].despues)
        assertEquals("-0,5 kg · 12,50 €/kg", l[3].despues)
        assertEquals("+12 ud · 0,85 €/ud", l[4].despues)
        // El alta apunta también la clasificación con la que se dio.
        assertEquals("0 kg · 12,50 €/kg · Familia: Cervezas · Tipo: Materia prima", l[5].despues)
        assertEquals("+12 ud · 0,90 €/ud · Familia: Cervezas · Tipo: Materia prima", l[6].despues)
        assertNull(l[0].despues)
        assertNull(l[1].despues)
    }

    @Test
    fun `cambiar el coste deja un solo apunte con el antes y el después`() = runTest {
        e.stock.conDosCompras("stk-refresco")
        e.sesion.abrir()
        CambiarProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(
            "stk-refresco", "Refresco", Cents(45), null, null, TipoArticulo.MATERIA_PRIMA, null, null,
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.single()
        assertEquals("Producto de stock cambiado", l.que)
        assertEquals("Refresco", l.sobre)
        assertEquals("Coste: 1,50 €/ud", l.antes)
        assertEquals("Coste: 0,45 €/ud", l.despues)
    }

    @Test
    fun `una corrección de algo sin coste no enseña 0 euros, y una entrada de regalo sí`() = runTest {
        e.sesion.abrir()
        val sal = AltaProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(
            "Sal", UnidadStock.UD, Cents.ZERO, Milesimas(5_000), null, "fam-stock-01",
        )
        e.reloj.ts += 1_000
        CorregirStock(e.tx, e.stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(sal, Milesimas(-1_000), MotivoCorreccionStock.ERROR, null)
        e.reloj.ts += 1_000
        EntradaDeMercancia(e.tx, e.stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(sal, Milesimas(2_000), Cents.ZERO, null)
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        assertEquals(listOf("+2 ud · 0,00 €/ud", "-1 ud"), vm.lineas.value.take(2).map { it.despues })
    }

    @Test
    fun `una corrección antigua, sin coste, se lee como antes`() = runTest {
        e.stock.conDosCompras("stk-refresco")
        e.auditoria.registrar(
            EventoAuditoria(
                "ev-antiguo", e.reloj.ts, "caja", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.STOCK_CORRECCION, TipoEntidad.PRODUCTO_STOCK,
                "stk-refresco", null, mapOf("movimientoId" to "m-1", "cantidad" to "-1000", "unidad" to "UD", "motivo" to "ERROR"),
            ),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        assertEquals("-1 ud", vm.lineas.value.single().despues)
    }

    @Test
    fun `el alta de stock enseña la familia, el tipo, el proveedor y la ubicación, y las antiguas se leen como antes`() = runTest {
        e.sesion.abrir()
        val proveedor = AltaMaestroStock(e.tx, e.maestrosStock, e.sesion, e.auditoria, e.reloj, e.ids)(TipoMaestroStock.PROVEEDOR, "Makro")
        e.reloj.ts += 1_000
        val alta = AltaProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)
        alta("Rioja", UnidadStock.UD, Cents(300), Milesimas(6_000), null, "fam-stock-03", TipoArticulo.MERCANCIA, proveedor, "loc-barra")
        e.reloj.ts += 1_000
        alta("Sal", UnidadStock.KG, Cents(50), Milesimas.CERO, null, null, exigirFamilia = false)
        // Un apunte de antes de la clasificación: sin familia, tipo, proveedor ni ubicación.
        e.reloj.ts += 1_000
        e.auditoria.registrar(
            EventoAuditoria(
                "ev-antiguo", e.reloj.ts, "caja", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.STOCK_ALTA, TipoEntidad.PRODUCTO_STOCK, "p-antiguo", null,
                mapOf("movimientoId" to "m-1", "cantidad" to "12000", "unidad" to "UD", "coste" to "90"),
            ),
        )

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals("+12 ud · 0,90 €/ud", l[0].despues)
        assertEquals("0 kg · 0,50 €/kg · Tipo: Materia prima", l[1].despues)
        assertEquals("+6 ud · 3,00 €/ud · Familia: Vinos · Tipo: Mercancía · Proveedor: Makro · Ubicación: Barra", l[2].despues)
    }

    private suspend fun apagado(id: String, datos: Map<String, String>) {
        e.reloj.ts += 1_000
        e.auditoria.registrar(
            EventoAuditoria(id, e.reloj.ts, "caja", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.CAJA_APAGADA, TipoEntidad.TABLET, "core", null, datos),
        )
    }

    private fun enElBar(dia: Int, hora: Int, minuto: Int) =
        LocalDateTime.of(2026, 11, dia, hora, minuto).atZone(e.zona).toInstant().toEpochMilli().toString()

    @Test
    fun `un apagado sale como Caja con el texto completo y las horas del bar`() = runTest {
        apagado("ev-1", mapOf("ultimaSenal" to enElBar(25, 16, 5), "encendida" to enElBar(25, 18, 40)))
        apagado("ev-2", mapOf("ultimaSenal" to enElBar(25, 23, 10), "encendida" to enElBar(26, 6, 32)))
        apagado("ev-3", mapOf("ultimaSenal" to enElBar(26, 12, 0), "encendida" to enElBar(26, 11, 0)))
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value
        assertEquals(
            listOf(
                "Caja apagada (la hora de la tablet no cuadra)",
                "Caja apagada. Última señal 25/11 23:10 · encendida 26/11 06:32",
                "Caja apagada. Última señal 16:05 · encendida 18:40",
            ),
            l.map { it.que },
        )
        assertEquals(List(3) { "Caja" }, l.map { it.quien })
        l.forEach {
            assertNull(it.sobre)
            assertNull(it.antes)
            assertNull(it.despues)
        }
    }

    @Test
    fun `un apagado con datos rotos dice solo Caja apagada`() = runTest {
        val hora = enElBar(25, 16, 5)
        apagado("ev-1", emptyMap())
        apagado("ev-2", mapOf("ultimaSenal" to hora))
        apagado("ev-3", mapOf("encendida" to hora))
        apagado("ev-4", mapOf("ultimaSenal" to "ayer", "encendida" to hora))
        apagado("ev-5", mapOf("ultimaSenal" to hora, "encendida" to ""))
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        assertEquals(List(5) { "Caja apagada" }, vm.lineas.value.map { it.que })
        assertEquals(List(5) { "Caja" }, vm.lineas.value.map { it.quien })
        assertEquals("Caja apagada", queEs(TipoEvento.CAJA_APAGADA))
    }

    @Test
    fun `un escandallo cambiado enseña el plato, el formato y los ingredientes legibles`() = runTest {
        e.sesion.abrir()
        val alta = AltaProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)
        val barril = alta("Cerveza barril", UnidadStock.L, Cents(250), Milesimas.CERO, null, "fam-stock-01")
        val limon = alta("Limón", UnidadStock.UD, Cents(10), Milesimas.CERO, null, "fam-stock-01")
        val b = BorradorPlato.desde(Ejemplos.SECRETO)
        suspend fun guardar(vararg lineas: LineaEscandallo) =
            guardarPlato()(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(referencia = lineas.toList()) else f }))
        e.reloj.ts += 1_000
        guardar(LineaEscandallo(barril, Milesimas(200)))
        e.reloj.ts += 1_000
        guardar(LineaEscandallo(barril, Milesimas(250), 800), LineaEscandallo(limon, Milesimas(1_000)))
        e.reloj.ts += 1_000
        // Hoy no se puede vaciar, pero el Registro conserva los apuntes de cuando sí.
        e.auditoria.registrar(
            EventoAuditoria("vaciado", e.reloj.ts, "emp-encargado", "d", TipoEvento.ESCANDALLO_CAMBIADO, TipoEntidad.FORMATO, "fmt-secreto-plato", null,
                mapOf("productoId" to Ejemplos.SECRETO.id, "antes" to "$barril=250@800,$limon=1000", "despues" to "")),
        )

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.filter { it.que == "Referencia a inventario cambiada" }
        assertEquals(List(3) { "Secreto ibérico · Plato" }, l.map { it.sobre })
        assertEquals(listOf("Cerveza barril 0,25 L (80 %), Limón 1 ud", "Cerveza barril 0,2 L", "Sin referencia a inventario"), l.map { it.antes })
        assertEquals(listOf("Sin referencia a inventario", "Cerveza barril 0,25 L (80 %), Limón 1 ud", "Cerveza barril 0,2 L"), l.map { it.despues })
        assertEquals("Referencia a inventario cambiada", queEs(TipoEvento.ESCANDALLO_CAMBIADO))
    }

    /** Alta de un producto de inventario de la familia de siempre, con [coste] por unidad. */
    private suspend fun altaStock(nombre: String, unidad: UnidadStock, coste: Long, tipo: TipoArticulo = TipoArticulo.MATERIA_PRIMA): String {
        e.reloj.ts += 1_000
        return AltaProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(
            nombre, unidad, Cents(coste), Milesimas(10_000), null, "fam-stock-01", tipo,
        )
    }

    private suspend fun elaborar(id: String, salen: Long, nota: String?, vararg gastos: Pair<String, Long>) {
        e.reloj.ts += 1_000
        Elaborar(e.tx, e.stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(
            id, Milesimas(salen), gastos.map { Gasto(it.first, Milesimas(it.second)) }, nota,
        )
    }

    private suspend fun renombrar(id: String, nombre: String, tipo: TipoArticulo) {
        e.reloj.ts += 1_000
        CambiarProductoStock(e.tx, e.stock, e.maestrosStock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(
            id, nombre, null, null, "fam-stock-01", tipo, null, null,
        )
    }

    @Test
    fun `una elaboración y su deshecho enseñan lo que salió, lo gastado y la nota con los nombres de ahora`() = runTest {
        e.sesion.abrir()
        val aceite = altaStock("Aceite", UnidadStock.L, 400)
        val ajo = altaStock("Ajo", UnidadStock.KG, 500)
        val huevos = altaStock("Huevos", UnidadStock.UD, 20)
        val alioli = altaStock("Salsa", UnidadStock.KG, 0, TipoArticulo.ELABORACION_PROPIA)
        elaborar(alioli, 1_200, "Para el fin de semana", aceite to 1_000, ajo to 100, huevos to 6_000)
        e.reloj.ts += 1_000
        DeshacerLote(e.tx, e.stock, e.jornada, e.sesion, e.auditoria, e.reloj, e.ids)(alioli)
        renombrar(alioli, "Alioli", TipoArticulo.ELABORACION_PROPIA)
        renombrar(ajo, "Ajo morado", TipoArticulo.MATERIA_PRIMA)

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.filter { it.que.startsWith("Elaboración") }
        assertEquals(listOf("Elaboración deshecha", "Elaboración"), l.map { it.que })
        assertEquals(listOf("Alioli", "Alioli"), l.map { it.sobre })
        assertEquals(listOf(null, null), l.map { it.antes })
        assertEquals("1,2 kg · Vuelve al inventario: Aceite 1 L, Ajo morado 0,1 kg, Huevos 6 ud · Para el fin de semana", l[0].despues)
        assertEquals("1,2 kg · 4,75 €/kg · Con: Aceite 1 L, Ajo morado 0,1 kg, Huevos 6 ud · Para el fin de semana", l[1].despues)
    }

    @Test
    fun `una elaboración con algo sin coste dice Sin coste`() = runTest {
        e.sesion.abrir()
        val ajo = altaStock("Ajo", UnidadStock.KG, 0)
        val alioli = altaStock("Alioli", UnidadStock.KG, 0, TipoArticulo.ELABORACION_PROPIA)
        elaborar(alioli, 1_000, null, ajo to 100)

        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        assertEquals("1 kg · Sin coste · Con: Ajo 0,1 kg", vm.lineas.value.single { it.que == "Elaboración" }.despues)
    }

    @Test
    fun `una elaboración con productos que ya no se encuentran los enseña por su id`() = runTest {
        e.auditoria.registrar(
            EventoAuditoria(
                "ev-suelto", e.reloj.ts, "caja", DatosDeReferencia.DISPOSITIVO_CORE, TipoEvento.STOCK_ELABORACION,
                TipoEntidad.PRODUCTO_STOCK, "p-perdido", null,
                mapOf("movimientoId" to "m-1", "cantidad" to "1000", "unidad" to "KG", "coste" to "100", "gastos" to "g-perdido=500"),
            ),
        )
        val vm = RegistroViewModel(casosGestion(e))
        vm.recargar()
        val l = vm.lineas.value.single()
        assertEquals("p-perdido", l.sobre)
        assertEquals("1 kg · 1,00 €/kg · Con: g-perdido", l.despues)
    }
}
