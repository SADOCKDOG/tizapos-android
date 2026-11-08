package es.laterraza.tpv.domain.personal

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FichajeTest {

    private val dia = LocalDate.of(2026, 11, 8)
    private val min = 60_000L
    private val h = 60 * min
    private val ahora = 1_000 * h

    private fun emp(
        id: String = "emp-paco",
        activo: Boolean = true,
        desde: LocalDate = LocalDate.MIN,
        hasta: LocalDate? = null,
    ) = Empleado(id, "Paco", RolEmpleado.CAMARERO, activo = activo, validoDesde = desde, validoHasta = hasta)

    private fun tramo(
        id: String = "t1",
        entrada: Long,
        salida: Long?,
        jornada: LocalDate = dia,
        estado: EstadoTramo = EstadoTramo.VIGENTE,
        sustituido: Boolean = false,
    ) = Tramo(
        id = id, empleadoId = "emp-paco", jornada = jornada, entrada = entrada, salida = salida,
        origen = OrigenTramo.FICHADO, relojSospechoso = false, sustituyeA = null, sustituido = sustituido,
        estado = estado, motivo = null, nota = null, corregidoPor = null, corregidoTs = null,
    )

    // vigenteEn

    @Test
    fun `un empleado indefinido está vigente cualquier jornada`() {
        assertTrue(emp().vigenteEn(dia))
        assertTrue(emp().vigenteEn(LocalDate.of(2040, 1, 1)))
    }

    @Test
    fun `la jornada del hasta sí está vigente y la siguiente no`() {
        val e = emp(hasta = dia)
        assertTrue(e.vigenteEn(dia))
        assertFalse(e.vigenteEn(dia.plusDays(1)))
    }

    @Test
    fun `antes del desde no está vigente y el día del desde sí`() {
        val e = emp(desde = dia)
        assertFalse(e.vigenteEn(dia.minusDays(1)))
        assertTrue(e.vigenteEn(dia))
    }

    @Test
    fun `un empleado inactivo no está vigente`() {
        assertFalse(emp(activo = false).vigenteEn(dia))
    }

    @Test
    fun `el camarero genérico no está vigente`() {
        assertFalse(emp(id = CAMARERO_GENERICO_ID).vigenteEn(dia))
    }

    @Test
    fun `el encargado puede estar vigente en el dominio`() {
        assertTrue(emp(id = ENCARGADO_ID).vigenteEn(dia))
    }

    // estadoVigencia

    @Test
    fun `estadoVigencia da los cuatro textos`() {
        assertEquals("Indefinido", emp().estadoVigencia(dia))
        assertEquals("Hasta el 08/11", emp(hasta = dia).estadoVigencia(dia))
        assertEquals("Vencido el 01/11", emp(hasta = LocalDate.of(2026, 11, 1)).estadoVigencia(dia))
        assertEquals("Desde el 10/11", emp(desde = LocalDate.of(2026, 11, 10)).estadoVigencia(dia))
    }

    // erroresTramo

    @Test
    fun `un tramo correcto no da errores`() {
        assertEquals(emptyList<ErrorTramo>(), erroresTramo(ahora - 3 * h, ahora - h, ahora, emptyList(), null))
        assertEquals(emptyList<ErrorTramo>(), erroresTramo(ahora - 3 * h, null, ahora, emptyList(), null))
    }

    @Test
    fun `la salida antes de la entrada es un error`() {
        val e = erroresTramo(ahora - h, ahora - 2 * h, ahora, emptyList(), null)
        assertEquals(listOf<ErrorTramo>(ErrorTramo.SalidaAntesDeEntrada), e)
        assertEquals(
            listOf<ErrorTramo>(ErrorTramo.SalidaAntesDeEntrada),
            erroresTramo(ahora - h, ahora - h, ahora, emptyList(), null),
        )
    }

    @Test
    fun `una salida futura es un error`() {
        val e = erroresTramo(ahora - h, ahora + h, ahora, emptyList(), null)
        assertEquals(listOf<ErrorTramo>(ErrorTramo.HoraFutura), e)
    }

    @Test
    fun `una entrada futura es un error`() {
        val e = erroresTramo(ahora + h, null, ahora, emptyList(), null)
        assertEquals(listOf<ErrorTramo>(ErrorTramo.HoraFutura), e)
    }

    @Test
    fun `solapar con un tramo vigente es un error que dice con cuál`() {
        val otros = listOf(tramo("t9", ahora - 5 * h, ahora - 3 * h))
        val e = erroresTramo(ahora - 4 * h, ahora - 2 * h, ahora, otros, null)
        assertEquals(listOf<ErrorTramo>(ErrorTramo.Solape("t9")), e)
    }

    @Test
    fun `tramos que se tocan en un extremo no solapan`() {
        val otros = listOf(tramo("t9", ahora - 5 * h, ahora - 3 * h))
        assertEquals(emptyList<ErrorTramo>(), erroresTramo(ahora - 3 * h, ahora - h, ahora, otros, null))
    }

    @Test
    fun `un tramo abierto ocupa hasta ahora`() {
        val otros = listOf(tramo("t9", ahora - 2 * h, null))
        val e = erroresTramo(ahora - 90 * min, ahora - 30 * min, ahora, otros, null)
        assertEquals(listOf<ErrorTramo>(ErrorTramo.Solape("t9")), e)
        // El nuevo abierto choca con otro vigente que lo cubre.
        val cerrado = listOf(tramo("t8", ahora - 2 * h, ahora - 30 * min))
        assertEquals(listOf<ErrorTramo>(ErrorTramo.Solape("t8")), erroresTramo(ahora - h, null, ahora, cerrado, null))
    }

    @Test
    fun `un tramo anulado o sustituido no solapa`() {
        val otros = listOf(
            tramo("anulado", ahora - 5 * h, ahora - h, estado = EstadoTramo.ANULADO),
            tramo("viejo", ahora - 5 * h, ahora - h, sustituido = true),
        )
        assertEquals(emptyList<ErrorTramo>(), erroresTramo(ahora - 4 * h, ahora - 2 * h, ahora, otros, null))
    }

    @Test
    fun `ignorarId excluye la versión que se corrige`() {
        val otros = listOf(tramo("t1", ahora - 5 * h, ahora - 3 * h))
        assertEquals(emptyList<ErrorTramo>(), erroresTramo(ahora - 5 * h, ahora - 2 * h, ahora, otros, "t1"))
        assertEquals(1, erroresTramo(ahora - 5 * h, ahora - 2 * h, ahora, otros, null).size)
    }

    @Test
    fun `los errores tienen mensaje en español`() {
        assertEquals("La salida tiene que ser posterior a la entrada", ErrorTramo.SalidaAntesDeEntrada.mensaje)
        assertEquals("No puede haber horas futuras", ErrorTramo.HoraFutura.mensaje)
        assertEquals("Se solapa con otro tramo de la misma persona", ErrorTramo.Solape("t9").mensaje)
        assertEquals("Con «Otro» hay que escribir una nota", ErrorTramo.MotivoSinNota.mensaje)
    }

    // minutos

    @Test
    fun `minutos de un tramo cerrado, abierto y anulado`() {
        assertEquals(90L, tramo(entrada = 0, salida = 90 * min).minutos())
        assertEquals(0L, tramo(entrada = 0, salida = null).minutos())
        assertEquals(0L, tramo(entrada = 0, salida = 90 * min, estado = EstadoTramo.ANULADO).minutos())
    }

    @Test
    fun `una salida fichada antes de la entrada (reloj atrasado) no resta minutos`() {
        assertEquals(0L, tramo(entrada = 90 * min, salida = 0).minutos())
    }

    @Test
    fun `abierto solo si no tiene salida y está vigente`() {
        assertTrue(tramo(entrada = 0, salida = null).abierto)
        assertFalse(tramo(entrada = 0, salida = 1).abierto)
        assertFalse(tramo(entrada = 0, salida = null, estado = EstadoTramo.ANULADO).abierto)
    }

    @Test
    fun `minutosPorJornada suma varios tramos por jornada`() {
        val otroDia = dia.plusDays(1)
        val tramos = listOf(
            tramo("a", 0, 60 * min),
            tramo("b", 2 * h, 2 * h + 30 * min),
            tramo("c", 5 * h, null),
            tramo("d", 0, 10 * h, estado = EstadoTramo.ANULADO),
            tramo("e", 0, 10 * h, sustituido = true),
            tramo("f", 0, 45 * min, jornada = otroDia),
        )
        assertEquals(mapOf(dia to 90L, otroDia to 45L), minutosPorJornada(tramos))
    }

    // MotivoCorreccion

    @Test
    fun `los motivos tienen el texto exacto y solo Otro pide nota`() {
        assertEquals(
            listOf("Olvidó fichar", "Fichó a otra hora", "Fichaje por error", "Otro"),
            MotivoCorreccion.entries.map { it.texto },
        )
        assertTrue(MotivoCorreccion.OTRO.pideNota)
        assertFalse(MotivoCorreccion.OLVIDO.pideNota)
        assertFalse(MotivoCorreccion.OTRA_HORA.pideNota)
        assertFalse(MotivoCorreccion.ERROR.pideNota)
    }
}
