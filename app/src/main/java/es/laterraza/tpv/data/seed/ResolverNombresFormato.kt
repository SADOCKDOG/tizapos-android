package es.laterraza.tpv.data.seed

import es.laterraza.tpv.data.db.FormatNameEntity
import es.laterraza.tpv.domain.carta.normalizar
import java.util.UUID

/**
 * Da el id del maestro de cada nombre de formato de la semilla: reutiliza el que
 * coincide al normalizar y, si no hay, crea uno al final de la lista. Los creados
 * quedan en [nuevos] para insertarlos antes que los formatos.
 */
class ResolverNombresFormato(existentes: List<FormatNameEntity>) {
    private val porClave = existentes.associateBy { normalizar(it.name) }.toMutableMap()
    private var orden = existentes.maxOfOrNull { it.sortOrder } ?: 0
    private val creados = mutableListOf<FormatNameEntity>()

    val nuevos: List<FormatNameEntity> get() = creados

    fun id(nombre: String): String = porClave.getOrPut(normalizar(nombre)) {
        FormatNameEntity(UUID.randomUUID().toString().replace("-", ""), nombre.trim(), ++orden).also { creados += it }
    }.id
}
