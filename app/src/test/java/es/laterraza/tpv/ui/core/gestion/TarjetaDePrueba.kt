package es.laterraza.tpv.ui.core.gestion

import es.laterraza.tpv.application.Escenario
import es.laterraza.tpv.application.tarjeta.AlmacenConfigDatafono
import es.laterraza.tpv.application.tarjeta.AptitudMovil
import es.laterraza.tpv.application.tarjeta.CasosTarjeta
import es.laterraza.tpv.application.tarjeta.ChargeResult
import es.laterraza.tpv.application.tarjeta.ConexionDatafono
import es.laterraza.tpv.application.tarjeta.ConfigDatafono
import es.laterraza.tpv.application.tarjeta.DatosConexion
import es.laterraza.tpv.application.tarjeta.GuardarConfigDatafono
import es.laterraza.tpv.application.tarjeta.ModoPruebasTarjeta
import es.laterraza.tpv.application.tarjeta.ProviderRef
import es.laterraza.tpv.application.tarjeta.PruebaConexion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

class FakeConfigDatafono : AlmacenConfigDatafono {
    val flujo = MutableStateFlow(ConfigDatafono())
    var claveGuardada: String? = null
    override fun observar() = flujo
    override suspend fun guardar(c: ConfigDatafono, clave: String?) {
        flujo.value = c
        clave?.let { claveGuardada = it }
    }
    override suspend fun clave() = claveGuardada
    override suspend fun borrar() {
        flujo.value = ConfigDatafono()
        claveGuardada = null
    }
}

class FakeConexion : ConexionDatafono {
    var huella: String? = "ab".repeat(32)
    var version: PruebaConexion = PruebaConexion.Ok("1.9.4")
    var cobro: ChargeResult = ChargeResult.Approved(ProviderRef("t"), "0042")
    var puerta: CompletableDeferred<Unit>? = null
    val preguntas = mutableListOf<DatosConexion>()
    val huellas = mutableListOf<String>()
    var cobros = 0
    var canceladas = 0
    override fun base(direccion: String) = "https://$direccion:3000"
    override suspend fun huella(direccion: String): String? { huellas += direccion; return huella }
    override suspend fun version(d: DatosConexion): PruebaConexion { preguntas += d; return version }
    override suspend fun modelo(d: DatosConexion): String? = "DX4000"
    override suspend fun cobroDePrueba(d: DatosConexion): ChargeResult { cobros++; puerta?.await(); return cobro }
    override suspend fun cancelarPrueba(d: DatosConexion) { canceladas++ }
    override suspend fun simulado() = DatosConexion("https://127.0.0.1:1", "cd".repeat(32), "clave-simulada")
}

val APTITUD = AptitudMovil(nfc = false, android = "14", androidVale = true, bits64 = true, huellaFirma = "AA:BB:CC")

fun casosTarjeta(e: Escenario, almacen: FakeConfigDatafono = FakeConfigDatafono(), conexion: ConexionDatafono = FakeConexion(), appDePruebas: Boolean = false): CasosTarjeta {
    val pruebas = ModoPruebasTarjeta(e.ajustes, appDePruebas)
    return CasosTarjeta(
        almacen, GuardarConfigDatafono(e.tx, almacen, e.intentos, pruebas, e.sesion, e.auditoria, e.reloj, e.ids), pruebas, conexion,
        { APTITUD }, e.intentos, e.sesion,
    )
}
