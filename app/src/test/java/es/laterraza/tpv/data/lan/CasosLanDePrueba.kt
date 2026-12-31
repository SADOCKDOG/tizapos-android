package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.OrderRepository
import es.laterraza.tpv.application.impresion.AvisosImpresion
import es.laterraza.tpv.application.lan.AbrirSesionEmpleado
import es.laterraza.tpv.application.lan.AutenticarDispositivo
import es.laterraza.tpv.application.lan.CerrarSesionEmpleado
import es.laterraza.tpv.application.lan.ConsultarEmparejamiento
import es.laterraza.tpv.application.lan.PedirEmparejamiento
import es.laterraza.tpv.application.lan.ValidarSesion
import es.laterraza.tpv.application.pantalla.CartaActual
import es.laterraza.tpv.application.personal.ConsultarEmpleados
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout

/** Los casos de las rutas de Sala y Cuenta sobre el escenario; el catálogo y las cuentas se pueden cambiar. */
fun comandaDe(e: Escenario, catalogo: CatalogRepository = e.catalogo, cuentas: OrderRepository = e.cuentas) = CasosComanda(
    catalogo, cuentas, e.abrirMesa, e.enviarDesdeComandera, CartaActual(e.catalogo, e.calendario, e.agotados, e.ofertas, e.reloj, e.zona),
    e.abrirBarra, e.marchar, e.precuenta, e.servir, e.anularLinea, e.invitar, e.anularCuenta, e.marcarAgotado, e.quitarAgotado,
    es.laterraza.tpv.application.ticket.TicketsComandera(es.laterraza.tpv.application.ticket.ConsultarTickets(e.ventas, cuentas, catalogo, e.reloj), e.ventas, e.empleados),
)

fun avisosDe(e: Escenario) = AvisosImpresion(e.salud, e.impresoras, e.ajustes, e.catalogo, e.trabajos, e.sinImprimir, e.reloj)

fun eventosDe(e: Escenario, comanda: CasosComanda = comandaDe(e)) = EventosLan(comanda, e.calendario, e.agotados, e.ofertas, avisosDe(e), e.reloj)

/**
 * Espera a que `EventosLan` observe el escenario y tome su foto inicial: lo que cambie
 * antes formaría parte de esa foto y no avisaría.
 */
suspend fun esperarFotos(e: Escenario) {
    withTimeout(5_000) {
        while (e.agotados.todos.subscriptionCount.value == 0 || e.ofertas.todas.subscriptionCount.value == 0 || e.calendario.flujo.subscriptionCount.value == 0) delay(5)
    }
    delay(300)
}

/** Lo que `moduloLan` necesita, cableado con los fakes del escenario. */
fun casosLanDe(e: Escenario, apk: FuenteApk = FuenteApkDePrueba()): CasosLan {
    val comanda = comandaDe(e)
    return CasosLan(
        PedirEmparejamiento(e.emparejamientos, e.ids, e.reloj),
        ConsultarEmparejamiento(e.emparejamientos, e.reloj),
        AutenticarDispositivo(e.dispositivos, e.reloj),
        AbrirSesionEmpleado(e.comprobarPin, e.sesionesLan, e.secretos, e.reloj),
        ValidarSesion(e.sesionesLan, e.empleados, e.jornada, e.reloj),
        CerrarSesionEmpleado(e.sesionesLan),
        ConsultarEmpleados(e.empleados, e.jornada),
        e.empleados,
        comanda,
        eventosDe(e, comanda),
        avisosDe(e),
        e.reloj,
        apk,
    )
}

/** Un APK de mentira sobre un fichero temporal con bytes conocidos. */
class FuenteApkDePrueba(
    tamano: Int = 1024,
    override val versionCode: Int = 2,
    override val versionName: String = "0.2.0",
) : FuenteApk {
    private val fichero: File = File.createTempFile("apk-prueba", ".apk").also {
        it.deleteOnExit()
        it.writeBytes(ByteArray(tamano) { i -> (i * 31 + 7).toByte() })
    }

    override fun archivo(): File = fichero

    override suspend fun sha256(): String =
        MessageDigest.getInstance("SHA-256").digest(fichero.readBytes()).joinToString("") { "%02x".format(it) }
}
