package es.laterraza.tpv.application.impresion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.TipoEntidad
import es.laterraza.tpv.application.TipoEvento
import es.laterraza.tpv.application.comoEncargado
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.cuenta.ErrorCuenta
import es.laterraza.tpv.domain.impresion.AVISO_DEMO
import es.laterraza.tpv.domain.impresion.Bloque
import es.laterraza.tpv.domain.impresion.BorradorImpresora
import es.laterraza.tpv.domain.impresion.EstadoImpresora
import es.laterraza.tpv.domain.impresion.ResultadoEnvio
import es.laterraza.tpv.domain.impresion.ResultadoPrueba
import es.laterraza.tpv.domain.impresion.fila
import es.laterraza.tpv.esperaError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ImpresorasCasosTest {

    private val e = Escenario()
    private val consultar by lazy { ConsultarImpresoras(e.impresoras, e.ajustes) }
    private val guardar by lazy { GuardarImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val baja by lazy { BajaImpresora(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val recuperar by lazy { RecuperarImpresora(e.tx, e.impresoras, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val elegirCaja by lazy { ElegirImpresoraCaja(e.tx, e.impresoras, e.ajustes, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val elegirPuesto by lazy { ElegirImpresorasPuesto(e.tx, e.gestionCarta, e.impresoras, e.sesion, e.auditoria, e.reloj, e.ids) }
    private val probar by lazy { ImprimirPrueba(e.impresoras, e.impresion, e.codificador, e.reloj, e.zona, e.sesion, e.ajustes) }

    private val barra = BorradorImpresora("Barra", "192.168.1.50", "9100", 48, tieneCajon = true)
    private val cocina = BorradorImpresora("Cocina", "192.168.1.51", "9100", 40)

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `sin el PIN no se toca nada`() = runTest {
        val id = guardar(null, barra)
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { guardar(null, cocina) }
        esperaError<ErrorCuenta.SinPermiso> { baja(id) }
        esperaError<ErrorCuenta.SinPermiso> { recuperar(id) }
        esperaError<ErrorCuenta.SinPermiso> { elegirCaja(id) }
        esperaError<ErrorCuenta.SinPermiso> { probar(id) }
        assertEquals(1, e.impresoras.flujo.value.size)
    }

    @Test
    fun `la primera impresora queda como la de caja`() = runTest {
        val id = guardar(null, barra)
        assertEquals(id, e.ajustes.valor(Ajuste.IMPRESORA_CAJA))
        val g = consultar().first()
        assertEquals("Barra", g.caja?.nombre)
        assertEquals(listOf("192.168.1.50:9100 · 48 col · con cajón"), g.impresoras.map { it.resumen() })

        val alta = e.auditoria.eventos.single { it.tipo == TipoEvento.IMPRESORA_CREADA }
        assertEquals(TipoEntidad.IMPRESORA, alta.tipoEntidad)
        assertEquals(id, alta.entidadId)
        assertEquals(mapOf("nombre" to "Barra", "despues" to "192.168.1.50:9100 · 48 col · con cajón"), alta.datos)
        val caja = e.auditoria.eventos.single { it.tipo == TipoEvento.AJUSTE_CAMBIADO }
        assertEquals(Ajuste.IMPRESORA_CAJA, caja.entidadId)
        assertEquals(mapOf("despues" to "Barra", "despuesId" to id), caja.datos)
    }

    @Test
    fun `la segunda no cambia la de caja`() = runTest {
        val id = guardar(null, barra)
        guardar(null, cocina)
        assertEquals(id, e.ajustes.valor(Ajuste.IMPRESORA_CAJA))
        assertEquals(1, e.auditoria.eventos.count { it.tipo == TipoEvento.AJUSTE_CAMBIADO })
    }

    @Test
    fun `un borrador mal escrito no se guarda`() = runTest {
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(null, barra.copy(host = "192.168.1")) }
        assertEquals(listOf("host"), err.errores.map { it.campo })
        assertTrue(e.impresoras.flujo.value.isEmpty())
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `no se repite IP y puerto entre activas, pero sí con una de baja`() = runTest {
        guardar(null, barra)
        val err = esperaError<ErrorCuenta.DatosNoValidos> { guardar(null, cocina.copy(host = "192.168.1.50")) }
        assertEquals("Ya hay otra impresora activa en esa IP y puerto", err.errores.single().texto)
        val idCocina = guardar(null, cocina)
        elegirCaja(idCocina)
        baja(e.impresoras.flujo.value.first { it.nombre == "Barra" }.id)
        guardar(null, BorradorImpresora("Barra nueva", "192.168.1.50", "9100", 48))
        assertEquals(3, e.impresoras.flujo.value.size)
    }

    @Test
    fun `editar guarda los cambios con antes y después`() = runTest {
        val id = guardar(null, barra)
        e.auditoria.eventos.clear()
        assertEquals(id, guardar(id, barra.copy(nombre = "Barra 2", puerto = "9101")))
        assertEquals("Barra 2", e.impresoras.impresora(id)?.nombre)
        assertEquals(9101, e.impresoras.impresora(id)?.puerto)
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.IMPRESORA_CAMBIADA, ev.tipo)
        assertEquals(
            mapOf(
                "nombre" to "Barra 2",
                "antes" to "Barra · 192.168.1.50:9100 · 48 col · con cajón",
                "despues" to "Barra 2 · 192.168.1.50:9101 · 48 col · con cajón",
            ),
            ev.datos,
        )
    }

    @Test
    fun `editar sin cambios no registra nada y editar una que no existe falla`() = runTest {
        val id = guardar(null, barra)
        e.auditoria.eventos.clear()
        guardar(id, barra.copy(nombre = " Barra "))
        assertTrue(e.auditoria.eventos.isEmpty())
        esperaError<ErrorCuenta.NoEncontrado> { guardar("no-existe", barra) }
    }

    @Test
    fun `editar la propia no choca consigo misma`() = runTest {
        val id = guardar(null, barra)
        guardar(id, barra.copy(columnas = 42))
        assertEquals(42, e.impresoras.impresora(id)?.columnas)
    }

    @Test
    fun `la de caja no se da de baja hasta elegir otra`() = runTest {
        val idBarra = guardar(null, barra)
        val idCocina = guardar(null, cocina)
        val err = esperaError<ErrorCuenta.TransicionInvalida> { baja(idBarra) }
        assertEquals("Elige antes otra impresora de caja", err.message)
        assertTrue(e.impresoras.impresora(idBarra)!!.activa)

        elegirCaja(idCocina)
        baja(idBarra)
        assertFalse(e.impresoras.impresora(idBarra)!!.activa)
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.IMPRESORA_BAJA, ev.tipo)
        assertEquals(mapOf("nombre" to "Barra"), ev.datos)

        e.auditoria.eventos.clear()
        baja(idBarra)
        assertTrue(e.auditoria.eventos.isEmpty())
        esperaError<ErrorCuenta.NoEncontrado> { baja("no-existe") }
    }

    @Test
    fun `elegir la de caja guarda el ajuste con antes y después`() = runTest {
        val idBarra = guardar(null, barra)
        val idCocina = guardar(null, cocina)
        e.auditoria.eventos.clear()
        elegirCaja(idCocina)
        assertEquals(idCocina, e.ajustes.valor(Ajuste.IMPRESORA_CAJA))
        val ev = e.auditoria.eventos.single()
        assertEquals(TipoEvento.AJUSTE_CAMBIADO, ev.tipo)
        assertEquals(Ajuste.IMPRESORA_CAJA, ev.entidadId)
        assertEquals(mapOf("antes" to "Barra", "antesId" to idBarra, "despues" to "Cocina", "despuesId" to idCocina), ev.datos)

        e.auditoria.eventos.clear()
        elegirCaja(idCocina)
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `una de baja no puede ser la de caja`() = runTest {
        guardar(null, barra)
        val idCocina = guardar(null, cocina)
        baja(idCocina)
        val err = esperaError<ErrorCuenta.TransicionInvalida> { elegirCaja(idCocina) }
        assertEquals("Esa impresora está dada de baja", err.message)
        esperaError<ErrorCuenta.NoEncontrado> { elegirCaja("no-existe") }
    }

    @Test
    fun `recuperar la vuelve a activar si su IP está libre`() = runTest {
        guardar(null, barra)
        val idCocina = guardar(null, cocina)
        baja(idCocina)
        recuperar(idCocina)
        assertTrue(e.impresoras.impresora(idCocina)!!.activa)
        assertEquals(TipoEvento.IMPRESORA_RECUPERADA, e.auditoria.eventos.last().tipo)
        assertEquals(mapOf("nombre" to "Cocina"), e.auditoria.eventos.last().datos)

        e.auditoria.eventos.clear()
        recuperar(idCocina)
        assertTrue(e.auditoria.eventos.isEmpty())
    }

    @Test
    fun `no se recupera si otra activa ocupa su IP y puerto`() = runTest {
        guardar(null, barra)
        val idCocina = guardar(null, cocina)
        baja(idCocina)
        guardar(null, BorradorImpresora("Otra", "192.168.1.51", "9100", 48))
        val err = esperaError<ErrorCuenta.TransicionInvalida> { recuperar(idCocina) }
        assertEquals("Ya hay otra impresora activa en 192.168.1.51:9100", err.message)
        assertFalse(e.impresoras.impresora(idCocina)!!.activa)
    }

    @Test
    fun `en la demostración la hoja de prueba también lo dice`() = runTest {
        val id = guardar(null, barra.copy(columnas = 42))
        e.ajustes.guardar(Ajuste.DEMO, "1")
        e.comoEncargado { probar(id) }
        val textos = e.codificador.ultimo!!.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }
        assertEquals(AVISO_DEMO, textos.first())
        assertEquals(AVISO_DEMO, textos.last())
    }

    @Test
    fun `la prueba consulta el estado, maqueta con los puestos y envía`() = runTest {
        val id = guardar(null, barra.copy(columnas = 42))
        e.impresoras.puestos[id] = listOf("Barra", "Cocina")
        val r = probar(id)
        assertEquals(ResultadoPrueba(EstadoImpresora.LISTA, ResultadoEnvio.OK), r)
        assertTrue(r.bien)
        assertEquals(1, e.impresion.consultas)
        assertEquals(id, e.impresion.envios.single().first)
        assertEquals(listOf<Byte>(1, 2, 3), e.impresion.envios.single().second.toList())
        assertEquals(42, e.codificador.columnas)
        val textos = e.codificador.ultimo!!.bloques.filterIsInstance<Bloque.Texto>().map { it.texto }
        assertTrue(textos.containsAll(listOf("  Barra", "  Cocina", fila("Estado", "Lista", 42))))
    }

    @Test
    fun `sin papel, con la tapa abierta o con error no se envía`() = runTest {
        val id = guardar(null, barra)
        e.impresion.estado = EstadoImpresora.SIN_PAPEL
        assertEquals(ResultadoPrueba(EstadoImpresora.SIN_PAPEL, ResultadoEnvio.SIN_PAPEL), probar(id))
        e.impresion.estado = EstadoImpresora.TAPA_ABIERTA
        assertEquals(ResultadoPrueba(EstadoImpresora.TAPA_ABIERTA, ResultadoEnvio.TAPA_ABIERTA), probar(id))
        e.impresion.estado = EstadoImpresora.CON_ERROR
        assertEquals(ResultadoPrueba(EstadoImpresora.CON_ERROR, ResultadoEnvio.CON_ERROR), probar(id))
        assertTrue(e.impresion.envios.isEmpty())
        assertNull(e.codificador.ultimo)
    }

    @Test
    fun `sin respuesta al estado se envía igual y se devuelve lo que pase`() = runTest {
        val id = guardar(null, barra)
        e.impresion.estado = EstadoImpresora.SIN_RESPUESTA
        e.impresion.resultado = ResultadoEnvio.NO_CONECTA
        val r = probar(id)
        assertEquals(ResultadoPrueba(EstadoImpresora.SIN_RESPUESTA, ResultadoEnvio.NO_CONECTA), r)
        assertFalse(r.bien)
        assertEquals(1, e.impresion.envios.size)
        esperaError<ErrorCuenta.NoEncontrado> { probar("no-existe") }
    }

    private suspend fun puesto(id: String) = e.gestionCarta.carta().puestos.single { it.id == id }

    @Test
    fun `elegir la principal y el respaldo de un puesto`() = runTest {
        val idBarra = guardar(null, barra)
        val idCocina = guardar(null, cocina)
        elegirPuesto(Ejemplos.COCINA.id, idCocina, idBarra)
        val p = puesto(Ejemplos.COCINA.id)
        assertEquals(idCocina, p.impresoraId)
        assertEquals(idBarra, p.respaldoId)
        val ev = e.auditoria.eventos.last()
        assertEquals(TipoEvento.PUESTO_CAMBIADO, ev.tipo)
        assertEquals(TipoEntidad.PUESTO, ev.tipoEntidad)
        assertEquals(Ejemplos.COCINA.id, ev.entidadId)
        assertEquals("Cocina", ev.datos["puesto"])
        assertEquals("Principal: ninguna · Respaldo: ninguna", ev.datos["antes"])
        assertEquals("Principal: Cocina · Respaldo: Barra", ev.datos["despues"])
        assertEquals("", ev.datos["principalAntesId"])
        assertEquals("", ev.datos["respaldoAntesId"])
        assertEquals(idCocina, ev.datos["principalId"])
        assertEquals(idBarra, ev.datos["respaldoId"])
    }

    @Test
    fun `volver a la de caja y no tocar nada si no cambia`() = runTest {
        val idCocina = guardar(null, cocina)
        elegirPuesto(Ejemplos.COCINA.id, idCocina, null)
        val eventos = e.auditoria.eventos.size
        elegirPuesto(Ejemplos.COCINA.id, idCocina, null)
        assertEquals(eventos, e.auditoria.eventos.size)
        elegirPuesto(Ejemplos.COCINA.id, null, null)
        assertNull(puesto(Ejemplos.COCINA.id).impresoraId)
        // Quitada se distingue de no tocada: las cuatro claves van siempre.
        val ev = e.auditoria.eventos.last()
        assertEquals(idCocina, ev.datos["principalAntesId"])
        assertEquals("", ev.datos["respaldoAntesId"])
        assertEquals("", ev.datos["principalId"])
        assertEquals("", ev.datos["respaldoId"])
    }

    @Test
    fun `no vale una de baja, la misma dos veces ni un puesto que no existe`() = runTest {
        guardar(null, barra)
        val idCocina = guardar(null, cocina)
        val misma = esperaError<ErrorCuenta.TransicionInvalida> { elegirPuesto(Ejemplos.COCINA.id, idCocina, idCocina) }
        assertEquals("La principal y el respaldo no pueden ser la misma impresora", misma.message)
        baja(idCocina)
        esperaError<ErrorCuenta.TransicionInvalida> { elegirPuesto(Ejemplos.COCINA.id, idCocina, null) }
        esperaError<ErrorCuenta.NoEncontrado> { elegirPuesto(Ejemplos.COCINA.id, "imp-x", null) }
        esperaError<ErrorCuenta.NoEncontrado> { elegirPuesto("puesto-x", null, null) }
        assertNull(puesto(Ejemplos.COCINA.id).impresoraId)
    }

    @Test
    fun `con la principal de baja se puede cambiar solo el respaldo`() = runTest {
        val idBarra = guardar(null, barra)
        val idCocina = guardar(null, cocina)
        val idTerraza = guardar(null, BorradorImpresora("Terraza", "192.168.1.52", "9100", 40))
        elegirPuesto(Ejemplos.COCINA.id, idCocina, idBarra)
        baja(idCocina)
        val eventos = e.auditoria.eventos.size
        elegirPuesto(Ejemplos.COCINA.id, idCocina, idTerraza)
        val p = puesto(Ejemplos.COCINA.id)
        assertEquals(idCocina, p.impresoraId)
        assertEquals(idTerraza, p.respaldoId)
        assertEquals(eventos + 1, e.auditoria.eventos.size)
        assertEquals(TipoEvento.PUESTO_CAMBIADO, e.auditoria.eventos.last().tipo)
    }

    @Test
    fun `con las dos de baja se puede poner la principal a una activa`() = runTest {
        val idBarra = guardar(null, barra)
        val idCocina = guardar(null, cocina)
        val idTerraza = guardar(null, BorradorImpresora("Terraza", "192.168.1.52", "9100", 40))
        elegirPuesto(Ejemplos.COCINA.id, idCocina, idTerraza)
        baja(idCocina)
        baja(idTerraza)
        elegirPuesto(Ejemplos.COCINA.id, idBarra, idTerraza)
        val p = puesto(Ejemplos.COCINA.id)
        assertEquals(idBarra, p.impresoraId)
        assertEquals(idTerraza, p.respaldoId)
    }

    @Test
    fun `elegir como nueva una de baja sigue rechazado`() = runTest {
        guardar(null, barra)
        val idCocina = guardar(null, cocina)
        val idTerraza = guardar(null, BorradorImpresora("Terraza", "192.168.1.52", "9100", 40))
        elegirPuesto(Ejemplos.COCINA.id, idCocina, null)
        baja(idTerraza)
        esperaError<ErrorCuenta.TransicionInvalida> { elegirPuesto(Ejemplos.COCINA.id, idCocina, idTerraza) }
        assertNull(puesto(Ejemplos.COCINA.id).respaldoId)
    }

    @Test
    fun `sin el PIN no se eligen las de un puesto`() = runTest {
        val idCocina = guardar(null, cocina)
        e.sesion.cerrar()
        esperaError<ErrorCuenta.SinPermiso> { elegirPuesto(Ejemplos.COCINA.id, idCocina, null) }
    }
}
