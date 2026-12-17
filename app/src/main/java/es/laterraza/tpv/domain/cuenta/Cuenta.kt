package es.laterraza.tpv.domain.cuenta

import es.laterraza.tpv.domain.money.Cents
import es.laterraza.tpv.domain.sala.Mesa
import es.laterraza.tpv.domain.sala.Pase
import es.laterraza.tpv.domain.sala.Puesto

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
    /** Nombre de la mesa: el de la apertura, o el nuevo si se renombró con la cuenta abierta. Nulo en barra. */
    val mesaNombre: String? = null,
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
        return copy(estado = EstadoCuenta.ABIERTA, precuentaTs = null, lineas = lineas + linea).siguienteVersion()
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
     * Corrige la cantidad de una línea sin enviar (el cliente pidió 5 cañas y
     * eran 3). Lo enviado no se toca: se anula con motivo. El antes y el después
     * quedan en el evento de auditoría que escribe el caso de uso.
     * Si la cuenta estaba en PRECUENTA, vuelve a ABIERTA, como al añadir.
     */
    fun cambiarCantidad(lineaId: String, cantidad: Int): Cuenta {
        exigirViva("cambiar una cantidad")
        val l = linea(lineaId)
        if (l.estado != EstadoLinea.PENDIENTE || l.esInvitacion) {
            throw ErrorCuenta.TransicionInvalida("La cantidad solo se cambia antes de enviar")
        }
        if (cantidad < 1) throw ErrorCuenta.TransicionInvalida("La cantidad es al menos 1: para quitarla, anúlala")
        if (cantidad == l.cantidad) throw ErrorCuenta.TransicionInvalida("La cantidad no ha cambiado")
        return copy(estado = EstadoCuenta.ABIERTA, precuentaTs = null, lineas = reemplazar(l.copy(cantidad = cantidad)))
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

    /** Pases que tienen algo EN_ESPERA, para el botón «Marchar pase». */
    fun pasesEnEspera(): Set<String> =
        lineas.filter { it.estado == EstadoLinea.EN_ESPERA }.map { it.paseId }.toSet()

    /**
     * Envía lo PENDIENTE. Cada línea pasa a:
     * - SERVIDA, en una cuenta de barra cuyo puesto no avisa de los pedidos de
     *   barra (la bebida que sirve el barman en el momento);
     * - MARCHADA, si su pase marcha al enviar;
     * - EN_ESPERA, si no.
     *
     * Crea una comanda por puesto con todo lo enviado salvo lo servido en el acto.
     */
    fun enviar(
        pases: Map<String, Pase>,
        puestos: Map<String, Puesto>,
        ts: Long,
        actor: Actor,
        nuevoId: () -> String,
    ): Cambio {
        exigirViva("enviar")
        val pendientes = lineas.filter { it.estado == EstadoLinea.PENDIENTE }
        if (pendientes.isEmpty()) throw ErrorCuenta.TransicionInvalida("No hay nada pendiente de enviar")

        fun servidaEnElActo(l: LineaCuenta): Boolean {
            val puesto = puestos[l.puestoId] ?: throw ErrorCuenta.NoEncontrado("el puesto ${l.puestoId}")
            return tipo == TipoCuenta.BARRA && !puesto.avisaPedidosBarra
        }

        val enviadas = lineas.map { l ->
            when {
                l.estado != EstadoLinea.PENDIENTE -> l
                servidaEnElActo(l) -> l.copy(estado = EstadoLinea.SERVIDA, enviadaTs = ts)
                (pases[l.paseId] ?: throw ErrorCuenta.NoEncontrado("el pase ${l.paseId}")).marchaAlEnviar ->
                    l.copy(estado = EstadoLinea.MARCHADA, enviadaTs = ts, marchadaTs = ts)
                else -> l.copy(estado = EstadoLinea.EN_ESPERA, enviadaTs = ts)
            }
        }
        val comandas = comandasPorPuesto(pendientes.filterNot(::servidaEnElActo), TipoComanda.COMANDA, ts, actor, nuevoId)
        return Cambio(copy(lineas = enviadas, primerEnvioTs = primerEnvioTs ?: ts).siguienteVersion(), comandas)
    }

    /** Marcha un pase: lo EN_ESPERA de ese pase pasa a MARCHADA y se avisa a cada puesto. */
    fun marcharPase(paseId: String, ts: Long, actor: Actor, nuevoId: () -> String): Cambio {
        exigirViva("marchar un pase")
        val enEspera = lineas.filter { it.estado == EstadoLinea.EN_ESPERA && it.paseId == paseId }
        if (enEspera.isEmpty()) throw ErrorCuenta.TransicionInvalida("No hay nada en espera en ese pase")
        val ids = enEspera.map { it.id }.toSet()
        val marchadas = lineas.map {
            if (it.id in ids) it.copy(estado = EstadoLinea.MARCHADA, marchadaTs = ts) else it
        }
        return Cambio(
            copy(lineas = marchadas).siguienteVersion(),
            comandasPorPuesto(enEspera, TipoComanda.MARCHA, ts, actor, nuevoId),
        )
    }

    fun marcarServida(lineaId: String): Cuenta {
        exigirViva("servir")
        val l = linea(lineaId)
        if (l.estado != EstadoLinea.MARCHADA) {
            throw ErrorCuenta.TransicionInvalida("Solo se sirve lo que está marchado")
        }
        return copy(lineas = reemplazar(l.copy(estado = EstadoLinea.SERVIDA))).siguienteVersion()
    }

    /**
     * Anula una línea con motivo; nunca se borra. Si el puesto ya la estaba
     * esperando o preparando, se le manda una ANULACION («NO PREPARAR»).
     */
    fun anularLinea(
        lineaId: String,
        motivo: MotivoAnulacion,
        nota: String?,
        ts: Long,
        actor: Actor,
        nuevoId: () -> String,
    ): Cambio {
        exigirViva("anular una línea")
        val l = linea(lineaId)
        if (!l.viva) throw ErrorCuenta.TransicionInvalida("La línea ya está anulada")
        val anulada = l.copy(
            estado = EstadoLinea.ANULADA,
            anulacion = Anulacion(ts, motivo.id, motivo.validarNota(nota), actor.empleadoId),
        )
        val avisos = if (l.estado in AVISAN_AL_PUESTO) {
            comandasPorPuesto(listOf(l), TipoComanda.ANULACION, ts, actor, nuevoId)
        } else {
            emptyList()
        }
        return Cambio(copy(lineas = reemplazar(anulada)).siguienteVersion(), avisos)
    }

    /** Anula la cuenta entera y todas sus líneas vivas con el mismo motivo. */
    fun anular(motivo: MotivoAnulacion, nota: String?, ts: Long, actor: Actor, nuevoId: () -> String): Cambio {
        exigirViva("anular la cuenta")
        val anulacion = Anulacion(ts, motivo.id, motivo.validarNota(nota), actor.empleadoId)
        val avisar = lineas.filter { it.estado in AVISAN_AL_PUESTO }
        val anuladas = lineas.map {
            if (it.viva) it.copy(estado = EstadoLinea.ANULADA, anulacion = anulacion) else it
        }
        // También se olvida el nombre de barra, por lo mismo que al cobrar.
        val cuenta = copy(
            estado = EstadoCuenta.ANULADA, cerradaTs = ts, anulacion = anulacion,
            nombre = null, lineas = anuladas,
        ).siguienteVersion()
        return Cambio(cuenta, comandasPorPuesto(avisar, TipoComanda.ANULACION, ts, actor, nuevoId))
    }

    private fun comandasPorPuesto(
        de: List<LineaCuenta>,
        tipo: TipoComanda,
        ts: Long,
        actor: Actor,
        nuevoId: () -> String,
    ): List<ComandaPuesto> =
        de.groupBy { it.puestoId }.map { (puestoId, ls) ->
            ComandaPuesto(nuevoId(), id, puestoId, tipo, ts, actor.empleadoId, ls.map(LineaComanda::de))
        }

    private fun exigirViva(accion: String) {
        if (!estado.viva) throw ErrorCuenta.TransicionInvalida("No se puede $accion en una cuenta ${estado.etiqueta}")
    }

    private fun reemplazar(nueva: LineaCuenta) = lineas.map { if (it.id == nueva.id) nueva else it }

    private fun siguienteVersion() = copy(version = version + 1)

    companion object {
        const val LIMITE_NOMBRE = 20

        /** Estados en los que el puesto ya tiene la línea y hay que avisarle si se anula. */
        private val AVISAN_AL_PUESTO = setOf(EstadoLinea.EN_ESPERA, EstadoLinea.MARCHADA)

        fun deMesa(id: String, mesa: Mesa, comensales: Int?, ts: Long, actor: Actor): Cuenta {
            if (comensales != null && comensales <= 0) {
                throw ErrorCuenta.TransicionInvalida("Los comensales tienen que ser al menos 1")
            }
            return Cuenta(
                id = id, tipo = TipoCuenta.MESA, mesaId = mesa.id, zonaId = mesa.zonaId,
                nombre = null, comensales = comensales, estado = EstadoCuenta.ABIERTA,
                version = 0, abiertaTs = ts, abiertaPor = actor, mesaNombre = mesa.nombre,
            )
        }

        /** Un nombre tal como queda en una cuenta de barra: sin espacios de sobra y recortado. */
        fun nombreEnBarra(nombre: String): String = nombre.trim().take(LIMITE_NOMBRE).trimEnd()

        fun deBarra(id: String, zonaId: String, nombre: String, ts: Long, actor: Actor): Cuenta {
            val limpio = nombreEnBarra(nombre)
            if (limpio.isEmpty()) throw ErrorCuenta.NombreObligatorio()
            return Cuenta(
                id = id, tipo = TipoCuenta.BARRA, mesaId = null, zonaId = zonaId,
                nombre = limpio, comensales = null, estado = EstadoCuenta.ABIERTA,
                version = 0, abiertaTs = ts, abiertaPor = actor,
            )
        }
    }
}
