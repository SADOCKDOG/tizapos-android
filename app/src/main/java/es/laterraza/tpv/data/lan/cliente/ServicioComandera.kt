package es.laterraza.tpv.data.lan.cliente

import es.laterraza.tpv.data.lan.CuentaDto
import es.laterraza.tpv.data.lan.EmpleadosDto
import es.laterraza.tpv.data.lan.EventoLan
import es.laterraza.tpv.data.lan.LineaBorradorDto
import es.laterraza.tpv.data.lan.SalaDto
import es.laterraza.tpv.data.lan.SesionDto
import es.laterraza.tpv.data.lan.YoDto
import es.laterraza.tpv.domain.lan.DatosQr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/** Lo que la comandera pide al Core. El ViewModel solo conoce esto. */
interface ServicioComandera {
    /** Lee las preferencias y descifra con el Keystore: hace E/S, no llamarla desde el hilo principal. */
    fun emparejada(): Boolean
    suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String): String

    /** La huella del certificado que presenta esa dirección, sin fijar nada (emparejar con código). */
    suspend fun huellaDe(host: String, puerto: Int): String

    /** «pendiente», «aceptado», «rechazado» o «caducado». Al aceptarse, guarda el emparejamiento. */
    suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String
    suspend fun empleados(): EmpleadosDto
    suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto
    suspend fun cerrarSesion(sesion: SesionDto)
    suspend fun comprobar(sesion: SesionDto): YoDto

    /** El id de este móvil en la caja, o null si no está emparejado. Lee el almacén: E/S. */
    fun dispositivoId(): String?

    /** El canal de eventos: frío, conecta al recogerlo y lanza [ErrorComandera] al cortarse. */
    fun eventos(s: SesionDto): Flow<EventoLan>
    suspend fun sala(s: SesionDto): SalaDto
    suspend fun carta(s: SesionDto, etag: String?): CartaRespuesta
    suspend fun abrirMesa(s: SesionDto, mesaId: String, comensales: Int?): CuentaDto
    suspend fun cuenta(s: SesionDto, id: String): CuentaDto
    suspend fun enviar(s: SesionDto, id: String, lineas: List<LineaBorradorDto>): CuentaDto
    suspend fun abrirBarra(s: SesionDto, nombre: String): CuentaDto
    suspend fun marchar(s: SesionDto, id: String, version: Long, paseId: String): CuentaDto
    suspend fun precuenta(s: SesionDto, id: String, version: Long): CuentaDto
    suspend fun servir(s: SesionDto, id: String, version: Long, lineaId: String): CuentaDto

    /** El PIN, si hace falta, viaja solo en el cuerpo de la petición. */
    suspend fun anularLinea(s: SesionDto, id: String, version: Long, lineaId: String, motivoId: String, nota: String?, pin: String?): CuentaDto
    suspend fun invitar(s: SesionDto, id: String, version: Long, lineaId: String, motivo: String, pin: String?): CuentaDto
    suspend fun anularCuenta(s: SesionDto, id: String, version: Long, motivoId: String, nota: String?, pin: String?): CuentaDto
    suspend fun agotado(s: SesionDto, productoId: String, agotado: Boolean)

    /** Revocado: se borra el emparejamiento y hay que volver a escanear. Escribe en disco: no llamarla desde el hilo principal. */
    fun olvidar()
}

class ServicioComanderaLan(private val almacen: AlmacenComandera) : ServicioComandera {

    private var cliente: Pair<DatosCore, ClienteLan>? = null

    /** Lo leído una vez del almacén: así no se descifra con el Keystore en cada petición. */
    @Volatile private var enMemoria: DatosCore? = null

    /** REVOCADO solo si no hay nada guardado; un fallo al leer es pasajero (SIN_CONEXION) y no desempareja. */
    private fun datos(): DatosCore {
        enMemoria?.let { return it }
        val leidos = try {
            almacen.leer()
        } catch (e: Exception) {
            throw ErrorComandera(TipoErrorComandera.SIN_CONEXION, "No se pudo leer el emparejamiento: inténtalo de nuevo")
        } ?: throw ErrorComandera(TipoErrorComandera.REVOCADO, "Este móvil no está emparejado con la caja")
        enMemoria = leidos
        return leidos
    }

    @Synchronized
    private fun clienteDe(d: DatosCore): ClienteLan {
        cliente?.takeIf { it.first == d }?.let { return it.second }
        cliente?.second?.close()
        return ClienteLan(d.host, d.puerto, d.huella).also { cliente = d to it }
    }

    override fun emparejada(): Boolean = almacen.hayEmparejamiento()

    override suspend fun pedirEmparejamiento(qr: DatosQr, modelo: String): String =
        ClienteLan(qr.host, qr.puerto, qr.huella).use { it.pedirEmparejamiento(qr.codigo, modelo) }

    override suspend fun huellaDe(host: String, puerto: Int): String = leerHuella(host, puerto)

