package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.Ejemplos.ACTOR
import es.laterraza.tpv.domain.Ejemplos.CANA
import es.laterraza.tpv.domain.Ejemplos.COCINA
import es.laterraza.tpv.domain.Ejemplos.ENSALADA
import es.laterraza.tpv.domain.Ejemplos.PUESTO_BARRA
import es.laterraza.tpv.domain.Ejemplos.SECRETO
import es.laterraza.tpv.domain.Ejemplos.SEGUNDOS
import es.laterraza.tpv.domain.Ejemplos.T0
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.esperaError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvioTest {

    private val ids = Ejemplos.ids()

    private fun enviar(c: Cuenta, ts: Long = T0 + 1) =
        c.enviar(Ejemplos.PASES, Ejemplos.PUESTOS, ts, ACTOR, ids)

    @Test
    fun `al enviar, cada línea pasa al estado que marca su pase`() {
        val cana = Ejemplos.linea(CANA)
        val secreto = Ejemplos.linea(SECRETO)
        val r = enviar(Ejemplos.mesaI1().anadirLinea(cana).anadirLinea(secreto))
        assertEquals(EstadoLinea.MARCHADA, r.cuenta.linea(cana.id).estado)
        assertEquals(EstadoLinea.EN_ESPERA, r.cuenta.linea(secreto.id).estado)
        assertEquals(T0 + 1, r.cuenta.linea(secreto.id).enviadaTs)
        assertEquals(T0 + 1, r.cuenta.primerEnvioTs)
        assertEquals(setOf(SEGUNDOS.id), r.cuenta.pasesEnEspera())
    }

    @Test
    fun `se crea una comanda por puesto`() {
        val r = enviar(Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA)).anadirLinea(Ejemplos.linea(SECRETO)))
        assertEquals(setOf(PUESTO_BARRA.id, COCINA.id), r.comandas.map { it.puestoId }.toSet())
        assertTrue(r.comandas.all { it.tipo == TipoComanda.COMANDA })
    }

    @Test
    fun `el primer envío no se sobrescribe`() {
        val primera = enviar(Ejemplos.mesaI1().anadirLinea(Ejemplos.linea(CANA)), ts = T0 + 1).cuenta
        val segunda = enviar(primera.anadirLinea(Ejemplos.linea(CANA)), ts = T0 + 50).cuenta
        assertEquals(T0 + 1, segunda.primerEnvioTs)
    }

    @Test
    fun `en barra, la bebida que sirve el barman no genera comanda`() {
        val cana = Ejemplos.linea(CANA)
        val ensalada = Ejemplos.linea(ENSALADA)
        val r = enviar(Ejemplos.barra().anadirLinea(cana).anadirLinea(ensalada))
        assertEquals(EstadoLinea.SERVIDA, r.cuenta.linea(cana.id).estado)
        assertEquals(EstadoLinea.MARCHADA, r.cuenta.linea(ensalada.id).estado)
        assertEquals(listOf(COCINA.id), r.comandas.map { it.puestoId })
    }

    @Test
    fun `sin nada pendiente no se envía`() {
        esperaError<ErrorCuenta.TransicionInvalida> { enviar(Ejemplos.mesaI1()) }
    }

    @Test
    fun `marchar un pase pasa a marchada lo que esperaba y avisa al puesto`() {
        val secreto = Ejemplos.linea(SECRETO)
        val enviada = enviar(Ejemplos.mesaI1().anadirLinea(secreto)).cuenta
        val r = enviada.marcharPase(SEGUNDOS.id, T0 + 2, ACTOR, ids)
        assertEquals(EstadoLinea.MARCHADA, r.cuenta.linea(secreto.id).estado)
        assertEquals(T0 + 2, r.cuenta.linea(secreto.id).marchadaTs)
        assertEquals(TipoComanda.MARCHA, r.comandas.single().tipo)
        assertEquals(COCINA.id, r.comandas.single().puestoId)
        assertEquals(enviada.version + 1, r.cuenta.version)
    }

    @Test
    fun `marchar un pase sin nada en espera falla`() {
        esperaError<ErrorCuenta.TransicionInvalida> {
            Ejemplos.mesaI1().marcharPase(SEGUNDOS.id, T0, ACTOR, ids)
        }
    }

    @Test
    fun `solo se sirve lo que está marchado`() {
        val cana = Ejemplos.linea(CANA)
        val secreto = Ejemplos.linea(SECRETO)
        val enviada = enviar(Ejemplos.mesaI1().anadirLinea(cana).anadirLinea(secreto)).cuenta
        assertEquals(EstadoLinea.SERVIDA, enviada.marcarServida(cana.id).linea(cana.id).estado)
        esperaError<ErrorCuenta.TransicionInvalida> { enviada.marcarServida(secreto.id) }
    }

    @Test
    fun `anular una línea pendiente no avisa a nadie y la conserva`() {
        val cana = Ejemplos.linea(CANA)
        val r = Ejemplos.mesaI1().anadirLinea(cana)
            .anularLinea(cana.id, Ejemplos.ERROR_AL_PEDIR, null, T0 + 3, ACTOR, ids)
        val anulada = r.cuenta.linea(cana.id)
        assertEquals(EstadoLinea.ANULADA, anulada.estado)
        assertEquals(Anulacion(T0 + 3, "vr-error-pedir", null, ACTOR.empleadoId), anulada.anulacion)
        assertTrue(r.comandas.isEmpty())
        assertEquals(Cents.ZERO, r.cuenta.total())
    }

    @Test
    fun `anular una línea marchada manda un NO PREPARAR a su puesto`() {
        val cana = Ejemplos.linea(CANA)
        val enviada = enviar(Ejemplos.mesaI1().anadirLinea(cana)).cuenta
        val r = enviada.anularLinea(cana.id, Ejemplos.ROTURA, null, T0 + 3, ACTOR, ids)
        val aviso = r.comandas.single()
        assertEquals(TipoComanda.ANULACION, aviso.tipo)
        assertEquals(PUESTO_BARRA.id, aviso.puestoId)
        assertEquals(cana.id, aviso.lineas.single().lineaId)
    }

    @Test
    fun `el motivo Otro exige nota`() {
        val cana = Ejemplos.linea(CANA)
        val c = Ejemplos.mesaI1().anadirLinea(cana)
        esperaError<ErrorCuenta.MotivoObligatorio> { c.anularLinea(cana.id, Ejemplos.OTRO, "  ", T0, ACTOR, ids) }
        val r = c.anularLinea(cana.id, Ejemplos.OTRO, " Se equivocó de mesa ", T0, ACTOR, ids)
        assertEquals("Se equivocó de mesa", r.cuenta.linea(cana.id).anulacion?.nota)
    }

    @Test
    fun `una línea anulada no se vuelve a anular`() {
        val cana = Ejemplos.linea(CANA)
        val c = Ejemplos.mesaI1().anadirLinea(cana)
            .anularLinea(cana.id, Ejemplos.ERROR_AL_PEDIR, null, T0, ACTOR, ids).cuenta
        esperaError<ErrorCuenta.TransicionInvalida> {
            c.anularLinea(cana.id, Ejemplos.ERROR_AL_PEDIR, null, T0, ACTOR, ids)
        }
    }

    @Test
    fun `anular la cuenta anula todas sus líneas vivas con el mismo motivo`() {
        val cana = Ejemplos.linea(CANA)
        val secreto = Ejemplos.linea(SECRETO)
        val enviada = enviar(Ejemplos.barra().anadirLinea(cana).anadirLinea(secreto)).cuenta
        val r = enviada.anular(Ejemplos.CAMBIO_DE_IDEA, null, T0 + 9, ACTOR, ids)
        assertEquals(EstadoCuenta.ANULADA, r.cuenta.estado)
        assertEquals(T0 + 9, r.cuenta.cerradaTs)
        assertTrue(r.cuenta.lineas.all { it.estado == EstadoLinea.ANULADA && it.anulacion?.motivoId == "vr-cambio-idea" })
        assertEquals(null, r.cuenta.nombre)
        // La caña de barra se sirvió sin comanda; solo el secreto, en espera en cocina, recibe el NO PREPARAR.
        assertEquals(listOf(COCINA.id), r.comandas.map { it.puestoId })
        assertTrue(r.comandas.all { it.tipo == TipoComanda.ANULACION })
    }

    @Test
    fun `la comanda agrupa mismo producto, formato y nota`() {
        val comanda = ComandaPuesto(
            id = "c", cuentaId = "cuenta", puestoId = COCINA.id, tipo = TipoComanda.COMANDA,
            ts = T0, empleadoId = "e",
            lineas = listOf(
                LineaComanda("l1", "fmt-secreto-plato", "Secreto ibérico", "Plato", 1, null),
                LineaComanda("l2", "fmt-secreto-plato", "Secreto ibérico", "Plato", 2, null),
                LineaComanda("l3", "fmt-secreto-plato", "Secreto ibérico", "Plato", 1, "Poco hecho"),
                LineaComanda("l4", "fmt-secreto-racion", "Secreto ibérico", "Ración", 1, null),
            ),
        )
        assertEquals(
            listOf(
                FilaComanda("Secreto ibérico", "Plato", 3, null),
                FilaComanda("Secreto ibérico", "Plato", 1, "Poco hecho"),
                FilaComanda("Secreto ibérico", "Ración", 1, null),
            ),
            comanda.agrupada(),
        )
    }

    @Test
    fun `si se gastó depende del motivo y del estado de la línea`() {
        assertTrue(Ejemplos.ROTURA.seGasto(EstadoLinea.PENDIENTE))
        assertFalse(Ejemplos.ERROR_AL_PEDIR.seGasto(EstadoLinea.SERVIDA))
        assertFalse(Ejemplos.CAMBIO_DE_IDEA.seGasto(EstadoLinea.EN_ESPERA))
        assertTrue(Ejemplos.CAMBIO_DE_IDEA.seGasto(EstadoLinea.MARCHADA))
    }
}
