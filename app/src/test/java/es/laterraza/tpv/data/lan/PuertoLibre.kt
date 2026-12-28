package es.laterraza.tpv.data.lan

import java.net.BindException
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

private val dados = ConcurrentHashMap.newKeySet<Int>()

/**
 * Un puerto libre para levantar un servidor de prueba. No sale de `ServerSocket(0)`: ese es del rango que el sistema
 * reparte a cualquier conexión, y entre soltarlo y volver a pedirlo se lo podía quedar otra (debug y release se
 * prueban a la vez). Este rango queda por debajo del de Windows (49152) y del de Linux (32768).
 */
fun puertoLibre(): Int {
    repeat(200) {
        val puerto = Random.nextInt(20_000, 30_000)
        if (!dados.add(puerto)) return@repeat
        try {
            ServerSocket(puerto).close()
            return puerto
        } catch (_: BindException) {
            // Ocupado: otro.
        }
    }
    error("No hay puertos libres entre 20000 y 30000")
}
