package es.laterraza.tpv.ui.core.gestion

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
}
