package es.laterraza.tpv.application.personal

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.impresion.SIN_IMPRESORA_CAJA
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.TipoTrabajo
import es.laterraza.tpv.domain.personal.Empleado
import es.laterraza.tpv.domain.personal.EstadoTramo
import es.laterraza.tpv.domain.personal.MotivoCorreccion
import es.laterraza.tpv.domain.personal.OrigenTramo
import es.laterraza.tpv.domain.personal.RolEmpleado
import es.laterraza.tpv.domain.personal.Tramo
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** Exportar los fichajes (spec §6): el CSV, su nombre, el trabajo de impresión y el Registro. */
class ExportarFichajesTest {

    private val e = Escenario()
    private val dia7 = LocalDate.of(2026, 11, 7)
    private val dia8 = LocalDate.of(2026, 11, 8)
    private val noviembre = LocalDate.of(2026, 11, 1) to LocalDate.of(2026, 11, 30)

    private fun ts(texto: String) = LocalDateTime.parse(texto).atZone(e.zona).toInstant().toEpochMilli()

    private fun tramo(id: String, empleadoId: String, jornada: LocalDate, entrada: String, salida: String?) = Tramo(
        id = id, empleadoId = empleadoId, jornada = jornada, entrada = ts(entrada), salida = salida?.let(::ts),
        origen = OrigenTramo.FICHADO, relojSospechoso = false, sustituyeA = null, sustituido = false,
        estado = EstadoTramo.VIGENTE, motivo = null, nota = null, corregidoPor = null, corregidoTs = null,
    )

    private val nombres = mapOf("emp-paco" to "Paco", "emp-inigo" to "Íñigo", SESION_ENCARGADO to "Encargado")

    private fun nombre(id: String) = nombres[id] ?: id

    private fun texto(bytes: ByteArray) = String(bytes, Charsets.UTF_8).removePrefix("﻿")

    private fun filas(bytes: ByteArray) = texto(bytes).split("\r\n").filter { it.isNotEmpty() }

    /** Son las 20:00 del domingo 8. Paco e Íñigo, camareros; Gestión abierta. */
    private fun preparar() = runBlocking {
        e.reloj.ts = ts("2026-11-08T20:00")
        e.empleados.flujo.value = e.empleados.flujo.value +
            Empleado("emp-paco", "Paco", RolEmpleado.CAMARERO) + Empleado("emp-inigo", "Íñigo", RolEmpleado.CAMARERO)
        e.sesion.abrir()
    }

    // --- El CSV ---

