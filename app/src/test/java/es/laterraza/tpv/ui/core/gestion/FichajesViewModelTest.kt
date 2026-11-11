package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.personal.ConsultarTramos
import es.laterraza.tpv.application.personal.TramosRepository
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.Tramo
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

/** Gestión › Fichajes: filtros, lista por jornada y empleado, marcas, historial y los diálogos de corregir, anular y añadir. */
class FichajesViewModelTest {

    @get:Rule val main = ReglaMain()

    private val e = Escenario()
    private val dia7 = LocalDate.of(2026, 11, 7)
    private val dia8 = LocalDate.of(2026, 11, 8)

    private fun ts(texto: String) = LocalDateTime.parse(texto).atZone(e.zona).toInstant().toEpochMilli()

    private fun tramo(id: String, empleadoId: String, jornada: LocalDate, entrada: String, salida: String?) = Tramo(
        id = id, empleadoId = empleadoId, jornada = jornada, entrada = ts(entrada), salida = salida?.let(::ts),
        origen = OrigenTramo.FICHADO, relojSospechoso = false, sustituyeA = null, sustituido = false,
        estado = EstadoTramo.VIGENTE, motivo = null, nota = null, corregidoPor = null, corregidoTs = null,
    )

    /**
     * Son las 20:00 del domingo 8 y el encargado tiene Gestión abierta. Paco trabajó el 7 de 10:00 a 11:00 y el 8 de
     * 12:00 a 16:00 y de 17:00 a 19:30. Ana se dejó la salida del 7 (entró a las 20:00) y hoy está dentro desde las 18:00.
     */
    private fun preparar() = runBlocking {
        e.reloj.ts = ts("2026-11-08T20:00")
        e.empleados.flujo.value = e.empleados.flujo.value +
            Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO) + Empleado("emp-ana", "Ana", RolEmpleado.CAMARERO)
        e.tramos.insertar(tramo("t5", "emp-paco", dia7, "2026-11-07T10:00", "2026-11-07T11:00"))
        e.tramos.insertar(tramo("t3", "emp-ana", dia7, "2026-11-07T20:00", null))
        e.tramos.insertar(tramo("t1", "emp-paco", dia8, "2026-11-08T12:00", "2026-11-08T16:00"))
        e.tramos.insertar(tramo("t2", "emp-paco", dia8, "2026-11-08T17:00", "2026-11-08T19:30"))
        e.tramos.insertar(tramo("t4", "emp-ana", dia8, "2026-11-08T18:00", null))
        e.sesion.abrir()
    }

    private fun abierto(): FichajesViewModel {
        preparar()
        return FichajesViewModel(casosGestion(e)).also { it.abrir() }
    }

    private fun FichajesViewModel.bloque(jornada: LocalDate, nombre: String) =
        estado.value.jornadas.single { it.jornada == jornada }.bloques.single { it.nombre == nombre }

    private fun FichajesViewModel.fila(id: String) =
        estado.value.jornadas.flatMap { it.bloques }.flatMap { it.filas }.single { it.id == id }

    @Test
    fun `crear el ViewModel no consulta nada y abrir la pestaña sí`() {
        preparar()
        var consultas = 0
        val vigilados = object : TramosRepository by e.tramos {
            override fun observar(empleadoId: String?, desde: LocalDate, hasta: LocalDate): Flow<List<Tramo>> {
                consultas++
                return e.tramos.observar(empleadoId, desde, hasta)
            }
        }
        val vm = FichajesViewModel(casosGestion(e, consultarTramos = ConsultarTramos(vigilados)))
        assertEquals(0, consultas)
        assertNull(vm.estado.value.desde)

        vm.abrir()
        assertEquals(1, consultas)
        assertEquals(dia8, vm.estado.value.desde)
        assertEquals(dia8, vm.estado.value.hasta)
    }

    @Test
    fun `la jornada de hoy agrupa por empleado con entrada, salida, duración y el total del día`() {
        val vm = abierto()
        val j = vm.estado.value.jornadas.single()
        assertEquals(dia8, j.jornada)
        assertEquals(listOf("Paco", "Ana"), j.bloques.map { it.nombre })
        val paco = j.bloques[0]
        assertEquals(listOf("12:00", "17:00"), paco.filas.map { it.entrada })
        assertEquals(listOf("16:00", "19:30"), paco.filas.map { it.salida })
        assertEquals(listOf("4 h 00 min", "2 h 30 min"), paco.filas.map { it.duracion })
        assertEquals("6 h 30 min", paco.total)
        // El de hoy aún abierto no es un olvido.
        val ana = j.bloques[1].filas.single()
        assertEquals("En curso", ana.salida)
        assertFalse(ana.sinSalida)
        assertEquals("—", ana.duracion)
        // Los camareros de la lista de filtros: ni el encargado ni el genérico.
        assertEquals(listOf("Paco", "Ana"), vm.estado.value.empleados.map { it.nombre })
    }

    @Test
    fun `un tramo abierto de una jornada pasada sale como Sin salida, destacado`() {
        val vm = abierto()
        vm.diaAnterior()
        assertEquals(dia7, vm.estado.value.desde)
        val ana = vm.bloque(dia7, "Ana").filas.single()
        assertEquals("Sin salida", ana.salida)
        assertTrue(ana.sinSalida)
        assertEquals("0 h 00 min", vm.bloque(dia7, "Ana").total)
    }

    @Test
    fun `día anterior, siguiente, hoy y un rango, y el filtro de empleado`() {
        val vm = abierto()
        vm.elegirRango(dia8, dia7)
        assertEquals(listOf(dia7, dia8), vm.estado.value.jornadas.map { it.jornada })

        vm.elegirEmpleado("emp-ana")
        assertEquals(listOf(listOf("Ana"), listOf("Ana")), vm.estado.value.jornadas.map { j -> j.bloques.map { it.nombre } })
        assertEquals("emp-ana", vm.estado.value.empleadoId)

        vm.elegirEmpleado(null)
        vm.diaSiguiente()
        assertEquals(dia8.plusDays(1), vm.estado.value.desde)
        assertTrue(vm.estado.value.jornadas.isEmpty())
        vm.hoy()
        assertEquals(dia8, vm.estado.value.desde)
    }

    @Test
    fun `corregir abre el diálogo con las horas del tramo, pide motivo y guarda la versión nueva`() {
        val vm = abierto()
        vm.corregir("t1")
        val d = vm.estado.value.dialogo!!
        assertEquals(TipoDialogoTramo.CORREGIR, d.tipo)
        assertEquals("12:00", d.entrada)
        assertEquals("16:00", d.salida)
        assertFalse(d.diaSiguiente)

        vm.cambiar(d.copy(entrada = "12:30"))
        vm.guardar()
        assertEquals("Elige un motivo", vm.estado.value.dialogo!!.errores.single { it.campo == "motivo" }.texto)
        assertEquals(5, e.tramos.flujo.value.size)

        vm.cambiar(vm.estado.value.dialogo!!.copy(motivo = MotivoCorreccion.OTRA_HORA))
        vm.guardar()
        assertNull(vm.estado.value.dialogo)
        val paco = vm.bloque(dia8, "Paco")
        assertEquals(listOf("12:30", "17:00"), paco.filas.map { it.entrada })
        assertEquals(listOf("corregido"), paco.filas[0].marcas)
        assertTrue(paco.filas[0].conHistorial)
        assertEquals("6 h 00 min", paco.total)
        assertEquals("Fichaje corregido", vm.mensaje.value)
    }

    @Test
    fun `al corregir, la salida puede quedar al día siguiente de la entrada`() {
        val vm = abierto()
        vm.diaAnterior()
        vm.corregir("t3")
        val d = vm.estado.value.dialogo!!
        assertEquals("20:00", d.entrada)
        assertEquals("", d.salida)

        // Sin marcar «Día siguiente», las 02:00 son del mismo día que la entrada: el dominio lo rechaza.
        vm.cambiar(d.copy(salida = "02:00", motivo = MotivoCorreccion.OLVIDO))
        vm.guardar()
        assertEquals(
            "La salida tiene que ser posterior a la entrada",
            vm.estado.value.dialogo!!.errores.single { it.campo == "salida" }.texto,
        )
        assertEquals(5, e.tramos.flujo.value.size)

        vm.cambiar(vm.estado.value.dialogo!!.copy(diaSiguiente = true))
        vm.guardar()
        assertNull(vm.estado.value.dialogo)
        val ana = vm.bloque(dia7, "Ana").filas.single()
        assertEquals(ts("2026-11-08T02:00"), ana.tramo.salida)
        assertEquals("02:00 del 08/11", ana.salida)
        assertEquals("6 h 00 min", ana.duracion)
        assertFalse(ana.sinSalida)

        // Al volver a corregirlo, la casilla sale marcada.
        vm.corregir(ana.id)
        assertTrue(vm.estado.value.dialogo!!.diaSiguiente)
    }

    @Test
    fun `una hora de la madrugada en la entrada es de la misma jornada`() {
        val vm = abierto()
        vm.anadir()
        val d = vm.estado.value.dialogo!!
        vm.cambiar(d.copy(empleadoId = "emp-paco", entrada = "00:30", salida = "02:00", motivo = MotivoCorreccion.OLVIDO, jornada = dia7))
        vm.guardar()
        assertNull(vm.estado.value.dialogo)
        val nuevo = e.tramos.flujo.value.single { it.origen == OrigenTramo.ANADIDO }
        assertEquals(dia7, nuevo.jornada)
        assertEquals(ts("2026-11-08T00:30"), nuevo.entrada)
        assertEquals(ts("2026-11-08T02:00"), nuevo.salida)
    }

    @Test
    fun `con Otro la nota es obligatoria y no se guarda nada`() {
        val vm = abierto()
        vm.anular("t2")
        vm.cambiar(vm.estado.value.dialogo!!.copy(motivo = MotivoCorreccion.OTRO, nota = "  "))
        vm.guardar()
        assertEquals("Con «Otro» hay que escribir una nota", vm.estado.value.dialogo!!.errores.single { it.campo == "nota" }.texto)
        assertEquals(5, e.tramos.flujo.value.size)
        assertTrue(e.auditoria.eventos.none { it.tipo.startsWith("WORK_PERIOD_") })
    }

    @Test
    fun `una hora mal escrita se dice en su campo`() {
        val vm = abierto()
        vm.corregir("t1")
        vm.cambiar(vm.estado.value.dialogo!!.copy(entrada = "12h", motivo = MotivoCorreccion.OTRA_HORA))
        vm.guardar()
        assertEquals("Escribe la hora como HH:mm, por ejemplo 06:00", vm.estado.value.dialogo!!.errores.single { it.campo == "entrada" }.texto)
        assertEquals(5, e.tramos.flujo.value.size)
    }

    @Test
    fun `anular deja el tramo tachado, con su marca y sin sumar`() {
        val vm = abierto()
        vm.anular("t2")
        assertEquals(TipoDialogoTramo.ANULAR, vm.estado.value.dialogo!!.tipo)
        assertEquals("Paco · 17:00–19:30", vm.estado.value.dialogo!!.resumen)
        vm.cambiar(vm.estado.value.dialogo!!.copy(motivo = MotivoCorreccion.ERROR))
        vm.guardar()
        assertNull(vm.estado.value.dialogo)
        val paco = vm.bloque(dia8, "Paco")
        val anulado = paco.filas[1]
        assertTrue(anulado.anulado)
        assertEquals(listOf("anulado"), anulado.marcas)
        assertEquals("17:00", anulado.entrada)
        assertEquals("4 h 00 min", paco.total)
    }

    @Test
    fun `añadir pide a quién si se ven todos y deja el tramo marcado`() {
        val vm = abierto()
        vm.anadir()
        val d = vm.estado.value.dialogo!!
        assertEquals(TipoDialogoTramo.ANADIR, d.tipo)
        assertNull(d.empleadoId)
        assertEquals(dia8, d.jornada)
        vm.cambiar(d.copy(entrada = "09:00", salida = "11:00", motivo = MotivoCorreccion.OLVIDO))
        vm.guardar()
        assertEquals("Elige a quién", vm.estado.value.dialogo!!.errores.single { it.campo == "empleado" }.texto)

        vm.cambiar(vm.estado.value.dialogo!!.copy(empleadoId = "emp-paco"))
        vm.guardar()
        assertNull(vm.estado.value.dialogo)
        val paco = vm.bloque(dia8, "Paco")
        assertEquals(listOf("09:00", "12:00", "17:00"), paco.filas.map { it.entrada })
        assertEquals(listOf("añadido"), paco.filas[0].marcas)
        assertEquals("8 h 30 min", paco.total)

        // Con un empleado elegido en el filtro, ya viene puesto; la salida es obligatoria.
        vm.elegirEmpleado("emp-ana")
        vm.anadir()
        assertEquals("emp-ana", vm.estado.value.dialogo!!.empleadoId)
        vm.cambiar(vm.estado.value.dialogo!!.copy(entrada = "09:00", motivo = MotivoCorreccion.OLVIDO))
        vm.guardar()
        assertEquals("Escribe la hora de salida", vm.estado.value.dialogo!!.errores.single { it.campo == "salida" }.texto)
    }

    @Test
    fun `un solape se dice en el diálogo y no se guarda nada`() {
        val vm = abierto()
        vm.anadir()
        vm.cambiar(
            vm.estado.value.dialogo!!.copy(empleadoId = "emp-paco", entrada = "15:00", salida = "17:30", motivo = MotivoCorreccion.OLVIDO),
        )
        vm.guardar()
        assertEquals("Se solapa con otro tramo de la misma persona", vm.estado.value.dialogo!!.errores.single { it.campo == "entrada" }.texto)
        assertEquals(5, e.tramos.flujo.value.size)
    }

    @Test
    fun `si otro lo cambió antes, el error sale en el diálogo`() = runBlocking {
        val vm = abierto()
        vm.corregir("t1")
        e.anularTramo("t1", MotivoCorreccion.ERROR, null)
        vm.cambiar(vm.estado.value.dialogo!!.copy(motivo = MotivoCorreccion.OTRA_HORA))
        vm.guardar()
        val general = vm.estado.value.dialogo!!.errores.single { it.campo == "general" }.texto
        assertTrue(general, general.startsWith("Ese fichaje ya se ha cambiado"))
    }

    @Test
    fun `al tocar un tramo corregido se ve su historial`() {
        val vm = abierto()
        vm.corregir("t1")
        vm.cambiar(vm.estado.value.dialogo!!.copy(entrada = "12:30", motivo = MotivoCorreccion.OTRO, nota = "Llegó tarde"))
        vm.guardar()
        val nueva = vm.bloque(dia8, "Paco").filas[0]
        vm.verHistorial(nueva.id)
        val h = vm.estado.value.historial
        assertNotNull(h)
        assertEquals(listOf("Fichado", "Corregido"), h!!.map { it.titulo })
        assertEquals(listOf("12:00–16:00", "12:30–16:00"), h.map { it.horas })
        assertNull(h[0].detalle)
        assertEquals("Encargado · 08/11/2026 20:00 · Otro · Llegó tarde", h[1].detalle)
        vm.cerrarHistorial()
        assertNull(vm.estado.value.historial)
    }

    @Test
    fun `cerrar la pestaña deja de mirar los tramos y abrirla vuelve a las mismas fechas`() {
        val vm = abierto()
        vm.diaAnterior()
        vm.cerrar()
        runBlocking { e.tramos.insertar(tramo("t6", "emp-paco", dia7, "2026-11-07T12:00", "2026-11-07T13:00")) }
        assertEquals(1, vm.bloque(dia7, "Paco").filas.size)
        vm.abrir()
        assertEquals(dia7, vm.estado.value.desde)
        assertEquals(2, vm.bloque(dia7, "Paco").filas.size)
    }

    @Test
    fun `cerrar la pestaña borra el diálogo y el historial abiertos`() {
        val vm = abierto()
        vm.corregir("t1")
        vm.verHistorial("t1")
        assertNotNull(vm.estado.value.dialogo)
        assertNotNull(vm.estado.value.historial)
        vm.cerrar()
        assertNull(vm.estado.value.dialogo)
        assertNull(vm.estado.value.historial)
    }

    // --- Otro inicio de jornada ---

    @Test
    fun `con la jornada a las 8, las 7 son de la madrugada del día siguiente`() = runBlocking {
        e.ajustes.guardar(Ajuste.INICIO_JORNADA, "08:00")
        e.reloj.ts = ts("2026-11-09T12:00")
        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO)
        e.sesion.abrir()
        val vm = FichajesViewModel(casosGestion(e)).also { it.abrir() }
        assertEquals(LocalDate.of(2026, 11, 9), vm.estado.value.desde)
        assertEquals(LocalTime.of(8, 0), vm.estado.value.inicioJornada)
        vm.diaAnterior()

        vm.anadir()
        vm.cambiar(vm.estado.value.dialogo!!.copy(empleadoId = "emp-paco", entrada = "07:00", salida = "07:45", motivo = MotivoCorreccion.OLVIDO))
        vm.guardar()
        assertNull(vm.estado.value.dialogo)
        vm.anadir()
        vm.cambiar(vm.estado.value.dialogo!!.copy(empleadoId = "emp-paco", entrada = "09:00", salida = "10:00", motivo = MotivoCorreccion.OLVIDO))
        vm.guardar()
        assertNull(vm.estado.value.dialogo)

        val tramos = e.tramos.flujo.value.sortedBy { it.entrada }
        assertEquals(listOf(ts("2026-11-08T09:00"), ts("2026-11-09T07:00")), tramos.map { it.entrada })
        assertEquals(listOf(dia8, dia8), tramos.map { it.jornada })
        val paco = vm.bloque(dia8, "Paco")
        assertEquals(listOf("09:00", "07:00 del 09/11"), paco.filas.map { it.entrada })
        assertEquals("1 h 45 min", paco.total)
    }

    // --- Cambio de hora (Europe/Madrid) ---

    private val dia24oct = LocalDate.of(2026, 10, 24)

    /** El 25/10/2026 a las 03:00 (verano) se vuelve a las 02:00 (invierno): la hora 02:00–03:00 se repite. */
    private fun repetida(hora: String, segunda: Boolean): Long {
        val z = ZonedDateTime.ofLocal(LocalDateTime.parse("2026-10-25T$hora"), e.zona, null)
        return (if (segunda) z.withLaterOffsetAtOverlap() else z.withEarlierOffsetAtOverlap()).toInstant().toEpochMilli()
    }

    /** Paco entró el 24/10 a las 22:00 (verano) y salió a las 02:30 de la segunda vez (invierno): 5 h 30 min. */
    private fun nocheDeOctubre(): FichajesViewModel = runBlocking {
        e.reloj.ts = ts("2026-10-26T12:00")
        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO)
        e.tramos.insertar(tramo("t1", "emp-paco", dia24oct, "2026-10-24T22:00", null).copy(salida = repetida("02:30", segunda = true)))
        e.sesion.abrir()
        FichajesViewModel(casosGestion(e)).also {
            it.abrir()
            it.elegirDia(dia24oct)
        }
    }

    @Test
    fun `un tramo que cruza el cambio de hora de octubre cuenta las horas reales`() {
        val vm = nocheDeOctubre()
        val fila = vm.fila("t1")
        assertEquals("02:30 del 25/10", fila.salida)
        assertEquals("5 h 30 min", fila.duracion)
        assertEquals("5 h 30 min", vm.bloque(dia24oct, "Paco").total)
    }

    @Test
    fun `corregir solo el motivo o la entrada conserva la salida de la hora repetida`() {
        val vm = nocheDeOctubre()
        vm.corregir("t1")
        assertTrue(vm.estado.value.dialogo!!.diaSiguiente)
        vm.cambiar(vm.estado.value.dialogo!!.copy(motivo = MotivoCorreccion.OTRA_HORA))
        vm.guardar()
        assertNull(vm.estado.value.dialogo)
        val primera = e.tramos.flujo.value.single { !it.sustituido }
        assertEquals(ts("2026-10-24T22:00"), primera.entrada)
        assertEquals(repetida("02:30", segunda = true), primera.salida)

        vm.corregir(primera.id)
        vm.cambiar(vm.estado.value.dialogo!!.copy(entrada = "21:00", motivo = MotivoCorreccion.OTRA_HORA))
        vm.guardar()
        assertNull(vm.estado.value.dialogo)
        val segunda = e.tramos.flujo.value.single { !it.sustituido }
        assertEquals(ts("2026-10-24T21:00"), segunda.entrada)
        assertEquals(repetida("02:30", segunda = true), segunda.salida)
        assertEquals("6 h 30 min", vm.fila(segunda.id).duracion)
    }

    @Test
    fun `una hora repetida que se cambia toma el desfase del original, y en un tramo añadido el primero`() {
        val vm = nocheDeOctubre()
        vm.corregir("t1")
        vm.cambiar(vm.estado.value.dialogo!!.copy(salida = "02:45", motivo = MotivoCorreccion.OTRA_HORA))
        vm.guardar()
        assertNull(vm.estado.value.dialogo)
        assertEquals(repetida("02:45", segunda = true), e.tramos.flujo.value.single { !it.sustituido && it.empleadoId == "emp-paco" }.salida)

        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-ana", "Ana", RolEmpleado.CAMARERO)
        vm.anadir()
        vm.cambiar(
            vm.estado.value.dialogo!!.copy(
                empleadoId = "emp-ana", jornada = dia24oct, entrada = "23:00", salida = "02:30", diaSiguiente = true,
                motivo = MotivoCorreccion.OLVIDO,
            ),
        )
        vm.guardar()
        assertNull(vm.estado.value.dialogo)
        assertEquals(repetida("02:30", segunda = false), e.tramos.flujo.value.single { it.empleadoId == "emp-ana" }.salida)
    }

    @Test
    fun `una hora que no existe por el cambio de marzo no se guarda`() = runBlocking {
        e.reloj.ts = ts("2026-03-30T12:00")
        e.empleados.flujo.value = e.empleados.flujo.value + Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO)
        e.sesion.abrir()
        val vm = FichajesViewModel(casosGestion(e)).also { it.abrir() }
        vm.anadir()
        vm.cambiar(
            vm.estado.value.dialogo!!.copy(
                empleadoId = "emp-paco", jornada = LocalDate.of(2026, 3, 28), entrada = "23:00", salida = "02:30",
                diaSiguiente = true, motivo = MotivoCorreccion.OLVIDO,
            ),
        )
        vm.guardar()
        assertEquals(
            "Esa hora no existe ese día (cambio de hora)",
            vm.estado.value.dialogo!!.errores.single { it.campo == "salida" }.texto,
        )
        assertTrue(e.tramos.flujo.value.isEmpty())
    }

    // --- Exportar ---

    @Test
    fun `exportar abre el diálogo con las fechas y el empleado que se están mirando`() {
        val vm = abierto()
        vm.elegirEmpleado("emp-paco")
        vm.exportar()
        val d = vm.estado.value.exportar!!
        assertEquals("emp-paco", d.empleadoId)
        assertEquals(dia8, d.desde)
        assertEquals(dia8, d.hasta)
        assertNull(d.guardado)
        assertNull(d.error)

        vm.cerrarExportar()
        assertNull(vm.estado.value.exportar)
    }

    @Test
    fun `en el diálogo se puede elegir un mes entero o un rango`() {
        val vm = abierto()
        vm.exportar()
        vm.mesExportar()
        var d = vm.estado.value.exportar!!
        assertEquals(LocalDate.of(2026, 11, 1), d.desde)
        assertEquals(LocalDate.of(2026, 11, 30), d.hasta)

        vm.elegirRangoExportar(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 1))
        d = vm.estado.value.exportar!!
        assertEquals(LocalDate.of(2026, 11, 1), d.desde)
        assertEquals(LocalDate.of(2026, 11, 3), d.hasta)
    }

    @Test
    fun `guardar el CSV avisa con el nombre final y deja el diálogo abierto`() {
        val vm = abierto()
        vm.exportar()
        vm.guardarCsv()
        assertEquals("Guardado en Descargas: fichajes_2026-11-08_2026-11-08.csv", vm.mensaje.value)
        val d = vm.estado.value.exportar!!
        assertEquals("fichajes_2026-11-08_2026-11-08.csv", d.guardado)
        assertNull(d.error)
        assertTrue(e.descargas.ficheros.isNotEmpty())
    }

    @Test
    fun `imprimir avisa y cierra el diálogo`() = runBlocking {
        e.configurarCaja()
        val vm = abierto()
        vm.exportar()
        vm.imprimir()
        assertEquals("Imprimiendo el resumen de fichajes", vm.mensaje.value)
        assertNull(vm.estado.value.exportar)
        assertTrue(e.trabajos.flujo.value.any { it.tipo == es.laterraza.tpv.domain.impresion.TipoTrabajo.FICHAJES })
    }

    @Test
    fun `si al guardar falla, el error queda en el diálogo y no se guarda nada`() = runBlocking {
        e.descargas.fallo = es.laterraza.tpv.domain.cuenta.ErrorCuenta.TransicionInvalida(
            es.laterraza.tpv.application.personal.NECESITA_ANDROID_10,
        )
        val vm = abierto()
        vm.exportar()
        vm.guardarCsv()
        val d = vm.estado.value.exportar!!
        assertEquals("Exportar CSV necesita Android 10 o superior", d.error)
        assertNull(d.guardado)
        assertTrue(e.descargas.ficheros.isEmpty())
    }

    @Test
    fun `si al imprimir no hay impresora, el error queda en el diálogo y no se cierra`() {
        val vm = abierto()
        vm.exportar()
        vm.imprimir()
        val d = vm.estado.value.exportar!!
        assertEquals("Sin impresora configurada", d.error)
        assertTrue(e.trabajos.flujo.value.none { it.tipo == es.laterraza.tpv.domain.impresion.TipoTrabajo.FICHAJES })
    }

    @Test
    fun `mientras guarda el CSV el diálogo está ocupado y una segunda pulsación no guarda otra vez`() = runBlocking {
        val suelta = kotlinx.coroutines.CompletableDeferred<Unit>()
        var llamadas = 0
        e.descargas.alGuardar = { llamadas++; suelta.await() }
        val vm = abierto()
        vm.exportar()
        vm.guardarCsv()
        assertTrue(vm.estado.value.exportar!!.ocupado)
        vm.guardarCsv()
        vm.imprimir()
        suelta.complete(Unit)
        assertEquals(1, llamadas)
        assertEquals(1, e.descargas.ficheros.size)
        assertEquals(false, vm.estado.value.exportar!!.ocupado)
        assertEquals("fichajes_2026-11-08_2026-11-08.csv", vm.estado.value.exportar!!.guardado)
    }

    @Test
    fun `una segunda pulsación de Imprimir mientras trabaja no encola otro papel`() = runBlocking {
        e.configurarCaja()
        val suelta = kotlinx.coroutines.CompletableDeferred<Unit>()
        var llamadas = 0
        val vm = abierto()
        vm.exportar()
        e.tx.antesDeEntrar = { llamadas++; if (llamadas == 1) suelta.await() }
        vm.imprimir()
        assertTrue(vm.estado.value.exportar!!.ocupado)
        vm.imprimir()
        suelta.complete(Unit)
        assertEquals(1, e.trabajos.flujo.value.count { it.tipo == es.laterraza.tpv.domain.impresion.TipoTrabajo.FICHAJES })
        assertNull(vm.estado.value.exportar)
    }

    @Test
    fun `si el guardado falla el diálogo vuelve a estar libre y dice por qué`() = runBlocking {
        e.descargas.fallo = java.io.IOException("Disco lleno")
        val vm = abierto()
        vm.exportar()
        vm.guardarCsv()
        val d = vm.estado.value.exportar!!
        assertEquals(false, d.ocupado)
        assertEquals("No se pudo guardar el CSV: Disco lleno", d.error)
        assertNull(vm.mensaje.value)
    }
}
