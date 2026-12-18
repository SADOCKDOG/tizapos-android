package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Ajuste
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.domain.Ejemplos
import es.laterraza.tpv.domain.carta.AVISO_COSTE
import es.laterraza.tpv.domain.carta.ErrorCampo
import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.ui.core.ReglaMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CartaGestionViewModelTest {

    @get:Rule val main = ReglaMain()
    private val e = Escenario()
    private val vm by lazy { CartaGestionViewModel(casosGestion(e)) }

    @Before
    fun dentro() = e.sesion.abrir()

    @Test
    fun `editar un precio`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(precio = "11") else f }))
        vm.guardar()
        assertNull(vm.estado.value.borrador)
        val guardado = e.gestionCarta.carta().platos.first { it.producto.id == Ejemplos.SECRETO.id }.producto
        assertEquals(Cents(1100), guardado.formatos.first().precio)
    }

    @Test
    fun `los errores salen junto a cada campo y la ficha sigue abierta`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = ""))
        vm.guardar()
        assertEquals(listOf("nombre"), vm.estado.value.errores.map { it.campo })
        assertEquals("", vm.estado.value.borrador!!.nombre)
    }

    @Test
    fun `un formato con el id de otro plato no enseña el UUID, sino un texto genérico`() = runTest {
        val ajeno = e.gestionCarta.carta().platos
            .first { it.producto.id != Ejemplos.SECRETO.id }.producto.formatos.first().id
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(id = ajeno) else f }))
        vm.guardar()
        val error = vm.estado.value.errores.single()
        assertEquals("formato.0", error.campo)
        assertEquals(TEXTO_FORMATO_RECHAZADO, error.texto)
        assertFalse(ajeno in error.texto)
        assertTrue(vm.estado.value.borrador != null)
    }

    @Test
    fun `un plato con todos los formatos de baja avisa de que al guardar se activarán`() = runTest {
        val c = e.gestionCarta.carta()
        e.gestionCarta.flujo.value = c.copy(
            platos = c.platos.map { if (it.producto.id == Ejemplos.SECRETO.id) it.copy(formatosDeBaja = true) else it },
        )
        vm.editar(Ejemplos.SECRETO.id)
        assertTrue(vm.estado.value.reactivaFormatos)
        vm.cerrarFicha()
        assertFalse(vm.estado.value.reactivaFormatos)
        vm.editar(Ejemplos.CANA.id)
        assertFalse(vm.estado.value.reactivaFormatos)
    }

    @Test
    fun `editar un plato que ya no está no abre la ficha`() = runTest {
        vm.editar("no-existe")
        assertNull(vm.estado.value.borrador)
    }

    @Test
    fun `el encargado marca y quita un agotado desde Gestión aunque los camareros no puedan`() = runTest {
        e.ajustes.guardar(Ajuste.CAMAREROS_MARCAN_AGOTADO, "0")
        val plato = Ejemplos.SECRETO

        vm.marcarAgotado(plato.id, plato.nombre)
        assertTrue(plato.id in vm.estado.value.agotados)
        assertEquals("emp-encargado", e.agotados.vigente(plato.id, e.reloj.ts)!!.marcadoPor)

        vm.quitarAgotado(plato.id, plato.nombre)
        assertTrue(plato.id !in vm.estado.value.agotados)
        assertNull(e.agotados.vigente(plato.id, e.reloj.ts))
    }

    @Test
    fun `pedir la baja de un plato abre la confirmación con las franjas`() = runTest {
        vm.pedirBaja(TipoBaja.PLATO, Ejemplos.SECRETO.id)
        val d = vm.estado.value.dialogo as DialogoCarta.ConfirmarBaja
        assertEquals("Secreto ibérico", d.nombre)
        assertTrue(d.detalle!!.startsWith("Se ofrece ahora en "))
    }

    @Test
    fun `confirmar la baja bloqueada abre No se puede`() = runTest {
        val c = e.abrirMesa(Ejemplos.I1.id, 2)
        e.anadir(c.id, c.version, Ejemplos.SECRETO.id, Ejemplos.SECRETO.formatos[0].id)
        vm.pedirBaja(TipoBaja.PLATO, Ejemplos.SECRETO.id)
        vm.confirmarBaja()
        val d = vm.estado.value.dialogo as DialogoCarta.NoSePuede
        assertEquals("No se puede dar de baja «Secreto ibérico»", d.titulo)
        assertEquals(listOf("está en la cuenta abierta de la mesa I1 (1 línea)"), d.vinculos)
    }

    @Test
    fun `la baja confirmada avisa en breve`() = runTest {
        vm.pedirBaja(TipoBaja.PLATO, Ejemplos.SECRETO.id)
        vm.confirmarBaja()
        assertNull(vm.estado.value.dialogo)
        assertEquals("Producto «Secreto ibérico» dado de baja", vm.mensaje.value)
    }

    @Test
    fun `cerrar la ficha sin cambios no pregunta y con cambios pide descartar`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        vm.pedirCerrarFicha()
        assertNull(vm.estado.value.borrador)
        vm.editar(Ejemplos.SECRETO.id)
        vm.cambiarBorrador(vm.estado.value.borrador!!.copy(nombre = "Secreto ibérico asado"))
        vm.pedirCerrarFicha()
        assertEquals(DialogoCarta.Descartar("Secreto ibérico"), vm.estado.value.dialogo)
        vm.descartar()
        assertNull(vm.estado.value.borrador)
        assertNull(vm.estado.value.dialogo)
    }

    @Test
    fun `renombrar un maestro en uso pide confirmación`() = runTest {
        vm.editarNombre(TipoBaja.FORMATO, "fn-plato")
        vm.cambiarNombre("Ración grande")
        vm.guardarNombre()
        assertEquals(DialogoCarta.ConfirmarRenombre("fn-plato", "Plato", "Ración grande", 1), vm.estado.value.dialogo)
        vm.confirmarRenombre()
        assertEquals("Ración grande", vm.estado.value.carta!!.nombresFormato.first { it.id == "fn-plato" }.nombre)
        assertEquals("Formato «Ración grande» guardado", vm.mensaje.value)
    }

    @Test
    fun `renombrar un maestro en uso a un nombre repetido deja el error en el campo sin preguntar`() = runTest {
        vm.editarNombre(TipoBaja.FORMATO, "fn-plato")
        vm.cambiarNombre("tapa")
        vm.guardarNombre()
        assertNull(vm.estado.value.dialogo)
        assertEquals(listOf(ErrorCampo("nombre", "ya hay un formato con ese nombre")), vm.estado.value.errores)
        assertEquals("tapa", vm.estado.value.edicionNombre!!.texto)
        assertEquals("Plato", vm.estado.value.carta!!.nombresFormato.first { it.id == "fn-plato" }.nombre)
    }

    @Test
    fun `pedir la baja de un maestro en uso abre No se puede sin confirmar`() = runTest {
        vm.pedirBaja(TipoBaja.FORMATO, "fn-plato")
        val d = vm.estado.value.dialogo as DialogoCarta.NoSePuede
        assertEquals("No se puede dar de baja «Plato»", d.titulo)
        assertTrue(d.vinculos.single().startsWith("lo usa"))
    }

    @Test
    fun `pedir la baja de una familia con platos activos abre No se puede sin confirmar`() = runTest {
        val familia = vm.estado.value.carta!!.familias.first { it.familia.id == Ejemplos.SECRETO.familiaId }.familia
        vm.pedirBaja(TipoBaja.FAMILIA, familia.id)
        val d = vm.estado.value.dialogo as DialogoCarta.NoSePuede
        assertEquals("No se puede dar de baja «${familia.nombre}»", d.titulo)
        assertTrue(d.vinculos.single().startsWith("tiene "))
    }

    @Test
    fun `recuperar un maestro cuyo nombre ya usa otro activo abre No se puede`() = runTest {
        vm.pedirBaja(TipoBaja.FORMATO, "fn-tapa")
        vm.confirmarBaja()
        vm.editarNombre(TipoBaja.FORMATO, null)
        vm.cambiarNombre("Tapa")
        vm.guardarNombre()
        vm.recuperarFormato("fn-tapa")
        val d = vm.estado.value.dialogo as DialogoCarta.NoSePuede
        assertEquals("No se puede recuperar «Tapa»", d.titulo)
        assertEquals(listOf("ya hay otro activo con ese nombre"), d.vinculos)
    }

    @Test
    fun `los avisos de éxito concuerdan con el tipo y llevan el nombre`() = runTest {
        vm.editarNombre(TipoBaja.FAMILIA, null)
        vm.cambiarNombre("Bebidas")
        vm.guardarNombre()
        assertEquals("Familia «Bebidas» guardada", vm.mensaje.value)
        val id = vm.estado.value.carta!!.familias.first { it.familia.nombre == "Bebidas" }.familia.id
        vm.pedirBaja(TipoBaja.FAMILIA, id)
        vm.confirmarBaja()
        assertEquals("Familia «Bebidas» dada de baja", vm.mensaje.value)
        vm.recuperarFamilia(id)
        assertEquals("Familia «Bebidas» recuperada", vm.mensaje.value)
        vm.pedirBaja(TipoBaja.FORMATO, "fn-tapa")
        vm.confirmarBaja()
        assertEquals("Formato «Tapa» dado de baja", vm.mensaje.value)
        vm.recuperarFormato("fn-tapa")
        assertEquals("Formato «Tapa» recuperado", vm.mensaje.value)
    }

    @Test
    fun `guardar con coste alto avisa pero guarda`() = runTest {
        vm.editar(Ejemplos.SECRETO.id)
        val b = vm.estado.value.borrador!!
        vm.cambiarBorrador(b.copy(formatos = b.formatos.mapIndexed { i, f -> if (i == 0) f.copy(coste = "99") else f }))
        assertEquals(listOf(ErrorCampo("formato.0.coste", AVISO_COSTE)), vm.estado.value.avisos)
        vm.guardar()
        assertNull(vm.estado.value.borrador)
        assertEquals("Producto «Secreto ibérico» guardado", vm.mensaje.value)
    }

    private fun segundos() = vm.estado.value.carta!!.pases.first { it.id == Ejemplos.SEGUNDOS.id }

    @Test
    fun `el aviso en espera se pone, se queda al renombrar y se quita`() = runTest {
        vm.abrirAviso(Ejemplos.SEGUNDOS.id)
        vm.cambiarAviso("2x")
        assertEquals("", vm.estado.value.edicionAviso!!.texto)
        vm.cambiarAviso("20")
        vm.guardarAviso()
        assertNull(vm.estado.value.edicionAviso)
        assertEquals(20, segundos().avisoMinutos)

        vm.editarNombre(TipoBaja.PASE, Ejemplos.SEGUNDOS.id)
        vm.cambiarNombre("Principales")
        vm.guardarNombre()
        vm.cambiarMarchaPase(Ejemplos.SEGUNDOS.id, true)
        assertEquals(20, segundos().avisoMinutos)

        vm.abrirAviso(Ejemplos.SEGUNDOS.id)
        assertEquals("20", vm.estado.value.edicionAviso!!.texto)
        vm.quitarAviso()
        assertNull(segundos().avisoMinutos)
    }

    @Test
    fun `un aviso fuera de rango deja el error en el campo`() = runTest {
        vm.abrirAviso(Ejemplos.SEGUNDOS.id)
        vm.cambiarAviso("0")
        vm.guardarAviso()
        assertEquals(listOf(ErrorCampo("aviso", "entre 1 y 180 minutos")), vm.estado.value.errores)
        assertTrue(vm.estado.value.edicionAviso != null)
        assertNull(segundos().avisoMinutos)
    }
}