    @Test
    fun `el CSV empieza con el BOM y la cabecera separada por punto y coma`() {
        val bytes = e.exportarFichajes.csv(emptyList(), emptyMap(), ::nombre, dia8)
        assertArrayEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), bytes.copyOfRange(0, 3))
        assertEquals(
            listOf("Empleado;Jornada;Entrada;Salida;Minutos;Estado;Entrada original;Salida original;Motivo;Nota;Corregido por;Corregido el"),
            filas(bytes),
        )
        assertEquals(CABECERA_CSV, filas(bytes).single())
    }

    @Test
    fun `una fila por tramo vigente o anulado, con las fechas completas y sin los sustituidos`() = runTest {
        preparar()
        e.tramos.insertar(tramo("t1", "emp-paco", dia7, "2026-11-07T20:00", "2026-11-08T02:00"))
        e.tramos.insertar(tramo("t2", "emp-paco", dia8, "2026-11-08T12:00", "2026-11-08T16:00"))
        e.reloj.ts = ts("2026-11-08T20:00")
        e.corregirTramo("t2", ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null)
        e.tramos.insertar(tramo("t3", "emp-inigo", dia8, "2026-11-08T10:00", "2026-11-08T11:00"))
        e.anularTramo("t3", MotivoCorreccion.ERROR, null)

        val vigentes = e.tramos.vigentes(null, dia7, dia8)
        val historial = vigentes.filter { it.sustituyeA != null }.associate { it.id to e.tramos.historial(it.id) }
        val f = filas(e.exportarFichajes.csv(vigentes, historial, ::nombre, dia8))
        assertEquals(4, f.size)
        assertEquals("Paco;07/11/2026;07/11/2026 20:00;08/11/2026 02:00;360;Vigente;;;;;;", f[1])
        val corregido = f.single { it.startsWith("Paco;08/11/2026") }
        assertEquals(
            "Paco;08/11/2026;08/11/2026 12:30;08/11/2026 16:00;210;Vigente;08/11/2026 12:00;08/11/2026 16:00;" +
                "Fichó a otra hora;;Encargado;08/11/2026 20:00",
            corregido,
        )
        val anulado = f.single { it.startsWith("Íñigo") }
        assertEquals(
            "Íñigo;08/11/2026;08/11/2026 10:00;08/11/2026 11:00;0;Anulado;08/11/2026 10:00;08/11/2026 11:00;" +
                "Fichaje por error;;Encargado;08/11/2026 20:00",
            anulado,
        )
    }

    @Test
    fun `las tildes quedan intactas y las comillas y el punto y coma van escapados`() = runTest {
        preparar()
        e.tramos.insertar(tramo("t1", "emp-inigo", dia8, "2026-11-08T12:00", "2026-11-08T16:00"))
        e.corregirTramo("t1", ts("2026-11-08T12:00"), ts("2026-11-08T17:00"), MotivoCorreccion.OTRO, "Dijo \"me quedo\"; salió tarde")
        val vigentes = e.tramos.vigentes(null, dia8, dia8)
        val historial = vigentes.associate { it.id to e.tramos.historial(it.id) }
        val bytes = e.exportarFichajes.csv(vigentes, historial, ::nombre, dia8)
        val fila = filas(bytes)[1]
        assertTrue(fila, fila.startsWith("Íñigo;"))
        assertTrue(fila, fila.contains(";Otro;\"Dijo \"\"me quedo\"\"; salió tarde\";Encargado;"))
        // UTF-8 de verdad: «Í» son dos bytes.
        assertTrue(texto(bytes).contains("Íñigo"))
    }

    @Test
    fun `un tramo abierto de una jornada pasada sale Sin salida y el de hoy En curso`() = runTest {
        preparar()
        e.tramos.insertar(tramo("t1", "emp-paco", dia7, "2026-11-07T20:00", null))
        e.tramos.insertar(tramo("t2", "emp-inigo", dia8, "2026-11-08T18:00", null))
        val f = filas(e.exportarFichajes.csv(e.tramos.vigentes(null, dia7, dia8), emptyMap(), ::nombre, dia8))
        assertEquals("Paco;07/11/2026;07/11/2026 20:00;Sin salida;;Vigente;;;;;;", f.single { it.startsWith("Paco") })
        assertEquals("Íñigo;08/11/2026;08/11/2026 18:00;En curso;;Vigente;;;;;;", f.single { it.startsWith("Íñigo") })
    }

    @Test
    fun `el nombre del fichero es el mes si es un mes entero y el rango si no`() {
        assertEquals("fichajes_2026-11.csv", nombreCsv(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)))
        assertEquals("fichajes_2026-02.csv", nombreCsv(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28)))
        assertEquals("fichajes_2026-11-01_2026-11-15.csv", nombreCsv(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 15)))
        assertEquals("fichajes_2026-10-05_2026-11-04.csv", nombreCsv(LocalDate.of(2026, 10, 5), LocalDate.of(2026, 11, 4)))
        assertEquals("fichajes_2026-11-08_2026-11-08.csv", nombreCsv(dia8, dia8))
    }

    // --- Guardar el CSV ---

    @Test
    fun `guardar el CSV lo deja en Descargas y en el Registro con el formato y el rango`() = runTest {
        preparar()
        e.tramos.insertar(tramo("t1", "emp-paco", dia8, "2026-11-08T12:00", "2026-11-08T16:00"))
        e.tramos.insertar(tramo("t2", "emp-inigo", dia8, "2026-11-08T12:00", "2026-11-08T16:00"))
        e.descargas.renombrar = { it.replace(".csv", " (1).csv") }

        val final = e.exportarFichajes.guardarCsv("emp-paco", noviembre.first, noviembre.second)

        assertEquals("fichajes_2026-11 (1).csv", final)
        val f = e.descargas.ficheros.single()
        assertEquals("text/csv", f.mime)
        assertEquals(2, filas(f.contenido).size)
        assertTrue(filas(f.contenido)[1].startsWith("Paco;"))
        val ev = e.auditoria.eventos.single { it.tipo == TipoEvento.FICHAJES_EXPORTADOS }
        assertEquals(TipoEntidad.TRAMO, ev.tipoEntidad)
        assertEquals("CSV", ev.datos["formato"])
        assertEquals("2026-11-01", ev.datos["desde"])
        assertEquals("2026-11-30", ev.datos["hasta"])
        assertEquals("emp-paco", ev.datos["empleadoId"])
        assertEquals("Paco", ev.datos["nombre"])
        assertEquals("fichajes_2026-11 (1).csv", ev.datos["fichero"])
        assertEquals(e.actor.empleadoId, ev.empleadoId)
    }

    @Test
    fun `si no se puede guardar no queda en el Registro`() = runTest {
        preparar()
        e.descargas.fallo = ErrorCuenta.TransicionInvalida(NECESITA_ANDROID_10)
        val error = runCatching { e.exportarFichajes.guardarCsv(null, noviembre.first, noviembre.second) }.exceptionOrNull()
        assertEquals("Exportar CSV necesita Android 10 o superior", error?.message)
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.FICHAJES_EXPORTADOS })
    }

    @Test
    fun `el fichero se escribe fuera de la transacción y el evento después de guardarlo`() = runTest {
        preparar()
        var dentro: Boolean? = null
        var eventosAlGuardar: Int? = null
        e.descargas.alGuardar = {
            dentro = e.tx.estaDentro()
            eventosAlGuardar = e.auditoria.eventos.count { it.tipo == TipoEvento.FICHAJES_EXPORTADOS }
        }
        e.exportarFichajes.guardarCsv(null, noviembre.first, noviembre.second)
        assertEquals(false, dentro)
        assertEquals(0, eventosAlGuardar)
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.FICHAJES_EXPORTADOS })
    }

    @Test
    fun `si la sesión se cierra mientras se guarda, el Registro sigue diciendo quién los exportó`() = runTest {
        preparar()
        val encargado = e.sesion.actor().empleadoId
        e.descargas.alGuardar = { e.sesion.cerrar() }
        e.exportarFichajes.guardarCsv(null, noviembre.first, noviembre.second)
        assertEquals(encargado, e.auditoria.eventos.single { it.tipo == TipoEvento.FICHAJES_EXPORTADOS }.empleadoId)
    }

    @Test
    fun `un fallo de escritura que no es de la app sale como error con su motivo y no deja evento`() = runTest {
        preparar()
        e.descargas.fallo = java.io.IOException("Disco lleno")
        val error = runCatching { e.exportarFichajes.guardarCsv(null, noviembre.first, noviembre.second) }.exceptionOrNull()
        assertTrue(error is ErrorCuenta.TransicionInvalida)
        assertEquals("No se pudo guardar el CSV: Disco lleno", error?.message)
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.FICHAJES_EXPORTADOS })
    }

    @Test
    fun `un tramo corregido dos veces exporta la original de la primera versión y los datos de la última`() = runTest {
        preparar()
        e.tramos.insertar(tramo("t1", "emp-paco", dia8, "2026-11-08T12:00", "2026-11-08T16:00"))
        val segunda = e.corregirTramo("t1", ts("2026-11-08T12:30"), ts("2026-11-08T16:00"), MotivoCorreccion.OTRA_HORA, null)
        e.reloj.ts += 60_000
        e.corregirTramo(segunda, ts("2026-11-08T13:00"), ts("2026-11-08T17:00"), MotivoCorreccion.OTRO, "Otra vez")

        e.exportarFichajes.guardarCsv(null, dia8, dia8)

        val f = filas(e.descargas.ficheros.single().contenido)
        assertEquals(2, f.size)
        val c = f[1].split(";")
        assertEquals("08/11/2026 13:00", c[2])
        assertEquals("08/11/2026 17:00", c[3])
        assertEquals("08/11/2026 12:00", c[6])
        assertEquals("08/11/2026 16:00", c[7])
        assertEquals("Otra vez", c[9])
    }

    // --- Imprimir ---

    @Test
    fun `imprimir deja un trabajo de caja con el empleado y el rango, y su evento`() = runTest {
        preparar()
        e.configurarCaja()
        e.exportarFichajes.imprimir("emp-paco", noviembre.first, noviembre.second)
        e.exportarFichajes.imprimir(null, dia8, dia8)

        val trabajos = e.trabajos.flujo.value
        assertEquals(listOf(TipoTrabajo.FICHAJES, TipoTrabajo.FICHAJES), trabajos.map { it.tipo })
        assertEquals(listOf("emp-paco|2026-11-01|2026-11-30", "*|2026-11-08|2026-11-08"), trabajos.map { it.origenId })
        assertTrue(trabajos.all { it.puestoId == null })
        val eventos = e.auditoria.eventos.filter { it.tipo == TipoEvento.FICHAJES_EXPORTADOS }
        assertEquals(listOf("Papel", "Papel"), eventos.map { it.datos["formato"] })
        assertEquals(listOf("2026-11-01", "2026-11-08"), eventos.map { it.datos["desde"] })
        assertEquals(listOf("2026-11-30", "2026-11-08"), eventos.map { it.datos["hasta"] })
        assertEquals(listOf("emp-paco", "*"), eventos.map { it.datos["empleadoId"] })
    }

    @Test
    fun `sin impresora de caja da el error de siempre y no deja nada`() = runTest {
        preparar()
        val error = runCatching { e.exportarFichajes.imprimir(null, noviembre.first, noviembre.second) }.exceptionOrNull()
        assertTrue(error is ErrorCuenta.TransicionInvalida)
        assertEquals(SIN_IMPRESORA_CAJA, error?.message)
        assertTrue(e.trabajos.flujo.value.isEmpty())
        assertTrue(e.auditoria.eventos.none { it.tipo == TipoEvento.FICHAJES_EXPORTADOS })
    }

    @Test
    fun `solo el encargado exporta`() = runTest {
        preparar()
        e.configurarCaja()
        e.sesion.cerrar()
        assertTrue(runCatching { e.exportarFichajes.imprimir(null, dia8, dia8) }.exceptionOrNull() is ErrorCuenta.SinPermiso)
        assertTrue(runCatching { e.exportarFichajes.guardarCsv(null, dia8, dia8) }.exceptionOrNull() is ErrorCuenta.SinPermiso)
        assertTrue(e.trabajos.flujo.value.isEmpty())
        assertTrue(e.descargas.ficheros.isEmpty())
    }

    private companion object {
        val SESION_ENCARGADO = es.laterraza.tpv.application.gestion.SesionEncargado.ENCARGADO_ID
    }
}
