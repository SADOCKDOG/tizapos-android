package es.laterraza.tpv.data.sistema

import es.laterraza.tpv.application.Clock
import es.laterraza.tpv.application.IdGenerator
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

/**
 * Reloj del bar. La hora se guarda siempre en UTC; la zona solo sirve para
 * saber dónde empieza el día, que es lo que reinicia el número de comanda.
 */
class RelojDelSistema(
    private val zona: ZoneId,
    private val reloj: java.time.Clock,
) : Clock {

    @Inject
    constructor() : this(ZONA_BAR, java.time.Clock.systemUTC())

    override fun ahora(): Long = reloj.millis()

    override fun inicioDelDia(ts: Long): Long =
        Instant.ofEpochMilli(ts).atZone(zona).toLocalDate().atStartOfDay(zona).toInstant().toEpochMilli()

    companion object {
        val ZONA_BAR: ZoneId = ZoneId.of("Europe/Madrid")
    }
}

/** Identificadores UUID: los genera quien crea el dato, sin pedirlos a la base. */
class IdsAleatorios @Inject constructor() : IdGenerator {
    override fun nuevo(): String = UUID.randomUUID().toString()
}
