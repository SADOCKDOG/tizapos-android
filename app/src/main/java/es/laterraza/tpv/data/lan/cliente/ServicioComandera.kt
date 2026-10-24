package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.YoDto
import es.laterraza.tpv.domain.lan.DatosQr

/** Lo que la comandera pide al Core. El ViewModel solo conoce esto. */
interface ServicioComandera {
    fun emparejada(): Boolean
    suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String): String

    /** «pendiente», «aceptado», «rechazado» o «caducado». Al aceptarse, guarda el emparejamiento. */
    suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String
    suspend fun empleados(): EmpleadosDto
    suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto
    suspend fun cerrarSesion(sesion: SesionDto)
    suspend fun comprobar(sesion: SesionDto): YoDto

    /** Revocado: se borra el emparejamiento y hay que volver a escanear. */
    fun olvidar()
}

class ServicioComanderaLan(private val almacen: AlmacenComandera) : ServicioComandera {

    private var cliente: Pair<DatosCore, ClienteLan>? = null

    private fun datos(): DatosCore = almacen.leer() ?: throw ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil no está emparejado con la caja")

    @Synchronized
    private fun clienteDe(d: DatosCore): ClienteLan {
        cliente?.takeIf { it.first == d }?.let { return it.second }
        cliente?.second?.close()
        return ClienteLan(d.host, d.puerto, d.huella).also { cliente = d to it }
    }

    override fun emparejada(): Boolean = almacen.leer() != null

    override suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String): String =
        ClienteLan(qr.host, qr.puerto, qr.huella).use { it.pedirEmparejamiento(qr.codigo, modelo) }

    override suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String {
        val e = ClienteLan(qr.host, qr.puerto, qr.huella).use { it.estadoEmparejamiento(solicitudId, qr.codigo) }
        if (e.estado == "aceptado" && e.token != null && e.dispositivoId != null) {
            almacen.guardar(DatosCore(qr.host, qr.puerto, qr.huella, e.dispositivoId, e.token))
        }
        return e.estado
    }

    override suspend fun empleados(): EmpleadosDto = datos().let { clienteDe(it).empleados(it.token) }

    override suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto = datos().let { clienteDe(it).abrirSesion(it.token, empleadoId, pin) }

    override suspend fun cerrarSesion(sesion: SesionDto) = datos().let { clienteDe(it).cerrarSesion(it.token, sesion.token) }

    override suspend fun comprobar(sesion: SesionDto): YoDto = datos().let { clienteDe(it).yo(it.token, sesion.token) }

    @Synchronized
    override fun olvidar() {
        cliente?.second?.close()
        cliente = null
        almacen.borrar()
    }
}