    override suspend fun estadoEmparejamiento(qr: DatosQr, solicitudId: String): String {
        val e = ClienteLan(qr.host, qr.puerto, qr.huella).use { it.estadoEmparejamiento(solicitudId, qr.codigo) }
        if (e.estado == "aceptado" && e.token != null && e.dispositivoId != null) {
            // Un fallo del Keystore o del disco no es de red ni de revocación: RECHAZO, para poder reintentar sin olvidar nada.
            try {
                val nuevos = DatosCore(qr.host, qr.puerto, qr.huella, e.dispositivoId, e.token)
                withContext(Dispatchers.IO) { almacen.guardar(nuevos) }
                enMemoria = nuevos
            } catch (x: CancellationException) {
                throw x
            } catch (x: Exception) {
                throw ErrorComandera(TipoErrorComandera.RECHAZO, "No se pudo guardar el emparejamiento: inténtalo de nuevo")
            }
        }
        return e.estado
    }

    private suspend fun datosIO(): DatosCore = withContext(Dispatchers.IO) { datos() }

    override suspend fun empleados(): EmpleadosDto = datosIO().let { clienteDe(it).empleados(it.token) }

    override suspend fun abrirSesion(empleadoId: String, pin: String): SesionDto = datosIO().let { clienteDe(it).abrirSesion(it.token, empleadoId, pin) }

    override suspend fun cerrarSesion(sesion: SesionDto) = datosIO().let { clienteDe(it).cerrarSesion(it.token, sesion.token) }

    override suspend fun comprobar(sesion: SesionDto): YoDto = datosIO().let { clienteDe(it).yo(it.token, sesion.token) }

    override fun dispositivoId(): String? = if (almacen.hayEmparejamiento()) {
        try {
            datos().dispositivoId
        } catch (e: ErrorComandera) {
            null
        }
    } else {
        null
    }

    override fun eventos(s: SesionDto): Flow<EventoLan> = flow {
        val d = datosIO()
        emitAll(clienteDe(d).eventos(d.token, s.token))
    }

    override suspend fun sala(s: SesionDto): SalaDto = datosIO().let { clienteDe(it).sala(it.token, s.token) }

    override suspend fun carta(s: SesionDto, etag: String?): CartaRespuesta = datosIO().let { clienteDe(it).carta(it.token, s.token, etag) }

    override suspend fun abrirMesa(s: SesionDto, mesaId: String, comensales: Int?): CuentaDto =
        datosIO().let { clienteDe(it).abrirMesa(it.token, s.token, mesaId, comensales) }

    override suspend fun cuenta(s: SesionDto, id: String): CuentaDto = datosIO().let { clienteDe(it).cuenta(it.token, s.token, id) }

    override suspend fun enviar(s: SesionDto, id: String, lineas: List<LineaBorradorDto>): CuentaDto =
        datosIO().let { clienteDe(it).enviar(it.token, s.token, id, lineas) }

    override suspend fun abrirBarra(s: SesionDto, nombre: String): CuentaDto =
        datosIO().let { clienteDe(it).abrirBarra(it.token, s.token, nombre) }

    override suspend fun marchar(s: SesionDto, id: String, version: Long, paseId: String): CuentaDto =
        datosIO().let { clienteDe(it).marchar(it.token, s.token, id, version, paseId) }

    override suspend fun precuenta(s: SesionDto, id: String, version: Long): CuentaDto =
        datosIO().let { clienteDe(it).precuenta(it.token, s.token, id, version) }

    override suspend fun servir(s: SesionDto, id: String, version: Long, lineaId: String): CuentaDto =
        datosIO().let { clienteDe(it).servir(it.token, s.token, id, version, lineaId) }

    override suspend fun anularLinea(s: SesionDto, id: String, version: Long, lineaId: String, motivoId: String, nota: String?, pin: String?): CuentaDto =
        datosIO().let { clienteDe(it).anularLinea(it.token, s.token, id, version, lineaId, motivoId, nota, pin) }

    override suspend fun invitar(s: SesionDto, id: String, version: Long, lineaId: String, motivo: String, pin: String?): CuentaDto =
        datosIO().let { clienteDe(it).invitar(it.token, s.token, id, version, lineaId, motivo, pin) }

    override suspend fun anularCuenta(s: SesionDto, id: String, version: Long, motivoId: String, nota: String?, pin: String?): CuentaDto =
        datosIO().let { clienteDe(it).anularCuenta(it.token, s.token, id, version, motivoId, nota, pin) }

    override suspend fun agotado(s: SesionDto, productoId: String, agotado: Boolean) =
        datosIO().let { clienteDe(it).agotado(it.token, s.token, productoId, agotado) }

    @Synchronized
    override fun olvidar() {
        cliente?.second?.close()
        cliente = null
        enMemoria = null
        almacen.borrar()
    }
}
