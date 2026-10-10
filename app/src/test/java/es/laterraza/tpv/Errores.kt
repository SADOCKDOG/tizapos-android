package es.laterraza.tpv

/**
 * Comprueba que [bloque] falla con un error del tipo [T] y lo devuelve.
 *
 * Es `inline` a propósito: así el bloque puede llamar a funciones `suspend`
 * cuando la prueba ya está dentro de `runTest` o `runBlocking`.
 */
inline fun <reified T : Throwable> esperaError(bloque: () -> Unit): T {
    try {
        bloque()
    } catch (e: Throwable) {
        if (e is T) return e
        throw AssertionError("Se esperaba ${T::class.simpleName} y salió $e", e)
    }
    throw AssertionError("Se esperaba ${T::class.simpleName} y no falló")
}
