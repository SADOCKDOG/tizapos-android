package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.CatalogRepository
import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import es.laterraza.tpv.application.web.ActivarCartaWeb
import es.laterraza.tpv.application.web.ArmarCartaPublica
import es.laterraza.tpv.application.web.CasosCartaWeb
import es.laterraza.tpv.application.web.DejarDeEnviarCarta
import es.laterraza.tpv.application.web.DireccionesWeb
import es.laterraza.tpv.application.web.EnviarCartaAhora
import es.laterraza.tpv.application.web.FakeAlmacenConfigWeb
import es.laterraza.tpv.application.web.FakeCartero
import es.laterraza.tpv.application.web.PublicadorCarta
import es.laterraza.tpv.application.web.ResumirCartaWeb

fun casosWeb(
    e: Escenario,
    almacen: FakeAlmacenConfigWeb = FakeAlmacenConfigWeb(),
    cartero: FakeCartero = FakeCartero { e.reloj.ts },
    appDePruebas: Boolean = false,
    catalogoDelResumen: CatalogRepository = e.catalogo,
): CasosCartaWeb {
    val pruebas = ModoPruebasTarjeta(e.ajustes, appDePruebas)
    val armar = ArmarCartaPublica(e.catalogo, e.calendario, e.agotados, e.ofertas, e.reloj, e.zona)
    val publicador = PublicadorCarta(armar, almacen, cartero, e.reloj)
    return CasosCartaWeb(
        almacen, ActivarCartaWeb(e.tx, almacen, DireccionesWeb(pruebas) { true }, publicador, e.sesion, e.auditoria, e.reloj, e.ids),
        DejarDeEnviarCarta(e.tx, almacen, e.sesion, e.auditoria, e.reloj, e.ids), EnviarCartaAhora(almacen, publicador, e.sesion),
        ResumirCartaWeb(armar, catalogoDelResumen), publicador, pruebas, e.reloj, e.zona,
    )
}
