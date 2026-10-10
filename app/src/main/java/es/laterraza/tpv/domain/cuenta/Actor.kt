package es.laterraza.tpv.domain.cuenta

/** Quién hace algo y desde qué dispositivo. Todo cambio lo lleva. */
data class Actor(val empleadoId: String, val dispositivoId: String)

/** Datos de una anulación: nada se borra, se anula con motivo, con quién y con cuándo. */
data class Anulacion(val ts: Long, val motivoId: String, val nota: String?, val empleadoId: String)
