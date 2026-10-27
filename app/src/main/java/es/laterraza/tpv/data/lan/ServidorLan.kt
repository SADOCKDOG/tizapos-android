package es.laterraza.tpv.data.lan

import es.laterraza.tpv.application.lan.DireccionServidor
import es.laterraza.tpv.application.lan.EstadoServidor
import es.laterraza.tpv.application.lan.InfoServidor
import io.ktor.server.application.Application
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** El puerto del servidor de comanderas (spec §6.3). */
const val PUERTO_LAN = 8443

/** El servidor HTTPS del Core en la red local. Solo HTTPS: nada viaja en claro por el Wi-Fi. */
class ServidorLan(private val certificados: CertificadoLan) : InfoServidor {

    private var servidor: EmbeddedServer<*, *>? = null
    private val _estado = MutableStateFlow<EstadoServidor>(EstadoServidor.Parado)
    override val estado: StateFlow<EstadoServidor> = _estado.asStateFlow()

    /** Si no puede (puerto ocupado, certificado roto), lo deja en [estado] y relanza. */
    @Synchronized
    fun arrancar(puerto: Int = PUERTO_LAN, modulo: Application.() -> Unit) {
        check(servidor == null) { "El servidor ya está en marcha" }
        var nuevo: EmbeddedServer<*, *>? = null
        try {
            val cert = certificados.obtener()
            nuevo = embeddedServer(
                Netty,
                environment = applicationEnvironment(),
                configure = {
                    // Ktor pone a cero la contraseña que recibe: se le da una copia para no perder la del certificado.
                    sslConnector(
                        keyStore = cert.almacen,
                        keyAlias = CertificadoCore.ALIAS,
                        keyStorePassword = { cert.clave.clone() },
                        privateKeyPassword = { cert.clave.clone() },
                    ) {
                        host = "0.0.0.0"
                        port = puerto
                    }
                },
                module = modulo,
            )
            servidor = nuevo
            nuevo.start(wait = false)
            _estado.value = EstadoServidor.Escuchando(puerto, cert.huella)
        } catch (e: Throwable) {
            // Puerto ocupado, certificado roto o fallo de TLS: se libera lo creado y se puede volver a intentar.
            nuevo?.let { n -> runCatching { n.stop(gracePeriodMillis = 0, timeoutMillis = 1_000) } }
            servidor = null
            _estado.value = EstadoServidor.Fallo(e.message ?: e.javaClass.simpleName)
            throw e
        }
    }

    @Synchronized
    fun detener() {
        servidor?.stop(gracePeriodMillis = 200, timeoutMillis = 1_000)
        servidor = null
        _estado.value = EstadoServidor.Parado
    }

    override fun direccion(): DireccionServidor? {
        val e = _estado.value as? EstadoServidor.Escuchando ?: return null
        return DireccionServidor(ipv4Local() ?: return null, e.puerto, e.huella)
    }
}
