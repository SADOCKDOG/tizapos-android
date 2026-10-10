package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.sala.Mesa

/**
 * Cuenta de una mesa o de un cliente de barra.
 *
 * Es inmutable: cada operación devuelve una cuenta nueva con `version + 1`. Los
 * casos de uso guardan comparando la versión que leyeron con la de la base, y
 * así dos dispositivos no se pisan los cambios sin enterarse.
 */
data class Cuenta(
    val id: String,
    val tipo: TipoCuenta,
    val mesaId: String?,
    val zonaId: String,
    /** Nombre de pila o apodo. Solo en barra; se borra al cerrar la cuenta. */
    val nombre: String?,
    val comensales: Int?,
    val estado: EstadoCuenta,
    val version: Long,
    val abiertaTs: Long,
    val abiertaPor: Actor,
    val primerEnvioTs: Long? = null,
    val precuentaTs: Long? = null,
    val cerradaTs: Long? = null,
    val ventaId: String? = null,
    val anulacion: Anulacion? = null,
    val lineas: List<LineaCuenta> = emptyList(),
) {
    val lineasVivas: List<LineaCuenta> get() = lineas.filter { it.viva }

    fun total(): Cents = lineas.fold(Cents.ZERO) { acc, l -> acc + l.importe }

    fun linea(id: String): LineaCuenta =
        lineas.firstOrNull { it.id == id } ?: throw ErrorCuenta.NoEncontrado("la línea $id")

    fun exigirVersion(esperada: Long) {
        if (version != esperada) throw ErrorCuenta.CuentaModificada(esperada, version)
    }

    /** Añade una línea. Si la cuenta estaba en PRECUENTA, vuelve a ABIERTA. */
    fun anadirLinea(linea: LineaCuenta): Cuenta {
        exigirViva("añadir una línea")
        if (linea.estado != EstadoLinea.PENDIENTE) {
            throw ErrorCuenta.TransicionInvalida("Una línea nueva empieza sin enviar")
        }
        return copy(estado = EstadoCuenta.ABIERTA, lineas = lineas + linea).siguienteVersion()
    }

    /** Cambia la nota de una línea. Solo antes de enviarla: lo enviado ya está en cocina. */
    fun anotar(lineaId: String, nota: String?): Cuenta {
        exigirViva("cambiar una nota")
        val l = linea(lineaId)
        if (l.estado != EstadoLinea.PENDIENTE) {
            throw ErrorCuenta.TransicionInvalida("La nota solo se cambia antes de enviar")
        }
        return copy(lineas = reemplazar(l.copy(nota = nota?.trim()?.takeIf { it.isNotEmpty() })))
            .siguienteVersion()
    }

    /**
     * Invita una línea: precio 0 y el motivo. El precio original no se pierde,
     * queda en el evento de auditoría que escribe el caso de uso.
     */
    fun invitar(lineaId: String, motivo: String): Cuenta {
        exigirViva("invitar")
        val limpio = motivo.trim()
        if (limpio.isEmpty()) throw ErrorCuenta.MotivoObligatorio("La invitación necesita un motivo")
        val l = linea(lineaId)
        if (!l.viva || l.esInvitacion) {
            throw ErrorCuenta.TransicionInvalida("La línea ${l.nombre} no se puede invitar")
        }
        val invitada = l.copy(precioUnitario = Cents.ZERO, esInvitacion = true, motivoInvitacion = limpio)
        return copy(lineas = reemplazar(invitada)).siguienteVersion()
    }

    fun pedirPrecuenta(ts: Long): Cuenta {
        exigirViva("pedir la precuenta")
        if (lineasVivas.isEmpty()) throw ErrorCuenta.TransicionInvalida("La cuenta no tiene nada que cobrar")
        return copy(estado = EstadoCuenta.PRECUENTA, precuentaTs = ts).siguienteVersion()
    }

    /**
     * Cierra la cuenta como cobrada. Exige que no quede nada sin enviar: lo
     * pendiente o se envía o se anula, para que la cocina y la venta cuadren.
     */
    fun cobrar(ventaId: String, ts: Long): Cuenta {
        exigirViva("cobrar")
        val pendientes = lineas.count { it.estado == EstadoLinea.PENDIENTE }
        if (pendientes > 0) throw ErrorCuenta.LineasSinEnviar(pendientes)
        if (lineasVivas.isEmpty()) throw ErrorCuenta.TransicionInvalida("La cuenta no tiene nada que cobrar")
        // El nombre de barra es un dato personal que ya no hace falta: se
        // olvida al cerrar (RGPD, minimización de datos). Nunca va al ticket.
        return copy(estado = EstadoCuenta.COBRADA, cerradaTs = ts, ventaId = ventaId, nombre = null)
            .siguienteVersion()
    }

    private fun exigirViva(accion: String) {
        if (!estado.viva) throw ErrorCuenta.TransicionInvalida("No se puede $accion en una cuenta ${estado.name}")
    }

    private fun reemplazar(nueva: LineaCuenta) = lineas.map { if (it.id == nueva.id) nueva else it }

    private fun siguienteVersion() = copy(version = version + 1)

    companion object {
        const val LIMITE_NOMBRE = 20

        fun deMesa(id: String, mesa: Mesa, comensales: Int?, ts: Long, actor: Actor): Cuenta {
            if (comensales != null && comensales <= 0) {
                throw ErrorCuenta.TransicionInvalida("Los comensales tienen que ser al menos 1")
            }
            return Cuenta(
                id = id, tipo = TipoCuenta.MESA, mesaId = mesa.id, zonaId = mesa.zonaId,
                nombre = null, comensales = comensales, estado = EstadoCuenta.ABIERTA,
                version = 0, abiertaTs = ts, abiertaPor = actor,
            )
        }

        fun deBarra(id: String, zonaId: String, nombre: String, ts: Long, actor: Actor): Cuenta {
            val limpio = nombre.trim().take(LIMITE_NOMBRE).trimEnd()
            if (limpio.isEmpty()) throw ErrorCuenta.NombreObligatorio()
            return Cuenta(
                id = id, tipo = TipoCuenta.BARRA, mesaId = null, zonaId = zonaId,
                nombre = limpio, comensales = null, estado = EstadoCuenta.ABIERTA,
                version = 0, abiertaTs = ts, abiertaPor = actor,
            )
        }
    }
}
