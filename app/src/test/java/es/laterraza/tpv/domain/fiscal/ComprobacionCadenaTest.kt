package es.laterraza.tpv.domain.fiscal

import org.junit.Assert.assertEquals
import org.junit.Test

class ComprobacionCadenaTest {

    private fun registro(n: Int, anterior: String, nif: String = "12345678Z") = RegistroAlta(
        nif, "T-%06d".format(n), "25-11-2026", "F2", "0.14", "1.50", anterior, "2026-11-25T03:02:%02d+01:00".format(n),
    )

    private fun encadenados(n: Int, nif: String = "12345678Z"): List<RegistroEncadenado> {
        val lista = mutableListOf<RegistroEncadenado>()
        var anterior = ""
        for (i in 1..n) {
            val r = registro(i, anterior, nif)
            val h = r.huella()
            lista += RegistroEncadenado(r.numSerie, r, h)
            anterior = h
        }
        return lista
    }

    @Test
    fun `una lista vacía es una cadena vacía`() {
        assertEquals(ResultadoCadena.Vacia, comprobarCadena(emptyList(), 5))
    }

    @Test
    fun `tres registros bien encadenados`() {
        assertEquals(ResultadoCadena.Bien(3, 0), comprobarCadena(encadenados(3), 0))
    }

    @Test
    fun `las ventas sin registro se devuelven tal cual`() {
        assertEquals(ResultadoCadena.Bien(3, 7), comprobarCadena(encadenados(3), 7))
        val rota = encadenados(3).toMutableList()
        rota[1] = rota[1].copy(huellaGuardada = "AAAA")
        assertEquals(7, (comprobarCadena(rota, 7) as ResultadoCadena.Rota).ventasSinRegistro)
    }

    @Test
    fun `una huella guardada cambiada rompe la cadena en ese ticket`() {
        val l = encadenados(3).toMutableList()
        l[1] = l[1].copy(huellaGuardada = "0".repeat(64))
        val r = comprobarCadena(l, 0)
        assertEquals(ResultadoCadena.Rota("T-000002", MotivoRotura.HUELLA_NO_CUADRA, 0), r)
    }

    @Test
    fun `un registro que no enlaza con el anterior`() {
        val l = encadenados(3).toMutableList()
        val malo = l[1].registro.copy(huellaAnterior = "1".repeat(64))
        l[1] = RegistroEncadenado(l[1].ticket, malo, malo.huella())
        val r = comprobarCadena(l, 0)
        assertEquals(ResultadoCadena.Rota("T-000002", MotivoRotura.NO_ENLAZA, 0), r)
    }

    @Test
    fun `el primero con huella anterior no vacía no enlaza`() {
        val malo = registro(1, "2".repeat(64))
        val l = listOf(RegistroEncadenado(malo.numSerie, malo, malo.huella()))
        assertEquals(ResultadoCadena.Rota("T-000001", MotivoRotura.NO_ENLAZA, 0), comprobarCadena(l, 0))
    }

    @Test
    fun `un NIF vacío rompe la cadena`() {
        val r = comprobarCadena(encadenados(2, nif = ""), 0)
        assertEquals(ResultadoCadena.Rota("T-000001", MotivoRotura.SIN_NIF, 0), r)
    }

    @Test
    fun `un NIF solo de espacios cuenta como vacío`() {
        val r = comprobarCadena(encadenados(1, nif = "  "), 0)
        assertEquals(ResultadoCadena.Rota("T-000001", MotivoRotura.SIN_NIF, 0), r)
    }
}
