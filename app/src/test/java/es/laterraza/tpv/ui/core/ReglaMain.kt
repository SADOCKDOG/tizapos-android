package es.laterraza.tpv.ui.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * `viewModelScope` usa `Dispatchers.Main`, que en la JVM no existe. Con un
 * dispatcher sin confinar, lo que lanza un ViewModel termina antes de que
 * vuelva la llamada, y la prueba puede leer el estado justo después.
 *
 * Los ViewModel se crean `by lazy`: si se construyen al instanciar la clase de
 * prueba, todavía no se ha aplicado la regla.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReglaMain(private val dispatcher: TestDispatcher = UnconfinedTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}
